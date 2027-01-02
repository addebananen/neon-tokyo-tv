package com.lumera.app.launcher

import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Neon Tokyo OS: which Watch & listen tile opened the app now covering Home, so that Home
 * pressed over that app lands the focus back on its tile (as Apple TV does) rather than on the
 * first one. Pressed on Home itself, or long after Home came back, it is the start as before.
 */
internal object HomeBackTo {
    /** The tile last opened (read as state: that tile carries the focus to come back to). */
    var last by mutableStateOf<String?>(null)
        private set
    private var openedAt = 0L
    private var covered = false
    private var backAt = 0L
    private var coveredAt = 0L
    private var pressedAt = 0L

    /** A tile opened its app. */
    fun opened(key: String) {
        last = key
        openedAt = SystemClock.uptimeMillis()
        covered = false
    }

    /** Home stopped: an app came over it, that tile's own if it was opened only a moment ago. */
    fun covered() {
        covered = last != null && SystemClock.uptimeMillis() - openedAt < COVER_MS
        coveredAt = SystemClock.uptimeMillis()
    }

    /** Home is on the screen again after an app. */
    fun back() {
        backAt = SystemClock.uptimeMillis()
    }

    /** Home was pressed. Kept from the press itself: Home's own first frame after an app can take seconds on a busy box, and the tile was forgotten meanwhile. */
    fun pressed() {
        pressedAt = SystemClock.uptimeMillis()
    }

    /** For a Home press: the tile to land on, if Home has only just come back over its app. */
    fun take(): String? {
        // The press that brings Home back may be read before Home has started again (a stopped
        // activity is handed its new intent first): then it is this very press, and fresh
        val fresh = backAt < coveredAt || pressedAt - backAt < FRESH_MS
        val key = if (covered && fresh) last else null
        android.util.Log.i("NeonHome", "back to ${key ?: "the start"} (covered $covered, fresh $fresh, last $last)")
        covered = false
        return key
    }

    // (an app may take a while to cover Home on a slow box: the film app on the test emulator)
    private const val COVER_MS = 12_000L
    private const val FRESH_MS = 2_500L
}
