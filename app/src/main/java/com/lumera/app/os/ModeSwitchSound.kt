package com.lumera.app.os

import android.util.Log
import androidx.media3.common.Player

/**
 * Neon Tokyo OS: an HDMI mode switch may take the HDMI sound away for a moment (Rockchip's driver
 * tells Android the cable went and came back), and a player told to pause when its headphones go
 * takes that for the same: the film stood paused as it began, just as its own rate came on. A pause
 * for that reason right after a switch the box asked for itself is undone.
 */
internal object ModeSwitchSound {
    fun playOn(player: Player) {
        if (!NeonOs.box) return
        player.addListener(object : Player.Listener {
            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                if (playWhenReady || reason != Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_BECOMING_NOISY) return
                if (!HdmiModeOwner.justSwitched()) return
                Log.i("NeonMode", "the sound went with the mode switch: playing on")
                player.play()
            }
        })
    }
}
