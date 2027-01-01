package com.lumera.app.remote_input.phone

import android.content.Context
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.util.Log
import com.lumera.app.launcher.Glyph
import com.lumera.app.launcher.PhoneSeats
import com.lumera.app.overlay.Handed
import com.lumera.app.overlay.NeonOverlayService
import com.lumera.app.overlay.PlaybackSignal
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/**
 * Neon Tokyo OS: the sound goes along. What the box plays is heard on a phone too, as one walks out
 * to the kitchen: a plain sound stream, so the phone plays it with its screen locked, as it would
 * the radio. The living room keeps its own sound, or goes quiet until they are back.
 *
 * The samples come from [PhoneEar], in the box's own players; nothing is copied while no phone
 * listens. Sound that goes to a soundbar still packed (Dolby, DTS) never passes here ([packed]): a
 * film's is decoded on the box for as long as a phone has it ([opener]).
 */
internal object PhoneSound {
    private const val TAG = "PhoneSound"
    const val RATE = 48_000
    private const val BITS = 192_000
    /** Nothing to send for this long: what is played stands still, and the stream goes on with silence. */
    private const val WAIT_FRAMES = RATE / 4
    /** More than this ahead of the clock (a video at twice its speed): left out. */
    private const val AHEAD_FRAMES = RATE * 2
    /** A phone that hasn't taken this much (about four seconds) is out of reach. */
    private const val HELD = 190

    private val takers = CopyOnWriteArrayList<Taker>()
    private val ears = CopyOnWriteArrayList<Any>()
    private val fifo = ArrayBlockingQueue<ShortArray>(400)
    private var pump: Thread? = null

    /** A phone listens: the ears hand over what they hear. */
    @Volatile var wanted = false
        private set

    /** The living room is quiet: its sound fades out on its way to the TV, and back in after. */
    @Volatile var quiet = false
        private set

    /** What plays now can be taken along. */
    val can: Boolean get() = if (packed) opener != null else ears.isNotEmpty()

    /**
     * The film's player, which can unpack its sound for a phone (true), and let it go straight to the
     * soundbar again once none listens (false). Called from any thread.
     */
    @Volatile var opener: ((Boolean) -> Unit)? = null

    /** A film's sound goes to the soundbar as it is in the file: there is nothing here to hear. */
    val packed: Boolean get() = PlaybackSignal.current?.let { it.playing && it.audioPassthrough == true } == true

    val phones: Int get() = takers.size

    /** A player's sound starts or ends passing by ([PhoneEar]). */
    fun hears(ear: Any, on: Boolean) {
        val had = ears.isNotEmpty()
        if (on) { if (ear !in ears) ears += ear } else ears -= ear
        if (had != ears.isNotEmpty()) PhoneRemote.fieldChanged()
    }

    /** From the player's own thread: 48 kHz, two channels. */
    fun give(stereo: ShortArray) { if (wanted) fifo.offer(stereo) }

    /** A phone takes the sound along. One that asks again (a browser asks twice) has its first stream closed. */
    fun take(context: Context, who: String?, name: String?, seat: Int?, still: Boolean): InputStream {
        val t = Taker(who ?: "", Handed.name(name), still)
        val again = takers.filter { it.who == t.who }
        val fresh = again.isEmpty() && System.currentTimeMillis() - (left[t.who] ?: 0L) > 20_000L
        takers += t
        again.forEach { it.close() }
        changed()
        run()
        Log.i(TAG, "the sound goes along with ${t.name.ifEmpty { "a phone" }}${if (quiet) ", the TV is quiet" else ""}")
        if (fresh) say(t, seat)
        return t
    }

    /** That phone's word on whether the living room is to be quiet. */
    fun still(who: String?, on: Boolean): Boolean {
        val t = takers.firstOrNull { it.who == (who ?: "") } ?: return false
        t.still = on
        changed()
        return true
    }

    /** Somebody in the living room turns the volume up: the TV is heard again, whoever wanted it quiet. */
    fun loud() {
        if (!quiet) return
        takers.forEach { it.still = false }
        changed()
        NeonOverlayService.soundSays(Glyph.Tv, "The TV’s sound is back", "It goes on in the phone too")
    }

