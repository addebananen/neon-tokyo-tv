package com.lumera.app.assist

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.lumera.app.launcher.Glyph
import com.lumera.app.launcher.HomeProfiles
import com.lumera.app.os.NeonOs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.ZonedDateTime
import kotlin.concurrent.thread

/** What the island shows of the assistant. */
internal sealed class Face {
    data object None : Face()
    /** Its models are on their way, [share] of them here. */
    data class Fetching(val share: Float, val trouble: Boolean = false, /** There is no room for them on the box. */ val full: Boolean = false) : Face()
    data object Listening : Face()
    data object Thinking : Face()
    data class Answer(val reply: Reply) : Face()
    data class Ringing(val what: AssistTimers.One) : Face()
}

/** What came of an ask: said on the island, and aloud when [aloud] (to a question) or when one always wants to hear it. */
internal data class Reply(
    val glyph: Glyph, val title: String, val detail: String = "",
    /** As it is said; null: nothing to say. */
    val say: String? = null, val aloud: Boolean = false,
    /** It needs to know more: it listens again, and what is said goes with this. */
    val ask: Ask? = null,
    /** Takes it back. */
    val undo: (suspend () -> Unit)? = null,
    /** It did what it was asked and another screen comes: the island is gone as it does. */
    val brief: Boolean = false,
    /** What the one who answers does with it. */
    val act: Act = Act.Nod,
    /** The drop on the island it is about ([Drop.key]): that stands there, alive, instead of words. */
    val key: String? = null,
    /** And the one set in the same breath, which stands beside it. */
    val near: String? = null,
    /** How long it stands at least, for what nobody asked for just now and may not be looking at. */
    val stays: Long = 0L,
    /** What the die shows. */
    val n: Int = 0
)

/**
 * The box's own assistant: a press, a sentence, done. It lives in the overlay service, so it is
 * there over films, games and apps alike; the hearing and the speaking are in a process of their
 * own ([VoiceEngine]). Nothing it hears leaves the box. Everything here is on the main thread
 * unless it says otherwise.
 */
internal object Assist : VoiceHears {
    private const val TAG = "NeonAssist"
    private val now = mutableStateOf<Face>(Face.None)
    var face: Face
        get() = now.value
        private set(f) { now.value = f; up = f !is Face.None; rings = f is Face.Ringing; listens = f is Face.Listening || f is Face.Thinking || f is Face.Fetching }
    /** The same, for the keys' own thread. */
    @Volatile var up = false
        private set
    @Volatile var rings = false
        private set
    @Volatile var listens = false
        private set
    /** The microphone is open: nothing of its own may sound. */
    val hears get() = face is Face.Listening
    /** What it has made out so far; what was said, once it answers. */
    var words by mutableStateOf("")
        private set
    val level = mutableFloatStateOf(0f)

    private var box: Context? = null
    private var engine: VoiceEngine? = null
    private val main = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var work: Job? = null
    private var pending: Ask? = null
    private var lastUndo: (suspend () -> Unit)? = null
    /** What was meant last, and when: a minute after it a sentence may still be about the same ([Follow]). */
    private var last: Meaning? = null
    private var lastAt = 0L
    private var saidAt = 0L
    private var pressedAt = 0L
    private var held = false
    /** The button was held long enough to have been spoken to: silence is then answered too. */
    private var spoken = false
    /** The voice is at it. */
    private val says = mutableStateOf(false)
    var speaking: Boolean
        get() = says.value
        private set(x) { says.value = x; speaks = x }
    /** What came of it while the next screen was brought in: shown when that stands. */
    private var after: Reply? = null
    private var shownAt = 0L
    private var focus: AudioFocusRequest? = null
    private var near: Nearby? = null
    /** The box has this at all: Neon Tokyo OS, on the box. */
    val can get() = VoiceLink.CAN && NeonOs.active

    val open get() = face !is Face.None

    fun attach(service: Context) {
        if (!can) return
        box = service
        engine = VoiceLink.open(service, this)
        AssistTimers.load(service)
        com.lumera.app.os.OsMemory.onLow(short)
        // (the names are gathered once the box has settled, and a game or a film never waits for it)
        main.postDelayed({ learn() }, 25_000L)
    }

