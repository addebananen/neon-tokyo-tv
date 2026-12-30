package com.lumera.app.youtube

import android.os.SystemClock
import android.util.Log
import android.view.KeyEvent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Calendar

private const val HOUR = 3_600_000L

/**
 * Whether to ask: [idle] with no key, [place] into what plays. At the start of a video that
 * followed by itself after three hours (an hour and a half at night), never in the middle of one
 * before four; music only at night.
 */
internal fun nightDue(idle: Long, place: Long, night: Boolean, song: Boolean, live: Boolean): Boolean = when {
    song -> night && idle >= 3 * HOUR
    idle >= 4 * HOUR -> true
    live || place > 3 * 60_000L -> false
    else -> idle >= if (night) 3 * HOUR / 2 else 3 * HOUR
}

/** The hours when the player's deck offers the sleep timer itself. */
internal fun isBedtime(hour: Int): Boolean = hour >= 22 || hour < 5

/** The hours when no key for long means asleep. */
internal fun isNight(hour: Int): Boolean = hour >= 23 || hour < 6

/**
 * Neon Tokyo OS: someone fell asleep in front of YouTube. Videos that follow on by themselves for
 * hours with no key pressed ask "Still watching?"; no answer in a minute fades the sound, pauses,
 * turns the screen black and the box off a minute later. Continue watching then holds the place
 * where a key was last pressed, not where the night ended, and the first key after it offers
 * both (gap critic, 25 Dec: the TV played on to a sleeping sofa, and the morning's Continue
 * watching was four videos too far on). The sleep timer's end goes black the same way, and its
 * last minute offers fifteen more.
 */
internal object YtNight {
    enum class Kind { Still, Timer, Where, Live }

    /** A question over what plays: its [choices], the one lit, and when it is over (uptime; 0: it waits). */
    data class Card(val kind: Kind, val title: String, val line: String, val choices: List<String>, val pick: Int = 0, val until: Long = 0L)

    private val _card = MutableStateFlow<Card?>(null)
    val card: StateFlow<Card?> = _card.asStateFlow()

    /** The screen black, what played paused behind it. */
    private val _dark = MutableStateFlow(false)
    val dark: StateFlow<Boolean> = _dark.asStateFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var job: Job? = null

    /** The last key pressed, and what played then, how far in. */
    private var keyAt = SystemClock.elapsedRealtime()
    private var seen: YtVideo? = null
    /** (-1: begun by that key and not playing yet: where it goes on from comes with the picture) */
    private var seenMs = 0L
    /** The music as it was at that key, its song and all that waited, and how far in. */
    private var music: YtSession.Kept? = null
    private var musicMs = 0L
    /** When it was kept so: a key elsewhere on the box since says it is not where one fell asleep. */
    private var musicAt = 0L
    /** What has begun by itself since. */
    private val began = LinkedHashSet<String>()
    private var lastId: String? = null
    /** Slept through: their places are not kept while they stand paused ([keepsNoPlace]). */
    private var slept: Set<String> = emptySet()
    /** A key whose press was taken here: its release is too. */
    private var taken = 0
    private var musicDue = false
    private var timerSaid: YtPlayback.Sleep? = null
    /** The sound on its way down: a key now is someone awake after all. */
    private var fading = false

    private var answerMs = 60_000L
    private var apartMs = 10 * 60_000L
    private var turnsOff = true

    /** The last key pressed anywhere on the box ([boxKey]). */
    @Volatile private var boxAt = 0L

    private fun idle() = SystemClock.elapsedRealtime() - maxOf(keyAt, boxAt)

    /** A key of the remote's, on Home or in another app ([com.lumera.app.overlay.NeonOverlayService]; not on the main thread). */
    fun boxKey() { boxAt = SystemClock.elapsedRealtime() }

    /** The remote's own last key with YouTube in front: a phone's word says someone is awake ([someone]), not that the remote is in a hand. */
    private var remoteAt = SystemClock.elapsedRealtime()

    /** How long the remote has been let be, whatever the phones do: a party's wall comes by it. */
    fun handsOff(): Long = SystemClock.elapsedRealtime() - maxOf(remoteAt, boxAt)

