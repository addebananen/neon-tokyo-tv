package com.lumera.app.remote_input.phone

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.AudioProcessorChain
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import java.nio.ByteBuffer

/**
 * Neon Tokyo OS: stands in the sound's way out of one of the box's players. It hands what passes to
 * [PhoneSound] while a phone listens, and fades what goes on to the TV while the living room is to be
 * quiet. With neither, the sound goes through as it came.
 */
@OptIn(UnstableApi::class)
internal class PhoneEar : BaseAudioProcessor() {
    private val mix = PhoneSound.Mix()
    private var loud = 1f
    private var heard = false

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat =
        if (inputAudioFormat.encoding == C.ENCODING_PCM_16BIT && inputAudioFormat.channelCount in intArrayOf(1, 2, 6, 8)) inputAudioFormat
        else AudioProcessor.AudioFormat.NOT_SET

    override fun queueInput(inputBuffer: ByteBuffer) {
        val size = inputBuffer.remaining()
        if (size == 0) return
        val f = inputAudioFormat
        if (!heard) { heard = true; PhoneSound.hears(this, true) }
        if (PhoneSound.wanted) PhoneSound.give(mix.of(inputBuffer.duplicate(), f.channelCount, f.sampleRate))
        val to = if (PhoneSound.quiet) 0f else 1f
        val out = replaceOutputBuffer(size)
        if (loud == to && to == 1f) out.put(inputBuffer)
        else {
            // (0.7 s from one to the other, an even fade to the ear)
            val step = 1f / (f.sampleRate * 0.7f)
            val order = java.nio.ByteOrder.nativeOrder()
            inputBuffer.order(order); out.order(order)
            repeat(size / 2 / f.channelCount) {
                loud = if (to > loud) minOf(to, loud + step) else maxOf(to, loud - step)
                val g = loud * loud
                repeat(f.channelCount) { out.putShort((inputBuffer.short * g).toInt().toShort()) }
            }
            // (a piece that isn't whole samples never stands in the way)
            while (inputBuffer.hasRemaining()) out.put(inputBuffer.get())
        }
        out.flip()
    }

    override fun onReset() {
        if (heard) { heard = false; PhoneSound.hears(this, false) }
        loud = 1f
    }

    /**
     * media3's own way for the sound with the ear at its very end, after the change of speed: before
     * it a film at 1.25x came to the phone faster than it was heard, and was cut in pieces (speed
     * critic, round 32).
     */
    private class Last(private val own: AudioProcessorChain, private val ear: PhoneEar) : AudioProcessorChain by own {
        private val all = own.audioProcessors + ear
        override fun getAudioProcessors(): Array<AudioProcessor> = all
    }

    companion object {
        /** A player's way to the TV, as media3 makes it, with an ear on it. */
        fun sink(context: Context, floats: Boolean, params: Boolean, vararg before: AudioProcessor): AudioSink =
            DefaultAudioSink.Builder(context)
                .setEnableFloatOutput(floats)
                .setEnableAudioTrackPlaybackParams(params)
                .setAudioProcessorChain(Last(DefaultAudioSink.DefaultAudioProcessorChain(*before), PhoneEar()))
                .build()
    }
}
