package com.lumera.app.jam

import android.content.Context
import android.util.Log
import androidx.annotation.OptIn
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import com.lumera.app.youtube.YtParty
import com.lumera.app.youtube.YtPlayback
import java.nio.ByteBuffer
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.tanh
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** Who plays the bass of the record: it does, the two take turns, or the player alone. */
internal enum class Lead(val label: String, val says: String) {
    Record("Record", "The record plays its own bass"),
    Turns("Turns", "One round the record plays the bass, the next one you do"),
    You("You", "The record leaves its bass out: you are the bass");

    /** In the panel's own line: whose the bass is, and what OK makes of it. */
    val named: String get() = when (this) { Record -> "the record"; Turns -> "by turns"; You -> "you" }
    val ok: String get() = when (this) {
        Record -> "The record plays its own bass · OK: take turns"
        Turns -> "One round each, the record first · OK: you alone"
        You -> "You are this song's bass · OK: the record"
    }
}

/**
 * Takes the bass out of a record: what sounds under [CUT]. A kick drum is down there too, but it comes
 * with a click of its own far above, which a plucked string has little of: where the two come together the
 * low end opens for a moment, and only for what rises over what sounded there already. So the kick stays
 * and the song keeps its floor. Everything above goes through as it came. Only numbers, no Android.
 */
internal class BassOut(private val rate: Int, private val channels: Int) {
    /** One second order filter (RBJ), for each channel its own memory. */
    private inner class Two(high: Boolean) {
        private val w = 2 * PI * CUT / rate
        private val al = sin(w) / (2 * 0.70710678)
        private val a0 = 1 + al
        private val b0 = ((if (high) 1 + cos(w) else 1 - cos(w)) / 2 / a0)
        private val b1 = ((if (high) -(1 + cos(w)) else 1 - cos(w)) / a0)
        private val a1 = (-2 * cos(w) / a0)
        private val a2 = ((1 - al) / a0)
        private val z1 = DoubleArray(channels)
        private val z2 = DoubleArray(channels)
        fun run(c: Int, x: Double): Double { val y = b0 * x + z1[c]; z1[c] = b1 * x - a1 * y + z2[c]; z2[c] = b0 * x - a2 * y; return y }
        fun clear() { z1.fill(0.0); z2.fill(0.0) }
    }
    // (two after each other each way: together they add up to the record again, flat)
    private val lowA = Two(false); private val lowB = Two(false)
    private val highA = Two(true); private val highB = Two(true)
    private val low = DoubleArray(channels)
    private val high = DoubleArray(channels)
    private fun per(sec: Double) = 1 - exp(-1 / (sec * rate))
    private val fastUp = per(0.002); private val fastDown = per(0.030)
    private val slowUp = per(0.090); private val slowDown = per(0.240)
    private var fast = 0.0; private var slow = 0.0
    /** The click: one band about 3.4 kHz, how loud it is now and how loud it has been. */
    private val cw = 2 * PI * minOf(3_400.0, rate * 0.4) / rate
    private val ca0 = 1 + sin(cw) / (2 * 0.8)
    private val cb = sin(cw) / (2 * 0.8) / ca0; private val ca1 = -2 * cos(cw) / ca0; private val ca2 = (1 - sin(cw) / (2 * 0.8)) / ca0
    private var cz1 = 0.0; private var cz2 = 0.0; private var cz3 = 0.0; private var cz4 = 0.0
    private val tickUp = per(0.0006); private val tickDown = per(0.006)
    private val wasUp = per(0.030); private val wasDown = per(0.120)
    private var tick = 0.0; private var ticks = 0.0
    /** Samples since the click, and since the low end rose; and how long it stays open. */
    private var sinceTick = FAR; private var sinceLow = FAR; private var rose = false; private var struck = 0.0
    private var hold = 0
    private var open = 0.0
    private val opens = per(0.0015); private val shuts = per(0.012)
    private val near = (0.014 * rate).toInt()
    /** How much of the record's bass is out, 0..1, on its way to [to]; and the filters' own way in. */
    private var gone = 0.0
    private var mixed = 0.0
    private val goes = 1.0 / (GOES * rate); private val comes = 1.0 / (0.10 * rate); private val mixes = 1.0 / (0.030 * rate)
    /** Nothing is done to the sound: it can pass as it is. */
    val idle: Boolean get() = mixed == 0.0 && gone == 0.0

