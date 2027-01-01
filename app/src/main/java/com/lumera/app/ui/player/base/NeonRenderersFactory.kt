package com.lumera.app.ui.player.base

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ForwardingRenderer
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.audio.AudioRendererEventListener
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.ForwardingAudioSink
import androidx.media3.exoplayer.metadata.MetadataOutput
import androidx.media3.exoplayer.text.TextOutput
import androidx.media3.exoplayer.text.TextRenderer
import androidx.media3.exoplayer.video.VideoRendererEventListener
import io.github.assrender.AssHandler
import io.github.assrender.AssTimeRenderer

/**
 * The player's renderers: the subtitle delay (or the ASS renderer's own clock) and the sound
 * sync. Sound sync moves the clock the picture follows, so the picture waits for sound that
 * reaches the ears late (a soundbar, Bluetooth) or hurries for sound that comes early.
 */
@OptIn(UnstableApi::class)
internal class NeonRenderersFactory(
    context: Context,
    private val subtitleDelayUsProvider: () -> Long,
    private val audioDelayUsProvider: () -> Long,
    private val assHandler: AssHandler?
) : DefaultRenderersFactory(context) {

    init {
        // Neon Tokyo OS: the box's hardware decoders first, Android's software ones last
        if (com.lumera.app.os.NeonOs.osPlayer) setMediaCodecSelector(com.lumera.app.os.DecoderManager.selector)
    }

    override fun buildTextRenderers(
        context: Context,
        output: TextOutput,
        outputLooper: Looper,
        extensionRendererMode: Int,
        out: ArrayList<Renderer>
    ) {
        val startIndex = out.size
        super.buildTextRenderers(context, output, outputLooper, extensionRendererMode, out)
        if (assHandler != null) {
            // Raw text/x-ssa reaches the ASS renderer undecoded
            for (renderer in out) {
                if (renderer is TextRenderer) renderer.experimentalSetLegacyDecodingEnabled(true)
            }
        } else {
            for (index in startIndex until out.size) {
                // (a subtitle file read as one sample, a phone's file or one beside an HLS
                // stream, reaches the renderer undecoded: without this the player stopped on
                // "failed runtime check" as one came on, CI film run 523)
                (out[index] as? TextRenderer)?.experimentalSetLegacyDecodingEnabled(true)
                out[index] = DelayedTextRenderer(out[index], subtitleDelayUsProvider)
            }
        }
    }

    override fun createRenderers(
        eventHandler: Handler,
        videoRendererEventListener: VideoRendererEventListener,
        audioRendererEventListener: AudioRendererEventListener,
        textRendererOutput: TextOutput,
        metadataRendererOutput: MetadataOutput
    ): Array<Renderer> {
        val renderers = super.createRenderers(
            eventHandler, videoRendererEventListener, audioRendererEventListener,
            textRendererOutput, metadataRendererOutput
        )
        val handler = assHandler ?: return renderers
        return renderers + AssTimeRenderer(handler)
    }

    override fun buildAudioSink(
        context: Context,
        enableFloatOutput: Boolean,
        enableAudioTrackPlaybackParams: Boolean
    ): AudioSink? {
        // (Neon Tokyo OS: the film's sound can go along with a phone, PhoneSound)
        val sink = (if (com.lumera.app.os.NeonOs.box) com.lumera.app.remote_input.phone.PhoneEar.sink(context, enableFloatOutput, enableAudioTrackPlaybackParams)
        else super.buildAudioSink(context, enableFloatOutput, enableAudioTrackPlaybackParams)) ?: return null
        return SyncedAudioSink(sink, audioDelayUsProvider)
    }
}

@OptIn(UnstableApi::class)
private class DelayedTextRenderer(
    renderer: Renderer,
    private val subtitleDelayUsProvider: () -> Long
) : ForwardingRenderer(renderer) {
    override fun render(positionUs: Long, elapsedRealtimeUs: Long) {
        super.render((positionUs - subtitleDelayUsProvider()).coerceAtLeast(0L), elapsedRealtimeUs)
    }
}

/**
 * The sound's clock, moved by the sound sync: a positive delay plays the sound later than the
 * picture (the clock runs ahead, so frames come sooner), a negative one earlier.
 */
@OptIn(UnstableApi::class)
private class SyncedAudioSink(
    sink: AudioSink,
    private val audioDelayUsProvider: () -> Long
) : ForwardingAudioSink(sink) {
    // (Neon Tokyo OS: while the sound goes along with a phone, Dolby and DTS are decoded here: packed,
    // straight to the soundbar, there was nothing for the phone to hear)
    override fun supportsFormat(format: androidx.media3.common.Format): Boolean =
        if (forPhone(format)) false else super.supportsFormat(format)

    override fun getFormatSupport(format: androidx.media3.common.Format): Int =
        if (forPhone(format)) AudioSink.SINK_FORMAT_UNSUPPORTED else super.getFormatSupport(format)

    private fun forPhone(format: androidx.media3.common.Format): Boolean =
        com.lumera.app.os.NeonOs.box && com.lumera.app.remote_input.phone.PhoneSound.wanted &&
            format.sampleMimeType != androidx.media3.common.MimeTypes.AUDIO_RAW

    override fun getCurrentPositionUs(sourceEnded: Boolean): Long {
        val position = super.getCurrentPositionUs(sourceEnded)
        if (position == AudioSink.CURRENT_POSITION_NOT_SET) return position
        return (position + audioDelayUsProvider()).coerceAtLeast(0L)
    }
}