    fun detach() {
        com.lumera.app.os.OsMemory.forget(short)
        close()
        engine?.rest()
        engine = null
        box = null
    }

    private val profile get() = box?.let { HomeProfiles.get(it).active().id } ?: ""

    private val learning = Runnable { learn() }
    /** A PC told of its games, a calendar was read: the ears hear of the new names in a while. From any thread. */
    fun learnSoon() { if (box != null) { main.removeCallbacks(learning); main.postDelayed(learning, 6_000L) } }

    /** Names came while a game was being played: they are read in once it is over. */
    private var missed = false

    /** The names on this box, read in again: for the ears and for what is meant. */
    fun learn() {
        val c = box ?: return
        // (a gigabyte beside a game, for names nobody is saying just now: after it)
        if (com.lumera.app.os.OsGames.inFront != null) { missed = true; return }
        missed = false
        scope.launch(Dispatchers.Default) {
            runCatching {
                val l = AssistLibrary.load(c)
                engine?.names(AssistLibrary.names(c, l))
                if (near == null) near = Nearby(SpeechText(VoiceLink.phrases(c), emptyMap()).plainLines())
            }.onFailure { Log.w(TAG, "could not gather the names", it) }
            // (ready at the first word, as long as nobody plays a game)
            val whole = VoiceLink.here(c)
            withContext(Dispatchers.Main) { if (AssistPrefs.ready(c) && whole && mayWarm(c)) engine?.warm() }
        }
    }

    // ── the button ──

    /** True: this key is the assistant's. */
    fun isKey(c: Context, code: Int): Boolean = can && (code == android.view.KeyEvent.KEYCODE_ASSIST || code == android.view.KeyEvent.KEYCODE_VOICE_ASSIST || code != 0 && code == AssistPrefs.button(c))

    fun press() {
        pressedAt = SystemClock.uptimeMillis()
        held = true
        begin(hold = true)
    }

    /** Let go: a held press ends with it, a tap goes on until one is quiet. */
    fun release() {
        if (!held) return
        held = false
        val ms = SystemClock.uptimeMillis() - pressedAt
        spoken = ms > MEANT_MS
        if (face is Face.Listening) { if (ms > HOLD_MS) engine?.stop() else engine?.tapped() }
    }

    /** Listens now, or stops listening when it does. */
    fun begin(hold: Boolean = false) {
        val c = box ?: return
        if (face is Face.Listening) { close(); return }
        if (face is Face.Fetching) return
        work?.cancel()
        hush()
        quiet()
        if (!VoiceLink.here(c)) {
            // (already on its way behind a page: it is shown again, never fetched twice)
            val on = fetched ?: return fetch(c)
            if (!Island.toldHere) { fetched = null; face = Face.Fetching(on) }
            return
        }
        listen(hold)
        // (the calendar is read again as one begins to speak: it is there when it is asked for)
        Calendars.refresh(c, profile)
        scope.launch(Dispatchers.Default) { runCatching { AssistLibrary.load(c) } }
    }

    private fun listen(hold: Boolean = false) {
        words = ""
        level.floatValue = 0f
        spoken = false
        speaking = false
        lower(true)
        face = Face.Listening
        // (until the button is let go when it is held; the engine is told at the release)
        engine?.listen(hold)
        main.removeCallbacks(tooLong)
        main.postDelayed(tooLong, 22_000L)
    }

    private val tooLong = Runnable { if (face is Face.Listening || face is Face.Thinking) { Log.w(TAG, "nothing came back"); close() } }

    private fun fetch(c: Context) {
        // (the page that tells of it itself is open: nothing stands over it, and Back belongs to the page)
        if (Island.toldHere) fetched = 0f else face = Face.Fetching(0f)
        scope.launch {
            val ok = withContext(Dispatchers.IO) { VoiceLink.fetch(c) { x -> main.post { if (face is Face.Fetching) face = Face.Fetching(x) else fetched = x } } }
            val aside = fetched != null && Island.toldHere
            fetched = null
            if (aside) com.lumera.app.os.OsNote.say(c, if (ok) "The voice is here. Hold the microphone and talk" else if (!VoiceLink.fits(c)) "There is no room for the voice. Take something away and press again" else "The download stopped. Press again", long = true)
            if (ok) { learn(); if (face is Face.Fetching) show(Reply(Glyph.Mic, if (sv) "Nu hör jag dig" else "I can hear you now", if (sv) "Håll knappen och säg till exempel ”sätt en timer på tio minuter”" else "Hold the button and say, for example, “set a timer for ten minutes”")) }
            else if (face is Face.Fetching) { face = Face.Fetching(0f, trouble = true, full = !VoiceLink.fits(c)); main.postDelayed({ if ((face as? Face.Fetching)?.trouble == true) close() }, 5_000L) }
        }
    }

