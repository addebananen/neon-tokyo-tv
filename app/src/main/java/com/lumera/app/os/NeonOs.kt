package com.lumera.app.os

import android.app.Activity
import android.content.Context
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.lumera.app.BuildConfig

/**
 * Neon Tokyo OS, in two editions built from the same code:
 *
 * - [box]: the Ugoos SK3 edition, its own app (com.neontokyo.os, built with -PntEdition=os) with
 *   its own name and update channel. Root, the HDMI mode, NeonGlass on the GPU, games staged as
 *   root, the firmware's screen sharing: everything that needs that box lives behind [box].
 * - [lite]: the Google TV app (com.neontokyo.tv) wearing the OS, for the TCL TVs (Adrian,
 *   2026-12-23: "uppdatera det befintliga Google TV-systemet", the same looks, Home, Control
 *   Center, film app and player and YouTube, with what the TCL can't run left out or drawn
 *   lighter). Its 32-bit Mali-G52 at 1080p has none of the box's headroom, so [lite] keeps the
 *   film on the video chip, the glass smoked and the loops few.
 *
 * [active] is the OS experience, true in both. In the Google TV app it can be turned off
 * (Settings › Neon Tokyo OS look) to go back to the classic Neon Tokyo; that choice is read once
 * as the process starts ([load]), so every screen of a process agrees.
 */
object NeonOs {
    /** The Ugoos SK3 build (com.neontokyo.os): root, HDMI modes, GPU glass, games. */
    val box: Boolean get() = BuildConfig.NEON_OS

    /** The OS experience: the box, or the Google TV app with the OS look on. */
    val active: Boolean get() = BuildConfig.NEON_OS || tvLook

    /**
     * The OS's own film player (its chrome, the neon start, the recede, popovers, scenes, end card):
     * the box only. On the TCL it made watching lag (Adrian 25 Dec: episodes hard to change, the
     * start stuttering), so the Google TV app plays films in the classic player it played them in for
     * months, the OS look kept everywhere else.
     */
    val osPlayer: Boolean get() = BuildConfig.NEON_OS

    /** The Google TV app wearing the OS (the TCL edition): the same looks, the heavy parts lighter. */
    val lite: Boolean get() = !BuildConfig.NEON_OS && tvLook

    /** Prefs file and key of the Google TV app's choice (on unless turned off). */
    const val PREFS = "neon_os_edition"
    const val KEY_LOOK = "os_look"

    @Volatile private var tvLook = true

    /** Reads the Google TV app's choice; called first thing as the process starts. */
    fun load(context: Context) {
        if (BuildConfig.NEON_OS) return
        tvLook = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_LOOK, true)
    }

    /** Saves the Google TV app's choice; it takes hold when the app starts again. */
    fun setLook(context: Context, on: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_LOOK, on).commit()
    }

    /** The saved choice (which the next start will use), for the setting's switch. */
    fun lookSaved(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_LOOK, true)

    /** For unit tests: the edition a test runs as. */
    @androidx.annotation.VisibleForTesting
    fun forTest(look: Boolean) { tvLook = look }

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
