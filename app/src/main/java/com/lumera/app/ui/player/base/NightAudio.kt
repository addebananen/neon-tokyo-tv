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

    /** Night mode on [audioSession], or off; true when Android took it. */
    fun apply(audioSession: Int, on: Boolean): Boolean {
        if (Build.VERSION.SDK_INT < 28) return false
        if (!on) {
            release()
            return true
        }
        if (effect != null && session == audioSession) return true
        release()
        return runCatching {
            effect = build(audioSession).also { it.setEnabled(true) }
            session = audioSession
            true
        }.onFailure { Log.w("NightAudio", "Night mode unavailable", it) }.getOrDefault(false)
    }

    fun release() {
        if (Build.VERSION.SDK_INT >= 28) {
            runCatching { (effect as? DynamicsProcessing)?.release() }
        }
        effect = null
        session = 0
    }

    @RequiresApi(28)
    private fun build(audioSession: Int): DynamicsProcessing {
        val channels = 8
        val builder = DynamicsProcessing.Config.Builder(
            DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION,
            channels,
            /* preEqInUse = */ true, /* preEqBandCount = */ 3,
            /* mbcInUse = */ true, /* mbcBandCount = */ 1,
            /* postEqInUse = */ false, /* postEqBandCount = */ 0,
            /* limiterInUse = */ true
        )

        // Voices live between a few hundred hertz and four kilohertz: lift them, ease the rumble
        val eq = DynamicsProcessing.Eq(true, true, 3).apply {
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
            .setMbcAllChannelsTo(mbc)
            .setLimiterAllChannelsTo(limiter)
            .build()
        return DynamicsProcessing(0, audioSession, config)
    }
}
