package com.lumera.app.os

import android.os.Build

/**
 * Whether this copy of Neon Tokyo runs as Neon Tokyo OS (the Ugoos SK3 build) rather than as the
 * app on a Google TV. Everything made for the OS (Deep Blue as the base look, NeonGlass) checks
 * this, so the app on Google TV, Adrian's and his friends', stays exactly as it is.
 *
 * True when the Neon Tokyo OS Magisk module (or later the firmware) sets `ro.neon.os=1`, or on an
 * RK3588 box such as the SK3.
 */
object NeonOs {
    val active: Boolean by lazy {
        runCatching {
            val prop = Class.forName("android.os.SystemProperties")
                .getMethod("get", String::class.java, String::class.java)
                .invoke(null, "ro.neon.os", "") as String
            prop == "1" || (Build.VERSION.SDK_INT >= 31 && Build.SOC_MODEL.orEmpty().contains("RK3588", ignoreCase = true))
        }.getOrDefault(false)
    }

    /** The film app's starting theme: Deep Blue on the OS, the house neon everywhere else. */
    val baseThemeId: String get() = if (active) "deep_blue" else "neon_tokyo"
}