    fun clear() { lowA.clear(); lowB.clear(); highA.clear(); highB.clear(); fast = 0.0; slow = 0.0; cz1 = 0.0; cz2 = 0.0; cz3 = 0.0; cz4 = 0.0; tick = 0.0; ticks = 0.0; sinceTick = FAR; sinceLow = FAR; rose = false; struck = 0.0; hold = 0; open = 0.0 }

    /** One moment of all its channels, in place; [out]: the bass is to be gone now. */
    fun run(x: DoubleArray, out: Boolean) {
        gone = if (out) minOf(1.0, gone + goes) else maxOf(0.0, gone - comes)
        mixed = if (out || gone > 0) minOf(1.0, mixed + mixes) else maxOf(0.0, mixed - mixes)
        if (mixed == 0.0) return
        var sum = 0.0; var all = 0.0
        for (c in 0 until channels) { all += x[c]; low[c] = lowB.run(c, lowA.run(c, x[c])); high[c] = highB.run(c, highA.run(c, x[c])); sum += low[c] }
        val e = abs(sum / channels)
        fast += (e - fast) * if (e > fast) fastUp else fastDown
        slow += (e - slow) * if (e > slow) slowUp else slowDown
        val m = all / channels
        // (twice, so a strong low note doesn't reach up into it)
        val y = cb * m + cz1; cz1 = -ca1 * y + cz2; cz2 = -cb * m - ca2 * y
        val y2 = cb * y + cz3; cz3 = -ca1 * y2 + cz4; cz4 = -cb * y - ca2 * y2
        val k = abs(y2)
        tick += (k - tick) * if (k > tick) tickUp else tickDown
        ticks += (k - ticks) * if (k > ticks) wasUp else wasDown
        if (tick > ticks * 2.6 && tick > 0.006) { sinceTick = 0; struck = maxOf(struck, tick) } else if (sinceTick < FAR) { sinceTick++; if (sinceTick > near) struck = 0.0 }
        val up = fast > slow * STRUCK && fast > 0.01
        if (up && !rose) sinceLow = 0 else if (sinceLow < FAR) sinceLow++
        rose = up
        if (sinceTick < near && sinceLow < near && struck > fast * CLICKS) { hold = (0.035 * rate).toInt(); sinceTick = FAR; sinceLow = FAR } else if (hold > 0) hold--
        // (what was there before the stroke is still the bass's: only what came on top of it goes through)
        val over = if (hold > 0) (1 - slow / maxOf(fast, 1e-6)).coerceIn(0.0, 1.0) else 0.0
        open += (over - open) * if (over > open) opens else shuts
        val g = 1 - gone * (1 - LEFT) * (1 - open)
        val less = 1 - (1 - LESS) * gone
        for (c in 0 until channels) x[c] = knee(x[c] + ((low[c] * g + high[c]) * less - x[c]) * mixed)
    }

    /** The filters turn the sound's phase, and a record pressed to the top then stands over it: bent there, not cut. */
    private fun knee(v: Double): Double { val a = abs(v); return if (a <= TOP) v else { val b = TOP + (1 - TOP) * tanh((a - TOP) / (1 - TOP)); if (v < 0) -b else b } }

    companion object {
        /** Hz: under it lies the bass's own string, over it the voice. */
        const val CUT = 190.0
        /** Seconds it takes to go. */
        const val GOES = 0.20
        /** What is left of it: some 28 dB under. */
        const val LEFT = 0.04
        private const val STRUCK = 1.7
        /** The record stands back a little where the player is its bass: 2 dB. */
        const val LESS = 0.794
        /** A kick's click against its stroke: a string's is fainter. */
        private const val CLICKS = 0.15
        private const val TOP = 0.9
        private const val FAR = 1 shl 20
    }
}

/**
 * Whose turn it is, in the song's own time: a round for the record, a round for the player. It goes over
 * only where the round begins again (its key's own chord, if it is in it), and never sooner than a
 * listener needs to have heard one. Only numbers, no Android.
 */
internal class Turns {
    /** From [at] on (the song's seconds) the bass is the player's, or the record's. */
    class Turn(val at: Double, val yours: Boolean)
    private val all = ArrayDeque<Turn>()
    private var home = -1

    fun clear() { all.clear(); home = -1 }

