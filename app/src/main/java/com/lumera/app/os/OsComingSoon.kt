package com.lumera.app.os

import android.content.Context
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.lumera.app.launcher.Glyph
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * Neon Tokyo OS: films not out yet. Home's "Coming soon" row shows each with its day, a film's
 * page says when it comes out and offers "Notify me", and on the day the box leaves a notice in
 * the Control Center (critic film round 21: nothing on the box looked ahead). Box-wide, as the
 * notices are.
 */
object OsComingSoon {
    /** [what] is the episode a series waits for ("S2 E5"), empty for a film. */
    data class Wait(val id: String, val type: String, val name: String, val date: String, val what: String = "")

    private const val PREFS = "neon_coming_soon"
    private const val TAG = "NeonComing"

    var list by mutableStateOf<List<Wait>>(emptyList())
        private set
    private var loaded = false

    /** Out days the Coming soon row learnt (yyyy-MM-dd by IMDb id), for a page whose meta has none. */
    val known = ConcurrentHashMap<String, String>()

    fun load(context: Context) {
        if (loaded) return
        loaded = true
        val raw = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("list", null)
        list = runCatching { read(raw) }.getOrDefault(emptyList())
    }

    fun has(id: String): Boolean = list.any { it.id == id }

    /**
     * Asks to hear when [id] comes out, or takes that back; true when it is now asked. For a
     * series, [what] names the episode it waits for ("S2 E5"), and the notice says that one.
     */
    fun toggle(context: Context, id: String, type: String, name: String, date: LocalDate, what: String = ""): Boolean {
        load(context)
        val on = !has(id)
        list = if (on) list.filterNot { it.id == id } + Wait(id, type, name, date.toString(), what) else list.filterNot { it.id == id }
        save(context)
        Log.i(TAG, (if (on) "notify: " else "forget: ") + (if (what.isEmpty()) name else "$name $what") + " ($id) out $date")
        return on
    }

    /** The films asked about that are out by [today]: a notice each in the Control Center, then forgotten. */
    fun check(context: Context, today: LocalDate = LocalDate.now()) {
        if (!NeonOs.active) return
        load(context)
        val (out, waiting) = list.partition { w -> dayOf(w.date)?.let { !it.isAfter(today) } ?: true }
        if (out.isEmpty()) return
        out.forEach { w ->
            if (w.type == "series" && w.what.isNotEmpty()) {
                OsNotices.add(context, Glyph.Ticket, "New episode: ${w.name}", "${w.what} is out · You asked to hear when it came · Series")
            } else {
                OsNotices.add(context, Glyph.Ticket, "Out now: ${w.name}", "You asked to hear when it came out · Films")
            }
            Log.i(TAG, "out: " + (if (w.what.isEmpty()) w.name else "${w.name} ${w.what}") + " (${w.id})")
        }
        list = waiting
        save(context)
    }

    // ── Words ──

    /** The day in [released] ("2027-02-13T00:00:00.000Z" or "2027-02-13") when it is after [today]. */
    fun comingDay(released: String?, today: LocalDate = LocalDate.now()): LocalDate? =
        dayOf(released)?.takeIf { it.isAfter(today) }

    /** "Out tomorrow", "Out on Friday", "Out 13 Feb", "Out 13 Feb 2028" (a later year said). */
    fun outLine(date: LocalDate, today: LocalDate = LocalDate.now()): String {
        val days = ChronoUnit.DAYS.between(today, date)
        return when {
            days <= 0L -> "Out now"
            days == 1L -> "Out tomorrow"
            days < 7 -> "Out on " + date.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.ENGLISH)
            date.year == today.year || days < 120 -> "Out " + date.format(DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH))
            else -> "Out " + date.format(DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH))
        }
    }

    /** The card's corner: "Tomorrow", "Friday", "13 Feb". */
    fun badge(date: LocalDate, today: LocalDate = LocalDate.now()): String {
        val days = ChronoUnit.DAYS.between(today, date)
        return when {
            days == 1L -> "Tomorrow"
            days in 2..6 -> date.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.ENGLISH)
            else -> date.format(DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH))
        }
    }

    private fun dayOf(raw: String?): LocalDate? {
        val day = raw?.trim()?.take(10)?.takeIf { it.length == 10 } ?: return null
        return runCatching { LocalDate.parse(day) }.getOrNull()
    }

    private fun read(raw: String?): List<Wait> {
        if (raw.isNullOrBlank()) return emptyList()
        val arr = JSONArray(raw)
        return (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            Wait(o.optString("id"), o.optString("type", "movie"), o.optString("name"), o.optString("date"), o.optString("what")).takeIf { it.id.isNotEmpty() }
        }
    }

    private fun save(context: Context) {
        val arr = JSONArray()
        list.forEach { w -> arr.put(JSONObject().put("id", w.id).put("type", w.type).put("name", w.name).put("date", w.date).put("what", w.what)) }
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("list", arr.toString()).apply()
    }
}
