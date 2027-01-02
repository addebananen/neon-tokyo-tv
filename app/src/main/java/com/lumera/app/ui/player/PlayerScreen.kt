package com.lumera.app.ui.player

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.compose.runtime.collectAsState
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import com.lumera.app.ui.player.base.BasePlayerScaffold
import com.lumera.app.ui.player.base.NextEpisodeInfo
import com.lumera.app.ui.player.base.PlaybackSettings
import com.lumera.app.ui.player.base.ExoPlayerBackend
import com.lumera.app.ui.player.base.PlayerBackendFactory
import com.lumera.app.ui.player.base.PlayerBackendType
import com.lumera.app.ui.player.base.PlayerLoadRequest
import com.lumera.app.ui.player.base.PlayerSourceOption
import com.lumera.app.ui.player.base.PlayerSubtitleSource
import com.lumera.app.ui.player.base.SkipSegmentInfo
import com.lumera.app.data.model.stremio.MetaVideo
import com.lumera.app.data.torrent.TorrentProgress
import com.lumera.app.launcher.CinemaLights
import com.lumera.app.ui.player.base.NowPlayingMeta
import com.lumera.app.ui.player.base.PauseInfo
import com.lumera.app.ui.player.os.OsMiniShadow
import com.lumera.app.ui.player.os.OsMiniStrip
import com.lumera.app.ui.player.os.osMiniLayer

data class PlayerSessionResult(
    val positionMs: Long,
    val durationMs: Long?,
    val isCompleted: Boolean,
    val selectedSourceUrl: String?,
    val selectedAudioTrackId: String?,
    val selectedSubtitleTrackId: String?,
    val subtitleDelayMs: Long = 0L
)

