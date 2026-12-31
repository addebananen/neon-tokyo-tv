package com.lumera.app.jam

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToInt

/** One mode (a sound of the music app, or the OS's own Octave). */
internal data class JamMode(val index: Int, val key: String, val name: String, val what: String)

/** The meters as the panel draws them (dB, or 0-1 where said). */
internal data class JamMeters(
    val inPeakDb: Float = -120f,
    val outPeakDb: Float = -120f,
    val outRmsDb: Float = -120f,
    val limitDb: Float = 0f,
    val compDb: Float = 0f,
    val gate: Boolean = true,
    val duckDb: Float = 0f,
    val cpu: Float = 0f,
)

/** The tuner's note: its name, octave and how far off (cents); null when no clear note. */
/**
 * [Jam.pluckAsk]'s answer for the pluck at engine frame [onset]: [status] 1 its note was heard
 * ([note]), -1 no clear note before the next pluck or 450 ms (a muted or ghost note).
 */
internal class PluckNote(val onset: Long, val status: Int, val note: JamNote?)

internal data class JamNote(val name: String, val octave: Int, val cents: Float, val midi: Float, val hz: Float)

/** What the panel says needs doing (a one-line note under the header), or null. */
internal enum class JamProblem(val title: String, val detail: String) {
    NoCard("No sound card", "Plug the sound card or iRig adapter into USB"),
    Permission("Allow the cable input", "Press OK to let the bass mode hear the sound card"),
    Failed("The sound card didn’t start", "Unplug it, plug it back in and press OK"),
    Unplugged("Sound card unplugged", "Plug it back in to keep playing"),
    Bluetooth("Bluetooth is too slow to play along", "Pick the sound card or the TV in Output"),
    Clipping("Input too loud", "Turn the gain knob on the sound card down a little"),
    Feedback("Feedback caught", "Turned down a moment: step back from the speakers"),
}

/**
 * The bass and guitar mode, as the whole OS sees it: the engine, where its sound goes, the mode
 * playing, and what the panel, the Control Center tile, the Today card and the practice app read.
 * Everything here runs on the main thread; the engine works on its own audio thread.
 */
internal object Jam {
    private const val TAG = "NeonJam"
    private const val PREFS = "neon_os_jam"

    private val main = Handler(Looper.getMainLooper())
    /**
     * The engine's slow calls (opening and closing streams can wait up to a second; the tuner's
     * pitch search is ~1 ms), one at a time and in order, off the main thread, so the panel and
     * the Dojo never stutter. Results come back to the main thread.
     */
    private val work = java.util.concurrent.Executors.newSingleThreadExecutor { r -> Thread(r, "neon-jam").apply { isDaemon = true } }
    private val tuning = java.util.concurrent.atomic.AtomicBoolean(false)
    private val measuring = java.util.concurrent.atomic.AtomicBoolean(false)
    /** When the stream was started again after losing it (at most 3 in 30 s, then it says so). */
    private val restarts = ArrayDeque<Long>()
    private var handle = 0L
    private var app: Context? = null

    // ---- what everything draws from
    var live by mutableStateOf(false)
        private set
    var simulated by mutableStateOf(false)
        private set
    var guitar by mutableStateOf(false)
        private set
    /** The mode playing, an index into [modes]. */
    var mode by mutableStateOf(1)
        private set
    /** The instrument's level, dB (-40 to +6). */
    var levelDb by mutableStateOf(0f)
        private set
    /** YouTube's music under the instrument while it plays, 0-1. */
    var music by mutableStateOf(0.7f)
        private set
    /** The loudest any sample may ever be, dB (-24 to -1). */
    var ceilingDb by mutableStateOf(-6f)
        private set
    /** 0 headphones, 1 TV and small speakers, 2 hi-fi or a bass amp. */
    var speakers by mutableStateOf(1)
        private set
    var meters by mutableStateOf(JamMeters())
        private set
    var note by mutableStateOf<JamNote?>(null)
        private set
    var route by mutableStateOf<JamRoute?>(null)
        private set
    /** The delay from string to speaker, ms, once the card has said. */
    var latencyMs by mutableStateOf<Float?>(null)
        private set
    private val lat = FloatArray(5)
    private var latN = 0
    var problem by mutableStateOf<JamProblem?>(null)
        internal set
    /** A sound card or adapter is plugged in (the Today card offers to play). */
    var cardIn by mutableStateOf(false)
        private set
    /** Bumps with every setting change, for the panel's pedals and tone to redraw. */
    var version by mutableStateOf(0)
        private set
    /** The output the player picked (null: the sound card's own). */
    var outPick by mutableStateOf<OutKind?>(null)
        private set
    /**
     * Which of the card's inputs the instrument is on, kept per instrument: -1 by itself (on a card
     * with two, like a Scarlett 2i2, the bass on input 1 and the guitar on input 2), 0 both, 1, 2.
     */
    var inputPick by mutableStateOf(-1)
        private set
    /** The input's gain, dB (-12 to +24): an iRig on a headset adapter comes in far lower than a Scarlett. */
    var inGainDb by mutableStateOf(0f)
        private set
    /** "Set it for me" is listening (5 s of playing). */
    var leveling by mutableStateOf(false)
        private set
    /** How many inputs the card has: 2 on a Scarlett 2i2, 1 on an iRig through a headset adapter. */
    var inputs by mutableStateOf(1)
        private set

