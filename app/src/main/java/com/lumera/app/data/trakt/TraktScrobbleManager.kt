package com.lumera.app.data.trakt

import android.util.Log
import com.lumera.app.data.local.AddonDao
import com.lumera.app.data.model.trakt.TraktScrobbleEpisode
import com.lumera.app.data.model.trakt.TraktScrobbleMovie
import com.lumera.app.data.model.trakt.TraktScrobbleRequest
import com.lumera.app.data.model.trakt.TraktScrobbleShow
import com.lumera.app.data.remote.TraktSyncApiService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Handles Trakt scrobble events (start/pause/stop) during playback.
 *
 * Scrobble flow:
 * - start: user begins or resumes playback
 * - pause: user pauses
 * - stop:  user exits the player — if progress >= threshold, Trakt auto-marks as watched
 *
 * The playback ID format is:
 * - Movies: "tt1234567"
 * - Episodes: "tt1234567:1:3:0" (imdbId:season:episode:streamIndex)
 */
@Singleton
class TraktScrobbleManager @Inject constructor(
    private val traktSyncApi: TraktSyncApiService,
    private val traktAuthManager: TraktAuthManager,
    private val dao: AddonDao
) {
    companion object {
        private const val TAG = "TraktScrobble"
        private const val MIN_SCROBBLE_INTERVAL_MS = 5_000L
    }

    private var lastScrobbleTimeMs = 0L

    /** One word to Trakt at a time, in the order they were said (a pause must not land after its play). */
    private val inOrder = Mutex()

    /** Whether Trakt has the place of what was played since the start ([knows]). */
    private val known = java.util.concurrent.ConcurrentHashMap<String, Boolean>()

    /** What plays now; its place is on its way, not one that was missed. */
    @Volatile var playing: String? = null
        private set

    /** A place that did not reach Trakt: the next check hands it over (TraktSyncManager). */
    @Volatile var unsent = false

    /**
     * Called when playback starts or resumes. Trakt lets go of the place it had for the title then,
     * so until the pause or the stop has reached it, it knows of none: marked as known already here,
     * a title left without that pause (Home pressed, the power cut) was read as cleared on Trakt
     * by the next sync, and left Continue watching.
     */
    suspend fun scrobbleStart(playbackId: String, mediaType: String, positionMs: Long, durationMs: Long) {
        Log.d(TAG, "start: id=$playbackId, type=$mediaType")
        playing = playbackId
        send("start", playbackId, mediaType, positionMs, durationMs) { traktSyncApi.scrobbleStart(it) }
    }

    /**
     * Called when playback is paused.
     */
    suspend fun scrobblePause(playbackId: String, mediaType: String, positionMs: Long, durationMs: Long, force: Boolean = false) {
        Log.d(TAG, "pause: id=$playbackId, force=$force")
        if (playing == playbackId) playing = null
        if (!force && !isDebouncedOk()) { Log.d(TAG, "scrobblePause debounced"); return }
        send("pause", playbackId, mediaType, positionMs, durationMs) { traktSyncApi.scrobblePause(it) }
    }

    /**
     * Called when playback stops (user exits player).
     * If progress >= threshold, Trakt automatically marks the item as watched.
     */
    suspend fun scrobbleStop(playbackId: String, mediaType: String, positionMs: Long, durationMs: Long) {
        if (playing == playbackId) playing = null
        send("stop", playbackId, mediaType, positionMs, durationMs) { traktSyncApi.scrobbleStop(it) }
    }

    // ── Internal ──

    private suspend fun send(
        what: String, playbackId: String, mediaType: String, positionMs: Long, durationMs: Long,
        call: suspend (TraktScrobbleRequest) -> retrofit2.Response<okhttp3.ResponseBody>
    ) = withContext(Dispatchers.IO) {
        // (a profile without Trakt: what another one's knows is not this one's)
        if (!shouldScrobble()) { known.remove(playbackId); return@withContext }
        val progress = calculateProgress(positionMs, durationMs)
        val request = buildRequest(playbackId, mediaType, progress) ?: return@withContext
        inOrder.withLock {
            // (409: told twice within the hour, Trakt has it)
            val code = try {
                val response = call(request)
                if (!response.isSuccessful) Log.w(TAG, "$what error: ${response.code()} ${response.errorBody()?.string()}")
                response.code()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "$what failed for $playbackId", e)
                0
            }
            Log.d(TAG, "$what: $code progress=${"%.1f".format(progress)}%")
            val taken = code in 200..299 || code == 409
            // (a start that did not arrive changes nothing on Trakt)
            if (what == "start" && !taken) return@withLock
            // Trakt keeps no place under 1%
            mark(playbackId, what != "start" && taken && progress >= 1f)
            if (what != "start" && !taken && (code == 0 || code == 401 || code == 429 || code >= 500)) unsent = true
        }
    }

    /** Written on the title's own line, for the syncs to go by ([AddonDao.getScrobbledInProgressItems]). */
    private suspend fun mark(playbackId: String, there: Boolean) {
        known[playbackId] = there
        val item = dao.getHistoryItem(playbackId)
        if (item != null && item.scrobbled != there) dao.upsertHistory(item.copy(scrobbled = there))
        // If item doesn't exist yet, saveProgress will pick up the flag via knows()
    }

    /**
     * Whether Trakt has [playbackId]'s place, or null for one not played since the start
     * (PlayerViewModel saves it with every place).
     */
    fun knows(playbackId: String): Boolean? = known[playbackId]

    private fun shouldScrobble(): Boolean = traktAuthManager.getAccessToken() != null

    private fun isDebouncedOk(): Boolean {
        val now = System.currentTimeMillis()
        if (now - lastScrobbleTimeMs < MIN_SCROBBLE_INTERVAL_MS) return false
        lastScrobbleTimeMs = now
        return true
    }

    private fun calculateProgress(positionMs: Long, durationMs: Long): Float {
        if (durationMs <= 0L) return 0f
        return ((positionMs.toFloat() / durationMs.toFloat()) * 100f).coerceIn(0f, 100f)
    }

    /**
     * Build the scrobble request based on playback ID format.
     * Movies: TraktScrobbleMovie with IMDb ID
     * Episodes: TraktScrobbleShow + TraktScrobbleEpisode with season/episode numbers
     */
    private fun buildRequest(playbackId: String, mediaType: String, progress: Float): TraktScrobbleRequest? {
        if (mediaType == "series") {
            // Episode format: "tt1234567:1:3", "tmdb:1399:1:3" or either with ":0" (stream index)
            val (showId, season, episode) = TraktContentIds.episode(playbackId) ?: run {
                Log.w(TAG, "Invalid episode playback ID: $playbackId")
                return null
            }
            val ids = TraktContentIds.traktIds(showId) ?: run {
                Log.d(TAG, "No Trakt id for $playbackId")
                return null
            }
            return TraktScrobbleRequest(
                show = TraktScrobbleShow(ids = ids),
                episode = TraktScrobbleEpisode(season = season, number = episode),
                progress = progress
            )
        } else {
            // Movie format: "tt1234567" or "tmdb:603"
            val ids = TraktContentIds.traktIds(playbackId) ?: run {
                Log.d(TAG, "No Trakt id for $playbackId")
                return null
            }
            return TraktScrobbleRequest(movie = TraktScrobbleMovie(ids = ids), progress = progress)
        }
    }
}