@Composable
fun PlayerScreen(
    videoUrl: String,
    trailerAudioUrl: String? = null,
    title: String,
    seriesTitle: String? = null,
    logoUrl: String? = null,
    poster: String,
    movieId: String,
    mediaType: String,
    onBack: (PlayerSessionResult) -> Unit,
    backendType: PlayerBackendType = PlayerBackendType.EXOPLAYER,
    sources: List<PlayerSourceOption> = emptyList(),
    subtitles: List<PlayerSubtitleSource> = emptyList(),
    preferredAudioTrackId: String? = null,
    preferredSubtitleTrackId: String? = null,
    initialSubtitleDelayMs: Long = 0L,
    playbackSettings: PlaybackSettings = PlaybackSettings(),
    skipSegmentInfo: SkipSegmentInfo? = null,
    nextEpisodeInfo: NextEpisodeInfo? = null,
    onAutoplayNextEpisode: ((currentSourceUrl: String?) -> Unit)? = null,
    /** Neon Tokyo OS: this episode nears its end: what the next one needs can be looked up. */
    onNextEpisodeNear: (() -> Unit)? = null,
    /** Neon Tokyo OS: the episode the focus is on in the player's list, null when it is closed. */
    onEpisodeRested: ((MetaVideo?) -> Unit)? = null,
    episodes: List<MetaVideo> = emptyList(),
    currentPlaybackId: String? = null,
    onEpisodeSelected: ((episode: MetaVideo, currentSourceUrl: String?) -> Unit)? = null,
    episodeSwitchSources: List<PlayerSourceOption>? = null,
    isEpisodeSwitchLoading: Boolean = false,
    episodeSwitchTitle: String? = null,
    onEpisodeSwitchSourceSelected: ((sourceUrl: String) -> Unit)? = null,
    onEpisodeSwitchDismissed: (() -> Unit)? = null,
    onMagnetSourceSelected: ((magnetUrl: String, fileIdx: Int, fileName: String, onReady: (localUrl: String) -> Unit) -> Unit)? = null,
    torrentProgress: TorrentProgress? = null,
    profileId: Int? = null,
    /** Neon Tokyo OS: open another title's page from the film's end ("More like this") */
    onOpenTitle: ((type: String, id: String, name: String, poster: String?, backdrop: String?) -> Unit)? = null,
    /** Neon Tokyo OS: the film plays on in the corner of the film app ([com.lumera.app.ui.player.os.OsMini]). */
    mini: Boolean = false,
    /** Neon Tokyo OS: the player's "In the corner" button: the film app shows its page again. */
    onMini: (() -> Unit)? = null,
    viewModel: PlayerViewModel = hiltViewModel()
) {
    // Neon Tokyo OS: in the corner the film keeps what it was started with, whatever page the
    // viewer opens under it (opening a page picks that title in the film app)
    val holder = remember { HeldBox() }
    if (mini) {
        if (holder.args == null) holder.args = HeldArgs(videoUrl, trailerAudioUrl, title, seriesTitle, logoUrl, poster, movieId, mediaType, currentPlaybackId)
    } else holder.args = null
    val held = holder.args
    @Suppress("NAME_SHADOWING") val videoUrl = held?.videoUrl ?: videoUrl
    @Suppress("NAME_SHADOWING") val trailerAudioUrl = if (held != null) held.trailerAudioUrl else trailerAudioUrl
    @Suppress("NAME_SHADOWING") val title = held?.title ?: title
    @Suppress("NAME_SHADOWING") val seriesTitle = if (held != null) held.seriesTitle else seriesTitle
    @Suppress("NAME_SHADOWING") val logoUrl = if (held != null) held.logoUrl else logoUrl
    @Suppress("NAME_SHADOWING") val poster = held?.poster ?: poster
    @Suppress("NAME_SHADOWING") val movieId = held?.movieId ?: movieId
    @Suppress("NAME_SHADOWING") val mediaType = held?.mediaType ?: mediaType
    @Suppress("NAME_SHADOWING") val currentPlaybackId = if (held != null) held.currentPlaybackId else currentPlaybackId
    val context = LocalContext.current
    val hostView = LocalView.current
    val isTrailer = movieId.startsWith("trailer_")
    // Neon Tokyo OS: what a film's credits offer next, looked up as it starts
    val filmEndItems by androidx.compose.runtime.produceState(emptyList<com.lumera.app.data.tmdb.TmdbMetaPreview>(), movieId, mediaType) {
        if (!com.lumera.app.os.NeonOs.osPlayer || isTrailer || mediaType.equals("series", ignoreCase = true) || onOpenTitle == null) return@produceState
        val source = if (com.lumera.app.os.OsPlayerPreview.testFile != null) "tmdb:693134" else movieId
        value = viewModel.moreLikeThis(source, "movie")
        android.util.Log.i("NeonMoments", "film end: ${value.size} titles like it")
    }
    // Neon Tokyo OS: a scene the film keeps in or after its credits, said as they roll
    val filmEndScene by androidx.compose.runtime.produceState<String?>(null, movieId, mediaType) {
        if (!com.lumera.app.os.NeonOs.osPlayer || isTrailer || mediaType.equals("series", ignoreCase = true) || onOpenTitle == null) return@produceState
        val source = if (com.lumera.app.os.OsPlayerPreview.testFile != null) "tmdb:693134" else movieId
        val scenes = viewModel.creditsScenes(source)
        value = scenes?.line
        android.util.Log.i("NeonMoments", "film end: credits scenes " + (scenes?.line ?: if (scenes == null) "unknown" else "none"))
    }
    // Neon Tokyo OS: what the profile thought of the film, asked at its end
    var filmRating by remember(movieId) { androidx.compose.runtime.mutableIntStateOf(if (com.lumera.app.os.NeonOs.osPlayer) viewModel.ratingOf(movieId) else 0) }
    val lifecycleOwner = LocalLifecycleOwner.current
    val runtime = remember(movieId, backendType, playbackSettings) {
        com.lumera.app.ui.player.os.FilmAhead.take(movieId, playbackSettings)
            ?: PlayerBackendFactory.create(context, backendType, playbackSettings)
    }
    val playbackController = runtime.playbackController
    val renderSurface = runtime.renderSurface

    LaunchedEffect(playbackController, onMagnetSourceSelected) {
        (playbackController as? ExoPlayerBackend)?.onMagnetSourceSelected = onMagnetSourceSelected
    }

    // Pre-create ExoPlayer + OkHttpClient while torrent pieces are still downloading.
    // By the time the URL arrives, the player is ready — prepareSource() just calls prepare().
    LaunchedEffect(playbackController, videoUrl) {
        if (videoUrl.isBlank()) {
            (playbackController as? ExoPlayerBackend)?.warmup()
        }
    }
    // The position moves on twice a second: this screen reads a copy without it (see the scaffold),
    // and the live position only where it is needed at that moment
    val liveUiState = playbackController.uiState.collectAsState()
    val uiState by remember(liveUiState) {
        androidx.compose.runtime.derivedStateOf(androidx.compose.runtime.structuralEqualityPolicy()) {
            liveUiState.value.copy(positionMs = 0L, bufferedPositionMs = 0L)
        }
    }
    val shouldKeepScreenOn = uiState.playWhenReady || uiState.isPlaying || uiState.isBuffering

    DisposableEffect(hostView, shouldKeepScreenOn) {
        hostView.keepScreenOn = shouldKeepScreenOn
        onDispose {
            hostView.keepScreenOn = false
        }
    }

    // Trakt scrobble: track last known state for episode switch detection
    var lastScrobbleId by remember { mutableStateOf(movieId) }
    var lastScrobblePositionMs by remember { mutableStateOf(0L) }
    var lastScrobbleDurationMs by remember { mutableStateOf(0L) }

    // Update last known state while playing
    LaunchedEffect(liveUiState) {
        androidx.compose.runtime.snapshotFlow { liveUiState.value.positionMs to liveUiState.value.durationMs }.collect { (position, duration) ->
            if (duration > 0L) {
                lastScrobblePositionMs = position
                lastScrobbleDurationMs = duration
            }
        }
    }

    // Stop previous episode when switching to a new one
    LaunchedEffect(movieId) {
        if (lastScrobbleId != movieId && lastScrobbleDurationMs > 0L) {
            viewModel.scrobbleStop(lastScrobbleId, mediaType, lastScrobblePositionMs, lastScrobbleDurationMs)
        }
        lastScrobbleId = movieId
    }

    // Trakt scrobble: start when playing, pause when paused
    LaunchedEffect(uiState.isPlaying) {
        if (uiState.durationMs <= 0L) return@LaunchedEffect
        if (uiState.isPlaying) {
            viewModel.scrobbleStart(movieId, mediaType, liveUiState.value.positionMs, uiState.durationMs)
        } else if (uiState.isReady) {
            viewModel.scrobblePause(movieId, mediaType, liveUiState.value.positionMs, uiState.durationMs)
        }
    }

    DisposableEffect(playbackController) {
        onDispose {
            playbackController.release()
        }
    }

    DisposableEffect(lifecycleOwner, playbackController) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_START) playbackController.resumeFromBackground()
            if (event == Lifecycle.Event.ON_STOP) {
                // (whether it played until now, or was paused and Trakt told so already)
                val played = playbackController.uiState.value.let { it.isPlaying || it.playWhenReady }
                playbackController.pause()
                val state = playbackController.uiState.value
                val pos = state.positionMs.coerceAtLeast(0L)
                val dur = state.durationMs.takeIf { it > 0L }
                viewModel.saveProgress(
                    id = movieId,
                    type = mediaType,
                    title = title,
                    poster = poster,
                    position = pos,
                    duration = dur
                )
                // (the effect that tells Trakt of a pause waits for the screen to draw again, and
                // behind Home it doesn't)
                if (played && dur != null && state.errorMessage.isNullOrBlank()) viewModel.scrobbleLeave(movieId, mediaType, pos, dur)
                playbackController.suspendForBackground()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    LaunchedEffect(playbackController) {
        while (true) {
            delay(10_000L)
            val state = playbackController.uiState.value
            if (state.isPlaying && state.positionMs > 0L) {
                viewModel.saveProgress(
                    id = movieId,
                    type = mediaType,
                    title = title,
                    poster = poster,
                    position = state.positionMs.coerceAtLeast(0L),
                    duration = state.durationMs.takeIf { it > 0L }
                )
            }
        }
    }

    // The series for its episodes, the film itself otherwise
    val titleKey = remember(movieId, mediaType) {
        if (mediaType.equals("series", true)) movieId.split(":").let { parts -> if (parts.size >= 3) parts.dropLast(2).joinToString(":") else movieId } else movieId
    }
    var resumeNotice by remember(movieId) { mutableStateOf<String?>(null) }
    // (Neon Tokyo OS: where it was picked up, so the player can offer Start over)
    var resumedAtMs by remember(movieId) { mutableStateOf(0L) }
    // (and the seconds before it, played small first after days away)
    var runUp by remember(movieId) { mutableStateOf<com.lumera.app.ui.player.os.OsRunUp?>(null) }
    LaunchedEffect(movieId, videoUrl, backendType) {
        if (videoUrl.isBlank()) return@LaunchedEffect // Wait for torrent stream URL
        val (savedPosition, rewound, savedRunUp) = viewModel.getResumePoint(movieId)
        val printAt = if (com.lumera.app.os.NeonOs.box) com.lumera.app.ui.player.os.OsFilmPrints.take(movieId) else null
        // (Neon Tokyo OS test hook: the CI's test file picked up again at a given spot)
        // (first a print of it kept in the album, pressed on its page)
        val resumePosition = printAt ?: com.lumera.app.os.OsPlayerPreview.resumeAtMs
            .takeIf { com.lumera.app.os.NeonOs.active && it > 0L && videoUrl == com.lumera.app.os.OsPlayerPreview.testFile }
            ?.let { at ->
                if (com.lumera.app.os.OsPlayerPreview.runUp) {
                    runUp = com.lumera.app.ui.player.os.OsRunUp(at, System.currentTimeMillis() - 5L * 24 * 60 * 60_000L)
                    // (sooner than in use: the slow emulator plays the neon start over the film for half a minute)
                    at - 45_000L
                } else at
            }
            // (a kept Live TV recording picks up where it was left, critic film round 27)
            ?: (if (com.lumera.app.BuildConfig.NEON_OS && videoUrl.startsWith("file:")) com.lumera.app.livetv.LiveRecordings.resumeOf(videoUrl).takeIf { it > 0L } else null)
            ?: savedPosition
        if (resumePosition > 0L && !isTrailer) {
            // (the OS says it once, by the Start over it is about, when the film is on: a notice here
            // stood alone on the black before the tube had lit, critic film round 66)
            if (!com.lumera.app.os.NeonOs.osPlayer) resumeNotice = "Picking up at ${clockFor(resumePosition)}" + if (rewound) " · 10 s back into the scene" else ""
            if (savedRunUp != null && resumePosition == savedPosition) runUp = savedRunUp
            resumedAtMs = runUp?.upTo ?: resumePosition
        }
        // Neon Tokyo OS: what the box's Now Playing names and shows for this title
        if (com.lumera.app.os.NeonOs.active) com.lumera.app.ui.player.os.FilmSession.describe(movieId, mediaType, title, seriesTitle, poster, episodes)
        // Only the share watched is known (Trakt, another device): go there once the length is
        // (a print's minute goes before it)
        val resumeFraction = if (printAt != null) 0f else viewModel.getResumeFraction(movieId)
        if (resumeFraction > 0f && !isTrailer) resumedAtMs = 1L
        playbackController.load(
            PlayerLoadRequest(
                mediaUrl = videoUrl,
                title = title,
                startPositionMs = if (resumeFraction > 0f) 0L else resumePosition,
                autoPlay = true,
                sources = sources,
                subtitles = subtitles,
                preferredAudioTrackId = preferredAudioTrackId,
                preferredSubtitleTrackId = preferredSubtitleTrackId,
                separateAudioUrl = trailerAudioUrl
            )
        )
        playbackController.setSubtitleVerticalOffset(playbackSettings.subtitleOffset)
        playbackController.setSubtitleSize(playbackSettings.subtitleSize)
        playbackController.setSubtitleTextColor(playbackSettings.subtitleTextColor)
        playbackController.setSubtitleBackgroundColor(playbackSettings.subtitleBackgroundColor)
        if (initialSubtitleDelayMs != 0L) {
            playbackController.setSubtitleDelay(initialSubtitleDelayMs)
        }
        if (resumeFraction > 0f) {
            val length = kotlinx.coroutines.withTimeoutOrNull(90_000L) {
                playbackController.uiState.first { it.isReady && it.durationMs > 0L }.durationMs
            }
            if (length != null) playbackController.seekTo((length * resumeFraction).toLong())
        }
    }

    val persistAndBack = {
        val hasError = !uiState.errorMessage.isNullOrBlank()
        val position = liveUiState.value.positionMs.coerceAtLeast(0L)
        val duration = uiState.durationMs.takeIf { it > 0L }
        val remaining = duration?.minus(position) ?: Long.MAX_VALUE
        val completionRatio = if (duration != null && duration > 0L) {
            position.toDouble() / duration.toDouble()
        } else {
            0.0
        }

        // Trakt: pause keeps item in continue watching, stop marks as watched
        if (!hasError && duration != null) viewModel.scrobbleLeave(movieId, mediaType, position, duration)

        // Don't save progress when exiting due to error
        if (!hasError) {
            if (completionRatio >= 0.98 || remaining <= 30_000L) {
                viewModel.markCompleted(movieId)
            } else {
                viewModel.saveProgress(
                    id = movieId,
                    type = mediaType,
                    title = title,
                    poster = poster,
                    position = position,
                    duration = duration
                )
            }
        }
        val selectedSourceUrl = sources.firstOrNull { it.id == uiState.currentSourceId }?.url
            ?: videoUrl
        onBack(
            PlayerSessionResult(
                positionMs = if (hasError) 0L else position,
                durationMs = duration,
                isCompleted = !hasError && (completionRatio >= 0.98 || remaining <= 30_000L),
                selectedSourceUrl = selectedSourceUrl,
                selectedAudioTrackId = uiState.selectedAudioTrackId,
                selectedSubtitleTrackId = uiState.selectedSubtitleTrackId,
                subtitleDelayMs = uiState.subtitleDelayMs
            )
        )
    }

    // Leaving this episode for another one keeps its place: finished when the next one follows
    // on, the exact spot when another one is picked from the list
    val playNextEpisode: ((String?) -> Unit)? = onAutoplayNextEpisode?.let { playNext ->
        { sourceUrl: String? ->
            val duration = playbackController.uiState.value.durationMs
            if (duration > 0L) {
                viewModel.saveProgress(id = movieId, type = mediaType, title = title, poster = poster, position = duration, duration = duration)
            }
            playNext(sourceUrl)
        }
    }
    // Neon Tokyo OS: the next episode's sources are looked up in this one's last tenth (its last
    // four minutes at least), so it starts at the press or by itself without a wait
    val nearEnd by androidx.compose.runtime.rememberUpdatedState(onNextEpisodeNear)
    LaunchedEffect(movieId, onNextEpisodeNear != null) {
        if (onNextEpisodeNear == null) return@LaunchedEffect
        // (the clock is the episode's before for a moment)
        delay(6_000L)
        androidx.compose.runtime.snapshotFlow {
            val s = liveUiState.value
            s.durationMs > 0L && s.durationMs - s.positionMs <= maxOf(s.durationMs / 10, 240_000L)
        }.first { it }
        nearEnd?.invoke()
    }
    val pickEpisode: ((MetaVideo, String?) -> Unit)? = onEpisodeSelected?.let { pick ->
        { episode: MetaVideo, sourceUrl: String? ->
            val state = playbackController.uiState.value
            if (state.positionMs > 0L && state.errorMessage.isNullOrBlank()) {
                viewModel.saveProgress(
                    id = movieId,
                    type = mediaType,
                    title = title,
                    poster = poster,
                    position = state.positionMs,
                    duration = state.durationMs.takeIf { it > 0L }
                )
            }
            pick(episode, sourceUrl)
        }
    }

    val accent = remember(titleKey) {
        NowPlayingMeta.accent?.takeIf { NowPlayingMeta.forId(titleKey) != null }?.let { androidx.compose.ui.graphics.Color(it) }
    }
    val pauseInfo = remember(movieId, title, seriesTitle, logoUrl, episodes) {
        val meta = NowPlayingMeta.forId(titleKey)
        val episode = episodes.firstOrNull { it.id == movieId }
        val year = meta?.releaseInfo?.take(4)?.takeIf { it.all(Char::isDigit) }
        val genres = meta?.genres?.take(2)?.joinToString(", ")
        val runtime = meta?.runtime?.takeIf { !mediaType.equals("series", true) }
        // (test hook: the CI's made-up film has no meta; it gets made-up facts, so the pause screen
        // is seen as a real film shows it)
        val ciFilm = meta == null && episode == null && com.lumera.app.os.NeonOs.active &&
            com.lumera.app.os.OsPlayerPreview.testFile != null && videoUrl == com.lumera.app.os.OsPlayerPreview.testFile
        PauseInfo(
            logoUrl = logoUrl ?: meta?.logo,
            title = seriesTitle ?: meta?.name ?: title,
            episodeLine = episode?.let { "S${it.season} · E${it.episode}  ${it.title}" },
            // (OS: in the title page's order and words, "Film · Drama · 2024 · 6 min", critic film
            // round 12: year first and two genres was a third way of saying the same facts)
            factsLine = (if (ciFilm) "Film  ·  Drama  ·  2024  ·  6 min"
                else if (com.lumera.app.os.NeonOs.osPlayer) listOfNotNull(
                    if (mediaType.equals("series", true)) "Series" else "Film",
                    meta?.genres?.firstOrNull(),
                    year,
                    runtime?.let { com.lumera.app.domain.SmartHome.runtimeMinutes(it) }?.takeIf { it > 0 }?.let { com.lumera.app.ui.details.osLength(it) }
                ).filter { it.isNotBlank() }.joinToString("  ·  ").ifBlank { null }
                else listOfNotNull(year, runtime, genres).filter { it.isNotBlank() }.joinToString("  ·  ").ifBlank { null }),
            description = episode?.overview?.takeIf { it.isNotBlank() } ?: meta?.description
                ?: if (ciFilm) "A made-up film for the Neon Tokyo OS test: a night in Tokyo told in colour alone, from the last train to the first light over the bay." else null,
            rating = meta?.imdbRating?.takeIf { it.isNotBlank() && it != "0" } ?: if (ciFilm) "7.4" else null,
            cast = if (ciFilm) listOf(
                com.lumera.app.ui.player.base.PauseCast("Aiko Mori", "Rin", null),
                com.lumera.app.ui.player.base.PauseCast("Kenji Sato", "The driver", null),
                com.lumera.app.ui.player.base.PauseCast("Yui Hara", "Mika", null)
            ) else com.lumera.app.ui.player.base.NowPlayingMeta.castFor(titleKey).take(4).map {
                com.lumera.app.ui.player.base.PauseCast(it.name, it.character, it.photo, it.tmdbId)
            },
            advisory = if (ciFilm) "PG-13" else com.lumera.app.ui.player.base.NowPlayingMeta.ageFor(titleKey)
        )
    }

    // Cinema lights: the Today row's lights follow the film
    // (Neon Tokyo OS: asked off the main thread where the keys aren't read yet: the first film after
    // a start waited for them, lights or not; speed critic round 28)
    val lightsAvailable by androidx.compose.runtime.produceState(!isTrailer && (com.lumera.app.launcher.HomeLights.ready || !com.lumera.app.os.NeonOs.active) && CinemaLights.available(context)) {
        if (!value && !isTrailer) value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { CinemaLights.available(context) }
    }
    var lightsOn by remember(lightsAvailable) { mutableStateOf(lightsAvailable && CinemaLights.enabled(context, profileId)) }
    val inCredits by remember(liveUiState) {
        androidx.compose.runtime.derivedStateOf {
            val state = liveUiState.value
            state.isEnded || (state.durationMs > 0L && state.positionMs >= state.durationMs * 96 / 100)
        }
    }
    LaunchedEffect(lightsAvailable, lightsOn, uiState.isPlaying, inCredits, uiState.hasRenderedFirstFrame) {
        if (!lightsAvailable) return@LaunchedEffect
        when {
            !lightsOn || inCredits -> CinemaLights.restore(context)
            !uiState.hasRenderedFirstFrame -> Unit
            else -> CinemaLights.follow(context, uiState.isPlaying)
        }
    }
    DisposableEffect(Unit) {
        onDispose { if (lightsAvailable) CinemaLights.restore(context) }
    }

    // Neon Tokyo OS: the film's colours, a look at the picture a minute, for its credits and its ticket
    val filmColours by com.lumera.app.ui.player.os.rememberFilmColours(
        on = com.lumera.app.os.NeonOs.osPlayer && !isTrailer && uiState.isPlaying && uiState.hasRenderedFirstFrame && !inCredits,
        profile = profileId, id = movieId
    ) { liveUiState.value.let { it.positionMs to it.durationMs } }

    // Neon Tokyo OS: the corner film ends as Back would end it (place, Trakt, the source kept), and
    // its strip names it; the whole player screen glides into the corner and back
    val osMini = com.lumera.app.ui.player.os.OsMini
    androidx.compose.runtime.SideEffect {
        osMini.stop = persistAndBack
        osMini.title = pauseInfo.title
    }
    DisposableEffect(Unit) {
        onDispose {
            osMini.stop = null
            osMini.on = false
        }
    }
    val miniK by androidx.compose.animation.core.animateFloatAsState(
        if (mini) 1f else 0f,
        androidx.compose.animation.core.spring(dampingRatio = 0.9f, stiffness = 260f),
        label = "osMini"
    )
    LaunchedEffect(mini) { if (mini) android.util.Log.i("NeonMoments", "corner film: playing in the corner (${pauseInfo.title})") }
    // (the UI's own HDMI mode while it stands in the corner, the film's back at full size: once the
    // glide is over, so a look at the page and back switches nothing)
    if (com.lumera.app.os.NeonOs.box) LaunchedEffect(mini) {
        val on = generateSequence(context) { (it as? android.content.ContextWrapper)?.baseContext }.filterIsInstance<android.app.Activity>().firstOrNull() ?: return@LaunchedEffect
        delay(900)
        if (mini) com.lumera.app.os.HdmiModeOwner.rest(on, "film") else com.lumera.app.os.HdmiModeOwner.wake(on, "film")
    }
    Box(modifier = Modifier.fillMaxSize()) {
        if (miniK > 0.001f) OsMiniShadow(miniK)
        BasePlayerScaffold(
            playbackController = playbackController,
            renderSurface = renderSurface,
            title = title,
            seriesTitle = seriesTitle,
            logoUrl = logoUrl,
            mediaType = mediaType,
            onBack = persistAndBack,
            // Neon Tokyo OS: a film's credits offer what to watch next (the CI's test file stands
            // in for Dune: Part Two, TMDB 693134, so the row has something to show)
            filmEndItems = filmEndItems,
            filmEndScene = filmEndScene,
            // (and the CI's test film stands in for Dune: Part Two there too)
            onPrintKept = { photo, at ->
                com.lumera.app.ui.player.os.OsFilmPrints.note(context.applicationContext, profileId, if (com.lumera.app.os.OsPlayerPreview.testFile != null) "tt15239678" else movieId, photo, at)
            },
            // (the CI's six-minute film is jumped to its end: a made one there)
            // (the CI's test film is one gradient a few minutes long: a made-up night's colours instead)
            filmColours = if (com.lumera.app.os.NeonOs.active && com.lumera.app.os.OsPlayerPreview.testFile != null) remember { com.lumera.app.ui.player.os.OsFilmColours.made(5) }
                else filmColours?.takeIf { com.lumera.app.ui.player.os.OsFilmColours.enough(it) },
            filmRating = filmRating,
            onRateFilm = if (isTrailer) null else { key ->
                filmRating = key
                viewModel.rate(movieId, "movie", key)
            },
            onFilmEndOpen = if (onOpenTitle == null) null else { item ->
                android.util.Log.i("NeonMoments", "film end: open ${item.type} tmdb:${item.tmdbId}")
                persistAndBack()
                onOpenTitle(item.type, "tmdb:${item.tmdbId}", item.name, item.poster, item.backdrop)
            },
            skipSegmentInfo = skipSegmentInfo,
            nextEpisodeInfo = nextEpisodeInfo,
            onAutoplayNextEpisode = playNextEpisode,
            autoplayEnabled = playbackSettings.autoplayNextEpisode,
            autoplayThresholdMode = playbackSettings.autoplayThresholdMode,
            autoplayThresholdPercent = playbackSettings.autoplayThresholdPercent,
            autoplayThresholdSeconds = playbackSettings.autoplayThresholdSeconds,
            episodes = episodes,
            currentPlaybackId = currentPlaybackId,
            onEpisodeSelected = pickEpisode,
            onEpisodeRested = onEpisodeRested,
            onEpisodesOpened = onNextEpisodeNear,
            episodeSwitchSources = episodeSwitchSources,
            isEpisodeSwitchLoading = isEpisodeSwitchLoading,
            episodeSwitchTitle = episodeSwitchTitle,
            onEpisodeSwitchSourceSelected = onEpisodeSwitchSourceSelected,
            onEpisodeSwitchDismissed = onEpisodeSwitchDismissed,
            torrentProgress = torrentProgress,
            isTrailer = isTrailer,
            pauseInfo = pauseInfo,
            accentOverride = accent,
            titleKey = titleKey,
            notice = resumeNotice,
            resumedAtMs = resumedAtMs,
            runUp = runUp,
            whereFrom = if (isTrailer) null else { face ->
                val made = com.lumera.app.os.OsPlayerPreview.testFile?.takeIf { com.lumera.app.os.NeonOs.active && it == videoUrl }?.let { madeCredits(face.name) }
                viewModel.whereFrom(face.tmdbId, pauseInfo.title, made)
            },
            onKeep = { title, on -> viewModel.keepForLater(title, on) },
            cinemaLightsAvailable = lightsAvailable,
            cinemaLightsOn = lightsOn,
            onCinemaLightsChange = { on ->
                lightsOn = on
                CinemaLights.setEnabled(context, profileId, on)
            },
            mini = mini,
            onMini = onMini?.takeIf { !isTrailer },
            modifier = Modifier.osMiniLayer { miniK },
            onSleepNow = {
                hostView.keepScreenOn = false
                // Neon Tokyo's helper can put the TV to sleep; without it the TV's own timer does
                val service = com.lumera.app.overlay.NeonOverlayService.current
                if (service != null && android.os.Build.VERSION.SDK_INT >= 28) {
                    service.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN)
                }
            }
        )
        if (miniK > 0.001f) OsMiniStrip(
            miniK, pauseInfo.title,
            progress = {
                val u = playbackController.uiState.value
                if (u.durationMs > 0L) u.positionMs.toFloat() / u.durationMs else 0f
            },
            left = {
                val u = playbackController.uiState.value
                // (its own page says why, at full size)
                if (!u.errorMessage.isNullOrBlank()) "Stopped"
                else
                if (u.durationMs > 0L) com.lumera.app.livetv.leftOf((u.durationMs - u.positionMs).coerceAtLeast(0L)) else null
            },
            // (paused by the viewer, not a moment's buffering: "II Tokyo Nights" stood over a film
            // that played on, critic film round 54)
            paused = { !playbackController.uiState.value.playWhenReady }
        )
    }
}