    private var awayJob: Job? = null

    /**
     * Music that plays on behind Home or another app is watched over too: after three hours of the
     * night with no key on the box a banner asks, and with no answer in a minute it fades and stops
     * (gap critic, 25 Dec: only YouTube's own screen asked, and the music played till morning).
     */
    fun awayWatch() {
        if (!com.lumera.app.os.NeonOs.active || front || awayJob?.isActive == true) return
        awayJob = scope.launch {
            while (!front && YtPlayback.playerOrNull != null) {
                delay(if (soon) 5_000L else 60_000L)
                val p = YtPlayback.playerOrNull ?: break
                if (front || !p.isPlaying) continue
                val s = YtPlayback.state.value
                // (a key on Home or in another app is someone awake as well: the music's place goes with it)
                if (boxAt > musicAt) keepMusic()
                musicCame()
                val alone = if (YtParty.info.value == null) idle() else minOf(idle(), YtParty.quietFor())
                if (YtParty.songsWait()) continue
                if (!nightDue(alone, p.currentPosition, soon || nightNow(), song = true, live = false)) continue
                // (with nothing to ask with, no key pressed elsewhere on the box was seen either: the
                // music has the night's twice three hours, then it fades unasked; critics, round 47)
                val box = com.lumera.app.overlay.NeonOverlayService.current
                if (box == null) {
                    if (!mute) { mute = true; Log.i("NeonYouTube", "night: nothing to ask with over the box, no key for ${alone / 60_000} min") }
                    if (alone < UNASKED_MS) continue
                    Log.i("NeonYouTube", "night: the music fades (nothing to ask with)")
                    YtPlayback.fadeToPause()
                    musicBack()
                    continue
                }
                Log.i("NeonYouTube", "night: asked over the box after ${alone / 60_000} min with no key")
                val asked = SystemClock.elapsedRealtime()
                box.showBanner(
                    com.lumera.app.overlay.BannerNote(com.lumera.app.launcher.Glyph.Moon, "Still listening?", "Press any key to keep the music on"), answerMs, notice = false)
                while (SystemClock.elapsedRealtime() - asked < answerMs && idle() > SystemClock.elapsedRealtime() - asked && !front) delay(500)
                if (front || idle() <= SystemClock.elapsedRealtime() - asked) {
                    Log.i("NeonYouTube", "night: someone is here")
                    soon = false
                    // (what asked goes at once, not when its minute is over)
                    if (!front) com.lumera.app.overlay.NeonOverlayService.current?.showBanner(com.lumera.app.overlay.BannerNote(com.lumera.app.launcher.Glyph.Moon, "The music plays on", ""), 2_500L, notice = false)
                    continue
                }
                soon = false
                if (YtPlayback.playerOrNull?.isPlaying != true) continue
                Log.i("NeonYouTube", "night: the music fades (no answer)")
                // (a key while it falls: someone is awake after all, and it comes up again)
                val fade = launch { YtPlayback.fadeToPause() }
                while (fade.isActive) { if (idle() < 9_000L || front) fade.cancel(); delay(100) }
                if (YtPlayback.playerOrNull?.isPlaying == true) continue
                musicBack()
                com.lumera.app.os.OsNotices.add(com.lumera.app.overlay.NeonOverlayService.current ?: continue, com.lumera.app.launcher.Glyph.Moon, "The music stopped for the night", listOf(s.title, s.channel).filter { it.isNotBlank() }.joinToString(" \u00B7 "))
            }
        }
    }
    /** The CI's: looked at every five seconds, at any hour. */
    private var soon = false
    /** Said once that there is nothing to ask with. */
    private var mute = false
    /** Music no one can be asked about stops after this long with no key. */
    private const val UNASKED_MS = 6 * 3_600_000L
    /** How long since a key, or the sound turned, while YouTube is in front. */
    fun quiet(): Long = idle()
    /** Late enough for the sleep timer to stand among the player's buttons. */
    fun bedtime(): Boolean = testBedtime ?: isBedtime(Calendar.getInstance().get(Calendar.HOUR_OF_DAY))
    /** (the CI's hour, said by its script: its runs come at all hours, and the deck has a button more at night) */
    @Volatile var testBedtime: Boolean? = null

