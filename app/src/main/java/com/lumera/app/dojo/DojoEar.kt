package com.lumera.app.dojo

import com.lumera.app.jam.Jam
import com.lumera.app.jam.JamP
import kotlin.math.roundToInt

/** A note heard from the cable: its pitch, and the engine frame it started at. */
internal data class Heard(val midi: Int, val cents: Float, val frame: Long, val db: Float)

/** A note start heard (for timing): the engine frame it started at and how loud it was. */
internal data class Onset(val frame: Long, val db: Float)

/**
 * Bass Dojo's ear on the cable: the engine's note starts (each one a pluck, to the millisecond)
 * joined with the tuner's pitch read a moment later, when the string has settled. A note changed
 * without a new pluck (a hammer-on, a slide) is heard from the pitch alone. No microphone: what
 * the sound card's input carries, after nothing but the engine's own clean-up.
 */
internal class DojoEar {
    private companion object {
        /** A bass in standard tuning: the low E is 41 Hz, the G string's 12th fret 196 Hz. */
        const val LOW_HZ = 36f
        const val HIGH_HZ = 450f
    }

    private val cursor = LongArray(1)
    private val frames = LongArray(64)
    private val dbs = FloatArray(64)
    private var pending: Onset? = null
    private var candidate = -1
    private var candidateSince = 0L
    private var lastMidi = -1
    private var lastFrame = 0L
    private var lastVersion = -1L
    private var readings = 0
    private var started = false
    private var lastTry = 0L
    private var lastSeq = -1L

    /** Starts listening from now (what came before is not this question's). */
    fun reset() {
        cursor[0] = -1
        if (Jam.live) Jam.onsets(cursor, frames, dbs)
        pending = null
        candidate = -1
        lastMidi = -1
        readings = 0
        started = true
    }

    /**
     * What was heard since the last call: note starts (for timing) and notes (for pitch). Called
     * every frame while a lesson listens.
     */
    fun poll(onsets: MutableList<Onset>, notes: MutableList<Heard>) {
        if (!Jam.live) return
        if (!started) reset()
        val n = Jam.onsets(cursor, frames, dbs)
        val sr = Jam.sampleRate()
        for (i in 0 until n) {
            val o = Onset(frames[i], dbs[i])
            onsets += o
            pending = o
            candidate = -1
            readings = 0
        }
        val now = Jam.frame()
        val p = pending
        if (p != null) {
            // the pitch of what rang after this pluck only (15 ms on, past the attack): never the
            // last note's tail; read every 20 ms until two readings agree
            val stale = now - p.frame > (0.45f * sr).toLong()
            if (now - lastTry >= (0.02f * sr).toLong()) {
                lastTry = now
                // (read on the engine's thread: the last reading asked for this pluck, a new
                // one asked for the next look)
                val from = p.frame + (0.015f * sr).toLong()
                val got = Jam.tuneFromLast(from)?.takeIf { it.seq != lastSeq }
                Jam.tuneFromAsk(from, LOW_HZ, HIGH_HZ)
                if (got != null) lastSeq = got.seq
                val r = got?.r ?: com.lumera.app.jam.TuneFrom(false, null)
                val m = r.note?.midi?.roundToInt() ?: -1
                if (r.ready && m >= 0) {
                    if (m == candidate) readings++ else { candidate = m; readings = 1 }
                    if (readings >= 2) {
                        notes += Heard(m, r.note!!.cents, p.frame, p.db)
                        lastMidi = m
                        lastFrame = p.frame
                        pending = null
                        candidate = -1
                        readings = 0
                    }
                }
            }
            if (stale && pending != null) {
                // a muted or ghost note: no clear pitch to it (it still counts for timing)
                pending = null
                candidate = -1
                readings = 0
            }
            return
        }
        // (one reading per tuner update, the poll's own pace)
        val version = Jam.reads
        if (version == lastVersion) return
        lastVersion = version
        val note = Jam.note
        val midi = note?.midi?.roundToInt() ?: -1
        // no pluck: a new pitch held for three readings is a hammer-on or a slide
        if (midi < 0 || midi == lastMidi) { candidate = -1; readings = 0; return }
        if (midi == candidate) readings++ else { candidate = midi; readings = 1; candidateSince = now }
        if (readings >= 3) {
            notes += Heard(midi, note!!.cents, candidateSince, -30f)
            lastMidi = midi
            lastFrame = candidateSince
            candidate = -1
            readings = 0
        }
    }
}