/** What a corner film was started with (see [PlayerScreen]'s mini). */
private class HeldArgs(
    val videoUrl: String,
    val trailerAudioUrl: String?,
    val title: String,
    val seriesTitle: String?,
    val logoUrl: String?,
    val poster: String,
    val movieId: String,
    val mediaType: String,
    val currentPlaybackId: String?
)

private class HeldBox {
    var args: HeldArgs? = null
}

private fun clockFor(ms: Long): String {
    val total = ms.coerceAtLeast(0L) / 1000L
    val h = total / 3600
    val m = (total % 3600) / 60
    val sec = total % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, sec) else "%d:%02d".format(m, sec)
}

/** The CI's made-up faces have been in real films: some the walk's history holds, some it doesn't. */
private fun madeCredits(name: String): List<com.lumera.app.data.tmdb.TmdbMetaPreview> {
    fun film(id: Int, name: String, tt: String, year: String, role: String, votes: Int, type: String = "movie") = com.lumera.app.data.tmdb.TmdbMetaPreview(
        tmdbId = id, type = type, name = name, poster = "https://images.metahub.space/poster/medium/$tt/img", backdrop = null,
        description = null, releaseInfo = year, rating = null, votes = votes, billing = 1, role = role
    )
    val all = listOf(
        film(157336, "Interstellar", "tt0816692", "2014", "Brand", 38_000), film(27205, "Inception", "tt1375666", "2010", "Ariadne", 37_000),
        film(693134, "Dune: Part Two", "tt15239678", "2024", "Chani", 7_000), film(329865, "Arrival", "tt2543164", "2016", "Louise", 18_000),
        film(95396, "Severance", "tt11280740", "2022", "Helly", 1_800, "tv"), film(335984, "Blade Runner 2049", "tt1856101", "2017", "Joi", 14_000),
        film(152601, "Her", "tt1798709", "2013", "Samantha", 14_500), film(153, "Lost in Translation", "tt0335266", "2003", "Charlotte", 7_500)
    )
    return when (name) {
        "Aiko Mori" -> all.filter { it.tmdbId in setOf(157336, 693134, 329865, 335984) }
        "Kenji Sato" -> all.filter { it.tmdbId in setOf(27205, 95396, 157336, 693134) }
        else -> all.filter { it.tmdbId in setOf(152601, 153, 329865, 335984) }
    }
}
