package com.lumera.app.data.trakt

import android.util.Log
import com.lumera.app.data.local.AddonDao
import com.lumera.app.data.model.SeriesNextUpEntity
import com.lumera.app.data.model.WatchHistoryEntity
import com.lumera.app.data.model.WatchlistEntity
import com.lumera.app.data.model.trakt.TraktIds
import com.lumera.app.data.model.trakt.TraktPlaybackItem
import com.lumera.app.data.model.trakt.TraktScrobbleEpisode
import com.lumera.app.data.model.trakt.TraktScrobbleMovie
import com.lumera.app.data.model.trakt.TraktScrobbleRequest
import com.lumera.app.data.model.trakt.TraktScrobbleShow
import com.lumera.app.data.model.trakt.TraktSyncEpisode
import com.lumera.app.data.model.trakt.TraktSyncItem
import com.lumera.app.data.model.trakt.TraktSyncRequest
import com.lumera.app.data.model.trakt.TraktSyncSeason
import com.lumera.app.data.model.trakt.TraktWatchlistItem
import com.lumera.app.data.remote.TraktSyncApiService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class TraktSyncManager @Inject constructor(
    private val traktSyncApi: TraktSyncApiService,
    private val traktAuthManager: TraktAuthManager,
    private val scrobbles: TraktScrobbleManager,
    private val dao: AddonDao
) {
    companion object {
        private const val TAG = "TraktSyncManager"
        // Half-seen titles handed to Trakt per run; each is its own request, kept under Trakt's 1 POST/s
        private const val MAX_PAUSED_PUSH = 30
        private const val PAUSED_PUSH_GAP_MS = 1_100L
        private const val PROGRESS_FRESH_MS = 6 * 60 * 60_000L
        // A pause on Trakt this much after the last save here was made somewhere else
        private const val ELSEWHERE_MARGIN_MS = 90_000L
    }

    private val syncMutex = Mutex()
    /** One check at a time: the app coming back to the front asks beside the one that repeats. */
    private val checkMutex = Mutex()

    // Last known activity timestamps from Trakt (Fix #4/#10: volatile for thread safety)
    @Volatile private var lastWatchlistActivity: String? = null
    @Volatile private var lastPlaybackActivity: String? = null
    @Volatile private var lastWatchedActivity: String? = null

    /**
     * When each show's next episode was last asked for, and what had been watched of it then. A
     * request a show: only those watched since are asked for again, the rest every few hours (for
     * episodes that have aired), not all of them for every episode finished.
     */
    private val progressAsked = java.util.concurrent.ConcurrentHashMap<String, Pair<String?, Long>>()

    /** Titles sent to Trakt's watchlist since the start: one it doesn't know is not sent each time. */
    private val listSent = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

    // IDs currently being deleted from Trakt — sync skips these to prevent race conditions (Fix 5)
    // Fix #2: Thread-safe set for concurrent access from sync poll and delete operations
    private val pendingDeletes = java.util.Collections.synchronizedSet(mutableSetOf<String>())

    /**
     * Lightweight check: queries /sync/last_activities and only runs
     * syncs for categories whose timestamps have changed.
     */
    suspend fun checkAndSync(): Boolean = checkMutex.withLock {
        if (traktAuthManager.getAccessToken() == null) return false

        withContext(Dispatchers.IO) {
            try {
                val response = traktSyncApi.getLastActivities()
                if (!response.isSuccessful) {
                    Log.w(TAG, "last_activities failed: ${response.code()}")
                    return@withContext false
                }

                val activities = response.body() ?: return@withContext false

                // What was watched while Trakt was out of reach goes up before anything comes down
                if (scrobbles.unsent) {
                    scrobbles.unsent = false
                    if (!pushLocalHistory()) scrobbles.unsent = true
                }
                var synced = false

                // Check watchlist changes
                val watchlistTimestamp = activities.watchlist?.updatedAt
                if (watchlistTimestamp != null && watchlistTimestamp != lastWatchlistActivity) {
                    Log.d(TAG, "Watchlist activity changed: $lastWatchlistActivity → $watchlistTimestamp")
                    // (kept once it has worked: a sync that failed is tried again at the next check)
                    if (syncWatchlist().isSuccess) lastWatchlistActivity = watchlistTimestamp
                    synced = true
                }

                // Check playback progress changes (continue watching)
                val moviesPaused = activities.movies?.pausedAt
                val episodesPaused = activities.episodes?.pausedAt
                val playbackTimestamp = listOfNotNull(moviesPaused, episodesPaused).maxOrNull()
                if (playbackTimestamp != null && playbackTimestamp != lastPlaybackActivity) {
                    Log.d(TAG, "Playback activity changed: $lastPlaybackActivity → $playbackTimestamp")
                    if (syncPlaybackProgress()) lastPlaybackActivity = playbackTimestamp
                    synced = true
                }

                // Check watched history changes (movies or episodes)
                val moviesWatched = activities.movies?.watchedAt
                val episodesWatched = activities.episodes?.watchedAt
                val watchedTimestamp = listOfNotNull(moviesWatched, episodesWatched).maxOrNull()
                if (watchedTimestamp != null && watchedTimestamp != lastWatchedActivity) {
                    Log.d(TAG, "Watched activity changed: $lastWatchedActivity → $watchedTimestamp")
                    if (syncSeriesNextUp()) lastWatchedActivity = watchedTimestamp
                    synced = true
                }

                synced
            } catch (e: Exception) {
                Log.w(TAG, "Activity check failed", e)
                false
            }
        }
    }

    /**
     * The watchlist here and on Trakt made the same, against what was on Trakt at the last sync
     * ([TraktAuthManager.listSeen]): a title that was on Trakt then and is not now was taken off
     * elsewhere and leaves here too; one that never was has not reached Trakt (added while it was
     * out of reach, or before the profile was linked) and is sent. Read as taken off elsewhere,
     * those left the list for good, and at the first link the whole list could.
     */
    suspend fun syncWatchlist(): Result<Unit> = syncMutex.withLock {
        withContext(Dispatchers.IO) {
            try {
                if (traktAuthManager.getAccessToken() == null) {
                    return@withContext Result.failure(Exception("Not connected to Trakt"))
                }

                // 1. What was taken off here while Trakt was out of reach
                traktAuthManager.listToRemove.forEach { sendRemoval(it) }

                // 2. The list here, read before Trakt's: what changes here meanwhile is left alone
                val localItems = dao.getWatchlistOnce()
                val traktItems = fetchAllTraktWatchlist()
                    ?: return@withContext Result.failure(Exception("Failed to fetch Trakt watchlist"))

                val onTrakt = traktItems.mapNotNullTo(HashSet()) { imdbOf(it) }
                val changes = TraktListChanges.of(
                    local = localItems.map { it.id },
                    onTrakt = onTrakt,
                    seen = traktAuthManager.listSeen,
                    toRemove = traktAuthManager.listToRemove.mapTo(HashSet()) { it.substringAfter('|') }
                )

                // 3. Trakt → here
                val toPull = traktItems.filter { imdbOf(it) in changes.pull }
                if (toPull.isNotEmpty()) pullFromTrakt(toPull)
                changes.drop.forEach { id ->
                    dao.removeFromWatchlist(id)
                    Log.d(TAG, "Removed $id (deleted on Trakt)")
                }

                // 4. Here → Trakt
                val toSend = localItems.filter { it.id in changes.send && listSent.add(it.id) }
                if (toSend.isNotEmpty() && !pushToTrakt(toSend)) toSend.forEach { listSent.remove(it.id) }

                traktAuthManager.listSeen = onTrakt
                Log.i(TAG, "Sync complete: pulled=${toPull.size}, removed=${changes.drop.size}, sent=${toSend.size}")
                Result.success(Unit)
            } catch (e: Exception) {
                Log.e(TAG, "Watchlist sync failed: ${e.message}", e)
                Result.failure(e)
            }
        }
    }

    private fun imdbOf(item: TraktWatchlistItem): String? = when (item.type) {
        "movie" -> item.movie?.ids?.imdb
        "show" -> item.show?.ids?.imdb
        else -> null
    }

    /**
     * Push a single item to Trakt watchlist (called when user adds locally). One that doesn't
     * arrive is sent by the next sync.
     */
    suspend fun pushAdd(item: WatchlistEntity) {
        if (traktAuthManager.getAccessToken() == null) return
        withContext(Dispatchers.IO) {
            try {
                traktAuthManager.changeListToRemove { waiting -> waiting.filterTo(HashSet()) { it.substringAfter('|') != item.id } }
                if (!pushToTrakt(listOf(item))) lastWatchlistActivity = null
            } catch (e: Exception) {
                // (the next check syncs the list, whether or not Trakt's has changed)
                lastWatchlistActivity = null
                Log.w(TAG, "Failed to push watchlist add to Trakt", e)
            }
        }
    }

    /**
     * Push a removal to Trakt watchlist (called when user removes locally). One that doesn't
     * arrive is kept and sent by the next sync, which would put the title back otherwise.
     */
    suspend fun pushRemove(itemId: String, type: String) {
        if (traktAuthManager.getAccessToken() == null) return
        withContext(Dispatchers.IO) {
            try {
                val removal = "$type|$itemId"
                traktAuthManager.changeListToRemove { it + removal }
                sendRemoval(removal)
            } catch (e: Exception) {
                lastWatchlistActivity = null
                Log.w(TAG, "Failed to push watchlist remove to Trakt", e)
            }
        }
    }

    /** Tells Trakt of one title taken off the list ("type|id"), and forgets it once it knows. */
    private suspend fun sendRemoval(removal: String) {
        val item = listOf(TraktSyncItem(ids = TraktIds(imdb = removal.substringAfter('|'))))
        val body = if (removal.startsWith("movie|")) TraktSyncRequest(movies = item)
                   else TraktSyncRequest(shows = item)
        val response = traktSyncApi.removeFromWatchlist(body)
        if (response.isSuccessful) traktAuthManager.changeListToRemove { it - removal }
        else Log.w(TAG, "Trakt watchlist remove failed: ${response.code()}")
    }

    // ── Watch History (mark as watched) ──

    /**
     * Hands Trakt what this profile watched before it was linked (or while Trakt was out of reach):
     * finished titles go into the watched history with their own dates, half-seen ones become
     * paused playback so other apps on the same Trakt account offer to resume them.
     * Runs before the pulls, which would otherwise read a local item Trakt has never seen as
     * one cleared on Trakt. Items Trakt can't place (kitsu: and other ids) stay local, and what
     * plays now is told of as it is paused. False when Trakt was out of reach.
     */
    suspend fun pushLocalHistory(): Boolean {
        if (traktAuthManager.getAccessToken() == null) return true
        return withContext(Dispatchers.IO) {
            try {
                val pending = dao.getUnscrobbledItems()
                    .filter { it.id != scrobbles.playing }
                    .filter { TraktContentIds.traktIds(TraktContentIds.contentId(it.id)) != null }
                if (pending.isEmpty()) return@withContext true
                val (finished, started) = pending.partition { it.watched }
                if (finished.isNotEmpty()) pushWatchedHistory(finished)
                started
                    // Trakt keeps no playback under 1%, and the next pull would then drop the local one
                    .filter { it.duration > 0L && it.position * 100 >= it.duration }
                    .sortedByDescending { it.lastWatched }
                    .take(MAX_PAUSED_PUSH)
                    .forEach { item ->
                        pushPaused(item)
                        delay(PAUSED_PUSH_GAP_MS)
                    }
                true
            } catch (e: Exception) {
                Log.w(TAG, "Local history push failed", e)
                false
            }
        }
    }

    private suspend fun pushWatchedHistory(items: List<WatchHistoryEntity>) {
        val movies = mutableListOf<TraktSyncItem>()
        val episodesByShow = mutableMapOf<String, MutableMap<Int, MutableList<TraktSyncEpisode>>>()
        val sent = mutableListOf<WatchHistoryEntity>()
        for (item in items) {
            val watchedAt = isoTimestamp(item.lastWatched)
            if (item.type == "series") {
                val (showId, season, episode) = TraktContentIds.episode(item.id) ?: continue
                episodesByShow.getOrPut(showId) { mutableMapOf() }
                    .getOrPut(season) { mutableListOf() }
                    .add(TraktSyncEpisode(episode, watchedAt))
            } else {
                val ids = TraktContentIds.traktIds(item.id) ?: continue
                movies.add(TraktSyncItem(ids = ids, watchedAt = watchedAt))
            }
            sent.add(item)
        }
        if (sent.isEmpty()) return
        val shows = episodesByShow.mapNotNull { (showId, seasons) ->
            TraktSyncItem(
                ids = TraktContentIds.traktIds(showId) ?: return@mapNotNull null,
                seasons = seasons.map { (number, episodes) -> TraktSyncSeason(number, episodes) }
            )
        }
        val response = traktSyncApi.addToHistory(
            TraktSyncRequest(movies = movies.ifEmpty { null }, shows = shows.ifEmpty { null })
        )
        Log.i(TAG, "Pushed ${sent.size} watched items: ${response.code()}")
        if (response.isSuccessful) sent.forEach { dao.upsertHistory(it.copy(scrobbled = true)) }
    }

    private suspend fun pushPaused(item: WatchHistoryEntity) {
        val progress = (item.position.toFloat() / item.duration * 100f).coerceIn(0f, 100f)
        val request = if (item.type == "series") {
            val (showId, season, episode) = TraktContentIds.episode(item.id) ?: return
            TraktScrobbleRequest(
                show = TraktScrobbleShow(ids = TraktContentIds.traktIds(showId) ?: return),
                episode = TraktScrobbleEpisode(season = season, number = episode),
                progress = progress
            )
        } else {
            val ids = TraktContentIds.traktIds(item.id) ?: return
            TraktScrobbleRequest(movie = TraktScrobbleMovie(ids = ids), progress = progress)
        }
        val response = traktSyncApi.scrobblePause(request)
        Log.d(TAG, "Pushed paused ${item.title} at ${"%.0f".format(progress)}%: ${response.code()}")
        if (response.isSuccessful) dao.upsertHistory(item.copy(scrobbled = true))
    }

    private fun isoTimestamp(epochMs: Long): String? =
        if (epochMs > 0L) java.time.Instant.ofEpochMilli(epochMs).toString() else null

    /**
     * Mark a movie as watched on Trakt. True when Trakt took it.
     */
    suspend fun pushMovieWatched(imdbId: String): Boolean {
        if (traktAuthManager.getAccessToken() == null) return false
        val ids = TraktContentIds.traktIds(imdbId) ?: return false
        return withContext(Dispatchers.IO) {
            try {
                val body = TraktSyncRequest(movies = listOf(TraktSyncItem(ids = ids)))
                val response = traktSyncApi.addToHistory(body)
                Log.d(TAG, "pushMovieWatched $imdbId: ${response.code()}")
                response.isSuccessful
            } catch (e: Exception) {
                Log.w(TAG, "Failed to push movie watched to Trakt", e)
                false
            }
        }
    }

    /**
     * Neon Tokyo OS: a film's or a series' rating (1-10) on Trakt, or with null, none.
     */
    suspend fun pushRating(contentId: String, series: Boolean, rating: Int?) {
        if (traktAuthManager.getAccessToken() == null) return
        val ids = TraktContentIds.traktIds(contentId) ?: return
        withContext(Dispatchers.IO) {
            try {
                val item = com.lumera.app.data.model.trakt.TraktRatingItem(ids, rating)
                val body = if (series) com.lumera.app.data.model.trakt.TraktRatingsRequest(shows = listOf(item))
                else com.lumera.app.data.model.trakt.TraktRatingsRequest(movies = listOf(item))
                val response = if (rating == null) traktSyncApi.removeRatings(body) else traktSyncApi.addRatings(body)
                response.body()?.close()
                Log.d(TAG, "pushRating $contentId $rating: ${response.code()}")
            } catch (e: Exception) {
                Log.w(TAG, "Failed to push a rating to Trakt", e)
            }
        }
    }

    /**
     * Remove a movie from watched history on Trakt.
     */
    suspend fun pushMovieUnwatched(imdbId: String) {
        if (traktAuthManager.getAccessToken() == null) return
        val ids = TraktContentIds.traktIds(imdbId) ?: return
        withContext(Dispatchers.IO) {
            try {
                val body = TraktSyncRequest(movies = listOf(TraktSyncItem(ids = ids)))
                val response = traktSyncApi.removeFromHistory(body)
                Log.d(TAG, "pushMovieUnwatched $imdbId: ${response.code()}")
            } catch (e: Exception) {
                Log.w(TAG, "Failed to push movie unwatched to Trakt", e)
            }
        }
    }

    /**
     * Mark an episode as watched on Trakt. True when Trakt took it.
     */
    suspend fun pushEpisodeWatched(showImdbId: String, season: Int, episode: Int): Boolean {
        if (traktAuthManager.getAccessToken() == null) return false
        val ids = TraktContentIds.traktIds(showImdbId) ?: return false
        return withContext(Dispatchers.IO) {
            try {
                val body = TraktSyncRequest(
                    shows = listOf(
                        TraktSyncItem(
                            ids = ids,
                            seasons = listOf(TraktSyncSeason(season, listOf(TraktSyncEpisode(episode))))
                        )
                    )
                )
                val response = traktSyncApi.addToHistory(body)
                Log.d(TAG, "pushEpisodeWatched S${season}E${episode}: ${response.code()}")
                response.isSuccessful
            } catch (e: Exception) {
                Log.w(TAG, "Failed to push episode watched to Trakt", e)
                false
            }
        }
    }

    /**
     * Mark many episodes of a show watched (or take them back) on Trakt in one request, season by
     * season. True when Trakt took it.
     */
    suspend fun pushEpisodesWatched(showImdbId: String, episodes: List<Pair<Int, Int>>, watched: Boolean): Boolean {
        if (episodes.isEmpty() || traktAuthManager.getAccessToken() == null) return false
        val ids = TraktContentIds.traktIds(showImdbId) ?: return false
        return withContext(Dispatchers.IO) {
            try {
                val seasons = episodes.groupBy({ it.first }, { it.second }).toSortedMap().map { (season, numbers) ->
                    TraktSyncSeason(season, numbers.distinct().sorted().map { TraktSyncEpisode(it) })
                }
                val body = TraktSyncRequest(shows = listOf(TraktSyncItem(ids = ids, seasons = seasons)))
                val response = if (watched) traktSyncApi.addToHistory(body) else traktSyncApi.removeFromHistory(body)
                Log.d(TAG, "pushEpisodesWatched ${episodes.size} ${if (watched) "watched" else "unwatched"}: ${response.code()}")
                response.isSuccessful
            } catch (e: Exception) {
                Log.w(TAG, "Failed to push episodes to Trakt", e)
                false
            }
        }
    }

    /**
     * Remove an episode from watched history on Trakt.
     */
    suspend fun pushEpisodeUnwatched(showImdbId: String, season: Int, episode: Int) {
        if (traktAuthManager.getAccessToken() == null) return
        val ids = TraktContentIds.traktIds(showImdbId) ?: return
        withContext(Dispatchers.IO) {
            try {
                val body = TraktSyncRequest(
                    shows = listOf(
                        TraktSyncItem(
                            ids = ids,
                            seasons = listOf(TraktSyncSeason(season, listOf(TraktSyncEpisode(episode))))
                        )
                    )
                )
                val response = traktSyncApi.removeFromHistory(body)
                Log.d(TAG, "pushEpisodeUnwatched S${season}E${episode}: ${response.code()}")
            } catch (e: Exception) {
                Log.w(TAG, "Failed to push episode unwatched to Trakt", e)
            }
        }
    }

    /**
     * Full playback progress sync with diff logic.
     *
     * For each LOCAL in-progress item where scrobbled == true:
     *   - On Trakt playback?        → keep local (more accurate position)
     *   - Not on playback, on watched? → mark as watched locally (finished on other app)
     *   - Not on either?            → user cleared it on Trakt → delete locally
     *
     * For each LOCAL in-progress item where scrobbled == false:
     *   → Never touched Trakt. Leave it alone.
     *
     * For each item on Trakt playback NOT in local:
     *   → Pull to Lumera (watched on other app)
     */
    suspend fun syncPlaybackProgress(): Boolean =
        withContext(Dispatchers.IO) {
            try {
                // 1. Fetch Trakt playback progress
                val playbackResponse = traktSyncApi.getPlaybackProgress()
                if (!playbackResponse.isSuccessful) {
                    Log.w(TAG, "Playback progress fetch failed: ${playbackResponse.code()}")
                    return@withContext false
                }
                val traktPlayback = playbackResponse.body() ?: emptyList()

                // 2. Build lookup: every local playback id an item can go by (IMDb, tmdb:, tvdb:) → item
                val traktPlaybackIds = mutableMapOf<String, TraktPlaybackItem>()
                val traktPlaybackEntries = mutableListOf<Pair<List<String>, TraktPlaybackItem>>()
                for (item in traktPlayback) {
                    val ids = when (item.type) {
                        "movie" -> TraktContentIds.keys(item.movie?.ids)
                        "episode" -> {
                            val ep = item.episode ?: continue
                            TraktContentIds.keys(item.show?.ids).map { "$it:${ep.season}:${ep.number}" }
                        }
                        else -> emptyList()
                    }
                    if (ids.isEmpty()) continue
                    ids.forEach { traktPlaybackIds[it] = item }
                    traktPlaybackEntries.add(ids to item)
                }

                // 3. Fetch Trakt watched history with episode-level detail (Fix 2)
                // Fix #7: If this fails, we get null — skip removals entirely to prevent data loss
                val watchedData = fetchWatchedData()

                // 4. Process local scrobbled in-progress items
                val scrobbledItems = dao.getScrobbledInProgressItems()
                var removed = 0
                var markedWatched = 0

                for (local in scrobbledItems) {
                    // Fix 5: skip items currently being deleted to prevent race
                    if (local.id in pendingDeletes) continue

                    // Fix 1: strip stream index suffix for lookup
                    val normalizedId = normalizePlaybackId(local.id)

                    val onTraktPlayback = normalizedId in traktPlaybackIds

                    if (onTraktPlayback) {
                        // Still in progress on Trakt — keep local version (more accurate)
                        continue
                    }

                    // Fix #7: If watched data fetch failed, we can't determine if
                    // the item was cleared vs finished. Skip to avoid data loss.
                    if (watchedData == null) continue

                    // Not on Trakt playback. Check if the specific item was watched (Fix 2)
                    val onTraktWatched = if (local.type == "series") {
                        val (showId, season, episode) = TraktContentIds.episode(normalizedId) ?: continue
                        watchedData.isEpisodeWatched(showId, season, episode)
                    } else {
                        watchedData.isMovieWatched(local.id)
                    }

                    if (onTraktWatched) {
                        // Finished on another app → mark as watched locally
                        dao.upsertHistory(local.copy(watched = true))
                        markedWatched++
                        Log.d(TAG, "Marked watched (finished elsewhere): ${local.title}")
                    } else {
                        // Not on playback, not on watched → user cleared it on Trakt
                        dao.deleteHistoryItem(local.id)
                        removed++
                        Log.d(TAG, "Removed (cleared on Trakt): ${local.title}")
                    }
                }

                // 5. Pull new items from Trakt playback that aren't local
                var added = 0
                var moved = 0
                for ((ids, item) in traktPlaybackEntries) {
                    // Fix 5: skip items being deleted
                    if (ids.any { it in pendingDeletes }) continue

                    val type = if (item.type == "movie") "movie" else "series"

                    // Already here: keep it, unless another device (the phone, the web app,
                    // Omni) paused it later at another spot; then this TV picks up from there
                    val local = ids.firstNotNullOfOrNull { dao.getHistoryItem(it) }
                    if (local != null) {
                        val pausedAt = parseIsoTimestamp(item.pausedAt)
                        val share = item.progress.coerceIn(0f, 100f) / 100f
                        if (!local.watched && pausedAt > local.lastWatched + ELSEWHERE_MARGIN_MS &&
                            kotlin.math.abs(share - local.progress()) > 0.01f && share in 0.01f..0.97f
                        ) {
                            val length = if (local.duration > 0L) local.duration else WatchHistoryEntity.PERCENT_DURATION_MS
                            dao.upsertHistory(local.copy(position = (share * length).toLong(), duration = length, lastWatched = pausedAt, scrobbled = true))
                            moved++
                            Log.d(TAG, "Picked up from another device: ${local.title} at ${(share * 100).toInt()} %")
                        }
                        continue
                    }
                    if (ids.any { dao.getHistoryItem(it) != null }) continue
                    if (type == "series" && ids.any { dao.getLatestSeriesEpisodeHistory("$it:%") != null }) continue
                    val id = ids.first()

                    val title = when (item.type) {
                        "movie" -> item.movie?.title ?: "Unknown"
                        else -> {
                            val ep = item.episode
                            val showTitle = item.show?.title ?: "Unknown"
                            when {
                                ep?.title != null -> ep.title
                                ep?.season != null && ep.number != null -> "S${ep.season}:E${ep.number} - $showTitle"
                                else -> showTitle
                            }
                        }
                    }

                    // Only the share watched is known: saved against the shared marker length, so
                    // the player starts at that share of the real length (not of a guessed 90 min)
                    val estimatedDurationMs = WatchHistoryEntity.PERCENT_DURATION_MS
                    val clampedProgress = item.progress.coerceIn(0f, 100f)
                    val estimatedPositionMs = ((clampedProgress / 100f) * estimatedDurationMs).toLong()
                        .coerceIn(0L, estimatedDurationMs)

                    dao.upsertHistory(
                        WatchHistoryEntity(
                            id = id,
                            title = title,
                            poster = null,
                            position = estimatedPositionMs,
                            duration = estimatedDurationMs,
                            lastWatched = parseIsoTimestamp(item.pausedAt),
                            type = type,
                            watched = false,
                            scrobbled = true
                        )
                    )
                    added++
                }

                Log.i(TAG, "Playback sync: added=$added, moved=$moved, removed=$removed, markedWatched=$markedWatched")
                // (without the watched list nothing could be told finished from cleared)
                watchedData != null
            } catch (e: Exception) {
                Log.e(TAG, "Playback progress sync failed", e)
                false
            }
        }

    /**
     * Sync series next-up entries from Trakt.
     * For each watched show on Trakt, fetches the show's watched progress
     * to get the next episode, and updates the local series_next_up table.
     */
    suspend fun syncSeriesNextUp(): Boolean =
        withContext(Dispatchers.IO) {
            try {
                // Sync watched movies from Trakt
                val moviesResponse = traktSyncApi.getWatchedMovies()
                val traktWatchedMovieIds = mutableSetOf<String>()
                // (written together: one at a time, a first link's thousands had every row that shows
                // the history read again and drawn for each)
                val seen = mutableListOf<WatchHistoryEntity>()
                if (moviesResponse.isSuccessful) {
                    moviesResponse.body()?.forEach { watchedMovie ->
                        val ids = TraktContentIds.keys(watchedMovie.movie.ids)
                        if (ids.isEmpty()) return@forEach
                        traktWatchedMovieIds.addAll(ids)
                        val existing = ids.firstNotNullOfOrNull { dao.getHistoryItem(it) }
                        if (existing == null) {
                            seen.add(
                                WatchHistoryEntity(
                                    id = ids.first(),
                                    title = watchedMovie.movie.title ?: "Unknown",
                                    poster = null,
                                    position = 0L,
                                    duration = 0L,
                                    lastWatched = parseIsoTimestamp(watchedMovie.lastWatchedAt),
                                    type = "movie",
                                    watched = true,
                                    scrobbled = true
                                )
                            )
                        } else if (watchedSince(existing, watchedMovie.lastWatchedAt)) {
                            seen.add(existing.copy(watched = true))
                        }
                    }
                }
                if (seen.isNotEmpty()) dao.upsertHistoryItems(seen.toList())

                // Get all watched shows from Trakt
                val showsResponse = traktSyncApi.getWatchedShows()
                if (!showsResponse.isSuccessful) {
                    Log.w(TAG, "Failed to fetch watched shows for next-up: ${showsResponse.code()}")
                    return@withContext false
                }
                val watchedShows = showsResponse.body() ?: return@withContext false

                val traktWatchedEpisodeIds = mutableSetOf<String>()
                var updated = 0
                for (show in watchedShows) {
                    val ids = TraktContentIds.keys(show.show.ids)
                    if (ids.isEmpty()) continue
                    val traktSlug = show.show.ids.slug ?: continue
                    val showTitle = show.show.title ?: "Unknown"
                    // The id this show already goes by here (an addon may name it tmdb:), else IMDb
                    val imdbId = ids.firstOrNull {
                        dao.getSeriesNextUp(it) != null || dao.getLatestSeriesEpisodeHistory("$it:%") != null
                    } ?: ids.first()

                    // Create watched history entries for episodes marked watched on Trakt
                    seen.clear()
                    show.seasons?.forEach { season ->
                        season.episodes?.forEach { ep ->
                            val playbackId = "$imdbId:${season.number}:${ep.number}"
                            ids.forEach { traktWatchedEpisodeIds.add("$it:${season.number}:${ep.number}") }
                            val existing = dao.getHistoryItem(playbackId)
                            if (existing == null) {
                                seen.add(
                                    WatchHistoryEntity(
                                        id = playbackId,
                                        title = "S${season.number}:E${ep.number} - $showTitle",
                                        poster = null,
                                        position = 0L,
                                        duration = 0L,
                                        lastWatched = parseIsoTimestamp(ep.lastWatchedAt),
                                        type = "series",
                                        watched = true,
                                        scrobbled = true
                                    )
                                )
                            } else if (watchedSince(existing, ep.lastWatchedAt)) {
                                seen.add(existing.copy(watched = true))
                            }
                        }
                    }
                    if (seen.isNotEmpty()) dao.upsertHistoryItems(seen.toList())

                    val now = android.os.SystemClock.elapsedRealtime()
                    val asked = progressAsked[traktSlug]
                    if (asked != null && asked.first == show.lastWatchedAt && now - asked.second < PROGRESS_FRESH_MS) continue
                    try {
                        val progressResponse = traktSyncApi.getShowProgress(traktSlug)
                        if (!progressResponse.isSuccessful) continue
                        val progress = progressResponse.body() ?: continue
                        progressAsked[traktSlug] = show.lastWatchedAt to now

                        val nextEp = progress.nextEpisode
                        val existing = dao.getSeriesNextUp(imdbId)
                        if (nextEp != null) {
                            val airDate = nextEp.firstAired?.take(10)
                            val unchanged = existing != null &&
                                !existing.isComplete &&
                                existing.nextSeason == nextEp.season &&
                                existing.nextEpisode == nextEp.number
                            val revived = existing?.isComplete == true
                            val badgeState = when {
                                revived -> true
                                unchanged -> existing?.isNewEpisode ?: false
                                else -> false
                            }

                            dao.upsertSeriesNextUp(
                                SeriesNextUpEntity(
                                    seriesId = imdbId,
                                    title = show.show.title ?: "Unknown",
                                    poster = existing?.poster,
                                    nextSeason = nextEp.season,
                                    nextEpisode = nextEp.number,
                                    nextEpisodeTitle = nextEp.title,
                                    nextReleased = airDate,
                                    isComplete = false,
                                    isNewEpisode = badgeState,
                                    updatedAt = if (unchanged) existing.updatedAt else parseIsoTimestamp(show.lastWatchedAt)
                                )
                            )
                            if (!unchanged) updated++
                        } else {
                            if (existing != null && !existing.isComplete) {
                                dao.upsertSeriesNextUp(existing.copy(isComplete = true, updatedAt = System.currentTimeMillis()))
                                updated++
                            }
                        }
                    } catch (e: Exception) {
                        Log.w(TAG, "Failed to fetch progress for $traktSlug", e)
                    }
                }

                // Reverse sync: unmark local items no longer watched on Trakt
                if (moviesResponse.isSuccessful && showsResponse.isSuccessful) {
                    val localWatched = dao.getScrobbledWatchedItems()
                    var unmarked = 0
                    for (item in localWatched) {
                        val normalizedId = normalizePlaybackId(item.id)
                        val stillWatched = if (item.type == "movie") {
                            item.id in traktWatchedMovieIds
                        } else {
                            normalizedId in traktWatchedEpisodeIds
                        }
                        if (!stillWatched) {
                            dao.deleteHistoryItem(item.id)
                            unmarked++
                            Log.d(TAG, "Unmarked (removed from Trakt): ${item.title}")
                        }
                    }
                    if (unmarked > 0) Log.i(TAG, "Reverse watched sync: unmarked $unmarked items")
                }

                Log.i(TAG, "Series next-up sync: updated $updated shows")
                moviesResponse.isSuccessful
            } catch (e: Exception) {
                Log.e(TAG, "Series next-up sync failed", e)
                false
            }
        }

    /**
     * Whether a title half-seen here was seen to its end elsewhere after that. (One seen before, on
     * Trakt since years, and watched again now is not: its place was lost at every start.)
     */
    private fun watchedSince(here: WatchHistoryEntity, lastWatchedAt: String?): Boolean =
        !here.watched && parseIsoTimestamp(lastWatchedAt) > here.lastWatched

    /** Mark IDs as pending deletion so the sync poll doesn't re-add them. */
    fun markPendingDelete(ids: List<String>) {
        for (id in ids) {
            pendingDeletes.add(id)
            pendingDeletes.add(normalizePlaybackId(id))
        }
    }

    /** Remove IDs from pending deletion (e.g., user hit undo). */
    fun unmarkPendingDelete(ids: List<String>) {
        for (id in ids) {
            pendingDeletes.remove(id)
            pendingDeletes.remove(normalizePlaybackId(id))
        }
    }

    /** Reset stored activity timestamps (e.g., on profile switch). */
    fun resetActivityState() {
        lastWatchlistActivity = null
        lastPlaybackActivity = null
        lastWatchedActivity = null
        progressAsked.clear()
        // (what one profile's Trakt was sent says nothing of another's)
        listSent.clear()
    }

    // ── Internal ──

    /**
     * Fetch the complete Trakt watchlist. Returns null if ANY page fails,
     * so callers never act on incomplete data. (Fix #3)
     */
    private suspend fun fetchAllTraktWatchlist(): List<TraktWatchlistItem>? {
        val allItems = mutableListOf<TraktWatchlistItem>()
        var page = 1

        while (true) {
            val response = traktSyncApi.getWatchlist(page = page, limit = 100)
            if (!response.isSuccessful) {
                Log.w(TAG, "Trakt watchlist fetch failed on page $page: ${response.code()}")
                return null // Fail entirely — never return partial data
            }
            // (an answer without a list is no empty list: read as one, it emptied the list here)
            val items = response.body() ?: return null
            if (items.isEmpty()) break
            allItems.addAll(items)
            if (items.size < 100) break
            page++
        }

        return allItems
    }

    /** Whether Trakt took them. */
    private suspend fun pushToTrakt(items: List<WatchlistEntity>): Boolean {
        val movies = items.filter { it.type == "movie" }
            .map { TraktSyncItem(ids = TraktIds(imdb = it.id)) }
        val shows = items.filter { it.type == "series" }
            .map { TraktSyncItem(ids = TraktIds(imdb = it.id)) }

        val body = TraktSyncRequest(
            movies = movies.ifEmpty { null },
            shows = shows.ifEmpty { null }
        )

        Log.d(TAG, "pushToTrakt: movies=${movies.size}, shows=${shows.size}")
        if (movies.isEmpty() && shows.isEmpty()) return true
        val response = traktSyncApi.addToWatchlist(body)
        Log.d(TAG, "pushToTrakt response: ${response.code()}")
        if (!response.isSuccessful) {
            Log.w(TAG, "Trakt watchlist push failed: ${response.code()} - ${response.errorBody()?.string()}")
        }
        return response.isSuccessful
    }

    /**
     * Strip stream index suffix from playback ID for Trakt lookup. (Fix 1)
     * "tt123:1:3:0" → "tt123:1:3"  (has stream index)
     * "tt123:1:3"   → "tt123:1:3"  (already normalized)
     * "tt123"       → "tt123"      (movie, no change)
     */
    private fun normalizePlaybackId(id: String): String = TraktContentIds.normalize(id)

    /**
     * Watched data from Trakt with episode-level granularity. (Fix 2)
     */
    private class WatchedData(
        val movieIds: Set<String>,
        val episodeMap: Map<String, Set<Pair<Int, Int>>> // showImdbId → set of (season, episode)
    ) {
        fun isMovieWatched(imdbId: String) = imdbId in movieIds
        fun isEpisodeWatched(showImdbId: String, season: Int, episode: Int): Boolean {
            return episodeMap[showImdbId]?.contains(Pair(season, episode)) ?: false
        }
    }

    /**
     * Fetch watched history with episode-level detail.
     * Returns null on failure so callers can skip removal logic. (Fix #7)
     */
    private suspend fun fetchWatchedData(): WatchedData? {
        val movieIds = mutableSetOf<String>()
        val episodeMap = mutableMapOf<String, MutableSet<Pair<Int, Int>>>()
        try {
            val moviesResponse = traktSyncApi.getWatchedMovies()
            if (!moviesResponse.isSuccessful) return null
            moviesResponse.body()?.forEach { movieIds.addAll(TraktContentIds.keys(it.movie.ids)) }

            val showsResponse = traktSyncApi.getWatchedShows()
            if (!showsResponse.isSuccessful) return null
            showsResponse.body()?.forEach { show ->
                val episodes = mutableSetOf<Pair<Int, Int>>()
                show.seasons?.forEach { season ->
                    season.episodes?.forEach { ep ->
                        episodes.add(Pair(season.number, ep.number))
                    }
                }
                TraktContentIds.keys(show.show.ids).forEach { episodeMap.getOrPut(it) { mutableSetOf() }.addAll(episodes) }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to fetch watched history", e)
            return null
        }
        return WatchedData(movieIds, episodeMap)
    }

    /**
     * Delete a playback item from Trakt by finding its Trakt playback ID.
     * Called when user clears progress in Lumera.
     */
    /**
     * Delete playback items from Trakt. Uses pendingDeletes to prevent
     * the sync poll from re-adding them during the delete operation. (Fix 5)
     */
    suspend fun deletePlaybackFromTrakt(localId: String) {
        if (traktAuthManager.getAccessToken() == null) return
        val normalizedId = normalizePlaybackId(localId)
        pendingDeletes.add(normalizedId)
        pendingDeletes.add(localId)
        withContext(Dispatchers.IO) {
            try {
                val response = traktSyncApi.getPlaybackProgress()
                if (!response.isSuccessful) return@withContext
                val items = response.body() ?: return@withContext

                for (item in items) {
                    val traktIds = when (item.type) {
                        "movie" -> TraktContentIds.keys(item.movie?.ids)
                        "episode" -> {
                            val ep = item.episode ?: continue
                            TraktContentIds.keys(item.show?.ids).map { "$it:${ep.season}:${ep.number}" }
                        }
                        else -> emptyList()
                    }

                    if (normalizedId in traktIds) {
                        val playbackId = item.id ?: continue
                        val deleteResponse = traktSyncApi.deletePlaybackItem(playbackId)
                        Log.d(TAG, "Deleted playback $playbackId from Trakt: ${deleteResponse.code()}")
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "Failed to delete playback from Trakt", e)
            } finally {
                pendingDeletes.remove(normalizedId)
                pendingDeletes.remove(localId)
            }
        }
    }

    private suspend fun pullFromTrakt(items: List<TraktWatchlistItem>) {
        for (item in items) {
            val (id, title, type) = when (item.type) {
                "movie" -> Triple(
                    item.movie?.ids?.imdb ?: continue,
                    item.movie?.title ?: "Unknown",
                    "movie"
                )
                "show" -> Triple(
                    item.show?.ids?.imdb ?: continue,
                    item.show?.title ?: "Unknown",
                    "series"
                )
                else -> continue
            }

            // (added here a moment ago: its own title and poster stay)
            if (dao.isInWatchlist(id)) continue
            dao.addToWatchlist(
                WatchlistEntity(
                    id = id,
                    type = type,
                    title = title,
                    poster = null,
                    addedAt = System.currentTimeMillis()
                )
            )
        }
    }

    private fun parseIsoTimestamp(iso: String?): Long {
        if (iso == null) return System.currentTimeMillis()
        return try {
            java.time.Instant.parse(iso).toEpochMilli()
        } catch (_: Exception) {
            System.currentTimeMillis()
        }
    }
}
