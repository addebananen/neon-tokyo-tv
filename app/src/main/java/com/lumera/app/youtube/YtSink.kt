package com.lumera.app.youtube

import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.ForwardingAudioSink
import java.nio.ByteBuffer

/**
 * Neon Tokyo OS: the way YouTube's sound takes to the TV, with [join] on it for the seconds where one
 * song goes over into another. Everything else, a video's sound above all, goes straight through.
 */
@OptIn(UnstableApi::class)
internal class YtSink(private val tv: AudioSink) : ForwardingAudioSink(tv), SongJoin.Out {
    val join = SongJoin(this)

    private class Asked(val format: Format, val bufferSize: Int, val channels: IntArray?)

    /** The TV has part of what was handed to it last, and must be handed the same again. */
    private var partly = false
    private var failed = false
    /** Where what was handed on last ends. */
    private var handedToUs = 0L

    override fun configure(inputFormat: Format, specifiedBufferSize: Int, outputChannels: IntArray?) {
        val plain = inputFormat.sampleMimeType == MimeTypes.AUDIO_RAW && inputFormat.pcmEncoding == C.ENCODING_PCM_16BIT &&
            inputFormat.encoderDelay <= 0 && inputFormat.encoderPadding <= 0 && outputChannels == null && inputFormat.channelCount in 1..2 && inputFormat.sampleRate > 0
        join.config(Asked(inputFormat, specifiedBufferSize, outputChannels), SongJoin.Format(inputFormat.sampleRate, inputFormat.channelCount, plain))
    }

    override fun handleBuffer(buffer: ByteBuffer, presentationTimeUs: Long, encodedAccessUnitCount: Int): Boolean {
        if (!join.empty || (join.gathers && !partly)) return join.take(buffer, presentationTimeUs)
        if (!partly) handedToUs = endOf(buffer, presentationTimeUs)
        val all = tv.handleBuffer(buffer, presentationTimeUs, encodedAccessUnitCount)
        partly = !all
        return all
    }

    override fun handleDiscontinuity() = join.turn()

    override fun playToEndOfStream() {
        // (only a failed write is listened for from here)
        if (!join.empty) try { join.end() } catch (e: AudioSink.InitializationException) { throw AudioSink.WriteException(FAILED, e.format, e.isRecoverable) }
        if (join.empty) tv.playToEndOfStream()
    }

    override fun isEnded(): Boolean = join.empty && tv.isEnded

    // (asked on every round of the player's own loop: what is held goes on to the TV here also while
    // nothing new comes, or the end of a song would stop for the next one's network. What the TV says
    // no to with an exception is said again where the player listens for it)
    override fun hasPendingData(): Boolean {
        if (!join.empty) try { join.pump() } catch (e: Exception) {
            if (!failed) Log.w(TAG, "join: ${e.message ?: e.javaClass.simpleName}")
            failed = true
            // (what is held is nothing the player can count on being heard)
            return tv.hasPendingData()
        }
        return !join.empty || tv.hasPendingData()
    }

    override fun flush() { join.clear(); partly = false; failed = false; tv.flush() }
    override fun reset() { join.clear(); partly = false; failed = false; tv.reset() }

    // ---- [SongJoin.Out] ----

    override fun sound(pcm: ByteBuffer, timeUs: Long): Boolean {
        if (pcm.position() == 0) handedToUs = endOf(pcm, timeUs)
        return tv.handleBuffer(pcm, timeUs, 1)
    }

    override fun config(what: Any) {
        val a = what as Asked
        // (once the sound is on its way the player listens for a failed write, not for this)
        if (join.empty) tv.configure(a.format, a.bufferSize, a.channels)
        else try { tv.configure(a.format, a.bufferSize, a.channels) } catch (e: AudioSink.ConfigurationException) { throw AudioSink.WriteException(FAILED, a.format, false) }
    }

    override fun turn() = tv.handleDiscontinuity()

    override fun aheadUs(): Long {
        val at = tv.getCurrentPositionUs(false)
        return if (at == AudioSink.CURRENT_POSITION_NOT_SET) 0L else handedToUs - at
    }

    override fun say(text: String) { Log.i(TAG, text) }

    private fun endOf(pcm: ByteBuffer, timeUs: Long): Long {
        val f = join.format ?: return timeUs
        return if (f.rate <= 0 || f.channels <= 0) timeUs else timeUs + pcm.remaining() / (2L * f.channels) * 1_000_000L / f.rate
    }

    private companion object {
        const val TAG = "NeonYouTube"
        /** AudioTrack.ERROR. */
        const val FAILED = -1
    }
}
