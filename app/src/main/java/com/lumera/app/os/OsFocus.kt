package com.lumera.app.os

import androidx.compose.ui.focus.FocusRequester

/**
 * Neon Tokyo OS: where the app's `FocusRequester.requestFocus()` calls go in the OS build (see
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
     * A key press handed to an activity's own dispatch: an arrow whose way (focusProperties) points
     * at something that isn't on the screen throws from inside Compose, and is a press that went
     * nowhere instead.
     */
    inline fun key(press: () -> Boolean): Boolean =
        try {
            press()
        } catch (e: IllegalStateException) {
            if (!NeonOs.box || !notShown(e)) throw e
            OsHealth.focusMissed(e)
            true
        }

    fun notShown(e: IllegalStateException): Boolean = e.message?.contains("FocusRequester is not initialized") == true
}
