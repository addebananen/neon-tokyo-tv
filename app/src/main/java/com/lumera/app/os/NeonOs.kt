package com.lumera.app.os

import android.app.Activity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.lumera.app.BuildConfig

/**
 * Whether this is Neon Tokyo OS, the Ugoos SK3 edition: a separate app (com.neontokyo.os, built
 * with -PntEdition=os) with its own name and update channel. Everything made for the OS (Deep Blue
 * as the base look, NeonGlass) checks this, so the Google TV app, Adrian's and his friends',
 * never changes because of it, whatever box it runs on.
 */
object NeonOs {
    val active: Boolean get() = BuildConfig.NEON_OS

    /** The film app's starting theme: Deep Blue on the OS, the house neon in the Google TV app. */
    val baseThemeId: String get() = if (active) "deep_blue" else "neon_tokyo"

    /**
     * The OS is the whole screen: no status or navigation bar over Home, the film app or YouTube
     * (a box build may show them; a swipe brings them back for a moment). OS app only.
     */
    fun fullScreen(activity: Activity) {
        if (!active) return
        val window = activity.window ?: return
        // Laid out over the whole screen from the first frame, so nothing moves when the bars go
        // (round 27: Home's first frame sat under a black band and jumped up 24 dp after it)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowCompat.getInsetsController(window, window.decorView).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }
    }
}
