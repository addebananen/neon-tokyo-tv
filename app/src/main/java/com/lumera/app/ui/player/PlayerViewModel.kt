package com.lumera.app.ui.player

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lumera.app.data.local.AddonDao
import com.lumera.app.data.model.WatchHistoryEntity
import com.lumera.app.data.trakt.TraktScrobbleManager
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

private const val WATCHED_THRESHOLD = 0.90 // 90% — above Trakt's 80% minimum
private const val REWIND_AFTER_MS = 20 * 60 * 60_000L
private const val REWIND_MS = 10_000L

/** Where a title picks up again, whether that is a little before where it was left, and the run-up it takes after days away. */
internal data class ResumePoint(val first: Long, val second: Boolean, val runUp: com.lumera.app.ui.player.os.OsRunUp? = null)

/** Where a title picks up again, and whether that is a little before where it was left (after hours away). */
internal fun resumePointOf(item: com.lumera.app.data.model.WatchHistoryEntity?): ResumePoint {
    if (item == null || item.watched || item.isShare) return ResumePoint(0L, false)
    val position = item.position.coerceAtLeast(0L)
    val away = System.currentTimeMillis() - item.lastWatched
    // (Neon Tokyo OS: days away, its last seconds play small first and it grows whole where it was left)
    if (com.lumera.app.os.NeonOs.osPlayer) com.lumera.app.ui.player.os.OsRunUp.of(position, item.lastWatched, item.lastWatched + away)?.let {
        return ResumePoint(position - com.lumera.app.ui.player.os.OsRunUp.LONG_MS, true, it)
    }
    return if (position > 60_000L && away > REWIND_AFTER_MS) ResumePoint(position - REWIND_MS, true) else ResumePoint(position, false)
}

