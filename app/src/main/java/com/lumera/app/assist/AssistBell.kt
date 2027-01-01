package com.lumera.app.assist

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/**
 * The sound of a time that has come: a glass bell over water, two notes and their echo, made here
 * (no file). It begins low and comes nearer, and never startles; an alarm rises further.
 */
internal class AssistBell {
    private var track: AudioTrack? = null
    @Volatile private var on = false

    /** [times]: how often at most; a reminder rings once. */
    fun start(rising: Boolean, times: Int = 120) {
        on = true
        kotlin.concurrent.thread(name = "assist-bell") {
            runCatching {
                val t = AudioTrack.Builder()
                    .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANT).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                    .setAudioFormat(AudioFormat.Builder().setSampleRate(RATE).setEncoding(AudioFormat.ENCODING_PCM_FLOAT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                    .setBufferSizeInBytes(RATE).setTransferMode(AudioTrack.MODE_STREAM).build()
                track = t
                t.play()
                val once = bar()
                var n = 0
                while (on && n < times) {
                    val loud = if (rising) (0.10f + n * 0.05f).coerceAtMost(0.7f) else (0.22f + n * 0.04f).coerceAtMost(0.5f)
                    var at = 0
                    while (on && at < once.size) {
                        val k = minOf(2205, once.size - at)
                        val b = FloatArray(k) { once[at + it] * loud }
                        if (t.write(b, 0, k, AudioTrack.WRITE_BLOCKING) <= 0) return@runCatching
                        at += k
                    }
                    n++
                }
            }
            runCatching { track?.stop(); track?.release() }
            track = null
        }
    }

    fun stop() { on = false; runCatching { track?.pause(); track?.flush() } }

    companion object {
        private const val RATE = 44_100

        /** One turn of it, two and a half seconds. */
        internal fun bar(): FloatArray {
            val x = FloatArray((RATE * 2.5f).toInt())
            fun note(at: Float, hz: Float, loud: Float) {
                val from = (at * RATE).toInt()
                for (i in from until x.size) {
                    val t = (i - from) / RATE.toFloat()
                    val begin = (t / 0.004f).coerceAtMost(1f)
                    fun part(m: Float, a: Float, d: Float) = a * exp(-t * d) * sin(2 * PI * hz * m * t).toFloat()
                    x[i] += loud * begin * (part(1f, 0.6f, 2.6f) + part(2.01f, 0.22f, 4.4f) + part(2.99f, 0.10f, 7f) + part(5.4f, 0.05f, 13f))
                }
            }
            for ((at, a) in listOf(0f to 0.5f, 0.34f to 0.16f, 0.68f to 0.06f)) { note(at, 587.33f, a); note(at + 0.19f, 880f, a * 0.9f) }
            // (its end meets its beginning)
            for (i in 0 until 2205) x[x.size - 1 - i] *= i / 2205f
            return x
        }
    }
}
