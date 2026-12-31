package com.lumera.app.launcher

import android.os.SystemClock
import android.view.KeyEvent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Neon Tokyo OS: an arrow press on Home that found nowhere to go. The tile in focus gives a small
 * bump that way and springs back, with the faint edge sound, as Apple TV's focus does at the end
 * of a row, instead of nothing happening at all.
 */
internal object HomeEdge {
    data class Hit(val dx: Int, val dy: Int, val at: Long)

    var hit by mutableStateOf<Hit?>(null)
        private set

    /** An arrow key went down and nothing on Home took it. */
    fun missed(event: KeyEvent) {
        if (event.action != KeyEvent.ACTION_DOWN || event.repeatCount > 0) return
        val (dx, dy) = when (event.keyCode) {
            KeyEvent.KEYCODE_DPAD_LEFT -> -1 to 0
            KeyEvent.KEYCODE_DPAD_RIGHT -> 1 to 0
            KeyEvent.KEYCODE_DPAD_UP -> 0 to -1
            KeyEvent.KEYCODE_DPAD_DOWN -> 0 to 1
            else -> return
        }
        hit = Hit(dx, dy, SystemClock.uptimeMillis())
        com.lumera.app.os.OsSounds.play(com.lumera.app.os.OsSounds.Kind.Edge)
    }

    /** What has the focus is bumped this way ([dx], [dy]) by a part of Home that takes its own keys. */
    fun nudge(dx: Int, dy: Int) {
        hit = Hit(dx, dy, SystemClock.uptimeMillis())
        com.lumera.app.os.OsSounds.play(com.lumera.app.os.OsSounds.Kind.Edge)
    }
}
