package com.lumera.app.assist

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.ParcelFileDescriptor
import android.os.Process
import android.util.Log
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.concurrent.thread

/**
 * The first words of a press that finds the voice's process not started: heard from the moment of
 * the press in the overlay's own process, and read by the voice ([VoiceService]) from a pipe as
 * soon as it is there, all of that listening. Nothing of it is kept. Started by the voice alone it
 * heard nothing of what was said in the second or two it takes to come.
 */
internal class FirstWords private constructor(/** Where the voice reads it. */ val out: ParcelFileDescriptor, private val into: ParcelFileDescriptor) {
    @Volatile private var ends = false
    @Volatile private var gone = false

    /** The voice has its own hold on [out] now: with this one let go, it is the voice that ends the listening. */
    fun sent() { runCatching { out.close() } }

    /** The button was let go: what the microphone has heard so far is handed over, and no more. */
    fun end() { ends = true }

    /** Given up. */
    fun drop() { gone = true; ends = true; sent() }

    @SuppressLint("MissingPermission")
    private fun hear() {
        Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
        val rec = runCatching {
            // (six seconds of room with the pipe's own: a slow start loses nothing)
            AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, RATE * 2 * 4).also { it.startRecording() }
        }.getOrNull()
        var heard = 0
        try {
            if (rec?.recordingState != AudioRecord.RECORDSTATE_RECORDING) return
            val s = ShortArray(RATE / 20)
            val b = ByteBuffer.allocate(s.size * 2).order(ByteOrder.LITTLE_ENDIAN)
            ParcelFileDescriptor.AutoCloseOutputStream(into).use { o ->
                while (!gone && heard < RATE * MOST_S) {
                    val n = rec.read(s, 0, s.size, if (ends) AudioRecord.READ_NON_BLOCKING else AudioRecord.READ_BLOCKING)
                    if (n <= 0) break
                    b.clear(); b.asShortBuffer().put(s, 0, n)
                    // (the voice stops reading when it has heard enough: that ends it here too)
                    o.write(b.array(), 0, n * 2)
                    heard += n
                }
            }
        } catch (e: java.io.IOException) {
            // (read to its end, or given up)
        } finally {
            runCatching { into.close() }
            runCatching { rec?.stop() }
            runCatching { rec?.release() }
            Log.i("NeonVoice", "first words: ${heard / (RATE / 1000)} ms heard beside the voice's start")
        }
    }

    companion object {
        private const val RATE = 16_000
        private const val MOST_S = 20

        /** Null where there is nothing to hear with: the voice says why itself. */
        fun begin(context: Context): FirstWords? {
            if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return null
            val (from, to) = runCatching { ParcelFileDescriptor.createPipe() }.getOrNull() ?: return null
            return FirstWords(from, to).also { f -> thread(name = "voice-first") { f.hear() } }
        }
    }
}