    private val params = FloatArray(JamP.COUNT)
    private const val HEADPHONE_CEILING = -12f

    val modes: List<JamMode> get() = if (guitar) guitarModes else bassModes
    val bassModes: List<JamMode> by lazy { load(false) }
    val guitarModes: List<JamMode> by lazy { load(true) }
    val current: JamMode? get() = modes.getOrNull(mode)

    private fun load(g: Boolean): List<JamMode> {
        if (!JamNative.available) return emptyList()
        return (0 until JamNative.nativePresetCount(g)).mapNotNull { i ->
            val p = JamNative.nativePresetInfo(g, i)?.split('\t') ?: return@mapNotNull null
            if (p.size < 3) null else JamMode(i, p[0], p[1], p[2])
        }
    }

    /** Ready the engine (OS only), its settings from last time, and the watch on sound cards. */
    fun init(context: Context) {
        if (app != null || !com.lumera.app.os.NeonOs.box || !JamNative.available) return
        val c = context.applicationContext
        app = c
        handle = JamNative.nativeCreate()
        val sp = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        guitar = sp.getBoolean("guitar", false)
        MyAxe.init(sp)
        mode = sp.getInt(if (guitar) "mode_g" else "mode_b", if (guitar) 0 else 1)
        levelDb = sp.getFloat("level", 0f)
        inGainDb = sp.getFloat("in_gain", 0f)
        music = sp.getFloat("music", 0.7f)
        ceilingDb = sp.getFloat("ceiling", -6f)
        outPick = sp.getString("out", null)?.let { n -> OutKind.values().firstOrNull { it.name == n } }
        speakers = speakersFor(outPick ?: OutKind.Card)
        inputPick = sp.getInt(if (guitar) "in_g" else "in_b", -1)
        applyMode()
        pushGlobals()
        cardIn = JamDevices.input(c) != null
        var first = true
        JamDevices.watch(c) { added ->
            // (the callback first lists what is already there: not a plug)
            if (first) { first = false; return@watch }
            // (a moment for what else was plugged in with it: a voice remote's dongle has its keys
            // a little after its microphone, and is known by them)
            main.removeCallbacks(cameIn)
            if (added) main.postDelayed(cameIn, 600L) else onDevices(false)
        }
        main.postDelayed({ first = false }, 1_500L)
        JamDebug.register(c)
        watchScreen(c)
        JamSong.init(c, handle)
        JamWidgets.publish()
    }

    /** The bass stopped with the TV: it starts again with it (the card still plugged in). */
    private var backWithScreen = false
    private val screenBack = Runnable {
        val c = app ?: return@Runnable
        if (!backWithScreen) return@Runnable
        backWithScreen = false
        if (cardIn && !live) start(c, "the TV is on again")
    }

    /**
     * The TV off ends the playing (the card, the amp and the microphone service ran all night,
     * hum and all); on again it comes back, once the sound's way out has woken too.
     */
    private fun watchScreen(c: Context) {
        val receiver = object : android.content.BroadcastReceiver() {
            override fun onReceive(context: Context, intent: android.content.Intent) {
                main.removeCallbacks(screenBack)
                if (intent.action == android.content.Intent.ACTION_SCREEN_OFF) {
                    if (live && !simulated || starting) { backWithScreen = true; stop("the TV went off") }
                } else if (backWithScreen) main.postDelayed(screenBack, 1_500L)
            }
        }
        runCatching {
            c.registerReceiver(receiver, android.content.IntentFilter(android.content.Intent.ACTION_SCREEN_OFF).apply { addAction(android.content.Intent.ACTION_SCREEN_ON) }, null, main)
        }.onFailure { Log.w(TAG, "screen", it) }
    }

    /** Runs [block] on the engine's own thread (heavy reads off the main thread). */
    internal fun onEngine(block: () -> Unit) = work.execute(block)