    private fun say(t: Taker, seat: Int?) {
        val who = t.name.ifEmpty { "a phone" }
        NeonOverlayService.soundSays(Glyph.Phone, if (t.still) "The sound went with $who" else "The sound is with $who too", if (t.still) "Volume up brings it back here" else "It goes on here as before")
        if (seat != null) Log.i(TAG, "seat $seat")
    }

    private fun changed() {
        val was = wanted
        wanted = takers.isNotEmpty()
        if (was != wanted) opener?.invoke(wanted)
        quiet = takers.any { it.still }
        PhoneRemote.fieldChanged()
    }

    private val left = java.util.concurrent.ConcurrentHashMap<String, Long>()

    private fun gone(t: Taker) {
        if (!takers.remove(t)) return
        if (takers.none { it.who == t.who }) left[t.who] = System.currentTimeMillis()
        changed()
        Log.i(TAG, "the sound is back from ${t.name.ifEmpty { "a phone" }}, ${takers.size} left")
    }

    @Synchronized
    private fun run() {
        if (pump?.isAlive == true) return
        fifo.clear()
        pump = Thread({ runCatching { pumps() }.onFailure { Log.w(TAG, "the sound stopped", it); takers.forEach { t -> t.close() } } }, "phone-sound").apply { isDaemon = true; start() }
    }

