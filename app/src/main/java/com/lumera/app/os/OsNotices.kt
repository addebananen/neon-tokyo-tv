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
    data class Notice(
        val at: Long,
        val glyph: Glyph,
        val title: String,
        val detail: String?,
        /** Another app's notification: its package (for its icon and to open it), else null for the box's own. */
        val pkg: String? = null,
        /** That app's name, as the list writes it under the notice. */
        val app: String? = null,
        /** The notification's own key, while the app keeps it: the same one again takes its place. */
        val key: String? = null
    )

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
    // (one at a time: a coming film out adds its notice from an IO thread, the rest from main)
    private var loaded = false

    @Synchronized
    fun load(context: Context) {
        if (loaded) return
        loaded = true
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        list = runCatching { read(prefs.getString("list", null)) }.getOrDefault(emptyList())
            .filter { System.currentTimeMillis() - it.at < WEEK_MS }
        unread = prefs.getInt("unread", 0).coerceIn(0, list.size)
    }

    @Synchronized
    fun add(context: Context, glyph: Glyph, title: String, detail: String?, now: Long = System.currentTimeMillis(), key: String? = null) {
        if (!NeonOs.active) return
        load(context)
        val again = list.any { it.title == title && it.glyph == glyph && now - it.at < SAME_MS }
        val made = Notice(now, glyph, title, detail, key = key)
        // (behind what waits to be read, and no number for it: "AirPods Pro connected" stood over a new episode, h17)
        list = if (!counts(glyph)) behind(merge(list, made, now), made, unread) else merge(list, made, now)
        // (one that took an earlier one's place is not one more to read)
        // (nor is one's own headphones or controller coming on: it was seen as it happened, h14)
        if (counts(glyph) && (!again || unread == 0)) unread = (unread + 1).coerceAtMost(list.size)
        save(context)
    }

    /** Whether one with [glyph] is something to read: a device that came on never lights the bell. */
    internal fun counts(glyph: Glyph): Boolean = glyph !in DEVICES

    /** [list] with [made], its first, put after the [waiting] ones nobody has read. */
    internal fun behind(list: List<Notice>, made: Notice, waiting: Int): List<Notice> =
        (list - made).toMutableList().apply { add(waiting.coerceIn(0, size), made) }
    private val DEVICES = setOf(Glyph.Headphones, Glyph.Earbuds, Glyph.Speaker, Glyph.Gamepad)

    /**
     * Another app's notification ([OsAppNotices] filters them): kept as the box's own are. One the
     * app posts again under the same [key] (a download's progress, a score) takes its own place and
     * counts as new only when its words changed.
     */
    @Synchronized
    fun addApp(context: Context, pkg: String, app: String, title: String, detail: String?, key: String, now: Long = System.currentTimeMillis()): Boolean {
        if (!NeonOs.active) return false
        load(context)
        val before = list.firstOrNull { it.key == key }
        if (before != null && before.title == title && before.detail == detail) return false
        list = merge(list, Notice(now, Glyph.Bell, title, detail, pkg = pkg, app = app, key = key), now)
        if (before == null || unread == 0) unread = (unread + 1).coerceAtMost(list.size)
        save(context)
        return true
    }

    /** The list was opened: nothing new any more. */
    @Synchronized
    fun seen(context: Context) {
        load(context)
        if (unread == 0) return
        unread = 0
        save(context)
    }

    /** One notice is done with (it was opened): it leaves the list. */
    @Synchronized
    fun drop(context: Context, notice: Notice) {
        load(context)
        list = list.filterNot { it == notice }
        unread = unread.coerceAtMost(list.size)
        save(context)
    }

    /** A notice just cleared comes back (Undo), to the place [at] it stood in; it stays seen. */
    @Synchronized
    fun restore(context: Context, notice: Notice, at: Int) {
        load(context)
        if (notice in list) return
        // (never by its time: headphones stand behind what was unread, and Undo moves nothing, h17)
        list = behind(list + notice, notice, at)
        save(context)
    }

    /** Neon Tokyo OS: Clear all taken back: what it took comes back, read, as it stood, after any new. */
    @Synchronized
    fun restoreAll(context: Context, notices: List<Notice>) {
        load(context)
        list = (list + notices.filterNot { it in list }).take(MAX)
        save(context)
    }

    @Synchronized
    fun clear(context: Context) {
        list = emptyList()
        unread = 0
        save(context)
    }

    /** [notice] at the top, an equal one from the last [SAME_MS] gone, a week's worth and [MAX] at most kept. */
    internal fun merge(list: List<Notice>, notice: Notice, now: Long): List<Notice> =
        (listOf(notice) + list.filterNot {
            (notice.key != null && it.key == notice.key) ||
                (notice.key == null && it.key == null && it.title == notice.title && it.glyph == notice.glyph && now - it.at < SAME_MS)
        })
            .filter { now - it.at < WEEK_MS }
            .take(MAX)

    /** "now" (as the banner says it), "4 min ago", "2 h ago", "Yesterday", "3 days ago". */
    fun ago(at: Long, now: Long = System.currentTimeMillis()): String {
        val minutes = ((now - at).coerceAtLeast(0L) / 60_000L).toInt()
        return when {
            minutes < 1 -> "now"
            minutes < 60 -> "$minutes min ago"
            minutes < 24 * 60 -> "${minutes / 60} h ago"
            minutes < 48 * 60 -> "Yesterday"
            else -> "${minutes / (24 * 60)} days ago"
        }
    }

    private fun save(context: Context) {
        val array = JSONArray()
        list.forEach { n ->
            array.put(JSONObject().put("t", n.at).put("g", n.glyph.name).put("a", n.title).apply {
                n.detail?.let { put("d", it) }
                n.pkg?.let { put("p", it) }
                n.app?.let { put("n", it) }
                n.key?.let { put("k", it) }
            })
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
            Notice(
                o.getLong("t"), glyph, o.getString("a"), o.optString("d").takeIf { it.isNotEmpty() },
                pkg = o.optString("p").takeIf { it.isNotEmpty() }, app = o.optString("n").takeIf { it.isNotEmpty() },
                key = o.optString("k").takeIf { it.isNotEmpty() }
            )
        }
    }
}