    /** What the round says at [t]; [key]: the key's root, -1 unknown. */
    fun step(h: SongRound.Here?, key: Int, t: Double) {
        if (h == null || h.of == 0 || h.next == null || h.nextAt == null) {
            // (it lost its way: the record has its bass back, and they start over when it is found again)
            if (yours(t)) { trim(t); all.addLast(Turn(t, false)) }
            return
        }
        if (home < 0) home = if (key >= 0) key else h.now.root
        val last = all.lastOrNull()
        // (one that was foretold moves with the chord it was foretold for)
        if (last != null && last.at > t) { if (abs(last.at - h.nextAt) < 0.6 && last.at != h.nextAt) { all.removeLast(); all.addLast(Turn(h.nextAt, last.yours)) }; return }
        if (h.nextAt - t > SOON) return
        val since = h.nextAt - (last?.at ?: -1e9)
        // (the key's own chord never comes in this round: any place will do once it is long enough)
        if (since < LEAST || (h.next.root != home && since < 2.5 * LEAST)) return
        trim(t)
        all.addLast(Turn(h.nextAt, !(last?.yours ?: false)))
    }

    private fun trim(t: Double) { while (all.isNotEmpty() && all.last().at > t) all.removeLast(); while (all.size > 6) all.removeFirst() }

    fun yours(t: Double): Boolean = all.lastOrNull { it.at <= t }?.yours ?: false
    /** The next time it goes over, if that is known. */
    fun next(t: Double): Turn? = all.lastOrNull()?.takeIf { it.at > t }
    /** How many times it has gone over. */
    fun gone(t: Double): Int = all.count { it.at <= t }

    companion object {
        /** A turn is at least this long, and foretold at most this far ahead (the sound is made ahead of the room). */
        const val LEAST = 6.0
        const val SOON = 1.6
    }
}

/**
 * The record makes room: with the bass in, YouTube's music can leave its own bass out, for good or every
 * other round, and the player is the bass of the song. Kept as it was set. What is heard is what is
 * taken out of: no other copy of the song is fetched or kept.
 */
@OptIn(UnstableApi::class)
internal object TheirBass {
    private const val TAG = "TheirBass"
    var lead by mutableStateOf(Lead.Record)
        private set
    private var app: Context? = null
    val turns = Turns()

    /** Read on the player's own thread. */
    @Volatile private var out = false
    @Volatile private var flipAt = Double.NaN
    /** How far the player's thread has come (its own seconds), and that against the ear's. */
    @Volatile private var done = 0.0
    private val offs = ArrayDeque<Double>()

    /** What was chosen for each song (the newest last), and for one never asked about: the last choice made while playing. */
    private val picked = LinkedHashMap<String, Lead>()
    private var usual by mutableStateOf(Lead.Record)
    /** Bumped as a song's own choice changes, so what shows it draws again. */
    private var version by mutableIntStateOf(0)
    private var song: String? = null
    /** A song is playing, not a video or a talk, and not for a whole party: only then the record leaves room. */
    private var fits = false
    private var watch: kotlinx.coroutines.Job? = null

