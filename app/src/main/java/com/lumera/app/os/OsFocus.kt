package com.lumera.app.os

import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.focus.FocusRequester

/**
 * Neon Tokyo OS: where the app's `FocusRequester.requestFocus()` calls go (see
 * FocusGuard in app/build.gradle.kts). One asked while its control isn't on the screen is dropped,
 * so the focus stays where it was, instead of ending the process Home lives in.
 */
object OsFocus {
    @JvmStatic
    fun request(to: FocusRequester) {
        try {
            to.requestFocus()
        } catch (e: IllegalStateException) {
            if (!notShown(e)) throw e
            OsHealth.focusMissed(e)
        }
    }

    /**
     * Gives [to] the focus in the first frame it stands on the screen, [most] frames at the longest:
     * a page asked for the focus a fixed 200 ms after it opened, and an arrow pressed before that
     * went somewhere else (critic round 25). [now]: a press asks, so the first try is at once.
     */
    suspend fun whenThere(to: FocusRequester, most: Int = 60, now: Boolean = false): Boolean {
        repeat(most) { i ->
            if (i > 0 || !now) withFrameNanos { }
            try {
                to.requestFocus()
                return true
            } catch (e: IllegalStateException) {
                if (!notShown(e)) throw e
            }
        }
        return false
    }

    /**
     * A key press handed to an activity's own dispatch: an arrow whose way (focusProperties) points
     * at something that isn't on the screen throws from inside Compose, and is a press that went
     * nowhere instead.
     */
    inline fun key(press: () -> Boolean): Boolean =
        try {
            press()
        } catch (e: IllegalStateException) {
            if (!NeonOs.active || !notShown(e)) throw e
            OsHealth.focusMissed(e)
            true
        }

    fun notShown(e: IllegalStateException): Boolean = e.message?.contains("FocusRequester is not initialized") == true
}