    private fun nightNow() = isNight(Calendar.getInstance().get(Calendar.HOUR_OF_DAY))

    /**
     * No key for so long that no one is likely listening: what is heard now says nothing of anyone's
     * taste. A sleep timer set says when it is meant to happen: a quarter of an hour after the last key.
     */
    fun dozing(): Boolean = nightNow() && idle() >= 3 * HOUR / 2 ||
        YtPlayback.sleep.value?.endOfSong == false && idle() >= 15 * 60_000L

    /** [id] stands paused where the night left it: its place is not the one to go on from. */
    fun keepsNoPlace(id: String): Boolean = id in slept && YtPlayback.playerOrNull?.isPlaying != true

    /**
     * Someone is here without a key of the remote's: a phone or another control that plays, pauses or
     * moves on. The question and the dark are put away with nothing asked: what plays was chosen now
     * (function critic round 44: hours of casting read as sleep, and a cast to the dark screen played
     * under the black until the box turned off).
     */
    fun someone() {
        if (!com.lumera.app.os.NeonOs.active) return
        if (_dark.value || fading || _card.value?.kind == Kind.Still) {
            job?.cancel()
            _dark.value = false
            _card.value = null
            slept = emptySet()
            Log.i("NeonYouTube", "night: someone is here after all")
        }
        touched()
    }

    /** The volume changed (a TV remote's volume keys seldom reach an app): someone is here, but the dark stays. */
    fun volume() { if (!_dark.value) someone() }

    /** Someone is here: a key. */
    fun touched() {
        keyAt = SystemClock.elapsedRealtime()
        YtParty.hostHere()
        began.clear()
        val s = YtPlayback.state.value
        seen = s.video?.takeIf { !s.songMode && !it.isLive && !it.isShorts }
        seenMs = if (s.loading) -1L else YtPlayback.playerOrNull?.currentPosition ?: 0L
        lastId = s.video?.id
        keepMusic()
    }

    /** The music as it is now, where someone was last awake. */
    private fun keepMusic() {
        val s = YtPlayback.state.value
        musicAt = SystemClock.elapsedRealtime()
        music = if (s.songMode) YtSession.now() else null
        val same = music?.song?.id == YtPlayback.songId()
        musicMs = if (same && !s.loading) YtPlayback.playerOrNull?.currentPosition ?: 0L else 0L
        // (a song begun this moment isn't kept yet: it comes a few seconds after)
        musicDue = s.songMode && !same
    }

    /** The song a key chose, once it is kept, a few seconds after it began ([YtPlayback]). */
    private fun musicCame() {
        if (!musicDue || !YtPlayback.state.value.songMode) return
        YtSession.now()?.takeIf { it.song.id == YtPlayback.songId() }?.let { music = it; musicMs = 0L; musicDue = false }
    }

    /** The night was slept through to music: it goes on from where a key was last pressed, once three songs or more went by since. */
    private fun musicBack() {
        val s = YtPlayback.state.value
        val from = music ?: return
        if (!s.songMode || YtParty.info.value != null || boxAt - musicAt > 60_000L) return
        // (how many begun since: the history holds the last thirty)
        val since = s.history.indexOfFirst { it.id == from.song.id }
        if (since in 0..1 || since < 0 && s.history.size < 30) return
        music = null
        YtSession.sleptFrom(from, musicMs)
    }

    /** Where the last key was pressed, or where what it chose went on from. */
    private fun place(): Long = seenMs.coerceAtLeast(0L)

