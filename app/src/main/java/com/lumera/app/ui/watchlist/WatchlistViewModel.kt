package com.lumera.app.ui.watchlist

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lumera.app.data.local.AddonDao
import com.lumera.app.data.model.WatchlistEntity
import com.lumera.app.data.model.stremio.MetaItem
import com.lumera.app.data.repository.AddonRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class WatchlistViewModel @Inject constructor(
    private val dao: AddonDao,
    private val repository: AddonRepository
) : ViewModel() {

    // (added to on main, taken from by each lookup's own IO thread)
    private val resolveInFlight: MutableSet<String> = java.util.concurrent.ConcurrentHashMap.newKeySet()

    var lastFocusedKey: String? = null

    val movieRowState = androidx.compose.foundation.lazy.LazyListState()
    val seriesRowState = androidx.compose.foundation.lazy.LazyListState()

    /**
     * Release days (or years) learnt for saved titles, by id: a saved entry keeps none, so the
     * "Newest release" order had nothing to sort by and kept the order they were saved in.
     */
    private val releasedById = kotlinx.coroutines.flow.MutableStateFlow<Map<String, String>>(emptyMap())
    private val releaseAsked = java.util.Collections.newSetFromMap(java.util.concurrent.ConcurrentHashMap<String, Boolean>())

    val movieItems: StateFlow<List<MetaItem>> = kotlinx.coroutines.flow.combine(dao.getWatchlistByType("movie"), releasedById) { list, days ->
        list.map { it.toMetaItem(days[it.id]) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val seriesItems: StateFlow<List<MetaItem>> = kotlinx.coroutines.flow.combine(dao.getWatchlistByType("series"), releasedById) { list, days ->
        list.map { it.toMetaItem(days[it.id]) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /** Whether the saved titles have been read: an empty list is only said to be empty then. */
    val known: StateFlow<Boolean> = kotlinx.coroutines.flow.combine(dao.getWatchlistByType("movie"), dao.getWatchlistByType("series")) { _, _ -> true }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    /** A title saved from a card that said its year keeps it, without asking. */
    fun knowYear(m: MetaItem) {
        val year = (m.released ?: m.releaseInfo)?.let { Regex("(19|20)\\d{2}").find(it)?.value } ?: return
        if (m.id !in releasedById.value) releasedById.value = releasedById.value + (m.id to year)
    }

    /** Looks up when the saved titles came out, those not known yet, one after another. */
    fun learnReleased(items: List<MetaItem>) {
        val missing = items.filter { it.released.isNullOrBlank() && releaseAsked.add(it.id) }
        if (missing.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            var n = 0
            missing.forEach { m ->
                val meta = runCatching { repository.resolveMetaDetails(m.type, m.id) }.getOrNull() ?: return@forEach
                val day = meta.released?.take(10)?.takeIf { it.length >= 4 }
                    ?: meta.releaseInfo?.let { Regex("\\d{4}").find(it)?.value } ?: return@forEach
                releasedById.value = releasedById.value + (m.id to day)
                n++
            }
            android.util.Log.i("NeonFilm", "watchlist: release days for $n of ${missing.size}")
        }
    }

    /**
     * Neon Tokyo OS: what this profile watched lately, once per title, newest first, with when
     * (Netflix's viewing history, critic film round 26); hold OK on one forgets it.
     */
    val watchedLately: StateFlow<List<OsWatched>> = dao.getRecentHistory(400)
        .map { rows -> osWatchedLately(rows) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /** Takes a title out of the history, every episode of a series with it: the rows it fed forget it too. */
    fun forget(w: OsWatched) {
        viewModelScope.launch(Dispatchers.IO) {
            // (its rows kept a moment, for the notice's Undo: one hold cleared a title for good
            // with no way back, critic film round 46)
            val rows = runCatching { w.ids.mapNotNull { dao.getHistoryItem(it) } }.getOrDefault(emptyList())
            runCatching { w.ids.forEach { dao.deleteHistoryItem(it) } }
            forgotten.value = OsForgotten(w.item.id, w.item.name, rows)
            android.util.Log.i("NeonWatched", "forgot ${w.item.name} (${w.ids.size})")
        }
    }

    /**
     * Neon Tokyo OS: this profile's year (in January the one just ended), for the card in "Watched
     * lately" and its page; null with little in it.
     */
    internal val yearSeen: StateFlow<OsYear?> = dao.getRecentHistory(4000)
        .map { rows -> osYearOf(rows, System.currentTimeMillis()) }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    /** The box's other profiles, whom one may have watched with. */
    val others: StateFlow<List<com.lumera.app.data.model.ProfileEntity>> = dao.getProfiles()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /** The year's page is up. */
    var yearOpen by androidx.compose.runtime.mutableStateOf(false)
    /** Where in it a title was opened from, and when: Back from that title's page comes back there. */
    var yearLeft: Triple<Int, Int, Long>? = null

    /** The CI's OS pass ("nt_tickets"): some titles seen on other days, so the row has its tickets. */
    fun seedTickets(context: android.content.Context, profile: Int?) {
        // (their films' colours, and one seen with a guest)
        listOf("tt15239678" to 1f, "tt11280740:1:3" to 0.4f, "tt0099785" to 1f, "tt0816692" to 0.55f).forEachIndexed { i, (id, upTo) ->
            com.lumera.app.ui.player.os.OsFilmColours.keep(context, profile, id, com.lumera.app.ui.player.os.OsFilmColours.made(i * 3 + 1, upTo))
        }
        OsTickets.setWith(context, profile, "tt0099785", OsTickets.GUEST)
        OsTickets.setWith(context, profile, "tt15239678", "Sara", seat = 1)
        viewModelScope.launch(Dispatchers.IO) {
            val now = System.currentTimeMillis()
            fun row(id: String, title: String, tt: String, type: String, hoursAgo: Int, share: Float, min: Int) = com.lumera.app.data.model.WatchHistoryEntity(
                id = id, title = title, poster = "https://images.metahub.space/poster/medium/$tt/img",
                position = (min * 60_000L * share).toLong(), duration = min * 60_000L, lastWatched = now - hoursAgo * 3_600_000L,
                type = type, watched = share > 0.9f
            )
            // (and a match left midway, its score as it stood)
            com.lumera.app.livetv.OsMatchTickets.made(context, profile ?: 0, now)
            listOf("tt0816692", "tt0245429", "tt1375666").forEach { OsStamps.set(context, profile, it, "Beautiful") }
            runCatching {
                dao.upsertHistoryItems(listOf(
                    row("tt15239678", "Dune: Part Two", "tt15239678", "movie", 27, 0.98f, 166),
                    row("tt11280740:1:3", "Severance", "tt11280740", "series", 50, 0.4f, 56),
                    row("tt0099785", "Home Alone", "tt0099785", "movie", 98, 0.97f, 103),
                    row("tt0816692", "Interstellar", "tt0816692", "movie", 400, 0.55f, 169)
                ))
                // (and a year behind them, for "Your 2026")
                val year = osYearNow(now)
                val films = listOf("tt1375666" to "Inception", "tt0468569" to "The Dark Knight", "tt0133093" to "The Matrix", "tt0111161" to "The Shawshank Redemption", "tt0110912" to "Pulp Fiction", "tt0137523" to "Fight Club", "tt0109830" to "Forrest Gump", "tt0245429" to "Spirited Away", "tt0482571" to "The Prestige", "tt0172495" to "Gladiator", "tt0407887" to "The Departed", "tt0076759" to "Star Wars", "tt0088763" to "Back to the Future", "tt0103064" to "Terminator 2")
                val shows = listOf("tt11198330" to "House of the Dragon", "tt2788316" to "Shōgun", "tt14452776" to "The Bear")
                fun day(month: Int, day: Int, hour: Int, min: Int) = java.time.ZonedDateTime.of(year, month, day, hour, min, 0, 0, java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
                dao.upsertHistoryItems(films.mapIndexed { i, (tt, name) ->
                    row(tt, name, tt, "movie", 0, 1f, 118 + i * 3).copy(lastWatched = day(1 + (i * 5) % 11, 3 + i, 22, 10 + i))
                } + listOf(1 to 4, 2 to 9, 3 to 13, 4 to 6, 6 to 3, 7 to 2, 9 to 11, 10 to 21, 11 to 16).flatMapIndexed { s, (month, count) ->
                    val (tt, name) = shows[s % shows.size]
                    List(count) { e -> row("$tt:${1 + s / 3}:${e + 1}", name, tt, "series", 0, 1f, 48).copy(lastWatched = day(month, 1 + e, if (e == 7) 2 else 21, 41)) }
                })
            }
        }
    }

    /** The title the last hold cleared, while its Undo stands; null once kept or undone. */
    val forgotten = kotlinx.coroutines.flow.MutableStateFlow<OsForgotten?>(null)

    /** Puts the last cleared title back in the history, as it was. */
    fun undoForget() {
        val f = forgotten.value ?: return
        forgotten.value = null
        restored.value = f.id
        f.match?.let { it(); return }
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { dao.insertHistoryRows(f.rows) }
            android.util.Log.i("NeonWatched", "undo: ${f.name} back (${f.rows.size})")
        }
    }

    /** The title Undo just put back, for the focus to go to it; null once it has. */
    val restored = kotlinx.coroutines.flow.MutableStateFlow<String?>(null)

    /** The ticket whose title's page is open: Back lands on it again. */
    var ticketLeft: String? = null

    /** The notice went: the title stays cleared. */
    fun keepForgotten() { forgotten.value = null }

    /**
     * Resolve poster from addons for items missing one (e.g., pulled from Trakt).
     * Updates the DB so the poster persists — the Flow will re-emit automatically.
     */
    fun resolvePosterIfNeeded(item: MetaItem) {
        if (!item.poster.isNullOrBlank()) return
        if (!resolveInFlight.add(item.id)) return

        viewModelScope.launch(Dispatchers.IO) {
            try {
                val meta = repository.resolveMetaDetails(item.type, item.id) ?: return@launch
                if (!meta.poster.isNullOrBlank()) {
                    val existing = dao.getWatchlistItem(item.id) ?: return@launch
                    dao.addToWatchlist(existing.copy(poster = meta.poster))
                }
            } catch (_: Exception) {
            } finally {
                resolveInFlight.remove(item.id)
            }
        }
    }
}

private fun WatchlistEntity.toMetaItem(released: String? = null) = MetaItem(
    id = id,
    type = type,
    name = title,
    poster = poster,
    released = released
)

/** A title just cleared from Watched lately: its name, and its history rows as they were. */
data class OsForgotten(val id: String, val name: String, val rows: List<com.lumera.app.data.model.WatchHistoryEntity>, internal val match: (() -> Unit)? = null)

/** A title in the history: [item] as the rows show it, when it was last watched, and its rows' ids. */
data class OsWatched(
    val item: MetaItem, val at: Long, val ids: List<String>, val done: Boolean,
    /** What is left of it, for its ticket's stub ("1 h 12" over "LEFT"); null once seen to the end. */
    val left: Pair<String, String>? = null,
    /** The episode last watched, "S2 E5"; null for a film. */
    val episode: String? = null,
    /** The history row last watched: its colours are the ticket's. */
    val lastId: String = ids.firstOrNull() ?: item.id
)

/** The history once per title (a series' episodes "tt123:1:3" under "tt123"), newest first, at most [max]. */
internal fun osWatchedLately(rows: List<com.lumera.app.data.model.WatchHistoryEntity>, max: Int = 20): List<OsWatched> =
    rows.groupBy { r -> r.id.split(":").let { parts -> if (parts.size >= 3) parts.first() else r.id } }
        .map { (base, all) ->
            val last = all.maxByOrNull { it.lastWatched }!!
            OsWatched(
                item = MetaItem(id = base, type = last.type, name = last.title, poster = all.firstNotNullOfOrNull { it.poster?.takeIf { p -> p.isNotBlank() } }),
                at = last.lastWatched,
                ids = all.map { it.id },
                done = last.watched,
                left = if (last.watched) null else OsTickets.left(last.position, last.duration, last.isShare),
                episode = if (last.type == "series") OsTickets.episode(last.id) else null,
                lastId = last.id
            )
        }
        .sortedByDescending { it.at }
        .take(max)

/** When a title was last watched, as a caption says it: "Today", "Yesterday", "Monday", "21 Dec", "21 Dec 2025". */
// (by the TV day, 05:00 to 05:00, as Coming up and Recordings: watched at 01:15 it said "Today"
// under "Tonight 02:20", critic film round 43; its night past midnight is "Earlier tonight")
internal fun osWatchedWhen(at: Long, now: Long, zone: java.time.ZoneId = java.time.ZoneId.systemDefault()): String {
    val turn = 5L * 60 * 60_000L
    val day = java.time.Instant.ofEpochMilli(at - turn).atZone(zone).toLocalDate()
    val today = java.time.Instant.ofEpochMilli(now - turn).atZone(zone).toLocalDate()
    val ago = java.time.temporal.ChronoUnit.DAYS.between(day, today)
    val hour = java.time.Instant.ofEpochMilli(at).atZone(zone).hour
    val small = java.time.Instant.ofEpochMilli(now).atZone(zone).hour < 5
    return when {
        ago <= 0L && small && (hour >= 17 || hour < 5) -> "Earlier tonight"
        ago <= 0L && small -> "Yesterday"
        // (looking back from past 05:00, the calendar's own day, as Recordings says it: "Today
        // 04:36", the evening before "Last night", critic film round 47)
        !small -> {
            val date = java.time.Instant.ofEpochMilli(at).atZone(zone).toLocalDate()
            val nowDate = java.time.Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
            val back = java.time.temporal.ChronoUnit.DAYS.between(date, nowDate)
            when {
                back <= 0L -> "Today"
                back == 1L && hour >= 17 -> "Last night"
                back == 1L -> "Yesterday"
                back < 7L -> date.dayOfWeek.getDisplayName(java.time.format.TextStyle.FULL, java.util.Locale.ENGLISH)
                date.year == nowDate.year -> "${date.dayOfMonth} ${date.month.getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.ENGLISH)}"
                else -> "${date.dayOfMonth} ${date.month.getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.ENGLISH)} ${date.year}"
            }
        }
        ago == 1L -> "Yesterday"
        ago < 7L -> day.dayOfWeek.getDisplayName(java.time.format.TextStyle.FULL, java.util.Locale.ENGLISH)
        day.year == today.year -> "${day.dayOfMonth} ${day.month.getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.ENGLISH)}"
        else -> "${day.dayOfMonth} ${day.month.getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.ENGLISH)} ${day.year}"
    }
}

/** A ticket's day and time, "Yesterday  ·  21:49"; one of another year its day alone. */
internal fun osTicketWhen(at: Long, now: Long, zone: java.time.ZoneId = java.time.ZoneId.systemDefault()): String {
    val then = java.time.Instant.ofEpochMilli(at).atZone(zone)
    val day = osWatchedWhen(at, now, zone)
    if (then.year != java.time.Instant.ofEpochMilli(now).atZone(zone).year && day.length > 9) return day
    return day + "  \u00B7  " + then.format(java.time.format.DateTimeFormatter.ofPattern("HH:mm"))
}
