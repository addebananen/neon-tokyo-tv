package com.lumera.app.ui.player.base

import android.media.audiofx.DynamicsProcessing
import android.os.Build
import android.util.Log
import androidx.annotation.RequiresApi

/**
 * Night mode: the film's loud and quiet parts brought closer together and the voices lifted, so
 * explosions don't wake the house and whispers stay clear. Built on Android's own dynamics
 * processor on the player's sound, so it costs next to nothing.
 *
 * It only works on sound the TV decodes itself; Dolby and DTS sent packed to a soundbar pass
 * by untouched (the soundbar's own night mode is the one to use then).
 */
internal class NightAudio {
    private var effect: Any? = null
    private var session: Int = 0
    private var night = false
    private var voices = false

    /** Night mode on [audioSession], or off; true when Android took it. */
    fun apply(audioSession: Int, on: Boolean): Boolean = set(audioSession, on, voices)

    /**
     * Neon Tokyo OS's Clear voices on [audioSession], or off: the voices' band lifted and the
     * rumble under them eased, the film's loud and quiet parts left as they are (Night mode
     * evens those out). Both can be on; true when Android took it.
     */
    fun voices(audioSession: Int, on: Boolean): Boolean = set(audioSession, night, on)

    private fun set(audioSession: Int, night: Boolean, voices: Boolean): Boolean {
        if (Build.VERSION.SDK_INT < 28) return false
        if (!night && !voices) {
            release()
            this.night = false
            this.voices = false
            return true
        }
        if (effect != null && session == audioSession && this.night == night && this.voices == voices) return true
        release()
        return runCatching {
            effect = build(audioSession, night, voices).also { it.setEnabled(true) }
            session = audioSession
            this.night = night
            this.voices = voices
            true
        }.onFailure { Log.w("NightAudio", "Night mode / clear voices unavailable", it) }.getOrDefault(false)
    }

    fun release() {
        if (Build.VERSION.SDK_INT >= 28) {
            runCatching { (effect as? DynamicsProcessing)?.release() }
        }
        effect = null
        session = 0
    }

    @RequiresApi(28)
    private fun build(audioSession: Int, night: Boolean = true, voices: Boolean = false): DynamicsProcessing {
        val channels = 8
        val bands = if (voices) 4 else 3
        val builder = DynamicsProcessing.Config.Builder(
            DynamicsProcessing.VARIANT_FAVOR_TIME_RESOLUTION,
            channels,
            /* preEqInUse = */ true, /* preEqBandCount = */ bands,
            /* mbcInUse = */ night, /* mbcBandCount = */ if (night) 1 else 0,
            /* postEqInUse = */ false, /* postEqBandCount = */ 0,
            /* limiterInUse = */ true
        )

        // Voices live between a few hundred hertz and four kilohertz: lift them, ease the rumble.
        // Clear voices goes further: the rumble under 160 Hz well down, the words' own band
        // (1-4.5 kHz, where consonants are) up most, the air above a little
        val eq = if (voices) DynamicsProcessing.Eq(true, true, 4).apply {
            setBand(0, DynamicsProcessing.EqBand(true, 160f, -6f))
            setBand(1, DynamicsProcessing.EqBand(true, 1_000f, 1.5f))
            setBand(2, DynamicsProcessing.EqBand(true, 4_500f, 6f))
            setBand(3, DynamicsProcessing.EqBand(true, 20_000f, 1f))
        } else DynamicsProcessing.Eq(true, true, 3).apply {
            setBand(0, DynamicsProcessing.EqBand(true, 220f, -3f))
            setBand(1, DynamicsProcessing.EqBand(true, 4_200f, 4f))
            setBand(2, DynamicsProcessing.EqBand(true, 20_000f, 0f))
        }
        // One wide compressor: loud parts down, then everything up again
        val mbc = DynamicsProcessing.Mbc(true, true, 1).apply {
            setBand(
                0,
                DynamicsProcessing.MbcBand(
                    true, 20_000f,
                    /* attackTime = */ 4f, /* releaseTime = */ 120f,
                    /* ratio = */ 3.5f, /* threshold = */ -30f, /* kneeWidth = */ 8f,
                    /* noiseGateThreshold = */ -90f, /* expanderRatio = */ 1f,
                    /* preGain = */ 0f, /* postGain = */ 9f
                )
            )
        }
        // Nothing gets past this, whatever the film does
        val limiter = DynamicsProcessing.Limiter(true, true, 0, 1f, 60f, 10f, -3f, 0f)

        val config = builder
            .setPreEqAllChannelsTo(eq)
            .apply { if (night) setMbcAllChannelsTo(mbc) }
            .setLimiterAllChannelsTo(limiter)
            .build()
        return DynamicsProcessing(0, audioSession, config)
    }
}
