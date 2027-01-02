package com.lumera.app.jam

import android.content.Context
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.lumera.app.os.NeonOs
import com.lumera.app.youtube.YtPlayback
import kotlin.math.floor
import kotlin.math.roundToInt

/** What the drummer is doing (native/neon-jam/src/drummer.rs, Mood). */
internal enum class DrumMood { Off, Waiting, Hearing, Playing, Holding, Ready }

/** The drummer as he stands: [heard] of the four notes he waits for, his tempo, and where his bar lies in the engine's frames. */
internal data class DrumLook(
    val mood: DrumMood = DrumMood.Off, val heard: Int = 0,
    val period: Double = 0.0, val anchor: Double = 0.0,
    /** The eighths of the bar his kick is on, bit 0 the one. */
    val kicks: Int = 0,
    /** The bar he came in on: before it he counts in. */
    val enters: Long = 0L,
    /** Still counting in. */
    val counting: Boolean = false,
) {
    fun bpm(rate: Float): Int = if (period <= 0.0) 0 else (60.0 * rate / period).roundToInt()

    /** How many beats the bar line [frame] is past the first one. */
    fun beat(frame: Long): Double = if (period <= 0.0) 0.0 else (frame - anchor) / period

    /** He counts in: the beats left of it, 4 to 1 (0: he plays). */
    fun countIn(frame: Long): Int {
        val b = beat(frame)
        val from = enters * 4.0
        return if (mood != DrumMood.Playing || period <= 0.0 || b >= from) 0 else (from - floor(b)).toInt().coerceIn(1, 4)
    }
}

/**
 * The drummer who waits: he says nothing until the player has played four even notes, comes in at
 * their tempo, follows it, and stops when they stop. Only when nothing else plays: with a record on,
 * the record has its own drummer. His ear and his drums are the engine's; this is his switch.
 */
internal object Drummer {
    private const val TAG = "Drummer"

    /** Asked for (kept). He still only sits down when nothing else plays, [here]. */
    var on by mutableStateOf(false)
        private set
    /** How loud, 0..1 (kept). */
    var level by mutableStateOf(LEVEL)
        private set
    var look by mutableStateOf(DrumLook())
        private set
    /** Something else plays (a record, a film): his row is the song's. */
    var away by mutableStateOf(false)
        private set

    /** Bass Dojo is open (or the click is on): it keeps time itself, he rests. */
    var barred by mutableStateOf(false)
        private set
    /** Asked to go to this tempo (half or double), from the press until he is there. */
    var turningTo by mutableStateOf(0)
        private set
    /** This output adds a delay of its own (a TV) and nobody has measured it: he would sound late. */
    var unmeasured by mutableStateOf(false)
        private set
    private var turns = 0
    private var late = -1
    private var looks = 0

    private var app: Context? = null
    private var hears: com.lumera.app.launcher.NowPlaying? = null
    private var sent = false
    private var said = DrumMood.Off
    private val out = DoubleArray(6)
    /** For pictures: as he stands, whatever the engine says. */
    var posed: DrumLook? = null

    /** He sits at the kit: asked for, and the room is his. */
    val here: Boolean get() = on && Jam.live && !away

    fun init(context: Context) {
        app = context.applicationContext
        prefs()?.let { on = it.getBoolean("drummer", false); level = it.getFloat("drummer_level", LEVEL) }
        Jam.set(JamP.DRUMMER_LEVEL_DB, db(level))
    }

    private fun prefs() = app?.getSharedPreferences("neon_os_jam", Context.MODE_PRIVATE)

    /** From -30 dB up to as loud as the bass itself; nought is silence. */
    private fun db(v: Float) = if (v <= 0.001f) -60f else -30f + 30f * v

    fun ask(yes: Boolean) {
        if (on == yes) return
        on = yes
        prefs()?.edit()?.putBoolean("drummer", yes)?.apply()
        Log.i(TAG, if (yes) "asked for" else "sent home")
        // (from the press: what is drawn never waits for the engine's next word)
        look = if (yes) DrumLook(DrumMood.Waiting) else DrumLook()
        update()
        JamWidgets.publish()
    }

