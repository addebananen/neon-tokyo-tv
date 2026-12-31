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
        /** A five-string's low B is 31 Hz, the low E 41 Hz, the G string's 12th fret 196 Hz. */
        const val LOW_HZ = 28f
        const val HIGH_HZ = 450f
        /** Plucks waiting for their note at most (a burst of them: the oldest let go). */
        const val MAX_WAITING = 16
    }

    private val cursor = LongArray(1)
    private val frames = LongArray(64)
    private val dbs = FloatArray(64)
    /** Plucks whose note isn't known yet, oldest first. */
    private val plucks = ArrayDeque<Onset>()
    private val askFrames = LongArray(MAX_WAITING)
    private var candidate = -1
    private var candidateSince = 0L
    private var lastMidi = -1
    private var lastFrame = 0L
    private var lastVersion = -1L
    private var readings = 0
    private var started = false
    private var lastAsk = 0L

    /** Starts listening from now (what came before is not this question's). */
    fun reset() {
        // (past every start kept: from the first of them, only 64 were taken here, and the rest
        // came as the lesson's own first notes, long before any beat: the speed critic, round 24)
        cursor[0] = Long.MAX_VALUE
        if (Jam.live) Jam.onsets(cursor, frames, dbs)
        plucks.clear()
        while (Jam.pluckTake() != null) { /* an earlier ear's answers */ }
        candidate = -1
        lastMidi = -1
        readings = 0
        started = true
    }

    /**
     * What was heard since the last call: note starts (for timing) and notes (for pitch). Called
     * every frame while a lesson listens; a slow frame only makes a note come a moment later,
     * never lost (each pluck's note is read from the engine's kept history).
     */
    fun poll(onsets: MutableList<Onset>, notes: MutableList<Heard>) {
        if (!Jam.live) return
        if (!started) reset()
        val n = Jam.onsets(cursor, frames, dbs)
        for (i in 0 until n) {
            val o = Onset(frames[i], dbs[i])
            onsets += o
            plucks.addLast(o)
            candidate = -1
            readings = 0
        }
        while (plucks.size > MAX_WAITING) plucks.removeFirst()
        // the notes of the plucks answered since, in order
        while (true) {
            val a = Jam.pluckTake() ?: break
            val i = plucks.indexOfFirst { it.frame == a.onset }
            if (i < 0) continue // (a pluck no longer waiting: an earlier ask's answer)
            repeat(i) { plucks.removeFirst() }
            val p = plucks.removeFirst()
            val nt = a.note
            if (a.status == 1 && nt != null) {
                val m = nt.midi.roundToInt()
                notes += Heard(m, nt.cents, p.frame, p.db)
                lastMidi = m
                lastFrame = p.frame
            }
            // (-1: a muted or ghost note, no clear pitch: it still counted for timing)
        }
        val now = Jam.frame()
        if (plucks.isNotEmpty()) {
            // asked again every 20 ms of the engine's clock until each one is known
            if (now - lastAsk >= (0.02f * Jam.sampleRate()).toLong()) {
                lastAsk = now
                var k = 0
                for (p in plucks) { if (k >= askFrames.size) break; askFrames[k++] = p.frame }
                Jam.pluckAsk(askFrames, k, LOW_HZ, HIGH_HZ)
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
        // (the same note an octave off is the tuner's flip on a fading string, not a new note)
        if (midi < 0 || (lastMidi >= 0 && Math.floorMod(midi - lastMidi, 12) == 0)) { candidate = -1; readings = 0; return }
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