@HiltViewModel
class PlayerViewModel @Inject constructor(
    private val dao: AddonDao,
    private val traktScrobbleManager: TraktScrobbleManager,
    private val tmdbService: com.lumera.app.data.tmdb.TmdbService,
    private val tmdbMetadata: com.lumera.app.data.tmdb.TmdbMetadataService,
    private val ratings: com.lumera.app.data.ratings.TitleRatings,
    private val traktSync: com.lumera.app.data.trakt.TraktSyncManager
) : ViewModel() {

    private val keeping = kotlinx.coroutines.sync.Mutex()

    /** Neon Tokyo OS: [title], met among a paused film's faces, onto the Watchlist or off it, as its own page does it. */
    internal fun keepForLater(title: com.lumera.app.ui.player.os.OsWhoIsIt.From, on: Boolean) {
        // (one after the other: on and off in a hurry ends as the last press said)
        viewModelScope.launch(NonCancellable) { keeping.withLock { kotlinx.coroutines.withContext(Dispatchers.IO) {
            runCatching {
                val type = if (title.series) "series" else "movie"
                val key = com.lumera.app.ui.player.os.OsWhoIsIt.key(type, title.name)
                if (on) {
                    val id = tmdbService.tmdbToImdb(title.tmdbId, if (title.series) "tv" else "movie") ?: "tmdb:${title.tmdbId}"
                    val entity = com.lumera.app.data.model.WatchlistEntity(id = id, type = type, title = title.name, poster = title.poster, addedAt = System.currentTimeMillis())
                    dao.addToWatchlist(entity)
                    traktSync.pushAdd(entity)
                } else dao.getWatchlistOnce().filter { com.lumera.app.ui.player.os.OsWhoIsIt.key(it.type, it.title) == key }.forEach {
                    dao.removeFromWatchlist(it.id)
                    traktSync.pushRemove(it.id, it.type)
                }
                android.util.Log.i("NeonMoments", "who is it: ${title.name} ${if (on) "kept for later" else "off the list"}")
            }.onFailure { android.util.Log.w("NeonMoments", "who is it: not kept, ${it.message}") }
        } } }
    }

    /**
     * Neon Tokyo OS: where this profile knows [personId] from ([com.lumera.app.ui.player.os.OsWhoIsIt]):
     * the titles it has seen them in and when, then their best known. [made] stands in for their
     * credits (the CI's made-up faces).
     */
    internal suspend fun whereFrom(personId: Int?, not: String, made: List<com.lumera.app.data.tmdb.TmdbMetaPreview>? = null): List<com.lumera.app.ui.player.os.OsWhoIsIt.From> = withContext(Dispatchers.IO) {
        val credits = made ?: personId?.let { tmdbMetadata.fetchPersonDetail(it) }?.let { it.movieCredits + it.tvCredits } ?: return@withContext emptyList()
        val rows = seenRows?.takeIf { System.currentTimeMillis() - it.first < 60_000L }?.second ?: runCatching { dao.getRecentHistory(4_000).first() }.getOrDefault(emptyList()).let { com.lumera.app.ui.watchlist.osWatchedLately(it, max = Int.MAX_VALUE) }.also { seenRows = System.currentTimeMillis() to it }
        val now = System.currentTimeMillis()
        val kept = runCatching { dao.getWatchlistOnce() }.getOrDefault(emptyList()).mapTo(HashSet()) { com.lumera.app.ui.player.os.OsWhoIsIt.key(it.type, it.title) }
        com.lumera.app.ui.player.os.OsWhoIsIt.from(credits, rows, not, now, kept) { at ->
            // (the tickets' own words for a day, the year only once the day could be another year's)
            com.lumera.app.ui.search.OsCalled.seen(com.lumera.app.ui.watchlist.osWatchedWhen(at, now), at, now)
                .removePrefix("Seen ").removePrefix("in ").replaceFirstChar { it.uppercaseChar() }
        }
    }
    // (for one pause's faces; kept longer it missed what was seen since, run 1210)
    @Volatile private var seenRows: Pair<Long, List<com.lumera.app.ui.watchlist.OsWatched>>? = null

    /** Neon Tokyo OS: what the profile thought of [id] (-1 not for it, 1 liked, 2 loved, 0 unsaid). */
    fun ratingOf(id: String): Int = ratings.of(id)?.key ?: 0

    /** Neon Tokyo OS: says it (0 takes it back); Trakt hears it when the profile is linked. */
    fun rate(id: String, type: String, key: Int) {
        ratings.set(id, type, com.lumera.app.data.ratings.TitleRatings.Rating.of(key), viewModelScope)
    }

    /**
     * Neon Tokyo OS: what to offer when a film's credits roll ("More like this"), as the title
     * page shows it; empty when the film can't be found on TMDB.
     */
    suspend fun moreLikeThis(id: String, type: String): List<com.lumera.app.data.tmdb.TmdbMetaPreview> = runCatching {
        val tmdbId = tmdbService.ensureTmdbId(id, type) ?: return emptyList()
        val like = tmdbMetadata.fetchRecommendations(tmdbId, type, "en", 12)
        // (a film in a collection offers its next part first, Dune then Dune: Part Two, as the
        // Apple TV app does at a film's end, critic film round 30; only a part that is out)
        val next = if (type == "movie") runCatching { nextInCollection(tmdbId) }.getOrNull() else null
        if (next == null) like
        else {
            android.util.Log.i("NeonMoments", "film end: next in its collection, ${next.name}")
            listOf(next) + like.filterNot { it.tmdbId == next.tmdbId }
        }
    }.getOrDefault(emptyList())

    /** Neon Tokyo OS: the scenes a film keeps in or after its credits (TMDB keywords), or null. */
    suspend fun creditsScenes(id: String): com.lumera.app.os.OsCreditsScenes? = runCatching {
        val tmdbId = tmdbService.ensureTmdbId(id, "movie") ?: return null
        tmdbMetadata.fetchCreditsScenes(tmdbId)
    }.getOrNull()

    private suspend fun nextInCollection(tmdbId: String): com.lumera.app.data.tmdb.TmdbMetaPreview? {
        val collection = tmdbMetadata.fetchEnrichment(tmdbId, "movie", "en")?.collectionId ?: return null
        val parts = tmdbMetadata.fetchCollection(collection, "en")
        val at = parts.indexOfFirst { it.tmdbId.toString() == tmdbId }
        if (at < 0) return null
        // (the next part only once it can be had at home: its cinema day some six weeks gone;
        // one still in cinemas is the page's Coming soon, not a film end's next)
        val year = java.time.Year.now().value
        val next = parts.drop(at + 1).firstOrNull { p -> p.releaseInfo?.toIntOrNull()?.let { it <= year } == true } ?: return null
        val day = tmdbMetadata.fetchEnrichment(next.tmdbId.toString(), "movie", "en")?.releaseInfo
            ?.let { runCatching { java.time.LocalDate.parse(it.take(10)) }.getOrNull() } ?: return null
        return next.takeIf { !day.isAfter(java.time.LocalDate.now().minusDays(45)) }
    }

    fun saveProgress(
        id: String,
        type: String,
        title: String,
        poster: String?,
        position: Long,
        duration: Long?
    ) {
        viewModelScope.launch(Dispatchers.IO + NonCancellable) {
            // (a video sent from a phone has no id: kept, every one of them was the same one, and the
            // next began where the last was left; the speed critic, round 20)
            if (id.isBlank() || id.startsWith("trailer_")) return@launch
            val safePosition = position.coerceAtLeast(0L)
            if (safePosition < 5_000L) return@launch

            val existing = dao.getHistoryItem(id)
            val knownDuration = existing?.duration?.takeIf { existing.isShare.not() }
            val safeDuration = (duration ?: knownDuration ?: safePosition)
                .coerceAtLeast(safePosition)

            val remaining = safeDuration - safePosition
            val completionRatio = if (safeDuration > 0L) safePosition.toDouble() / safeDuration.toDouble() else 0.0

            val isCompleted = completionRatio >= WATCHED_THRESHOLD || remaining <= 30_000L

            val entry = WatchHistoryEntity(
                id = id,
                title = title,
                poster = poster ?: existing?.poster,
                background = existing?.background,
                logo = existing?.logo,
                position = safePosition,
                duration = safeDuration,
                lastWatched = System.currentTimeMillis(),
                type = type.ifBlank { "movie" },
                watched = isCompleted,
                scrobbled = traktScrobbleManager.knows(id) ?: existing?.scrobbled ?: false
            )
            dao.upsertHistory(entry)
        }
    }

    fun markCompleted(id: String) {
        viewModelScope.launch(Dispatchers.IO + NonCancellable) {
            val existing = dao.getHistoryItem(id)
            if (existing != null) {
                dao.upsertHistory(existing.copy(watched = true, lastWatched = System.currentTimeMillis()))
            }
        }
    }

    // ── Trakt Scrobbling ──

    fun scrobbleStart(id: String, type: String, positionMs: Long, durationMs: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            traktScrobbleManager.scrobbleStart(id, type, positionMs, durationMs)
        }
    }

    fun scrobblePause(id: String, type: String, positionMs: Long, durationMs: Long, force: Boolean = false) {
        // (said as the player closes, too, and this model with it)
        viewModelScope.launch(Dispatchers.IO + NonCancellable) {
            traktScrobbleManager.scrobblePause(id, type, positionMs, durationMs, force = force)
        }
    }

    fun scrobbleStop(id: String, type: String, positionMs: Long, durationMs: Long) {
        viewModelScope.launch(Dispatchers.IO + NonCancellable) {
            traktScrobbleManager.scrobbleStop(id, type, positionMs, durationMs)
        }
    }

    /** The film is left at [positionMs]: Trakt keeps the place, or marks one seen to its end as watched. */
    fun scrobbleLeave(id: String, type: String, positionMs: Long, durationMs: Long) {
        if (durationMs <= 0L) return
        if (positionMs.toDouble() / durationMs >= 0.90 || durationMs - positionMs <= 30_000L) scrobbleStop(id, type, positionMs, durationMs)
        else scrobblePause(id, type, positionMs, durationMs, force = true)
    }

    suspend fun getResumePosition(id: String): Long {
        if (id.isBlank()) return 0L
        return withContext(Dispatchers.IO) {
            val item = dao.getHistoryItem(id)
            // Watched to the end: it starts over, as the details page's Play promises,
            // instead of dropping in at the credits
            if (item == null || item.watched || item.isShare) 0L else item.position.coerceAtLeast(0L)
        }
    }

    /**
     * Where to pick up, and whether it stepped back 10 seconds to get back into the scene:
     * it does after more than a day away.
     */
    internal suspend fun getResumePoint(id: String): ResumePoint {
        if (id.isBlank()) return ResumePoint(0L, false)
        return withContext(Dispatchers.IO) {
            resumePointOf(dao.getHistoryItem(id))
        }
    }

    /**
     * How far in to start when only the share watched is known (picked up from Trakt or another
     * device), as a fraction; 0 when [getResumePosition] has the exact spot.
     */
    suspend fun getResumeFraction(id: String): Float {
        return withContext(Dispatchers.IO) {
            val item = dao.getHistoryItem(id)
            if (item == null || item.watched || !item.isShare) 0f else item.progress().coerceIn(0f, 0.97f)
        }
    }
}