    fun change(v: Float) {
        level = v.coerceIn(0f, 1f)
        prefs()?.edit()?.putFloat("drummer_level", level)?.apply()
        Jam.set(JamP.DRUMMER_LEVEL_DB, db(level))
    }

    /** What four even notes are is the player's to say: half or double time, from his next bar. */
    fun turn(): Boolean {
        val now = look.bpm(Jam.sampleRate())
        if (now == 0 || look.mood < DrumMood.Playing) return false
        turningTo = if (turningTo != 0) 0 else if (halves) now / 2 else now * 2
        turns++
        Jam.set(JamP.DRUMMER_TURNS, turns.toFloat())
        Log.i(TAG, "turned to $turningTo")
        return true
    }

    /** Which way [turn] goes: a slow tempo doubles, the others halve (drummer.rs, other_time). */
    val halves: Boolean get() = look.period < 0.62 * Jam.sampleRate()

    /** Sits down or gets up, as the room says (from the main thread, with each reading of the engine). */
    fun update() {
        if (!NeonOs.box) return
        val live = Jam.live
        // (what other apps play is only asked for while there is a bass and a drummer to ask for it)
        val want = live && on
        if (want && hears == null) hears = app?.let { c -> com.lumera.app.launcher.NowPlaying(c).also { it.start() } }
        if (!want && hears != null) { hears?.stop(); hears = null }
        val other = live && (YtPlayback.isPlaying() || JamSong.demo || hears?.track?.value?.playing == true)
        if (other != away) away = other
        // (in Bass Dojo the lessons have a click of their own)
        val rests = live && (JamWidgets.ownFlash || Jam.on(JamP.METRO_ON))
        if (rests != barred) barred = rests
        val sits = want && !other && !rests
        // (what the output adds after the box, as Play in sync measured it: he leaves that much earlier)
        if (sits && looks++ % 60 == 0 || sits && !sent) {
            val kind = com.lumera.app.dojo.DojoSync.kindNow()
            val ms = com.lumera.app.dojo.DojoProgress.syncMs(kind)
            // (a stream opened anew has forgotten both)
            if (!sent) Jam.set(JamP.DRUMMER_LEVEL_DB, db(level))
            if ((ms ?: 0) != late || !sent) { late = ms ?: 0; Jam.set(JamP.DRUMMER_AFTER_MS, late.toFloat()) }
            unmeasured = ms == null && kind != OutKind.Card.name && kind != OutKind.Analog.name
        }
        if (sits != sent) {
            sent = sits
            Jam.set(JamP.DRUMMER_ON, if (sits) 1f else 0f)
            if (!sits) took(DrumLook(if (on && live) DrumMood.Waiting else DrumMood.Off))
        }
        posed?.let { if (look != it) look = it; return }
        if (!sits) return
        Jam.drums(out)
        val l = DrumLook(DrumMood.entries.getOrElse(out[0].toInt()) { DrumMood.Off }, out[1].toInt(), out[2], out[3], out[4].toInt(), out[5].toLong())
        took(if (l.countIn(Jam.frame()) > 0) l.copy(counting = true) else l)
    }

    private fun took(l: DrumLook) {
        // (the press is ahead of the engine by a block: its "off" from before is not news)
        if (l.mood == DrumMood.Off && sent) return
        if (l != look) look = l
        if (turningTo != 0 && (l.period <= 0.0 || l.bpm(Jam.sampleRate()).let { kotlin.math.abs(it - turningTo) < turningTo / 5 })) turningTo = 0
        if (l.mood == said) return
        said = l.mood
        Log.i(TAG, "${l.mood}${if (l.period > 0) " at ${l.bpm(Jam.sampleRate())}" else ""}")
        JamWidgets.publish()
    }

    /** What he is doing in one line, as the panel says it. */
    fun words(l: DrumLook = look): String = when (l.mood) {
        DrumMood.Off -> "Off"
        DrumMood.Waiting -> "Play four even notes"
        DrumMood.Hearing -> if (l.heard < 4) "${4 - l.heard} more" else "Keep it even"
        DrumMood.Playing -> if (l.counting) "Counts in" else "Follows you"
        DrumMood.Holding -> "Stops with you"
        DrumMood.Ready -> "Waits for your next note"
    }

    private const val LEVEL = 0.7f
}
