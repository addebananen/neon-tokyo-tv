package com.lumera.app.assist

import android.content.Context
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.lumera.app.data.SecureStore
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

/**
 * The calendars of the one who is watching, in one place: Outlook at work, Google, iCloud, each by
 * the private link it gives out itself ("publish calendar", "secret address"). No sign-in, no
 * password on the box. The links are kept encrypted and the events only on the box and in memory;
 * neither is ever written to a log. Mail is not read at all.
 */
internal object Calendars {
    data class Link(val name: String, val url: String, val color: Int)

    /** What comes, for the profile on Home: two months. Read on any thread. */
    var events by mutableStateOf<List<Event>>(emptyList())
        private set
    /** When it was read last, 0 never; false [fine]: a link did not answer. */
    var readAt by mutableStateOf(0L)
        private set
    var fine by mutableStateOf(true)
        private set
    private var whose: String? = null
    private val busy = AtomicBoolean()
    /** Whose were asked for while it read somebody else's. */
    @Volatile private var wanted: String? = null
    private var wait = FIRST_TRY_MS
    /** When one that did not answer is asked again; 0: all is well. */
    @Volatile var againAt = 0L
        private set
    /** It knows what stands in them for [profile]: read, or kept from the last time it was. */
    fun knows(profile: String) = whose == profile && readAt > 0L
    /** Further than this it does not see. */
    fun sees(day: LocalDate) = !day.isAfter(LocalDate.now().plusDays(DAYS))
    @Volatile var onChange: (() -> Unit)? = null

    /** Opened once: the keystore, Tink and a file are tens of ms each time. */
    @Volatile private var kept: android.content.SharedPreferences? = null
    private fun store(c: Context) = kept ?: synchronized(this) { kept ?: SecureStore.open(c.applicationContext, "neon_calendars").also { kept = it } }

    fun links(c: Context, profile: String): List<Link> = runCatching {
        val a = JSONArray(store(c).getString("links|$profile", null) ?: return emptyList())
        (0 until a.length()).map { a.getJSONObject(it).let { o -> Link(o.getString("n"), o.getString("u"), o.optInt("c")) } }
    }.getOrDefault(emptyList())

    /** One at least is linked: asked while drawing, so it is remembered rather than unlocked each time. */
    @Volatile private var known: Pair<String, Boolean>? = null
    fun any(c: Context, profile: String): Boolean = known?.takeIf { it.first == profile }?.second ?: links(c, profile).isNotEmpty().also { known = profile to it }

    private fun keep(c: Context, profile: String, l: List<Link>) {
        known = profile to l.isNotEmpty()
        store(c).edit().putString("links|$profile", JSONArray().apply { l.forEach { put(JSONObject().put("n", it.name).put("u", it.url).put("c", it.color)) } }.toString()).apply()
    }

    enum class Added { Ok, NotALink, NoAnswer, NoCalendar }

    /** Whose calendar an address is, by where it lives: the names one knows them by. */
    fun nameOf(url: String): String = url.lowercase().let { u ->
        when { "outlook" in u || "office365" in u || "office.com" in u || "live.com" in u -> "Outlook"; "google" in u -> "Google"; "icloud" in u || "apple" in u -> "iCloud"; "teamup" in u -> "Teamup"; else -> "Calendar" }
    }

    /** An address as one pastes it, as it is asked for. Null: none at all. */
    fun clean(raw: String): String? {
        var u = Regex("(?:webcals?|https?)://\\S+", RegexOption.IGNORE_CASE).find(raw.trim())?.value ?: return null
        u = u.replaceFirst(Regex("^webcals?://", RegexOption.IGNORE_CASE), "https://").trimEnd('.', ',', ')', '>')
        // (Outlook gives two links, one to look at and one to read: the first becomes the second)
        if (nameOf(u) == "Outlook" && u.endsWith(".html", true)) u = u.dropLast(5) + ".ics"
        return u.takeIf { it.startsWith("https://", true) || it.startsWith("http://10.0.2.2") || it.startsWith("http://127.0.0.1") || it.startsWith("http://192.168.") }
    }

