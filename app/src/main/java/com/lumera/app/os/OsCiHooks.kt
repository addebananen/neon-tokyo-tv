package com.lumera.app.os

import android.content.Context
import android.content.Intent
import android.util.Log

/**
 * The 4K pass's hooks for the theme, profile and accessibility settings (Neon Tokyo OS), each
 * sent to Home as an extra with no other change, as the CI's other hooks are:
 *
 * - `--es bold on|off`: Bold text.
 * - `--es os_profile_name <name>`: the profile on Home renamed (the wake's greeting by name).
 * - `--es os_profiles two`: a second profile on the box ("Sara"), the first kept on Home.
 * - `--es os_ask_wake on|off`: Who's watching? as the box wakes.
 */
object OsCiHooks {
    private const val TAG = "OsCiHooks"

    /** True when [intent] was one of these (and has been done). */
    fun take(context: Context, intent: Intent): Boolean {
        if (!NeonOs.active) return false
        var took = false
        intent.getStringExtra("bold")?.let {
            OsAccess.setBold(context, it == "on")
            took = true
        }
        val profiles = com.lumera.app.launcher.HomeProfiles.get(context)
        intent.getStringExtra("os_profile_name")?.takeIf { it.isNotBlank() }?.let { name ->
            val id = profiles.active().id
            profiles.edit(id) { it.copy(name = name) }
            Log.i(TAG, "profile on Home named $name")
            took = true
        }
        if (intent.getStringExtra("os_profiles") == "two") {
            val first = profiles.active().id
            if (profiles.profiles.value.size < 2) profiles.add("Sara", com.lumera.app.launcher.HomeStyle.BASE)
            profiles.select(first)
            Log.i(TAG, "profiles ${profiles.profiles.value.joinToString { it.name }}")
            took = true
        }
        intent.getStringExtra("os_ask_wake")?.let {
            OsProfilesWake.setAsk(context, it == "on")
            took = true
        }
        return took
    }
}