    /** Every few seconds while YouTube is in front. */
    fun tick() {
        val s = YtPlayback.state.value
        val v = s.video ?: return
        val p = YtPlayback.playerOrNull ?: return
        if (v.id != lastId) {
            lastId = v.id
            // (begun within moments of a key: that key chose it)
            if (idle() < 25_000L) { if (!s.songMode && !v.isLive && !v.isShorts) { seen = v; seenMs = -1L } else if (s.songMode) musicDue = true } else if (began.add(v.id)) LocalResume.playsItself(v.id)
        }
        musicCame()
        // (gone on from forty minutes in, that is its place, never its start: function critic round 44)
        if (seenMs < 0L && seen?.id == v.id && !s.loading && p.isPlaying) seenMs = p.currentPosition
        if (p.isPlaying && slept.isNotEmpty() && !_dark.value) slept = emptySet()
        // (the sound is on its way down already: asked again in the middle of it, the screen went
        // dark only at the third time of asking; run 748)
        if (fading) return
        val timer = YtPlayback.sleep.value
        // (music at bedtime ends without it: a bright card in a dark bedroom woke the one the timer was
        // set for, and said it to no one else; critic of an evening with music, 26 Dec)
        if (timer != null && timer.minutes > 0 && !(s.songMode && bedtime()) && timer != timerSaid && _card.value == null && !_dark.value && p.isPlaying && idle() > 20_000L) {
            val left = timer.at - System.currentTimeMillis()
            if (left in 4_000L..60_000L) {
                timerSaid = timer
                show(Card(Kind.Timer, "Sleep timer", if (s.songMode) "The music stops" else "It stops", listOf("15 min more"), until = SystemClock.uptimeMillis() + left))
                return
            }
        }
        if (_card.value != null || _dark.value || !p.isPlaying) return
        // (a party is asked too, once no phone has been heard of for as long: a room forgotten played
        // its radio on till morning; function critic round 45)
        val alone = if (YtParty.info.value == null) idle() else minOf(idle(), YtParty.quietFor())
        if (YtParty.songsWait()) return
        if (!nightDue(alone, p.currentPosition, nightNow(), s.songMode, v.isLive)) return
        Log.i("NeonYouTube", "night: asked after ${alone / 60_000} min with no key, ${began.size} begun by themselves")
        show(Card(Kind.Still, if (s.songMode) "Still listening?" else "Still watching?", "It stops and the screen goes dark", listOf(if (s.songMode) "Keep playing" else "Keep watching", "Stop"), until = SystemClock.uptimeMillis() + answerMs))
        job = scope.launch { delay(answerMs); if (_card.value?.kind == Kind.Still) asleep("no answer") }
    }

    private fun show(c: Card) { job?.cancel(); _card.value = c }

