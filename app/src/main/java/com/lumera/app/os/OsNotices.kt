package com.lumera.app.os

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.lumera.app.launcher.Glyph
import org.json.JSONArray
import org.json.JSONObject

/**
 * Neon Tokyo OS: what happened on the box that may have been missed, newest first. Every banner
 * the box shows (headphones or a controller connecting, a battery running low, a capture kept,
 * game mode) leaves a notice here, and the Control Center lists them. Kept across restarts: the
 * last [MAX], for a week at most.
 */
object OsNotices {
    data class Notice(val at: Long, val glyph: Glyph, val title: String, val detail: String?)

    private const val PREFS = "neon_os_notices"
    const val MAX = 30
    const val WEEK_MS = 7L * 24 * 3_600_000L
    /** The same notice again this soon takes the first one's place (a controller waking twice). */
    const val SAME_MS = 2L * 60_000L

    var list by mutableStateOf<List<Notice>>(emptyList())
        private set
    /** How many came since the list was last opened. */
    var unread by mutableIntStateOf(0)
        private set
    private var loaded = false

    fun load(context: Context) {
        if (loaded) return
        loaded = true
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        list = runCatching { read(prefs.getString("list", null)) }.getOrDefault(emptyList())
            .filter { System.currentTimeMillis() - it.at < WEEK_MS }
        unread = prefs.getInt("unread", 0).coerceIn(0, list.size)
    }

    fun add(context: Context, glyph: Glyph, title: String, detail: String?, now: Long = System.currentTimeMillis()) {
        if (!NeonOs.active) return
        load(context)
        val again = list.any { it.title == title && it.glyph == glyph && now - it.at < SAME_MS }
        list = merge(list, Notice(now, glyph, title, detail), now)
        // (one that took an earlier one's place is not one more to read)
        if (!again || unread == 0) unread = (unread + 1).coerceAtMost(list.size)
        save(context)
    }

    /** The list was opened: nothing new any more. */
    fun seen(context: Context) {
        load(context)
        if (unread == 0) return
        unread = 0
        save(context)
    }

    fun clear(context: Context) {
        list = emptyList()
        unread = 0
        save(context)
    }

    /** [notice] at the top, an equal one from the last [SAME_MS] gone, a week's worth and [MAX] at most kept. */
    internal fun merge(list: List<Notice>, notice: Notice, now: Long): List<Notice> =
        (listOf(notice) + list.filterNot { it.title == notice.title && it.glyph == notice.glyph && now - it.at < SAME_MS })
            .filter { now - it.at < WEEK_MS }
            .take(MAX)

    /** "Just now", "4 min ago", "2 h ago", "Yesterday", "3 days ago". */
    fun ago(at: Long, now: Long = System.currentTimeMillis()): String {
        val minutes = ((now - at).coerceAtLeast(0L) / 60_000L).toInt()
        return when {
            minutes < 1 -> "Just now"
            minutes < 60 -> "$minutes min ago"
            minutes < 24 * 60 -> "${minutes / 60} h ago"
            minutes < 48 * 60 -> "Yesterday"
            else -> "${minutes / (24 * 60)} days ago"
        }
    }

    private fun save(context: Context) {
        val array = JSONArray()
        list.forEach { n ->
            array.put(JSONObject().put("t", n.at).put("g", n.glyph.name).put("a", n.title).apply { n.detail?.let { put("d", it) } })
        }
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("list", array.toString())
            .putInt("unread", unread)
            .apply()
    }

    private fun read(text: String?): List<Notice> {
        if (text.isNullOrEmpty()) return emptyList()
        val array = JSONArray(text)
        return (0 until array.length()).mapNotNull { i ->
            val o = array.optJSONObject(i) ?: return@mapNotNull null
            val glyph = runCatching { Glyph.valueOf(o.getString("g")) }.getOrDefault(Glyph.Bell)
            Notice(o.getLong("t"), glyph, o.getString("a"), o.optString("d").takeIf { it.isNotEmpty() })
        }
    }
}
