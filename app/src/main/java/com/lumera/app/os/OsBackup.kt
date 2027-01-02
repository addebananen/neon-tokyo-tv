package com.lumera.app.os

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * Neon Tokyo OS: the box's own settings as one file, to keep on a phone and bring back after a
 * reset or onto another box: the looks (one's own too), Home, the clock faces, the screensaver,
 * sounds, the Control Center's choices, games, the app looks and accessibility. Nothing secret goes in it (no token, password
 * or key of any service: those are linked again) and nothing that only means something on this
 * box (paired Bluetooth devices, its notices).
 */
object OsBackup {
    const val FORMAT = "neon-tokyo-os-backup"

    /** The settings files kept, as the app names them. */
    internal val FILES = listOf(
        "neon_home", "neon_home_profiles", "neon_home_widgets", "neon_home_today", "ui_look",
        "os_quiet_clock", "deep_blue_tide", "app_switcher", "cinema_lights", "neon_control",
        "neon_overlay", "neon_eq", "neon_os_sounds", "neon_os_games", "neon_os_app_looks",
        "neon_os_access", "neon_os_welcome",
        // (the looks saved by name, day & night's two, the screensaver and when it comes, the
        // welcome at wake, the picture's choices and what one asked to be told of: a box restored
        // without them had lost its owner's own looks)
        "neon_os_my_looks", "neon_os_cat", "neon_os_day_night", "neon_dream", "neon_os_rest", "neon_os_profiles",
        "neon_os_display", "neon_coming_soon",
        // (each person's widgets, and what is their own beside their Home's picture)
        "neon_home_board", "neon_os_own",
        // (whose number is whose in the classic games' saves: without it one had another's places)
        "neon_retro_people"
    )

    /** What was done on this very box, which a new one has yet to do (its screensaver set to ours). */
    private val THIS_BOX = setOf("dream_taken")

    /** A key that holds a secret (a service's token, a password) is never written out or read in. */
    private val SECRET = Regex("(?i)(token|passw|secret|api_?key|auth|cookie|credential|session)")

    fun keeps(file: String, key: String): Boolean = file in FILES && key !in THIS_BOX && !SECRET.containsMatchIn(key)

    /** Everything kept, as JSON. */
    fun export(context: Context, version: String): JSONObject {
        val files = JSONObject()
        for (name in FILES) {
            val all = context.getSharedPreferences(name, Context.MODE_PRIVATE).all
            if (all.isEmpty()) continue
            val out = JSONObject()
            for ((key, value) in all) {
                if (!keeps(name, key) || value == null) continue
                out.put(key, typed(value) ?: continue)
            }
            if (out.length() > 0) files.put(name, out)
        }
        return JSONObject()
            .put("format", FORMAT)
            .put("version", 1)
            .put("os", version)
            .put("made", System.currentTimeMillis())
            .put("files", files)
    }

    private fun typed(value: Any): JSONObject? = when (value) {
        is Boolean -> JSONObject().put("t", "b").put("v", value)
        is Int -> JSONObject().put("t", "i").put("v", value)
        is Long -> JSONObject().put("t", "l").put("v", value)
        is Float -> JSONObject().put("t", "f").put("v", value.toDouble())
        is String -> JSONObject().put("t", "s").put("v", value)
        is Set<*> -> JSONObject().put("t", "ss").put("v", JSONArray(value.filterIsInstance<String>()))
        else -> null
    }

    /** What a restore did: how many settings it put back, or why it put back none. */
    data class Result(val restored: Int, val problem: String? = null)

    /**
     * Puts back the settings in [text] (a file [export] made) over the box's own; settings the
     * file doesn't name are left as they are. Nothing is written unless the whole file reads.
     */
    fun restore(context: Context, text: String): Result {
        val root = runCatching { JSONObject(text) }.getOrNull() ?: return Result(0, "That isn't a backup file")
        if (root.optString("format") != FORMAT) return Result(0, "That isn't a Neon Tokyo OS backup")
        if (root.optInt("version", 0) > 1) return Result(0, osTv("That backup is from a newer Neon Tokyo OS: update the box first"))
        val files = root.optJSONObject("files") ?: return Result(0, "The backup is empty")
        // Read all of it first, so a bad entry leaves the box untouched
        val plan = mutableListOf<Triple<String, String, Pair<String, Any>>>()
        for (name in files.keys()) {
            val entries = files.optJSONObject(name) ?: continue
            for (key in entries.keys()) {
                if (!keeps(name, key)) continue
                val e = entries.optJSONObject(key) ?: return Result(0, "The backup is damaged")
                val t = e.optString("t")
                val v: Any = when (t) {
                    "b" -> e.optBoolean("v")
                    "i" -> e.optInt("v")
                    "l" -> e.optLong("v")
                    "f" -> e.optDouble("v").toFloat()
                    "s" -> e.optString("v")
                    "ss" -> e.optJSONArray("v")?.let { a -> (0 until a.length()).map { a.optString(it) }.toSet() } ?: return Result(0, "The backup is damaged")
                    else -> return Result(0, "The backup is damaged")
                }
                plan += Triple(name, key, t to v)
            }
        }
        if (plan.isEmpty()) return Result(0, "The backup holds no settings")
        for ((name, group) in plan.groupBy { it.first }) {
            val edit = context.getSharedPreferences(name, Context.MODE_PRIVATE).edit()
            for ((_, key, tv) in group) {
                val (t, v) = tv
                @Suppress("UNCHECKED_CAST")
                when (t) {
                    "b" -> edit.putBoolean(key, v as Boolean)
                    "i" -> edit.putInt(key, v as Int)
                    "l" -> edit.putLong(key, v as Long)
                    "f" -> edit.putFloat(key, v as Float)
                    "s" -> edit.putString(key, v as String)
                    "ss" -> edit.putStringSet(key, v as Set<String>)
                }
            }
            edit.commit()
        }
        return Result(plan.size)
    }

    /** The file's name on the phone: neon-tokyo-os-2026-12-19.json */
    fun fileName(now: Long = System.currentTimeMillis()): String =
        "neon-tokyo-os-" + java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.ENGLISH).format(java.util.Date(now)) + ".json"
}
