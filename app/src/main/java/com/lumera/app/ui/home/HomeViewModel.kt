package com.lumera.app.ui.home

import android.content.Context
import com.lumera.app.data.profile.NeonTokyoStarterPack
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lumera.app.data.local.AddonDao
import com.lumera.app.data.model.WatchHistoryEntity
import com.lumera.app.data.model.WatchlistEntity
import com.lumera.app.data.repository.AddonRepository
import com.lumera.app.data.tmdb.TmdbMetadataService
import com.lumera.app.data.tmdb.TmdbService
import com.lumera.app.domain.HomeRow
import com.lumera.app.domain.HubGroupRow
import com.lumera.app.ui.utils.ImagePrefetcher
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.Dispatchers
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

import com.lumera.app.domain.HomeRowItem
import com.lumera.app.domain.CategoryRow
import com.lumera.app.data.model.stremio.MetaItem
import com.lumera.app.domain.DashboardTab
import com.lumera.app.domain.heroFor
import com.lumera.app.domain.SmartHome
import com.lumera.app.data.smart.SmartHomeRepository
import com.lumera.app.data.smart.SmartRows

@HiltViewModel
class HomeViewModel @Inject constructor(
    private val repository: AddonRepository,
    private val dao: AddonDao,
    @ApplicationContext private val context: Context,
    private val tmdbService: TmdbService,
    private val tmdbMetadataService: TmdbMetadataService,
    private val smartHome: SmartHomeRepository,
    private val traktSyncManager: com.lumera.app.data.trakt.TraktSyncManager,
    private val ratings: com.lumera.app.data.ratings.TitleRatings,
    private val ahead: com.lumera.app.ui.details.TitleAhead
) : ViewModel() {

    /** Neon Tokyo OS: [item] has the focus: its page is read ahead once the focus rests on it. */
    fun aheadOf(item: MetaItem?) {
        hubRest.on(null) {}
        if (item != null) ahead.title(item.type, item.id, item.addonBaseUrl, item.name, item.background, item.poster, card = item)
    }

    // ── Neon Tokyo OS: the title menu (hold OK on a title) ──

    /** What the profile thought of [item] (-1 not for it, 1 liked, 2 loved, 0 unsaid). */
    fun ratingOf(item: MetaItem): Int = ratings.of(item.id)?.key ?: 0

    /** Says what the profile thought of [item] (0 takes it back), for its own rows and Trakt. */
    fun rate(item: MetaItem, key: Int) {
        ratings.set(item.id, if (item.type == "series") "series" else "movie", com.lumera.app.data.ratings.TitleRatings.Rating.of(key), viewModelScope)
        // "Not for me" takes it out of the page's recommendations at once (ranked lists keep it)
        if (key == com.lumera.app.data.ratings.TitleRatings.Rating.NOT_FOR_ME.key) _state.update { current ->
            current.copy(mixedRows = current.mixedRows.map { row ->
                if (row is CategoryRow && !isRanked(row) && row.items.size > 1 && row.items.any { it.id == item.id }) row.copy(items = row.items.filterNot { it.id == item.id }) else row
            })
        }
    }

    /** Whether [item] is in My list. */
    suspend fun inMyList(item: MetaItem): Boolean =
        kotlinx.coroutines.withContext(Dispatchers.IO) { runCatching { dao.isInWatchlist(item.id) }.getOrDefault(false) }

    /** Puts [item] in My list or takes it out, as the title's page does (Trakt too when linked). */
    fun setInMyList(item: MetaItem, on: Boolean) {
        viewModelScope.launch(Dispatchers.IO + kotlinx.coroutines.NonCancellable) {
            runCatching {
                if (on) {
                    val entity = WatchlistEntity(id = item.id, type = item.type, title = item.name, poster = item.poster, addedAt = System.currentTimeMillis())
                    dao.addToWatchlist(entity)
                    traktSyncManager.pushAdd(entity)
                } else {
                    dao.removeFromWatchlist(item.id)
                    traktSyncManager.pushRemove(item.id, item.type)
                }
            }.onFailure { Log.w("TitleMenu", "my list: ${it.message}") }
            Log.i("TitleMenu", "my list ${if (on) "add" else "remove"} ${item.id}")
        }
    }

    /** Marks a film as seen, as the title's page does: it leaves Continue watching. */
    fun markFilmWatched(item: MetaItem) {
        if (item.type != "movie") return
        viewModelScope.launch(Dispatchers.IO + kotlinx.coroutines.NonCancellable) {
            runCatching {
                val entry = WatchHistoryEntity(
                    id = item.id, title = item.name, poster = item.poster, position = 0L, duration = 0L,
                    lastWatched = System.currentTimeMillis(), type = "movie", watched = true
                )
                dao.upsertHistory(entry)
                if (traktSyncManager.pushMovieWatched(item.id)) dao.upsertHistory(entry.copy(scrobbled = true))
            }.onFailure { Log.w("TitleMenu", "watched: ${it.message}") }
            Log.i("TitleMenu", "watched ${item.id}")
        }
    }

    /** Forgets where a film was left: it leaves Continue watching (its page's Clear progress, for a film). */
    fun forgetFilmProgress(item: MetaItem) {
        if (item.type != "movie") return
        viewModelScope.launch(Dispatchers.IO + kotlinx.coroutines.NonCancellable) {
            runCatching {
                val record = dao.getHistoryItem(item.id)
                dao.deleteHistoryItem(item.id)
                if (record?.scrobbled == true) traktSyncManager.deletePlaybackFromTrakt(item.id)
            }.onFailure { Log.w("TitleMenu", "forget: ${it.message}") }
            Log.i("TitleMenu", "forget ${item.id}")
        }
    }

    // The profile's own rows and the smart rows, kept apart and merged by publishMixed()
    private var baseMixedRows: List<HomeRowItem> = emptyList()
    private var smartRows: SmartRows = SmartRows()
    private var smartJob: kotlinx.coroutines.Job? = null
    private var loadedSmartVersion = -1

    /** The page as shown: the profile's rows with the smart rows slotted in (Home only). */
    private fun withSmart(base: List<HomeRowItem>): List<HomeRowItem> = osPage(placeSmart(base))

    /** Everyone with a profile on the box. */
    val household: StateFlow<List<com.lumera.app.data.model.ProfileEntity>> =
        dao.getProfiles().stateIn(viewModelScope, kotlinx.coroutines.flow.SharingStarted.Lazily, emptyList())

    /** What the others at home folded the corner of for this profile, and it hasn't opened yet. */
    private fun foldedRow(): CategoryRow? {
        if (!com.lumera.app.os.NeonOs.box) return null
        val folds = com.lumera.app.ui.home.OsFolds.forMe(com.lumera.app.ui.home.OsFolds.me).ifEmpty { return null }
        return CategoryRow(
            id = FOLDED_ID, title = com.lumera.app.ui.home.OsFolds.head(folds), order = 0,
            items = folds.take(20).map { MetaItem(id = it.id, type = it.type, name = it.name, poster = it.poster, releaseInfo = it.year) },
            isInfiniteScrollingEnabled = false
        )
    }

    private fun placeSmart(base: List<HomeRowItem>): List<HomeRowItem> {
        val folded = foldedRow()
        val smart = if (folded == null) smartRows else smartRows.copy(top = smartRows.top.let { t ->
            // (after tonight's new episode, before what everyone else watches)
            val at = if (t.firstOrNull()?.id == SmartHome.NEW_EPISODES_ID) 1 else 0
            t.take(at) + folded + t.drop(at)
        })
        if (smart.isEmpty) return base
        // "Top this week in Sweden" stands in for the separate Netflix top 10 rows
        val hasTop = smart.top.any { it.id == SmartHome.TOP_SWEDEN_ID }
        val own = if (hasTop) base.filterNot { it is CategoryRow && smartHome.isTopSwedenCatalog(it.id) } else base
        return SmartHome.place(own, smart.top, smart.genres)
    }

    /**
     * Neon Tokyo OS: the page reads as one programme. Content first: the folders of streaming
     * services and genres are navigation, so they move below the first six rows. A title is new
     * only once on the page: where it showed in a row above, or has been watched, it moves to the
     * end of its row (kept, so paging still works). Ranked rows keep their order.
     */
    private fun osPage(rows: List<HomeRowItem>): List<HomeRowItem> {
        if (!com.lumera.app.os.NeonOs.active) return rows
        val (hubs, rest) = rows.partition { it is HubGroupRow }
        val at = minOf(rest.size, 6)
        val ordered = if (hubs.isEmpty() || rest.isEmpty()) rows else rest.take(at) + hubs + rest.drop(at)
        val seen = HashSet<String>()
        val watched = _state.value.watchedIds
        // (what the profile said is not for it leaves its recommendations; a ranked list keeps its ranks)
        val notForMe = runCatching { ratings.notForMe() }.getOrDefault(emptySet())
        return ordered.map { row ->
            if (row !is CategoryRow || row.items.isEmpty()) return@map row
            val ranked = isRanked(row)
            val items = if (ranked) row.items else {
                val kept = if (notForMe.isEmpty()) row.items else row.items.filter { it.id !in notForMe }.ifEmpty { row.items }
                val (fresh, again) = kept.partition { it.id !in seen && it.id !in watched }
                if (again.isEmpty() || fresh.isEmpty()) kept else fresh + again
            }
            row.items.forEach { seen += it.id }
            if (items === row.items) row else row.copy(items = items)
        }
    }

    private fun isRanked(row: CategoryRow) = row.id == SmartHome.TOP_SWEDEN_ID || row.id == SmartHome.TOP_SWEDEN_FILMS_ID ||
        smartHome.isTopSwedenCatalog(row.id)

    /** Swaps in fresh smart rows, keeping every row's loaded items and patches. */
    private fun applySmartRows(profileId: Int?, rows: SmartRows) {
        smartRows = rows
        _state.update { current ->
            if (current.loadedScreen != "home" || current.loadedProfileId != profileId) return@update current
            // Keep what the shown rows picked up since (more pages, filled-in posters)
            val shown = current.mixedRows.filterNot { it.id.startsWith(SmartHome.ROW_PREFIX) }.associateBy { it.id }
            current.copy(mixedRows = keepToFocus(current.mixedRows, withSmart(baseMixedRows.map { shown[it.id] ?: it }), lastFocusedKeyMemory))
        }
    }

    /** Builds this profile's smart rows in the background and merges them in when ready. */
    private fun refreshSmartRows(profileId: Int) {
        smartJob?.cancel()
        smartJob = viewModelScope.launch {
            // (Neon Tokyo OS: a film asked about that came out leaves its notice now)
            // (and one asked about for its day at home asks TMDB whether that day is known now)
            if (com.lumera.app.os.NeonOs.active) launch(kotlinx.coroutines.Dispatchers.IO) {
                runCatching {
                    com.lumera.app.os.OsComingSoon.checkHome(context, { id ->
                        tmdbService.ensureTmdbId(id, "movie")?.toIntOrNull()?.let { tmdbMetadataService.streamDay(it) }
                    })
                }
            }
            val rows = runCatching { smartHome.build(profileId) }.getOrNull() ?: return@launch
            if (rows != smartRows) applySmartRows(profileId, rows)
        }
    }

    /** A corner was folded, opened, or read in from the disk: the page's row of them follows. */
    fun foldsChanged(profileId: Int?) {
        val shown = _state.value.mixedRows.firstOrNull { it.id == FOLDED_ID } as? CategoryRow
        if (shown?.items?.map { it.id } != foldedRow()?.items?.map { it.id }) applySmartRows(profileId, smartRows)
    }

    private val FOLDED_ID get() = "${SmartHome.ROW_PREFIX}folded"

    private var loadJob: kotlinx.coroutines.Job? = null
    /** The page being fetched, until its first rows are in. */
    private var coming: Pair<String, Int?>? = null
    /** Services' pages among the rows, fetched for their own page: none of them is a row of this one. */
    private val hubFetched = HashSet<String>()
    private val hubsComing = HashSet<String>()
    private var lastFocusedKeyMemory: String? = null
    private val rowScrollPositionsMemory = mutableMapOf<String, Pair<Int, Int>>()
    private var verticalScrollPositionMemory: Pair<Int, Int> = Pair(0, 0)
    private var hadHistoryWhenPositionSaved: Boolean = false
    private var isRestoringPosition: Boolean = false

    data class HomeState(
        val mixedRows: List<HomeRowItem> = emptyList(),
        val rows: List<HomeRow> = emptyList(),
        val hubRows: List<HubGroupRow> = emptyList(),
        /** What was left part way (the finished ones stay in the database). */
        val history: List<WatchHistoryEntity> = emptyList(),
        val seriesNextUp: List<com.lumera.app.data.model.SeriesNextUpEntity> = emptyList(),
        val isLoading: Boolean = true,
        val lastFocusedKey: String? = null,
        val loadedScreen: String? = null,
        // Row scroll positions: rowKey -> Pair(firstVisibleItemIndex, firstVisibleItemScrollOffset)
        val rowScrollPositions: Map<String, Pair<Int, Int>> = emptyMap(),
        // Vertical list scroll position: Pair(firstVisibleItemIndex, firstVisibleItemScrollOffset)
        val verticalScrollPosition: Pair<Int, Int> = Pair(0, 0),
        val heroRow: HomeRow? = null,
        val loadedProfileId: Int? = null,
        val watchedIds: Set<String> = emptySet(), // IMDb IDs of watched items (movies + series)
        val enrichedMeta: Map<String, MetaItem> = emptyMap(),
        val tmdbEnabled: Boolean = false,
        val tmdbEnrichedIds: Set<String> = emptySet(),
        /** Neon Tokyo OS: the service's page whose catalog did not answer, for its Try again. */
        val hubFailed: String? = null
    )

    private val _state = MutableStateFlow(HomeState())
    val state: StateFlow<HomeState> = _state

    fun getRowScrollPositions(): Map<String, Pair<Int, Int>> = rowScrollPositionsMemory

    fun getVerticalScrollPosition(): Pair<Int, Int> = verticalScrollPositionMemory

    fun setLastFocusedKey(key: String?) {
        if (lastFocusedKeyMemory == key) return
        lastFocusedKeyMemory = key
        _state.update { now -> now.copy(lastFocusedKey = key) }
    }
    
    fun setRowScrollPosition(rowKey: String, position: Pair<Int, Int>) {
        if (rowScrollPositionsMemory[rowKey] == position) return
        rowScrollPositionsMemory[rowKey] = position
    }
    
    fun setVerticalScrollPosition(position: Pair<Int, Int>, hasHistory: Boolean = hadHistoryWhenPositionSaved) {
        if (verticalScrollPositionMemory == position && hadHistoryWhenPositionSaved == hasHistory) return
        verticalScrollPositionMemory = position
        hadHistoryWhenPositionSaved = hasHistory
    }

    fun needsHistoryScrollAdjustment(hasHistory: Boolean): Boolean {
        return hasHistory && !hadHistoryWhenPositionSaved && isRestoringPosition
    }

    // Track which rows are currently loading more items to prevent duplicate fetches
    private val loadingMoreRows = mutableSetOf<String>()
    /** When a row's next page last brought nothing (elapsed realtime). */
    private val rowEndAt = mutableMapOf<String, Long>()
    private val metadataFallbackCache = mutableMapOf<String, MetadataFallback>()
    private val metadataFailedAt = mutableMapOf<String, Long>()
    private val metadataRequestsInFlight = mutableSetOf<String>()
    private val hubInitialLoadCount = 100
    private val initialDashboardBatchSize = 6
    private val initialDashboardTimeoutMs = 2_500L

    // UI batching: per-row pending buffers and dedup tracking
    companion object {
        private const val ROW_BATCH_SIZE = 50
        /** A title's art that could not be fetched is asked for again after this. */
        private const val ASK_AGAIN_MS = 60_000L
        /** A row whose next page brought nothing is asked again after this. */
        private const val ROW_END_MS = 15_000L
        /** A title with no trailer, or whose seasons did not come, is looked up again after this. */
        private const val LOOK_AGAIN_MS = 15 * 60_000L
        /** Rows older than this are fetched anew when the app comes back after a while away. */
        private const val ROWS_FRESH_MS = 3 * 60 * 60_000L
        /** Old rows that could not be fetched anew are asked for again at a return this much later. */
        private const val RENEW_AGAIN_MS = 10 * 60_000L
        /** With the old rows still on the screen, the new ones get longer to come. */
        private const val RENEW_TIMEOUT_MS = 10_000L
        /** Rows that didn't come are asked for again after this, then after twice as long each time. */
        private const val LATE_FIRST_MS = 3_000L
        private const val LATE_TRIES = 6
        /** Without a network, how often it is looked for at the most. */
        private const val LATE_OFFLINE_MS = 15_000L
    }
    private val pendingRowItems = mutableMapOf<String, MutableList<MetaItem>>()
    private val allFetchedRowIds = mutableMapOf<String, MutableSet<String>>()

    private data class MetadataFallback(
        val poster: String?,
        val background: String?,
        val logo: String?,
        val description: String?,
        val releaseInfo: String?,
        val imdbRating: String?,
        val runtime: String?,
        val genres: List<String>?
    )

    /**
     * Loads the next page of items for a specific catalog row.
     * Called when the user scrolls near the end of the row's current items.
     * Uses UI batching: reveals ROW_BATCH_SIZE items at a time from a pending buffer,
     * only fetching from the API when the buffer is empty.
     */
    fun loadMoreItems(configId: String) {
        if (configId in loadingMoreRows) return // Already loading
        // (its end reached a moment ago, or its add-on didn't answer: not asked at every step right)
        val now = android.os.SystemClock.elapsedRealtime()
        rowEndAt[configId]?.let { if (now - it < ROW_END_MS) return }

        // Find the row in the current state
        val currentRows = _state.value.rows
        val row = currentRows.find { it.configId == configId } ?: return
        if (row.catalogUrl.isEmpty() || !row.supportsSkip) return

        // First: reveal items from the pending buffer (no API call needed)
        val pending = pendingRowItems[configId]
        if (pending != null && pending.isNotEmpty()) {
            val batch = pending.take(ROW_BATCH_SIZE)
            pendingRowItems[configId] = pending.drop(ROW_BATCH_SIZE).toMutableList()
            appendItemsToRow(configId, batch)
            return
        }

        // Pending buffer empty — fetch next page from API
        loadingMoreRows.add(configId)

        viewModelScope.launch {
            try {
                // Initialize dedup set from current row items if not yet tracked
                val fetchedIds = allFetchedRowIds.getOrPut(configId) {
                    row.items.map { "${it.type}:${it.id}" }.toMutableSet()
                }

                // Skip = total fetched count for this row
                val nextSkip = fetchedIds.size
                val newItems = if (NeonTokyoStarterPack.parseCombo(configId) != null) {
                    repository.fetchNextComboPage(configId)
                } else {
                    repository.fetchNextCatalogPage(row.catalogUrl, nextSkip)
                }

                // Deduplicate against all previously fetched items
                val newUniqueItems = newItems.filter { item ->
                    fetchedIds.add("${item.type}:${item.id}")
                }

                if (newUniqueItems.isNotEmpty()) {
                    // Show first batch immediately, buffer the rest
                    val batch = newUniqueItems.take(ROW_BATCH_SIZE)
                    if (newUniqueItems.size > ROW_BATCH_SIZE) {
                        pendingRowItems.getOrPut(configId) { mutableListOf() }
                            .addAll(newUniqueItems.drop(ROW_BATCH_SIZE))
                    }
                    appendItemsToRow(configId, batch)
                    rowEndAt.remove(configId)
                } else rowEndAt[configId] = android.os.SystemClock.elapsedRealtime()
            } catch (_: Exception) {
                // Silently fail - user can try scrolling again
            } finally {
                loadingMoreRows.remove(configId)
            }
        }
    }

    private fun appendItemsToRow(configId: String, newItems: List<MetaItem>) {
        _state.update { current ->
            val updatedRows = current.rows.map { r ->
                if (r.configId == configId) r.copy(items = r.items + newItems)
                else r
            }

            val updatedMixed = current.mixedRows.map { item ->
                if (item is CategoryRow && item.id == configId) {
                    val updatedRow = updatedRows.find { it.configId == configId }
                    if (updatedRow != null) CategoryRow.fromHomeRow(updatedRow) else item
                } else item
            }

            current.copy(
                rows = updatedRows,
                mixedRows = updatedMixed
            )
        }
    }

    /**
     * Invalidates the cached screen data, forcing a reload on next loadScreen() call.
     * Call this after making changes in the Dashboard Editor.
     */
    fun invalidate() {
        pendingRowItems.clear()
        allFetchedRowIds.clear()
        coming = null
        _state.update { now -> now.copy(
            loadedScreen = null,
            loadedProfileId = null
        ) }
    }
    
    /**
     * Prefetch first visible images from loaded rows.
     * Called after data loads to ensure images are in cache before scroll starts.
     */
    private fun prefetchFirstVisibleImages(rows: List<HomeRow>) {
        // Prefetch first 10 images from first 3 rows (most likely to be visible on screen)
        val imagesToPrefetch = rows
            .take(3)
            .flatMap { row -> row.items.take(10) }
            .mapNotNull { it.poster }
        
        imagesToPrefetch.forEach { url ->
            ImagePrefetcher.prefetch(context, url)
        }
    }

    /**
     * Prefetch a small set of likely-visible metadata so cinematic/hero surfaces render smoothly.
     * Keep this intentionally tiny to avoid unnecessary metadata requests.
     */
    private fun prefetchLikelyVisibleMetadata(rows: List<HomeRow>, heroRow: HomeRow?) {
        val candidates = buildList {
            addAll(heroRow?.items?.take(4) ?: emptyList())
            addAll(rows.getOrNull(0)?.items?.take(3) ?: emptyList())
            addAll(rows.getOrNull(1)?.items?.take(2) ?: emptyList())
        }
            .distinctBy { "${it.type}:${it.id}" }
            .take(6)

        candidates.forEach { ensureMetadataFallback(it) }
    }

    private fun needsMetadataFallback(item: MetaItem): Boolean {
        return item.poster.isNullOrBlank() ||
            item.background.isNullOrBlank() ||
            item.logo.isNullOrBlank() ||
            item.description.isNullOrBlank() ||
            item.releaseInfo.isNullOrBlank() ||
            item.imdbRating.isNullOrBlank() ||
            item.runtime.isNullOrBlank() ||
            item.genres.isNullOrEmpty()
    }

    fun ensureMetadataFallback(item: MetaItem?) {
        if (item == null || !needsMetadataFallback(item)) return
        val key = "${item.type}:${item.id}"

        metadataFallbackCache[key]?.let { cached ->
            applyMetadataFallbackToState(type = item.type, id = item.id, fallback = cached, sourceItem = item)
            return
        }

        metadataFailedAt[key]?.let { if (android.os.SystemClock.elapsedRealtime() - it < ASK_AGAIN_MS) return }
        if (!metadataRequestsInFlight.add(key)) return

        viewModelScope.launch {
            try {
                // (the OS: asked for as its page asks, so the page finds it: TitleAhead)
                val meta = repository.resolveMetaDetails(item.type, item.id, if (com.lumera.app.os.NeonOs.active) item.addonBaseUrl else null)
                    ?: throw Exception("No meta found")
                val fallback = MetadataFallback(
                    poster = meta.poster,
                    background = meta.background,
                    logo = meta.logo,
                    description = meta.description,
                    releaseInfo = meta.releaseInfo,
                    imdbRating = meta.imdbRating,
                    runtime = meta.runtime,
                    genres = meta.genres
                )
                metadataFallbackCache[key] = fallback
                applyMetadataFallbackToState(type = item.type, id = item.id, fallback = fallback, sourceItem = item)

                // Persist resolved images to watch history + series next-up DB
                launch(Dispatchers.IO) {
                    // For series, the history stores episode-level IDs (e.g. tt123:1:3)
                    // but the MetaItem uses the canonical series ID (tt123).
                    // Look up both the exact ID and all episode entries by prefix.
                    val historyItems = if (item.type == "series") {
                        dao.getHistoryItemsByPrefix(item.id)
                    } else {
                        listOfNotNull(dao.getHistoryItem(item.id))
                    }
                    for (historyItem in historyItems) {
                        val needsPoster = historyItem.poster.isNullOrBlank() && !fallback.poster.isNullOrBlank()
                        val needsBackground = historyItem.background.isNullOrBlank() && !fallback.background.isNullOrBlank()
                        val needsLogo = historyItem.logo.isNullOrBlank() && !fallback.logo.isNullOrBlank()
                        if (needsPoster || needsBackground || needsLogo) {
                            dao.updateHistoryImages(
                                id = historyItem.id,
                                poster = if (needsPoster) fallback.poster else historyItem.poster,
                                background = if (needsBackground) fallback.background else historyItem.background,
                                logo = if (needsLogo) fallback.logo else historyItem.logo
                            )
                        }
                    }
                    // Also update series next-up poster if missing
                    if (!fallback.poster.isNullOrBlank()) {
                        val nextUp = dao.getSeriesNextUp(item.id)
                        if (nextUp != null && nextUp.poster.isNullOrBlank()) {
                            dao.upsertSeriesNextUp(nextUp.copy(poster = fallback.poster))
                        }
                    }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                // (asked again after a while: one moment without the network left the title without
                // its art for as long as the app stood behind Home, which is days)
                metadataFailedAt[key] = android.os.SystemClock.elapsedRealtime()
            } finally {
                metadataRequestsInFlight.remove(key)
            }
        }
    }

    private fun applyFallbackToMeta(meta: MetaItem, fallback: MetadataFallback): MetaItem {
        val patchedPoster = if (meta.poster.isNullOrBlank()) fallback.poster else meta.poster
        val patchedBackground = if (meta.background.isNullOrBlank()) fallback.background else meta.background
        val patchedLogo = if (meta.logo.isNullOrBlank()) fallback.logo else meta.logo
        val patchedDescription = if (meta.description.isNullOrBlank()) fallback.description else meta.description
        val patchedReleaseInfo = if (meta.releaseInfo.isNullOrBlank()) fallback.releaseInfo else meta.releaseInfo
        val patchedImdbRating = if (meta.imdbRating.isNullOrBlank()) fallback.imdbRating else meta.imdbRating
        val patchedRuntime = if (meta.runtime.isNullOrBlank()) fallback.runtime else meta.runtime
        val patchedGenres = if (meta.genres.isNullOrEmpty()) fallback.genres else meta.genres

        return meta.copy(
            poster = patchedPoster,
            background = patchedBackground,
            logo = patchedLogo,
            description = patchedDescription,
            releaseInfo = patchedReleaseInfo,
            imdbRating = patchedImdbRating,
            runtime = patchedRuntime,
            genres = patchedGenres
        )
    }

    private fun patchMetaListWithFallback(
        items: List<MetaItem>,
        type: String,
        id: String,
        fallback: MetadataFallback
    ): Pair<List<MetaItem>, Boolean> {
        var changed = false
        val patched = items.map { meta ->
            if (meta.type == type && meta.id == id) {
                val merged = applyFallbackToMeta(meta, fallback)
                if (merged != meta) changed = true
                merged
            } else {
                meta
            }
        }
        return patched to changed
    }

    private fun applyMetadataFallbackToState(type: String, id: String, fallback: MetadataFallback, sourceItem: MetaItem? = null) {
        _state.update { current ->
            var stateChanged = false

            val updatedRows = current.rows.map { row ->
                val (patchedItems, changed) = patchMetaListWithFallback(row.items, type, id, fallback)
                if (changed) {
                    stateChanged = true
                    row.copy(items = patchedItems)
                } else {
                    row
                }
            }

            val updatedMixedRows = current.mixedRows.map { rowItem ->
                if (rowItem is CategoryRow) {
                    val (patchedItems, changed) = patchMetaListWithFallback(rowItem.items, type, id, fallback)
                    if (changed) {
                        stateChanged = true
                        rowItem.copy(items = patchedItems)
                    } else {
                        rowItem
                    }
                } else {
                    rowItem
                }
            }

            val updatedHeroRow = current.heroRow?.let { hero ->
                val (patchedItems, changed) = patchMetaListWithFallback(hero.items, type, id, fallback)
                if (changed) {
                    stateChanged = true
                    hero.copy(items = patchedItems)
                } else {
                    hero
                }
            }

            val enrichedKey = "$type:$id"
            val updatedEnrichedMeta = if (sourceItem != null && !current.enrichedMeta.containsKey(enrichedKey)) {
                val enriched = applyFallbackToMeta(sourceItem, fallback)
                if (enriched != sourceItem) {
                    stateChanged = true
                    current.enrichedMeta + (enrichedKey to enriched)
                } else current.enrichedMeta
            } else current.enrichedMeta

            if (!stateChanged) return@update current

            current.copy(
                rows = updatedRows,
                mixedRows = updatedMixedRows,
                heroRow = updatedHeroRow,
                enrichedMeta = updatedEnrichedMeta
            )
        }
    }

    // (added to on main, taken from by each lookup's own IO thread)
    private val tmdbEnrichmentInFlight: MutableSet<String> = java.util.concurrent.ConcurrentHashMap.newKeySet()
    private var tmdbProfileCache: com.lumera.app.data.model.ProfileEntity? = null

    /**
     * Enriches a single item with TMDB metadata. Called for every item as it becomes visible,
     * piggybacking on the existing ensureMetadataFallback flow.
     */
    fun ensureTmdbEnrichment(item: MetaItem?) {
        if (item == null) return
        val profile = tmdbProfileCache ?: return
        if (!profile.tmdbEnabled) return

        val key = "tmdb:${item.type}:${item.id}"
        if (!tmdbEnrichmentInFlight.add(key)) return

        val language = profile.tmdbLanguage.ifBlank { null } ?: "en"

        viewModelScope.launch(Dispatchers.IO) {
            try {
                val mediaType = tmdbService.normalizeMediaType(item.type)
                val tmdbId = tmdbService.ensureTmdbId(item.id, mediaType)
                if (tmdbId == null) {
                    // Can't resolve (e.g. Kitsu IDs) — mark as done so UI doesn't stay hidden
                    markTmdbEnriched(item.type, item.id)
                    return@launch
                }
                val enrichment = tmdbMetadataService.fetchEnrichment(tmdbId, mediaType, language)
                if (enrichment == null) {
                    markTmdbEnriched(item.type, item.id)
                    return@launch
                }

                val fallback = MetadataFallback(
                    poster = null, // Keep addon poster
                    background = enrichment.backdrop,
                    logo = enrichment.logo,
                    description = enrichment.description,
                    releaseInfo = enrichment.releaseInfo,
                    // (TMDB's score is not IMDb's: in the OS it never wears that badge)
                    imdbRating = if (com.lumera.app.os.NeonOs.active) null else enrichment.rating?.let { String.format(java.util.Locale.US, "%.1f", it) },
                    runtime = enrichment.runtimeMinutes?.let { "${it}m" },
                    genres = enrichment.genres.ifEmpty { null }
                )

                applyTmdbEnrichmentToState(item.type, item.id, fallback, item)
            } catch (e: Exception) {
                Log.w("HomeViewModel", "TMDB enrichment failed for ${item.id}: ${e.message}")
                markTmdbEnriched(item.type, item.id)
            } finally {
                tmdbEnrichmentInFlight.remove(key)
            }
        }
    }

    // Neon Tokyo OS on the box: the hero's trailer per title ("type:id" to its YouTube key), for
    // Home's motion hero (critic film round 21: the Apple TV app's and Netflix's Home heroes move)
    private val heroTrailerKeys = java.util.concurrent.ConcurrentHashMap<String, String>()
    private val heroTrailerAsked = java.util.concurrent.ConcurrentHashMap<String, Long>()
    private val _heroTrailer = MutableStateFlow<Pair<String, String>?>(null)
    val heroTrailer: StateFlow<Pair<String, String>?> = _heroTrailer

    /**
     * Whether [id] is asked for now: not when it was within the last [LOOK_AGAIN_MS]. (Asked once
     * and never again, a title looked up while the network was away had no trailer for days.)
     */
    private fun askNow(asked: java.util.concurrent.ConcurrentHashMap<String, Long>, id: String): Boolean {
        val now = android.os.SystemClock.elapsedRealtime()
        val before = asked[id]
        if (before != null && now - before < LOOK_AGAIN_MS) return false
        asked[id] = now
        return true
    }

    fun requestHeroTrailer(item: MetaItem?) {
        if (!com.lumera.app.BuildConfig.NEON_OS || item == null) return
        val id = "${item.type}:${item.id}"
        heroTrailerKeys[id]?.let { _heroTrailer.value = id to it; return }
        if (!askNow(heroTrailerAsked, id)) return
        val language = tmdbProfileCache?.tmdbLanguage?.ifBlank { null } ?: "en"
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val mediaType = tmdbService.normalizeMediaType(item.type)
                val tmdbId = tmdbService.ensureTmdbId(item.id, mediaType) ?: return@launch
                val key = tmdbMetadataService.fetchBestTrailerKey(tmdbId, mediaType, language)?.key?.takeIf { it.isNotBlank() } ?: return@launch
                heroTrailerKeys[id] = key
                _heroTrailer.value = id to key
            }.onFailure { Log.w("HomeViewModel", "hero trailer for ${item.id}: ${it.message}") }
        }
    }

    // Neon Tokyo OS: a series' seasons for Home's facts line, for a catalog's series that comes
    // without its episodes ("Series · Drama · 2026" said nothing of its size, critic film round 22)
    private val osSeasonsAsked = java.util.concurrent.ConcurrentHashMap<String, Long>()

    // (and a title's age rating, the box the title page shows: the hero left it out, critic film
    // round 24; TMDB's enrichment is cached, so the page asks no second time)
    fun ensureOsSeasons(item: MetaItem?) {
        if (!com.lumera.app.os.NeonOs.active || item == null || (item.type != "series" && item.type != "movie")) return
        val needSeasons = item.type == "series" && item.videos.isNullOrEmpty() && !OsHomeSeasons.known.containsKey(item.id)
        if (!needSeasons && OsHomeSeasons.ages.containsKey(item.id)) return
        if (!askNow(osSeasonsAsked, item.id)) return
        val language = tmdbProfileCache?.tmdbLanguage?.ifBlank { null } ?: "en"
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val mediaType = tmdbService.normalizeMediaType(item.type)
                val tmdbId = tmdbService.ensureTmdbId(item.id, mediaType) ?: return@launch
                val enrichment = tmdbMetadataService.fetchEnrichment(tmdbId, mediaType, language) ?: return@launch
                kotlinx.coroutines.withContext(Dispatchers.Main) {
                    if (needSeasons) enrichment.seasons?.let { OsHomeSeasons.known[item.id] = it }
                    OsHomeSeasons.ages[item.id] = enrichment.ageRating?.trim().orEmpty()
                }
            }.onFailure { Log.w("HomeViewModel", "seasons for ${item.id}: ${it.message}") }
        }
    }

    private fun markTmdbEnriched(type: String, id: String) {
        _state.update { it.copy(tmdbEnrichedIds = it.tmdbEnrichedIds + "$type:$id") }
    }

    /**
     * Applies TMDB enrichment to state — overwrites fields (unlike addon fallback which only fills blanks).
     * This ensures localized content from TMDB takes priority.
     */
    private fun applyTmdbEnrichmentToState(type: String, id: String, fallback: MetadataFallback, sourceItem: MetaItem) {
        _state.update { current ->
            var rowsChanged = false

            fun overwriteMeta(meta: MetaItem): MetaItem {
                if (meta.type != type || meta.id != id) return meta
                val updated = meta.copy(
                    background = fallback.background ?: meta.background,
                    logo = fallback.logo ?: meta.logo,
                    description = fallback.description ?: meta.description,
                    releaseInfo = fallback.releaseInfo ?: meta.releaseInfo,
                    imdbRating = fallback.imdbRating ?: meta.imdbRating,
                    runtime = fallback.runtime ?: meta.runtime,
                    genres = fallback.genres ?: meta.genres
                )
                return if (updated != meta) updated.also { rowsChanged = true } else meta
            }

            // (null where no title of the list changed: that row stays the very row it was. One title
            // found used to copy every row after its own too, and all of them composed again)
            fun patchedOrNull(items: List<MetaItem>): List<MetaItem>? {
                if (items.none { it.id == id && it.type == type }) return null
                val patched = items.map { overwriteMeta(it) }
                return patched.takeIf { it.indices.any { i -> it[i] !== items[i] } }
            }

            val updatedRows = current.rows.map { row ->
                patchedOrNull(row.items)?.let { row.copy(items = it) } ?: row
            }

            val updatedMixedRows = current.mixedRows.map { rowItem ->
                if (rowItem is CategoryRow) patchedOrNull(rowItem.items)?.let { rowItem.copy(items = it) } ?: rowItem
                else rowItem
            }

            val updatedHeroRow = current.heroRow?.let { hero ->
                patchedOrNull(hero.items)?.let { hero.copy(items = it) } ?: hero
            }

            // Always store enriched preview in enrichedMeta so continue watching
            // items (which aren't in category rows) can pick up TMDB metadata.
            val enrichedKey = "$type:$id"
            val base = current.enrichedMeta[enrichedKey] ?: sourceItem
            val enriched = base.copy(
                background = fallback.background ?: base.background,
                logo = fallback.logo ?: base.logo,
                description = fallback.description ?: base.description,
                releaseInfo = fallback.releaseInfo ?: base.releaseInfo,
                imdbRating = fallback.imdbRating ?: base.imdbRating,
                runtime = fallback.runtime ?: base.runtime,
                genres = fallback.genres ?: base.genres
            )
            val updatedEnrichedMeta = if (enriched != base || !current.enrichedMeta.containsKey(enrichedKey)) {
                current.enrichedMeta + (enrichedKey to enriched)
            } else current.enrichedMeta

            current.copy(
                rows = if (rowsChanged) updatedRows else current.rows,
                mixedRows = if (rowsChanged) updatedMixedRows else current.mixedRows,
                heroRow = if (rowsChanged) updatedHeroRow else current.heroRow,
                enrichedMeta = updatedEnrichedMeta,
                tmdbEnrichedIds = current.tmdbEnrichedIds + "$type:$id"
            )
        }
    }

    /** When the profile last watched anything, finished ones too (the smart rows are as old as this). */
    private var lastWatchedAt = 0L

    /** When the rows on the screen were asked for (elapsed realtime). */
    private var rowsAt = 0L
    /** When rows grown old were last asked for anew without all of them coming. */
    private var renewFailedAt = 0L

    /**
     * The app came back from a while behind Home or asleep, and its rows are hours old: the box
     * keeps the app for days, and its catalogs were those of the day it was first opened. Only
     * then, so a long film watched here still comes back to its row; and only with the internet
     * there (a box just woken may still be finding it): old rows are better than none.
     */
    private fun rowsOld(): Boolean =
        com.lumera.app.ui.AppAway.backAt > rowsAt && android.os.SystemClock.elapsedRealtime() - rowsAt > ROWS_FRESH_MS &&
            (renewFailedAt == 0L || android.os.SystemClock.elapsedRealtime() - renewFailedAt > RENEW_AGAIN_MS) && com.lumera.app.data.Online.answered(context)

    /**
     * The app is back after a while away, on a page of rows: [loadScreen] looks at their age and at
     * tonight's episodes. The page itself is not made again (it was, at every such return, however
     * fresh its rows, with the focus back at its top).
     */
    fun cameBack(screenName: String, currentProfile: com.lumera.app.data.model.ProfileEntity?) {
        val now = _state.value
        if (now.loadedScreen == screenName && now.loadedProfileId == currentProfile?.id && now.rows.isNotEmpty()) loadScreen(screenName, currentProfile, returned = true)
    }

    /**
     * The rows whose catalogs didn't answer in time are asked for again and slot in where they
     * belong. The first ones get two seconds and a half, so the page opens quickly, and a box just
     * switched on may have no network yet: such rows were missing until another tab was opened.
     * Runs within the page's own loading, so another tab or profile ends it.
     */
    private suspend fun bringLateRows(screenName: String, profileId: Int?, append: (List<HomeRow>) -> Unit) {
        var wait = LATE_FIRST_MS
        var asked = 0
        var away = !connected()
        while (asked < LATE_TRIES) {
            kotlinx.coroutines.delay(wait)
            if (!connected()) {
                away = true
                wait = (wait * 2).coerceAtMost(LATE_OFFLINE_MS)
                continue
            }
            if (away) {
                away = false
                asked = 0
                wait = LATE_FIRST_MS
                // (the rows made from what the profile watches were made without the network too)
                if (screenName == "home" && profileId != null) refreshSmartRows(profileId)
            } else wait *= 2
            val missing = repository.dashboardRowIds(screenName) - _state.value.rows.filterNot { it.configId in hubFetched }.mapTo(HashSet()) { it.configId }
            if (missing.isEmpty()) return
            asked++
            val late = repository.getDashboardRows(screen = screenName, only = missing)
            Log.i("HomeRows", "$screenName: ${late.size} of ${missing.size} rows came late (try $asked)")
            append(late)
        }
    }

    private fun connected(): Boolean = com.lumera.app.data.Online.connected(context)

    fun loadScreen(screenName: String, currentProfile: com.lumera.app.data.model.ProfileEntity?, returned: Boolean = false) {
        val currentProfileId = currentProfile?.id
        // ... (existing code)
        // Skip reload if this screen is already loaded with data
        val old = rowsOld()
        if (
            _state.value.loadedScreen == screenName &&
            _state.value.loadedProfileId == currentProfileId &&
            _state.value.rows.isNotEmpty() &&
            !old &&
            (screenName != "home" || loadedSmartVersion == smartHome.version.value)
        ) {
            if (!returned) isRestoringPosition = true
            // Tonight's episodes move on with the clock: rebuild stale smart rows quietly
            if (screenName == "home" && currentProfileId != null && smartHome.cached(currentProfileId, lastWatchedAt) == null) {
                refreshSmartRows(currentProfileId)
            }
            return
        }
        // Neon Tokyo OS: this very page is on its way already (its tab had the focus in the menu,
        // or OK came while it did): that fetch goes on instead of starting over
        val asked = screenName to currentProfileId
        if (com.lumera.app.os.NeonOs.active && coming == asked && loadJob?.isActive == true) return

        loadJob?.cancel()
        smartJob?.cancel()
        coming = asked
        // Rows of this very page, grown old: they stay until the new ones are here (with its add-ons
        // out of reach the page stood empty, where it had yesterday's rows)
        val shown = _state.value
        val renew = old && shown.loadedScreen == screenName && shown.loadedProfileId == currentProfileId && shown.rows.isNotEmpty() &&
            (screenName != "home" || loadedSmartVersion == smartHome.version.value)
        val keptSmart = smartRows
        val renewFrom = lastFocusedKeyMemory
        if (!renew) {
            rowsAt = android.os.SystemClock.elapsedRealtime()
            baseMixedRows = emptyList()
        }
        val smartProfileId: Int? = if (screenName == "home") currentProfileId else null
        loadedSmartVersion = smartHome.version.value
        val cachedSmart = smartProfileId?.let { smartHome.cached(it) }
        smartRows = cachedSmart ?: SmartRows()
        loadJob = viewModelScope.launch {
            // Smart rows build alongside the profile's own rows; fresh ones from earlier show at once
            val smartDeferred = if (smartProfileId != null && cachedSmart == null) {
                async { runCatching { smartHome.build(smartProfileId) }.getOrNull() }
            } else null
            // Clear 'rows' immediately so the UI doesn't show "Ghost Data" from the previous tab
            fun clear() {
                pendingRowItems.clear()
                allFetchedRowIds.clear()
                rowEndAt.clear()
                hubFetched.clear()
                _state.update { now -> now.copy(
                    isLoading = true,
                    mixedRows = emptyList(),
                    rows = emptyList(),
                    hubRows = emptyList(),
                    lastFocusedKey = null,  // Reset focus when loading new screen
                    rowScrollPositions = emptyMap(),  // Reset scroll positions for new screen
                    verticalScrollPosition = Pair(0, 0),  // Reset vertical scroll for new screen
                    loadedProfileId = null,
                    enrichedMeta = emptyMap(),
                    tmdbEnrichedIds = emptySet(),
                    tmdbEnabled = currentProfile?.tmdbEnabled == true
                ) }
                tmdbEnrichmentInFlight.clear()
                lastFocusedKeyMemory = null
                rowScrollPositionsMemory.clear()
                verticalScrollPositionMemory = Pair(0, 0)
                hadHistoryWhenPositionSaved = false
                isRestoringPosition = false
            }
            if (!renew) clear()

            // Load History + Series Next Up only for Home
            if (screenName == "home") {
                launch {
                    dao.getUnfinishedHistory().distinctUntilChanged().collect { history ->
                        _state.update { it.copy(history = history) }
                    }
                }
                launch { dao.getLastWatchedAt().collect { lastWatchedAt = it ?: 0L } }
                launch {
                    dao.getActiveSeriesNextUp().distinctUntilChanged().collect { nextUp ->
                        _state.update { it.copy(seriesNextUp = nextUp) }
                    }
                }
            } else {
                lastWatchedAt = 0L
                _state.update { now -> now.copy(history = emptyList(), seriesNextUp = emptyList()) }
            }

            // Load watched IDs for all tabs (watched indicator on posters)
            launch {
                // Extract canonical series ID from episode IDs (tt123:1:3 → tt123). Off main: the whole
                // history comes again with every place saved, each ten seconds of a film
                dao.getWatchedIds().distinctUntilChanged().map { ids ->
                    ids.mapTo(HashSet<String>()) { id ->
                        val parts = id.split(":")
                        if (parts.size >= 3) parts.first() else id
                    }
                }.distinctUntilChanged().flowOn(Dispatchers.Default).collect { canonicalIds ->
                    _state.update { it.copy(watchedIds = canonicalIds) }
                }
            }

            try {
                // Stage 1: Load only a small first batch so the screen opens quickly.
                val initialRowsDeferred = async {
                    repository.getDashboardRows(
                        screen = screenName,
                        skipConfigs = 0,
                        maxConfigs = initialDashboardBatchSize,
                        catalogTimeoutMs = if (renew) RENEW_TIMEOUT_MS else initialDashboardTimeoutMs
                    )
                }
                val hubRowsDeferred = async { repository.getHubRows(screenName) }

                val initialRows = initialRowsDeferred.await()
                val hubRows = hubRowsDeferred.await()

                if (renew) {
                    // (half of them gone: the page stays as it is)
                    if (initialRows.size * 2 <= minOf(shown.rows.size, initialDashboardBatchSize)) {
                        Log.i("HomeRows", "$screenName: the old rows stay (${initialRows.size} new came)")
                        renewFailedAt = android.os.SystemClock.elapsedRealtime()
                        coming = null
                        val smart = smartDeferred?.await()
                        if (smart != null) applySmartRows(currentProfileId, smart) else if (cachedSmart == null) smartRows = keptSmart
                        return@launch
                    }
                }

                // Fetch HERO row separately (even if hidden in dashboard).
                val tabEnum = DashboardTab.fromString(screenName)
                val heroConfig = currentProfile?.heroFor(tabEnum)
                val heroRow = if (heroConfig?.categoryId != null) {
                    initialRows.find { it.configId == heroConfig.categoryId }
                        ?: repository.getCategoryRowPreview(
                            configId = heroConfig.categoryId,
                            maxItems = heroConfig.posterCount,
                            timeoutMs = initialDashboardTimeoutMs
                        )
                } else null

                // Prefetch first visible images BEFORE updating state.
                prefetchFirstVisibleImages(initialRows)

                // Give the smart rows a moment so the page doesn't shift right after it opens
                if (smartDeferred != null) {
                    kotlinx.coroutines.withTimeoutOrNull(1_200) { smartDeferred.await() }?.let { smartRows = it }
                }

                if (renew) {
                    // (the viewer is among the old rows by now: they stay until the next return)
                    if (lastFocusedKeyMemory != renewFrom) {
                        Log.i("HomeRows", "$screenName: the old rows stay, somebody is choosing among them")
                        renewFailedAt = android.os.SystemClock.elapsedRealtime()
                        coming = null
                        smartDeferred?.await()?.let { smartRows = it }
                        applySmartRows(currentProfileId, smartRows.takeUnless { it.isEmpty } ?: keptSmart)
                        return@launch
                    }
                    Log.i("HomeRows", "$screenName: new rows in the old ones' place")
                    renewFailedAt = 0L
                    rowsAt = android.os.SystemClock.elapsedRealtime()
                    clear()
                    // (a few frames with nothing: the page lets its focus go and takes it anew)
                    kotlinx.coroutines.delay(48)
                }

                val initialMixedList = (hubRows + initialRows.map { CategoryRow.fromHomeRow(it) })
                    .sortedBy { it.order }
                baseMixedRows = initialMixedList

                // Cache profile for TMDB enrichment (called per-item as they become visible)
                tmdbProfileCache = currentProfile

                _state.update {
                    it.copy(
                        mixedRows = withSmart(initialMixedList),
                        rows = initialRows,
                        hubRows = hubRows,
                        heroRow = heroRow,
                        isLoading = false,
                        loadedScreen = screenName,
                        loadedProfileId = currentProfileId,
                        tmdbEnabled = currentProfile?.tmdbEnabled == true
                    )
                }
                coming = null

                // Start a tiny metadata warmup pass for items likely to render first.
                prefetchLikelyVisibleMetadata(rows = initialRows, heroRow = heroRow)

                // Smart rows that took longer than the moment above slot in when they arrive
                if (smartDeferred != null && !smartDeferred.isCompleted) {
                    smartJob = launch {
                        smartDeferred.await()?.let { applySmartRows(currentProfileId, it) }
                    }
                }

                // Stage 2: Load remaining categories in the background and append.
                fun append(more: List<HomeRow>) {
                    if (more.isEmpty()) return
                    more.forEach { hubFetched -= it.configId }
                    _state.update { currentState ->
                        if (currentState.loadedScreen != screenName || currentState.loadedProfileId != currentProfileId) {
                            return@update currentState
                        }

                        val allRows = (currentState.rows + more)
                            .distinctBy { it.configId }
                            .sortedBy { it.order }

                        val resolvedHeroRow = when {
                            currentState.heroRow != null -> currentState.heroRow
                            heroConfig?.categoryId != null -> allRows.find { it.configId == heroConfig.categoryId }
                            else -> null
                        }

                        val mixedList = (hubRows + allRows.filterNot { it.configId in hubFetched }.map { CategoryRow.fromHomeRow(it) })
                            .sortedBy { it.order }
                        baseMixedRows = mixedList

                        // (what the shown rows picked up since is kept: more pages, filled-in posters)
                        val shown = currentState.mixedRows.filterNot { it.id.startsWith(SmartHome.ROW_PREFIX) }.associateBy { it.id }
                        currentState.copy(
                            mixedRows = keepToFocus(currentState.mixedRows, withSmart(mixedList.map { shown[it.id] ?: it }), lastFocusedKeyMemory),
                            rows = allRows,
                            heroRow = resolvedHeroRow
                        )
                    }
                }
                launch {
                    append(repository.getDashboardRows(screen = screenName, skipConfigs = initialDashboardBatchSize))
                    bringLateRows(screenName, currentProfileId, ::append)
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                // (another tab or profile is loading by now: its "loading" is not this one's to end)
                throw e
            } catch (e: Exception) {
                if (renew) { renewFailedAt = android.os.SystemClock.elapsedRealtime(); smartRows = keptSmart }
                coming = null
                _state.update { it.copy(isLoading = false) }
            }
        }
    }

    /**
     * Opens a hub item, fetching the category content if it's not already loaded.
     */
    fun openHub(
        hubItem: com.lumera.app.domain.HubItem,
        onResult: (String, List<MetaItem>) -> Unit
    ) {
        // 1. Try to find in currently loaded rows (Legacy)
        val legacyRow = _state.value.rows.find { it.configId == hubItem.categoryId }
        if (legacyRow != null) {
            onResult(legacyRow.title, legacyRow.items)
            return
        }

        // 2. Try to find in mixed rows (New Architecture)
        val mixedRow = _state.value.mixedRows.find { it.id == hubItem.categoryId } as? CategoryRow
        if (mixedRow != null) {
            onResult(mixedRow.title, mixedRow.items)
            return
        }

        // Neon Tokyo OS: its page opens at the press, empty, and its titles come into it. The press
        // showed nothing until the add-on had answered, up to ten seconds, and a late answer opened
        // the page over whatever was on by then (critic round 25)
        if (com.lumera.app.os.NeonOs.active) {
            onResult(hubItem.title, emptyList())
            bringHub(hubItem.categoryId, hubItem.title)
            return
        }

        // 3. If not found, fetch from repository
        viewModelScope.launch {
            try {
                val fetchedRow = repository.getHubCategory(
                    categoryId = hubItem.categoryId,
                    title = hubItem.title,
                    maxItems = hubInitialLoadCount
                )
                if (fetchedRow != null) {
                    // Cache fetched row so GridView can lazy-load additional pages via loadMoreItems().
                    _state.update { current ->
                        val updatedRows = current.rows
                            .filterNot { it.configId == fetchedRow.configId } + fetchedRow
                        current.copy(rows = updatedRows)
                    }
                    onResult(fetchedRow.title, fetchedRow.items)
                }
            } catch (_: Exception) {
                // Ignore error
            }
        }
    }

    /** Neon Tokyo OS: a service's titles into [HomeState.rows], once; asked for at rest on its card too. */
    fun bringHub(id: String, title: String) {
        if (id.isEmpty() || _state.value.rows.any { it.configId == id } || !hubsComing.add(id)) return
        if (_state.value.hubFailed == id) _state.update { it.copy(hubFailed = null) }
        viewModelScope.launch {
            val row = try {
                repository.getHubCategory(categoryId = id, title = title, maxItems = hubInitialLoadCount)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            } finally {
                hubsComing -= id
            }
            _state.update { now ->
                if (row == null || row.items.isEmpty()) now.copy(hubFailed = id)
                else if (now.rows.any { it.configId == row.configId }) now
                else { hubFetched += row.configId; now.copy(rows = now.rows + row) }
            }
        }
    }

    /** The focus rests on a service's card: its page is read before OK. */
    private val hubRest = com.lumera.app.os.OsRested(viewModelScope, 400L)
    fun hubAhead(item: com.lumera.app.domain.HubItem?) {
        if (!com.lumera.app.os.NeonOs.active) return
        hubRest.on(item?.categoryId) { item?.let { bringHub(it.categoryId, it.title) } }
    }
}

