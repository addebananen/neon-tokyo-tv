package com.lumera.app.youtube

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.ArrayDeque
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh

/**
 * Neon Tokyo OS: how one song goes over into the next of another record, on the sound itself. A song's
 * last seconds and the next one's first are held here a moment before they go to the TV, so that the
 * two can be heard at once ("Fade between songs"), and the silence most files end and begin with is cut
 * to a breath: a radio had holes of three, four seconds in it (critic of an evening with music, 26 Dec,
 * round 2). A song that fades out by itself isn't faded a second time: the next one comes in as it was
 * made, over what is left of it ([ebbs]; round 5). A record's own songs never come here: they run into
 * each other as they were made.
 *
 * It gathers from when it is asked to ([want]) until the two songs' join is found and made, handing on
 * what it holds all the while, and then lets everything straight through again. Used on the player's
 * own playback thread only, but for [want].
 */
internal class SongJoin(private val out: Out) {
    /** Where the sound goes from here (the TV's own sink: [YtSink]). */
    interface Out {
        /** [pcm] handed on; false: not all of it, the same again in a moment. */
        fun sound(pcm: ByteBuffer, timeUs: Long): Boolean
        fun config(what: Any)
        /** The next song begins: its times don't follow the last one's. */
        fun turn()
        /** How much is handed on and not yet heard, in microseconds. */
        fun aheadUs(): Long
        fun say(text: String)
    }

    /** A join asked for: the songs over each other for [fadeMs] (0: only the silence between them cut). */
    class Want(val fadeMs: Long)

    @Volatile var want: Want? = null
    private var made: Want? = null
    /** How long the song that came in last was laid over the one before it, in milliseconds (0: it wasn't). */
    @Volatile var laidMs = 0L
        private set

    private sealed interface Step
    private class Sound(val pcm: ByteBuffer, val timeUs: Long) : Step { var begun = false }
    private class Config(val what: Any, val format: Format) : Step
    private object Turn : Step

    /** [plain]: sixteen-bit samples with nothing for the sink to cut off, which is what can be worked on here. */
    data class Format(val rate: Int, val channels: Int, val plain: Boolean)

    private val steps = ArrayDeque<Step>()
    private var held = 0
    private var turned = false
    private var over = false

    /** What the song handed in now is in. */
    @Volatile var format: Format? = null
    /** And the one that was first held here. */
    private var begunIn: Format? = null

    /** Nothing is held here: the sound can go straight on. */
    val empty: Boolean get() = steps.isEmpty()
    /** The sound is to be held here from now on. */
    val gathers: Boolean get() = want.let { it != null && it !== made } && format?.plain == true

    /** What is held is let go of (a seek, another song): the join is made anew when the song's end comes again. */
    fun clear() { steps.clear(); held = 0; turned = false; over = false; made = null; laidMs = 0L }

    /** Takes [pcm] in (a copy of it), or says no for now. */
    fun take(pcm: ByteBuffer, timeUs: Long): Boolean {
        pump()
        if (!gathers || held + pcm.remaining() > ROOM) return false
        if (steps.isEmpty()) begunIn = format
        val copy = ByteBuffer.allocateDirect(pcm.remaining()).order(ByteOrder.nativeOrder())
        copy.put(pcm)
        copy.flip()
        held += copy.remaining()
        val s = Sound(copy, timeUs)
        steps.addLast(s)
        if (turned) {
            val f = format!!
            val own = samples(listOf(s))
            val frames = own.size / f.channels
            if (leadAt < 0) firstSound(own, f.channels, f.rate).let { if (it < frames) leadAt = came + it }
            came += frames
            // (once its first sound is here, and the fade's length of it after that)
            if (came >= minOf(if (leadAt < 0) Int.MAX_VALUE else leadAt, f.rate * MOST_LEAD_MS / 1000) + maxOf(want?.fadeMs ?: 0L, ebbMs) * f.rate / 1000 + f.rate / 10) join()
        }
        pump()
        return true
    }

    /** The song coming in is in [format] from here ([what]: the sink's own words for it). */
    fun config(what: Any, format: Format) {
        this.format = format
        if (steps.isEmpty()) { out.config(what); return }
        steps.addLast(Config(what, format))
        if (!format.plain) join()
    }