    /** How much of it is here while it is fetched behind another screen (Settings says it). */
    var fetched by mutableStateOf<Float?>(null)
        private set

    /** What is being fetched goes on behind the page that tells of it. */
    fun aside() { (face as? Face.Fetching)?.let { if (!it.trouble) { fetched = it.share; face = Face.None } } }

    fun fetchNow() { box?.let { if (!VoiceLink.here(it) && face !is Face.Fetching && fetched == null) fetch(it) } }

    /** For the pictures: as it looks while one speaks. */
    internal fun pretendListening(text: String) {
        face = Face.Listening
        words = text
        scope.launch { var x = 0f; while (face is Face.Listening) { x += 0.35f; level.floatValue = (0.5f + 0.45f * kotlin.math.sin(x)) * (0.6f + 0.4f * kotlin.math.sin(x * 2.7f)); delay(33) } }
    }

    internal fun pretendFetching(x: Float) { if (Island.toldHere) fetched = x else face = Face.Fetching(x) }

    /** It speaks Swedish now: as it was last spoken to. */
    internal val sv get() = box?.let { AssistPrefs.swedishBefore(it) } ?: true

    /** Back, or the button once more: it goes, whatever it was at. True when there was something. */
    fun close(): Boolean {
        val was = face
        main.removeCallbacks(tooLong)
        main.removeCallbacks(goes)
        main.removeCallbacks(slow)
        work?.cancel()
        pending = null
        engine?.cancel()
        hush()
        quiet()
        face = Face.None
        return was !is Face.None
    }

    /** The one who answers has left the island with something ([Trips]): nothing stands there meanwhile. */
    internal fun sets() {
        main.removeCallbacks(tooLong); main.removeCallbacks(goes)
        after = null
        lower(false)
        face = Face.None
    }

    /** The next screen stands. */
    internal fun landed() { Island.back(); after?.let { after = null; show(it) } }

    private val goes = Runnable { if (face is Face.Answer && !speaking) face = Face.None }

    /** It has thought for long enough: something it asked does not answer. */
    private val slow = Runnable {
        if (face !is Face.Thinking) return@Runnable
        Log.w(TAG, "it took too long")
        work?.cancel()
        show(Reply(Glyph.Hourglass, if (sv) "Det tog för lång tid" else "That took too long", if (sv) "Något jag frågade svarade inte" else "Something I asked didn’t answer", act = Act.Lost))
    }

    /** It speaks: Back quiets it, and does nothing else. */
    @Volatile var speaks = false
        private set

    // ── what the ears say ──

    override fun level(x: Float) { if (face is Face.Listening) level.floatValue = x }
    override fun partial(text: String) { if (face is Face.Listening) words = text }

    override fun heard(readings: List<Pair<String, Float>>, free: String?) {
        main.removeCallbacks(tooLong)
        if (face !is Face.Listening && face !is Face.Thinking) return
        level.floatValue = 0f
        lower(false)
        if (readings.isEmpty() && free.isNullOrBlank()) {
            pending = null
            // (held and spoken to, and nothing came through: said, or one waits for what never comes)
            if (spoken) show(Reply(Glyph.Mic, if (sv) "Jag hörde inget" else "I didn’t hear anything", act = Act.Lost)) else face = Face.None
            return
        }
        understand(readings, free)
    }

    /** A sentence as text: the phone's keyboard, and the CI, which has no voice. */
    fun told(text: String) {
        work?.cancel()
        hush()
        words = text
        understand(listOf(text to 0f), null)
    }

