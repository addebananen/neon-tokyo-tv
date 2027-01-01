package com.lumera.app.ui.player

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lumera.app.data.local.AddonDao
import com.lumera.app.data.model.WatchHistoryEntity
import com.lumera.app.data.trakt.TraktScrobbleManager
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

private const val WATCHED_THRESHOLD = 0.90 // 90% — above Trakt's 80% minimum
private const val REWIND_AFTER_MS = 20 * 60 * 60_000L
private const val REWIND_MS = 10_000L

/** Where a title picks up again, and whether that is a little before where it was left (after hours away). */
internal fun resumePointOf(item: com.lumera.app.data.model.WatchHistoryEntity?): Pair<Long, Boolean> {
    if (item == null || item.watched || item.isShare) return 0L to false
    val position = item.position.coerceAtLeast(0L)
    val away = System.currentTimeMillis() - item.lastWatched
    return if (position > 60_000L && away > REWIND_AFTER_MS) (position - REWIND_MS) to true else position to false
}

@HiltViewModel
class PlayerViewModel @Inject constructor(
    private val dao: AddonDao,
    private val traktScrobbleManager: TraktScrobbleManager,
    private val tmdbService: com.lumera.app.data.tmdb.TmdbService,
    private val tmdbMetadata: com.lumera.app.data.tmdb.TmdbMetadataService,
    private val ratings: com.lumera.app.data.ratings.TitleRatings
) : ViewModel() {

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
    suspend fun getResumePoint(id: String): Pair<Long, Boolean> {
        if (id.isBlank()) return 0L to false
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