    /** The next song comes in from here. */
    fun turn() {
        // (none of the last song is held: there is nothing to join it to)
        if (steps.isEmpty()) { laidMs = 0L; out.turn(); return }
        // (said once more before any of it has come: a song's first samples can be ones to pass over)
        if (turned && came == 0) return
        laidMs = 0L
        // (a second one before the first was joined: a song shorter than the join)
        if (turned) join()
        steps.addLast(Turn)
        turned = true
        came = 0
        leadAt = -1
        ebbMs = 0L
        // (how this one ends says how much of the next is needed for the join)
        val w = want ?: return
        val f = begunIn?.takeIf { it.plain } ?: return
        if (w === made || steps.any { it is Config }) return
        ebbMs = try { samples(steps.filterIsInstance<Sound>()).let { a -> ebb(a, lastSound(a, f.channels, f.rate), f, w) * 1000L / f.rate } } catch (e: OutOfMemoryError) { 0L }
    }

    /** How many frames of [a], which ends at [end], the next song can come in over without either being turned down (0: it doesn't fade by itself). */
    private fun ebb(a: ShortArray, end: Int, f: Format, w: Want): Int {
        // (with a fade asked for: from where it has gone down well under its own level. With none only
        // over what is next to nothing, a breath after it: that song is to be heard to its end)
        val gone = ebbs(a, end, f.channels, f.rate, if (w.fadeMs > 0) EBB else EBB_OUT)
        val lap = if (w.fadeMs > 0) gone else gone - f.rate * (GAP_MS + LEAD_MS) / 1000
        return if (lap >= f.rate * LEAST_EBB_MS / 1000) minOf(lap, f.rate * MOST_EBB_MS / 1000) else 0
    }

    /** No more comes: what is held goes out as it is. */
    fun end() {
        if (!over) { over = true; join() }
        pump()
    }

    fun pump() {
        while (true) {
            val s = steps.peekFirst() ?: return
            // (the next song isn't here yet: the end of this one is let go of only as fast as it is heard)
            if (turned && gathers && !over && s !is Turn && out.aheadUs() > LEAST_AHEAD_US) return
            when (s) {
                is Sound -> { s.begun = true; if (!out.sound(s.pcm, s.timeUs)) return; held -= s.pcm.capacity() }
                is Config -> out.config(s.what)
                Turn -> { out.turn(); turned = false; if (gathers) { made = want; out.say("join: the next song came too late to be joined") } }
            }
            steps.removeFirst()
        }
    }

    /** How much of the next song has come, and where in it its first sound is (-1: none yet). */
    private var came = 0
    private var leadAt = -1
    /** How long the song before goes on fading by itself where the next can come in over it. */
    private var ebbMs = 0L

    /** Makes the join of the two songs held, with what there is of them. */
    private fun join() {
        val w = want ?: return
        if (!turned || w === made) return
        // (no room to work in: the songs follow one another as they came, which is no reason to stop)
        try { join(w) } catch (e: OutOfMemoryError) { made = w; out.say("join: no room for it") }
    }