    private fun understand(readings: List<Pair<String, Float>>, free: String?) {
        val c = box ?: return
        face = Face.Thinking
        val began = SystemClock.uptimeMillis()
        work?.cancel()
        main.removeCallbacks(slow)
        main.postDelayed(slow, SLOW_MS)
        work = scope.launch {
            val who = profile
            val more = pending
            pending = null
            val before = last?.takeIf { SystemClock.uptimeMillis() - lastAt < TALK_MS }
            var instead = false
            val reply = runCatching {
                val m = withContext(Dispatchers.Default) {
                    val now = ZonedDateTime.now()
                    val lib = AssistLibrary.load(c); val name = AssistPrefs.name(c, who); val sv = AssistPrefs.swedishBefore(c)
                    val meant = Understand.of(readings, lib, now, name, sv, free, near)
                    val again = { s: String -> Understand.of(listOf(s to 0f), lib, now, name, sv) }
                    if (more != null) AssistDo.filled(more, meant, now, again) else before?.let { Follow.of(it, meant, now, again) }?.let { instead = it.instead; it.m } ?: meant
                }
                if (m.ask !is Ask.Unknown && m.ask !is Ask.Never && m.ask !is Ask.Yes) { last = if (m.ask is Ask.Undo) null else m.then ?: m; lastAt = SystemClock.uptimeMillis() }
                // ("nej, jag menade tolv": the ten is taken away as the twelve is set)
                if (instead) { lastUndo?.takeIf { SystemClock.uptimeMillis() - saidAt < TALK_MS }?.let { u -> lastUndo = null; u() } }
                // (on the island stands what it took it for, not every letter it heard)
                words = m.text.ifBlank { words }
                AssistPrefs.setSwedish(c, m.swedish)
                Log.i(TAG, "${m.ask::class.simpleName} in ${SystemClock.uptimeMillis() - began} ms")
                if (m.ask is Ask.Undo) undone(m.swedish) else {
                    val one = AssistDo.run(c, m, who)
                    val next = m.then
                    val r = if (next == null) one else AssistDo.together(one, AssistDo.run(c, next.copy(swedish = m.swedish), who))
                    // ("ångra" is for the last thing done: never for the one before it)
                    if (r.undo == null && r.act != Act.Lost && AssistDo.does(m.ask)) lastUndo = null
                    r
                }
            }.getOrElse { e ->
                if (e is kotlinx.coroutines.CancellationException) throw e
                Log.w(TAG, "it did not work", e)
                Reply(Glyph.Mic, if (sv) "Det gick inte" else "That didn’t work", if (sv) "Försök en gång till" else "Try once more")
            }
            main.removeCallbacks(slow)
            if (reply.undo != null) { lastUndo = reply.undo; saidAt = SystemClock.uptimeMillis() }
            show(reply)
        }
    }

    private suspend fun undone(sv: Boolean): Reply {
        val u = lastUndo.takeIf { SystemClock.uptimeMillis() - saidAt < 3 * 60_000L } ?: return Reply(Glyph.Undo, if (sv) "Det finns inget att ångra" else "Nothing to undo")
        lastUndo = null
        u()
        return Reply(Glyph.Undo, if (sv) "Ångrat" else "Undone")
    }

    /** The one who is only being met just now, whoever this profile talks with. */
    var guest: AssistVoice? = null
        private set

    /** Shows [said], says it where it should be heard, and goes when it has been read. */
    fun show(said: Reply, by: AssistVoice? = null) {
        guest = by
        val c = box ?: return
        val r = AssistDo.fits(said).let { if (it == said.act) said else said.copy(act = it) }
        main.removeCallbacks(goes)
        if (r.title.isEmpty()) { face = Face.None; return }
        // (it brought what was asked for itself: that is the answer)
        if (Trips.up) { if (!r.brief) after = r; return }
        face = Face.Answer(r)
        shownAt = SystemClock.uptimeMillis()
        val talk = AssistPrefs.talk(c, profile)
        val aloud = r.say != null && (by != null || talk == AssistTalk.Always || talk == AssistTalk.Asked && (r.aloud || r.ask != null)) && VoiceLink.here(c)
        pending = r.ask
        if (aloud) {
            speaking = true
            lips.clear(); zero = 0L
            lower(true)
            // (a coin is not told before it has come down)
            val wait = if (r.act == Act.Coin || r.act == Act.Dice) (r.act.tells * 1000).toLong() else 0L
            main.postDelayed({ if ((face as? Face.Answer)?.reply === r && speaking) engine?.say(r.say!!, AssistPrefs.swedishBefore(c), by ?: AssistPrefs.voice(c, profile)) }, wait)
            // (should the voice never say that it is done)
            main.postDelayed({ if (speaking && (face as? Face.Answer)?.reply === r) spoke() }, 20_000L)
        } else if (r.ask != null) main.postDelayed({ if ((face as? Face.Answer)?.reply === r) listen() }, 900L)
        else main.postDelayed(goes, (r.act.tells * 1000).toLong() + if (r.brief) 1_500L else (1_900L + 55L * (r.title.length + r.detail.length)).coerceAtMost(8_000L).coerceAtLeast(r.stays))
    }

