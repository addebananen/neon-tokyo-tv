package com.lumera.app.os

import android.app.Activity
import android.os.Build
import android.util.Log

/**
 * The phone asks for the TV (a screen shared over AirPlay, a video cast from YouTube, a film sent to
 * the TV): the box wakes for it. An activity that comes to the front for the phone turns the screen
 * on as it shows, and on a box with HDMI-CEC the TV comes on with it and switches to the box (the
 * box's one-touch play). OS only: the Google TV app never wakes its TV.
 */
object WakeTv {
    fun forPhone(activity: Activity, why: String) {
        if (!NeonOs.active) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            activity.setTurnScreenOn(true)
            activity.setShowWhenLocked(true)
        } else {
            @Suppress("DEPRECATION")
            activity.window.addFlags(
                android.view.WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON or
                    android.view.WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED
            )
        }
        Log.i("WakeTv", "screen on for $why")
    }

    /** Whether the box's screen is on (an HDMI box: whether it is awake and sending a picture). */
    fun awake(context: android.content.Context): Boolean =
        (context.getSystemService(android.content.Context.POWER_SERVICE) as? android.os.PowerManager)?.isInteractive ?: true

    /**
     * The phone asks for something that opens no screen of ours (a Spotify song, another app's
     * page, a search, a key): the box wakes first. The Siri Remote's bridge presses the remote's
     * own Wake key (the shell user may), as a remote's power button does, so the TV comes on with
     * it over HDMI-CEC; else a moment's wake lock that turns the screen on. Off the main thread.
     * Answers whether the box was asleep.
     */
    fun fromPhone(context: android.content.Context, why: String): Boolean {
        if (!NeonOs.active || awake(context)) return false
        val bridge = com.lumera.app.siri.StatusLink.ask("key ${android.view.KeyEvent.KEYCODE_WAKEUP}", 600) == "ok"
        if (!bridge) runCatching {
            val power = context.getSystemService(android.content.Context.POWER_SERVICE) as android.os.PowerManager
            @Suppress("DEPRECATION")
            power.newWakeLock(
                android.os.PowerManager.SCREEN_BRIGHT_WAKE_LOCK or android.os.PowerManager.ACQUIRE_CAUSES_WAKEUP,
                "neon:phone"
            ).acquire(3_000)
        }.onFailure { Log.w("WakeTv", "no wake for $why: ${it.message}") }
        Log.i("WakeTv", "woke for $why (${if (bridge) "bridge" else "wake lock"})")
        return true
    }
}