    private fun join(w: Want) {
        val all = steps.toList()
        val at = all.indexOfFirst { it === Turn }
        if (at < 0) return
        val before = all.take(at)
        val after = all.drop(at + 1)
        val to = after.firstOrNull() as? Config
        val was = begunIn ?: return
        val now = to?.format ?: was
        // (what the sink has begun on it must have to the end)
        val first = before.indexOfFirst { it is Sound && !it.begun }
        val tail = if (first < 0) emptyList() else before.drop(first).filterIsInstance<Sound>()
        val head = after.filterIsInstance<Sound>()
        // (sound that can't be worked on, or that changes on its way: it goes as it came)
        if (!was.plain || !now.plain || before.any { it is Config } || after.count { it is Config } > (if (to != null) 1 else 0)) { made = w; return }
        val fade = (w.fadeMs * now.rate / 1000).toInt()
        val a = samples(tail)
        val b = samples(head)
        val aFrames = a.size / was.channels
        val bFrames = b.size / now.channels
        val most = now.rate * MOST_LEAD_MS / 1000
        val lead = firstSound(b, now.channels, now.rate).coerceAtMost(most)
        made = w
        val end = lastSound(a, was.channels, was.rate).coerceAtLeast(aFrames - was.rate * MOST_TAIL_MS / 1000)
        val same = was.rate == now.rate && was.channels == now.channels
        val ebb = if (same) ebb(a, end, was, w) else 0
        val lap = if (same) minOf(if (ebb > 0) ebb else fade, end, bFrames - lead).coerceAtLeast(0) else 0
        val fresh = ArrayList<Step>(before.take(if (first < 0) before.size else first))
        val aAt = tail.firstOrNull()?.timeUs ?: 0L
        val bAt = head.firstOrNull()?.timeUs ?: 0L
        val laps = lap >= now.rate * LEAST_LAP_MS / 1000
        val silence = (aFrames - end) * 1000L / was.rate + lead * 1000L / now.rate
        if (laps) {
            val from = end - lap
            pieces(a, 0, from, was, aAt, fresh)
            fresh += Turn
            to?.let { fresh += it }
            val mixed = over(a, from, b, lead, lap, now.channels, asMade = ebb > 0)
            pieces(mixed, 0, lap, now, bAt + lead * 1_000_000L / now.rate, fresh)
            pieces(b, lead + lap, bFrames, now, bAt + (lead + lap) * 1_000_000L / now.rate, fresh)
            laidMs = lap * 1000L / now.rate
            out.say((if (ebb > 0) "join: it fades by itself, the next over its last %.1f s, %.1f s of silence left out" else "join: %.1f s over each other, %.1f s of silence left out").format(java.util.Locale.US, lap / now.rate.toFloat(), silence / 1000f))
        } else {
            val cut = silence > GAP_MS + LEAD_MS
            val keep = if (cut) minOf(aFrames, end + was.rate * GAP_MS / 1000) else aFrames
            // (a last song that ended on the note left no silence of its own to keep: the breath is the
            // next one's then, or the two ran into each other; critic of an evening with music, round 3)
            val kept = (keep - end) * 1000L / was.rate
            val skip = if (cut) (lead - (now.rate * (LEAD_MS + GAP_MS - kept) / 1000).toInt()).coerceAtLeast(0) else 0
            // (the two can't be laid over each other, their sound isn't alike: one down, then the other up)
            val half = if (same) 0 else minOf((w.fadeMs * was.rate / 2000).toInt(), end)
            if (half > 0) ramp(a, end - half, half, was.channels, down = true)
            val rise = if (same) 0 else minOf(fade / 2, bFrames - lead).coerceAtLeast(0)
            if (rise > 0) ramp(b, lead, rise, now.channels, down = false)
            pieces(a, 0, keep, was, aAt, fresh)
            fresh += Turn
            to?.let { fresh += it }
            pieces(b, skip, bFrames, now, bAt + skip * 1_000_000L / now.rate, fresh)
            out.say(if (cut) "join: %.1f s of silence cut to %.1f".format(java.util.Locale.US, silence / 1000f, ((keep - end) * 1000L / was.rate + (lead - skip) * 1000L / now.rate) / 1000f)
                else "join: one after the other, as they are" + if (half > 0) ", down and up" else "")
        }
        steps.clear()
        steps.addAll(fresh)
        held = fresh.sumOf { (it as? Sound)?.pcm?.capacity() ?: 0 }
    }

    private fun pieces(pcm: ShortArray, from: Int, to: Int, f: Format, atUs: Long, into: MutableList<Step>) {
        var i = from
        while (i < to) {
            val n = minOf(PIECE, to - i)
            val b = ByteBuffer.allocateDirect(n * f.channels * 2).order(ByteOrder.nativeOrder())
            b.asShortBuffer().put(pcm, i * f.channels, n * f.channels)
            into += Sound(b, atUs + (i - from) * 1_000_000L / f.rate)
            i += n
        }
    }

    private fun samples(of: List<Sound>): ShortArray {
        val all = ShortArray(of.sumOf { it.pcm.remaining() } / 2)
        var i = 0
        of.forEach { val n = it.pcm.remaining() / 2; it.pcm.duplicate().order(ByteOrder.nativeOrder()).asShortBuffer().get(all, i, n); i += n }
        return all
    }

