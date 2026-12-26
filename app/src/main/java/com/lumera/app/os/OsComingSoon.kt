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
    /**
     * [what] is the episode a series waits for ("S2 E5"), empty for a film. [home]: a film asked
     * about for its day out at home: while [cinema] (no day to stream known yet, [date] its cinema
     * day) it waits for TMDB to name one, and comes up on that day, not on the cinema day.
     */
    data class Wait(val id: String, val type: String, val name: String, val date: String, val what: String = "", val cinema: Boolean = false, val home: Boolean = false)

    private const val PREFS = "neon_coming_soon"
    private const val TAG = "NeonComing"

    var list by mutableStateOf<List<Wait>>(emptyList())
        private set
    private var loaded = false

    /** Out days the Coming soon row learnt (yyyy-MM-dd by IMDb id), for a page whose meta has none. */
    val known = ConcurrentHashMap<String, String>()

    /** Films the row knows only a cinema day for (no day to stream yet), by IMDb id. */
    val inCinemas = ConcurrentHashMap<String, Boolean>()

    /**
     * The day [id] comes out and whether that is only to cinemas: the row's day when it learnt one
     * (the day to stream when TMDB has it), else [released], the meta's, which is the cinema day.
     * "Out tomorrow" for a cinema day promised something the box could not play (critic film round 27).
     */
    fun dayFor(id: String, released: String?, today: LocalDate = LocalDate.now()): Pair<LocalDate, Boolean>? {
        known[id]?.let { k -> comingDay(k, today)?.let { return it to (inCinemas[id] == true) } }
        return comingDay(released, today)?.let { it to true }
    }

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
    fun toggle(context: Context, id: String, type: String, name: String, date: LocalDate, what: String = "", cinema: Boolean = false, home: Boolean = false): Boolean {
        load(context)
        val on = !has(id)
        list = if (on) list.filterNot { it.id == id } + Wait(id, type, name, date.toString(), what, cinema, home) else list.filterNot { it.id == id }
        save(context)
        Log.i(TAG, (if (on) "notify: " else "forget: ") + (if (what.isEmpty()) name else "$name $what") + " ($id) " + (if (home) "out at home" else "out $date"))
        return on
    }

    private var homeAskedAt = 0L

    /**
     * The films asked about for their day at home that had none: [streamDayOf] asks TMDB again
     * (at most every six hours), a day found becomes the day they come up on; then [check].
     */
    suspend fun checkHome(context: Context, streamDayOf: suspend (String) -> LocalDate?, today: LocalDate = LocalDate.now()) {
        if (!NeonOs.active) return
        load(context)
        val now = System.currentTimeMillis()
        if (list.any { it.home && it.cinema } && now - homeAskedAt > 6 * 3_600_000L) {
            homeAskedAt = now
            var changed = false
            val next = list.map { w ->
                if (!w.home || !w.cinema) return@map w
                val day = runCatching { streamDayOf(w.id) }.getOrNull() ?: return@map w
                changed = true
                Log.i(TAG, "home day: ${w.name} (${w.id}) $day")
                w.copy(date = day.toString(), cinema = false)
            }
            if (changed) { list = next; save(context) }
        }
        check(context, today)
    }

    /** The films asked about that are out by [today]: a notice each in the Control Center, then forgotten. */
    fun check(context: Context, today: LocalDate = LocalDate.now()) {
        if (!NeonOs.active) return
        load(context)
        // (one waiting for its day at home with none known yet is not out on its cinema day)
        val (out, waiting) = list.partition { w -> !(w.home && w.cinema) && (dayOf(w.date)?.let { !it.isAfter(today) } ?: true) }
        if (out.isEmpty()) return
        out.forEach { w ->
            if (w.type == "series" && w.what.isNotEmpty()) {
                OsNotices.add(context, Glyph.Ticket, "New episode: ${w.name}", "${w.what} is out · You asked to hear when it came · Series")
            } else if (w.home) {
                OsNotices.add(context, Glyph.Ticket, "Out at home now: ${w.name}", "You asked to hear when it came out at home · Films")
            } else if (w.cinema) {
                OsNotices.add(context, Glyph.Ticket, "In cinemas now: ${w.name}", "You asked to hear when it came out · Films")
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

    /**
     * "Out tomorrow", "Out on Friday", "Out 13 Feb", "Out 13 Feb 2028" (a later year said); for a
     * day only to cinemas "In cinemas tomorrow", "In cinemas on Friday", "In cinemas 13 Feb".
     */
    fun outLine(date: LocalDate, today: LocalDate = LocalDate.now(), cinema: Boolean = false): String {
        val days = ChronoUnit.DAYS.between(today, date)
        val word = if (cinema) "In cinemas" else "Out"
        return when {
            days <= 0L -> "$word now"
            days == 1L -> "$word tomorrow"
            days < 7 -> "$word on " + date.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.ENGLISH)
            date.year == today.year || days < 120 -> "$word " + date.format(DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH))
            else -> "$word " + date.format(DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH))
        }
    }

    /**
     * A title row's poster chip for one not out at home yet, from its first day ("2026-12-18"):
     * a film to come "Cinemas 8 Jan" (its day to stream when Home's Coming soon knows it), one in
     * cinemas these last 30 days "In cinemas", a series to come its day; null for one that's out.
     */
    fun rowChip(firstDay: String?, film: Boolean, today: LocalDate = LocalDate.now()): String? {
        val day = dayOf(firstDay) ?: return null
        val days = ChronoUnit.DAYS.between(today, day)
        return when {
            days > 0 -> if (film) badge(day, today, cinema = true) else badge(day, today)
            film && days >= -30 -> "In cinemas"
            else -> null
        }
    }

    /** A remind button's day in short: "Tomorrow", "Fri" this week, else "26 Dec". */
    fun dayShort(date: LocalDate, today: LocalDate = LocalDate.now()): String {
        val days = ChronoUnit.DAYS.between(today, date)
        return when {
            days == 1L -> "Tomorrow"
            days in 2..6 -> date.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.ENGLISH)
            else -> date.format(DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH))
        }
    }

    /** A remind button's day in full: "Tomorrow", else "Fri 26 Dec" (a later year said). */
    fun dayLong(date: LocalDate, today: LocalDate = LocalDate.now()): String {
        val days = ChronoUnit.DAYS.between(today, date)
        if (days == 1L) return "Tomorrow"
        val pattern = if (date.year == today.year || days < 120) "EEE d MMM" else "EEE d MMM yyyy"
        return date.format(DateTimeFormatter.ofPattern(pattern, Locale.ENGLISH))
    }

    /** Before a card's chip: it stands at the poster's top, not on its foot where the title art is (an invisible mark). */
    const val TOP = "\u2063"

    /**
     * Search results' chips by id, [rowChip] from TMDB's first day ("" for one that's out): a
     * search's "Dune: Part Three", in cinemas only, had no chip where its page's rows did, critic
     * film round 46.
     */
    val searchChips = androidx.compose.runtime.mutableStateMapOf<String, String>()

    /** The card's corner: "Tomorrow", "Friday", "13 Feb"; to cinemas "Cinemas tomorrow", "Cinemas Fri", "Cinemas 13 Feb". */
    fun badge(date: LocalDate, today: LocalDate = LocalDate.now(), cinema: Boolean = false): String {
        val days = ChronoUnit.DAYS.between(today, date)
        // (the day's short name from tomorrow on: "Cinemas tomorrow" ran past the poster's chip,
        // which showed "Cinemas" alone stretched across the card, critic film round 28)
        if (cinema) return "Cinemas " + when {
            days in 1..6 -> date.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.ENGLISH)
            else -> date.format(DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH))
        }
        return when {
            days == 1L -> "Tomorrow"
            days in 2..6 -> date.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.ENGLISH)
            else -> date.format(DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH))
        }
    }

    /**
     * Of a film's release days by country (type to day; TMDB's type 4 is digital), its first day
     * to stream: Sweden's, then the United States', then anywhere's; null when none is known.
     */
    fun streamDay(byCountry: Map<String, List<Pair<Int, String?>>>): LocalDate? {
        fun digital(c: String?) = (if (c == null) byCountry.values.flatten() else byCountry[c].orEmpty())
            .filter { it.first == 4 }.mapNotNull { dayOf(it.second) }.minOrNull()
        return digital("SE") ?: digital("US") ?: digital(null)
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
            Wait(o.optString("id"), o.optString("type", "movie"), o.optString("name"), o.optString("date"), o.optString("what"), o.optBoolean("cinema", false), o.optBoolean("home", false)).takeIf { it.id.isNotEmpty() }
        }
    }

    private fun save(context: Context) {
        val arr = JSONArray()
        list.forEach { w -> arr.put(JSONObject().put("id", w.id).put("type", w.type).put("name", w.name).put("date", w.date).put("what", w.what).put("cinema", w.cinema).put("home", w.home)) }
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("list", arr.toString()).apply()
    }
}
