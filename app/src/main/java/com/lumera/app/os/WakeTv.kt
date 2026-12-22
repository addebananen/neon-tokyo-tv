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
}
