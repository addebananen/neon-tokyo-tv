package com.lumera.app.ui.watchlist

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lumera.app.data.local.AddonDao
import com.lumera.app.data.model.WatchlistEntity
import com.lumera.app.data.model.stremio.MetaItem
import com.lumera.app.data.repository.AddonRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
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

    /** The title the last hold cleared, while its Undo stands; null once kept or undone. */
    val forgotten = kotlinx.coroutines.flow.MutableStateFlow<OsForgotten?>(null)

    /** Puts the last cleared title back in the history, as it was. */
    fun undoForget() {
        val f = forgotten.value ?: return
        forgotten.value = null
        restored.value = f.id
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { dao.insertHistoryRows(f.rows) }
            android.util.Log.i("NeonWatched", "undo: ${f.name} back (${f.rows.size})")
        }
    }

    /** The title Undo just put back, for the focus to go to it; null once it has. */
    val restored = kotlinx.coroutines.flow.MutableStateFlow<String?>(null)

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
data class OsForgotten(val id: String, val name: String, val rows: List<com.lumera.app.data.model.WatchHistoryEntity>)

/** A title in the history: [item] as the rows show it, when it was last watched, and its rows' ids. */
data class OsWatched(val item: MetaItem, val at: Long, val ids: List<String>, val done: Boolean)

/** The history once per title (a series' episodes "tt123:1:3" under "tt123"), newest first, at most [max]. */
internal fun osWatchedLately(rows: List<com.lumera.app.data.model.WatchHistoryEntity>, max: Int = 20): List<OsWatched> =
    rows.groupBy { r -> r.id.split(":").let { parts -> if (parts.size >= 3) parts.first() else r.id } }
        .map { (base, all) ->
            val last = all.maxByOrNull { it.lastWatched }!!
            OsWatched(
                item = MetaItem(id = base, type = last.type, name = last.title, poster = all.firstNotNullOfOrNull { it.poster?.takeIf { p -> p.isNotBlank() } }),
                at = last.lastWatched,
                ids = all.map { it.id },
                done = last.watched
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