    /** Adds what was pasted, once it has answered with a calendar. Off the main thread. */
    fun add(c: Context, profile: String, raw: String): Added {
        val u = clean(raw) ?: return Added.NotALink
        val text = get(u) ?: return Added.NoAnswer
        if ("BEGIN:VCALENDAR" !in text.take(4000)) return Added.NoCalendar
        val old = links(c, profile).filter { it.url != u }
        val own = Regex("(?m)^X-WR-CALNAME:(.+)$").find(text.take(8000))?.groupValues?.get(1)?.trim()?.take(24)
        val base = nameOf(u)
        val name = if (base == "Calendar" && !own.isNullOrBlank()) own else if (old.any { it.name == base }) "$base ${old.count { it.name.startsWith(base) } + 1}" else base
        keep(c, profile, old + Link(name, u, COLORS[old.size % COLORS.size]))
        refresh(c, profile, force = true)
        return Added.Ok
    }

    /** What was pasted looks like a calendar's own link, and not like any other page. */
    fun looksLike(raw: String): Boolean = Regex("^\\s*(?:webcals?://\\S+|https?://\\S+\\.ics(?:\\?\\S*)?|https?://(?:outlook\\.\\S+/owa/calendar/|calendar\\.google\\.com/calendar/ical/)\\S+)\\s*$", RegexOption.IGNORE_CASE).matches(raw)

    fun remove(c: Context, profile: String, url: String) { keep(c, profile, links(c, profile).filter { it.url != url }); refresh(c, profile, force = true) }

    /** Reads them again when it was a while ago, in the background. */
    fun refresh(c: Context, profile: String, force: Boolean = false, now: Long = System.currentTimeMillis()) {
        if (!force && whose == profile && (if (fine) now - readAt < EVERY_MS else now < againAt)) return
        wanted = profile
        if (!busy.compareAndSet(false, true)) return
        thread(name = "calendars") {
            try {
                // (another one's: what was read for the last profile goes at once, and this one's own copy stands meanwhile)
                if (whose != profile) { val (old, at) = copy(c, profile); events = old; readAt = at; fine = true; wait = FIRST_TRY_MS; whose = profile; onChange?.invoke() }
                val l = links(c, profile)
                val zone = ZoneId.systemDefault(); val today = LocalDate.now(zone)
                var ok = true
                val before = events
                val all = l.flatMap { k ->
                    val t = get(k.url)
                    if (t == null) { ok = false; before.filter { it.uid.startsWith(k.name + "\u0001") } }
                    else runCatching { Ics.read(t, today.minusDays(1), today.plusDays(DAYS), zone).map { it.copy(uid = k.name + "\u0001" + it.uid) } }.getOrElse { ok = false; emptyList() }
                }
                // (the same meeting in two calendars is one)
                val new = all.distinctBy { it.title.lowercase() to it.from.toEpochSecond() }.sortedBy { it.from.toEpochSecond() }
                fine = ok
                // (none answered: what it knew stays as old as it was, and it asks again soon, then less and less often)
                if (ok || l.size > 1 && new.isNotEmpty()) { if (new != events || readAt == 0L) keep(c, profile, new, System.currentTimeMillis()); readAt = System.currentTimeMillis() }
                events = new
                if (ok) { againAt = 0L; wait = FIRST_TRY_MS } else { againAt = System.currentTimeMillis() + wait; wait = (wait * 2).coerceAtMost(EVERY_MS) }
                if (l.isNotEmpty()) Log.i(TAG, "${l.size} calendars read: ${events.size} events" + if (ok) "" else ", one did not answer")
                onChange?.invoke()
            } catch (e: Exception) { Log.w(TAG, "the calendars were not read: ${e.javaClass.simpleName}") } finally {
                busy.set(false)
                wanted?.takeIf { it != profile }?.let { refresh(c, it) }
            }
        }
    }

