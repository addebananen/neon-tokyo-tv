package com.lumera.app.os

import android.content.Context
import java.util.Locale

/**
 * Neon Tokyo OS: what the Picture page of the Control Center sets. The home screen's mode (Auto =
 * the biggest picture at 60 Hz, or one the owner picked) and whether films switch the refresh rate.
 * Kept apart from the film app's profiles: it is the box's picture, the same for everyone.
 */
object DisplayPrefs {
    private const val FILE = "neon_os_display"

    /** Home is on screen and wants to hear when the mode it should show changes. */
    @Volatile var onChange: (() -> Unit)? = null

    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    /** The picked mode as [key], or "" for Auto. */
    fun uiPick(c: Context): String = prefs(c).getString("ui_mode", "") ?: ""

    fun setUiPick(c: Context, key: String) {
        prefs(c).edit().putString("ui_mode", key).apply()
        onChange?.invoke()
    }

    fun matchRate(c: Context): Boolean = prefs(c).getBoolean("match_rate", true)

    fun setMatchRate(c: Context, on: Boolean) {
        prefs(c).edit().putBoolean("match_rate", on).apply()
    }

    fun key(m: HdmiModeOwner.Mode): String = "${m.width}x${m.height}@${String.format(Locale.US, "%.2f", m.hz)}"

    /** "4K", "1080p" and so on, as a TV names a size. */
    fun sizeName(m: HdmiModeOwner.Mode): String = when {
        m.height >= 4000 -> "8K"
        m.height >= 2100 -> "4K"
        m.height >= 1400 -> "1440p"
        m.height >= 1000 -> "1080p"
        m.height >= 700 -> "720p"
        else -> "${m.height}p"
    }

    /** 23.976 stays exact, 60.00 reads 60. */
    fun hzName(hz: Float): String {
        val r = Math.round(hz * 1000f) / 1000f
        if (kotlin.math.abs(r - Math.round(r)) < 0.01f) return "${Math.round(r)} Hz"
        return String.format(Locale.US, "%.3f", r).trimEnd('0') + " Hz"
    }

    fun name(m: HdmiModeOwner.Mode): String = "${sizeName(m)} · ${hzName(m.hz)}"
}