    private fun prefs() = app?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** A card's stream is being opened (on the engine's thread); each open has its token. */
    private var starting by mutableStateOf(false)
    /**
     * Play was pressed (or the card plugged in) and its sound is on the way, up to a second: every
     * surface shows it as playing from the press ("Starting · Warm", Stop on the button), and
     * goes back, saying why, if it can't.
     */
    val waking: Boolean get() = starting && !live
    /** The opening is on the engine's thread now ([starting] is also the wait for the service). */
    private var opening = false
    private var startToken = 0
    /** A lost stream is being opened again (the service and the "Live" stay). */
    private var recovering = false
    /** How many times a sound card's stream was opened: another count, another clock (Bass Dojo's grooves). */
    @Volatile var runs = 0
        private set

    // ---------------------------------------------------------------- start and stop

    /**
     * Plays: asks for the cable input once if needed (a small dialog over what is on screen),
     * then the sound card through the engine. [why] goes to the log.
     */
    fun start(context: Context, why: String) {
        init(context)
        val c = app ?: return
        if (live && !simulated) return
        if (starting) return
        // (the demo gives way to a real card)
        if (simulated) stop("a sound card instead of the demo")
        if (c.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            problem = JamProblem.Permission
            JamAllowActivity.ask(c)
            return
        }
        backWithScreen = false
        val r = JamDevices.route(c, outPick)
        route = r
        if (r.input == null) {
            problem = JamProblem.NoCard
            JamWidgets.publish()
            return
        }
        // (the last try's trouble is over: this one shows from the press)
        problem = null
        Log.i(TAG, "start ($why): ${r.inName} -> ${r.outName}")
        // (never into a click left on by whoever played before)
        set(JamP.METRO_ON, 0f)
        // (until the service has opened it: a second start, a second plug event, waits)
        starting = true
        JamWidgets.publish()
        JamService.start(c)
    }

    /** For the CI's pictures: a card on its way that never comes (Stop takes it back). */
    internal fun wakeForPictures() {
        if (live) return
        problem = null
        starting = true
        JamWidgets.publish()
    }

    /**
     * Called by [JamService] once it is in the foreground: opens the card (on the engine's own
     * thread), then [done] on the main thread with whether it plays. An opening that a stop or a
     * newer opening overtook never answers: its "no" would stop the one that took its place.
     */
    internal fun engineUp(done: (Boolean) -> Unit = {}) {
        val c = app ?: return done(false)
        val r = route ?: JamDevices.route(c, outPick).also { route = it }
        val h = handle
        // the new output's speakers and ceiling before its stream opens (headphones never get a
        // moment of the last output's level)
        speakers = speakersFor(r.outKind, r.output)
        pushGlobals()
        // (a stop while it opens wins: the stream it opened is closed again)
        val token = ++startToken
        starting = true
        opening = true
        work.execute {
            val code = JamNative.nativeStart(h, r.input?.id ?: 0, r.output?.id ?: 0, 48_000, true)
            val err = if (code != 0) JamNative.nativeLastError(h) else null
            val info = IntArray(12)
            if (code == 0) JamNative.nativeDeviceInfo(h, info)
            main.post {
                if (token != startToken) {
                    // stopped while it opened (closed again), or a newer opening took its place
                    // (that one closed this stream itself: nothing to do)
                    Log.i(TAG, "stopped while it started")
                    if (code == 0 && !starting) work.execute { JamNative.nativeStop(h) }
                    return@post
                }
                starting = false
                opening = false
                recovering = false
                if (code != 0) {
                    Log.w(TAG, "the card didn't start: $err")
                    problem = JamProblem.Failed
                    JamWidgets.publish()
                    // (nothing plays: no microphone service left in the front for it)
                    if (!live) JamService.stop(c)
                    done(false)
                    return@post
                }
                live = true
                runs++
                simulated = false
                playedAt = SystemClock.uptimeMillis()
                // the card's own inputs (a shared stream always opens two, even on a mono adapter)
                val hw = r.input?.channelCounts?.maxOrNull() ?: 0
                inputs = if (hw >= 2 || (hw == 0 && info[1] >= 2 && r.input?.productName?.toString()?.contains("2i2", true) == true)) 2 else if (hw == 0) info[1].coerceIn(1, 2) else 1
                applyInput()
                Log.i(TAG, "inputs $inputs, listening to ${inputName(inputNow())}")
                problem = if (r.outKind.tooSlow) JamProblem.Bluetooth else null
                announce()
                directMonitorTip(r.input?.productName?.toString())
                musicBus(true)
                poll()
                JamWidgets.publish()
                done(true)
            }
        }
    }

    /** The service could not come to the front (Android can refuse a microphone service): said. */
    internal fun serviceFailed() {
        starting = false
        opening = false
        // (an older stream still open with nothing to play it for)
        val h = handle
        if (!live) work.execute { JamNative.nativeStop(h) }
        problem = JamProblem.Failed
        JamWidgets.banner("Bass couldn’t start", "Open Bass in Control Center to start it")
        JamWidgets.publish()
    }

    /**
     * Plays with no card: the engine on its own clock, the test source as the instrument (1 the
     * bass riff, 2 the guitar riff, 3 notes asked for). For the CI's pictures and the demo.
     */
    fun startSim(context: Context, source: Int) {
        init(context)
        if (app == null) return
        val h = handle
        if (live) work.execute { JamNative.nativeStop(h) }
        set(JamP.TEST_SOURCE, source.toFloat())
        work.execute { JamNative.nativeStartSim(h, 48_000) }
        route = JamRoute(null, null, "Demo bass", "TV", OutKind.Tv)
        live = true
        simulated = true
        problem = null
        latencyMs = 9.8f
        announce()
        musicBus(true)
        poll()
        JamWidgets.publish()
        Log.i(TAG, "simulated, source $source")
    }

    /** Stops playing (the panel's Stop, an unplug); YouTube gets its sound back. */
    fun stop(why: String) {
        if (!live && !starting) return
        Log.i(TAG, "stop ($why)")
        MyAxe.keepPlayed()
        startToken++
        starting = false
        opening = false
        recovering = false
        val h = handle
        // (the engine fades out over a few ms before the stream ends: no step, no pop)
        work.execute { JamNative.nativeStop(h) }
        if (simulated) set(JamP.TEST_SOURCE, 0f)
        live = false
        simulated = false
        meters = JamMeters()
        note = null
        latencyMs = null
        latN = 0
        logged.fill(0L)
        musicBus(false)
        app?.let { JamService.stop(it) }
        JamWidgets.publish()
    }

    private val cameIn = Runnable { onDevices(true) }

    private fun onDevices(added: Boolean) {
        val c = app ?: return
        val had = cardIn
        cardIn = JamDevices.input(c) != null
        if (added && cardIn && !had) {
            // (a USB microphone with no way out may be anything: offered, never live by itself)
            val sure = JamDevices.surelyInstrument(c)
            Log.i(TAG, "a sound card came${if (sure) "" else ", maybe a plain microphone"}")
            if (auto && sure && (!live || simulated)) start(c, "plugged in")
            else JamWidgets.banner("Sound card connected", "Open Bass in Control Center to play")
        }
        if (!cardIn) backWithScreen = false
        if (!added && !cardIn && live && !simulated) {
            stop("unplugged")
            problem = JamProblem.Unplugged
            JamWidgets.banner(JamProblem.Unplugged.title, "Bass stopped · YouTube plays as before")
        }
        // (the card gone: YouTube kept on the bass's output goes back to Android's own choice)
        if (!added && !cardIn && !live) runCatching { com.lumera.app.youtube.YtPlayback.setAudioOutput(null) }
        JamWidgets.publish()
    }

    // ---------------------------------------------------------------- modes and settings

    /** Plays by itself when a sound card is plugged in (the panel's Output page turns it off). */
    val auto: Boolean get() { version; return prefs()?.getBoolean("auto", true) != false }

    fun pickAuto(on: Boolean) {
        prefs()?.edit()?.putBoolean("auto", on)?.apply()
        version++
    }

    fun pickInstrument(g: Boolean) {
        if (g == guitar) return
        guitar = g
        prefs()?.edit()?.putBoolean("guitar", g)?.apply()
        mode = prefs()?.getInt(if (g) "mode_g" else "mode_b", if (g) 0 else 1) ?: 0
        inputPick = prefs()?.getInt(if (g) "in_g" else "in_b", -1) ?: -1
        applyMode()
        applyInput()
        announce()
        JamWidgets.publish()
    }

    /** The input listened to now: 0 both, 1, 2 (see [inputPick]). */
    fun inputNow(): Int = when {
        inputs < 2 -> 1
        inputPick >= 0 -> inputPick
        else -> if (guitar) 2 else 1
    }

    fun inputName(i: Int) = when (i) { 1 -> "input 1"; 2 -> "input 2"; else -> "both inputs" }

    /** The panel's Input choice for this instrument (-1 by itself). */
    fun pickInput(i: Int) {
        inputPick = i
        prefs()?.edit()?.putInt(if (guitar) "in_g" else "in_b", i)?.apply()
        applyInput()
    }

    private fun applyInput() {
        set(JamP.IN_CHANNEL, inputNow().toFloat())
        version++
    }

    fun pickMode(i: Int) {
        if (i !in modes.indices) return
        mode = i
        prefs()?.edit()?.putInt(if (guitar) "mode_g" else "mode_b", i)?.apply()
        applyMode()
        announce()
        JamWidgets.publish()
    }

    /** The mode's own board, then what the player changed on it last time. */
    private fun applyMode() {
        if (handle == 0L) return
        JamNative.nativeApplyPreset(handle, guitar, mode)
        val tw = tweaks()
        for ((i, v) in tw) JamNative.nativeSetParam(handle, i, v)
        JamNative.nativeGetAll(handle, params)
        version++
    }

    private fun tweakKey() = "tw_${if (guitar) "g" else "b"}_${current?.key ?: mode}"

    private fun tweaks(): Map<Int, Float> = prefs()?.getString(tweakKey(), null)?.split(';')?.mapNotNull {
        val kv = it.split('=')
        val i = kv.getOrNull(0)?.toIntOrNull()
        val v = kv.getOrNull(1)?.toFloatOrNull()
        if (i == null || v == null) null else i to v
    }?.toMap().orEmpty()

    /** The current mode differs from how it comes (the panel offers Reset). */
    val changed: Boolean get() { version; return tweaks().isNotEmpty() }

    /** A pedal or tone change on the current mode, kept for it. */
    fun tweak(i: Int, v: Float) {
        if (handle == 0L) return
        JamNative.nativeSetParam(handle, i, v)
        JamNative.nativeGetAll(handle, params)
        val tw = tweaks().toMutableMap()
        tw[i] = params[i]
        prefs()?.edit()?.putString(tweakKey(), tw.entries.joinToString(";") { "${it.key}=${it.value}" })?.apply()
        version++
    }

    fun resetMode() {
        prefs()?.edit()?.remove(tweakKey())?.apply()
        applyMode()
    }

    fun param(i: Int): Float { version; return params.getOrElse(i) { 0f } }
    fun on(i: Int): Boolean = param(i) > 0.5f

    fun setLevel(db: Float) {
        levelDb = db.coerceIn(-40f, 6f)
        prefs()?.edit()?.putFloat("level", levelDb)?.apply()
        set(JamP.LEVEL_DB, levelDb)
    }

    fun changeMusic(v: Float) {
        music = v.coerceIn(0f, 1f)
        prefs()?.edit()?.putFloat("music", music)?.apply()
        if (live) musicBus(true)
    }

    fun setInGain(db: Float) {
        inGainDb = db.coerceIn(-12f, 24f)
        prefs()?.edit()?.putFloat("in_gain", inGainDb)?.apply()
        set(JamP.IN_GAIN_DB, inGainDb)
    }

    /**
     * Sets the input's gain from 5 s of playing: its loudest pluck lands at -12 dB, where the
     * modes are matched in loudness and the tuner and the Dojo's ear hear best.
     */
    fun autoLevel() {
        if (!live || leveling) return
        leveling = true
        var peak = -120f
        val until = SystemClock.uptimeMillis() + 5_000L
        main.post(object : Runnable {
            override fun run() {
                if (!live) { leveling = false; return }
                peak = maxOf(peak, meters.inPeakDb)
                if (SystemClock.uptimeMillis() < until) { main.postDelayed(this, 50L); return }
                leveling = false
                if (peak < -60f) {
                    JamWidgets.banner("Nothing heard", "Play while it listens · check the cable")
                    return
                }
                setInGain(-12f - peak)
                Log.i(TAG, "input level set: peak ${"%.1f".format(peak)} dB, gain ${"%.1f".format(inGainDb)} dB")
                JamWidgets.banner("Input level set", "${if (inGainDb >= 0) "+" else ""}${inGainDb.roundToInt()} dB on the way in")
            }
        })
    }

    fun setCeiling(db: Float) {
        ceilingDb = db.coerceIn(-24f, -1f)
        prefs()?.edit()?.putFloat("ceiling", ceilingDb)?.apply()
        set(JamP.CEILING_DB, ceilingNow)
        if (live) musicBus(true)
    }

    /**
     * The loudest it may be now: the ceiling, and never over -12 dB into headphones (a sound
     * card's headphone amp is loud, and ears are closer than speakers).
     */
    val ceilingNow: Float get() = if (speakers == 0) minOf(ceilingDb, HEADPHONE_CEILING) else ceilingDb

    /** The speakers on the output playing now (kept for each output: the hi-fi's setting never follows to the TV). */
    fun changeSpeakers(s: Int) {
        speakers = s.coerceIn(0, 2)
        val kind = route?.outKind ?: outPick ?: OutKind.Card
        val ed = prefs()?.edit()
        ed?.putInt("speakers_${kind.name}", speakers)
        route?.output?.let { d -> speakerKey(kind, d)?.let { ed?.putInt(it, speakers) } }
        ed?.apply()
        set(JamP.SPEAKERS, speakers.toFloat())
        set(JamP.CEILING_DB, ceilingNow)
        if (live) musicBus(true)
    }

    /** An output's speakers: as set there, else small speakers (a TV, a jack, Bluetooth are never told they are a hi-fi). */
    private fun speakersFor(kind: OutKind, out: android.media.AudioDeviceInfo? = null): Int {
        val p = prefs() ?: return 1
        out?.let { d -> speakerKey(kind, d)?.let { k -> if (p.contains(k)) return p.getInt(k, 1) } }
        // a headset adapter or headphones: headphones until told otherwise (never a hi-fi's level
        // into the ears because another card was a hi-fi)
        if (out?.type in HEADSET_OUTS) return 0
        return p.getInt("speakers_${kind.name}", if (kind == OutKind.Card) p.getInt("speakers", 1) else 1)
    }

    /** Each output device keeps its own speakers (the Scarlett's monitors, the iRig adapter's headphones). */
    private fun speakerKey(kind: OutKind, d: android.media.AudioDeviceInfo): String? {
        val name = d.productName?.toString()?.lowercase()?.filter { it.isLetterOrDigit() }?.take(24)
        return if (name.isNullOrEmpty()) null else "speakers_${kind.name}_${d.type}_$name"
    }

    private val HEADSET_OUTS = setOf(
        android.media.AudioDeviceInfo.TYPE_USB_HEADSET,
        android.media.AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
        android.media.AudioDeviceInfo.TYPE_WIRED_HEADSET,
        26, // TYPE_BLE_HEADSET
    )

    fun pickOutput(context: Context, k: OutKind) {
        // (OK pressed twice on the one it plays on already: nothing to open again)
        if (outPick == k && (live || starting) && !simulated && route?.outKind == k) return
        outPick = k
        prefs()?.edit()?.putString("out", k.name)?.apply()
        // (a new output means a new stream: the sound fades and comes back on the new one)
        // (picked while the first stream still opens: that one is overtaken, this one plays; still
        // waiting for the service, it opens on the new one by itself)
        if ((live || opening) && !simulated) {
            val h = handle
            work.execute { JamNative.nativeStop(h) }
            route = JamDevices.route(context, k)
            engineUp { ok -> if (!ok) stop("output change failed") }
        } else {
            route = JamDevices.route(context, k)
            speakers = speakersFor(k, route?.output)
            pushGlobals()
        }
    }

    /** Settings any engine run keeps (they live in the engine across streams too). */
    private fun pushGlobals() {
        set(JamP.IN_GAIN_DB, inGainDb)
        set(JamP.LEVEL_DB, levelDb)
        set(JamP.CEILING_DB, ceilingNow)
        set(JamP.SPEAKERS, speakers.toFloat())
    }

    /** One engine setting, as it is (no tweak kept): the practice app's metronome, monitor, test notes. */
    fun set(i: Int, v: Float) {
        if (handle == 0L) return
        JamNative.nativeSetParam(handle, i, v)
        params[i] = v
    }

    // ---------------------------------------------------------------- what the practice app reads

    fun frame(): Long = if (handle == 0L) 0L else JamNative.nativeFrame(handle)
    fun sampleRate(): Float = if (handle == 0L) 48_000f else JamNative.nativeSampleRate(handle)
    fun roundTripFrames(): Int = if (handle == 0L) 0 else JamNative.nativeRoundTrip(handle)
    fun grid(out: DoubleArray) { if (handle != 0L) JamNative.nativeGrid(handle, out) }
    fun restartClick() { if (handle != 0L) JamNative.nativeRestartClick(handle) }
    fun onsets(cursor: LongArray, frames: LongArray, dbs: FloatArray): Int = if (handle == 0L) 0 else JamNative.nativeOnsets(handle, cursor, frames, dbs)
    fun testNote(midi: Float, atFrame: Long): Boolean = handle != 0L && JamNative.nativeTestNote(handle, midi, atFrame)
    /** Drops the demo's notes still to come (a lesson left before its demo had played them all). */
    fun testClear() { if (handle != 0L) JamNative.nativeTestClear(handle) }
    /** Bass Dojo's other player: eight bars kept, and played back beside the bass. */
    fun tapeRecord(from: Long, len: Int): Boolean = handle != 0L && JamNative.nativeTapeRecord(handle, from, len)
    fun tapeRead(out: ShortArray): Int = if (handle == 0L) 0 else JamNative.nativeTapeRead(handle, out)
    fun tapeLoad(data: ShortArray, n: Int): Int = if (handle == 0L) 0 else JamNative.nativeTapeLoad(handle, data, n)
    fun tapePlay(from: Long, gain: Float) { if (handle != 0L) JamNative.nativeTapePlay(handle, from, gain) }
    fun tapeStop() { if (handle != 0L) JamNative.nativeTapeStop(handle) }
    fun curve(freqs: FloatArray, out: FloatArray) { if (handle != 0L) JamNative.nativeCurve(handle, freqs, out) }

    private val tunerOut = FloatArray(4)

    /** The tuner, read on the engine's thread; [note] and [reads] change on the main thread when it has. */
    private fun tuneLater() {
        if (!tuning.compareAndSet(false, true)) return
        val h = handle
        val lo = if (guitar) 70f else 28f
        val hi = if (guitar) 1400f else 450f
        work.execute {
            val out = FloatArray(4)
            JamNative.nativeTuner(h, lo, hi, out)
            main.post {
                tuning.set(false)
                if (!live) return@post
                note = if (out[0] > 0f && out[2] >= 0.88f) noteOf(out[1], out[0]) else null
                reads++
            }
        }
    }

    private val pluckBusy = java.util.concurrent.atomic.AtomicBoolean(false)
    private val pluckDone = java.util.concurrent.ConcurrentLinkedQueue<PluckNote>()

    /**
     * Asks the notes of the plucks that started at engine frames [onsets] (the first [n], oldest
     * first), on the engine's thread (the pitch search is too heavy for the main thread): each
     * one read from what rang after it only, out of the engine's kept history, so an ask that
     * comes late (a slow frame) loses nothing. The answers come out of [pluckTake] a moment
     * later, in order, up to the first pluck not played long enough yet. An ask while one runs
     * is dropped (the next one asks again).
     */
    fun pluckAsk(onsets: LongArray, n: Int, lo: Float, hi: Float) {
        if (handle == 0L || !live || n <= 0) return
        if (!pluckBusy.compareAndSet(false, true)) return
        val h = handle
        val ask = onsets.copyOf(n)
        work.execute {
            try {
                val out = FloatArray(4)
                for (o in ask) {
                    JamNative.nativePluckPitch(h, o, lo, hi, out)
                    val status = out[0].toInt()
                    if (status == 0) break
                    pluckDone.add(PluckNote(o, status, if (status == 1) noteOf(out[2], out[1]) else null))
                }
            } finally {
                pluckBusy.set(false)
            }
        }
    }

    /** The next answer of [pluckAsk], or null. */
    fun pluckTake(): PluckNote? = pluckDone.poll()

    /** The tuner now (also fills [note]); between the instrument's lowest and highest. */
    fun tune(): JamNote? {
        if (handle == 0L || !live) return null
        val lo = if (guitar) 70f else 28f
        val hi = if (guitar) 1400f else 450f
        JamNative.nativeTuner(handle, lo, hi, tunerOut)
        val hz = tunerOut[0]
        val clarity = tunerOut[2]
        val n = if (hz > 0f && clarity >= 0.88f) noteOf(tunerOut[1], hz) else null
        note = n
        reads++
        return n
    }

    /** How many times the tuner has been read (the practice app counts new readings by it). */
    @Volatile var reads = 0L
        private set

    // ---------------------------------------------------------------- the readings, while playing

    private val m = FloatArray(JamP.M_COUNT)
    private val counters = LongArray(JamP.C_COUNT)
    private val measure = FloatArray(4)
    private var seenHowl = -1L
    private var seenClip = -1L
    /** The stream's troubles as last logged (xruns, drift skips, bad samples, clamps) and when. */
    private val logged = LongArray(4)
    private var loggedAt = 0L
    private var lastMeasure = 0L
    private var polling = false
    /** The panel or the practice app is watching: the meters run at 30 a second, otherwise 8. */
    @Volatile var watching = 0
    /** When a note was last heard (or the playing began), and how many there were. */
    private var playedAt = 0L
    private var seenOnsets = -1L
    private var wearDue = false
    private const val REST_AFTER_MS = 30 * 60_000L

    /** Someone plays: a note within the last [ms] (Home's quiet clock waits for that, not for a card left in). */
    fun playedWithin(ms: Long): Boolean = live && (simulated || SystemClock.uptimeMillis() - playedAt < ms)

    private fun poll() {
        if (polling) return
        polling = true
        main.post(object : Runnable {
            override fun run() {
                if (!live) { polling = false; return }
                read()
                main.postDelayed(this, if (watching > 0) 33L else 125L)
            }
        })
    }

    private fun read() {
        JamNative.nativeMeters(handle, m)
        fun db(v: Float) = if (v <= 1e-6f) -120f else 20f * kotlin.math.log10(v)
        meters = JamMeters(db(m[JamP.M_IN_PEAK]), db(m[JamP.M_OUT_PEAK]), m[JamP.M_OUT_RMS_DB], -m[JamP.M_LIMIT_DB], -m[JamP.M_COMP_DB], m[JamP.M_GATE] > 0.5f, m[JamP.M_DUCK_DB], m[JamP.M_CPU])
        if (watching > 0) tuneLater()
        val st = JamNative.nativeState(handle)
        if (!simulated && !recovering && !starting && (st and JamP.S_DISCONNECTED != 0 || st and JamP.S_ERROR != 0)) {
            // (a stream lost: once more on the same card, or stop if it is gone)
            val c = app
            val t = SystemClock.uptimeMillis()
            while (restarts.isNotEmpty() && t - restarts.first() > 30_000L) restarts.removeFirst()
            when {
                c == null || JamDevices.input(c) == null -> { stop("stream lost"); problem = JamProblem.Unplugged }
                // (a flaky cable or hub: three tries, then it says so instead of clicking on and on)
                restarts.size >= 3 -> { stop("stream lost"); problem = JamProblem.Failed; JamWidgets.banner(JamProblem.Failed.title, JamProblem.Failed.detail); JamWidgets.publish() }
                else -> {
                    // opened again in place: the microphone service stays in the front (Android
                    // may refuse to start it again from the background)
                    restarts.addLast(t)
                    recovering = true
                    Log.i(TAG, "stream lost: opening it again")
                    val h = handle
                    work.execute { JamNative.nativeStop(h) }
                    route = JamDevices.route(c, outPick)
                    main.postDelayed({ if (recovering && live) engineUp { ok -> if (!ok) stop("couldn’t open it again") } }, 400L)
                }
            }
            return
        }
        JamNative.nativeCounters(handle, counters)
        val howl = counters[JamP.C_HOWL]
        if (seenHowl >= 0 && howl > seenHowl) {
            problem = JamProblem.Feedback
            JamWidgets.banner(JamProblem.Feedback.title, "Turned down for a moment")
            main.postDelayed({ if (problem == JamProblem.Feedback) problem = null }, 6_000L)
        }
        seenHowl = howl
        val clip = counters[JamP.C_IN_CLIP]
        if (seenClip >= 0 && clip > seenClip + 40 && problem == null) {
            problem = JamProblem.Clipping
            main.postDelayed({ if (problem == JamProblem.Clipping) problem = null }, 8_000L)
        }
        seenClip = clip
        val now = SystemClock.uptimeMillis()
        // put down and forgotten: half an hour without a note and the card rests (it said how to
        // play on), instead of an open amp in an empty room
        val plucks = counters[JamP.C_ONSETS]
        if (plucks != seenOnsets) {
            // (the time between plucks while it is being played: what the instrument remembers)
            if (!simulated && seenOnsets >= 0L) MyAxe.played(guitar, (now - playedAt).coerceIn(0L, 6_000L))
            seenOnsets = plucks; playedAt = now
            wearDue = !simulated
        }
        // (the neck wears where it is played: the pluck's note once the tuner has settled on it)
        if (wearDue && now - playedAt > 110L) { wearDue = false; note?.let { MyAxe.touched(guitar, it.midi.roundToInt()) } }
        if (!simulated && now - playedAt > REST_AFTER_MS) {
            stop("no note for half an hour")
            JamWidgets.banner("${if (guitar) "Guitar" else "Bass"} rests", "No note for half an hour · play again in Control Center", holdMs = 6_000L)
            return
        }
        // (the stream's troubles in the log as they grow, at most every 5 s: what a crackle was)
        if (now - loggedAt > 5_000L) {
            val t = longArrayOf(counters[JamP.C_XRUNS], counters[JamP.C_DRIFT], counters[JamP.C_BAD], counters[JamP.C_CLAMPED])
            if (t.indices.any { t[it] > logged[it] }) {
                Log.w(TAG, "stream: xruns ${t[0]} (+${t[0] - logged[0]}), drift skips ${t[1]} (+${t[1] - logged[1]}), bad samples ${t[2]}, clamped ${t[3]}")
                t.copyInto(logged)
            }
            loggedAt = now
        }
        if (!simulated && now - lastMeasure > 1_000L && measuring.compareAndSet(false, true)) {
            lastMeasure = now
            val h = handle
            work.execute {
                val m = FloatArray(4)
                JamNative.nativeMeasure(h, m)
                main.post {
                    measuring.set(false)
                    // string to speaker: the card's way in and out, the engine's 1 ms look-ahead
                    // (the median of the last five reads: one read off a timestamp's jitter never shows)
                    if (live && m[0] >= 0f && m[1] >= 0f) {
                        lat[latN % lat.size] = m[0] + m[1] + 1f
                        latN++
                        val got = lat.copyOf(minOf(latN, lat.size)).sorted()
                        val med = got[got.size / 2]
                        val shown = latencyMs
                        // (and it moves only by a whole millisecond: no flicker between 9 and 10)
                        if (shown == null || abs(med - shown) >= 1f) latencyMs = med
                    }
                }
            }
        }
    }

    // ---------------------------------------------------------------- YouTube and the OS around it

    /** YouTube's music a little under the instrument, on the same speakers, while it plays. */
    private fun musicBus(on: Boolean) {
        runCatching {
            if (on) {
                // the music and the instrument together stay under full scale (the mixer would
                // clip): the slider's 100 % is the most there is room for over the ceiling
                // (a high ceiling leaves YouTube little: at -1 dB a whisper, never a clip)
                val room = (0.95f - 10f.pow(ceilingNow / 20f)).coerceIn(0.05f, 1f)
                com.lumera.app.youtube.YtPlayback.setMusicLevel(music * room)
                // YouTube on the same output as the instrument, whichever it is (with a sound
                // card plugged in, Android would otherwise send it there even with the bass on the TV)
                com.lumera.app.youtube.YtPlayback.setAudioOutput(route?.output)
            } else {
                com.lumera.app.youtube.YtPlayback.setMusicLevel(1f)
                // (YouTube stays where it played with the bass, the TV or headphones: with a card
                // plugged in Android would move it onto the card the moment the bass stops; let go
                // once the card goes)
                val r = route
                val keep = if (r != null && r.outKind != OutKind.Card && cardIn) r.output else null
                com.lumera.app.youtube.YtPlayback.setAudioOutput(keep)
            }
        }.onFailure { Log.w(TAG, "YouTube's level", it) }
    }

    /**
     * The first time a Focusrite card plays: its Direct Monitor sends the dry bass straight to the
     * speakers too (heard twice, the second time without the amp), so say to turn it off. Once
     * per card, after the mode's own banner.
     */
    private fun directMonitorTip(card: String?) {
        if (card == null || !(card.contains("Scarlett", true) || card.contains("Focusrite", true))) return
        val p = prefs() ?: return
        val key = "tip_dm_" + card.lowercase().filter { it.isLetterOrDigit() }.take(24)
        if (p.getBoolean(key, false)) return
        p.edit().putBoolean(key, true).apply()
        main.postDelayed({
            JamWidgets.banner("Turn Direct Monitor off", "On the ${card.trim()}: else you hear the bass twice", holdMs = 6_000L)
        }, 2_600L)
    }

    private fun announce() {
        if (!live) return
        val name = current?.name ?: return
        JamWidgets.flash("${if (guitar) "Guitar" else "Bass"} · $name", mode)
    }

    private val NAMES = arrayOf("C", "C♯", "D", "D♯", "E", "F", "F♯", "G", "G♯", "A", "A♯", "B")

    fun noteOf(midi: Float, hz: Float): JamNote {
        val r = midi.roundToInt()
        return JamNote(NAMES[((r % 12) + 12) % 12], r / 12 - 1, ((midi - r) * 100f).let { if (abs(it) < 0.05f) 0f else it }, midi, hz)
    }
}