    /** One encoder for every phone that listens; it goes with the last of them. */
    private fun pumps() {
        val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
        try {
            codec.configure(MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, RATE, 2).apply {
                setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                setInteger(MediaFormat.KEY_BIT_RATE, BITS)
                setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 32_768)
            }, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            codec.start()
            val info = MediaCodec.BufferInfo()
            val nothing = ShortArray(2_048)
            val t0 = System.nanoTime()
            var made = 0L
            var alone = 0L
            var heard = t0
            fun feed(pcm: ShortArray) {
                var at = 0
                while (at < pcm.size) {
                    drain(codec, info)
                    val i = codec.dequeueInputBuffer(20_000)
                    if (i < 0) continue
                    val b = codec.getInputBuffer(i) ?: return
                    b.clear()
                    val n = minOf(pcm.size - at, b.remaining() / 2)
                    b.order(ByteOrder.nativeOrder()).asShortBuffer().put(pcm, at, n)
                    codec.queueInputBuffer(i, 0, n * 2, made * 1_000_000L / RATE, 0)
                    made += n / 2
                    at += n
                }
            }
            while (true) {
                if (takers.isEmpty()) {
                    val now = System.nanoTime()
                    if (alone == 0L) alone = now
                    // (kept a moment: a browser asks for the stream a second time)
                    if (now - alone > 3_000_000_000L) synchronized(this) { if (takers.isEmpty()) { pump = null; return } }
                } else alone = 0L
                val pcm = fifo.poll(20, TimeUnit.MILLISECONDS)
                val clock = (System.nanoTime() - t0) * (RATE / 1000) / 1_000_000L
                // (the film was left long ago: the stream ends, and the living room is never left quiet by it)
                if (pcm != null) heard = System.nanoTime()
                else if (System.nanoTime() - heard > 900_000_000_000L) { heard = System.nanoTime(); Log.i(TAG, "nothing has played for a while"); takers.forEach { it.close() } }
                if (pcm != null) { if (made - clock < AHEAD_FRAMES) feed(pcm) }
                else if (made + WAIT_FRAMES < clock) feed(nothing)
                drain(codec, info)
            }
        } finally {
            runCatching { codec.stop() }
            codec.release()
            fifo.clear()
        }
    }

    private fun drain(codec: MediaCodec, info: MediaCodec.BufferInfo) {
        while (true) {
            val i = codec.dequeueOutputBuffer(info, 0)
            if (i < 0) { if (i == MediaCodec.INFO_TRY_AGAIN_LATER) return else continue }
            if (info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) codec.getOutputBuffer(i)?.let { b ->
                val frame = ByteArray(info.size + Adts.SIZE)
                Adts.header(frame, info.size)
                b.position(info.offset)
                b.get(frame, Adts.SIZE, info.size)
                takers.forEach { it.offer(frame) }
            }
            codec.releaseOutputBuffer(i, false)
        }
    }

    /** One phone's stream, as the server reads it. */
    private class Taker(val who: String, val name: String, @Volatile var still: Boolean) : InputStream() {
        private val queue = LinkedBlockingQueue<ByteArray>()
        private var current = ByteArray(0)
        private var at = 0
        @Volatile private var closed = false

        fun offer(frame: ByteArray) {
            if (closed) return
            // (out on the stairs: the TV gets its sound back rather than stand mute for a phone that is gone)
            if (queue.size > HELD) { Log.i(TAG, "a phone is out of reach"); close(); return }
            queue.offer(frame)
        }

        override fun read(): Int { val one = ByteArray(1); return if (read(one, 0, 1) <= 0) -1 else one[0].toInt() and 0xff }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            while (at >= current.size) {
                if (closed) return -1
                current = try { queue.poll(5, TimeUnit.SECONDS) } catch (e: InterruptedException) { null } ?: return -1
                at = 0
            }
            val n = minOf(len, current.size - at)
            System.arraycopy(current, at, b, off, n)
            at += n
            return n
        }

        override fun available(): Int = current.size - at

        override fun close() {
            if (closed) return
            closed = true
            queue.offer(ByteArray(0))
            gone(this)
        }
    }

    /** What stands before each frame of the stream, so a player can begin anywhere in it. */
    object Adts {
        const val SIZE = 7

        /** AAC-LC, 48 kHz, two channels, [data] bytes after it. */
        fun header(into: ByteArray, data: Int) {
            val all = data + SIZE
            into[0] = 0xFF.toByte()
            into[1] = 0xF1.toByte()
            into[2] = ((1 shl 6) or (3 shl 2)).toByte()
            into[3] = ((2 shl 6) or (all shr 11)).toByte()
            into[4] = (all shr 3).toByte()
            into[5] = (((all and 7) shl 5) or 0x1F).toByte()
            into[6] = 0xFC.toByte()
        }
    }

    /** Any 16-bit sound as the stream has it: two channels at 48 kHz. Keeps its place from one piece to the next. */
    class Mix {
        private val l = FloatArray(4)
        private val r = FloatArray(4)
        private var at = 0.0
        private var rate = 0
        private var out = ShortArray(0)

        fun of(pcm: ByteBuffer, channels: Int, rate: Int): ShortArray {
            if (rate != this.rate) { this.rate = rate; at = 0.0; l.fill(0f); r.fill(0f) }
            val s = pcm.order(ByteOrder.nativeOrder()).asShortBuffer()
            val frames = s.remaining() / channels
            val room = ((frames.toLong() * RATE / rate) + 4).toInt() * 2
            if (out.size < room) out = ShortArray(room)
            val step = rate.toDouble() / RATE
            var n = 0
            for (f in 0 until frames) {
                val i = f * channels
                val a: Float
                val b: Float
                when {
                    channels == 1 -> { a = s.get(i).toFloat(); b = a }
                    // (front, middle, low, behind: the words in the middle are never lost)
                    channels >= 6 -> {
                        val mid = s.get(i + 2) * 0.7071f
                        var x = s.get(i) + mid + s.get(i + 4) * 0.7071f
                        var y = s.get(i + 1) + mid + s.get(i + 5) * 0.7071f
                        if (channels >= 8) { x += s.get(i + 6) * 0.7071f; y += s.get(i + 7) * 0.7071f }
                        a = x * 0.55f; b = y * 0.55f
                    }
                    else -> { a = s.get(i).toFloat(); b = s.get(i + 1).toFloat() }
                }
                if (rate == RATE) { out[n++] = whole(a); out[n++] = whole(b); continue }
                for (k in 0..2) { l[k] = l[k + 1]; r[k] = r[k + 1] }
                l[3] = a; r[3] = b
                while (at < 1.0) {
                    out[n++] = whole(between(l, at.toFloat())); out[n++] = whole(between(r, at.toFloat()))
                    at += step
                }
                at -= 1.0
            }
            return out.copyOf(n)
        }

        private fun whole(x: Float): Short = Math.round(x).coerceIn(-32_768, 32_767).toShort()

        /** A smooth line through four samples, [t] of the way from the second to the third. */
        private fun between(y: FloatArray, t: Float): Float {
            val c1 = 0.5f * (y[2] - y[0])
            val c2 = y[0] - 2.5f * y[1] + 2f * y[2] - 0.5f * y[3]
            val c3 = 0.5f * (y[3] - y[0]) + 1.5f * (y[1] - y[2])
            return ((c3 * t + c2) * t + c1) * t + y[1]
        }
    }
}