/** Neon Tokyo OS: series' season counts from TMDB, by id, for Home's facts line. */
internal object OsHomeSeasons {
    val known = androidx.compose.runtime.mutableStateMapOf<String, Int>()

    /** Titles' age ratings by id ("PG-13"; blank when TMDB has none for the title). */
    val ages = androidx.compose.runtime.mutableStateMapOf<String, String>()
}

/**
 * [next], the page with rows that came later slotted in, but with everything down to the row in
 * focus as it is [shown]: a row that belongs higher up goes in right under it. A card's key holds
 * its row's place, so a row put in above it took the card in focus away with its focus.
 */
internal fun keepToFocus(shown: List<HomeRowItem>, next: List<HomeRowItem>, focusKey: String?): List<HomeRowItem> {
    val at = when {
        focusKey == null -> -1
        focusKey.startsWith("hub_") -> shown.indexOfFirst { it is HubGroupRow && focusKey.startsWith("hub_${it.id}_") }
        // ("3_tt123_7": the fourth row; Continue watching is "-1_", the big picture "hero_", both above every row)
        else -> focusKey.substringBefore('_').toIntOrNull() ?: -1
    }
    if (at !in shown.indices) return next
    val fresh = next.associateBy { it.id }
    val head = shown.take(at + 1).mapIndexed { i, row ->
        val new = fresh[row.id] ?: return@mapIndexed row
        // (the row in focus takes its new titles only if the card in focus stays where it is)
        if (i == at && row is CategoryRow && new is CategoryRow) {
            val card = focusKey.orEmpty().substringAfter('_')
            val place = card.substringAfterLast('_').toIntOrNull() ?: -1
            if (new.items.getOrNull(place)?.id != card.substringBeforeLast('_')) return@mapIndexed row
        }
        new
    }
    val there = head.mapTo(HashSet()) { it.id }
    return head + next.filterNot { it.id in there }
}
