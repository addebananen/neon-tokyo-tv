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

    /** A tile opened its app. */
    fun opened(key: String) {
        last = key
        openedAt = SystemClock.uptimeMillis()
        covered = false
    }

    /** Home stopped: an app came over it, that tile's own if it was opened only a moment ago. */
    fun covered() {
        covered = last != null && SystemClock.uptimeMillis() - openedAt < COVER_MS
    }

    /** Home is on the screen again after an app. */
    fun back() {
        backAt = SystemClock.uptimeMillis()
    }

    /** For a Home press: the tile to land on, if Home has only just come back over its app. */
    fun take(): String? {
        val key = if (covered && SystemClock.uptimeMillis() - backAt < FRESH_MS) last else null
        covered = false
        return key
    }

    private const val COVER_MS = 4_000L
    private const val FRESH_MS = 2_500L
}