    /** The next [n] that begin at the same time or nearly, within [within] ms from [now]. */
    fun near(now: ZonedDateTime, within: Long, n: Int = 2): List<Event> = events.filter { !it.day && it.from.isAfter(now) && java.time.Duration.between(now, it.from).toMillis() <= within }.take(n)

    // (kept encrypted like the links, so that a restart or a dead network does not make the day empty)
    private fun keep(c: Context, profile: String, l: List<Event>, at: Long) = runCatching {
        store(c).edit().putString("events|$profile", JSONObject().put("at", at).put("l", JSONArray().apply { l.take(600).forEach { e -> put(JSONArray().put(e.uid).put(e.title).put(e.from.toInstant().toEpochMilli()).put(e.to.toInstant().toEpochMilli()).put(e.day).put(e.place ?: "").put(e.free)) } }).toString()).apply()
    }
    private fun copy(c: Context, profile: String): Pair<List<Event>, Long> = runCatching {
        val o = JSONObject(store(c).getString("events|$profile", null) ?: return emptyList<Event>() to 0L); val a = o.getJSONArray("l"); val z = ZoneId.systemDefault()
        fun t(ms: Long) = java.time.Instant.ofEpochMilli(ms).atZone(z)
        (0 until a.length()).map { a.getJSONArray(it).let { e -> Event(e.getString(0), e.getString(1), t(e.getLong(2)), t(e.getLong(3)), e.getBoolean(4), e.getString(5).ifEmpty { null }, e.getBoolean(6)) } } to o.getLong("at")
    }.getOrDefault(emptyList<Event>() to 0L)

    /** What is left of today and what comes: from [now] on. */
    fun next(now: ZonedDateTime, timed: Boolean = true): Event? = events.firstOrNull { !(timed && it.day) && it.from.isAfter(now) }
    fun on(day: LocalDate): List<Event> = events.filter { e -> if (e.day) !e.from.toLocalDate().isAfter(day) && e.to.toLocalDate().isAfter(day) else e.from.toLocalDate() == day }

    /** Made-up ones for the CI's pictures. */
    internal fun pretend(l: List<Event>, profile: String) { events = l; whose = profile; wanted = profile; fine = true; readAt = System.currentTimeMillis() + 3_600_000L * 24; onChange?.invoke() }

    private fun get(url: String): String? = runCatching {
        var u = URL(url)
        repeat(4) {
            val c = u.openConnection() as HttpURLConnection
            c.connectTimeout = 10_000
            c.readTimeout = 20_000
            c.instanceFollowRedirects = false
            c.setRequestProperty("User-Agent", "NeonTokyo")
            try {
                if (c.responseCode in 300..399) { u = URL(u, c.getHeaderField("Location") ?: return@runCatching null); return@repeat }
                if (c.responseCode != 200) { Log.w(TAG, "a calendar answered ${c.responseCode}"); return@runCatching null }
                val out = java.io.ByteArrayOutputStream(); val b = ByteArray(1 shl 15)
                c.inputStream.use { s -> while (true) { val n = s.read(b); if (n < 0) break; out.write(b, 0, n); if (out.size() > MOST) return@runCatching null } }
                return@runCatching out.toString("UTF-8")
            } finally { c.disconnect() }
        }
        null
    }.onFailure { Log.w(TAG, "a calendar did not answer: ${it.javaClass.simpleName}") }.getOrNull()

    private val COLORS = intArrayOf(0xFF7CC8FF.toInt(), 0xFFFF8FB8.toInt(), 0xFF9BE8C4.toInt(), 0xFFFFC98A.toInt(), 0xFFC6A8FF.toInt())
    private const val DAYS = 62L
    private const val FIRST_TRY_MS = 30_000L
    private const val EVERY_MS = 15 * 60_000L
    private const val MOST = 12_000_000
    private const val TAG = "NeonCalendar"
}
