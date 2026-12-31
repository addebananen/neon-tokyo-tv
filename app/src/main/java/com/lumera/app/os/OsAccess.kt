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
 * - Bold text: every word of the box's own screens in Outfit's semibold (headings in its bold).
 * - Text size: Android's font scale, set from the box's own Settings (Default, Large, Largest).
 * - Colour filters: Android's own colour correction (red-green, blue-yellow) and greyscale, for the
 *   whole picture, set from the box's own Settings rather than Android's.
 */
object OsAccess {
    private const val PREFS = "neon_os_access"

    var reduceMotion by mutableStateOf(false)
        private set
    var moreContrast by mutableStateOf(false)
        private set
    var boldText by mutableStateOf(false)
        private set

    private var loaded = false

    /** Reduce motion is on (only ever in the OS). */
    val still: Boolean get() = NeonOs.active && reduceMotion

    /** Increase contrast is on (only ever in the OS). */
    val contrast: Boolean get() = NeonOs.active && moreContrast

    /** Bold text is on (only ever in the OS). */
    val bold: Boolean get() = NeonOs.active && boldText

    /** The text sizes Settings offers, as Android's font scale. */
    val textScales = listOf(1.0f to "Default", 1.15f to "Large", 1.3f to "Largest")

    fun load(context: Context) {
        if (loaded) return
        loaded = true
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        reduceMotion = prefs.getBoolean("still", false)
        moreContrast = prefs.getBoolean("contrast", false)
        boldText = prefs.getBoolean("bold", false)
    }

    fun setBold(context: Context, on: Boolean) {
        load(context)
        boldText = on
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("bold", on).apply()
        android.util.Log.i("OsAccess", "bold text ${if (on) "on" else "off"}")
    }

    /**
     * The colour filters Settings offers: the key is Android's colour correction mode ("off": none),
     * its name, and a line on whom it is for.
     */
    val colourFilters = listOf(
        Triple("off", "Off", "Every colour as it is drawn"),
        // (named alike, by the colour seen weakly: round t5 found "Red-green", "Red-green, red weak"
        // and "Blue-yellow" lopsided)
        Triple("12", "Green weak", "Reds and greens drawn further apart, for eyes that see green weakly, as is most common"),
        Triple("11", "Red weak", "Reds brought out from the greens, for red seen weakly"),
        Triple("13", "Blue weak", "Blues and yellows drawn further apart, for blue seen weakly"),
        Triple("0", "Greyscale", "The whole picture in shades of grey, films and apps too")
    )

    private const val FILTER_ON = "accessibility_display_daltonizer_enabled"
    private const val FILTER = "accessibility_display_daltonizer"

    /** The colour filter the box has now, by its key in [colourFilters]. */
    fun colourFilter(context: Context): String = runCatching {
        val r = context.contentResolver
        if (android.provider.Settings.Secure.getInt(r, FILTER_ON, 0) != 1) "off"
        else android.provider.Settings.Secure.getInt(r, FILTER, 12).toString().takeIf { k -> colourFilters.any { it.first == k } } ?: "12"
    }.getOrDefault("off")

    /** Android's colour correction for the whole box (needs WRITE_SECURE_SETTINGS); false where it may not. */
    fun setColourFilter(context: Context, key: String): Boolean = runCatching {
        val r = context.contentResolver
        if (key == "off") android.provider.Settings.Secure.putInt(r, FILTER_ON, 0)
        else android.provider.Settings.Secure.putInt(r, FILTER, key.toInt()) && android.provider.Settings.Secure.putInt(r, FILTER_ON, 1)
    }.onFailure { android.util.Log.w("OsAccess", "colour filter not written: ${it.message}") }.getOrDefault(false).also {
        android.util.Log.i("OsAccess", "colour filter $key${if (it) "" else " (not allowed)"}")
    }

    /** The name of the text size the box has now ("Small" under the default). */
    fun textScaleName(context: Context): String {
        val scale = runCatching { android.provider.Settings.System.getFloat(context.contentResolver, android.provider.Settings.System.FONT_SCALE) }.getOrNull()
            ?: context.resources.configuration.fontScale
        return when {
            scale < 0.95f -> "Small"
            scale <= 1.07f -> "Default"
            scale <= 1.22f -> "Large"
            else -> "Largest"
        }
    }

    /** Android's font scale for the whole box; false where the box may not write it. */
    fun setTextScale(context: Context, scale: Float): Boolean = runCatching {
        android.provider.Settings.System.putFloat(context.contentResolver, android.provider.Settings.System.FONT_SCALE, scale)
    }.onFailure { android.util.Log.w("OsAccess", "text size not written: ${it.message}") }.getOrDefault(false).also {
        android.util.Log.i("OsAccess", "text size $scale${if (it) "" else " (not allowed)"}")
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