/**
 * The engine's click for the groove lessons: on at [bpm], restarted from beat one, and where
 * beat [n] falls in the engine's frames (as heard at the input, so the round trip through the
 * sound card is taken out of every hit's timing).
 */
internal object DojoClick {
    private val grid = DoubleArray(5)

    /**
     * Frames the player is heard late by what the bass plays through (a TV's own picture and
     * sound processing that the sound system doesn't report), measured by Play in sync: every
     * beat is expected that much later.
     */
    @Volatile var shiftFrames = 0L

    fun start(bpm: Float, levelDb: Float = -9f) {
        Jam.set(JamP.METRO_BPM, bpm)
        Jam.set(JamP.METRO_BEATS, 4f)
        Jam.set(JamP.METRO_LEVEL_DB, levelDb)
        Jam.set(JamP.METRO_ON, 1f)
        Jam.restartClick()
    }

    fun stop() {
        Jam.set(JamP.METRO_ON, 0f)
    }

    /** The engine frame where beat [n] (from the restart, 0 = the first click) comes back in. */
    fun frameOf(n: Float): Long? {
        Jam.grid(grid)
        if (grid[0] < 0.5 || grid[3] <= 0.0) return null
        return (grid[1] + (n - grid[2]) * grid[3]).toLong() + Jam.roundTripFrames() + shiftFrames
    }

    /** The beat the engine is on now (as heard back), fractional; null before the click starts. */
    fun beatNow(): Float? {
        Jam.grid(grid)
        if (grid[0] < 0.5 || grid[3] <= 0.0) return null
        // (no shift here: the picture comes through the same TV a little late too, so what is
        // seen as now is what is heard)
        val f = Jam.frame() - Jam.roundTripFrames()
        return (grid[2] + (f - grid[1]) / grid[3]).toFloat()
    }

    fun periodFrames(): Double? {
        Jam.grid(grid)
        return grid[3].takeIf { grid[0] > 0.5 && it > 0.0 }
    }
}

/**
 * A cheap USB headset adapter leaks its own headphone side into its input, so the click itself
 * comes back as a "pluck" right on the beat (every groove Perfect without playing). The count-in
 * tells: when three of its four clicks come back that way, plucks that quiet and that close to a
 * click are the click, and are left out.
 */
internal class ClickLeak {
    private var heard = 0
    private var db = -200f
    /** The adapter leaks the click (said on the screen). */
    var leaking = false
        private set

    private fun msFromClick(o: Onset, sr: Float): Float? {
        val period = DojoClick.periodFrames() ?: return null
        val f0 = (DojoClick.frameOf(0f) ?: return null) - DojoClick.shiftFrames
        val n = Math.round((o.frame - f0) / period).toFloat()
        // (the click as the card itself sends it back: no output delay of the sync test in it)
        val f = (DojoClick.frameOf(n) ?: return null) - DojoClick.shiftFrames
        return (o.frame - f) * 1000f / sr
    }

    /** An onset in the count-in (beat < 4): true when it was the click coming back. */
    fun countIn(o: Onset, sr: Float): Boolean {
        val ms = msFromClick(o, sr) ?: return false
        if (ms !in -3f..8f) return false
        heard++
        db = maxOf(db, o.db)
        if (heard >= 3) leaking = true
        return true
    }

    /** An onset while playing: true when it is the leaked click, not a pluck. */
    fun isClick(o: Onset, sr: Float): Boolean {
        if (!leaking) return false
        val ms = msFromClick(o, sr) ?: return false
        return ms in -3f..8f && o.db < db + 10f
    }
}