    private val lips = ArrayList<Pair<Float, Lips>>()
    private var zero = 0L
    override fun lips(from: Float, way: ByteArray) { if (from == 0f) { lips.clear(); zero = 0L }; lips += from to Lips(way) }
    override fun clock(zero: Long) { this.zero = zero }

    /** How the mouth stands in what is heard at [nanos], into [m]; false where nothing of it is heard. */
    internal fun mouth(nanos: Long, m: MouthShape): Boolean {
        if (zero == 0L) return false
        // (a picture drawn now is seen two pictures later, and lips that are a hair early look right)
        val t = (nanos - zero) / 1e9f + 0.045f
        val (from, l) = lips.lastOrNull { t >= it.first } ?: return false
        l.at(t - from, m)
        return t - from < l.seconds || l !== lips.last().second
    }

    override fun spoke() {
        if (!speaking) return
        speaking = false
        val r = (face as? Face.Answer)?.reply
        if (r?.ask != null) listen()
        else { lower(false); main.removeCallbacks(goes); main.postDelayed(goes, (((r?.act?.lasts ?: 0f) * 1000).toLong() - (SystemClock.uptimeMillis() - shownAt)).coerceAtLeast(1_400L)) }
    }

    override fun failed(why: VoiceTrouble) {
        main.removeCallbacks(tooLong)
        speaking = false
        lower(false)
        Log.w(TAG, "voice: $why")
        // (it stopped in the middle of an answer: what is written stands as long as it would have, and goes)
        if (face is Face.Answer) { main.removeCallbacks(goes); main.postDelayed(goes, 3_500L) }
        if (face !is Face.Listening && face !is Face.Thinking) return
        show(when (why) {
            VoiceTrouble.NotAllowed -> Reply(Glyph.Mic, if (sv) "Jag får inte använda mikrofonen" else "I may not use the microphone", if (sv) "Settings › Voice & calendar visar hur" else "Settings › Voice & calendar shows how")
            VoiceTrouble.NoMicrophone -> Reply(Glyph.Mic, if (sv) "Jag hittar ingen mikrofon" else "I can’t find a microphone", if (sv) "Fjärrens knapp, en headset eller en USB-mikrofon" else "The remote’s button, a headset or a USB microphone")
            VoiceTrouble.Engine -> Reply(Glyph.Mic, if (sv) "Jag kom av mig" else "I lost my words", if (sv) "Försök en gång till" else "Try once more")
        })
    }

    private fun hush() {
        if (speaking) engine?.cancel()
        speaking = false
        lower(false)
    }

    /**
     * What plays is turned down by the system while one speaks, and up again after. Sound that goes
     * to the amplifier as it is (Dolby, DTS) can't be turned down: that film stands still meanwhile,
     * and goes on by itself unless it was asked to pause.
     */
    private fun lower(on: Boolean) {
        val am = box?.getSystemService(AudioManager::class.java) ?: return
        if (on == (focus != null)) return
        if (on) {
            val r = AudioFocusRequest.Builder(if (com.lumera.app.overlay.PlaybackSignal.current?.audioPassthrough == true) AudioManager.AUDIOFOCUS_GAIN_TRANSIENT else AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANT).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                .setOnAudioFocusChangeListener({ }, main).build()
            focus = r
            runCatching { am.requestAudioFocus(r) }
        } else {
            focus?.let { f -> runCatching { am.abandonAudioFocusRequest(f) } }
            focus = null
        }
    }

    // ── what it was asked to tell of ──

    private var bell: AssistBell? = null
    private var ringing: Job? = null

