package com.lumera.app.dojo

import android.content.res.AssetFileDescriptor
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.os.Process
import android.util.Log
import java.nio.ByteOrder
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.math.abs

/**
 * The Dojo's own little mixer: its sounds (bells, fanfares, the piano and bass of the questions)
 * decoded once, mixed on one thread into one AudioTrack. Unlike a SoundPool it can be sent to a
 * chosen output, so the sounds come out of the same speakers as the bass (a sound card plugged in
 * would otherwise take them while the bass plays on the TV), and its own peak limiter holds them
 * under the bass mode's ceiling (headphones -12 dB), chords and all.
 */
internal object DojoMixer {
    private const val TAG = "DojoMixer"
    private const val SR = 44_100
    private const val BLOCK = 256
    private const val MAX_VOICES = 24

    /** A decoded sound, mono 16-bit at its own rate. */
    class Clip(val pcm: ShortArray, val rate: Int)

    private class Voice(val clip: Clip, val gain: Float, val step: Double) {
        var pos = 0.0
    }

    private val pending = ConcurrentLinkedQueue<Voice>()
    @Volatile private var hush = false
    @Volatile private var running = false
    @Volatile private var thread: Thread? = null

    /** The output the sounds go to (the bass's), null for the system's pick; and the most they may reach. */
    @Volatile var device: AudioDeviceInfo? = null
    @Volatile var ceiling = 0.5f

    fun start() {
        if (running) return
        running = true
        thread = Thread({ loop() }, "dojo-mixer").apply { start() }
    }

    fun stop() {
        running = false
        thread?.let { runCatching { it.join(300) } }
        thread = null
        pending.clear()
    }

    /** Plays [clip] at [gain], [rate] times its speed (a retuned note). */
    fun play(clip: Clip, gain: Float, rate: Float = 1f) {
        if (!running) return
        pending.add(Voice(clip, gain, rate.toDouble() * clip.rate / SR))
    }

    /** Every sound stops (a lesson left). */
    fun silence() {
        pending.clear()
        hush = true
    }

    private fun loop() {
        Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
        val track = runCatching {
            AudioTrack.Builder()
                .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_FLOAT).setSampleRate(SR).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                .setBufferSizeInBytes(maxOf(AudioTrack.getMinBufferSize(SR, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_FLOAT), BLOCK * 4 * 4))
                .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
        }.onFailure { Log.w(TAG, "no track", it) }.getOrNull()
        if (track == null || track.state != AudioTrack.STATE_INITIALIZED) {
            Log.w(TAG, "the track didn't start: the Dojo plays without its sounds")
            track?.release()
            running = false
            return
        }
        var routed: AudioDeviceInfo? = null
        track.setPreferredDevice(device).also { routed = device }
        track.play()
        val voices = ArrayList<Voice>()
        val buf = FloatArray(BLOCK)
        var env = 0f
        val release = 1f - 1f / (0.15f * SR) // the limiter lets go over about 150 ms
        try {
            while (running) {
                val want = device
                if (want?.id != routed?.id) { track.setPreferredDevice(want); routed = want }
                if (hush) { voices.clear(); hush = false }
                while (true) {
                    val v = pending.poll() ?: break
                    if (voices.size >= MAX_VOICES) voices.removeAt(0)
                    voices.add(v)
                }
                java.util.Arrays.fill(buf, 0f)
                val it = voices.iterator()
                while (it.hasNext()) {
                    val v = it.next()
                    val pcm = v.clip.pcm
                    val last = pcm.size - 1
                    var i = 0
                    while (i < BLOCK) {
                        val p = v.pos
                        val k = p.toInt()
                        if (k >= last) break
                        val f = (p - k).toFloat()
                        val s = (pcm[k] * (1f - f) + pcm[k + 1] * f) * (1f / 32_768f)
                        buf[i] += s * v.gain
                        v.pos = p + v.step
                        i++
                    }
                    if (v.pos.toInt() >= last) it.remove()
                }
                // a peak limiter with no look-ahead (the envelope takes each sample as it comes,
                // so nothing passes the ceiling), letting go slowly
                val c = ceiling.coerceIn(0.05f, 1f)
                for (i in 0 until BLOCK) {
                    val a = abs(buf[i])
                    env = if (a > env) a else env * release
                    if (env > c) buf[i] *= c / env
                }
                if (track.write(buf, 0, BLOCK, AudioTrack.WRITE_BLOCKING) < 0) break
            }
        } catch (t: Throwable) {
            Log.w(TAG, "mixer stopped", t)
        } finally {
            runCatching { track.pause(); track.flush(); track.release() }
            running = false
        }
    }

    /** Decodes a compressed sound (ogg, mp3) to mono 16-bit; null if it can't. */
    fun decode(afd: AssetFileDescriptor): Clip? {
        val ex = MediaExtractor()
        var codec: MediaCodec? = null
        return try {
            ex.setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
            val fmt = ex.getTrackFormat(0)
            ex.selectTrack(0)
            val mime = fmt.getString(MediaFormat.KEY_MIME) ?: return null
            val rate = fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            var ch = fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)
            val c = MediaCodec.createDecoderByType(mime)
            codec = c
            c.configure(fmt, null, null, 0)
            c.start()
            var out = ShortArray(rate * 2)
            var n = 0
            val info = MediaCodec.BufferInfo()
            var inDone = false
            var guard = 0
            while (guard++ < 100_000) {
                if (!inDone) {
                    val i = c.dequeueInputBuffer(5_000)
                    if (i >= 0) {
                        val b = c.getInputBuffer(i) ?: break
                        val size = ex.readSampleData(b, 0)
                        if (size < 0) {
                            c.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inDone = true
                        } else {
                            c.queueInputBuffer(i, 0, size, ex.sampleTime, 0)
                            ex.advance()
                        }
                    }
                }
                val o = c.dequeueOutputBuffer(info, 5_000)
                if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    ch = c.outputFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)
                } else if (o >= 0) {
                    val b = c.getOutputBuffer(o)
                    if (b != null && info.size > 0) {
                        b.position(info.offset)
                        b.limit(info.offset + info.size)
                        val sb = b.order(ByteOrder.nativeOrder()).asShortBuffer()
                        val frames = sb.remaining() / ch
                        if (n + frames > out.size) out = out.copyOf(maxOf(out.size * 2, n + frames))
                        for (f in 0 until frames) {
                            var acc = 0
                            for (k in 0 until ch) acc += sb.get(f * ch + k)
                            out[n++] = (acc / ch).toShort()
                        }
                    }
                    c.releaseOutputBuffer(o, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
                }
            }
            if (n == 0) null else Clip(out.copyOf(n), rate)
        } catch (t: Throwable) {
            Log.w(TAG, "couldn't decode", t)
            null
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            ex.release()
        }
    }
}
