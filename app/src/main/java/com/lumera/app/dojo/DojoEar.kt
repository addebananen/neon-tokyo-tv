package com.lumera.app.dojo

import com.lumera.app.jam.Jam
import com.lumera.app.jam.JamP
import kotlin.math.roundToInt

/** A note heard from the cable: its pitch as the Dojo writes it ([Theory.written]), and the engine frame it started at. */
internal data class Heard(val midi: Int, val cents: Float, val frame: Long, val db: Float)

/** A note start heard (for timing): the engine frame it started at and how loud it was. */
internal data class Onset(val frame: Long, val db: Float)

/**
 * Bass Dojo's ear on the cable: the engine's note starts (each one a pluck, to the millisecond)
 * joined with the pitch read from what rang after it. A note changed without a new pluck (a
 * hammer-on, a slide) is heard from the pitch alone. No microphone: what the sound card's input
 * carries, after nothing but the engine's own clean-up.
 *
 * It listens on a thread of its own, a hundred times a second, and keeps what it heard until the
 * page asks: a picture that stands still for seconds (a slow frame, a box busy with something else)
 * loses no note, and an answer never waits for a frame to be asked for.
 */
internal class DojoEar(private val slides: Boolean = true) {
    private companion object {
        /** A five-string's low B is 31 Hz, a four-string's low E 41 Hz (37 tuned down to D), the G string's 12th fret 196 Hz. */
        const val LOW_FIVE = 28f
        const val LOW_FOUR = 35f
        const val HIGH_HZ = 450f
        const val EVERY_MS = 8L
        /** Plucks waiting for their note at most (a burst of them: the oldest let go). */
        const val MAX_WAITING = 32
        /** Nobody has asked what was heard for this long: the page is out of sight (Home, the box asleep). */
        const val UNASKED_NS = 15_000_000_000L
    }

    private val starts = java.util.concurrent.ConcurrentLinkedQueue<Onset>()
    private val heard = java.util.concurrent.ConcurrentLinkedQueue<Heard>()
    @Volatile private var waiting = 0
    /** Which listening is the one that counts: a reset or a close ends the one before it. */
    private val run = java.util.concurrent.atomic.AtomicInteger(0)
    private var candidate = -1
    private var candidateSince = 0L
    private var lastMidi = -1
    private var lastVersion = -1L
    private var readings = 0
    @Volatile private var started = false
    @Volatile private var askedAt = 0L

    /** Every pluck so far has its note (or never will). */
    val settled: Boolean get() = waiting == 0 && starts.isEmpty() && heard.isEmpty()

    /** Starts listening from now (what came before is not this question's). */
    fun reset() {
        val my = run.incrementAndGet()
        // (past every start kept: from the first of them, only 64 were taken here, and the rest
        // came as the lesson's own first notes, long before any beat: the speed critic, round 24)
        val cursor = longArrayOf(Long.MAX_VALUE)
        if (Jam.live) Jam.onsets(cursor, LongArray(64), FloatArray(64))
        starts.clear()
        heard.clear()
        waiting = 0
        candidate = -1
        lastMidi = -1
        readings = 0
        askedAt = System.nanoTime()
        started = true
        val low = if (Neck.low < 0) LOW_FIVE * (if (Theory.sounding(0) < 0) 0.89f else 1f) else LOW_FOUR
        Thread({ listen(my, cursor, low) }, "NeonDojoEar").apply { isDaemon = true; start() }
    }

    /** The page is left: nothing listens any more. */
    fun close() { run.incrementAndGet(); started = false }

    private fun listen(my: Int, cursor: LongArray, low: Float) {
        val frames = LongArray(64)
        val dbs = FloatArray(64)
        val out = FloatArray(4)
        /** Plucks whose note isn't known yet, oldest first. */
        val plucks = ArrayDeque<Onset>()
        while (run.get() == my) {
            // (left standing behind Home or a sleeping box it listened a hundred times a second for ever,
            // and kept every note: it stops, and the next question starts it anew; speed critic, round 31)
            if (System.nanoTime() - askedAt > UNASKED_NS) {
                if (run.compareAndSet(my, my + 1)) { waiting = 0; starts.clear(); heard.clear(); started = false }
                return
            }
            if (Jam.live) {
                val n = Jam.onsets(cursor, frames, dbs)
                for (i in 0 until n) plucks.addLast(Onset(frames[i], dbs[i]))
                while (plucks.size > MAX_WAITING) plucks.removeFirst()
                waiting = plucks.size
                if (run.get() != my) return
                for (i in 0 until n) starts.add(Onset(frames[i], dbs[i]))
                while (plucks.isNotEmpty()) {
                    val p = plucks.first()
                    val status = Jam.pluckNote(p.frame, low, HIGH_HZ, out)
                    if (status == 0) break // (not played long enough yet: asked again in a moment)
                    plucks.removeFirst()
                    // (-1: a muted or ghost note, no clear pitch: it still counted for timing)
                    if (status != 1 || run.get() != my) continue
                    val m = out[2].roundToInt()
                    heard.add(Heard(Theory.written(m), (out[2] - m) * 100f, p.frame, p.db))
                }
                waiting = plucks.size
            }
            try { Thread.sleep(EVERY_MS) } catch (_: InterruptedException) { return }
        }
    }

    /** What was heard since the last call: note starts (for timing) and notes (for pitch). */
    fun poll(onsets: MutableList<Onset>, notes: MutableList<Heard>) {
        askedAt = System.nanoTime()
        if (!Jam.live) return
        if (!started) reset()
        while (true) {
            onsets += starts.poll() ?: break
            candidate = -1
            readings = 0
        }
        while (true) {
            val h = heard.poll() ?: break
            notes += h
            lastMidi = h.midi
        }
        if (waiting > 0 || !slides) return
        // (one reading per tuner update, the poll's own pace)
        val version = Jam.reads
        if (version == lastVersion) return
        lastVersion = version
        val note = Jam.note
        val midi = note?.midi?.roundToInt()?.let { Theory.written(it) } ?: -1
        // no pluck: a new pitch held for three readings is a hammer-on or a slide
        // (the same note an octave off is the tuner's flip on a fading string, not a new note)
        if (midi < 0 || (lastMidi >= 0 && Math.floorMod(midi - lastMidi, 12) == 0)) { candidate = -1; readings = 0; return }
        if (midi == candidate) readings++ else { candidate = midi; readings = 1; candidateSince = Jam.frame() }
        if (readings >= 3) {
            notes += Heard(midi, note!!.cents, candidateSince, -30f)
            lastMidi = midi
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
