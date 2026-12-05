package com.lumera.app.os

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
}