    companion object {
        /** Twenty seconds of a song's end and the join's own of the next: some forty seconds at the most. */
        private const val ROOM = 8 * 1024 * 1024
        private const val PIECE = 4096
        /** (measured to what is heard, a receiver's or a headset's own delay in it: the TV's buffer is the real limit) */
        private const val LEAST_AHEAD_US = 1_000_000L
        private const val LEAST_LAP_MS = 500
        /** The breath left between two songs that aren't laid over each other. */
        const val GAP_MS = 600
        const val LEAD_MS = 100
        private const val MOST_LEAD_MS = 6_000
        private const val MOST_TAIL_MS = 12_000
        /** Softer than some 52 dB under full: nothing one hears in a room. */
        private const val QUIET = 80
        /** Fifteen dB under a song's own level: on its way out. Thirty-five: gone, but for one who listens for it. */
        private const val EBB = 0.178f
        private const val EBB_OUT = 0.0178f
        private const val LEAST_EBB_MS = 1_000
        private const val MOST_EBB_MS = 6_000

        /**
         * How many frames before [end] the song's sound went under [share] of its own level for good, a
         * tenth of a second at a time: 0 for one that ends on the note. Its level: that of the loudest
         * tenth of what is held of it, so a single drum isn't taken for it.
         */
        fun ebbs(pcm: ShortArray, end: Int, channels: Int, rate: Int, share: Float): Int {
            val block = rate / 10
            val n = end / block
            if (block == 0 || n < 20) return 0
            // (counted from its end, so the last of them is whole)
            val level = FloatArray(n) { k ->
                val from = (end - (n - k) * block) * channels
                var sum = 0.0
                for (i in from until from + block * channels) { val v = pcm[i].toDouble(); sum += v * v }
                sqrt(sum / (block * channels)).toFloat()
            }
            val own = level.sortedArray()[n - 1 - n / 10]
            val last = level.indexOfLast { it >= own * share }
            return (n - 1 - last) * block
        }

        /** The frame after the last one that is heard (0: none is), found ten milliseconds at a time. */
        fun lastSound(pcm: ShortArray, channels: Int, rate: Int): Int {
            val block = rate / 100
            var end = pcm.size / channels
            while (end > 0) {
                val from = maxOf(0, end - block)
                for (i in from * channels until end * channels) if (abs(pcm[i].toInt()) > QUIET) return end
                end = from
            }
            return 0
        }

        /** The first frame that is heard (all of them: none is). */
        fun firstSound(pcm: ShortArray, channels: Int, rate: Int): Int {
            val block = rate / 100
            val frames = pcm.size / channels
            var from = 0
            while (from < frames) {
                val to = minOf(frames, from + block)
                for (i in from * channels until to * channels) if (abs(pcm[i].toInt()) > QUIET) return from
                from = to
            }
            return frames
        }

        /**
         * [n] frames of [a] from [aFrom] going down as those of [b] from [bFrom] come up, as loud together
         * as each alone. [asMade]: neither turned down, [a] is on its way out by itself.
         */
        fun over(a: ShortArray, aFrom: Int, b: ShortArray, bFrom: Int, n: Int, channels: Int, asMade: Boolean = false): ShortArray {
            val mixed = ShortArray(n * channels)
            if (asMade) {
                for (i in 0 until n * channels) mixed[i] = soft(a[aFrom * channels + i].toFloat() + b[bFrom * channels + i])
                return mixed
            }
            // (a quarter turn, a little further for each frame: asked for anew by sine and cosine for each
            // of half a million frames, the TV's own buffer could run dry meanwhile)
            val step = PI / 2 / n
            val turnBy = cos(step)
            val turnTo = sin(step)
            var down = cos(step / 2)
            var up = sin(step / 2)
            for (i in 0 until n) {
                val d = down.toFloat()
                val u = up.toFloat()
                for (c in 0 until channels) mixed[i * channels + c] = soft(a[(aFrom + i) * channels + c] * d + b[(bFrom + i) * channels + c] * u)
                val next = down * turnBy - up * turnTo
                up = up * turnBy + down * turnTo
                down = next
            }
            return mixed
        }

        private const val KNEE = 0.85f * 32767f
        /** Two loud songs at once go past full: bent over softly there, never cut off. */
        private fun soft(v: Float): Short {
            val m = abs(v)
            if (m <= KNEE) return v.toInt().toShort()
            val room = 32767f - KNEE
            val bent = KNEE + room * tanh((m - KNEE) / room)
            return (if (v < 0) -bent else bent).toInt().toShort()
        }

        private fun ramp(pcm: ShortArray, from: Int, n: Int, channels: Int, down: Boolean) {
            for (i in 0 until n) {
                val x = (i + 0.5) / n * PI / 2
                val g = (if (down) cos(x) else sin(x)).toFloat()
                for (c in 0 until channels) { val k = (from + i) * channels + c; pcm[k] = (pcm[k] * g).toInt().toShort() }
            }
        }
    }
}
