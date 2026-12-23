package com.lumera.app.os

import android.content.Context
import android.os.PowerManager

/**
 * Neon Tokyo OS: whether the box's screen is off, for the loops that ask a service now and then
 * from the app's process (Trakt's activity, Stremio's watched list): with the screen off nobody
 * is watching, so nothing is asked all night (the speed critic, round 8). Outside the OS it is
 * never off, and the loops run as they always have.
 */
object OsScreen {
    @Volatile private var power: PowerManager? = null

    fun init(context: Context) {
        if (!NeonOs.active) return
        power = context.applicationContext.getSystemService(PowerManager::class.java)
    }

    /** True only in the OS, while the screen is off. */
    fun off(): Boolean = runCatching { power?.isInteractive == false }.getOrDefault(false)
}
