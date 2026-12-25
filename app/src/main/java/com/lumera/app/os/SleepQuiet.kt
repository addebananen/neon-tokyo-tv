package com.lumera.app.os

import android.content.Context
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.KeyEvent

/**
 * Neon Tokyo OS: the owner turned the box off (Power off, the sleep timer, the phone's button), so
 * what plays stops first. Turning off only locks the screen, and music is meant to play on with the
 * screen dark: a song started before bed went on in the headphones until morning, and kept the box
 * from its sleep (the speed critic, round 17). The box falling asleep by itself doesn't come here.
 */
object SleepQuiet {
    fun now(context: Context) {
        if (!NeonOs.active) return
        val app = context.applicationContext
        val stop = Runnable {
            com.lumera.app.youtube.YtPlayback.pauseForOther()
            // (and another app's: Pause, never the key that would start it)
            runCatching {
                val audio = app.getSystemService(AudioManager::class.java)
                if (audio != null && audio.isMusicActive) {
                    Log.i("NeonSleep", "paused what played as the box was turned off")
                    audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PAUSE))
                    audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_PAUSE))
                }
            }
        }
        if (Looper.myLooper() == Looper.getMainLooper()) stop.run() else Handler(Looper.getMainLooper()).post(stop)
    }
}
