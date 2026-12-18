package com.lumera.app.os

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Neon Tokyo OS accessibility, as the Motion panel sets it for the whole box. Read as Compose
 * state, so a change shows at once behind the panel.
 *
 * - Reduce motion: Home holds still (no lean, tiles grow without overshoot, the apps' icons at
 *   rest), menus fade in rather than rise, Home pressed once over an app dissolves into Home
 *   instead of stepping back, the welcome's steps cross-fade, and a film opens on its quiet
 *   curtain rather than the flickering neon film start.
 * - Increase contrast: menus of near-solid night instead of see-through glass, more body under
 *   the tiles' icons, and small writing brighter.
 */
object OsAccess {
    private const val PREFS = "neon_os_access"

    var reduceMotion by mutableStateOf(false)
        private set
    var moreContrast by mutableStateOf(false)
        private set

    private var loaded = false

    /** Reduce motion is on (only ever in the OS). */
    val still: Boolean get() = NeonOs.active && reduceMotion

    /** Increase contrast is on (only ever in the OS). */
    val contrast: Boolean get() = NeonOs.active && moreContrast

    fun load(context: Context) {
        if (loaded) return
        loaded = true
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        reduceMotion = prefs.getBoolean("still", false)
        moreContrast = prefs.getBoolean("contrast", false)
    }

    fun set(context: Context, reduceMotion: Boolean = this.reduceMotion, moreContrast: Boolean = this.moreContrast) {
        load(context)
        this.reduceMotion = reduceMotion
        this.moreContrast = moreContrast
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean("still", reduceMotion)
            .putBoolean("contrast", moreContrast)
            .apply()
        android.util.Log.i("OsAccess", "reduce motion ${if (reduceMotion) "on" else "off"}, contrast ${if (moreContrast) "on" else "off"}")
    }
}