    /** Those that fell due while another one rang: each gets its turn. */
    private val waiting = ArrayDeque<AssistTimers.One>()
    private val turn = Runnable { waiting.removeFirstOrNull()?.let { due(it) } }
    /** What rang last and when: for "fem minuter till" and "snooza". */
    private var rang: Pair<AssistTimers.One, Long>? = null
    fun justRang(): AssistTimers.One? = rang?.takeIf { SystemClock.elapsedRealtime() - it.second < 15 * 60_000L }?.first

    private fun quiet() {
        ringing?.cancel()
        ringing = null
        bell?.stop()
        bell = null
        if (face is Face.Ringing) face = Face.None
        if (waiting.isNotEmpty()) { main.removeCallbacks(turn); main.postDelayed(turn, 900L) }
    }

    /** [t]'s time has come. */
    fun due(t: AssistTimers.One) {
        val c = box ?: return
        Log.i(TAG, "${t.kind} is due")
        // (one is in the middle of saying something: it waits its turn, a moment)
        if (face is Face.Listening || face is Face.Thinking) { main.postDelayed({ due(t) }, 2_500L); return }
        // (it was for when what plays is over, and that is not yet: it was paused on the way)
        if (t.atEnd) {
            scope.launch {
                val left = runCatching { AssistDo.left(c) }.getOrNull()
                val now = System.currentTimeMillis()
                if (left != null && now - t.from < 12 * 3_600_000L) AssistTimers.back(c, listOf(t.copy(at = now + left + 5_000L))) else due(t.copy(atEnd = false))
            }
            return
        }
        // (one reminder is still being read: the next comes after it)
        (face as? Face.Answer)?.reply?.takeIf { it.stays >= REMINDS_MS && SystemClock.uptimeMillis() - shownAt < 7_000L }?.let { main.postDelayed({ due(t) }, 7_200L - (SystemClock.uptimeMillis() - shownAt)); return }
        // (a wish kept until now: done as if it had just been said, and never in the way of one who speaks)
        if (t.kind == AssistTimers.Kind.Do) {
            scope.launch {
                runCatching { AssistDo.run(c, Understand.of(listOf(t.label.orEmpty() to 0f), withContext(Dispatchers.Default) { AssistLibrary.load(c) }, ZonedDateTime.now(), swedishBefore = t.swedish).copy(swedish = t.swedish), profile) }
                    .onSuccess { r -> if (!open) { if (r.undo != null) { lastUndo = r.undo; saidAt = SystemClock.uptimeMillis() }; show(r.copy(say = null)) } }.onFailure { Log.w(TAG, "a kept wish did not work", it) }
            }
            return
        }
        // (two at once: the second waits for the first)
        if (face is Face.Ringing) { waiting.addLast(t); return }
        rang = t to SystemClock.elapsedRealtime()
        // (somebody is waiting for it: a dark TV comes on, and goes dark again if nobody was there)
        val slept = !com.lumera.app.os.WakeTv.awake(c)
        if (slept) thread(name = "assist-wake") { com.lumera.app.os.WakeTv.fromPhone(c, "what it was asked to tell of") }
        val title = told(t)
        if (t.kind == AssistTimers.Kind.Remind) {
            com.lumera.app.os.OsNotices.add(c, Glyph.Bell, title, null)
            val saved = AssistPrefs.swedishBefore(c)
            if (saved != t.swedish) AssistPrefs.setSwedish(c, t.swedish)
            // (one soft bell, and the words only where one wants everything said: others may be in the room)
            ringing = scope.launch {
                if (slept) delay(WAKES_MS)
                lower(true)
                bell = AssistBell().also { it.start(rising = false, times = 1) }
                show(Reply(Glyph.Bell, title, if (t.swedish) "Påminnelse" else "Reminder", say = title, stays = REMINDS_MS))
                delay(2_600L)
                bell = null
                if (!speaking) lower(false)
                if (slept) { delay(60_000L); dark(c) }
            }
            return
        }
        quiet()
        hush()
        words = ""
        face = Face.Ringing(t)
        if (t.lit) scope.launch { AssistDo.dawn(c) }
        ringing = scope.launch {
            lower(true)
            bell = AssistBell().also { it.start(rising = t.kind == AssistTimers.Kind.Alarm) }
            delay(3_600L)
            if (AssistPrefs.talk(c, profile) != AssistTalk.Never && VoiceLink.here(c)) engine?.say(title, t.swedish, AssistPrefs.voice(c, profile))
            delay(if (t.kind == AssistTimers.Kind.Alarm) 5 * 60_000L else 75_000L)
            com.lumera.app.os.OsNotices.add(c, Glyph.Timer, title, null)
            // (from outside itself: what ends the ringing ends this)
            main.post { quiet(); lower(false); if (slept) dark(c) }
        }
    }

