package com.lumera.app.os

import android.content.Context
import android.content.SharedPreferences

/**
 * A preferences file through the app's own context in Neon Tokyo OS. Each activity and service
 * context checks the preferences folder on disk again the first time it names a file. That check
 * was most of the main-thread disk reads left in the health pass (NeonGlass.wanted, GameClips,
 * ScreenShare, Quiet, YtCast and the Home helpers, the speed critic, round 9). The application's
 * context does it once per process. The file and its loaded contents are the same either way.
 * Outside the OS it is the context's own call, unchanged.
 */
internal fun Context.prefsOf(name: String): SharedPreferences =
    (if (NeonOs.active) applicationContext ?: this else this).getSharedPreferences(name, Context.MODE_PRIVATE)
