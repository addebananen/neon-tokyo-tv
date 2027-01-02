package com.lumera.app.ui.details

import android.content.Context
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lumera.app.data.local.AddonDao
import com.lumera.app.data.model.stremio.MetaItem
import com.lumera.app.data.model.stremio.MetaVideo
import com.lumera.app.data.model.stremio.Stream
import com.lumera.app.data.model.StreamQuality
import com.lumera.app.data.player.PlaybackTrackSelectionStore
import com.lumera.app.data.player.SourceSelectionStore
import com.lumera.app.data.profile.ProfileConfigurationManager
import com.lumera.app.data.repository.AddonRepository
import com.lumera.app.data.repository.SubtitleRepository
import com.lumera.app.data.stream.SourceRanker
import com.lumera.app.data.stream.StreamSortingService
import com.lumera.app.data.tmdb.TmdbEnrichment
import com.lumera.app.data.tmdb.TmdbEpisodeEnrichment
import com.lumera.app.data.tmdb.TmdbMetaPreview
import com.lumera.app.data.tmdb.TmdbMetadataService
import com.lumera.app.data.tmdb.TmdbService
import com.lumera.app.data.tmdb.TmdbVideoInfo
import com.lumera.app.domain.AddonSubtitle
import com.lumera.app.domain.episodePlaybackId
import com.lumera.app.domain.episodeStreamId
import com.lumera.app.data.trakt.TraktSyncManager
import com.lumera.app.livetv.VodCatalog
import com.lumera.app.livetv.VodLibrary
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.android.lifecycle.HiltViewModel
import com.lumera.app.data.model.SeriesNextUpEntity
import com.lumera.app.data.model.WatchHistoryEntity
import com.lumera.app.data.model.WatchlistEntity
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject

/** Neon Tokyo OS: this profile keeps the stills and stories of episodes ahead of it hidden (Plex's). */
internal object OsSpoilers {
    private const val PREFS = "neon_os_spoilers"
    val hidden = androidx.compose.runtime.mutableStateOf(false)
    private var loadedFor: Int? = -1

    fun load(context: Context, profileId: Int?) {
        if (loadedFor == profileId) return
        loadedFor = profileId
        hidden.value = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("p${profileId ?: 0}", false)
    }

    fun set(context: Context, profileId: Int?, on: Boolean) {
        loadedFor = profileId
        hidden.value = on
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("p${profileId ?: 0}", on).apply()
        android.util.Log.i("NeonFilm", "spoilers ${if (on) "hidden" else "shown"}")
    }
}

/** Neon Tokyo OS: how long the page, ready to stand, waits for the rows under its fold to come with it. */
private const val OS_ROWS_WAIT_MS = 180L