    /** It woke the TV and nobody came: dark again, as it was found. */
    private fun dark(c: Context) { if (!open && SystemClock.elapsedRealtime() - lastKey > 60_000L) { Log.i(TAG, "nobody came: dark again"); com.lumera.app.overlay.NeonOverlayService.current?.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN) } }
    /** A key was pressed, whichever (told from the keys' own thread). */
    @Volatile var lastKey = 0L

    internal fun told(t: AssistTimers.One): String = when (t.kind) {
        AssistTimers.Kind.Timer -> AssistWords.done(t.label, t.swedish)
        AssistTimers.Kind.Alarm -> AssistWords.forWhat(t.label) ?: if (t.swedish) "God morgon".takeIf { ZonedDateTime.now().hour in 4..10 } ?: "Alarm" else "Good morning".takeIf { ZonedDateTime.now().hour in 4..10 } ?: "Alarm"
        AssistTimers.Kind.Remind, AssistTimers.Kind.Do -> AssistWords.up(t.label.orEmpty())
    }

    /** OK or Back while it rings: it stops. OK on the remote's own button too. */
    fun stopRinging(): Boolean {
        if (face !is Face.Ringing) return false
        engine?.cancel()
        quiet()
        lower(false)
        return true
    }

    /** A game begins, or the memory is short: the voice gives back what it holds. */
    fun rest() {
        if (com.lumera.app.os.OsGames.inFront == null) return
        // (it is just saying that it starts it)
        if (open) main.postDelayed({ rest() }, 4_000L) else engine?.rest()
    }

    /** A game is over, or the voice went by itself: ready again at the first word. */
    fun warm() {
        val c = box ?: return
        if (!can) return
        if (missed) return learnSoon()
        if (mayWarm(c) && AssistPrefs.ready(c) && VoiceLink.here(c)) engine?.warm()
    }

    /** There is room for it now: no game, and memory to spare beside what it takes. */
    private fun mayWarm(c: Context): Boolean {
        if (com.lumera.app.os.OsGames.inFront != null) return false
        val m = android.app.ActivityManager.MemoryInfo()
        runCatching { c.getSystemService(android.app.ActivityManager::class.java).getMemoryInfo(m) }
        return !m.lowMemory && (m.totalMem < 6_000_000_000L || m.availMem > 2_000_000_000L)
    }

    /** The box runs short: what the voice holds is the most one thing can give back. */
    private val short: () -> Unit = { main.post { if (!open && !speaking) engine?.rest() } }

    /**
     * The one with voice [v] comes down and says who it is: as one is chosen in Settings, and for
     * any screen that lets somebody meet it (a new profile's start). Without the voice fetched yet
     * it comes all the same, and says it in writing.
     */
    fun meet(v: AssistVoice, swedish: Boolean) {
        if (!can) return
        work?.cancel(); hush(); pending = null
        engine?.cancel()
        Island.voice = v
        show(Reply(Glyph.Mic, if (swedish) "Hej, jag heter ${v.title}" else "Hi, I’m ${v.title}", if (swedish) "Ska vi se en film ikväll?" else "Shall we watch a film tonight?",
            say = if (swedish) "Hej, jag heter ${v.title}. Ska vi se en film ikväll?" else "Hi, I’m ${v.title}. Shall we watch a film tonight?", aloud = true, act = Act.Me), by = v)
    }

    /** How long what was meant last is still talked of. */
    private const val TALK_MS = 60_000L
    private const val REMINDS_MS = 20_000L
    private const val HOLD_MS = 420L
    private const val MEANT_MS = 700L
    private const val SLOW_MS = 10_000L
    /** How long a TV takes to show a picture after it was woken. */
    private const val WAKES_MS = 5_000L
}
