package com.lumera.app.os

import android.content.Context

/**
 * Neon Tokyo OS: whose Home the box wakes on (Settings › Profiles). Either the one that was
 * showing, greeted by name ("Good evening, Adrian"), or, on a box with more than one profile,
 * "Who's watching?" as the wake ends, as a streaming app asks.
 */
object OsProfilesWake {
    private const val PREFS = "neon_os_profiles"

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** Who's watching? as the box wakes (off: the last one watching). */
    fun ask(context: Context): Boolean = prefs(context).getBoolean("ask_on_wake", false)

    fun setAsk(context: Context, on: Boolean) {
        prefs(context).edit().putBoolean("ask_on_wake", on).apply()
        android.util.Log.i("OsProfiles", "ask on wake ${if (on) "on" else "off"}")
    }

    /** The wake greets the profile it wakes on by name. */
    fun greets(context: Context): Boolean = prefs(context).getBoolean("greet", true)

    fun setGreets(context: Context, on: Boolean) {
        prefs(context).edit().putBoolean("greet", on).apply()
    }

    /** The wake should end on Who's watching? now. */
    fun askNow(context: Context): Boolean =
        NeonOs.active && ask(context) && com.lumera.app.launcher.HomeProfiles.get(context).profiles.value.size > 1

    /**
     * The name the wake greets, or null: none when greeting is off, when the box asks who's
     * watching (it doesn't know yet), or when the profile is still called what the box named it
     * ("Neon", "Profile 2"), which is no one's name.
     */
    fun nameFor(context: Context): String? {
        if (!NeonOs.active || !greets(context) || askNow(context)) return null
        val profiles = com.lumera.app.launcher.HomeProfiles.get(context)
        return named(profiles.active().name)
    }

    /** A profile's name as a greeting says it, or null for a name the box gave it (pure, for the tests). */
    fun named(name: String): String? {
        val n = name.trim()
        if (n.isEmpty() || n.length > 16) return null
        if (n.equals("Neon", ignoreCase = true) || n.equals("Neon Tokyo", ignoreCase = true)) return null
        if (Regex("(?i)profile( \\d+)?").matches(n)) return null
        if (n.none { it.isLetter() }) return null
        return n
    }
}