    /** The sleep timer ran out and has paused what [played] ([YtPlayback.setSleep]). */
    fun timerOver(atEnd: Boolean = false, played: Boolean = true) {
        if (_card.value?.kind == Kind.Timer) _card.value = null
        // (one set at a party stops its music, and that is all: a room full of guests isn't sent to bed)
        if (YtParty.info.value != null) { if (played) YtParty.timerRanOut(); return }
        // (set to fall asleep by, it is where a key was last pressed that one goes on from, as when
        // the question went unanswered; function critic round 45. Not one set to the end of this
        // video: that is for seeing it whole)
        val far = if (atEnd) null else asIfAsleep()
        if (far != null) remember(far)
        if (!atEnd) musicBack()
        if (front) dark("the sleep timer") else if (played && YtPlayback.state.value.songMode) scope.launch {
            // (set, and gone Home to sleep by: the box goes to sleep there too, unless a key came or
            // another app is in front; not when the music stood paused already, as under a film
            // begun meanwhile: code critic round 58)
            delay(60_000L)
            val box = com.lumera.app.overlay.NeonOverlayService.current ?: return@launch
            if (front || !turnsOff || idle() < 3 * 60_000L || YtPlayback.isPlaying() || android.os.Build.VERSION.SDK_INT < 28) return@launch
            if (runCatching { box.rootInActiveWindow?.packageName?.toString() }.getOrNull() != box.packageName) return@launch
            Log.i("NeonYouTube", "night: the box goes to sleep, on Home")
            box.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN)
        }
    }

    /** What was last seen awake, when what plays now has gone well past it by itself (its places from here on are no one's). */
    private fun asIfAsleep(): YtVideo? {
        val s = YtPlayback.state.value
        val from = seen ?: return null
        val now = s.video ?: return null
        if (s.songMode || (from.id == now.id && (YtPlayback.playerOrNull?.currentPosition ?: 0L) - place() <= apartMs)) return null
        slept = began + listOf(now.id, from.id)
        return from
    }

    /** Continue watching holds [from] where a key was last pressed, not where the night ended. */
    private fun remember(from: YtVideo) {
        val at = place()
        LocalResume.dozed(from, at, slept - from.id)
        YtSeries.back(from)
        if (YtEngine.account.value != null && !YtGuest.has()) scope.launch { YtEngine.saveProgress(from.id, at / 1000f) }
        Log.i("NeonYouTube", "night: Continue watching holds ${from.id} at ${at / 1000} s, where a key was last pressed")
    }

    /** YouTube is in front: only then is there a screen to turn black, and keys to be seen. */
    var front = false
        set(on) {
            if (field == on) return
            field = on
            if (on) { awayJob?.cancel(); keyAt = SystemClock.elapsedRealtime(); remoteAt = keyAt; if (_dark.value) wake() }
            else {
                if (_card.value != null) { job?.cancel(); _card.value = null }
                awayWatch()
            }
        }

    /** YouTube is no longer in front; [awake]: the box still is, so someone went Home or elsewhere and it must not turn off under them (function critic round 44). */
    fun left(awake: Boolean) {
        front = false
        if (awake && _dark.value) job?.cancel()
    }

    /** A stream one asked to be told of begins while a film fills the screen: a way to it, for a while ([YtBells], [YtReminders]). */
    fun live(video: YtVideo, title: String): Boolean {
        if (!front || _dark.value || fading || _card.value != null) return false
        offered = video
        // ("Not now" is the one lit: an OK meant for the player never takes the film away)
        show(Card(Kind.Live, title, com.lumera.app.youtube.ui.playerTitle(video.title), listOf("Watch", "Not now"), pick = 1))
        job = scope.launch { delay(20_000L); if (_card.value?.kind == Kind.Live) _card.value = null }
        return true
    }
    private var offered: YtVideo? = null
    /** The stream chosen on that card, for the YouTube screen to open. */
    val wanted = kotlinx.coroutines.flow.MutableSharedFlow<YtVideo>(extraBufferCapacity = 1)

    private fun asleep(why: String) {
        _card.value = null
        // (kept from the last key, before the pause keeps the place the night reached)
        val far = asIfAsleep()
        job = scope.launch {
            fading = true
            try { YtPlayback.fadeToPause() } finally { fading = false }
            if (far != null) remember(far)
            musicBack()
            dark(why)
        }
    }

    private fun dark(why: String) {
        _dark.value = true
        Log.i("NeonYouTube", "night: dark ($why)")
        job?.cancel()
        job = scope.launch {
            delay(60_000L)
            if (!_dark.value || !turnsOff || android.os.Build.VERSION.SDK_INT < 28) return@launch
            Log.i("NeonYouTube", "night: the box goes to sleep")
            com.lumera.app.overlay.NeonOverlayService.current?.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN)
        }
    }

    /** The first key after the dark: the picture back, paused, and both places to go on from. */
    private fun wake() {
        job?.cancel()
        _dark.value = false
        val s = YtPlayback.state.value
        val now = s.video
        val at = YtPlayback.playerOrNull?.currentPosition ?: 0L
        val from = seen
        val fromMs = place()
        Log.i("NeonYouTube", "night: awake again")
        // (music slept through: asked too, before Play goes on from wherever the night left it; critic
        // of an evening with music, round 2)
        if (now != null && s.songMode && YtSession.slept()) {
            val song = YtSession.now()?.song ?: return
            back = null
            show(Card(Kind.Where, "Fell asleep?", "You were last here at ${com.lumera.app.youtube.ui.playerTitle(song.title)}", listOf("Back to that song", "Continue from here")))
            return
        }
        if (now == null || s.songMode || from == null || (from.id == now.id && at - fromMs <= apartMs)) return
        fun clock(ms: Long): String { val t = ms / 1000; return if (t >= 3600) "%d:%02d:%02d".format(t / 3600, t / 60 % 60, t % 60) else "%d:%02d".format(t / 60, t % 60) }
        val name = com.lumera.app.youtube.ui.playerTitle(from.title)
        back = from to fromMs
        show(Card(Kind.Where, "Fell asleep?", if (from.id == now.id) "You were last here at ${clock(fromMs)}" else "You were last here at ${clock(fromMs)} in $name", listOf("Back to ${clock(fromMs)}", if (from.id == now.id) "Continue from ${clock(at)}" else "Continue from here")))
    }

    private var back: Pair<YtVideo, Long>? = null

    /**
     * [e] first: true when it was this one's to take (the dark screen's first key, a question's
     * answer). Volume keys are never taken.
     */
    fun key(e: KeyEvent, context: android.content.Context): Boolean {
        val code = e.keyCode
        val down = e.action == KeyEvent.ACTION_DOWN
        if (code == KeyEvent.KEYCODE_VOLUME_UP || code == KeyEvent.KEYCODE_VOLUME_DOWN || code == KeyEvent.KEYCODE_VOLUME_MUTE) { if (down) volume(); return false }
        if (down) remoteAt = SystemClock.elapsedRealtime()
        if (!down) return (code == taken).also { if (it) taken = 0 }
        if (e.repeatCount > 0 && code == taken) return true
        if (_dark.value) { taken = code; wake(); touched(); return true }
        if (fading) { taken = code; slept = emptySet(); away(); Log.i("NeonYouTube", "night: awake after all"); return true }
        val c = _card.value
        if (c == null) { if (e.repeatCount == 0) touched(); return false }
        when (code) {
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT -> if (c.kind == Kind.Timer) { away(); return false } else {
                val to = (c.pick + if (code == KeyEvent.KEYCODE_DPAD_RIGHT) 1 else -1).coerceIn(0, c.choices.lastIndex)
                _card.update { it?.copy(pick = to) }
            }
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER, KeyEvent.KEYCODE_BUTTON_A -> choose(c, c.pick, context)
            KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_ESCAPE, KeyEvent.KEYCODE_BUTTON_B -> away()
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN -> if (c.kind == Kind.Timer || c.kind == Kind.Live) { away(); return false }
            // (Play, Home's own keys: someone is here, and the key does what it does)
            else -> { away(); return false }
        }
        taken = code
        return true
    }

    /** The question put away: someone is here, and all goes on as it was. */
    private fun away() {
        job?.cancel()
        _card.value = null
        touched()
    }

    private fun choose(c: Card, i: Int, context: android.content.Context) {
        Log.i("NeonYouTube", "night: ${c.kind} answered \"${c.choices.getOrNull(i)}\"")
        away()
        when (c.kind) {
            Kind.Still -> if (i == 1) YtPlayback.hold("still watching")
            Kind.Timer -> YtPlayback.setSleep(15)
            Kind.Live -> if (i == 0) offered?.let { wanted.tryEmit(it) }
            Kind.Where -> {
                slept = emptySet()
                val (v, ms) = back ?: run {
                    if (i == 0) YtPlayback.goOn(context) else { YtSession.takenUp(); YtPlayback.playerOrNull?.play(); YtPlayback.keepSession() }
                    return
                }
                if (i == 1) { YtPlayback.playerOrNull?.play(); return }
                if (YtPlayback.state.value.video?.id == v.id) YtPlayback.playerOrNull?.let { it.seekTo(ms); it.play() }
                else { YtPlayback.startAt(v.id, ms); YtPlayback.play(context, v, music = false) }
            }
        }
    }

    /** The CI's evening: five hours with no key, twelve seconds to answer, and the box left on. */
    fun test(away: Boolean = false) {
        keyAt = SystemClock.elapsedRealtime() - 5 * HOUR
        // (as old as the last key: at 0 it counted from when the box was turned on, and an emulator up for
        // half an hour was never asked; run 771)
        boxAt = keyAt
        if (away) { soon = true; awayJob?.cancel(); awayJob = null; awayWatch() }
        answerMs = 12_000L
        apartMs = 5_000L
        turnsOff = false
        Log.i("NeonYouTube", "night: tested")
    }
}