@HiltViewModel
class DetailsViewModel @Inject constructor(
    @ApplicationContext private val appContext: Context,
    private val dao: AddonDao,
    private val sourceSelectionStore: SourceSelectionStore,
    private val playbackTrackSelectionStore: PlaybackTrackSelectionStore,
    private val repository: AddonRepository,
    private val subtitleRepository: SubtitleRepository,
    private val profileConfigurationManager: ProfileConfigurationManager,
    private val streamSortingService: StreamSortingService,
    private val tmdbService: TmdbService,
    private val tmdbMetadataService: TmdbMetadataService,
    private val traktSyncManager: TraktSyncManager,
    private val titleRatings: com.lumera.app.data.ratings.TitleRatings
) : ViewModel() {

    /**
     * Neon Tokyo OS: what the profile thought of this title (-1 not for me, 1 liked, 2 loved, 0
     * not said), rated from its page as from its film's end or the title menu (critic film round 18:
     * the page itself had no way to say it).
     */
    private val _rating = MutableStateFlow(0)
    val rating: StateFlow<Int> = _rating

    /** Reads the rating of the title on the page again (once its meta is in, and after a film). */
    fun refreshRating() {
        val id = _state.value.meta?.id ?: return
        _rating.value = titleRatings.of(id)?.key ?: 0
    }

    /** Rates the title on the page by its key, or with 0 takes the rating back. */
    fun rate(key: Int) {
        val meta = _state.value.meta ?: return
        _rating.value = key
        titleRatings.set(meta.id, if (meta.type == "series") "series" else "movie", com.lumera.app.data.ratings.TitleRatings.Rating.of(key), viewModelScope)
    }

    /** Where a film or an episode was left: how far in, 0 to 1, how much of it is to come, and for whom its colours are kept. */
    data class LeftAt(val id: String, val share: Float, val leftMs: Long, val profile: Int?)

    /** Per-episode watch progress for the episodes sidebar. */
    data class EpisodeProgress(
        val progress: Float,  // 0.0–1.0
        val watched: Boolean
    )

    /**
     * The source Play will start, named under the button so the list rarely needs opening:
     * "4K · Dolby Vision · Atmos 7.1 · 18 GB · Instant" from Torrentio.
     */
    data class BestSource(
        val labels: List<String>,
        val addon: String?,
        /** The source this profile picked for the title last time, which Play reuses */
        val remembered: Boolean,
        /** How many sources it was chosen from */
        val count: Int,
        /** OS: the chips that are better than at the last visit ("4K" where it was 1080p) */
        val news: Set<String> = emptySet()
    )

    data class DetailsState(
        val meta: MetaItem? = null,
        val resolvedId: String? = null, // IMDb ID resolved from tmdb: prefixes, used for stream/subtitle fetching
        val contentKey: String? = null, // Tracks which item this state belongs to
        val isLoading: Boolean = true,
        /** Neither an add-on nor TMDB gave the page anything (no network, an add-on that is silent). */
        val loadFailed: Boolean = false,
        /** Neon Tokyo OS: what this box itself keeps of a title that didn't open (name and poster, from what was watched). */
        val kept: com.lumera.app.data.model.stremio.MetaItem? = null,
        val isLoadingStreams: Boolean = false,
        val resumePlaybackId: String? = null,
        val isMovieWatched: Boolean = false,
        /** A film started and not finished: how much of it is left, for "Ends at" on the page */
        val movieLeftMs: Long? = null,
        /** Neon Tokyo OS: where what Resume starts was left */
        val left: LeftAt? = null,
        val autoPlayStream: Stream? = null,
        val addonSubtitles: List<AddonSubtitle> = emptyList(),
        val availableStreams: List<Stream> = emptyList(),
        val sidebarState: SidebarState = SidebarState.Closed,
        val episodeProgressMap: Map<String, EpisodeProgress> = emptyMap(), // "S1:E3" → progress
        val episodeEnrichmentMap: Map<String, TmdbEpisodeEnrichment> = emptyMap(), // "S1:E3" → TMDB data
        // TMDB enrichment
        val tmdbEnabled: Boolean = false,
        val tmdbLoading: Boolean = false,
        val tmdbEnrichment: TmdbEnrichment? = null,
        val tmdbRecommendations: List<TmdbMetaPreview> = emptyList(),
        val tmdbTrailer: TmdbVideoInfo? = null,
        /** Neon Tokyo OS: the title's trailers, teasers and clips, for its "Trailers and extras" row. */
        val tmdbExtras: List<TmdbVideoInfo> = emptyList(),
        val tmdbCollection: List<TmdbMetaPreview> = emptyList(),
        val tmdbCollectionName: String? = null,
        /** This title's own TMDB id, to mark it in its collection's row ("This film"). */
        val tmdbSelfId: Int? = null,
        val bestSource: BestSource? = null,
        val findingBestSource: Boolean = false,
        /** OS: what the best source most likely is, until the add-ons have answered (its chips) */
        val likelySource: List<String> = emptyList(),
        /** OS: every prefetched source's release name, for Information's Audio line before the list is opened */
        val sourceNames: List<String> = emptyList(),
        /** Neon Tokyo OS: the streaming services the title is on in Sweden ("Netflix", "SVT Play"). */
        val streamingOn: List<String> = emptyList(),
        /** OS: the add-ons were asked and none had a source for it */
        val sourcesNone: Boolean = false,
        /** OS: "Look again" was pressed and the add-ons are being asked once more. */
        val lookingAgain: Boolean = false,
        /** OS: ...and they still had none. */
        val lookedAgain: Boolean = false,
        /** OS: nobody had it at the last visit either, so the page opens on "Look again" and not on a Play that changes its mind. */
        val noneLast: Boolean = false,
    )

    private val _state = MutableStateFlow(DetailsState())
    val state: StateFlow<DetailsState> = _state

    /** Reactive watchlist status — emits true/false as the current item's watchlist state changes. */
    @OptIn(ExperimentalCoroutinesApi::class)
    private val inWatchlist = com.lumera.app.os.OsAtOnce(
        viewModelScope,
        _state
            .map { it.resolvedId ?: it.meta?.id }
            .flatMapLatest { id -> if (id != null) dao.isInWatchlistFlow(id) else flowOf(false) }
    )
    val isInWatchlist: StateFlow<Boolean> = inWatchlist.shown
        .stateIn(viewModelScope, kotlinx.coroutines.flow.SharingStarted.WhileSubscribed(5000), false)

    private var loadDetailsJob: Job? = null
    private var loadStreamsJob: Job? = null
    private var tmdbEnrichmentJob: Job? = null
    private var loadRequestVersion: Long = 0L
    private var loadedContentKey: String? = null

    // Prefetched streams cache
    private var prefetchStreamsJob: Job? = null
    private var prefetchedStreamKey: String? = null
    private var prefetchedStreams: List<Stream>? = null
    private var prefetchedSubtitles: List<AddonSubtitle>? = null


    fun loadDetails(type: String, id: String, addonBaseUrl: String? = null) {
        val requestKey = "$type:$id"

        // Keep current details when reopening the same item (e.g., returning from player).
        if (
            loadedContentKey == requestKey &&
            _state.value.meta != null &&
            !_state.value.isLoading
        ) {
            refreshResumeStateIfNeeded(_state.value.meta)
            if (_state.value.sidebarState !is SidebarState.Closed) {
                _state.update { now -> now.copy(sidebarState = SidebarState.Closed) }
            }
            return
        }

        loadDetailsJob?.cancel()
        loadRequestVersion += 1
        val requestVersion = loadRequestVersion

        // Reset immediately so previous movie details never flash for a new item.
        _state.value = DetailsState(
            isLoading = true,
            resumePlaybackId = null,
            autoPlayStream = null,
            addonSubtitles = emptyList(),
            availableStreams = emptyList(),
            sidebarState = SidebarState.Closed
        )

        loadDetailsJob = viewModelScope.launch {
            try {
                // Resolve tmdb: IDs to IMDb IDs via TMDB API so all addons work consistently
                val isTmdbEnabled = profileConfigurationManager.getLastActiveProfileId()
                    ?.let { dao.getProfileById(it) }?.tmdbEnabled == true
                val resolvedId = if (isTmdbEnabled && id.startsWith("tmdb:", ignoreCase = true)) {
                    val tmdbNumericId = id.substringAfter(':').substringBefore(':').toIntOrNull()
                    val mediaType = tmdbService.normalizeMediaType(type)
                    tmdbNumericId?.let { tmdbService.tmdbToImdb(it, mediaType) } ?: id
                } else id

                val details = repository.resolveMetaDetails(type, resolvedId, addonBaseUrl)
                    ?: throw Exception("No meta found")
                if (requestVersion != loadRequestVersion) return@launch
                loadedContentKey = requestKey
                // (Neon Tokyo OS: opened again, from wherever, it stands on its own picture and words from the
                // first frame, also when it can't be read then: with no network it was the look's bare light)
                if (com.lumera.app.os.NeonOs.active) {
                    com.lumera.app.ui.components.DetailsHint.put("$type:$id", details.background, details.poster, details.name)
                    com.lumera.app.ui.components.DetailsHint.card("$type:$id", details)
                }
                // Use resolved ID for streams — guarantees IMDb format for stream addons
                val streamFetchId = if (details.id.startsWith("tt")) details.id else resolvedId
                val resumePlaybackId = if (details.type == "series") {
                    val latest = dao.getLatestSeriesEpisodeHistory("${streamFetchId}:%")
                    if (latest != null && !latest.watched) {
                        latest.id // In-progress episode — resume it
                    } else {
                        // All episodes watched or no history — use next-up if aired
                        val nextUp = dao.getSeriesNextUp(streamFetchId)
                        val today = java.time.LocalDate.now().toString()
                        val hasAired = nextUp != null && !nextUp.isComplete &&
                            (nextUp.nextReleased == null || nextUp.nextReleased <= today)
                        if (hasAired) {
                            "${streamFetchId}:${nextUp!!.nextSeason}:${nextUp.nextEpisode}"
                        } else null
                    }
                } else {
                    val movieHistory = dao.getHistoryItem(streamFetchId)
                    if (movieHistory?.watched == true) null else movieHistory?.id
                }
                val movieRecord = if (details.type != "series") dao.getHistoryItem(streamFetchId) else null
                val isMovieWatched = movieRecord?.watched == true
                // Build per-episode progress map for the episodes sidebar
                val episodeProgressMap = if (details.type == "series") {
                    buildEpisodeProgressMap(streamFetchId)
                } else emptyMap()

                val left = leftAt(resumePlaybackId)
                _state.update { now -> now.copy(
                    meta = details,
                    resolvedId = streamFetchId,
                    contentKey = requestKey,
                    isLoading = false,
                    resumePlaybackId = resumePlaybackId,
                    isMovieWatched = isMovieWatched,
                    movieLeftMs = movieLeft(movieRecord),
                    left = left,
                    episodeProgressMap = episodeProgressMap,
                    autoPlayStream = null,
                    addonSubtitles = emptyList(),
                    availableStreams = emptyList(),
                    tmdbEnrichment = null,
                    tmdbRecommendations = emptyList(),
                    tmdbTrailer = null,
                    tmdbExtras = emptyList(),
                    tmdbCollection = emptyList(),
                    tmdbCollectionName = null,
                    tmdbSelfId = null,
                    bestSource = null,
                    findingBestSource = true,
                    sourcesNone = false,
                    lookingAgain = false,
                    lookedAgain = false,
                    tmdbEnabled = isTmdbEnabled,
                    tmdbLoading = isTmdbEnabled
                ) }
                // Update next-up entry when details load
                if (details.type == "series") {
                    computeAndStoreNextUp(streamFetchId, details.name, details.poster, details.videos)
                }
                // Fire TMDB enrichment in background (non-blocking)
                loadTmdbEnrichment(details.type, streamFetchId, requestKey)

                // Prefetch streams so they're ready when the user hits Play
                val firstEpisode = if (resumePlaybackId == null && details.type == "series") {
                    details.videos
                        ?.filter { it.season > 0 && it.episode > 0 }
                        ?.minWithOrNull(compareBy<com.lumera.app.data.model.stremio.MetaVideo> { it.season }.thenBy { it.episode })
                } else null
                val prefetchId = when {
                    resumePlaybackId != null -> resumePlaybackId
                    firstEpisode != null -> episodeStreamId(streamFetchId, firstEpisode)
                    else -> streamFetchId
                }
                // The id Play remembers its source under, the same one DetailsScreen hands loadStreams
                val selectionId = firstEpisode?.let { episodePlaybackId(streamFetchId, it) } ?: prefetchId
                prefetchStreams(details.type, prefetchId, selectionId)
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                if (requestVersion != loadRequestVersion) return@launch
                loadedContentKey = null
                val kept = if (!com.lumera.app.os.NeonOs.active) null else runCatching {
                    dao.getHistoryItem(id)?.let { com.lumera.app.data.model.stremio.MetaItem(id = id, type = type, name = it.title, poster = it.poster) }
                }.getOrNull()
                if (requestVersion != loadRequestVersion) return@launch
                _state.update { now -> now.copy(
                    kept = kept,
                    meta = null,
                    isLoading = false,
                    loadFailed = true,
                    resumePlaybackId = null,
                    autoPlayStream = null,
                    addonSubtitles = emptyList(),
                    availableStreams = emptyList()
                ) }
            }
        }
    }

    /** What is left of a film started and not finished; null when unknown (or only a Trakt share) */
    private fun movieLeft(record: com.lumera.app.data.model.WatchHistoryEntity?): Long? {
        if (record == null || record.watched || record.isShare) return null
        if (record.duration <= 0L || record.position <= 60_000L) return null
        return (record.duration - record.position).takeIf { it > 60_000L }
    }

    /** Neon Tokyo OS: whose prints of the film lie on its page. */
    val osProfile: Int? get() = profileConfigurationManager.getLastActiveProfileId()

    /** Neon Tokyo OS: when [id] was last watched, a series by its latest episode; null when it never was. */
    suspend fun seenAt(id: String): Long? = runCatching {
        (dao.getHistoryItem(id) ?: dao.getLatestSeriesEpisodeHistory("$id:"))?.lastWatched
    }.getOrNull()

    /** Neon Tokyo OS: where [id], what Resume starts, was left; null for one not begun. */
    private suspend fun leftAt(id: String?): LeftAt? {
        if (id == null || !com.lumera.app.os.NeonOs.active) return null
        val r = dao.getHistoryItem(id)?.takeIf { !it.watched && !it.isShare && it.duration > 0L } ?: return null
        val share = (r.position.toFloat() / r.duration).coerceIn(0f, 1f)
        return if (share < 0.01f) null else LeftAt(id, share, (r.duration - r.position).coerceAtLeast(0L), profileConfigurationManager.getLastActiveProfileId())
    }

    private fun refreshResumeStateIfNeeded(meta: MetaItem?) {
        if (meta == null) {
            if (_state.value.resumePlaybackId != null) {
                _state.update { now -> now.copy(resumePlaybackId = null) }
            }
            return
        }

        viewModelScope.launch {
            // The history is kept under the id the page loaded streams with (the IMDb id), which
            // for some catalogs isn't the meta's own id: look under the same one as the first load
            val historyId = _state.value.resolvedId?.takeIf { _state.value.meta?.id == meta.id } ?: meta.id
            val resumePlaybackId = if (meta.type == "series") {
                val latest = dao.getLatestSeriesEpisodeHistory("${historyId}:%")
                if (latest != null && !latest.watched) {
                    latest.id
                } else {
                    val nextUp = dao.getSeriesNextUp(historyId)
                    val today = java.time.LocalDate.now().toString()
                    val hasAired = nextUp != null && !nextUp.isComplete &&
                        (nextUp.nextReleased == null || nextUp.nextReleased <= today)
                    if (hasAired) {
                        "${historyId}:${nextUp!!.nextSeason}:${nextUp.nextEpisode}"
                    } else null
                }
            } else {
                val movieHistory = dao.getHistoryItem(historyId)
                if (movieHistory?.watched == true) null else movieHistory?.id
            }
            val movieRecord = if (meta.type != "series") dao.getHistoryItem(historyId) else null
            val isMovieWatched = movieRecord?.watched == true
            if (_state.value.meta?.id == meta.id && _state.value.meta?.type == meta.type) {
                val episodeProgressMap = if (meta.type == "series") {
                    buildEpisodeProgressMap(historyId)
                } else emptyMap()
                val previousResume = _state.value.resumePlaybackId
                val left = leftAt(resumePlaybackId)
                _state.update { now -> now.copy(
                    resumePlaybackId = resumePlaybackId,
                    isMovieWatched = isMovieWatched,
                    movieLeftMs = movieLeft(movieRecord),
                    left = left,
                    autoPlayStream = null,
                    episodeProgressMap = episodeProgressMap
                ) }
                // Watched on to the next episode: the best source shown is for that one now,
                // and a source picked in the player is what Play reuses for a film
                if (meta.type == "series" && resumePlaybackId != null && resumePlaybackId != previousResume) {
                    prefetchStreams(meta.type, resumePlaybackId, resumePlaybackId)
                } else {
                    refreshBestSource()
                }
                // Update next-up after returning from player
                if (meta.type == "series") {
                    computeAndStoreNextUp(historyId, meta.name, meta.poster, meta.videos)
                }
            }
        }
    }

    fun refreshResumeState() {
        refreshResumeStateIfNeeded(_state.value.meta)
    }

    /**
     * Build a map of "S{season}:E{episode}" → EpisodeProgress from watch history.
     * Checks both with and without stream index suffix.
     */
    private suspend fun buildEpisodeProgressMap(seriesId: String): Map<String, EpisodeProgress> {
        val historyItems = dao.getSeriesEpisodeHistory("$seriesId:%")
        if (historyItems.isEmpty()) return emptyMap()

        val map = mutableMapOf<String, EpisodeProgress>()
        for (item in historyItems) {
            val (season, episode) = com.lumera.app.domain.seasonEpisodeOf(seriesId, item.id) ?: continue
            val key = "S${season}:E${episode}"

            // Keep the most recent entry if there are duplicates
            val existing = map[key]
            if (existing == null || (!existing.watched && item.watched)) {
                map[key] = EpisodeProgress(
                    progress = item.progress(),
                    watched = item.watched
                )
            }
        }
        return map
    }

    /**
     * Compute and store the next unwatched episode for a series.
     * Called when an episode is watched (auto or manual) and when details load.
     */
    suspend fun computeAndStoreNextUp(
        seriesId: String,
        title: String,
        poster: String?,
        videos: List<MetaVideo>?
    ) {
        if (videos.isNullOrEmpty()) return

        // Get all watched episodes for this series
        val progressMap = buildEpisodeProgressMap(seriesId)

        // If no episodes have been watched, remove the next-up entry entirely
        val hasAnyWatched = progressMap.values.any { it.watched }
        if (!hasAnyWatched) {
            dao.deleteSeriesNextUp(seriesId)
            return
        }

        // Sort episodes by season then episode number
        val sortedEpisodes = videos
            .filter { it.season > 0 && it.episode > 0 }
            .sortedWith(compareBy({ it.season }, { it.episode }))

        if (sortedEpisodes.isEmpty()) return

        // Find the first unwatched episode
        val nextEpisode = sortedEpisodes.firstOrNull { ep ->
            val key = "S${ep.season}:E${ep.episode}"
            progressMap[key]?.watched != true
        }

        val existing = dao.getSeriesNextUp(seriesId)

        if (nextEpisode != null) {
            val epTitle = nextEpisode.title.takeIf { it.isNotBlank() && it != "Episode" }
            // Only update timestamp if the next episode actually changed
            val unchanged = existing != null &&
                !existing.isComplete &&
                existing.nextSeason == nextEpisode.season &&
                existing.nextEpisode == nextEpisode.episode
            // Badge: set when show was complete and now has a new episode
            // Keep if unchanged (user hasn't watched the new ep yet)
            // Clear once user watches the episode (next computeAndStoreNextUp will have a different next ep)
            val revived = existing?.isComplete == true
            val badgeState = when {
                revived -> true
                unchanged -> existing?.isNewEpisode ?: false
                else -> false
            }
            dao.upsertSeriesNextUp(
                SeriesNextUpEntity(
                    seriesId = seriesId,
                    title = title,
                    poster = poster ?: existing?.poster,
                    nextSeason = nextEpisode.season,
                    nextEpisode = nextEpisode.episode,
                    nextEpisodeTitle = epTitle,
                    nextReleased = nextEpisode.released?.take(10),
                    isComplete = false,
                    isNewEpisode = badgeState,
                    updatedAt = if (unchanged) existing.updatedAt else System.currentTimeMillis()
                )
            )
        } else {
            // All local episodes watched — mark as complete locally.
            // If Trakt knows about a future episode, syncSeriesNextUp will correct this.
            val alreadyComplete = existing?.isComplete == true
            dao.upsertSeriesNextUp(
                SeriesNextUpEntity(
                    seriesId = seriesId,
                    title = title,
                    poster = poster ?: existing?.poster,
                    nextSeason = 0,
                    nextEpisode = 0,
                    nextEpisodeTitle = null,
                    nextReleased = null,
                    isComplete = true,
                    updatedAt = if (alreadyComplete) existing.updatedAt else System.currentTimeMillis()
                )
            )
        }
    }

    private fun loadTmdbEnrichment(type: String, videoId: String, contentKey: String) {
        tmdbEnrichmentJob?.cancel()
        tmdbEnrichmentJob = viewModelScope.launch(Dispatchers.IO) {
            try {
                // Check if TMDB is enabled for the active profile
                val profileId = profileConfigurationManager.getLastActiveProfileId()
                val profile = profileId?.let { dao.getProfileById(it) }
                if (profile?.tmdbEnabled != true) {
                    _state.update { now -> now.copy(tmdbEnabled = false, tmdbLoading = false) }
                    return@launch
                }

                _state.update { now -> now.copy(tmdbEnabled = true, tmdbLoading = true) }

                val language = profile.tmdbLanguage.ifBlank { null } ?: "en"
                val mediaType = tmdbService.normalizeMediaType(type)

                // Resolve TMDB ID — if unresolvable (e.g. Kitsu IDs), stop loading and show addon data
                val tmdbId = tmdbService.ensureTmdbId(videoId, mediaType)
                if (tmdbId == null) {
                    _state.update { now -> now.copy(tmdbLoading = false) }
                    return@launch
                }

                // Fetch enrichment, recommendations, and videos in parallel
                val enrichmentDeferred = async { tmdbMetadataService.fetchEnrichment(tmdbId, mediaType, language) }
                val recommendationsDeferred = async { tmdbMetadataService.fetchRecommendations(tmdbId, mediaType, language) }
                val trailerDeferred = async { tmdbMetadataService.fetchBestTrailerKey(tmdbId, mediaType, language) }
                val streamingDeferred = async { if (com.lumera.app.os.NeonOs.active) tmdbMetadataService.fetchStreamingOn(tmdbId, mediaType) else emptyList() }
                // Neon Tokyo OS: every trailer and clip TMDB has (in English when the language has none)
                val extrasDeferred = async {
                    if (!com.lumera.app.os.NeonOs.active) emptyList()
                    else runCatching {
                        tmdbMetadataService.fetchVideos(tmdbId, mediaType, language).ifEmpty {
                            if (language.startsWith("en")) emptyList() else tmdbMetadataService.fetchVideos(tmdbId, mediaType, "en")
                        }.distinctBy { it.key }.take(12)
                    }.getOrDefault(emptyList())
                }

                val enrichment = enrichmentDeferred.await()
                // (the other films of its series, asked for beside the rest; Google TV asks last)
                val collectionDeferred = if (com.lumera.app.os.NeonOs.active) async {
                    enrichment?.collectionId?.let { tmdbMetadataService.fetchCollection(it, language) }.orEmpty()
                } else null
                // Neon Tokyo OS: the page stands as soon as what it opens with is in (its name, its
                // picture, its story). The rows under the fold get a moment to come with it, which
                // is all they need when the card was rested on, and otherwise come into their places
                // after: the page waited for the slowest of six answers before (perceived latency)
                if (com.lumera.app.os.NeonOs.active && enrichment != null) {
                    kotlinx.coroutines.withTimeoutOrNull(OS_ROWS_WAIT_MS) {
                        kotlinx.coroutines.joinAll(recommendationsDeferred, trailerDeferred, extrasDeferred, collectionDeferred!!)
                    }
                    if (!recommendationsDeferred.isCompleted || !trailerDeferred.isCompleted || !extrasDeferred.isCompleted) {
                        _state.update { now -> if (now.contentKey != contentKey) now else now.copy(
                            meta = now.meta?.let { overlaid(it, enrichment) },
                            tmdbLoading = false,
                            tmdbEnrichment = enrichment,
                            tmdbSelfId = tmdbId.toIntOrNull()
                        ) }
                    }
                }
                val recommendations = recommendationsDeferred.await()
                val trailer = trailerDeferred.await()
                val extras = extrasDeferred.await()

                // Fetch collection if available (movies only)
                // (the OS shows the page first, and that row comes into its place: a film read ahead
                // stood dark until its series and the services that stream it had answered, and
                // only then drew what it had had all along; the speed critic, round 27)
                val collection = if (collectionDeferred != null) {
                    if (collectionDeferred.isCompleted) collectionDeferred.await() else emptyList()
                } else if (enrichment?.collectionId != null) {
                    tmdbMetadataService.fetchCollection(enrichment.collectionId, language)
                } else emptyList()

                // Only update if we're still showing the same content
                if (_state.value.contentKey != contentKey) return@launch

                // Apply enrichment — overlay TMDB data onto existing metadata where it adds value
                val currentMeta = _state.value.meta
                val enrichedMeta = if (currentMeta != null && enrichment != null) overlaid(currentMeta, enrichment) else currentMeta

                // (the OS shows the page now: a series with thirty seasons kept it dark until the
                // last of them had been asked for, one after another; the speed critic, round 19)
                val pageFirst = com.lumera.app.os.NeonOs.active
                if (pageFirst) _state.update { now -> if (now.contentKey != contentKey) now else now.copy(
                    meta = enrichedMeta,
                    tmdbLoading = false,
                    tmdbEnrichment = enrichment,
                    tmdbRecommendations = recommendations,
                    tmdbTrailer = trailer,
                    tmdbExtras = extras,
                    tmdbCollection = collection,
                    tmdbCollectionName = enrichment?.collectionName,
                    tmdbSelfId = tmdbId.toIntOrNull()
                ) }

                // Fetch per-episode enrichment for series (synopsis, runtime, thumbnails)
                val episodeEnrichmentMap = if (mediaType == "tv" && tmdbId != null) {
                    val seasons = enrichedMeta?.videos
                        ?.filter { it.season > 0 }
                        ?.map { it.season }
                        ?.distinct() ?: emptyList()
                    if (seasons.isNotEmpty()) {
                        val raw = tmdbMetadataService.fetchEpisodeEnrichment(tmdbId, seasons, language)
                        raw.mapKeys { (key, _) -> "S${key.first}:E${key.second}" }
                    } else emptyMap()
                } else emptyMap()

                // Neon Tokyo OS: where else it streams here, for the page's Information (critic
                // film round 30: the Apple TV and Google TV apps say which services have a title)
                val streamingOn = streamingDeferred.await()
                if (streamingOn.isNotEmpty()) Log.i("NeonFilm", "streaming on: ${streamingOn.joinToString()}")
                _state.update { now -> if (now.contentKey != contentKey) now else now.copy(
                    meta = enrichedMeta,
                    tmdbLoading = false,
                    tmdbEnrichment = enrichment,
                    streamingOn = streamingOn,
                    tmdbRecommendations = recommendations,
                    tmdbTrailer = trailer,
                    tmdbExtras = extras,
                    tmdbCollection = collectionDeferred?.await() ?: collection,
                    tmdbCollectionName = enrichment?.collectionName,
                    tmdbSelfId = tmdbId.toIntOrNull(),
                    episodeEnrichmentMap = episodeEnrichmentMap
                ) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("DetailsViewModel", "TMDB enrichment failed: ${e.message}")
                _state.update { now -> now.copy(tmdbLoading = false) }
            }
        }
    }

    // ── Mark episode watched/unwatched ──

    fun toggleMovieWatched() {
        val meta = _state.value.meta ?: return
        if (meta.type == "series") return
        val itemId = _state.value.resolvedId ?: meta.id
        val isCurrentlyWatched = _state.value.isMovieWatched

        // (shown at the press; the button waited for Trakt's answer before it turned)
        _state.update { now -> now.copy(isMovieWatched = !isCurrentlyWatched, resumePlaybackId = null, left = null) }
        viewModelScope.launch(Dispatchers.IO + NonCancellable) { marking.withLock {
            if (isCurrentlyWatched) {
                dao.deleteHistoryItem(itemId)
                traktSyncManager.pushMovieUnwatched(itemId)
            } else {
                // Marked as known to Trakt only once Trakt has it: the next pull drops a "known" item
                // Trakt lacks, and an unknown one is sent up when Trakt is linked
                val entry = WatchHistoryEntity(
                    id = itemId,
                    title = meta.name,
                    poster = meta.poster,
                    position = 0L,
                    duration = 0L,
                    lastWatched = System.currentTimeMillis(),
                    type = "movie",
                    watched = true
                )
                dao.upsertHistory(entry)
                if (traktSyncManager.pushMovieWatched(itemId)) dao.upsertHistory(entry.copy(scrobbled = true))
            }
        } }
    }

    /** Neon Tokyo OS: this profile's spoiler choice, read once the page opens. */
    fun loadSpoilers() {
        if (com.lumera.app.os.NeonOs.active) OsSpoilers.load(appContext, profileConfigurationManager.getLastActiveProfileId())
    }

    fun setSpoilersHidden(on: Boolean) {
        OsSpoilers.set(appContext, profileConfigurationManager.getLastActiveProfileId(), on)
    }

    fun toggleEpisodeWatched(episode: MetaVideo) {
        val meta = _state.value.meta ?: return
        val streamId = _state.value.resolvedId ?: meta.id
        val key = "S${episode.season}:E${episode.episode}"
        val currentProgress = _state.value.episodeProgressMap[key]
        val isCurrentlyWatched = currentProgress?.watched ?: false

        // (the tick turns at the press: it came after Trakt had answered)
        val mine = showMarked(listOf(key), watched = !isCurrentlyWatched)
        viewModelScope.launch(Dispatchers.IO + NonCancellable) { marking.withLock {
            if (isCurrentlyWatched) {
                // Unmark: remove watched entry from history
                val playbackId = "$streamId:${episode.season}:${episode.episode}"
                dao.deleteHistoryItem(playbackId)
                // Also try with stream index variants
                dao.getSeriesEpisodeHistory("$playbackId:%").forEach {
                    dao.deleteHistoryItem(it.id)
                }
                traktSyncManager.pushEpisodeUnwatched(streamId, episode.season, episode.episode)
            } else {
                // Mark as watched: create a watched history entry
                val playbackId = "$streamId:${episode.season}:${episode.episode}"
                val entry = WatchHistoryEntity(
                    id = playbackId,
                    title = episode.title.takeIf { it.isNotBlank() && it != "Episode" }
                        ?: "S${episode.season}:E${episode.episode} - ${meta.name}",
                    poster = meta.poster,
                    position = 0L,
                    duration = 0L,
                    lastWatched = System.currentTimeMillis(),
                    type = "series",
                    watched = true
                )
                dao.upsertHistory(entry)
                if (traktSyncManager.pushEpisodeWatched(streamId, episode.season, episode.episode)) {
                    dao.upsertHistory(entry.copy(scrobbled = true))
                }
            }

            // Refresh the progress map and next-up entry
            val updatedMap = buildEpisodeProgressMap(streamId)
            if (mine == marks) _state.update { now -> now.copy(episodeProgressMap = updatedMap) }
            computeAndStoreNextUp(streamId, meta.name, meta.poster, meta.videos)
        } }
    }

    /** One marking at a time, in the order they were pressed (the history, then Trakt). */
    private val marking = kotlinx.coroutines.sync.Mutex()

    /** Counts the markings, so only the last one's reading of the history is shown. */
    @Volatile
    private var marks = 0

    /** Shows the episodes under [keys] ("S1:E3") as [watched] or not, now; returns this marking's number. */
    private fun showMarked(keys: Collection<String>, watched: Boolean): Int {
        _state.update { now ->
            now.copy(episodeProgressMap = if (watched) now.episodeProgressMap + keys.associateWith { EpisodeProgress(progress = 0f, watched = true) }
                else now.episodeProgressMap - keys.toSet())
        }
        return ++marks
    }

    /**
     * Neon Tokyo OS: every episode out so far marked watched in one go, or, when all of them
     * already are, taken back (Apple TV's "Mark as Watched" on a whole show).
     */
    fun toggleSeriesWatched() {
        val meta = _state.value.meta ?: return
        if (meta.type != "series") return
        val aired = airedEpisodes(meta.videos)
        if (aired.isEmpty()) return
        val map = _state.value.episodeProgressMap
        val allSeen = aired.all { map["S${it.season}:E${it.episode}"]?.watched == true }
        markEpisodes(aired, watched = !allSeen, what = "series")
    }

    /**
     * Neon Tokyo OS: hold OK on an episode, "Mark watched up to here": it and every episode out
     * before it marked watched (Plex and Infuse offer it; catching up on a show begun elsewhere).
     */
    fun markWatchedUpTo(episode: MetaVideo) {
        val meta = _state.value.meta ?: return
        if (meta.type != "series") return
        val upTo = episodesUpTo(meta.videos, episode.season, episode.episode)
        if (upTo.isEmpty()) return
        markEpisodes(upTo, watched = true, what = "up to S${episode.season} E${episode.episode}")
    }

    /** Marks [episodes] watched (only those not yet) or takes them all back, Trakt in one request. */
    private fun markEpisodes(episodes: List<MetaVideo>, watched: Boolean, what: String) {
        val meta = _state.value.meta ?: return
        val streamId = _state.value.resolvedId ?: meta.id
        val map = _state.value.episodeProgressMap
        val mine = showMarked(episodes.map { "S${it.season}:E${it.episode}" }, watched)
        viewModelScope.launch(Dispatchers.IO + NonCancellable) { marking.withLock {
            if (!watched) {
                episodes.forEach { ep ->
                    val playbackId = "$streamId:${ep.season}:${ep.episode}"
                    dao.deleteHistoryItem(playbackId)
                    dao.getSeriesEpisodeHistory("$playbackId:%").forEach { dao.deleteHistoryItem(it.id) }
                }
                traktSyncManager.pushEpisodesWatched(streamId, episodes.map { it.season to it.episode }, watched = false)
            } else {
                val now = System.currentTimeMillis()
                val fresh = episodes.filter { map["S${it.season}:E${it.episode}"]?.watched != true }
                val entries = fresh.map { ep ->
                    WatchHistoryEntity(
                        id = "$streamId:${ep.season}:${ep.episode}",
                        title = ep.title.takeIf { it.isNotBlank() && it != "Episode" }
                            ?: "S${ep.season}:E${ep.episode} - ${meta.name}",
                        poster = meta.poster,
                        position = 0L,
                        duration = 0L,
                        lastWatched = now,
                        type = "series",
                        watched = true
                    )
                }
                entries.forEach { dao.upsertHistory(it) }
                if (fresh.isNotEmpty() && traktSyncManager.pushEpisodesWatched(streamId, fresh.map { it.season to it.episode }, watched = true)) {
                    entries.forEach { dao.upsertHistory(it.copy(scrobbled = true)) }
                }
            }
            val updatedMap = buildEpisodeProgressMap(streamId)
            if (mine == marks) _state.update { now -> now.copy(episodeProgressMap = updatedMap) }
            computeAndStoreNextUp(streamId, meta.name, meta.poster, meta.videos)
            Log.i("NeonFilm", "$what ${if (watched) "watched" else "unwatched"}: ${episodes.size} episodes")
        } }
    }

    // 1. Open Episodes (Series)
    fun openEpisodes() {
        val videos = _state.value.meta?.videos ?: emptyList()
        _state.update { now -> now.copy(
            autoPlayStream = null,
            addonSubtitles = emptyList(),
            availableStreams = emptyList(),
            sidebarState = SidebarState.Episodes(videos)
        ) }
    }

    private fun prefetchStreams(type: String, id: String, selectionId: String = id) {
        prefetchStreamsJob?.cancel()
        bestSourceJob?.cancel()
        val key = "$type:$id"
        prefetchedStreamKey = key
        prefetchedStreams = null
        prefetchedSubtitles = null
        prefetchedSelectionId = selectionId
        _state.update { now -> now.copy(bestSource = null, findingBestSource = true, sourcesNone = false, noneLast = com.lumera.app.os.NeonOs.active && OsSourceNews.noneKnown(key)) }
        if (com.lumera.app.os.NeonOs.active) viewModelScope.launch {
            val likely = withContext(Dispatchers.IO) { OsSourceNews.likely(appContext, key) }
            val none = withContext(Dispatchers.IO) { OsSourceNews.noneLast(appContext, key) }
            if (prefetchedStreamKey == key) _state.update { now -> now.copy(likelySource = if (none) emptyList() else likely, noneLast = none) }
        }
        val coming = SourcesSoFar()
        prefetchSoFar = coming
        prefetchStreamsJob = viewModelScope.launch {
            try {
                val (streams, subtitles) = fetchSources(type, id, coming)
                prefetchedStreams = streams
                prefetchedSubtitles = subtitles
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Prefetch failed silently — loadStreams will fetch fresh
            }
            showBestSource(type, key)
        }
    }

    private var lookAgainJob: Job? = null

    /** What the page's Play asks the sources for: the film, or the episode it would start. */
    val osAskedFor: String? get() = prefetchedStreamKey?.substringAfter(':')

    /** Neon Tokyo OS: nobody has it; the box is to say so once somebody does ([OsTellHere]), or not after all. */
    fun tellWhenHere() {
        val meta = _state.value.meta ?: return
        val play = osAskedFor ?: return
        com.lumera.app.ui.watchlist.OsTellHere.toggle(appContext, com.lumera.app.ui.watchlist.OsTellHere.Ask(
            osProfile ?: return, meta.type, play, meta.id, meta.name, meta.releaseInfo?.let(VodCatalog::yearIn), meta.poster, meta.background, meta.logo
        ))
    }

    /**
     * Neon Tokyo OS: no add-on had it, and OK on "Look again" asks them all once more, on the page
     * itself. (It opened the list of sources instead, empty, on the answer from before.)
     */
    fun lookAgain() {
        val key = prefetchedStreamKey ?: return
        if (_state.value.lookingAgain) return
        android.util.Log.i("NeonSources", "looking again: $key")
        _state.update { now -> now.copy(lookingAgain = true, lookedAgain = false) }
        lookAgainJob?.cancel()
        lookAgainJob = viewModelScope.launch {
            prefetchStreams(key.substringBefore(':'), key.substringAfter(':'), prefetchedSelectionId ?: key.substringAfter(':'))
            val asked = prefetchStreamsJob
            // (offline they answer in no time: long enough to be seen to look)
            delay(700)
            asked?.join()
            if (prefetchedStreamKey != key) return@launch
            android.util.Log.i("NeonSources", "looked again: ${if (_state.value.bestSource == null) "still none" else "found"}")
            _state.update { now -> now.copy(lookingAgain = false, lookedAgain = now.bestSource == null, sourcesNone = now.bestSource == null) }
        }
    }

    /** What has come of a title's sources while the slowest add-on is still awaited. */
    private class SourcesSoFar {
        val since = android.os.SystemClock.elapsedRealtime()
        @Volatile var service: List<Stream> = emptyList()
        @Volatile var addons: List<Stream> = emptyList()
        @Volatile var subtitles: List<AddonSubtitle> = emptyList()
        /** When every source was in (0: not yet), the subtitles perhaps still on their way. */
        @Volatile var sourcesAt = 0L
        /** Everything, once everyone has answered (or run out of time). */
        @Volatile var all: Pair<List<Stream>, List<AddonSubtitle>>? = null
        fun now(): Pair<List<Stream>, List<AddonSubtitle>> = all ?: ((service + addons) to subtitles)
    }
    private var prefetchSoFar = SourcesSoFar()

    private var bestSourceJob: Job? = null
    private var prefetchedSelectionId: String? = null
    // OS: what got better since the last visit, kept for the whole visit (the store already
    // holds the new best, so a second look in the same visit would find nothing new)
    private val sourceNews = HashMap<String, Set<String>>()

    /** Names the source Play will start, after the sources were fetched or the player closed. */
    private fun refreshBestSource() {
        val key = prefetchedStreamKey ?: return
        if (prefetchedStreams == null) return
        bestSourceJob?.cancel()
        bestSourceJob = viewModelScope.launch { showBestSource(key.substringBefore(':'), key) }
    }

    private suspend fun showBestSource(type: String, key: String) {
        val raw = prefetchedStreams
        if (raw == null || prefetchedStreamKey != key) {
            if (prefetchedStreamKey == key) _state.update { now -> now.copy(bestSource = null, findingBestSource = false) }
            return
        }
        val best = try {
            val profile = profileConfigurationManager.getLastActiveProfileId()?.let { dao.getProfileById(it) }
            val (streams, _) = rankForProfile(raw, type == "series")
            val remembered = if (profile?.rememberSourceSelection != false) {
                prefetchedSelectionId?.let { sourceSelectionStore.findPreferredStream(it, streams) }
            } else null
            val pick = remembered ?: streams.firstOrNull { !it.url.isNullOrBlank() || !it.infoHash.isNullOrBlank() }
            pick?.let {
                val caps = streamSortingService.playbackCaps
                BestSource(
                    labels = withContext(Dispatchers.Default) { SourceRanker.labels(SourceRanker.features(it), caps) },
                    addon = if (it.addonTransportUrl == VodLibrary.TRANSPORT) "Your IPTV service"
                            // (named as the sheet of sources names it, the name in its brackets
                            // first: "Neon CI" here and "Neon CI Sources" there, critic film round 14)
                            else it.name?.substringAfter("[", "")?.substringBefore("]")?.trim()?.takeIf { n -> n.isNotEmpty() }
                                ?: SourceRanker.addonLabel(it)?.takeUnless { name -> name.equals("4K", true) || name.equals("1080p", true) },
                    remembered = remembered != null,
                    count = streams.size
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
        if (prefetchedStreamKey != key) return
        val shown = if (com.lumera.app.os.NeonOs.active && best != null && !best.remembered) {
            val fresh = withContext(Dispatchers.IO) { OsSourceNews.check(appContext, key, best.labels, System.currentTimeMillis()) }
            if (fresh != null) {
                sourceNews[key] = fresh
                android.util.Log.i("NeonSources", "source news: $key ${fresh.joinToString(" ")}")
            }
            sourceNews[key]?.let { best.copy(news = it) } ?: best
        } else best
        if (prefetchedStreamKey != key) return
        if (com.lumera.app.os.NeonOs.active && best != null) com.lumera.app.ui.watchlist.OsTellHere.done(appContext, osProfile, key.substringAfter(':'))
        // (offline nobody was asked)
        if (com.lumera.app.os.NeonOs.active && (raw.isNotEmpty() || com.lumera.app.data.Online.connected(appContext))) withContext(Dispatchers.IO) { OsSourceNews.none(appContext, key, raw.isEmpty()) }
        val names = if (com.lumera.app.os.NeonOs.active) raw.map { st -> st.description ?: st.title ?: st.name ?: "" } else emptyList()
        _state.update { now -> now.copy(bestSource = shown, findingBestSource = false, sourceNames = names, sourcesNone = com.lumera.app.os.NeonOs.active && raw.isEmpty()) }
        warmBestSource(key)
    }

    private var warmJob: Job? = null

    /**
     * Quick start: the source Play will start is made ready while the page is read, after a
     * moment so paging past titles costs nothing. Never torrents or the IPTV service.
     */
    private fun warmBestSource(key: String) {
        warmJob?.cancel()
        val raw = prefetchedStreams ?: return
        warmJob = viewModelScope.launch {
            delay(WARM_DELAY_MS)
            if (prefetchedStreamKey != key) return@launch
            val (streams, _) = rankForProfile(raw, key.startsWith("series"))
            val profile = profileConfigurationManager.getLastActiveProfileId()?.let { dao.getProfileById(it) }
            val remembered = if (profile?.rememberSourceSelection != false) {
                prefetchedSelectionId?.let { sourceSelectionStore.findPreferredStream(it, streams) }
            } else null
            val pick = remembered ?: streams.firstOrNull { !it.url.isNullOrBlank() || !it.infoHash.isNullOrBlank() } ?: return@launch
            if (pick.addonTransportUrl == VodLibrary.TRANSPORT) return@launch
            val url = pick.url?.trim()?.takeIf { it.isNotEmpty() } ?: return@launch
            com.lumera.app.data.player.PlaybackWarmup.warm(appContext, url)
        }
    }

    override fun onCleared() {
        warmJob?.cancel()
        super.onCleared()
    }

    /**
     * The sources in the order Play and the list use: the household's own service first (never
     * filtered, it is what they pay for), then the addons' sources filtered and ranked by the
     * profile's settings. Ranking reads every source's text, so it runs off the main thread.
     * Returns the list and how many sources the filters kept out.
     */
    private suspend fun rankForProfile(rawStreams: List<Stream>, isEpisode: Boolean): Pair<List<Stream>, Int> {
        val activeProfileId = profileConfigurationManager.getLastActiveProfileId()
        val profile = activeProfileId?.let { dao.getProfileById(it) }
        val (ownStreams, addonStreams) = rawStreams.partition { it.addonTransportUrl == VodLibrary.TRANSPORT }
        val sortedStreams = if (profile?.sourceSortingEnabled != false) {
            val enabledQualities = StreamSortingService.parseEnabledQualities(profile?.sourceEnabledQualities ?: "4k,1080p,720p,unknown")
            val excludePhrases = StreamSortingService.parseExcludePhrases(profile?.sourceExcludePhrases ?: "")
            val addonSortOrders = dao.getAllAddons().firstOrNull()
                ?.associate { it.transportUrl to it.sortOrder } ?: emptyMap()
            val excludedFormats = StreamSortingService.parseExcludedFormats(profile?.sourceExcludedFormats ?: "")
            val runtime = _state.value.tmdbEnrichment?.runtimeMinutes ?: _state.value.meta?.runtime?.let(SourceRanker::runtimeMinutesIn)
            withContext(Dispatchers.Default) {
                streamSortingService.sortAndFilter(
                    addonStreams, enabledQualities, excludePhrases, addonSortOrders,
                    profile?.sourceSortPrimary ?: StreamSortingService.SORT_SMART,
                    profile?.sourceMaxSizeGb ?: 0, excludedFormats,
                    runtimeMinutes = runtime, isEpisode = isEpisode,
                    anime = _state.value.meta.let { SourceRanker.looksAnime(it?.id, it?.type, it?.genres) }
                )
            }
        } else addonStreams
        val streams = ownStreams + sortedStreams
        return streams to (rawStreams.size - streams.size).coerceAtLeast(0)
    }

    /**
     * The sources and addon subtitles for one title, fetched side by side. Subtitles are extra:
     * an addon that fails them costs nothing, and a failure never escapes past the caller's catch.
     */
    private suspend fun fetchSources(type: String, id: String, coming: SourcesSoFar): Pair<List<Stream>, List<AddonSubtitle>> = coroutineScope {
        val streams = async { repository.getStreams(type, id) { coming.addons = it } }
        val service = async { serviceStreams(type, id).also { coming.service = it } }
        val subtitles = async {
            try {
                subtitleRepository.getSubtitles(type, id).also { coming.subtitles = it }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                emptyList()
            }
        }
        val sources = service.await() + streams.await()
        coming.sourcesAt = android.os.SystemClock.elapsedRealtime()
        (sources to subtitles.await()).also { coming.all = it }
    }

    private fun playable(stream: Stream) = !stream.url.isNullOrBlank() || !stream.infoHash.isNullOrBlank()

    /**
     * Neon Tokyo OS: waits for [fetch], but not for an add-on that hangs: that one held every
     * other's sources back for up to 20 s (the speed critic, round 19). After a few seconds what has
     * come is enough, and with a remembered source ([rememberedFor]) after a little longer, unless
     * that very source is there already.
     */
    private suspend fun awaitSources(fetch: Job, coming: SourcesSoFar, rememberedFor: String?) {
        if (!com.lumera.app.os.NeonOs.active) return fetch.join()
        fun waited() = android.os.SystemClock.elapsedRealtime() - coming.since
        withTimeoutOrNull((SOURCES_PATIENCE_MS - waited()).coerceAtLeast(1L)) {
            // (every source in, the subtitles get a moment more and no longer: slow ones alone
            // held Play back for the whole of it)
            while (fetch.isActive && coming.sourcesAt.let { it == 0L || android.os.SystemClock.elapsedRealtime() - it < SUBTITLES_PATIENCE_MS }) delay(50L)
        }
        while (fetch.isActive) {
            val here = coming.now().first
            if (here.any(::playable) && (rememberedFor == null || waited() > REMEMBERED_PATIENCE_MS ||
                    sourceSelectionStore.findPreferredStream(rememberedFor, here) != null)
            ) return
            delay(150L)
        }
    }

    /**
     * The household IPTV service's own copy of this title, when it has one. Matched by TMDB id
     * where both sides know it, else by name and year; never more than a short wait on top.
     */
    private suspend fun serviceStreams(type: String, id: String): List<Stream> {
        val meta = _state.value.meta ?: return emptyList()
        // Only for the title on screen: a prefetch can outlive a jump to another title
        if (meta.type != type) return emptyList()
        return try {
            withTimeoutOrNull(SERVICE_TIMEOUT_MS) {
                val tmdb = withTimeoutOrNull(5_000) {
                    runCatching { tmdbService.ensureTmdbId(meta.id, meta.type) }.getOrNull()
                }
                // The episode as the title's own list numbers it, whatever shape its id has
                val episode = meta.videos?.firstOrNull { it.id == id && it.season > 0 && it.episode > 0 }?.let { it.season to it.episode }
                VodLibrary.streams(appContext, type, id, meta.name, meta.releaseInfo?.let(VodCatalog::yearIn), tmdb, episode)
            }.orEmpty()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }
    }

    // 2. Open Sources (Movie OR Specific Episode)
    fun loadStreams(
        type: String,
        id: String,
        displayTitle: String,
        sourceSelectionId: String = id,
        forceSourcePicker: Boolean = false,
        autoSelectSource: Boolean = false,
        rememberSourceSelection: Boolean = true
    ) {
        loadStreamsJob?.cancel()
        loadStreamsJob = viewModelScope.launch {
            // Show immediate loading feedback:
            // - Show sources sidebar when user needs to pick manually
            // - Centered spinner when auto-resolve is expected (auto-select or remembered source)
            val hasRemembered = rememberSourceSelection && sourceSelectionStore.hasRememberedSelection(sourceSelectionId)
            val showSidebar = forceSourcePicker || (!autoSelectSource && !hasRemembered)

            _state.update { now -> now.copy(
                autoPlayStream = null,
                addonSubtitles = emptyList(),
                availableStreams = emptyList(),
                isLoadingStreams = true,
                sidebarState = if (showSidebar) SidebarState.Sources(displayTitle, null)
                               else SidebarState.Closed
            ) }

            try {
                val rememberedFor = sourceSelectionId.takeIf { hasRemembered && !forceSourcePicker }
                var coming = prefetchSoFar
                var fetch = prefetchStreamsJob?.takeIf { prefetchedStreamKey == "$type:$id" }
                if (fetch != null) awaitSources(fetch, coming, rememberedFor)
                // (never asked for ahead of time, or that failed)
                if (fetch == null || (!fetch.isActive && coming.all == null)) {
                    val fresh = SourcesSoFar()
                    coming = fresh
                    fetch = launch {
                        try {
                            fetchSources(type, id, fresh)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {
                            // (what came before it failed is what there is)
                        }
                    }
                    awaitSources(fetch, fresh, rememberedFor)
                }
                // The household's own service first, then the addons' sources best first
                var ranked = rankForProfile(coming.now().first, type == "series")
                if (ranked.first.isEmpty() && fetch.isActive) {
                    // (the filters keep out all that has come: the slow ones may have more)
                    fetch.join()
                    ranked = rankForProfile(coming.now().first, type == "series")
                }
                val (streams, hiddenByFilters) = ranked
                val addonSubtitles = coming.now().second

                val preferredStream = if (forceSourcePicker || !rememberSourceSelection) {
                    null
                } else {
                    sourceSelectionStore.findPreferredStream(sourceSelectionId, streams)
                }

                if (preferredStream != null) {
                    _state.update { now -> now.copy(
                        isLoadingStreams = false,
                        sidebarState = SidebarState.Closed,
                        autoPlayStream = preferredStream,
                        addonSubtitles = addonSubtitles,
                        availableStreams = streams
                    ) }
                    return@launch
                }

                // Auto-select first playable source when enabled
                if (autoSelectSource && !forceSourcePicker) {
                    val firstPlayable = streams.firstOrNull {
                        !it.url.isNullOrBlank() || !it.infoHash.isNullOrBlank()
                    }
                    if (firstPlayable != null) {
                        _state.update { now -> now.copy(
                            isLoadingStreams = false,
                            sidebarState = SidebarState.Closed,
                            autoPlayStream = firstPlayable,
                            addonSubtitles = addonSubtitles,
                            availableStreams = streams
                        ) }
                        return@launch
                    }
                }

                // Update sidebar with results
                _state.update { now -> now.copy(
                    isLoadingStreams = false,
                    autoPlayStream = null,
                    addonSubtitles = addonSubtitles,
                    availableStreams = streams,
                    sidebarState = SidebarState.Sources(
                        displayTitle,
                        streams,
                        hiddenByFilters = hiddenByFilters
                    )
                ) }

                // The ones still on their way go in under those shown, so nothing moves under the
                // focus, as long as this list is the one that is open
                if (fetch.isActive) {
                    fetch.join()
                    val (allRaw, allSubtitles) = coming.now()
                    val (allStreams, allHidden) = rankForProfile(allRaw, type == "series")
                    val shown = streams.toHashSet()
                    val late = allStreams.filterNot { it in shown }
                    if (late.isNotEmpty()) _state.update { now ->
                        val open = now.sidebarState as? SidebarState.Sources
                        if (open == null || open.streams !== streams) now else now.copy(
                            addonSubtitles = allSubtitles,
                            availableStreams = streams + late,
                            sidebarState = SidebarState.Sources(
                                displayTitle, streams + late,
                                hiddenByFilters = allHidden,
                                lateFrom = streams.size.takeIf { it > 0 }
                            )
                        )
                    }
                }
            } catch (e: CancellationException) {
                // Closed or replaced by newer sources: leave the screen to whoever cancelled
                throw e
            } catch (e: Exception) {
                _state.update { now -> now.copy(
                    isLoadingStreams = false,
                    autoPlayStream = null,
                    addonSubtitles = emptyList(),
                    availableStreams = emptyList(),
                    sidebarState = SidebarState.Sources(displayTitle, emptyList())
                ) }
            }
        }
    }

    fun consumeAutoPlayStream() {
        if (_state.value.autoPlayStream == null) return
        _state.update { now -> now.copy(autoPlayStream = null) }
    }

    // --- Clear Progress (with confirmation dialog) ---

    fun confirmClearProgress() {
        val meta = _state.value.meta ?: return
        // (under the id the history is kept by, the IMDb one, which for some catalogs isn't the
        // meta's own: cleared under that, nothing was; the speed critic, round 19)
        val keptId = _state.value.resolvedId ?: meta.id

        // (gone from the page at the press; it stood there until Trakt had taken every one back)
        val mine = ++marks
        _state.update { now -> now.copy(resumePlaybackId = null, isMovieWatched = false, movieLeftMs = null, left = null, episodeProgressMap = emptyMap()) }
        viewModelScope.launch(Dispatchers.IO + NonCancellable) { marking.withLock {
            // Collect items to clear
            val historyItems = if (meta.type == "series") {
                dao.getSeriesEpisodeHistory("$keptId:%")
            } else {
                listOfNotNull(dao.getHistoryItem(keptId))
            }

            // Delete from local DB
            if (meta.type == "series") {
                dao.deleteSeriesHistory("$keptId:%")
                dao.deleteSeriesNextUp(keptId)
                sourceSelectionStore.clearSelectionsForPrefix(keptId)
                playbackTrackSelectionStore.clearSelectionsForPrefix(keptId)
            } else {
                dao.deleteHistoryItem(keptId)
                sourceSelectionStore.clearSelection(keptId)
                playbackTrackSelectionStore.clearSelection(keptId)
            }

            // Delete from Trakt (playback progress + watched history)
            for (item in historyItems) {
                if (item.scrobbled) {
                    traktSyncManager.deletePlaybackFromTrakt(item.id)
                }
            }
            // Remove watched episodes from Trakt history for series
            if (meta.type == "series") {
                for (ep in historyItems.filter { it.watched }) {
                    val (season, episode) = com.lumera.app.domain.seasonEpisodeOf(keptId, ep.id) ?: continue
                    traktSyncManager.pushEpisodeUnwatched(keptId, season, episode)
                }
            }

            // Refresh episode progress map
            val updatedMap = if (meta.type == "series") buildEpisodeProgressMap(keptId) else emptyMap()

            // (another title's page may be up by now)
            if (mine == marks) _state.update { now -> if ((now.resolvedId ?: now.meta?.id) != keptId) now else now.copy(
                resumePlaybackId = null,
                isMovieWatched = false,
                movieLeftMs = null,
                left = null,
                episodeProgressMap = updatedMap
            ) }
        } }
    }

    // --- Watchlist toggle ---

    fun toggleWatchlist() {
        val meta = _state.value.meta ?: return
        val itemId = _state.value.resolvedId ?: meta.id
        // (the button turns at the press; the list and Trakt follow behind it, one after another
        // however fast it is pressed: OsAtOnce)
        inWatchlist.ask(!isInWatchlist.value) { add ->
            kotlinx.coroutines.withContext(Dispatchers.IO) {
                if (!add) {
                    dao.removeFromWatchlist(itemId)
                    traktSyncManager.pushRemove(itemId, meta.type)
                } else {
                    val entity = WatchlistEntity(
                        id = itemId,
                        type = meta.type,
                        title = meta.name,
                        poster = meta.poster,
                        addedAt = System.currentTimeMillis()
                    )
                    dao.addToWatchlist(entity)
                    traktSyncManager.pushAdd(entity)
                }
                true
            }
        }
    }

    // 3. Close Logic
    fun closeSidebar() {
        loadStreamsJob?.cancel()
        loadStreamsJob = null
        _state.update { now -> now.copy(
            isLoadingStreams = false,
            autoPlayStream = null,
            availableStreams = emptyList(),
            sidebarState = SidebarState.Closed
        ) }
    }

    // 4. Back Button Logic (Drill Up)
    fun goBackInSidebar() {
        val currentState = _state.value.sidebarState

        // If viewing Sources for a Series, go back to Episode List
        // (Neon Tokyo OS: not where the page shows the episodes itself and has no Episodes list)
        val shelf = com.lumera.app.os.NeonOs.active && _state.value.meta?.videos.orEmpty().any { it.season > 0 }
        if (currentState is SidebarState.Sources && _state.value.meta?.type == "series" && !shelf) {
            openEpisodes()
        } else {
            closeSidebar()
        }
    }
}

/** How long the sources wait on the household IPTV service; a first visit fetches its whole library. */
private const val SERVICE_TIMEOUT_MS = 20_000L
private const val WARM_DELAY_MS = 900L
/** How long an add-on that hangs holds the others' sources back, and a remembered source's own. */
private const val SOURCES_PATIENCE_MS = 4_000L
private const val SUBTITLES_PATIENCE_MS = 1_500L
private const val REMEMBERED_PATIENCE_MS = 9_000L