    fun init(c: Context) {
        app = c.applicationContext
        usual = Lead.entries.getOrElse(prefs()?.getInt("their_bass", 0) ?: 0) { Lead.Record }
        picked.clear()
        prefs()?.getString("their_bass_songs", null)?.split(',')?.forEach { v -> v.split(':').takeIf { it.size == 2 }?.let { (id, n) -> Lead.entries.getOrNull(n.toIntOrNull() ?: -1)?.let { picked[id] = it } } }
        lead = leadOf(song)
        if (watch == null) watch = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Main.immediate).launch {
            combine(YtPlayback.state.map { it.video?.id to it.songMode }.distinctUntilChanged(), YtParty.info.map { it != null }.distinctUntilChanged()) { p, party -> Triple(p.first, p.second, party) }.collect { (id, plays, party) ->
                song = id
                fits = id != null && plays && !party
                lead = leadOf(id)
                update()
            }
        }
    }
    private fun prefs() = app?.getSharedPreferences("neon_os_jam", Context.MODE_PRIVATE)

    /** Who plays the bass of this song: as it was chosen for it, else as the last one was. */
    fun leadOf(id: String?): Lead { version; return picked[id] ?: usual }

    fun next() = pick(Lead.entries[(lead.ordinal + 1) % Lead.entries.size])
    /** From the panel, for the song that plays and those never asked about; with [id], for that song alone. */
    fun pick(l: Lead, id: String? = null) {
        val of = id ?: song
        if (leadOf(of) == l && (id != null || usual == l)) return
        if (id == null) usual = l
        if (of != null) { picked.remove(of); picked[of] = l; while (picked.size > 200) picked.remove(picked.keys.first()) }
        version++
        prefs()?.edit()?.putInt("their_bass", usual.ordinal)?.putString("their_bass_songs", picked.entries.joinToString(",") { "${it.key}:${it.value.ordinal}" })?.apply()
        Log.i(TAG, "the record's bass: ${l.name}${if (id != null) " for one song" else ""}")
        // (the turns go by the song's round, which the chord ear finds)
        if (l == Lead.Turns && id == null && !JamSong.enabled) JamSong.setChords(true)
        if (of != song) return
        lead = l
        turns.clear()
        update()
    }

    /** There is a bass in to be the song's: the guitar leaves the record alone. */
    val can: Boolean get() = Jam.live && !Jam.guitar
    private val now: Boolean get() = can && (fits || JamSong.demo)

    fun update() {
        if (!now || lead == Lead.Record || (lead == Lead.Turns && !JamSong.listening)) { out = false; flipAt = Double.NaN; turns.clear() }
        else if (lead == Lead.You) { out = true; flipAt = Double.NaN }
    }
    /** Another song, or a jump in this one: where its round stands is not known, and the record has its bass until it is. */
    fun clear() { turns.clear(); offs.clear(); update(); if (lead == Lead.Turns) { out = false; flipAt = Double.NaN } }

    /** Every look of the ear, which had heard [heard] seconds; [h] and [t] as the sound is made, ahead of the room. */
    fun look(h: SongRound.Here?, key: Int, t: Double, heard: Double) {
        offs.addLast(done - heard); while (offs.size > 14) offs.removeFirst()
        if (!now || lead != Lead.Turns) return
        val was = turns.next(t)
        turns.step(h, key, t)
        val n = turns.next(t)
        if (n != null && n !== was) Log.i(TAG, "${if (n.yours) "yours" else "the record's"} in ${"%.1f".format(java.util.Locale.ROOT, n.at - t)} s")
        // (the player's thread is told when, not now: it goes over on the beat, whatever this thread does)
        // (out before the beat, so the first root is the player's alone; back on it)
        if (n != null) { flipTo = n.yours; flipAt = n.at + offs.max() - if (n.yours) BassOut.GOES else 0.0 } else { flipAt = Double.NaN; out = turns.yours(t) }
    }
    @Volatile private var flipTo = false

    /** In turns with a record whose round is not known yet: nothing goes over until it is. */
    fun looks(h: SongRound.Here?): Boolean = now && lead == Lead.Turns && (h == null || h.of == 0)

    /** Whether the bass is the player's as the room hears the song at [t]. */
    fun yours(t: Double): Boolean = now && (lead == Lead.You || (lead == Lead.Turns && turns.yours(t)))

    /** On YouTube's way to the speakers, after the chord ear: that one hears the whole record. */
    fun processor(): AudioProcessor = Way()

    private class Way : BaseAudioProcessor() {
        private var bass: BassOut? = null
        private var x = DoubleArray(2)
        override fun onConfigure(f: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat =
            if (f.encoding == C.ENCODING_PCM_16BIT && f.channelCount in 1..2) f else AudioProcessor.AudioFormat.NOT_SET

        // (put away twice, it has no format the second time)
        override fun onFlush() { if (!isActive) { bass = null; return }; val f = inputAudioFormat; bass = BassOut(f.sampleRate, f.channelCount); x = DoubleArray(f.channelCount) }
        override fun onReset() { bass = null }

        override fun queueInput(input: ByteBuffer) {
            val size = input.remaining()
            if (size == 0) return
            val f = inputAudioFormat
            val n = size / 2 / f.channelCount
            val b = bass
            val to = replaceOutputBuffer(size)
            val at = flipAt
            if (b == null || (b.idle && !out && !(at <= done + n.toDouble() / f.sampleRate))) to.put(input)
            else {
                if (b.idle) b.clear()
                val order = java.nio.ByteOrder.nativeOrder()
                input.order(order); to.order(order)
                val step = 1.0 / f.sampleRate
                var t = done
                var now = out
                repeat(n) {
                    if (at <= t) now = flipTo
                    for (c in x.indices) x[c] = input.short / 32_768.0
                    b.run(x, now)
                    for (c in x.indices) to.putShort((x[c] * 32_768.0).coerceIn(-32_768.0, 32_767.0).roundToInt().toShort())
                    t += step
                }
                if (at <= t) { out = flipTo; if (flipAt == at) flipAt = Double.NaN }
                while (input.hasRemaining()) to.put(input.get())
            }
            done += n.toDouble() / f.sampleRate
            to.flip()
        }
    }
}
