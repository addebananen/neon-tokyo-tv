package com.lumera.app.ui.details

import com.lumera.app.os.osPress
import com.lumera.app.ui.motion.animatedWidth
import com.lumera.app.ui.theme.themed

import androidx.activity.compose.BackHandler
import com.lumera.app.ui.components.NeonText
import com.lumera.app.ui.components.NeonType
import com.lumera.app.ui.components.NeonMetaDot
import com.lumera.app.ui.components.Synopsis
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import com.lumera.app.ui.theme.Glass
import com.lumera.app.ui.theme.glassLift
import com.lumera.app.ui.theme.isGlass
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.RectangleShape
import com.lumera.app.ui.theme.LocalRoundCorners
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.HistoryToggleOff
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.material.icons.rounded.FiberManualRecord
import androidx.compose.material.icons.rounded.RadioButtonChecked
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.ui.layout.layout
import kotlin.math.roundToInt
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material.icons.outlined.NotificationsNone
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.rounded.ThumbUpOffAlt
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.ThumbDown
import androidx.compose.material.icons.rounded.ThumbUp
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil.compose.AsyncImage
import com.lumera.app.ui.motion.osBottomFade
import com.lumera.app.ui.motion.osTopFade
import com.lumera.app.ui.components.TitleLogo
import com.lumera.app.ui.motion.kenBurns
import com.lumera.app.ui.motion.osLeadingFade
import com.lumera.app.ui.motion.lightLeak
import com.lumera.app.ui.motion.shine
import com.lumera.app.ui.motion.glint
import com.lumera.app.ui.components.backdropRequest
import androidx.compose.ui.platform.LocalContext
import com.lumera.app.domain.AddonSubtitle
import com.lumera.app.domain.episodePlaybackId
import com.lumera.app.domain.episodeStreamId
import com.lumera.app.domain.episodeDisplayTitle
import com.lumera.app.data.model.stremio.MetaVideo
import com.lumera.app.data.model.stremio.Stream
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import kotlinx.coroutines.delay
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.draw.drawBehind
import com.lumera.app.ui.motion.osNeonRim
import androidx.compose.ui.geometry.Size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import com.lumera.app.R
import com.lumera.app.ui.home.DpadRepeatGate
import com.lumera.app.ui.home.FocusPivotSpec
import com.lumera.app.data.tmdb.TmdbCastInfo
import com.lumera.app.data.tmdb.TmdbCompanyInfo
import com.lumera.app.data.tmdb.TmdbMetaPreview
import com.lumera.app.data.tmdb.TmdbVideoInfo

@Composable
fun DetailsScreen(
    type: String,
    id: String,
    addonBaseUrl: String? = null,
    resumePlaybackHint: String? = null,
    /** "Fortsätt på TV:n": play as soon as the page is open, with the best source, no picking. */
    autoPlay: Boolean = false,
    onAutoPlayStarted: () -> Unit = {},
    autoSelectSource: Boolean = false,
    rememberSourceSelection: Boolean = true,
    onPlayClick: (String, String, String, String, String, String, Stream, List<AddonSubtitle>, List<Stream>, List<MetaVideo>) -> Unit,
    onNavigateToDetails: (type: String, id: String) -> Unit = { _, _ -> },
    onNavigateToCastDetail: (personId: Int, personName: String) -> Unit = { _, _ -> },
    onNavigateToStudioDetail: (entityId: Int, entityKind: String, entityName: String, sourceType: String) -> Unit = { _, _, _, _ -> },
    onPosterResolved: (poster: String) -> Unit = {},
    onTrailerClick: (youtubeKey: String, trailerName: String) -> Unit = { _, _ -> },
    isTrailerLoading: Boolean = false,
    trailerReturnToken: Int = 0,
    viewModel: DetailsViewModel = hiltViewModel(key = "details_${type}_${id}")
) {
    // The page in the film's own colour, read from its poster
    val posterForTint = viewModel.state.collectAsState().value.meta?.poster
    FilmTint(posterUrl = posterForTint) {
        DetailsScreenBody(
            type = type,
            id = id,
            addonBaseUrl = addonBaseUrl,
            resumePlaybackHint = resumePlaybackHint,
            autoPlay = autoPlay,
            onAutoPlayStarted = onAutoPlayStarted,
            autoSelectSource = autoSelectSource,
            rememberSourceSelection = rememberSourceSelection,
            onPlayClick = onPlayClick,
            onNavigateToDetails = onNavigateToDetails,
            onNavigateToCastDetail = onNavigateToCastDetail,
            onNavigateToStudioDetail = onNavigateToStudioDetail,
            onPosterResolved = onPosterResolved,
            onTrailerClick = onTrailerClick,
            isTrailerLoading = isTrailerLoading,
            trailerReturnToken = trailerReturnToken,
            viewModel = viewModel
        )
    }
}

@Composable
private fun DetailsScreenBody(
    type: String,
    id: String,
    addonBaseUrl: String? = null,
    resumePlaybackHint: String? = null,
    /** "Fortsätt på TV:n": play as soon as the page is open, with the best source, no picking. */
    autoPlay: Boolean = false,
    onAutoPlayStarted: () -> Unit = {},
    autoSelectSource: Boolean = false,
    rememberSourceSelection: Boolean = true,
    onPlayClick: (String, String, String, String, String, String, Stream, List<AddonSubtitle>, List<Stream>, List<MetaVideo>) -> Unit,
    onNavigateToDetails: (type: String, id: String) -> Unit = { _, _ -> },
    onNavigateToCastDetail: (personId: Int, personName: String) -> Unit = { _, _ -> },
    onNavigateToStudioDetail: (entityId: Int, entityKind: String, entityName: String, sourceType: String) -> Unit = { _, _, _, _ -> },
    onPosterResolved: (poster: String) -> Unit = {},
    onTrailerClick: (youtubeKey: String, trailerName: String) -> Unit = { _, _ -> },
    isTrailerLoading: Boolean = false,
    trailerReturnToken: Int = 0,
    viewModel: DetailsViewModel
) {
    // (the OS asks as the page is first composed, not once it has been drawn dark: what was read
    // ahead is on its way a frame or two sooner; the speed critic, round 27)
    if (com.lumera.app.os.NeonOs.active) remember(type, id) { viewModel.loadDetails(type, id, addonBaseUrl) }
    else LaunchedEffect(type, id) { viewModel.loadDetails(type, id, addonBaseUrl) }

    val state by viewModel.state.collectAsState()
    val movie = state.meta
    val streamId = state.resolvedId ?: movie?.id ?: id // Resolved IMDb ID for stream/subtitle requests
    // Check contentKey to prevent stale content from the previous item flashing for one frame.
    // contentKey is set when meta loads and matches "$type:$id" of the navigation params.
    val isCurrentMovie = movie != null && !state.isLoading && state.contentKey == "$type:$id"
    val showMovieContent = isCurrentMovie

    LaunchedEffect(showMovieContent) {
        if (showMovieContent) {
            movie?.poster?.let { onPosterResolved(it) }
        }
    }
    // The player's pause screen tells what this title is about
    LaunchedEffect(showMovieContent, movie, streamId) {
        if (showMovieContent && movie != null) {
            com.lumera.app.ui.player.base.NowPlayingMeta.set(movie, setOf(id, streamId))
        }
    }
    // ...and who is in it, for the pause screen's faces (Neon Tokyo OS)
    val pauseCast = state.tmdbEnrichment?.castMembers
    LaunchedEffect(showMovieContent, movie, pauseCast) {
        if (showMovieContent && movie != null && pauseCast != null) {
            com.lumera.app.ui.player.base.NowPlayingMeta.setCast(movie.id, pauseCast)
        }
    }
    // ...and its age rating, said as the film starts (Neon Tokyo OS)
    val pauseAge = state.tmdbEnrichment?.ageRating
    LaunchedEffect(showMovieContent, movie, pauseAge) {
        if (showMovieContent && movie != null && pauseAge != null) {
            com.lumera.app.ui.player.base.NowPlayingMeta.setAge(movie.id, pauseAge)
        }
    }
    val sidebarState = if (isCurrentMovie) state.sidebarState else SidebarState.Closed

    val accentColor = MaterialTheme.colorScheme.primary
    val bg = MaterialTheme.colorScheme.background
    val textColor = MaterialTheme.colorScheme.onBackground
    val lifecycleOwner = LocalLifecycleOwner.current

    var showClearProgressDialog by remember { mutableStateOf(false) }
    var pendingPlaybackId by remember(type, id) { mutableStateOf(id) }
    var pendingPlaybackType by remember(type, id) { mutableStateOf(type) }
    var pendingPlaybackTitle by remember(type, id) { mutableStateOf("") }
    val autoPlayStream = state.autoPlayStream
    val addonSubtitles = state.addonSubtitles
    val availableStreams = state.availableStreams

    LaunchedEffect(autoPlayStream) {
        val stream = autoPlayStream ?: return@LaunchedEffect
        val urlToPlay = resolvePlayableUrl(stream)
        if (!urlToPlay.isNullOrEmpty()) {
            val playbackId = pendingPlaybackId.ifBlank { movie?.id ?: id }
            val playbackType = pendingPlaybackType.ifBlank { movie?.type ?: type }
            val playbackTitle = pendingPlaybackTitle.ifBlank { movie?.name ?: "" }
            onPlayClick(
                urlToPlay,
                playbackId,
                playbackType,
                playbackTitle,
                movie?.name ?: "",
                movie?.logo ?: "",
                stream,
                addonSubtitles,
                availableStreams,
                movie?.videos ?: emptyList()
            )
        }
        viewModel.consumeAutoPlayStream()
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshResumeState()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    // Back also stops a source that is still being picked behind the spinner, instead of leaving the page
    BackHandler(enabled = sidebarState !is SidebarState.Closed || (isCurrentMovie && state.isLoadingStreams)) {
        viewModel.goBackInSidebar()
    }

    val firstButtonFocusRequester = remember { FocusRequester() }
    /** Neon Tokyo OS: Play, or an arrow, pressed on the page's name alone: it counts as the page comes. */
    val osEarlyPlay = remember(type, id) { mutableStateOf(com.lumera.app.ui.components.DetailsHint.takePlayAsked("$type:$id")) }
    val osEarlyTurn = remember(type, id) { arrayOfNulls<androidx.compose.ui.input.key.Key>(1) }
    val osFocus = androidx.compose.ui.platform.LocalFocusManager.current
    val episodesButtonFocusRequester = remember { FocusRequester() }
    val restoreFocusRequester = remember { FocusRequester() }

    // Track the previous sidebar state so we can restore focus to the
    // episodes button when the episodes sidebar closes.
    var previousSidebarState by remember { mutableStateOf<SidebarState>(SidebarState.Closed) }
    LaunchedEffect(sidebarState) {
        if (sidebarState is SidebarState.Closed && previousSidebarState is SidebarState.Episodes) {
            kotlinx.coroutines.delay(50)
            runCatching { episodesButtonFocusRequester.requestFocus() }
        }
        previousSidebarState = sidebarState
    }
    var restoreRowKey by rememberSaveable { mutableStateOf<String?>(null) }
    var restoreIndex by rememberSaveable { mutableStateOf(-1) }
    val listState = rememberLazyListState()
    // Neon Tokyo OS: once the page has moved up, the profile picture in the corner steps aside
    // (it sat over "Director & cast", "Season 1"..., critic round 1)
    if (com.lumera.app.os.NeonOs.active) {
        val scrolled by remember { derivedStateOf { listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 24 } }
        LaunchedEffect(scrolled) { OsPageTop.scrolled = scrolled }
        DisposableEffect(Unit) { onDispose { OsPageTop.scrolled = false } }
        DisposableEffect(id) {
            OsPageTop.title = id
            onDispose { if (OsPageTop.title == id) OsPageTop.title = null }
        }
    }

    val tmdbPending = state.tmdbEnabled && state.tmdbLoading
    val contentReady = showMovieContent && !tmdbPending
    // (how long the page took to stand, from its first frame: next to nothing when it was read ahead)
    val openedAt = remember(type, id) { android.os.SystemClock.uptimeMillis() }
    if (com.lumera.app.os.NeonOs.active) {
        val readyAt = remember(type, id, contentReady) { if (contentReady) android.os.SystemClock.uptimeMillis() else 0L }
        LaunchedEffect(type, id, contentReady) {
            if (contentReady) android.util.Log.i("NeonAhead", "page $type:$id stood after ${android.os.SystemClock.uptimeMillis() - openedAt} ms (its words there after ${readyAt - openedAt})")
        }
    }
    // (nothing came: said so, with a way on; the light swept for ever, the speed critic, round 19)
    // (Try again pressed: the page that failed stays and says it is looking, till the title is there or
    // not. The whole page went away at the press and came back a moment later)
    var osLooking by remember(type, id) { mutableStateOf(false) }
    val osFailed = com.lumera.app.os.NeonOs.active && (state.loadFailed || osLooking) && movie == null
    LaunchedEffect(osLooking, state.loadFailed) {
        if (osLooking && state.loadFailed) { delay(500); osLooking = false }
    }
    var osKept by remember(type, id) { mutableStateOf<com.lumera.app.data.model.stremio.MetaItem?>(null) }
    LaunchedEffect(state.kept) { state.kept?.let { osKept = it } }

    // Track whether focus is inside the hero area (any button).
    // While hero has focus, suppress vertical pivot scrolling (viewport stays fixed,
    // just like the hero carousel on the home screen).
    var heroHasFocus by remember { mutableStateOf(false) }
    // (each press on the page: the trailer behind the buttons waits for the next rest)
    // (a state handed down, never read here: a press must not recompose the whole page)
    val osHeroKeys = remember { androidx.compose.runtime.mutableIntStateOf(0) }
    // (how much of the backdrop shows: all of it while the buttons have the focus, less below)
    var pageHasFocus by remember { mutableStateOf(false) }
    val osBackdropLight = androidx.compose.animation.core.animateFloatAsState(
        // (below the hero the picture steps further back, so the grey parts under the cast and
        // the trailers' names never sit on a bright scene, critic film round 9)
        if (pageHasFocus && !heroHasFocus) 0.26f else 1f,
        androidx.compose.animation.core.tween(450), label = "osBackdropLight"
    )

    // Vertical pivot for smooth row-to-row scrolling (matches home screen SimpleLayout)
    val density = LocalDensity.current
    @OptIn(ExperimentalFoundationApi::class)
    val verticalPivot = remember(density) {
        val pivotPx = with(density) { 71.dp.toPx() }
        FocusPivotSpec(
            customOffset = pivotPx,
            skipScrollProvider = { heroHasFocus },
            stiffnessProvider = { com.lumera.app.ui.motion.Glide.stiffness() }
        )
    }

    // The sources a button here opened (OK held on Play) close back onto Play. Nothing asked for
    // the focus then, so it fell to the first thing on the page: Play in the classic look, but the
    // story's "More" in the OS look, and the next OK opened the story instead of the film
    var heroOpenedSources by remember { mutableStateOf(false) }
    LaunchedEffect(sidebarState) {
        if (sidebarState !is SidebarState.Closed) {
            if (heroHasFocus && sidebarState !is SidebarState.Episodes) heroOpenedSources = true
        } else if (heroOpenedSources) {
            heroOpenedSources = false
            kotlinx.coroutines.delay(50)
            runCatching { firstButtonFocusRequester.requestFocus() }
        }
    }

    // When focus returns to the hero from a row, animate back to the top
    LaunchedEffect(heroHasFocus) {
        if (heroHasFocus && (listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0)) {
            listState.animateScrollToItem(0)
        }
    }

    LaunchedEffect(contentReady) {
        if (contentReady) {
            if (restoreRowKey != null) {
                // Back navigation from Jetpack Nav: restore focus
                runCatching { restoreFocusRequester.requestFocus() }
                restoreRowKey = null
                restoreIndex = -1
            } else {
                // First load: focus hero button
                // (the OS: from the stand-in's Play, which has it until this one is there)
                if (com.lumera.app.os.NeonOs.active) {
                    com.lumera.app.os.OsFocus.whenThere(firstButtonFocusRequester)
                    // (the last arrow pressed while it was on its way counts from here)
                    val turn = osEarlyTurn[0]
                    osEarlyTurn[0] = null
                    val way = when (turn) {
                        androidx.compose.ui.input.key.Key.DirectionRight -> androidx.compose.ui.focus.FocusDirection.Right
                        androidx.compose.ui.input.key.Key.DirectionDown -> androidx.compose.ui.focus.FocusDirection.Down
                        else -> null
                    }
                    if (way != null && !osEarlyPlay.value) {
                        androidx.compose.runtime.withFrameNanos { }
                        runCatching { osFocus.moveFocus(way) }
                        android.util.Log.i("NeonFilm", "an arrow pressed before the page was there")
                    }
                }
                else runCatching { firstButtonFocusRequester.requestFocus() }
            }
        }
    }

    // Restore focus when returning from trailer playback
    LaunchedEffect(trailerReturnToken) {
        if (trailerReturnToken > 0 && restoreRowKey != null) {
            runCatching { restoreFocusRequester.requestFocus() }
            restoreRowKey = null
            restoreIndex = -1
        }
    }

    // Neon Tokyo OS: Play turns the page's signs off one by one (OsSignsOut), from the press on
    // through the wait for a source and the dark before the film
    val finding = state.isLoadingStreams && sidebarState is SidebarState.Closed
    // Neon Tokyo OS: a title Home asked to play by itself lies under its picture until the player
    // comes. Looked through and nothing to play, or something to choose: this page is what is seen
    if (com.lumera.app.os.NeonOs.box) {
        val looked = remember { booleanArrayOf(false) }
        val failed = !state.isLoading && movie == null
        LaunchedEffect(state.isLoadingStreams, sidebarState is SidebarState.Closed, failed) {
            if (!com.lumera.app.overlay.OpeningHold.up) return@LaunchedEffect
            if (state.isLoadingStreams) looked[0] = true
            else if (sidebarState !is SidebarState.Closed || failed) com.lumera.app.overlay.OpeningHold.lift("the page has something to ask")
            else if (looked[0]) { delay(900); com.lumera.app.overlay.OpeningHold.lift("nothing came to play") }
        }
    }
    val signsOut = rememberSignsOut { com.lumera.app.os.NeonOs.active && (finding || com.lumera.app.ui.motion.NeonMotion.leaving) }
    // (an episode picked in the shelf below: the title may be off the top of the screen, so the
    // rows keep some light and the wait is a ring over them)
    val tubeWait = com.lumera.app.os.NeonOs.active && com.lumera.app.os.rememberOsWait(finding && heroHasFocus, after = OsSignsOut.OUT_MS.toLong(), least = 0L)

    // Smooth content reveal: animate alpha from 0→1 when content becomes ready
    // (the OS: a page read ahead is there with the page's own way in, and never fades in after it)
    val atOnce = remember(type, id, contentReady) { com.lumera.app.os.NeonOs.active && android.os.SystemClock.uptimeMillis() - openedAt < com.lumera.app.os.OsSteady.AFTER }
    val contentAlpha by animateFloatAsState(
        targetValue = if (contentReady) 1f else 0f,
        animationSpec = if (atOnce) androidx.compose.animation.core.snap() else tween(durationMillis = if (com.lumera.app.os.NeonOs.active) com.lumera.app.os.OsSteady.SWAP else 400),
        label = "content_reveal"
    )
    // The artwork settles from a touch closer while the page comes in, like a camera finding focus
    val backdropScale by animateFloatAsState(
        targetValue = if (contentReady) 1f else 1.06f,
        animationSpec = tween(durationMillis = 1_600, easing = androidx.compose.animation.core.FastOutSlowInEasing),
        label = "backdrop_settle"
    )
    // The title, facts and story come in one after another, once per page
    // (the OS: not a page whose card had its words. They stand from the first frame, and stay)
    val osCard = remember(type, id) {
        if (!com.lumera.app.os.NeonOs.active) null
        else com.lumera.app.ui.components.DetailsHint.card("$type:$id")
            ?: com.lumera.app.ui.components.DetailsHint.name("$type:$id")?.let { com.lumera.app.data.model.stremio.MetaItem(id = id, type = type, name = it) }
    }
    val heroPlayed = remember(type, id) { mutableStateOf(osCard?.description?.isNotBlank() == true) }
    // (a card that knew only the name, as a film sent from a phone: the name stands from the first frame
    // too, and is never taken away to come in again with the rest)
    val namePlayed = remember(type, id) { mutableStateOf(heroPlayed.value || !osCard?.name.isNullOrBlank()) }
    val nameStands = namePlayed.value && !heroPlayed.value
    var pageSaidUp by remember(type, id) { mutableStateOf(false) }
    LaunchedEffect(contentReady) {
        if (contentReady && !pageSaidUp) {
            pageSaidUp = true
            delay(1_000L)
            heroPlayed.value = true
            namePlayed.value = true
            // (the 4K pass shoots a page opened from a phone once it stands drawn, not the way to it)
            if (com.lumera.app.os.NeonOs.active) android.util.Log.i("HandoffOpen", "page up: $id")
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(bg)) {
        // Loading sweep — solid bg with subtle light sweep while data loads
        // Neon Tokyo OS: the picture the hero showed stands in until the page is ready, so the
        // page opens on it at once and the real artwork settles in over the same image
        val hint = remember(type, id) {
            if (com.lumera.app.ui.motion.NeonMotion.enabled) com.lumera.app.ui.components.DetailsHint.get("$type:$id") else null
        }
        // The shade over the artwork: dark behind the words on the left, a floor under the rows
        // (Neon Tokyo OS: measured on the screen's own width, darker out to where the story ends:
        // over 1700 px it stopped short of the words on a 4K screen, and the story sat on the
        // gold armour, critic film round 6)
        val heroShade = Modifier
                    .fillMaxSize()
                    .background(
                        if (com.lumera.app.os.NeonOs.active) osHeroShade(bg) else Brush.horizontalGradient(
                            colorStops = arrayOf(
                                0.0f to bg,
                                0.12f to bg.copy(alpha = 0.96f),
                                0.24f to bg.copy(alpha = 0.88f),
                                0.36f to bg.copy(alpha = 0.74f),
                                0.48f to bg.copy(alpha = 0.55f),
                                0.6f to bg.copy(alpha = 0.34f),
                                0.74f to bg.copy(alpha = 0.16f),
                                0.88f to bg.copy(alpha = 0.05f),
                                1.0f to Color.Transparent
                            ),
                            startX = 0f,
                            endX = 1700f
                        )
                    )
                    // And a floor of shade under the buttons and the rows below them
                    .background(
                        Brush.verticalGradient(
                            0.5f to Color.Transparent,
                            1f to bg.copy(alpha = 0.78f)
                        )
                    )
        // The stand-in stays under the page until the page has fully faded in, so there is no dip to dark
        if (hint != null && (!contentReady || contentAlpha < 1f)) {
            val ctx = LocalContext.current
            val early = remember(hint) { backdropRequest(ctx, hint.first, hint.second) }
            val room = if (com.lumera.app.os.NeonOs.box) rememberFaceRoom(hint.first.takeIf { early?.wash == false }) else null
            AsyncImage(
                model = early?.request,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .then(if (room != null) Modifier.osFaceRoom(room, bg) else Modifier)
                    .graphicsLayer { scaleX = backdropScale; scaleY = backdropScale }
                    .alpha(if (early?.wash == true) 0.5f else 0.84f)
            )
            // Neon Tokyo OS: the page's shade is there from the first frame with the picture, and
            // hands over to the page's own as that fades in
            Box(modifier = Modifier.graphicsLayer { alpha = 1f - contentAlpha }.then(heroShade))
            // (and its name, its facts, its story and Play, as the pressed card knew them)
            if (osCard != null && !osFailed) OsPageLoading(
                osCard,
                resume = resumePlaybackHint?.takeIf { type != "series" || playbackIdBelongsToSeries(id, it) },
                waits = !contentReady,
                early = osEarlyPlay,
                turned = osEarlyTurn
            ) { contentAlpha }
        } else if (!contentReady && !osFailed) {
            com.lumera.app.ui.components.DetailsLoadingSweep()
        }
        if (osFailed) OsPageFailed(
            title = osCard?.name ?: osKept?.name, logo = osCard?.logo,
            // (opened from a card its picture stands behind already)
            picture = if (hint == null) osKept?.poster else null, onPicture = hint != null || osKept?.poster != null,
            looking = osLooking,
            onRetry = { osLooking = true; viewModel.loadDetails(type, id, addonBaseUrl) }
        )
        if (showMovieContent && !tmdbPending) {
            val currentMovie = requireNotNull(movie)
            val detailsContext = LocalContext.current
            // (OS: a series with no backdrop of its own stands on its first episode's still rather
            // than a wash of its poster, or nothing at all, critic film round 19)
            val osStill = remember(currentMovie.background, currentMovie.videos) {
                if (!com.lumera.app.os.NeonOs.active || !currentMovie.background.isNullOrBlank()) null
                else currentMovie.videos.orEmpty()
                    .filter { it.season > 0 && !it.thumbnail.isNullOrBlank() }
                    .minWithOrNull(compareBy({ it.season }, { it.episode }))
                    ?.thumbnail
            }
            val backdrop = remember(currentMovie.background, currentMovie.poster, osStill) {
                backdropRequest(detailsContext, if (osStill != null) osStill else currentMovie.background, currentMovie.poster)
            }
            val faceRoom = if (com.lumera.app.os.NeonOs.box) rememberFaceRoom((osStill ?: currentMovie.background)?.takeIf { backdrop?.wash == false }) else null
            Box(modifier = Modifier.graphicsLayer { alpha = contentAlpha }.onPreviewKeyEvent { e ->
                if (e.type == KeyEventType.KeyDown) osHeroKeys.intValue++
                false
            }) {
            AsyncImage(
                model = backdrop?.request,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                // The artwork in its own colours on the right, where nothing is written over it
                modifier = Modifier
                    .fillMaxSize()
                    // (somebody's face in it keeps clear of the words)
                    .then(if (faceRoom != null) Modifier.osFaceRoom(faceRoom, bg) else Modifier)
                    .graphicsLayer { scaleX = backdropScale; scaleY = backdropScale }
                    // Neon Tokyo OS: the shot keeps drifting closer and a neon light leak crosses it once
                    .kenBurns()
                    .lightLeak(MaterialTheme.colorScheme.primary)
                    .alpha(if (backdrop?.wash == true) 0.5f else 0.84f)
                    // Neon Tokyo OS: with the focus below the buttons (episodes, cast, more) the
                    // picture steps back, so the small words there never sit on bright artwork
                    // (critic round 1: episode stories on the gold armour)
                    .then(if (com.lumera.app.os.NeonOs.active) Modifier.graphicsLayer { alpha = osBackdropLight.value * (1f - 0.78f * signsOut.value) } else Modifier)
            )
            // Neon Tokyo OS on the box: after a rest on the buttons the trailer plays silent where
            // the backdrop is (critic film rounds 19-20: a motion hero, as the Apple TV app's pages).
            // Box only: BuildConfig.NEON_OS is the SK3 build, so the Google TV app never decodes it here
            if (com.lumera.app.BuildConfig.NEON_OS) OsHeroMotion(
                youtubeKey = state.tmdbTrailer?.key,
                active = heroHasFocus && sidebarState == SidebarState.Closed,
                keys = osHeroKeys,
                modifier = Modifier.fillMaxSize().graphicsLayer { alpha = osBackdropLight.value * 0.9f * (1f - signsOut.value) }
            )

            Box(modifier = heroShade)
            // Neon Tokyo OS: the look's own light, low on the left under the buttons, as a sign
            // glows on a wet street (critic round 2: a look changed only the dots and Play's glow)
            if (com.lumera.app.os.NeonOs.active) {
                val lookLight = MaterialTheme.colorScheme.primary
                Box(
                    Modifier.fillMaxSize().graphicsLayer { alpha = contentAlpha }.drawBehind {
                        drawRect(
                            Brush.radialGradient(
                                0f to lookLight.copy(alpha = 0.2f),
                                0.45f to lookLight.copy(alpha = 0.07f),
                                1f to Color.Transparent,
                                center = androidx.compose.ui.geometry.Offset(size.width * 0.1f, size.height * 0.92f),
                                radius = size.width * 0.42f
                            )
                        )
                    }
                )
            }
            com.lumera.app.ui.components.NoiseOverlay()

            val enrichment = state.tmdbEnrichment
            val hasEnrichment = enrichment != null

            // Neon Tokyo OS: a series shows its seasons and episodes on the page itself, under Play
            val osShelf = com.lumera.app.os.NeonOs.active && type == "series" &&
                currentMovie.videos.orEmpty().any { it.season > 0 }
            val osEntryRequester = remember { FocusRequester() }
            val osUpNext = remember(currentMovie.id, currentMovie.videos, state.resumePlaybackId, resumePlaybackHint, osShelf) {
                if (!osShelf) null else {
                    val hinted = resumePlaybackHint?.takeIf { playbackIdBelongsToSeries(id, it) }
                    resolveEpisodeForPlaybackId(currentMovie.id, currentMovie.videos, hinted ?: state.resumePlaybackId)
                        ?: findFirstEpisode(currentMovie.videos)
                }
            }
            val osUpNextBegun = osUpNext?.let { ep ->
                state.episodeProgressMap["S${ep.season}:E${ep.episode}"]?.let { !it.watched && it.progress > 0.01f }
            } == true
            fun osPlayEpisode(ep: MetaVideo, choose: Boolean) {
                val trackId = episodePlaybackId(streamId, ep)
                val epTitle = episodeDisplayTitle(ep)
                pendingPlaybackId = trackId
                pendingPlaybackType = type
                pendingPlaybackTitle = epTitle
                viewModel.loadStreams(
                    type, episodeStreamId(streamId, ep), epTitle, sourceSelectionId = trackId,
                    forceSourcePicker = choose, autoSelectSource = autoSelectSource, rememberSourceSelection = rememberSourceSelection
                )
            }
            // Neon Tokyo OS: hold OK on an episode, its menu: a source of one's own choosing, watched
            // or not, and everything out before it watched in one go (critic film round 7, as Plex
            // and Infuse offer)
            var osEpisodeMenu by remember { mutableStateOf<MetaVideo?>(null) }
            // Neon Tokyo OS: "Story so far" before an episode (its menu, or the button by Play)
            var osStoryFor by remember { mutableStateOf<MetaVideo?>(null) }
            osStoryFor?.let { ep ->
                val told = remember(ep, currentMovie.videos) { osStoryBefore(currentMovie.videos, ep.season, ep.episode) }
                if (told.isEmpty()) osStoryFor = null
                else OsStorySoFar(
                    series = currentMovie.name, before = ep, episodes = told, onClose = { osStoryFor = null }, cards = state.episodeEnrichmentMap,
                    onPlay = {
                        osStoryFor = null
                        android.util.Log.i("NeonFilm", "story so far: play S${ep.season} E${ep.episode}")
                        osPlayEpisode(ep, false)
                    }
                )
            }
            // Neon Tokyo OS: the page's own "How was it?" (critic film round 18), read again each
            // time the page takes focus back, so a rating given at the film's end shows here
            var osRateMenu by remember { mutableStateOf(false) }
            if (com.lumera.app.os.NeonOs.active) {
                LaunchedEffect(currentMovie.id, pageHasFocus) { viewModel.refreshRating() }
            }
            // (Neon Tokyo OS: the Rate button opens in place into the three answers the title menu
            // and the film's end give, side by side; a menu over the page covered the button it
            // came from and listed them as lines, critic film round 21)
            val osRateRequester = remember { FocusRequester() }
            var osRateRefocus by remember { mutableStateOf(false) }
            LaunchedEffect(osRateMenu) {
                if (!osRateMenu && osRateRefocus) {
                    osRateRefocus = false
                    delay(40)
                    runCatching { osRateRequester.requestFocus() }
                }
            }
            LaunchedEffect(Unit) { viewModel.loadSpoilers() }
            osEpisodeMenu?.let { ep ->
                val seen = state.episodeProgressMap["S${ep.season}:E${ep.episode}"]?.watched == true
                val behind = remember(ep, currentMovie.videos, state.episodeProgressMap) {
                    episodesUpTo(currentMovie.videos, ep.season, ep.episode)
                        .any { e -> (e.season != ep.season || e.episode != ep.episode) && state.episodeProgressMap["S${e.season}:E${e.episode}"]?.watched != true }
                }
                LaunchedEffect(ep) { android.util.Log.i("NeonFilm", "episode menu: S${ep.season} E${ep.episode}") }
                com.lumera.app.livetv.ChoiceDialog(
                    title = episodeDisplayTitle(ep),
                    subtitle = "Season ${ep.season}  ·  Episode ${ep.episode}",
                    choices = buildList<Pair<String, () -> Unit>> {
                        add("Choose a source" to { osPlayEpisode(ep, choose = true) })
                        // (what came before it, told in short, critic film round 29)
                        if (osStoryBefore(currentMovie.videos, ep.season, ep.episode).isNotEmpty()) add("Story so far" to { osStoryFor = ep })
                        add((if (seen) "Mark as unwatched" else "Mark as watched") to { viewModel.toggleEpisodeWatched(ep) })
                        if (behind) add("Mark watched up to here" to { viewModel.markWatchedUpTo(ep) })
                        // (this profile's choice for every series: the stills and stories of what
                        // lies ahead kept back, Plex's spoiler-free episodes, critic film round 22)
                        val hiding = OsSpoilers.hidden.value
                        add((if (hiding) "Show stories of episodes ahead" else "Hide stories of episodes ahead") to { viewModel.setSpoilersHidden(!hiding) })
                    },
                    onDismiss = { osEpisodeMenu = null }
                )
            }

            @OptIn(ExperimentalFoundationApi::class)
            CompositionLocalProvider(LocalBringIntoViewSpec provides verticalPivot) {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    // (OS: scrolled past the hero, the rows melt into the screen's top instead of
                    // leaving cut captions and posters on its edge, critic film round 16)
                    .then(if (com.lumera.app.os.NeonOs.active) Modifier.osTopFade(40.dp, clear = 0.15f) { listState.firstVisibleItemIndex > 0 } else Modifier)
                    // (and the row the screen's foot cuts melts into it, as search's do: at rest the
                    // cast's circles were cut square by the frame, critic film round 31)
                    .then(if (com.lumera.app.os.NeonOs.active) Modifier.osBottomFade(40.dp) { listState.canScrollForward } else Modifier)
                    .onFocusChanged { pageHasFocus = it.hasFocus }
                    .osRowsOut(
                        signsOut,
                        top = { listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == "hero" }?.let { (it.offset + it.size).toFloat() } ?: 0f },
                        least = { if (heroHasFocus) 0f else 0.35f }
                    ),
                contentPadding = PaddingValues(top = 0.dp, bottom = 0.dp),
                verticalArrangement = Arrangement.spacedBy(15.dp)
            ) {
            // ── Hero item (fixed height, scroll-suppressed) ──
            item(key = "hero") {
            // (a film not out yet has its reminder in Play's place: no "No source yet" there)
            val osNotOut = remember(currentMovie.id, currentMovie.released, currentMovie.type) {
                com.lumera.app.os.NeonOs.active && currentMovie.type == "movie" && com.lumera.app.os.OsComingSoon.dayFor(currentMovie.id, currentMovie.released) != null
            }
            // Neon Tokyo OS: the best-source line's room goes once nothing is found, and the hero
            // shrinks by as much, so the buttons stay put and what follows rises into the gap
            // (critic film round 6: a 120 px dead band over "Season 1" on a series)
            // (and kept where the line says there is none: it was said, cut away with its room and
            // the rows jumped up 52 px, critic film round 66)
            val osSourceRoom by animateDpAsState(
                if (!com.lumera.app.os.NeonOs.active || state.bestSource != null || state.findingBestSource || (state.sourcesNone && !osNotOut)) 40.dp else 0.dp,
                tween(420),
                label = "sourceRoom"
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    // (Neon Tokyo OS: a little shorter, so what comes next, the episodes or the
                    // cast, peeks in whole at the foot rather than a heading cut in half, round 1)
                    // (and shorter again, so the cast's faces show at the foot, not their heading
                    // alone on the fold under a 105 px gap, critic film round 16; a 90 dp logo still
                    // fits under the 60 dp top)
                    .height(if (com.lumera.app.os.NeonOs.active) 382.dp + osSourceRoom else 500.dp)
                    .padding(start = 48.dp, end = 48.dp, top = 60.dp, bottom = if (com.lumera.app.os.NeonOs.active) 14.dp else 24.dp)
                    .onFocusChanged { heroHasFocus = it.hasFocus },
                verticalArrangement = Arrangement.Bottom
            ) {
                val titleStyle = NeonType.headline(36.sp, glow = MaterialTheme.colorScheme.primary).themed()

                // Neon Tokyo OS: the title catches a band of light once it has landed
                Box(modifier = Modifier.osSignTitle().entranceStep(0, namePlayed).shine(contentReady, delayMs = 650)) {
                if (!currentMovie.logo.isNullOrEmpty()) {
                    TitleLogo(
                        url = currentMovie.logo.orEmpty(),
                        name = currentMovie.name,
                        modifier = Modifier
                            .widthIn(max = 450.dp)
                            .heightIn(max = 90.dp),
                        // (OS: as large as Home showed it, by the same measure, critic film round 34)
                        fit = if (com.lumera.app.os.NeonOs.active) com.lumera.app.ui.components.OsHeroLogoFit else null,
                        named = nameStands,
                        fallback = {
                            NeonText(
                                text = currentMovie.name,
                                style = titleStyle,
                                color = textColor,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                softWrap = true
                            )
                        }
                    )
                } else {
                    NeonText(
                        text = currentMovie.name,
                        style = titleStyle,
                        color = textColor,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        softWrap = true
                    )
                }
                }

                // (OS: the gaps under the title a little tighter, so its top stands 16 dp clear of the
                // profile badge without the rows below moving down, critic film round 36)
                Spacer(modifier = Modifier.height(if (com.lumera.app.os.NeonOs.active) 14.dp else 16.dp))

                // (Neon Tokyo OS: "Film", as Home and the rail say it)
                val typeLabel = if (com.lumera.app.os.NeonOs.active && currentMovie.type == "movie") "Film"
                    else currentMovie.type.replaceFirstChar { it.uppercase() }
                val genreLabel = currentMovie.genres
                    ?.firstOrNull()
                    ?.replaceFirstChar { it.uppercase() }
                val yearLabel = extractPrimaryYear(currentMovie.releaseInfo).takeIf { it != "----" }

                val ageRating = enrichment?.ageRating
                val runtimeMin = enrichment?.runtimeMinutes
                    ?: com.lumera.app.domain.SmartHome.runtimeMinutes(currentMovie.runtime)
                // "Ends 22:47": when the film is over if it starts now; ticks with the clock
                val minuteTick by androidx.compose.runtime.produceState(System.currentTimeMillis()) {
                    while (true) {
                        delay(60_000L - System.currentTimeMillis() % 60_000L)
                        value = System.currentTimeMillis()
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .osTubeWait(tubeWait)
                        .osSign(signsOut)
                        .entranceStep(1, heroPlayed)
                ) {
                    Text(
                        text = typeLabel,
                        style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                        color = textColor.copy(alpha = 0.95f)
                    )
                    genreLabel?.let {
                        MetaDot(textColor)
                        Text(
                            text = it,
                            style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                            color = textColor.copy(alpha = 0.95f)
                        )
                    }
                    // (Neon Tokyo OS: a film not out yet says its day, in the cyan the next
                    // episode of a series is said in: "Out 13 Feb", in the year's place as on
                    // Home's hero: "2026 · Out tomorrow" said the year twice, critic film round 25)
                    val comingDay = if (com.lumera.app.os.NeonOs.active && currentMovie.type == "movie") {
                        remember(currentMovie.id, currentMovie.released) {
                            // (the day to stream the Coming soon row learnt, else the meta's cinema day)
                            com.lumera.app.os.OsComingSoon.dayFor(currentMovie.id, currentMovie.released)
                        }
                    } else null
                    yearLabel?.takeIf { comingDay == null }?.let {
                        MetaDot(textColor)
                        Text(
                            text = it,
                            style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                            color = textColor.copy(alpha = 0.95f)
                        )
                    }
                    run {
                        comingDay?.let {
                            MetaDot(textColor)
                            Text(
                                text = com.lumera.app.os.OsComingSoon.outLine(it.first, cinema = it.second),
                                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium, shadow = Shadow(Color.Black.copy(alpha = 0.7f), blurRadius = 14f)),
                                color = com.lumera.app.os.OsOn.lit.copy(alpha = 0.95f),
                                maxLines = 1
                            )
                        }
                    }

                    ageRating?.let {
                        MetaDot(textColor)
                        Text(
                            text = it,
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                            // (OS: in the line's own ink, as search, the title menu and the pause
                            // facts have it: a grey box on a white line read as a third tone,
                            // critic film round 28)
                            color = textColor.copy(alpha = if (com.lumera.app.os.NeonOs.active) 0.95f else 0.7f),
                            modifier = Modifier
                                .border(1.dp, textColor.copy(alpha = 0.3f), RoundedCornerShape(4.dp))
                                .padding(horizontal = 6.dp, vertical = 1.dp)
                        )
                    }

                    // Neon Tokyo OS: a series says how many seasons it has, not one episode's length
                    // (Home's hero leaves that out; the page said "59 min", critic round 3)
                    val osSeasons = if (com.lumera.app.os.NeonOs.active && currentMovie.type == "series")
                        currentMovie.videos.orEmpty().map { v -> v.season }.filter { n -> n > 0 }.distinct().size else 0
                    if (osSeasons > 0) {
                        MetaDot(textColor)
                        Text(
                            text = if (osSeasons == 1) "1 season" else "$osSeasons seasons",
                            style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                            color = textColor.copy(alpha = 0.95f)
                        )
                        // (and when it goes on, "S2 E5 on Friday" or "New episode", in the OS's
                        // cyan, critic film round 21)
                        val airing = remember(currentMovie.videos) { osNextAiring(currentMovie.videos) }
                        airing?.let {
                            MetaDot(textColor)
                            Text(
                                text = it.line,
                                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium, shadow = Shadow(Color.Black.copy(alpha = 0.7f), blurRadius = 14f)),
                                color = com.lumera.app.os.OsOn.lit.copy(alpha = 0.95f),
                                maxLines = 1
                            )
                        }
                    }
                    // (OS: the time item last on the line, so moving between Play and On TV
                    // changes the line's end only: "Ends at" / "Airs" mid-line pushed the IMDb
                    // badge 38 px each way, critic film round 55)
                    var osTimeItem: String? = null
                    runtimeMin?.takeIf { osSeasons == 0 && !(com.lumera.app.os.NeonOs.active && currentMovie.type == "series") }?.let {
                        MetaDot(textColor)
                        val hours = it / 60
                        val mins = it % 60
                        // Neon Tokyo OS: one way of writing a length everywhere ("1 h 4 min", as the guide and Top Shelf)
                        val display = if (com.lumera.app.os.NeonOs.active) (if (hours > 0) "$hours h $mins min" else "$mins min")
                            else if (hours > 0) "${hours}h ${mins}m" else "${mins}m"
                        Text(
                            text = display,
                            style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                            color = textColor.copy(alpha = 0.95f)
                        )
                        // (OS: not for a film that isn't out yet: "Out tomorrow · … · Ends at 17:28" said
                        // when a film no one can play would end)
                        val notOut = com.lumera.app.os.NeonOs.active && remember(currentMovie.id, currentMovie.released) {
                            com.lumera.app.os.OsComingSoon.dayFor(currentMovie.id, currentMovie.released) != null
                        }
                        if (currentMovie.type == "movie" && it in 20..400 && !notOut && !(com.lumera.app.os.NeonOs.active && (state.sourcesNone || state.lookingAgain))) {
                            // A film already started ends when what is left of it has played
                            // (OS: by what the line under Resume says is left, and not said twice: "Ends at
                            // 00:19" stood over "6 min left" at half past nine, critic film round 70)
                            val shown = state.left?.takeIf { com.lumera.app.os.NeonOs.active }?.leftMs?.takeIf { left -> left > 60_000L }
                            val leftMs = shown ?: state.movieLeftMs?.takeIf { left -> left < it * 60_000L }
                            // (OS: while the On TV button has the focus, the airing's own times:
                            // "Ends at 20:02" beside "On TV tonight 18:22" read as the airing's
                            // end, critic film round 54; Play's end again as the focus leaves)
                            val airs = osOnTvAirs.value?.takeIf { com.lumera.app.os.NeonOs.active && (osHoldWho.value in OS_ON_TV_HOLDS || osOnTvMenu.value) }
                            val timeWords = airs ?: ((if (leftMs != null && shown == null) com.lumera.app.ui.player.base.durationWords(leftMs) + " left  ·  " else "") +
                                "Ends at " + remember(minuteTick, it, leftMs) { com.lumera.app.ui.player.base.clockIn(detailsContext, leftMs ?: (it * 60_000L)) })
                            if (com.lumera.app.os.NeonOs.active) osTimeItem = timeWords
                            else Text(
                                text = timeWords,
                                // (Neon Tokyo OS: the line's own size, quieter, not a size smaller, round 5)
                                // (OS: brighter and on a soft shadow: the line's far end stands on the backdrop's
                                // bright part, where 72 % grey read at about 3:1, critic film round 21)
                                style = (if (com.lumera.app.os.NeonOs.active) MaterialTheme.typography.bodyLarge.copy(shadow = Shadow(Color.Black.copy(alpha = 0.7f), blurRadius = 14f))
                                    else MaterialTheme.typography.bodyMedium).copy(fontWeight = FontWeight.Medium),
                                color = Color.White.copy(alpha = if (com.lumera.app.os.NeonOs.active) 0.84f else 0.72f),
                                modifier = Modifier.padding(start = 2.dp)
                            )
                        }
                    }

                    // (OS: no "IMDb 0.0" for a title not out yet, read as the worst film there is, critic film round 43)
                    currentMovie.imdbRating?.takeIf { it.isNotBlank() && (it.toFloatOrNull() ?: 1f) > 0f }?.let { rating ->
                        if (com.lumera.app.os.NeonOs.active) MetaDot(textColor) else Spacer(modifier = Modifier.width(4.dp))
                        ImdbBadge()
                        Text(
                            text = rating,
                            style = MaterialTheme.typography.bodyLarge.copy(
                                fontWeight = FontWeight.Medium,
                                shadow = if (com.lumera.app.os.NeonOs.active) Shadow(Color.Black.copy(alpha = 0.7f), blurRadius = 14f) else null
                            ),
                            color = textColor.copy(alpha = 0.95f)
                        )
                    }
                    osTimeItem?.let { words ->
                        // (Neon Tokyo OS: one separator through the whole line, as Home's hero)
                        MetaDot(textColor)
                        // (brighter and on a soft shadow: the line's far end stands on the backdrop's
                        // bright part, where 72 % grey read at about 3:1, critic film round 21)
                        Text(
                            text = words,
                            style = MaterialTheme.typography.bodyLarge.copy(shadow = Shadow(Color.Black.copy(alpha = 0.7f), blurRadius = 14f), fontWeight = FontWeight.Medium),
                            // (a wait in the guide's cyan, as its "Starts in 39 min", critic film round 64)
                            color = if (words.startsWith("Starts in")) com.lumera.app.os.OsOn.lit.copy(alpha = 0.92f) else Color.White.copy(alpha = 0.84f),
                            maxLines = 1,
                            modifier = Modifier.padding(start = 2.dp)
                        )
                    }
                    // (the word its ticket is stamped with, on the page too, critic film round 70: a series'
                    // here; a film's stands beside its buttons, where nothing of the picture is under it)
                    if (com.lumera.app.os.NeonOs.active && type == "series") OsPageStamp(viewModel.osProfile, currentMovie.id, viewModel::seenAt, tall = false)
                }

                Spacer(modifier = Modifier.height(if (com.lumera.app.os.NeonOs.active) 16.dp else 24.dp))
                // Kept to the shaded left side so it stays readable over bright artwork
                // Neon Tokyo OS: three lines, kept within the shaded side over a pool of night
                // (critic round 2: four lines ran out to x 790 onto sand and cloud); a longer story
                // ends in "More", Up from Play, which opens the whole of it (critic film round 11)
                if (com.lumera.app.os.NeonOs.active) com.lumera.app.os.OsMoreText(
                    text = remember(currentMovie.description) { com.lumera.app.ui.components.tidySynopsis(currentMovie.description ?: "") },
                    heading = currentMovie.name,
                    // (in the hero's order and words, "Film · Science Fiction · 2024", round 13, and
                    // with its length and IMDb as the hero has them: the sheet dropped both, round 19)
                    // (and its age mark, as the page's line has it, round 22: "PG-13" was dropped)
                    subheading = listOfNotNull(
                        if (type == "series") "Series" else "Film",
                        currentMovie.genres?.firstOrNull()?.takeIf { it.isNotBlank() },
                        currentMovie.releaseInfo?.take(4)?.takeIf { y -> y.length == 4 && y.all { it.isDigit() } },
                        ageRating?.takeIf { it.isNotBlank() },
                        runtimeMin?.takeIf { type != "series" && it > 0 }?.let { m -> if (m >= 60) "${m / 60} h ${m % 60} min" else "$m min" },
                        currentMovie.imdbRating?.takeIf { it.isNotBlank() && (it.toFloatOrNull() ?: 1f) > 0f }?.let { "IMDb $it" }
                    ).joinToString("  ·  "),
                    style = MaterialTheme.typography.bodyLarge.copy(
                        shadow = Shadow(Color.Black.copy(alpha = 0.6f), blurRadius = 10f)
                    ),
                    color = textColor,
                    maxLines = 3,
                    modifier = Modifier
                        .widthIn(max = 500.dp)
                        .osSign(signsOut)
                        .entranceStep(2, heroPlayed)
                ) else Synopsis(
                    text = currentMovie.description ?: "",
                    // A soft shade under the letters keeps them clear over bright artwork
                    style = MaterialTheme.typography.bodyLarge.copy(
                        shadow = Shadow(Color.Black.copy(alpha = 0.6f), blurRadius = 10f)
                    ),
                    color = textColor,
                    maxLines = 4,
                    // About seventy letters a line, which reads easily from the sofa
                    modifier = Modifier
                        .widthIn(max = 560.dp)
                        .entranceStep(2, heroPlayed)
                )
                Spacer(modifier = Modifier.height(if (com.lumera.app.os.NeonOs.active) 26.dp else 32.dp))

                val firstEpisode = remember(currentMovie.id, currentMovie.videos) {
                    findFirstEpisode(currentMovie.videos)
                }
                val hintedResumePlaybackId = remember(type, id, resumePlaybackHint) {
                    when (type) {
                        "series" -> resumePlaybackHint?.takeIf { playbackIdBelongsToSeries(id, it) }
                        else -> resumePlaybackHint?.takeIf { it == id }
                    }
                }
                val resumePlaybackId = hintedResumePlaybackId ?: state.resumePlaybackId
                val resumeEpisode = remember(currentMovie.id, currentMovie.videos, resumePlaybackId) {
                    if (type == "series") {
                        resolveEpisodeForPlaybackId(currentMovie.id, currentMovie.videos, resumePlaybackId)
                    } else {
                        null
                    }
                }
                val parsedResumeSeasonEpisode = remember(resumePlaybackId) {
                    parseSeasonEpisodeFromPlaybackId(resumePlaybackId)
                }
                val firstEpisodeSeason = firstEpisode?.season?.takeIf { it > 0 } ?: 1
                val firstEpisodeNumber = firstEpisode?.episode?.takeIf { it > 0 } ?: 1

                // No onNavigateDown — Compose's default DOWN navigation
                // handles hero→row transitions reliably after disposal/recomposition.

                val isInWatchlist by viewModel.isInWatchlist.collectAsState()

                if (type == "series") {
                    // (nothing found: the button says what it does now, in the width it had: the brightest
                    // word on the page was "Play" over "No source yet", critic film round 70)
                    val playWord = if (resumePlaybackId != null) {
                        val resumeSeason = resumeEpisode?.season?.takeIf { it > 0 } ?: parsedResumeSeasonEpisode?.first
                        val resumeNumber = resumeEpisode?.episode?.takeIf { it > 0 } ?: parsedResumeSeasonEpisode?.second
                        if (resumeSeason != null && resumeNumber != null) {
                            "Resume S${resumeSeason} E${resumeNumber}"
                        } else {
                            "Resume"
                        }
                    } else {
                        "Play S${firstEpisodeSeason} E${firstEpisodeNumber}"
                    }
                    val lookAgain = com.lumera.app.os.NeonOs.active && (state.sourcesNone || state.lookingAgain || (state.noneLast && state.findingBestSource)) && !osNotOut
                    val tell = osTellWord(lookAgain && !state.lookingAgain, state.lookedAgain, viewModel)
                    val playLabel = tell?.first ?: if (lookAgain) "Look again" else playWord

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.osSign(signsOut).onPreviewKeyEvent { event ->
                            if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionDown) {
                                // Neon Tokyo OS: down onto the episode Play would start
                                if (osShelf && runCatching { osEntryRequester.requestFocus() }.isSuccess) return@onPreviewKeyEvent true
                                // Redirect focus to the Play button before the system
                                // resolves the Down target, so the below-hero content
                                // always receives focus from the same horizontal position.
                                firstButtonFocusRequester.requestFocus()
                            }
                            false
                        }
                    ) {
                        // A press plays (or picks up where it was, with the source used before);
                        // holding OK for a second opens the sources to choose from instead
                        fun playEpisode(choose: Boolean, pickBest: Boolean = autoSelectSource) {
                                val ep = resumeEpisode ?: firstEpisode ?: return
                                val trackId = resumePlaybackId ?: episodePlaybackId(streamId, ep)
                                val epStreamId = episodeStreamId(streamId, ep)
                                val epTitle = when {
                                    resumePlaybackId != null && resumeEpisode != null -> episodeDisplayTitle(resumeEpisode)
                                    resumePlaybackId != null && parsedResumeSeasonEpisode != null ->
                                        "S${parsedResumeSeasonEpisode.first}:E${parsedResumeSeasonEpisode.second} - ${currentMovie.name}"
                                    resumePlaybackId != null -> currentMovie.name
                                    else -> episodeDisplayTitle(ep)
                                }
                                pendingPlaybackId = trackId
                                pendingPlaybackType = type
                                pendingPlaybackTitle = epTitle
                                viewModel.loadStreams(type, epStreamId, epTitle, sourceSelectionId = trackId, forceSourcePicker = choose, autoSelectSource = pickBest, rememberSourceSelection = rememberSourceSelection)
                        }
                        LaunchedEffect(autoPlay) {
                            if (!autoPlay) return@LaunchedEffect
                            onAutoPlayStarted()
                            playEpisode(choose = false, pickBest = true)
                        }
                        LaunchedEffect(osEarlyPlay.value) {
                            if (!osEarlyPlay.value) return@LaunchedEffect
                            osEarlyPlay.value = false
                            android.util.Log.i("NeonFilm", "play pressed before the page was there")
                            playEpisode(choose = false)
                        }
                        ExpandableIconButton(
                            label = playLabel,
                            // (as wide for either word, whichever it opens on: the row stepped aside, critic film round 73)
                            alsoFits = tell?.second ?: if (com.lumera.app.os.NeonOs.active) (if (lookAgain) playWord else "Look again") else null,
                            icon = osTellIcon(tell) ?: if (lookAgain) Icons.Rounded.Search else Icons.Default.PlayArrow,
                            alwaysLabel = com.lumera.app.os.NeonOs.active,
                            modifier = Modifier.focusRequester(firstButtonFocusRequester),
                            pinLeft = com.lumera.app.os.NeonOs.active,
                            holdHint = OS_HOLD_LOOK.takeIf { tell != null },
                            onClick = { if (tell != null) viewModel.tellWhenHere() else if (lookAgain) viewModel.lookAgain() else { com.lumera.app.ui.player.os.OsFilmPrints.forget(); playEpisode(choose = false) } },
                            onHold = { if (lookAgain) viewModel.lookAgain() else playEpisode(choose = true) }
                        )

                        // (the other ways to watch it straight after Play, critic film round 35)
                        OsOpenInAppButton(state.streamingOn, currentMovie.name)
                        OsOnTvButton(currentMovie.name)

                        // (Neon Tokyo OS: not where the page shows the episodes itself, a second
                        // list of them in another design, critic round 1)
                        if (!osShelf) ExpandableIconButton(
                            label = "Episodes",
                            icon = Icons.AutoMirrored.Filled.List,
                            modifier = Modifier.focusRequester(episodesButtonFocusRequester),
                            onClick = { viewModel.openEpisodes() }
                        )

                        val seriesTrailer = state.tmdbTrailer
                        if (seriesTrailer != null) {
                            ExpandableIconButton(
                                label = "Trailer",
                                // (OS: an outline as the check and bookmark beside it, critic film round 21)
                                icon = if (com.lumera.app.os.NeonOs.active) Icons.Outlined.Videocam else Icons.Default.Videocam,
                                onClick = { onTrailerClick(seriesTrailer.key, seriesTrailer.name) }
                            )
                        }

                        // Neon Tokyo OS: a sitcom put on for its own sake, any episode will do: one
                        // picked at random from those not seen yet (all of them once all are seen),
                        // critic film round 25 (Netflix and Plex shuffle a series)
                        if (com.lumera.app.os.NeonOs.active && osShelf) {
                            val shuffleFrom = remember(currentMovie.videos, state.episodeProgressMap) {
                                osShufflePool(currentMovie.videos) { s, e -> state.episodeProgressMap["S$s:E$e"]?.watched == true }
                            }
                            if (shuffleFrom.size >= 3) ExpandableIconButton(
                                label = "Random episode",
                                icon = Icons.Rounded.Shuffle,
                                onClick = {
                                    val ep = shuffleFrom.random()
                                    val epTitle = episodeDisplayTitle(ep)
                                    val trackId = episodePlaybackId(streamId, ep)
                                    android.util.Log.i("NeonMoments", "random episode: S${ep.season} E${ep.episode} of ${shuffleFrom.size}")
                                    pendingPlaybackId = trackId
                                    pendingPlaybackType = type
                                    pendingPlaybackTitle = epTitle
                                    viewModel.loadStreams(type, episodeStreamId(streamId, ep), epTitle, sourceSelectionId = trackId, autoSelectSource = autoSelectSource, rememberSourceSelection = rememberSourceSelection)
                                }
                            )
                        }

                        // Neon Tokyo OS: back to a series after a while, what happened in the
                        // episodes before the next one, told in short (critic film round 29)
                        if (com.lumera.app.os.NeonOs.active && osShelf && resumeEpisode != null) {
                            val toldBefore = remember(currentMovie.videos, resumeEpisode) { osStoryBefore(currentMovie.videos, resumeEpisode.season, resumeEpisode.episode).isNotEmpty() }
                            if (toldBefore) ExpandableIconButton(
                                label = "Story so far",
                                icon = Icons.Rounded.AutoStories,
                                onClick = { osStoryFor = resumeEpisode }
                            )
                        }

                        // Neon Tokyo OS: a running series with its next episode dated says when it
                        // comes and offers to say so then, in the Control Center, as a film not out
                        // yet does (critic film round 23: no way to follow a series)
                        if (com.lumera.app.os.NeonOs.active) {
                            val followCtx = LocalContext.current
                            val nextOut = remember(currentMovie.videos) { osNextAiring(currentMovie.videos)?.takeIf { !it.justOut && it.date != null } }
                            val outDay = nextOut?.date
                            if (nextOut != null && outDay != null) {
                                LaunchedEffect(currentMovie.id) { com.lumera.app.os.OsComingSoon.load(followCtx) }
                                val episodeWord = "S${nextOut.season} E${nextOut.episode}"
                                val told = com.lumera.app.os.OsComingSoon.list.any { it.id == currentMovie.id && it.what == episodeWord }
                                ExpandableIconButton(
                                    label = if (told) "Reminder set for $episodeWord" else "Remind me when $episodeWord is out",
                                    icon = if (told) Icons.Filled.NotificationsActive else Icons.Outlined.NotificationsNone,
                                    isActive = told,
                                    onClick = {
                                        // (a wait for an older episode gives way to this one)
                                        if (com.lumera.app.os.OsComingSoon.has(currentMovie.id) && !told) {
                                            com.lumera.app.os.OsComingSoon.toggle(followCtx, currentMovie.id, "series", currentMovie.name, outDay)
                                        }
                                        com.lumera.app.os.OsComingSoon.toggle(followCtx, currentMovie.id, "series", currentMovie.name, outDay, episodeWord)
                                    }
                                )
                            }
                        }

                        // Neon Tokyo OS: every episode out so far seen in one press, as a film's
                        // tick does (critic film round 6: a series had no way to it but episode by
                        // episode)
                        if (com.lumera.app.os.NeonOs.active) {
                            val seriesSeen = remember(currentMovie.videos, state.episodeProgressMap) {
                                seriesAllWatched(currentMovie.videos) { s, e -> state.episodeProgressMap["S$s:E$e"]?.watched == true }
                            }
                            ExpandableIconButton(
                                label = if (seriesSeen) "Series watched" else "Mark series watched",
                                icon = if (seriesSeen) Icons.Filled.CheckCircle else Icons.Outlined.CheckCircle,
                                isActive = seriesSeen,
                                onClick = { viewModel.toggleSeriesWatched() }
                            )
                        }

                        ExpandableIconButton(
                            label = if (isInWatchlist) "Watchlisted" else "Add to watchlist",
                            icon = if (isInWatchlist) Icons.Default.Bookmark else Icons.Default.BookmarkBorder,
                            isActive = isInWatchlist,
                            onClick = { viewModel.toggleWatchlist() }
                        )

                        if (com.lumera.app.os.NeonOs.active) {
                            val rated = viewModel.rating.collectAsState().value
                            if (osRateMenu) OsRateInline(
                                rated,
                                onRate = { viewModel.rate(it) },
                                onClose = { back -> osRateRefocus = back; osRateMenu = false }
                            ) else OsRateButton(rated, Modifier.focusRequester(osRateRequester)) { osRateMenu = true }
                        }

                        if (resumePlaybackId != null) {
                            ExpandableIconButton(
                                label = "Clear progress",
                                // (OS: a clock let go of: an × said nothing until it had the focus, critic film round 68)
                                icon = if (com.lumera.app.os.NeonOs.active) Icons.Rounded.HistoryToggleOff else Icons.Default.Close,
                                onClick = { showClearProgressDialog = true }
                            )
                        }

                        // (a print kept from the episode Resume starts)
                        if (resumeEpisode != null && resumePlaybackId != null) com.lumera.app.ui.player.os.OsFilmPrintButton(viewModel.osProfile, resumePlaybackId, { com.lumera.app.ui.player.base.formatTime(it) }) { at ->
                            com.lumera.app.ui.player.os.OsFilmPrints.playFrom(resumePlaybackId, at)
                            playEpisode(choose = false)
                        }
                    }
                } else {
                    // Neon Tokyo OS: a film not out yet asks to be told when it is, in Play's place
                    // (held, the sources all the same); what it has not got (a tick, a rating)
                    // waits until then (critic film round 21: nothing looked ahead)
                    val osCtx = LocalContext.current
                    val osComing = if (com.lumera.app.os.NeonOs.active) remember(currentMovie.id, currentMovie.released) {
                        com.lumera.app.os.OsComingSoon.dayFor(currentMovie.id, currentMovie.released)
                    } else null
                    val osComingDay = osComing?.first
                    LaunchedEffect(osComingDay) { if (osComingDay != null) com.lumera.app.os.OsComingSoon.load(osCtx) }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.osSign(signsOut).onPreviewKeyEvent { event ->
                            if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionDown) {
                                firstButtonFocusRequester.requestFocus()
                            }
                            false
                        }
                    ) {
                        LaunchedEffect(autoPlay) {
                            if (!autoPlay) return@LaunchedEffect
                            onAutoPlayStarted()
                            pendingPlaybackId = streamId
                            pendingPlaybackType = type
                            pendingPlaybackTitle = currentMovie.name
                            viewModel.loadStreams(type, streamId, currentMovie.name, autoSelectSource = true, rememberSourceSelection = rememberSourceSelection)
                        }
                        LaunchedEffect(osEarlyPlay.value) {
                            if (!osEarlyPlay.value) return@LaunchedEffect
                            osEarlyPlay.value = false
                            if (osComingDay != null) return@LaunchedEffect
                            android.util.Log.i("NeonFilm", "play pressed before the page was there")
                            pendingPlaybackId = streamId
                            pendingPlaybackType = type
                            pendingPlaybackTitle = currentMovie.name
                            viewModel.loadStreams(type, streamId, currentMovie.name, autoSelectSource = autoSelectSource, rememberSourceSelection = rememberSourceSelection)
                        }
                        val lookAgain = com.lumera.app.os.NeonOs.active && (state.sourcesNone || state.lookingAgain || (state.noneLast && state.findingBestSource)) && !osNotOut
                        val tell = osTellWord(lookAgain && !state.lookingAgain, state.lookedAgain, viewModel)
                        if (osComingDay != null) {
                            val waiting = com.lumera.app.os.OsComingSoon.list.any { it.id == currentMovie.id }
                            val osHome = osComing?.second == true
                            ExpandableIconButton(
                                // (the guide's words for the same thing, and one width either way:
                                // "Notify me" grew into "We'll tell you" and pushed the row 62 px,
                                // critic film round 24)
                                // (a film only in cinemas says what the reminder is for: on its day
                                // in cinemas, "In cinemas now" comes up; a bare "Remind me" left it
                                // open, critic film round 28)
                                // (and which day: "Remind me on the day" and "Reminder set" never
                                // said it, critic film round 31)
                                // (one only to cinemas is asked about for its day at home, which the
                                // box can play: on its cinema day the reminder aimed at a day nothing
                                // would play it, critic film round 34)
                                label = if (osHome) (if (waiting) "Reminder set  \u00B7  for its home release" else "Remind me when it\u2019s out at home")
                                    else if (waiting) "Reminder set  \u00B7  " + com.lumera.app.os.OsComingSoon.dayShort(osComingDay)
                                    else "Remind me  \u00B7  " + com.lumera.app.os.OsComingSoon.dayLong(osComingDay),
                                // (OS: fitted to its own words, as "Will record" is once set: kept
                                // at the longer label's width it had 45 px spare each side, critic
                                // film round 38)
                                alsoFits = if (com.lumera.app.os.NeonOs.active) null
                                    else if (osHome) (if (waiting) "Remind me when it\u2019s out at home" else "Reminder set  \u00B7  for its home release")
                                    else if (waiting) "Remind me  \u00B7  " + com.lumera.app.os.OsComingSoon.dayLong(osComingDay)
                                    else "Reminder set  \u00B7  " + com.lumera.app.os.OsComingSoon.dayShort(osComingDay),
                                icon = if (waiting) Icons.Filled.NotificationsActive else Icons.Outlined.NotificationsNone,
                                isActive = waiting,
                                alwaysLabel = true,
                                // (centred in its one width: "Remind me" left a 60 px empty tail,
                                // critic film round 25)
                                centred = true,
                                modifier = Modifier.focusRequester(firstButtonFocusRequester).widthIn(min = 172.dp),
                                pinLeft = com.lumera.app.os.NeonOs.active,
                                onClick = { com.lumera.app.os.OsComingSoon.toggle(osCtx, currentMovie.id, "movie", currentMovie.name, osComingDay, cinema = osHome, home = osHome) },
                                onHold = {
                                    pendingPlaybackId = streamId
                                    pendingPlaybackType = type
                                    pendingPlaybackTitle = currentMovie.name
                                    viewModel.loadStreams(type, streamId, currentMovie.name, forceSourcePicker = true, autoSelectSource = autoSelectSource, rememberSourceSelection = rememberSourceSelection)
                                }
                            )
                        } else ExpandableIconButton(
                            label = tell?.first ?: if (lookAgain) "Look again" else if (resumePlaybackId != null) "Resume" else "Play",
                            alsoFits = tell?.second ?: if (com.lumera.app.os.NeonOs.active) "Look again" else null,
                            holdHint = OS_HOLD_LOOK.takeIf { tell != null },
                            icon = osTellIcon(tell) ?: if (lookAgain) Icons.Rounded.Search else Icons.Default.PlayArrow,
                            alwaysLabel = com.lumera.app.os.NeonOs.active,
                            modifier = Modifier.focusRequester(firstButtonFocusRequester),
                            pinLeft = com.lumera.app.os.NeonOs.active,
                            onClick = play@{
                                if (tell != null) { viewModel.tellWhenHere(); return@play }
                                if (lookAgain) { viewModel.lookAgain(); return@play }
                                com.lumera.app.ui.player.os.OsFilmPrints.forget()
                                pendingPlaybackId = streamId
                                pendingPlaybackType = type
                                pendingPlaybackTitle = currentMovie.name
                                viewModel.loadStreams(type, streamId, currentMovie.name, autoSelectSource = autoSelectSource, rememberSourceSelection = rememberSourceSelection)
                            },
                            // Held for a second: the sources to choose from, whatever was used before
                            onHold = hold@{
                                if (lookAgain) { viewModel.lookAgain(); return@hold }
                                pendingPlaybackId = streamId
                                pendingPlaybackType = type
                                pendingPlaybackTitle = currentMovie.name
                                viewModel.loadStreams(type, streamId, currentMovie.name, forceSourcePicker = true, autoSelectSource = autoSelectSource, rememberSourceSelection = rememberSourceSelection)
                            }
                        )

                        // (the other ways to watch it straight after Play, the round buttons after
                        // them: third, after the trailer, "On TV" split the round ones, critic film
                        // round 35)
                        OsOpenInAppButton(state.streamingOn, currentMovie.name)
                        OsOnTvButton(currentMovie.name)
                        val movieTrailer = state.tmdbTrailer
                        if (movieTrailer != null) {
                            ExpandableIconButton(
                                label = "Trailer",
                                // (OS: an outline as the check and bookmark beside it, critic film round 21)
                                icon = if (com.lumera.app.os.NeonOs.active) Icons.Outlined.Videocam else Icons.Default.Videocam,
                                onClick = { onTrailerClick(movieTrailer.key, movieTrailer.name) }
                            )
                        }

                        if (osComingDay == null) ExpandableIconButton(
                            label = if (state.isMovieWatched) "Watched" else "Mark as watched",
                            // (Neon Tokyo OS: a tick in a ring, filled once seen; "+" is for adding
                            // to a list everywhere else, critic round 1)
                            icon = if (com.lumera.app.os.NeonOs.active) {
                                if (state.isMovieWatched) Icons.Filled.CheckCircle else Icons.Outlined.CheckCircle
                            } else if (state.isMovieWatched) Icons.Default.Check else Icons.Default.Add,
                            isActive = state.isMovieWatched,
                            onClick = { viewModel.toggleMovieWatched() }
                        )

                        ExpandableIconButton(
                            label = if (isInWatchlist) "Watchlisted" else "Add to watchlist",
                            icon = if (isInWatchlist) Icons.Default.Bookmark else Icons.Default.BookmarkBorder,
                            isActive = isInWatchlist,
                            onClick = { viewModel.toggleWatchlist() }
                        )

                        if (com.lumera.app.os.NeonOs.active && osComingDay == null) {
                            val rated = viewModel.rating.collectAsState().value
                            if (osRateMenu) OsRateInline(
                                rated,
                                onRate = { viewModel.rate(it) },
                                onClose = { back -> osRateRefocus = back; osRateMenu = false }
                            ) else OsRateButton(rated, Modifier.focusRequester(osRateRequester)) { osRateMenu = true }
                        }

                        if (resumePlaybackId != null) {
                            ExpandableIconButton(
                                label = "Clear progress",
                                // (OS: a clock let go of: an × said nothing until it had the focus, critic film round 68)
                                icon = if (com.lumera.app.os.NeonOs.active) Icons.Rounded.HistoryToggleOff else Icons.Default.Close,
                                onClick = { showClearProgressDialog = true }
                            )
                        }

                        // (a print kept from it in the pause: OK plays from that very picture)
                        if (osComingDay == null) com.lumera.app.ui.player.os.OsFilmPrintButton(viewModel.osProfile, streamId, { com.lumera.app.ui.player.base.formatTime(it) }) { at ->
                            com.lumera.app.ui.player.os.OsFilmPrints.playFrom(streamId, at)
                            pendingPlaybackId = streamId
                            pendingPlaybackType = type
                            pendingPlaybackTitle = currentMovie.name
                            viewModel.loadStreams(type, streamId, currentMovie.name, autoSelectSource = autoSelectSource, rememberSourceSelection = rememberSourceSelection)
                        }

                        if (com.lumera.app.os.NeonOs.active) OsPageStamp(viewModel.osProfile, currentMovie.id, viewModel::seenAt)

                        // Works around a Compose focus-tree bug where requestFocus()
                        // silently fails when a container has a single focusable child.
                        if (resumePlaybackId == null && !isInWatchlist) {
                            Spacer(modifier = Modifier
                                .size(0.dp)
                                .onFocusChanged {
                                    if (it.isFocused) firstButtonFocusRequester.requestFocus()
                                }
                                .focusable()
                            )
                        }
                    }
                }

                // The source Play starts, so the list rarely needs opening
                Box(
                    Modifier
                        .height(osSourceRoom)
                        .clipToBounds(),
                    contentAlignment = Alignment.TopStart
                ) {
                    Column(Modifier.osSign(signsOut).wrapContentHeight(Alignment.Top, unbounded = true)) {
                        Spacer(modifier = Modifier.height(14.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                        val airing = osOnTvLine.value?.takeIf { com.lumera.app.os.NeonOs.active && (osHoldWho.value in OS_ON_TV_HOLDS || osOnTvMenu.value) }
                        state.left?.takeIf { resumePlaybackId == it.id && airing == null }?.let { OsLeftAt(it, series = type == "series", ink = textColor) }
                        BestSourceLine(
                            best = state.bestSource,
                            finding = state.findingBestSource || state.lookingAgain,
                            noneLast = state.noneLast || state.lookingAgain,
                            textColor = textColor,
                            accent = accentColor,
                            none = state.sourcesNone && !state.lookingAgain && !osNotOut,
                            still = state.lookedAgain,
                            told = com.lumera.app.os.NeonOs.active && state.sourcesNone && com.lumera.app.ui.watchlist.OsTellHere.has(viewModel.osProfile, viewModel.osAskedFor.orEmpty()),
                            likely = state.likelySource,
                            airing = airing,
                            short = state.left?.id == resumePlaybackId && resumePlaybackId != null
                        )
                        }
                    }
                }
            }
            } // hero item

            if (osShelf) {
                item(key = "os_episodes") {
                    OsEpisodeShelf(
                        videos = currentMovie.videos.orEmpty(),
                        progress = state.episodeProgressMap,
                        enrichment = state.episodeEnrichmentMap,
                        upNext = osUpNext,
                        upNextBegun = osUpNextBegun,
                        entryRequester = osEntryRequester,
                        upRequester = firstButtonFocusRequester,
                        onPlay = { osPlayEpisode(it, choose = false) },
                        onHold = { osEpisodeMenu = it },
                        modifier = Modifier.padding(top = 12.dp),
                        hideAhead = OsSpoilers.hidden.value
                    )
                }
            }

            // ── TMDB Enrichment Sections ──
            if (hasEnrichment) {
                val castMembers = enrichment?.castMembers.orEmpty()
                val directorMembers = enrichment?.directorMembers.orEmpty()
                val writerMembers = enrichment?.writerMembers.orEmpty()
                val companies = enrichment?.productionCompanies.orEmpty()
                val networks = enrichment?.networks.orEmpty()
                val tmdbCollection = state.tmdbCollection
                // (in the OS, a film of the title's own collection is left out of "More like this":
                // its row comes next and showed the same posters twice, critic film round 14)
                val tmdbRecommendations = if (com.lumera.app.os.NeonOs.active && tmdbCollection.isNotEmpty()) {
                    val inCollection = tmdbCollection.mapTo(HashSet()) { it.tmdbId }
                    state.tmdbRecommendations.filter { it.tmdbId !in inCollection }
                } else state.tmdbRecommendations

                val leadingCrew = directorMembers + writerMembers
                // Modifier applied to the first TMDB section so Up always returns to the Play button
                // (Neon Tokyo OS: with the episodes in between, Up from the cast goes to them)
                var firstSectionClaimed = osShelf
                fun firstSectionModifier(): Modifier {
                    if (firstSectionClaimed) return Modifier
                    firstSectionClaimed = true
                    return Modifier.onPreviewKeyEvent { event ->
                        if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionUp) {
                            firstButtonFocusRequester.requestFocus()
                            true
                        } else false
                    }
                }

                if (castMembers.isNotEmpty() || leadingCrew.isNotEmpty()) {
                    item(key = "tmdb_cast") {
                        // (a series' are its creators: "Director & cast" read wrong on one, round 2)
                        val maker = if (type == "series") "Creators" else "Director"
                        // (OS: "and", as every other heading of the page says it, "Trailers and extras",
                        // critic film round 11)
                        val title = if (leadingCrew.isNotEmpty() && castMembers.isNotEmpty()) (if (com.lumera.app.os.NeonOs.active) "$maker and cast" else "$maker & cast")
                            else if (leadingCrew.isNotEmpty()) maker
                            else "Cast"
                        Column(modifier = firstSectionModifier().padding(top = 28.dp)) {
                            SectionHeader(title, textColor, Modifier.padding(start = 48.dp))
                            Spacer(modifier = Modifier.height(10.dp))
                            CastRow(
                                leadingCrew, castMembers, accentColor, textColor,
                                onPersonClick = { personId, personName, rowIndex ->
                                    restoreRowKey = "tmdb_cast"
                                    restoreIndex = rowIndex
                                    onNavigateToCastDetail(personId, personName)
                                },
                                restoreIndex = if (restoreRowKey == "tmdb_cast") restoreIndex else -1,
                                restoreFocusRequester = if (restoreRowKey == "tmdb_cast") restoreFocusRequester else null
                            )
                        }
                    }
                }



                val networkCompanies = networks.map { TmdbCompanyInfo(name = it.name, logo = it.logo, tmdbId = it.tmdbId) }
                val isTvShow = type == "series"

                // TV shows: Networks first, then Production. Movies: Production first, then Networks.
                val firstStudios = if (isTvShow) networkCompanies else companies
                val firstLabel = if (isTvShow) "Network" else "Production"
                val secondStudios = if (isTvShow) companies else networkCompanies
                val secondLabel = if (isTvShow) "Production" else "Network"

                val firstStudioKind = if (isTvShow) "network" else "company"
                val secondStudioKind = if (isTvShow) "company" else "network"

                // Neon Tokyo OS: one "From" row, networks and studios together, the channel or
                // studio first (critic film round 5: two thin rows read as a list of logos twice)
                val osFrom = com.lumera.app.os.NeonOs.active
                // (a row only for two or more: one logo alone read as a stray tile, and Information
                // already names the one studio, critic film round 11)
                // (logos only: "Michael De Luca" and "Gate 34" in words beside the FX and hulu marks
                // read as a person and a stray plate; Information names those, critic film round 53)
                val osFromAll = (firstStudios + secondStudios).distinctBy { it.name.lowercase() }
                    .let { all -> if (osFrom) all.filter { !it.logo.isNullOrBlank() } else all }
                if (osFrom && osFromAll.size >= 2) {
                    val from = osFromAll.take(8)
                    // (a network's id and a studio's are counted apart at TMDB, so each keeps its own kind)
                    val fromKinds = from.map { c -> if (c in firstStudios) firstStudioKind else secondStudioKind }
                    item(key = "tmdb_studios_first") {
                        Column(modifier = firstSectionModifier().padding(top = 28.dp)) {
                            SectionHeader(if (com.lumera.app.os.NeonOs.active) "Studios and networks" else "From", textColor, Modifier.padding(start = 48.dp))
                            Spacer(modifier = Modifier.height(10.dp))
                            StudioRow(
                                from, textColor, accentColor,
                                onStudioClick = { studioId, studioName ->
                                    restoreRowKey = "tmdb_studios_first"
                                    restoreIndex = from.indexOfFirst { it.tmdbId == studioId && it.name == studioName }
                                    onNavigateToStudioDetail(studioId, fromKinds.getOrElse(restoreIndex) { firstStudioKind }, studioName, type)
                                },
                                restoreIndex = if (restoreRowKey == "tmdb_studios_first") restoreIndex else -1,
                                restoreFocusRequester = if (restoreRowKey == "tmdb_studios_first") restoreFocusRequester else null,
                                kindOf = { c -> fromKinds.getOrElse(from.indexOf(c)) { firstStudioKind } },
                                from = type
                            )
                        }
                    }
                }

                if (!osFrom && firstStudios.isNotEmpty()) {
                    item(key = "tmdb_studios_first") {
                        Column(modifier = firstSectionModifier().padding(top = 28.dp)) {
                            SectionHeader(firstLabel, textColor, Modifier.padding(start = 48.dp))
                            Spacer(modifier = Modifier.height(10.dp))
                            StudioRow(
                                firstStudios, textColor, accentColor,
                                onStudioClick = { studioId, studioName ->
                                    restoreRowKey = "tmdb_studios_first"
                                    restoreIndex = firstStudios.indexOfFirst { it.tmdbId == studioId }
                                    onNavigateToStudioDetail(studioId, firstStudioKind, studioName, type)
                                },
                                restoreIndex = if (restoreRowKey == "tmdb_studios_first") restoreIndex else -1,
                                restoreFocusRequester = if (restoreRowKey == "tmdb_studios_first") restoreFocusRequester else null,
                                kindOf = { firstStudioKind },
                                from = type
                            )
                        }
                    }
                }

                if (!osFrom && secondStudios.isNotEmpty()) {
                    item(key = "tmdb_studios_second") {
                        Column(modifier = Modifier.padding(top = 28.dp)) {
                            SectionHeader(secondLabel, textColor, Modifier.padding(start = 48.dp))
                            Spacer(modifier = Modifier.height(10.dp))
                            StudioRow(
                                secondStudios, textColor, accentColor,
                                onStudioClick = { studioId, studioName ->
                                    restoreRowKey = "tmdb_studios_second"
                                    restoreIndex = secondStudios.indexOfFirst { it.tmdbId == studioId }
                                    onNavigateToStudioDetail(studioId, secondStudioKind, studioName, type)
                                },
                                restoreIndex = if (restoreRowKey == "tmdb_studios_second") restoreIndex else -1,
                                restoreFocusRequester = if (restoreRowKey == "tmdb_studios_second") restoreFocusRequester else null,
                                kindOf = { secondStudioKind },
                                from = type
                            )
                        }
                    }
                }

                // Neon Tokyo OS: every trailer and clip, one row of pictures
                if (com.lumera.app.os.NeonOs.active && state.tmdbExtras.isNotEmpty()) {
                    item(key = "os_extras") {
                        Column(modifier = Modifier.padding(top = 28.dp)) {
                            SectionHeader("Trailers and extras", textColor, Modifier.padding(start = 48.dp))
                            // (a wide picture grows further up than a poster: at 10 dp the one in
                            // focus all but touched the heading, critic film round 10)
                            Spacer(modifier = Modifier.height(18.dp))
                            OsExtrasRow(state.tmdbExtras, backdrop = state.meta?.background?.takeIf { it.isNotBlank() } ?: state.meta?.poster, stills = state.tmdbEnrichment?.stills.orEmpty()) { v -> onTrailerClick(v.key, v.name) }
                        }
                    }
                }

                if (tmdbRecommendations.isNotEmpty()) {
                    item(key = "tmdb_recs") {
                        Column(modifier = Modifier.padding(top = 28.dp)) {
                            SectionHeader("More like this", textColor, Modifier.padding(start = 48.dp))
                            Spacer(modifier = Modifier.height(if (com.lumera.app.os.NeonOs.active) 4.dp else 10.dp))
                            RecommendationRow(
                                        tmdbRecommendations, accentColor,
                                        rowKey = "tmdb_recs",
                                        onItemClick = { navType, navId, rowKey, index ->
                                            restoreRowKey = rowKey
                                            restoreIndex = index
                                            onNavigateToDetails(navType, navId)
                                        },
                                        restoreIndex = if (restoreRowKey == "tmdb_recs") restoreIndex else -1,
                                        restoreFocusRequester = if (restoreRowKey == "tmdb_recs") restoreFocusRequester else null
                                    )
                        }
                    }
                }

                val collectionName = state.tmdbCollectionName
                if (tmdbCollection.isNotEmpty() && collectionName != null) {
                    item(key = "tmdb_collection") {
                        Column(modifier = Modifier.padding(top = 28.dp)) {
                            SectionHeader(collectionName, textColor, Modifier.padding(start = 48.dp))
                            Spacer(modifier = Modifier.height(if (com.lumera.app.os.NeonOs.active) 4.dp else 10.dp))
                            RecommendationRow(
                                            tmdbCollection, accentColor,
                                            rowKey = "tmdb_collection",
                                            selfId = state.tmdbSelfId,
                                            onItemClick = { navType, navId, rowKey, index ->
                                                restoreRowKey = rowKey
                                                restoreIndex = index
                                                onNavigateToDetails(navType, navId)
                                            },
                                            restoreIndex = if (restoreRowKey == "tmdb_collection") restoreIndex else -1,
                                            restoreFocusRequester = if (restoreRowKey == "tmdb_collection") restoreFocusRequester else null
                                        )
                        }
                    }
                }

                // Neon Tokyo OS: the title's facts at the foot of its page
                if (com.lumera.app.os.NeonOs.active && enrichment != null) {
                    item(key = "os_information") {
                        val osBestWords = remember(state.bestSource) {
                            state.bestSource?.labels?.filterNot { osSourceChipOnly(it) }?.joinToString("  ·  ")?.takeIf { it.isNotBlank() }
                        }
                        val osSubWords = remember(state.addonSubtitles) { osSubtitleLanguages(state.addonSubtitles.map { it.lang }) }
                        val osAudioWords = remember(enrichment.language, state.availableStreams, state.sourceNames) {
                            val made = enrichment.language?.let { code ->
                                runCatching { java.util.Locale.forLanguageTag(code).getDisplayLanguage(java.util.Locale.ENGLISH) }.getOrNull()
                                    ?.takeIf { it.isNotBlank() && !it.equals(code, true) }?.replaceFirstChar { c -> c.uppercase() }
                            }
                            // (the sources fetched for the page when the list was never opened: the
                            // line was missing until it was, critic film round 28)
                            val names = state.availableStreams.map { st -> osReleaseName(st.description ?: st.title ?: st.name ?: "") }
                                .ifEmpty { state.sourceNames.map { osReleaseName(it) } }
                            // (a part to a line, as the cell holds two: wrapped, a line ended on
                            // its "·", "English as made ·", critic film round 29)
                            if (names.isEmpty()) null else osAudioLanguages(made, names)?.split("  \u00B7  ")?.take(2)?.joinToString("\n")
                        }
                        OsInformation(
                            enrichment,
                            series = type == "series",
                            modifier = Modifier.padding(top = 28.dp),
                            bestSource = osBestWords,
                            subtitles = osSubWords,
                            audio = osAudioWords,
                            streaming = state.streamingOn
                        )
                    }
                }

                item(key = "tmdb_spacer") { Spacer(modifier = Modifier.height(48.dp)) }
            }
            } // LazyColumn
            } // CompositionLocalProvider verticalPivot
            } // contentAlpha Box
        }

        GlassSidebar(
            state = sidebarState,
            startEpisodeId = state.resumePlaybackId,
            episodeProgressMap = state.episodeProgressMap,
            episodeEnrichmentMap = state.episodeEnrichmentMap,
            onToggleWatched = { episode -> viewModel.toggleEpisodeWatched(episode) },
            onDismiss = { viewModel.closeSidebar() },
            onBack = { viewModel.goBackInSidebar() },
            onEpisodeSelected = { episode ->
                val trackId = episodePlaybackId(streamId, episode)
                val epStreamId = episodeStreamId(streamId, episode)
                val epTitle = episodeDisplayTitle(episode)
                pendingPlaybackId = trackId
                pendingPlaybackType = type
                pendingPlaybackTitle = epTitle
                viewModel.loadStreams(type, epStreamId, epTitle, sourceSelectionId = trackId, autoSelectSource = autoSelectSource, rememberSourceSelection = rememberSourceSelection)
            },
            onSourceSelected = { stream ->
                viewModel.closeSidebar()
                val playbackId = pendingPlaybackId.ifBlank { movie?.id ?: id }
                val urlToPlay = resolvePlayableUrl(stream)
                if (!urlToPlay.isNullOrEmpty()) {
                    val playbackType = pendingPlaybackType.ifBlank { movie?.type ?: type }
                    val playbackTitle = pendingPlaybackTitle.ifBlank { movie?.name ?: "" }
                    onPlayClick(
                        urlToPlay,
                        playbackId,
                        playbackType,
                        playbackTitle,
                        movie?.name ?: "",
                        movie?.logo ?: "",
                        stream,
                        addonSubtitles,
                        availableStreams,
                        movie?.videos ?: emptyList()
                    )
                }
            }
        )

        // Centered loading spinner for auto-resolve paths (remembered source, auto-select)
        // (the OS: only when it takes a moment: sources found before Play was pressed start with no ring)
        val resolving = (state.isLoadingStreams && sidebarState is SidebarState.Closed) || isTrailerLoading
        // (and with the page's signs going out, the title alone lit, the wait is a tube under it)
        if (if (com.lumera.app.os.NeonOs.active) com.lumera.app.os.rememberOsWait(isTrailerLoading || (resolving && !heroHasFocus), least = 0L) else resolving) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                if (com.lumera.app.os.NeonOs.active) OsTube(length = 160.dp)
                else CircularProgressIndicator(
                    color = Color.White.copy(alpha = 0.92f),
                    strokeWidth = 3.dp,
                    strokeCap = androidx.compose.ui.graphics.StrokeCap.Round,
                    modifier = Modifier.size(36.dp)
                )
            }
        }

        // Clear progress confirmation dialog
        if (showClearProgressDialog) {
            androidx.compose.ui.window.Dialog(
                onDismissRequest = { showClearProgressDialog = false },
                properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)
            ) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(
                        modifier = Modifier
                            .widthIn(max = 400.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(bg)
                            .border(1.dp, Color.White.copy(0.1f), RoundedCornerShape(16.dp))
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            "Clear progress?",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = textColor
                        )
                        Spacer(Modifier.height(12.dp))
                        Text(
                            "All watch progress for this title is removed, on Trakt too. This can\u2019t be undone.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = textColor.copy(0.7f),
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center
                        )
                        Spacer(Modifier.height(20.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally)
                        ) {
                            val cancelFocusRequester = remember { FocusRequester() }

                            DialogButton(
                                text = "Cancel",
                                modifier = Modifier.width(120.dp).focusRequester(cancelFocusRequester),
                                onClick = { showClearProgressDialog = false }
                            )
                            DialogButton(
                                text = "Clear",
                                isDestructive = true,
                                modifier = Modifier.width(120.dp),
                                onClick = {
                                    showClearProgressDialog = false
                                    viewModel.confirmClearProgress()
                                }
                            )

                            LaunchedEffect(Unit) {
                                kotlinx.coroutines.delay(200)
                                runCatching { cancelFocusRequester.requestFocus() }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * TV-style icon button that expands to reveal a text label on focus.
 * Mirrors the TopNavItem bubble-expand pattern.
 */
/**
 * Neon Tokyo OS: the title page's rating button: "Rate" with an open thumb until the profile has
 * said, then what it said ("Love it" with a heart, "Like it", "Not for me"), lit as chosen.
 */
/** How far a hold on the page's main button has come (0..1), for the OK mark's ring to fill. */
private val osHoldShown = androidx.compose.runtime.mutableFloatStateOf(0f)

/**
 * What a hold does on the title page button in focus, as the hint under the row says it ("" when
 * a hold does nothing there, or the focus is off the buttons): "Hold to see all 5 sources" on Play,
 * "Hold to record or remind" on On TV, none on the rating or the story (it stayed on Play's words
 * wherever the focus was, critic film rounds 48 and 49).
 */
private val osHoldWho = androidx.compose.runtime.mutableStateOf(OS_HOLD_SOURCES)

/** [osHoldWho] for a button whose hold opens the sources ("Hold to see all N sources"). */
private const val OS_HOLD_SOURCES = "\u0000sources"

/** The On TV button's airing, "Airs 18:22 – 19:52", for the meta line while that button has the focus. */
private val osOnTvAirs = androidx.compose.runtime.mutableStateOf<String?>(null)

/** The same airing's channel and times, for the line under the buttons ("Cinema Blue  ·  09:29 – 10:59"). */
private val osOnTvLine = androidx.compose.runtime.mutableStateOf<String?>(null)

/** The On TV button's menu is open: the line behind it stays that airing's, not Play's source (critic film round 66). */
private val osOnTvMenu = androidx.compose.runtime.mutableStateOf(false)

/** What a hold on the On TV button does, by its state: [osHoldWho]'s words while it has the focus. */
private val OS_ON_TV_HOLDS = setOf("Hold to record or remind", "Hold to cancel or remind", "Hold to stop recording")

/**
 * The remote's round OK key in a whole thin ring; held, the ring fills with cyan as the button
 * does (three quarters of a ring at rest read as a loading spinner, critic film round 22).
 */
@Composable
private fun OsHoldOkMark() {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(26.dp)
            .drawBehind {
                val ring = 1.5.dp.toPx()
                val inset = androidx.compose.ui.geometry.Offset(ring / 2f, ring / 2f)
                val box = androidx.compose.ui.geometry.Size(size.width - ring, size.height - ring)
                drawCircle(Color(0xFF2B3446), radius = size.minDimension / 2f - ring * 1.6f)
                drawCircle(Color.White.copy(alpha = 0.3f), radius = (size.minDimension - ring) / 2f, style = androidx.compose.ui.graphics.drawscope.Stroke(ring))
                val held = osHoldShown.floatValue
                if (held > 0f) drawArc(
                    com.lumera.app.os.OsOn.lit, startAngle = -90f, sweepAngle = 360f * held, useCenter = false,
                    topLeft = inset, size = box,
                    style = androidx.compose.ui.graphics.drawscope.Stroke(ring * 1.4f, cap = androidx.compose.ui.graphics.StrokeCap.Round)
                )
            }
    ) {
        Text("OK", color = Color.White.copy(alpha = 0.92f), fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.2.sp)
    }
}

/**
 * Neon Tokyo OS: the Rate button opened in place, "Not for me", "Like it", "Love it" as the title
 * menu and the film's end give them, the focus on the one said (unsaid: "Like it"). A choice or
 * Back closes it onto the Rate button ([onClose] true); the focus going on along the row closes
 * it where it went (false).
 */
@Composable
private fun OsRateInline(rating: Int, onRate: (Int) -> Unit, onClose: (Boolean) -> Unit) {
    val first = remember { FocusRequester() }
    var had by remember { mutableStateOf(false) }
    // (closed by a choice or Back: the focus leaving as the answers go must not close it again)
    var done by remember { mutableStateOf(false) }
    fun close(back: Boolean) { if (!done) { done = true; onClose(back) } }
    LaunchedEffect(Unit) {
        delay(40)
        runCatching { first.requestFocus() }
    }
    // (as tall as the icon buttons it stands in for, the pills free to stand over it: taller,
    // they lifted the whole column 3 px as they came, critic film round 23)
    Box(Modifier.height(42.dp), contentAlignment = Alignment.Center) {
    com.lumera.app.ui.player.os.OsRateButtons(
        rating = rating,
        onRate = { key -> android.util.Log.i("NeonRatings", "rated on the page: $key"); onRate(key); close(true) },
        wide = true,
        modifier = Modifier
            .wrapContentHeight(unbounded = true)
            .onFocusChanged { f ->
                if (f.hasFocus) had = true
                else if (had) close(false)
            }
            .onPreviewKeyEvent { e ->
                if (e.key != Key.Back && e.key != Key.Escape) return@onPreviewKeyEvent false
                if (e.type == KeyEventType.KeyUp) close(true)
                true
            },
        modifierOf = { key -> if (key == (if (rating == 0) 1 else rating)) Modifier.focusRequester(first) else Modifier }
    )
    }
}

@Composable
private fun OsRateButton(rating: Int, modifier: Modifier = Modifier, onClick: () -> Unit) {
    ExpandableIconButton(
        // (the rating's own words, as the film's end and the title menu say them, critic film round 19)
        label = when (rating) { 2 -> "Love it"; 1 -> "Like it"; -1 -> "Not for me"; else -> "Rate" },
        icon = when (rating) {
            2 -> Icons.Rounded.Favorite
            1 -> Icons.Rounded.ThumbUp
            -1 -> Icons.Rounded.ThumbDown
            // (unrated, the open thumb the menus use: the icon sets' own "off" thumbs read as
            // filled, so as "Liked", critic film rounds 20-21)
            else -> com.lumera.app.ui.player.os.OsThumbs.UpOpen
        },
        isActive = rating != 0,
        // (the CI walks to it by this line)
        modifier = modifier.onFocusChanged { if (it.isFocused) android.util.Log.i("NeonRatings", "rate button in focus ($rating)") },
        onClick = { android.util.Log.i("NeonRatings", "rate menu opened ($rating)"); onClick() }
    )
}

/**
 * Neon Tokyo OS: "Open in HBO Max", where the title streams on a service whose app is on the TV
 * (TMDB's watch providers for Sweden), as a TV's watch options do; none without such an app.
 */
@Composable
private fun OsOpenInAppButton(services: List<String>, title: String) {
    if (!com.lumera.app.os.NeonOs.active || services.isEmpty()) return
    val context = androidx.compose.ui.platform.LocalContext.current
    val app = remember(services) { com.lumera.app.os.OsServiceApps.find(context, services) } ?: return
    LaunchedEffect(app.packageName) { android.util.Log.i("NeonFilm", "open in: ${app.service} (${app.packageName}) for $title") }
    ExpandableIconButton(
        label = "Open in ${app.service}",
        icon = Icons.AutoMirrored.Rounded.OpenInNew,
        onClick = {
            android.util.Log.i("NeonFilm", "open in: launching ${app.packageName}")
            runCatching { context.startActivity(app.launch) }
        }
    )
}

/** The title page's airing found last, there at once when one comes back to the page (the focus finds its button). */
private var lastAiring: Pair<String, Pair<com.lumera.app.livetv.IptvChannel, com.lumera.app.livetv.Programme>>? = null

/**
 * Neon Tokyo OS: the title's next airing on the household's channels, "On TV Fri 21:00 · Cinema
 * Blue": OK sets a reminder for it (Live TV's own), or on now tunes to it (critic film round 33:
 * the guide and the catalog never met). None when the guide has no airing of its name.
 */
@Composable
private fun OsOnTvButton(title: String) {
    // (the box: the TCL would read every channel and the guide for a title's page)
    if (!com.lumera.app.os.NeonOs.box || title.isBlank()) return
    val live by com.lumera.app.livetv.LiveTv.state.collectAsState()
    val guide = com.lumera.app.livetv.seenGuide()
    val context = androidx.compose.ui.platform.LocalContext.current
    // (the household's channels read from the box, as search reads them, never fetched for a page)
    LaunchedEffect(Unit) {
        if (live !is com.lumera.app.livetv.LiveTv.State.Ready && com.lumera.app.livetv.LiveTv.source(context) != null) {
            runCatching { com.lumera.app.livetv.LiveTv.load(context) }
        }
    }
    val channels = when (val l = live) {
        is com.lumera.app.livetv.LiveTv.State.Ready -> l.channels
        is com.lumera.app.livetv.LiveTv.State.Failed -> l.channels
        else -> emptyList()
    }
    // (looked for away from the main thread: a big service's guide held the page's first frames;
    // the speed critic, round 22)
    val airing by androidx.compose.runtime.produceState(lastAiring?.takeIf { it.first == title && it.second.second.stop > System.currentTimeMillis() }?.second, channels, guide, title) {
        // (the guide let go of behind Home, on its way back: the airing found before stays)
        if (guide.isEmpty() && com.lumera.app.livetv.LiveTv.guideLetGo) return@produceState
        value = if (channels.isEmpty() || guide.isEmpty()) null
        else kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { com.lumera.app.livetv.osTvAiring(channels, guide, title, System.currentTimeMillis()) }
        lastAiring = value?.let { title to it }
    }
    val (channel, show) = airing ?: return
    // (read again each minute: the meta line counts down to it, "Starts in 38 min", and a page left
    // open went on saying the first minute's words, and "On TV Tonight 20:00" past its start)
    val now by androidx.compose.runtime.produceState(System.currentTimeMillis()) {
        while (true) {
            kotlinx.coroutines.delay(60_000L - System.currentTimeMillis() % 60_000L + 40L)
            value = System.currentTimeMillis()
        }
    }
    val onNow = show.isOn(now)
    val time = remember(show.start) { com.lumera.app.livetv.osAiringWhen(show.start, now) }
    // (with its day, "Today 15:23", where the bare time could be any day: the menu said 15:23
    // three times and never which day, critic film round 36)
    // ("Tonight" from 17:00, as the Recordings list, the channel menu and Coming up say it: one
    // airing read "Today 20:28" here and "Tonight 20:28" there, critic film round 38)
    // (and only while still to come: one on since 19:07 is "today", critic film round 39)
    val today = remember(show.start) { if (java.util.Calendar.getInstance().apply { timeInMillis = show.start }.get(java.util.Calendar.HOUR_OF_DAY) >= 17 && show.start >= System.currentTimeMillis()) "Tonight" else "Today" }
    // ("This morning 05:01" before the night is out, as the banner says it, critic film round 73)
    val whenWords = if (time.firstOrNull()?.isDigit() == true) "${if (today == "Today") com.lumera.app.livetv.osTodayWord(show.start, now) else today} $time" else time
    var reminded by remember(channel.id, show.start) { mutableStateOf(com.lumera.app.livetv.LiveReminders.has(channel.id, show.start)) }
    LaunchedEffect(channel.id, show.start) {
        android.util.Log.i("NeonFilm", "on tv: ${show.title} ${if (onNow) "now" else time} on ${channel.name}")
    }
    // (with its day, as its menu and "Will record · Today 17:06" say it, critic film round 37)
    // (the day-word its own part, "On TV · Tonight 03:41 · Cinema Blue", as "Will record ·
    // Tonight 03:41" has it: "On TV Tonight" read as a programme's name, critic film round 62)
    // (still to come, its time alone: the channel and its times stand right below while the button
    // has the focus, and "Starts in …" above, critic film round 66)
    val offer = if (onNow) "On TV now  \u00B7  ${channel.name}" else "On TV  \u00B7  $whenWords"
    val set = "Reminder set  \u00B7  $whenWords"
    // (held: record it, as the guide's menu would, from the film's own page; the button then
    // says so, critic film round 35: Plex DVR and YouTube TV record from a title's page)
    val recId = com.lumera.app.livetv.LiveRecordings.idOf(channel.id, show.start)
    val recording = com.lumera.app.livetv.LiveRecordings.isRecording(channel.id, show.start)
    val recSet = com.lumera.app.livetv.LiveRecordings.has(channel.id, show.start)
    // (with the channel, as "On TV tonight 22:47 · Cinema Blue" had it before Record, critic
    // film round 40)
    val recWords = if (recording) "Recording now  \u00B7  ${channel.name}" else "Will record  \u00B7  $whenWords"
    var menu by remember { mutableStateOf(false) }
    // (what the hold does now: after Record it cancels, critic film round 49)
    val holdWords = if (recording) "Hold to stop recording" else if (recSet) "Hold to cancel or remind" else "Hold to record or remind"
    // (its times for the meta line, said while this button has the focus)
    // (its start said once, on the button beside it: "Airs 02:30 – 04:00" here and "On TV tonight
    // 02:30" there gave it twice 200 px apart, critic film round 61; its end alone: the airing's
    // length beside the film's read as two running times, round 62)
    // (still to come: how long until it starts, in the guide's words and the menu's halves,
    // "Starts in 1 h": "Airs until 14:01" for an airing at 12:31 read as on now, critic film
    // round 64; its end once it is on)
    val airsWords = if (onNow) "On now until ${com.lumera.app.livetv.hhmm(show.stop)}"
        else com.lumera.app.livetv.osStartsInHalf(show.start, now)?.let { "Starts $it" }
            ?: "Airs until ${com.lumera.app.livetv.hhmm(show.stop)}"
    val airsLine = "${channel.name}  \u00B7  ${com.lumera.app.livetv.hhmm(show.start)} \u2013 ${com.lumera.app.livetv.hhmm(show.stop)}"
    androidx.compose.runtime.DisposableEffect(airsWords, airsLine) {
        osOnTvAirs.value = airsWords
        osOnTvLine.value = airsLine
        onDispose {
            if (osOnTvAirs.value == airsWords) osOnTvAirs.value = null
            if (osOnTvLine.value == airsLine) osOnTvLine.value = null
            osOnTvMenu.value = false
        }
    }
    // (the page opened from this airing in Live TV: the focus here, not on Play, so the hint
    // offers the airing the viewer came from, critic film round 53)
    val onTvFocus = remember { FocusRequester() }
    LaunchedEffect(channel.id, show.start) {
        val from = com.lumera.app.livetv.OsTitleEntry.fromLive ?: return@LaunchedEffect
        if (from != com.lumera.app.livetv.osTitleKey(title) && from != com.lumera.app.livetv.osTitleKey(show.title)) return@LaunchedEffect
        com.lumera.app.livetv.OsTitleEntry.fromLive = null
        // (after the page's own first focus on Play, which comes as its content is ready)
        kotlinx.coroutines.delay(350)
        if (runCatching { onTvFocus.requestFocus() }.isSuccess) android.util.Log.i("NeonFilm", "on tv: first focus, from Live TV")
    }
    // (no hint under the open menu: it stood there still, critic film round 49; the button's own
    // words again once it closes, the focus back on it)
    var menuOpened by remember { mutableStateOf(false) }
    LaunchedEffect(menu) {
        if (menu) { menuOpened = true; osHoldWho.value = ""; osOnTvMenu.value = true }
        else if (menuOpened) { osHoldWho.value = holdWords; osOnTvMenu.value = false }
    }
    // (set or cancelled from the menu, the hint under the row follows the button's new state)
    LaunchedEffect(holdWords) {
        if (!menu && osHoldWho.value in OS_ON_TV_HOLDS && osHoldWho.value != holdWords) osHoldWho.value = holdWords
    }
    if (menu) com.lumera.app.livetv.ChoiceDialog(
        title = show.title,
        // (the airing said once, in the head, as the guide's menu says it; the rows the bare
        // actions)
        // (the time first, the channel after it, as the button and Coming up say it, critic film
        // round 39)
        // (and how long until it, as every menu's airing line ends, critic film round 52)
        subtitle = "${if (onNow) "On now, until ${com.lumera.app.livetv.hhmm(show.stop)}" else "$whenWords \u2013 ${com.lumera.app.livetv.hhmm(show.stop)}"}  \u00B7  ${channel.name}" +
            (if (onNow) "" else com.lumera.app.livetv.osStartsInHalf(show.start, System.currentTimeMillis())?.let { "  \u00B7  $it" } ?: ""),
        // (the channel's tile, its letters with no logo, as every Live TV menu's head has it:
        // none here and in the other Record/Remind menu, critic film round 55)
        logo = channel.logo,
        logoName = channel.name,
        choices = buildList<Pair<String, () -> Unit>> {
            if (recSet) add((if (recording) "Stop recording" else "Cancel recording") to {
                com.lumera.app.livetv.LiveRecordings.cancel(recId)
                android.util.Log.i("NeonFilm", "on tv: no longer recording ${show.title}")
            }) else add((if (onNow) "Record the rest" else "Record") to {
                val ok = com.lumera.app.livetv.LiveRecordings.record(context, channel, show)
                android.util.Log.i("NeonFilm", "on tv: ${if (ok) "recording" else "could not record"} ${show.title} on ${channel.name}")
            })
            if (!onNow) add((if (reminded) "Cancel reminder" else "Remind me") to {
                reminded = com.lumera.app.livetv.LiveReminders.toggle(
                    com.lumera.app.livetv.LiveReminders.Reminder(channel.id, channel.name, show.title, show.start)
                )
            })
        },
        onDismiss = { menu = false }
    )
    ExpandableIconButton(
        label = if (recSet) recWords else if (reminded && !onNow) set else offer,
        // (set to record: the red dot the menu showed, and a pill fitted to its own words, not
        // the TV mark at the width of the offer it no longer makes, critic film round 36)
        // (the guide's own red marks: a dot while it records, a ring when set, a dot in a ring
        // for every time: a dot for "Will record" said "recording" in the guide's words, critic
        // film round 36)
        icon = if (!recSet) Icons.Rounded.LiveTv
            else if (recording) Icons.Rounded.FiberManualRecord
            else if (com.lumera.app.livetv.LiveRecordings.follows(channel.id, show.title)) Icons.Rounded.RadioButtonChecked
            else Icons.Rounded.RadioButtonUnchecked,
        iconTint = if (recSet) com.lumera.app.livetv.OsRecRed else null,
        // (its words at rest too: a bare TV mark said nothing of the airing until the focus came
        // to it, critic film round 36)
        alwaysLabel = com.lumera.app.os.NeonOs.active,
        alsoFits = if (recSet) recWords else (if (onNow) listOf(offer) else listOf(offer, set)).maxBy { it.length },
        modifier = Modifier.focusRequester(onTvFocus),
        holdHint = holdWords,
        onHold = {
            android.util.Log.i("NeonFilm", "on tv: menu for ${show.title}")
            menu = true
        },
        onClick = {
            if (onNow) {
                android.util.Log.i("NeonFilm", "on tv: tune ${channel.name}")
                com.lumera.app.livetv.LiveTv.want(channel.id)
            } else {
                reminded = com.lumera.app.livetv.LiveReminders.toggle(
                    com.lumera.app.livetv.LiveReminders.Reminder(channel.id, channel.name, show.title, show.start)
                )
            }
        }
    )
}

@Composable
internal fun ExpandableIconButton(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isActive: Boolean = false,
    /** Holding OK for a second: the button fills up as it is held, then this instead of [onClick]. */
    onHold: (() -> Unit)? = null,
    /** The page's main button keeps its words when not in focus (Neon Tokyo OS: Play / Resume). */
    alwaysLabel: Boolean = false,
    /** A button held to one width either way sets its icon and words in the middle of it. */
    centred: Boolean = false,
    /** The other words the button can say, so it is as wide for both and never jumps. */
    alsoFits: String? = null,
    /** The row's first: grows to the right only, its rim on the page's text line (critic film round 35). */
    pinLeft: Boolean = false,
    /** An icon in a colour of its own (the record dot's red), whatever the button's state. */
    iconTint: Color? = null,
    /** OS: the hint's words for its hold, when not the sources ("Hold to record or remind"). */
    holdHint: String? = null
) {
    val interactionSource = remember { MutableInteractionSource() }
    val holdScope = rememberCoroutineScope()
    val holdFill = remember { Animatable(0f) }
    var holdJob by remember { mutableStateOf<Job?>(null) }
    var holdDone by remember { mutableStateOf(false) }
    // The fill that shows a hold shows on a white glass button too
    val holdTint = if (isGlass) Glass.OnFocused else Color.White
    // (OS: the hold shown on the "Hold for all N sources" mark too)
    if (onHold != null && com.lumera.app.os.NeonOs.active) LaunchedEffect(holdFill) {
        androidx.compose.runtime.snapshotFlow { holdFill.value }.collect { osHoldShown.floatValue = it }
    }
    val holdModifier = if (onHold == null) Modifier else Modifier
        .onPreviewKeyEvent { event ->
            if (event.key != Key.DirectionCenter && event.key != Key.Enter && event.key != Key.NumPadEnter) return@onPreviewKeyEvent false
            when (event.type) {
                KeyEventType.KeyDown -> {
                    if (event.nativeKeyEvent.repeatCount == 0) {
                        holdDone = false
                        holdJob?.cancel()
                        holdJob = holdScope.launch {
                            // The fill is only to look at; the second is timed on its own, so the
                            // hold lasts a second even where the TV's animations are switched off
                            val fill = launch { holdFill.animateTo(1f, tween(HOLD_MS, easing = LinearEasing)) }
                            delay(HOLD_MS.toLong())
                            fill.cancel()
                            holdDone = true
                            holdFill.snapTo(0f)
                            onHold()
                        }
                    }
                    true
                }
                KeyEventType.KeyUp -> {
                    holdJob?.cancel()
                    holdJob = null
                    holdScope.launch { holdFill.snapTo(0f) }
                    if (!holdDone) onClick()
                    holdDone = false
                    true
                }
                else -> false
            }
        }
        .drawBehind {
            val f = holdFill.value
            if (f > 0f) drawRect(holdTint.copy(alpha = 0.16f), size = Size(size.width * f, size.height))
        }
    val isFocused by interactionSource.collectIsFocusedAsState()
    // (the hint changes with what the hold does, also under the focus: "Tell me when it's here")
    if (com.lumera.app.os.NeonOs.active && onHold != null) LaunchedEffect(holdHint) { if (isFocused) osHoldWho.value = holdHint ?: OS_HOLD_SOURCES }
    val accentColor = MaterialTheme.colorScheme.primary
    val neonMotion = com.lumera.app.ui.motion.NeonMotion.enabled
    // On glass a button is frosted at rest and turns white in focus, its writing dark, in
    // sentence case: the Apple TV's buttons
    val glass = isGlass
    val shownLabel = if (glass) label else label.uppercase()

    val showText = isFocused || alwaysLabel

    // Estimate expanded width: icon(18) + padding(12+12) + gap(8) + text
    // ~8dp per uppercase character, minimum 110dp to fit short labels like RESUME/WATCHED
    // (Neon Tokyo OS: up to 300 dp, as wide as the longer of its two sayings: "Reminder set ·
    // Tomorrow" was cut to "Tomorr…" at 220, critic film round 32)
    val longest = maxOf(shownLabel.length, alsoFits?.length ?: 0)
    // (Neon Tokyo OS: the longer saying measured, not guessed at 9 dp a letter: "Reminder set ·
    // Tomorrow" stood in a pill 2.5 times Play's with 60 px of fill each side, critic film round 33)
    val labelStyle = if (glass) MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
        else MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold)
    val measurer = androidx.compose.ui.text.rememberTextMeasurer()
    val pillDensity = androidx.compose.ui.platform.LocalDensity.current
    val measuredText = remember(shownLabel, alsoFits, labelStyle, glass) {
        if (!com.lumera.app.os.NeonOs.active) null
        else listOfNotNull(shownLabel, alsoFits?.let { if (glass) it else it.uppercase() })
            .maxOf { measurer.measure(it, labelStyle, softWrap = false, maxLines = 1).size.width }
            .let { with(pillDensity) { it.toDp() } }
    }
    // (380 dp: "Will record · Tonight 23:58 · Cinema Blue" was cut to "Cine…" at 300 with 218 dp
    // free beside the round buttons, critic film round 41)
    val expandedWidth = if (measuredText != null) (measuredText + 42.dp + 8.dp + 6.dp).coerceIn(110.dp, 380.dp)
        else (42 + 8 + (longest * (if (glass) 9 else 8))).coerceIn(110, 220).dp

    // Bubble width: icon-only → icon + label
    val bubbleWidth = animateDpAsState(
        targetValue = if (showText) expandedWidth else 42.dp,
        // (a label that changes has its width at once: "Look again" came in Play's width as "Look a…",
        // critic film round 71)
        animationSpec = if (alwaysLabel && com.lumera.app.os.NeonOs.active) androidx.compose.animation.core.snap() else spring(stiffness = Spring.StiffnessMedium),
        label = "bubbleWidth"
    )

    // Text fade + slide
    val textAlpha by animateFloatAsState(
        targetValue = if (showText) 1f else 0f,
        animationSpec = tween(200),
        label = "textAlpha"
    )
    val textOffset by animateDpAsState(
        targetValue = if (showText) 0.dp else (-8).dp,
        animationSpec = spring(stiffness = Spring.StiffnessMedium),
        label = "textOffset"
    )

    // Icon and border colors
    val iconColor by animateColorAsState(
        targetValue = when {
            glass && isFocused -> Glass.OnFocused
            glass -> Color.White.copy(alpha = if (isActive) 1f else 0.85f)
            isFocused -> accentColor
            isActive -> accentColor
            else -> Color.White.copy(alpha = 0.7f)
        },
        animationSpec = tween(200),
        label = "iconColor"
    )
    val borderColor by animateColorAsState(
        targetValue = when {
            glass -> if (isFocused) Color.Transparent else Glass.Hairline
            isFocused -> accentColor
            isActive -> accentColor.copy(alpha = 0.5f)
            else -> Color.White.copy(alpha = 0.15f)
        },
        animationSpec = tween(200),
        label = "borderColor"
    )
    // (its words turn with the plate under them, on one clock: dark at once on a plate still grey,
    // Play read as switched off for the first 0.2 s, whole-OS critic round 62)
    val wordColor by animateColorAsState(if (isFocused) Glass.OnFocused else Color.White, tween(200), label = "wordColor")
    val bgColor by animateColorAsState(
        targetValue = when {
            glass && isFocused -> Glass.PaneFocused
            glass -> if (isActive) Color.White.copy(alpha = 0.24f)
                else if (alwaysLabel && com.lumera.app.os.NeonOs.active) Color.White.copy(alpha = 0.16f) else Glass.Pane
            isFocused -> accentColor.copy(alpha = 0.15f)
            isActive -> accentColor.copy(alpha = 0.08f)
            else -> Color.White.copy(alpha = 0.07f)
        },
        animationSpec = tween(200),
        label = "bgColor"
    )

    val scale by animateFloatAsState(
        targetValue = if (isFocused) (if (glass) Glass.LIFT_SMALL else 1.05f) else 1f,
        animationSpec = if (glass) Glass.Motion else spring<Float>(),
        label = "btnScale"
    )

    Row(
        // (one that is held takes OK itself, so the give under the thumb is asked for here)
        modifier = modifier
            .then(if (onHold != null) Modifier.osPress() else Modifier)
            // (Neon Tokyo OS: which button the hold hint under the row speaks for, critic film
            // round 48)
            .onFocusChanged {
                if (!com.lumera.app.os.NeonOs.active) return@onFocusChanged
                val mine = if (onHold == null) "" else holdHint ?: OS_HOLD_SOURCES
                if (it.isFocused) osHoldWho.value = mine
                else if (!it.hasFocus && mine.isNotEmpty() && osHoldWho.value == mine) osHoldWho.value = ""
            }
            // (Neon Tokyo OS: the room the lift takes, kept in the row, so the buttons beside it
            // step aside by as much and every gap stays its 14 dp: the lift ate the gap, Play
            // stood 5 px from the trailer button and the Remind pill over its rim, critic film
            // round 36; read at layout, so only the row moves, nothing recomposes)
            .then(if (!com.lumera.app.os.NeonOs.active) Modifier else Modifier.layout { m, c ->
                val p = m.measure(c)
                val extra = (p.width * (scale - 1f)).coerceAtLeast(0f).roundToInt()
                val before = if (pinLeft) 0 else extra / 2
                layout(p.width + extra, p.height) { p.place(before, 0) }
            })
            .animatedWidth(bubbleWidth)
            .height(42.dp)
            // Read while drawing, so the button grows without recomposing on every frame
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                if (pinLeft) transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0.5f)
                if (glass) {
                    shadowElevation = 10.dp.toPx() * ((scale - 1f) / (Glass.LIFT_SMALL - 1f)).coerceIn(0f, 1f)
                    shape = RoundedCornerShape(21.dp)
                }
                // Neon Tokyo OS: the button in focus floats on a glow of the theme's neon
                if (neonMotion) {
                    val k = ((scale - 1f) / ((if (glass) Glass.LIFT_SMALL else 1.05f) - 1f)).coerceIn(0f, 1f)
                    shadowElevation = 16.dp.toPx() * k
                    shape = RoundedCornerShape(21.dp)
                    ambientShadowColor = accentColor
                    spotShadowColor = accentColor
                }
            }
            .clip(RoundedCornerShape(21.dp))
            .background(bgColor)
            .glint(isFocused)
            .then(holdModifier)
            .border(
                width = if (isFocused && !glass) 2.dp else 1.dp,
                color = borderColor,
                shape = RoundedCornerShape(21.dp)
            )
            .clickable(interactionSource = interactionSource, indication = null) { onClick() }
            .focusable(interactionSource = interactionSource)
            .padding(start = 12.dp, end = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        // (OS: a short word in the least width a pill has, "Play", in the middle of it: 24 px before
        // it and 61 after, critic film round 65)
        horizontalArrangement = if (centred || (alwaysLabel && com.lumera.app.os.NeonOs.active)) Arrangement.Center else Arrangement.Start
    ) {
        Icon(
            icon,
            contentDescription = label,
            tint = iconTint ?: iconColor,
            modifier = Modifier.size(if (iconTint != null) 14.dp else 18.dp)
        )

        if (showText) {
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = shownLabel,
                // (out of focus white on its glass, as its mark: Play's word in the dark focus ink
                // on grey glass read as a button switched off, critic film round 14)
                color = if (glass) wordColor else accentColor,
                style = if (glass) MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                else MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.graphicsLayer {
                    alpha = textAlpha
                    translationX = textOffset.toPx()
                }
            )
        }
    }
}

@Composable
private fun DialogButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isDestructive: Boolean = false
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    val scale by animateFloatAsState(if (isFocused) 1.05f else 1f, label = "dlgBtnScale")
    val activeColor = if (isDestructive) Color.Red else MaterialTheme.colorScheme.primary

    Box(
        modifier = modifier
            .height(50.dp)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(RoundedCornerShape(8.dp))
            .background(Color.White.copy(0.08f))
            .border(
                1.dp,
                if (isFocused) activeColor else if (isDestructive) activeColor.copy(0.75f) else Color.White.copy(0.2f),
                RoundedCornerShape(8.dp)
            )
            .clickable(interactionSource = interactionSource, indication = null) { onClick() }
            .focusable(interactionSource = interactionSource),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text.uppercase(),
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
            color = when {
                isFocused -> activeColor
                isDestructive -> activeColor.copy(0.95f)
                else -> Color.White
            }
        )
    }
}

@Composable
internal fun MetaDot(@Suppress("UNUSED_PARAMETER") textColor: Color) {
    NeonMetaDot(MaterialTheme.colorScheme.primary.copy(alpha = 0.85f))
}

@Composable
private fun ImdbBadge() {
    Image(
        painter = painterResource(id = R.drawable.imdb_logo),
        contentDescription = "IMDb",
        modifier = Modifier.height(20.dp)
    )
}

// ── TMDB Section Components ──

@Composable
private fun SectionHeader(title: String, textColor: Color, modifier: Modifier = Modifier) {
    Text(
        text = title,
        style = NeonType.rowTitle().themed(),
        color = textColor.copy(alpha = 0.9f),
        modifier = modifier
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CastRow(
    leadingCrew: List<TmdbCastInfo>,
    cast: List<TmdbCastInfo>,
    accentColor: Color,
    textColor: Color,
    onPersonClick: (personId: Int, personName: String, rowIndex: Int) -> Unit = { _, _, _ -> },
    restoreIndex: Int = -1,
    restoreFocusRequester: FocusRequester? = null
) {
    val rowState = rememberLazyListState()
    val repeatGate = remember { DpadRepeatGate(horizontalRepeatIntervalMs = 150L) }
    val density = LocalDensity.current
    // (Neon Tokyo OS: the first photo, 22 dp into its 116 dp cell, stands on the 48 dp keyline
    // with the heading over it: at 48 the cells put it at 70, critic round 3)
    val startPad = if (com.lumera.app.os.NeonOs.active) 26.dp else 48.dp
    val paddingPx = remember(density, startPad) { with(density) { startPad.toPx() } }
    val screenWidth = LocalConfiguration.current.screenWidthDp.dp
    val endPadding = (screenWidth - startPad - 96.dp).coerceAtLeast(120.dp)

    val pivotSpec = remember(paddingPx) {
        FocusPivotSpec(
            customOffset = paddingPx,
            stiffnessProvider = { com.lumera.app.ui.motion.Glide.stiffness() }
        )
    }

    // OS: a second line kept for every name only when a name in the row needs one (round 3 kept
    // it always, and a row of short names stood over a hole, critic film round 4); a long name
    // laid out later turns it on for the row
    var namesWrap by remember(leadingCrew, cast) {
        // (round 7: from 16 letters, "Timothée Chalamet" put the whole row on two lines though
        // he fits on one at 11 sp; a name laid out too wide still turns it on)
        mutableStateOf((leadingCrew + cast.take(20)).any { it.name.length > 19 })
    }
    CompositionLocalProvider(LocalBringIntoViewSpec provides pivotSpec) {
        LazyRow(
            state = rowState,
            // OS: people scrolled past the keyline melt away before the screen's edge, as every
            // row of the page does (critic round 3: "Kondo" cut hard at the edge)
            modifier = Modifier.osLeadingFade(clearUntil = 30.dp, opaqueAt = 40.dp, tail = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(0.dp),
            contentPadding = PaddingValues(start = startPad, end = endPadding)
        ) {
            val hasDivider = leadingCrew.isNotEmpty() && cast.isNotEmpty()
            val castOffset = leadingCrew.size + if (hasDivider) 1 else 0

            // Leading crew (directors, writers)
            itemsIndexed(leadingCrew, key = { i, it -> "crew_${it.tmdbId ?: i}" }) { index, member ->
                Box(modifier = Modifier.onPreviewKeyEvent {
                    if (repeatGate.shouldConsume(it)) return@onPreviewKeyEvent true
                    if (it.type == KeyEventType.KeyDown && it.key == Key.DirectionLeft && index == 0) true else false
                }) {
                    CastCard(
                        member, accentColor, textColor,
                        modifier = (if (restoreFocusRequester != null && index == restoreIndex) Modifier.focusRequester(restoreFocusRequester) else Modifier).osAhead { this.person(member.tmdbId) },
                        twoLines = namesWrap, onWraps = { namesWrap = true },
                        pinLeft = index == 0, lastOfKind = index == leadingCrew.lastIndex && hasDivider
                    ) {
                        member.tmdbId?.let { id -> onPersonClick(id, member.name, index) }
                    }
                }
            }

            // Vertical divider between crew and cast
            if (hasDivider) {
                item(key = "cast_divider") {
                    Box(
                        modifier = Modifier.height(110.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .width(1.dp)
                                .height(72.dp)
                                .background(Color.White.copy(alpha = 0.3f))
                        )
                    }
                }
            }

            // Regular cast
            itemsIndexed(cast.take(20), key = { i, it -> "cast_${it.tmdbId ?: i}" }) { index, member ->
                val isFirstOverall = leadingCrew.isEmpty() && index == 0
                val flatIndex = castOffset + index
                Box(modifier = Modifier.onPreviewKeyEvent {
                    if (repeatGate.shouldConsume(it)) return@onPreviewKeyEvent true
                    if (it.type == KeyEventType.KeyDown && it.key == Key.DirectionLeft && isFirstOverall) true else false
                }) {
                    CastCard(
                        member, accentColor, textColor,
                        modifier = (if (restoreFocusRequester != null && flatIndex == restoreIndex) Modifier.focusRequester(restoreFocusRequester) else Modifier).osAhead { this.person(member.tmdbId) },
                        twoLines = namesWrap, onWraps = { namesWrap = true },
                        pinLeft = isFirstOverall
                    ) {
                        member.tmdbId?.let { id -> onPersonClick(id, member.name, flatIndex) }
                    }
                }
            }
        }
    }
}


/** Neon Tokyo OS: where the face is in a portrait of 2 by 3, for the circles it is cropped to. */
internal val OS_FACE: Alignment = androidx.compose.ui.BiasAlignment(0f, -0.45f)

@Composable
private fun CastCard(
    member: TmdbCastInfo,
    accentColor: Color,
    textColor: Color,
    modifier: Modifier = Modifier,
    twoLines: Boolean = true,
    onWraps: () -> Unit = {},
    /** The row's first: its photo grows to the right only, its rim on the head's line. */
    pinLeft: Boolean = false,
    /** The last before the line that parts the crew from the cast: its name keeps clear of it. */
    lastOfKind: Boolean = false,
    onClick: () -> Unit = {}
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    val scale by animateFloatAsState(if (isFocused) 1.08f else 1f, label = "castScale")

    // Wider focusable area (96dp) with 80dp visual content centered within.
    // The extra width replaces LazyRow spacing and shifts focus centers so
    // Compose's geometric search picks the correct item when navigating
    // between rows with different card widths (cast 80dp vs trailer 190dp).
    Box(
        modifier = modifier
            // (Neon Tokyo OS: room for a name on two lines: "Timothée Chal…" cut at twelve
            // letters, critic round 2)
            // (OS: 16 dp between one name and the next: at 4 "Denis Villeneuve Timothée Chalamet"
            // read as one, critic film round 15)
            .width(if (com.lumera.app.os.NeonOs.active) 116.dp else 96.dp)
            .height(if (com.lumera.app.os.NeonOs.active) (if (twoLines) 134.dp else 119.dp) else 110.dp)
            // (OS: only the photo grows, from its foot, so the name and role in focus keep the
            // row's line: grown whole from its middle the name dropped 4 px, critic film round 19)
            .then(if (com.lumera.app.os.NeonOs.active) Modifier else Modifier.graphicsLayer { scaleX = scale; scaleY = scale })
            .clickable(interactionSource = interactionSource, indication = null) { onClick() }
            .focusable(interactionSource = interactionSource),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.width(if (com.lumera.app.os.NeonOs.active) 100.dp else 80.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .then(
                        if (com.lumera.app.os.NeonOs.active) Modifier.graphicsLayer {
                            val grown = 1f + (scale - 1f) * 1.5f
                            scaleX = grown; scaleY = grown
                            // (the first from its left, on the head's line: from its middle it
                            // stood 6 px past it, critic film round 35)
                            transformOrigin = androidx.compose.ui.graphics.TransformOrigin(if (pinLeft) 0f else 0.5f, 1f)
                        }
                            // (the rim and glow of everything in focus, round as the photo is:
                            // a bare ring here beside lit posters, critic film round 70)
                            .osNeonRim(36.dp, thick = 2.dp) { ((scale - 1f) / 0.08f).coerceIn(0f, 1f) }
                        else Modifier
                    )
                    .clip(CircleShape)
                    .background(Color.White.copy(0.08f))
                    .border(
                        width = if (isFocused && !com.lumera.app.os.NeonOs.active) 2.dp else 0.dp,
                        color = if (isFocused && !com.lumera.app.os.NeonOs.active) accentColor else Color.Transparent,
                        shape = CircleShape
                    )
            ) {
                // (OS: their initials on the disc until a photo comes, or with none: empty grey
                // circles read as a page still loading, critic film round 12)
                if (com.lumera.app.os.NeonOs.active) Text(
                    member.name.split(' ').filter { it.isNotBlank() }.let { w -> listOfNotNull(w.firstOrNull(), w.drop(1).lastOrNull()) }
                        .joinToString("") { it.take(1).uppercase() },
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold, letterSpacing = 0.5.sp),
                    color = Color.White.copy(alpha = 0.55f),
                    modifier = Modifier.align(Alignment.Center)
                )
                if (member.photo != null) {
                    AsyncImage(
                        model = member.photo,
                        contentDescription = member.name,
                        contentScale = ContentScale.Crop,
                        // (OS: the face in the middle of its circle: a portrait's own middle is its
                        // chin and collar, critic film round 73)
                        alignment = if (com.lumera.app.os.NeonOs.active) OS_FACE else Alignment.Center,
                        modifier = Modifier.fillMaxSize().clip(CircleShape)
                    )
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
            // (OS: a name a little too long steps down to 10.5 sp on one line before the row goes
            // to two lines for it, as search's names do, critic film round 6: "Timothée Chalamet"
            // put every role 39 px under the names)
            var nameSize by remember(member.name) { androidx.compose.runtime.mutableFloatStateOf(12f) }
            // (OS, the row's first: its name and part start under the photo's left rim, on the
            // page's text line with it; centred, "Denis Villeneuve" began 10 px left of the line
            // the photo stands on, critic film round 36)
            // (and so does every name of the row, as every caption of the page does: the first at
            // the left and the second centred read as two rows, critic film round 73; a name may run on
            // under the gap to the next photo's line)
            val onLine = com.lumera.app.os.NeonOs.active
            val lineAlign = if (onLine) androidx.compose.ui.text.style.TextAlign.Start else androidx.compose.ui.text.style.TextAlign.Center
            val lineModifier = if (onLine) Modifier.wrapContentWidth(Alignment.Start, unbounded = true).padding(start = 14.dp).width(if (lastOfKind) 90.dp else 104.dp) else Modifier
            Text(
                text = member.name,
                modifier = lineModifier,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = if (com.lumera.app.os.NeonOs.active) nameSize.sp else 11.sp,
                    lineHeight = 15.sp,
                    // (OS: no tracking, the small label's .5 sp cost a long name its last letter)
                    letterSpacing = if (com.lumera.app.os.NeonOs.active) 0.sp else MaterialTheme.typography.labelSmall.letterSpacing,
                    textAlign = lineAlign
                ),
                color = if (isFocused) Color.White else textColor.copy(alpha = 0.85f),
                maxLines = if (com.lumera.app.os.NeonOs.active && twoLines) 2 else 1,
                // (OS: two lines kept for every name when one of the row's needs them, so the roles
                // stand on one line across the row: under "Timothée / Chalamet" his role sat 20 px
                // under the rest, round 3)
                minLines = if (com.lumera.app.os.NeonOs.active && twoLines) 2 else 1,
                overflow = TextOverflow.Ellipsis,
                onTextLayout = { r ->
                    if (com.lumera.app.os.NeonOs.active && !twoLines && (r.lineCount > 1 || r.hasVisualOverflow)) {
                        if (nameSize > 10.5f) nameSize -= 0.5f else onWraps()
                    }
                }
            )
            member.character?.let {
                Text(
                    // (OS: a part played under two names, "Ochiba No Kata / Lady Ochiba", by its
                    // first: cut after the slash it read "Ochiba No Kata / …", critic film round 19)
                    text = if (com.lumera.app.os.NeonOs.active) it.substringBefore(" / ").trim().ifEmpty { it } else it,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = if (com.lumera.app.os.NeonOs.active) 11.sp else 10.sp, textAlign = lineAlign),
                    color = textColor.copy(alpha = 0.5f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = lineModifier
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun StudioRow(
    studios: List<TmdbCompanyInfo>,
    textColor: Color,
    accentColor: Color,
    onStudioClick: (tmdbId: Int, name: String) -> Unit = { _, _ -> },
    restoreIndex: Int = -1,
    restoreFocusRequester: FocusRequester? = null,
    /** Whether each is a studio or a network at TMDB, and what the page is of, for its page read ahead. */
    kindOf: (TmdbCompanyInfo) -> String = { "company" },
    from: String = "movie"
) {
    val rowState = rememberLazyListState()
    val repeatGate = remember { DpadRepeatGate(horizontalRepeatIntervalMs = 150L) }
    val density = LocalDensity.current
    val startPad = 48.dp
    val paddingPx = remember(density) { with(density) { startPad.toPx() } }
    val screenWidth = LocalConfiguration.current.screenWidthDp.dp
    val endPadding = (screenWidth - startPad - 140.dp).coerceAtLeast(120.dp)
    // (OS: a logo that would not read in white leaves the row, which is logos only; Information
    // names the company: "Michael De Luca" in words beside the FX and hulu marks read as a person,
    // critic film round 53)
    val osLogosOnly = com.lumera.app.os.NeonOs.active
    val unread = remember(studios) { androidx.compose.runtime.mutableStateListOf<String>() }
    val shown = if (osLogosOnly) studios.filter { it.name !in unread } else studios
    val restoreStudio = studios.getOrNull(restoreIndex)

    val pivotSpec = remember(paddingPx) {
        FocusPivotSpec(
            customOffset = paddingPx,
            stiffnessProvider = { com.lumera.app.ui.motion.Glide.stiffness() }
        )
    }

    CompositionLocalProvider(LocalBringIntoViewSpec provides pivotSpec) {
        LazyRow(
            state = rowState,
            modifier = Modifier.osLeadingFade(clearUntil = 37.dp, opaqueAt = 44.dp, tail = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(start = startPad, end = endPadding)
        ) {
            itemsIndexed(shown, key = { _, it -> "${it.tmdbId}:${it.name}" }) { index, studio ->
                Box(modifier = Modifier.onPreviewKeyEvent {
                    if (repeatGate.shouldConsume(it)) return@onPreviewKeyEvent true
                    if (it.type == KeyEventType.KeyDown && it.key == Key.DirectionLeft && index == 0) true else false
                }) {
                    StudioChip(
                        studio, textColor, accentColor,
                        modifier = (if (restoreFocusRequester != null && studio == restoreStudio) Modifier.focusRequester(restoreFocusRequester) else Modifier).osAhead { this.studio(studio.tmdbId, kindOf(studio), from) },
                        onUnread = if (osLogosOnly) ({ if (studio.name !in unread) unread.add(studio.name) }) else null
                    ) {
                        studio.tmdbId?.let { id -> onStudioClick(id, studio.name) }
                    }
                }
            }
        }
    }
}

@Composable
private fun StudioChip(studio: TmdbCompanyInfo, textColor: Color, accentColor: Color, modifier: Modifier = Modifier, onUnread: (() -> Unit)? = null, onClick: () -> Unit = {}) {
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    val scale by animateFloatAsState(if (isFocused) 1.05f else 1f, label = "studioScale")
    val osGlass = com.lumera.app.os.NeonOs.active
    // (OS: a logo that would not read in white on the tile, too thin or with no clear ground,
    // gives way to the company's name in words, critic film rounds 14 and 15)
    var logoUnread by remember(studio.logo) { mutableStateOf(false) }
    // (a name in words needs 184 dp, so "Michael De Luca Productions" stands whole on its two
    // lines: at 140 dp it read "Luca Producti…"; in the OS every tile has that width)

    Box(
        modifier = modifier
            // (OS: one width for every tile, logo or words, so the row reads as one even line:
            // 184 beside 140 read as two kinds, critic film round 21)
            .width(if (osGlass) 184.dp else 140.dp)
            .height(56.dp)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(RoundedCornerShape(12.dp))
            // Neon Tokyo OS: glass with the logo in white, not a white card brighter than Play
            // (critic round 2)
            // (opaque, so the page's picture never shows round a thin logo, critic film round 9)
            .background(if (osGlass) (if (isFocused) Color(0xFF2B3446) else Color(0xFF151D2C)) else Color.White)
            .border(
                width = if (isFocused) 2.dp else 0.dp,
                color = if (isFocused) (if (osGlass) com.lumera.app.ui.motion.OsLookLight.ring else accentColor) else Color.Transparent,
                shape = RoundedCornerShape(12.dp)
            )
            .clickable(interactionSource = interactionSource, indication = null) { onClick() }
            .focusable(interactionSource = interactionSource),
        contentAlignment = Alignment.Center
    ) {
        val logoContext = LocalContext.current
        if (studio.logo != null && !(osGlass && logoUnread)) {
            AsyncImage(
                model = if (osGlass) remember(studio.logo) {
                    coil.request.ImageRequest.Builder(logoContext).data(studio.logo).allowHardware(false).build()
                } else studio.logo,
                onSuccess = { st ->
                    val bmp = if (!osGlass) null else (st.result.drawable as? android.graphics.drawable.BitmapDrawable)?.bitmap
                    val share = bmp?.let { b -> runCatching { com.lumera.app.os.osLogoAlphas(b) }.getOrNull() }?.let { com.lumera.app.os.osInkShare(it) }
                    val area = if (bmp == null || share == null) Float.MAX_VALUE else com.lumera.app.os.osLogoInkArea(share, bmp.width, bmp.height)
                    if (share != null && !com.lumera.app.os.osLogoReads(share, area)) {
                        android.util.Log.i("NeonStudio", "logo as words: ${studio.name} (ink ${"%.2f".format(java.util.Locale.ROOT, share)}, ${area.toInt()} dp²)")
                        logoUnread = true
                        onUnread?.invoke()
                    }
                },
                contentDescription = studio.name,
                // (OS: every logo fitted in one box, 60 % of the tile wide and 45 % high, so a
                // wordmark like FX no longer fills its tile while a tall one stays tiny beside it,
                // critic film round 7)
                modifier = if (osGlass) Modifier.size(width = 84.dp, height = 25.dp) else Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                contentScale = ContentScale.Fit,
                colorFilter = if (osGlass) androidx.compose.ui.graphics.ColorFilter.tint(Color.White.copy(alpha = if (isFocused) 1f else 0.9f), androidx.compose.ui.graphics.BlendMode.SrcIn) else null
            )
        } else {
            // (OS: a name stands as big as a logo does, 19 sp bold, and steps down a size at a
            // time only until it fits on one line: 15 sp names beside 34 px wordmarks left their
            // tiles half empty, critic film round 25)
            // (18 sp in a medium grey, not a bold white: a bold name tile passed for a logo,
            // "Michael De Luca" beside FX and hulu, critic film round 33)
            var nameSize by remember(studio.name) { mutableStateOf(18f) }
            Text(
                // (OS: without its trade words, so it stands on one line as a logo does, critic
                // film round 24)
                text = if (osGlass) remember(studio.name) { osStudioShort(studio.name) } else studio.name,
                onTextLayout = { layout ->
                    if (osGlass && nameSize > 14f && (layout.lineCount > 1 || layout.hasVisualOverflow)) nameSize -= 1f
                },
                // (OS: a name with no logo as big as a logo stands, not a 12 sp label, round 7)
                // (a long one on two smaller lines, whole: "Michael De Luca Productions")
                // (one size for every name, up to two lines: 13 sp on two lines beside a 17 sp
                // "Gate 34" read as two styles, critic film round 18)
                style = if (osGlass) MaterialTheme.typography.labelMedium.copy(
                    fontSize = nameSize.sp,
                    lineHeight = (nameSize + 3f).sp,
                    // (white semibold, as the white logos beside it: grey "Gate 34" by the FX and
                    // hulu logos read as disabled, critic film round 41)
                    fontWeight = FontWeight.SemiBold, letterSpacing = 0.sp,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                ) else MaterialTheme.typography.labelMedium,
                color = if (osGlass) Color.White.copy(alpha = if (isFocused) 1f else 0.9f) else if (isFocused) accentColor else Color.Black,
                maxLines = if (osGlass) 2 else 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 16.dp)
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class, androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
private fun RecommendationRow(
    items: List<TmdbMetaPreview>,
    accentColor: Color,
    rowKey: String = "",
    onItemClick: (type: String, id: String, rowKey: String, index: Int) -> Unit = { _, _, _, _ -> },
    restoreIndex: Int = -1,
    restoreFocusRequester: FocusRequester? = null,
    selfId: Int? = null
) {
    val rowState = rememberLazyListState()
    val repeatGate = remember { DpadRepeatGate(horizontalRepeatIntervalMs = 150L) }
    val density = LocalDensity.current
    val os = com.lumera.app.os.NeonOs.active
    // (OS: Up or Down into a row not yet moved along lands on its first poster: landing on the one
    // under the focus, the row slid it to its left edge and the first went out of sight, so
    // "More like this" seemed to start with its second title, critic film round 24)
    val firstCard = remember { FocusRequester() }
    // (which poster has the focus: the one line under it says what it is, and "This film" under
    // the title's own poster steps back while another's line is up, so the two never run together)
    var focusedAt by remember { mutableStateOf(-1) }
    val startPad = 48.dp
    val paddingPx = remember(density) { with(density) { startPad.toPx() } }
    val screenWidth = LocalConfiguration.current.screenWidthDp.dp
    val endPadding = (screenWidth - startPad - 120.dp).coerceAtLeast(120.dp)

    val pivotSpec = remember(paddingPx) {
        FocusPivotSpec(
            customOffset = paddingPx,
            stiffnessProvider = { com.lumera.app.ui.motion.Glide.stiffness() }
        )
    }

    CompositionLocalProvider(LocalBringIntoViewSpec provides pivotSpec) {
        LazyRow(
            state = rowState,
            modifier = Modifier
                .then(
                    if (os) Modifier
                        .focusProperties {
                            enter = {
                                if (rowState.firstVisibleItemIndex == 0 && rowState.firstVisibleItemScrollOffset == 0 && items.isNotEmpty()) firstCard
                                else FocusRequester.Default
                            }
                        }
                        .focusGroup()
                    else Modifier
                )
                .osLeadingFade(clearUntil = 38.dp, opaqueAt = 44.dp, tail = 8.dp),
            // (OS: room round the posters for the grown one and its glow, which the row's clip
            // cut and which all but touched the heading; 22 dp apart, and a line under the one in
            // focus says what it is, critic film rounds 14 and 15)
            // (30 dp in the OS, so the poster grown to the right still leaves its neighbour a clear
            // gap: at 22 it came within 10 px of it, critic film round 20)
            horizontalArrangement = Arrangement.spacedBy(if (os) 30.dp else 10.dp),
            contentPadding = PaddingValues(start = startPad, end = endPadding, top = if (os) 16.dp else 0.dp, bottom = if (os) 4.dp else 0.dp)
        ) {
            itemsIndexed(items, key = { _, it -> it.tmdbId }) { index, item ->
                Box(modifier = Modifier.onPreviewKeyEvent {
                    if (repeatGate.shouldConsume(it)) return@onPreviewKeyEvent true
                    if (it.type == KeyEventType.KeyDown && it.key == Key.DirectionLeft && index == 0) true else false
                }) {
                    if (os) {
                        val cardFocused = focusedAt == index
                        Column(Modifier.width(120.dp)) {
                            RecommendationCard(
                                item, accentColor,
                                modifier = (if (restoreFocusRequester != null && index == restoreIndex) Modifier.focusRequester(restoreFocusRequester) else Modifier)
                                    .then(if (index == 0) Modifier.focusRequester(firstCard) else Modifier)
                                    .onFocusChanged { f -> if (f.isFocused) focusedAt = index else if (focusedAt == index) focusedAt = -1 }
                                    .osAhead { this.title(if (item.type == "tv") "series" else item.type, "tmdb:${item.tmdbId}", null, item.name, item.backdrop, item.poster) },
                                onClick = {
                                    val stremioType = if (item.type == "tv") "series" else item.type
                                    onItemClick(stremioType, "tmdb:${item.tmdbId}", rowKey, index)
                                }
                            )
                            val self = selfId != null && item.tmdbId == selfId
                            val shown by animateFloatAsState(if (cardFocused || (self && focusedAt < 0)) 1f else 0f, label = "recCaption")
                            Spacer(Modifier.height(12.dp))
                            // (the name alone on the first line, the year then whose it is on the
                            // grey one, as search, a person's page and the film's end write a
                            // poster's caption: "Arrival · 2016" over the director stood alone in
                            // the OS, critic film round 31)
                            val capYear = item.releaseInfo?.let { r -> Regex("\\d{4}").find(r)?.value }
                            Text(
                                if (self && !cardFocused) "This film" else item.name,
                                color = if (self && !cardFocused) com.lumera.app.os.OsOn.lit else Color.White,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier
                                    .wrapContentWidth(Alignment.Start, unbounded = true)
                                    .graphicsLayer { alpha = shown }
                            )
                            // (whose it is, for the maker's own titles that lead the row, on a line
                            // of its own under its poster: "Arrival · 2016 · Denis Villeneuve" ran
                            // on under Blade Runner 2049, his too, and read as its credit, critic
                            // film round 27; the line kept on every poster of the row, so the row
                            // keeps its height as it scrolls past them)
                            Text(
                                if (self && !cardFocused) "" else listOfNotNull(capYear, item.role?.takeIf { it.isNotBlank() }).joinToString("  ·  "),
                                color = Color.White.copy(alpha = 0.66f),
                                fontSize = 12.sp,
                                lineHeight = 16.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.wrapContentWidth(Alignment.Start, unbounded = true).widthIn(max = 176.dp).graphicsLayer { alpha = shown }
                            )
                        }
                    } else RecommendationCard(
                        item, accentColor,
                        modifier = if (restoreFocusRequester != null && index == restoreIndex) Modifier.focusRequester(restoreFocusRequester) else Modifier,
                        onClick = {
                            val stremioType = if (item.type == "tv") "series" else item.type
                            onItemClick(stremioType, "tmdb:${item.tmdbId}", rowKey, index)
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun RecommendationCard(item: TmdbMetaPreview, accentColor: Color, modifier: Modifier = Modifier, onClick: () -> Unit = {}) {
    val roundCorners = LocalRoundCorners.current
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    val glass = isGlass
    val cardShape = if (!roundCorners) RectangleShape else if (glass) RoundedCornerShape(Glass.CardCorner) else RoundedCornerShape(if (isFocused) 16.dp else 12.dp)
    val scale by animateFloatAsState(if (isFocused) 1.05f else 1f, label = "recScale")

    Box(
        modifier = modifier
            .width(120.dp)
            .height(180.dp)
            // (OS: grown to the right from its own edge, as the page's other rows: grown from its
            // middle its edge stood 7 dp left of the keyline and the row's pivot slid the whole
            // row 7 dp in, so the poster and its caption sat off the heading's line, critic film
            // rounds 17 and 18)
            .then(if (glass) Modifier.glassLift(isFocused, cardShape, pinLeft = com.lumera.app.os.NeonOs.active) else Modifier.graphicsLayer { scaleX = scale; scaleY = scale })
            .clip(cardShape)
            .background(Color.White.copy(0.06f))
            .border(
                width = if (isFocused && !glass) 2.dp else 0.dp,
                color = if (isFocused) accentColor else Color.Transparent,
                shape = cardShape
            )
            .clickable(interactionSource = interactionSource, indication = null) { onClick() }
            .focusable(interactionSource = interactionSource)
    ) {
        if (item.poster != null) {
            AsyncImage(
                model = item.poster,
                contentDescription = item.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().clip(cardShape)
            )
        }
        // Neon Tokyo OS: a title not out at home yet says so on its poster, as Home's Coming soon
        // does: "Dune: Part Three", in cinemas only, stood in the collection and More like this
        // like any other title and led to a page with no Play, critic film round 31
        val notOut = remember(item.releaseDate, item.type) {
            if (com.lumera.app.os.NeonOs.active) com.lumera.app.os.OsComingSoon.rowChip(item.releaseDate, film = item.type == "movie") else null
        }
        if (notOut != null) {
            Box(
                Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .fillMaxHeight(0.22f)
                    .background(androidx.compose.ui.graphics.Brush.verticalGradient(
                        listOf(Color.Black.copy(alpha = 0.7f), Color.Black.copy(alpha = 0.35f), Color.Transparent)
                    ))
            )
            Box(
                Modifier
                    .align(Alignment.TopStart)
                    .padding(5.dp)
                    .background(Color.Black.copy(alpha = 0.62f), RoundedCornerShape(7.dp))
                    .border(1.dp, accentColor.copy(alpha = if (isFocused) 0.95f else 0.6f), RoundedCornerShape(7.dp))
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            ) {
                // (Home's own chip type: in 11 sp of the system's font it stood 40 px tall beside
                // Home's 23 px pills, critic film round 33)
                Text(notOut, color = Color.White, style = androidx.tv.material3.MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, maxLines = 1)
            }
        }
    }
}

internal fun extractPrimaryYear(releaseInfo: String?): String {
    if (releaseInfo.isNullOrBlank()) return "----"
    return Regex("\\d{4}").find(releaseInfo)?.value ?: releaseInfo.take(4)
}

private fun findFirstEpisode(videos: List<MetaVideo>?): MetaVideo? {
    if (videos.isNullOrEmpty()) return null

    val numbered = videos.filter { it.season > 0 && it.episode > 0 }
    val candidates = if (numbered.isNotEmpty()) numbered else videos
    return candidates.minWithOrNull(
        compareBy<MetaVideo>({ if (it.season > 0) it.season else Int.MAX_VALUE })
            .thenBy { if (it.episode > 0) it.episode else Int.MAX_VALUE }
            .thenBy { it.title }
    )
}


private fun resolveEpisodeForPlaybackId(
    seriesId: String,
    videos: List<MetaVideo>?,
    playbackId: String?
): MetaVideo? {
    val targetId = playbackId ?: return null
    val episodeList = videos ?: return null
    // Exact match (new format: seriesId:season:episode)
    episodeList.firstOrNull { episodePlaybackId(seriesId, it) == targetId }?.let { return it }
    // Fallback: match by season/episode numbers (handles old-format entries)
    val parsed = parseSeasonEpisodeFromPlaybackId(targetId) ?: return null
    return episodeList.firstOrNull { it.season == parsed.first && it.episode == parsed.second }
}

internal fun parseSeasonEpisodeFromPlaybackId(playbackId: String?): Pair<Int, Int>? {
    val id = playbackId ?: return null
    val parts = id.split(":")
    if (parts.size < 3) return null
    val season = parts[parts.lastIndex - 1].toIntOrNull() ?: return null
    val episode = parts.last().toIntOrNull() ?: return null
    if (season <= 0 || episode <= 0) return null
    return season to episode
}

private fun playbackIdBelongsToSeries(seriesId: String, playbackId: String): Boolean {
    val parts = playbackId.split(":")
    if (parts.size < 3) return playbackId == seriesId
    val season = parts[parts.lastIndex - 1].toIntOrNull()
    val episode = parts.last().toIntOrNull()
    if (season == null || episode == null) return playbackId == seriesId
    return parts.dropLast(2).joinToString(":") == seriesId
}

private val TORRENT_TRACKERS = listOf(
    // HTTP trackers (TCP — work even when UDP is blocked)
    "http://tracker.opentrackr.org:1337/announce",
    "http://tracker.openbittorrent.com:80/announce",
    "http://tracker1.bt.moack.co.kr:80/announce",
    "http://tracker.gbitt.info:80/announce",
    // UDP trackers (fallback)
    "udp://tracker.opentrackr.org:1337/announce",
    "udp://open.stealth.si:80/announce",
    "udp://tracker.openbittorrent.com:6969/announce",
    "udp://exodus.desync.com:6969/announce"
)

private fun resolvePlayableUrl(stream: com.lumera.app.data.model.stremio.Stream): String? {
    if (!stream.url.isNullOrEmpty()) return stream.url
    if (!stream.infoHash.isNullOrEmpty()) {
        val trackerParams = TORRENT_TRACKERS.joinToString("") {
            "&tr=${java.net.URLEncoder.encode(it, "UTF-8")}"
        }
        return "magnet:?xt=urn:btih:${stream.infoHash}&dn=Video${trackerParams}"
    }
    return null
}

/** How long OK is held on Play to choose the source instead of playing at once. */
private const val HOLD_MS = 1000

/**
 * One quiet line under Play: what it will start and why ("4K · Dolby Vision · Atmos 7.1 ·
 * 18 GB · Instant"), with a hint that holding OK opens the full list. The height is kept while
 * the sources load so the page never jumps when the line fills in.
 */
@Composable
private fun BestSourceLine(
    best: DetailsViewModel.BestSource?,
    finding: Boolean,
    textColor: Color,
    accent: Color,
    /** OS: the add-ons were asked and none had it */
    none: Boolean = false,
    /** OS: they were asked once more, by "Look again" */
    still: Boolean = false,
    /** OS: nobody had it last time: the line asks, and promises nothing for Play */
    noneLast: Boolean = false,
    /** OS: the box is to say when one has it */
    told: Boolean = false,
    /** OS: what the best source most likely is, from the last visit or the last title of its kind */
    likely: List<String> = emptyList(),
    /** OS: the On TV button has the focus: its channel and times, in place of Play's source */
    airing: String? = null,
    /** OS: where Resume picks up stands before it: no add-on's name then, six facts were too many for one line (whole-OS round 66) */
    short: Boolean = false
) {
    val shade = Shadow(Color.Black.copy(alpha = 0.6f), blurRadius = 8f)
    if (airing != null) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.height(26.dp).widthIn(max = 760.dp)) {
            Box(Modifier.size(7.dp).background(accent, CircleShape))
            Spacer(Modifier.width(10.dp))
            Text(
                airing,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold, letterSpacing = 0.4.sp, shadow = shade),
                color = textColor.copy(alpha = 0.95f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
            if (osHoldWho.value.isNotEmpty()) OsHoldWords(osHoldWho.value, textColor, shade)
        }
        return
    }
    val visible = best != null || finding || none
    val alpha by animateFloatAsState(if (visible) 1f else 0f, tween(360), label = "bestSourceAlpha")
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .height(26.dp)
            .widthIn(max = 760.dp)
            .graphicsLayer { this.alpha = alpha }
    ) {
        if (best == null) {
            // (OS: what it most likely will be, quiet, in the places the found source's own words
            // take: the line is read before the add-ons have answered, and lights up as they do)
            if (finding && com.lumera.app.os.NeonOs.active && likely.isNotEmpty()) {
                BreathingDot(accent)
                Spacer(Modifier.width(10.dp))
                Text(
                    text = "Best source",
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold, letterSpacing = 0.4.sp, shadow = shade),
                    color = textColor.copy(alpha = 0.5f),
                    maxLines = 1
                )
                Spacer(Modifier.width(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    likely.filterNot { osSourceChipOnly(it) }.take(4).forEach { OsSourceChip(it, textColor.copy(alpha = 0.42f), Color.White.copy(alpha = 0.14f)) }
                }
            } else if (finding) {
                BreathingDot(accent)
                Spacer(Modifier.width(10.dp))
                Text(
                    text = if (noneLast) "Asking your add-ons again\u2026" else "Finding the best source…",
                    style = MaterialTheme.typography.bodyMedium.copy(shadow = shade),
                    color = textColor.copy(alpha = 0.6f),
                    maxLines = 1
                )
                // (what Play does meanwhile: it shone over a line that said there was nothing yet,
                // whole-OS critic round 66)
                if (com.lumera.app.os.NeonOs.active && !noneLast) Text(
                    text = "  \u00B7  Play starts it once found",
                    style = MaterialTheme.typography.bodyMedium.copy(shadow = shade),
                    color = textColor.copy(alpha = 0.6f),
                    maxLines = 1
                )
            } else if (none) {
                // (OS: said, not left blank: an empty line read as still looking, and Play then
                // opened an empty list; the ring is the dot of a best source, hollow, critic film
                // round 28's "can play now")
                Box(Modifier.size(8.dp).border(1.5.dp, textColor.copy(alpha = 0.55f), CircleShape))
                Spacer(Modifier.width(10.dp))
                Text(
                    // (and why: the button's "Look again" gave no reason, whole-OS critic round 67)
                    text = if (told) "No source yet: the box asks a few times a day  \u00B7  OK stops it" else if (still) "Asked again just now: still no source" else "No source yet: none of your add-ons has it",
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold, letterSpacing = 0.4.sp, shadow = shade),
                    color = textColor.copy(alpha = 0.8f),
                    maxLines = 1
                )
                if (osHoldWho.value == OS_HOLD_LOOK) OsHoldWords(OS_HOLD_LOOK, textColor, shade)
            }
        } else {
            Box(Modifier.size(7.dp).background(accent, CircleShape))
            Spacer(Modifier.width(10.dp))
            Text(
                // (OS: better than at the last visit, "New best source", the new chips in the accent)
                text = if (best.remembered) "Your source" else if (best.news.isNotEmpty()) "New best source" else "Best source",
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold, letterSpacing = 0.4.sp, shadow = shade),
                color = accent,
                maxLines = 1
            )
            Spacer(Modifier.width(10.dp))
            if (com.lumera.app.os.NeonOs.active && best.labels.isNotEmpty()) {
                // Neon Tokyo OS: what makes it the best, as small glass chips (4K, HDR, Atmos, English)
                // (the picture and sound only: size and "Instant" are in the list a held OK opens,
                // round 6: five chips and four tones made the line noisy)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    best.labels.filterNot { osSourceChipOnly(it) }.take(4).forEach { l ->
                        val fresh = l in best.news
                        OsSourceChip(l, if (fresh) accent else textColor.copy(alpha = 0.95f), if (fresh) accent.copy(alpha = 0.8f) else Color.White.copy(alpha = 0.3f))
                    }
                }
            } else Text(
                text = best.labels.joinToString("  ·  ").ifEmpty { "Ready to play" },
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium, shadow = shade),
                color = textColor.copy(alpha = 0.92f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
            best.addon?.takeIf { !short }?.let {
                Text(
                    text = "  ·  $it",
                    style = MaterialTheme.typography.bodyMedium.copy(shadow = shade),
                    color = textColor.copy(alpha = 0.55f),
                    maxLines = 1
                )
            }
            val who = osHoldWho.value
            val osHoldWords = when {
                who.isEmpty() -> null
                // (every hold hint in one form, "Hold to …" in sentence case: "Hold for all 5 sources" and
                // "Hold for Record or Remind" stood beside "Hold to show stories", critic film round 50)
                who == OS_HOLD_SOURCES -> if (best.count > 1) (if (short) "Hold for all ${best.count}" else "Hold to see all ${best.count} sources") else null
                else -> who
            }
            if (com.lumera.app.os.NeonOs.active && osHoldWords != null) OsHoldWords(osHoldWords, textColor, shade)
            else if (!com.lumera.app.os.NeonOs.active && best.count > 1) {
                Text(
                    text = "     Hold OK for all ${best.count}",
                    style = MaterialTheme.typography.bodySmall.copy(shadow = shade),
                    color = textColor.copy(alpha = 0.42f),
                    maxLines = 1
                )
            }
        }
    }
}

private const val OS_HOLD_LOOK = "Hold to look again"

/**
 * Neon Tokyo OS: the one word this viewer stamped on the title's ticket, on its page too, and whom they
 * saw it with: the page is theirs, not the catalogue's (critic film rounds 71 and 72).
 */
@Composable
private fun OsPageStamp(profile: Int?, id: String, seenAt: suspend (String) -> Long?, /** Beside the buttons, as tall as they are; else within the line of facts. */ tall: Boolean = true) {
    val context = LocalContext.current
    val said by androidx.compose.runtime.produceState<Triple<String, String?, Int?>?>(null, profile, id) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            val t = com.lumera.app.ui.watchlist.OsTickets
            com.lumera.app.ui.watchlist.OsStamps.of(context, profile, id)?.let { Triple(it, t.with(context, profile, id), t.seat(context, profile, id)) }
        }
    }
    // (and the evening it was: the stamp remembers, critic film round 73)
    val day by androidx.compose.runtime.produceState<String?>(null, profile, id) {
        value = seenAt(id)?.let { at -> val now = System.currentTimeMillis(); com.lumera.app.ui.search.OsCalled.seen(com.lumera.app.ui.watchlist.osWatchedWhen(at, now), at, now) }
    }
    val (word, with, seat) = said ?: return
    Row(verticalAlignment = Alignment.CenterVertically, modifier = (if (tall) Modifier.height(40.dp) else Modifier).padding(start = 6.dp)) {
        com.lumera.app.ui.watchlist.OsStamp(word, lit = { 0f })
        val whom = with?.let { "with " + if (it == com.lumera.app.ui.watchlist.OsTickets.GUEST) "a guest" else it }
        val line = listOfNotNull(day, whom).joinToString(if (day?.startsWith("Seen in ") == true) ", " else " ")
        if (line.isNotEmpty()) {
            Spacer(Modifier.width(12.dp))
            Text(
                line,
                style = MaterialTheme.typography.bodyMedium.copy(shadow = Shadow(Color.Black.copy(alpha = 0.6f), blurRadius = 8f)), color = Color.White.copy(alpha = 0.7f), maxLines = 1, softWrap = false
            )
            if (seat != null) Box(Modifier.padding(start = 7.dp).size(7.dp).background(com.lumera.app.launcher.SeatColours[seat % com.lumera.app.launcher.SeatColours.size], CircleShape))
        }
    }
}

/**
 * Neon Tokyo OS: what the main button says and the other it can say, once nobody had the title and
 * they were asked again ([again]), or the box was asked to tell of it already; null for its usual
 * words. Without a network there is nobody to ask: "Look again" stays.
 */
@Composable
private fun osTellWord(none: Boolean, again: Boolean, viewModel: DetailsViewModel): Pair<String, String>? {
    if (!none) return null
    val context = LocalContext.current
    LaunchedEffect(Unit) { com.lumera.app.ui.watchlist.OsTellHere.load(context) }
    val told = com.lumera.app.ui.watchlist.OsTellHere.has(viewModel.osProfile, viewModel.osAskedFor.orEmpty())
    val online = remember(again) { com.lumera.app.data.Online.connected(context) }
    return when {
        told -> OS_TELL_ON to OS_TELL
        again && online -> OS_TELL to OS_TELL_ON
        else -> null
    }
}

private const val OS_TELL = "Tell me when it\u2019s here"
private const val OS_TELL_ON = "Waiting for it"

private fun osTellIcon(tell: Pair<String, String>?): ImageVector? =
    tell?.let { if (it.first == OS_TELL_ON) Icons.Filled.NotificationsActive else Icons.Outlined.NotificationsNone }

/**
 * Neon Tokyo OS: where Resume picks up, at the head of the line under it: how far in as a small band
 * in the film's own colours, what was seen of it in its stripes and the rest blank, as its ticket
 * carries it (white where too little of it was watched here to know them); an episode's says how long
 * is left too, and so does a film's: a bar alone said neither where nor how much, critic film round 69.
 */
@Composable
private fun OsLeftAt(at: DetailsViewModel.LeftAt, series: Boolean, ink: Color) {
    val context = LocalContext.current
    val band by androidx.compose.runtime.produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, at) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            com.lumera.app.ui.player.os.OsFilmColours.let { of -> of.of(context, at.profile, at.id)?.takeIf { of.known(it, at.share) }?.let { of.picture(it) } }
        }
    }
    val come = remember(at) { Animatable(if (com.lumera.app.os.OsAccess.reduceMotion) 1f else 0f) }
    LaunchedEffect(at) { come.animateTo(1f, tween(620)) }
    Box(
        // (320 px wide: at 96 dp a film's stripes were too fine to tell apart, whole-OS round 65)
        Modifier.size(width = 160.dp, height = 7.dp).clip(RoundedCornerShape(3.5.dp)).drawBehind {
            drawRect(Color.White.copy(alpha = 0.24f))
            val to = size.width * at.share * come.value
            val stripes = band
            if (stripes == null) drawRect(Color.White.copy(alpha = 0.92f), size = Size(to, size.height))
            else clipRect(right = to) {
                drawImage(
                    stripes, dstSize = androidx.compose.ui.unit.IntSize(size.width.roundToInt(), size.height.roundToInt()),
                    filterQuality = androidx.compose.ui.graphics.FilterQuality.None
                )
            }
        }
    )
    if (at.leftMs > 60_000L) {
        Spacer(Modifier.width(10.dp))
        Text(com.lumera.app.ui.player.base.durationWords(at.leftMs) + " left", style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold, shadow = Shadow(Color.Black.copy(alpha = 0.6f), blurRadius = 8f)), color = ink.copy(alpha = 0.92f), maxLines = 1, softWrap = false)
    }
    Spacer(Modifier.width(16.dp))
    Box(Modifier.size(width = 1.dp, height = 16.dp).background(ink.copy(alpha = 0.28f)))
    Spacer(Modifier.width(16.dp))
}

/** Neon Tokyo OS: one thing a source is ("4K", "Atmos 7.1") in the line under Play: outlined, a filled plate is a key of the remote (critic film round 9). */
@Composable
private fun OsSourceChip(label: String, ink: Color, rim: Color) {
    Text(
        text = label,
        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold, letterSpacing = 0.3.sp),
        color = ink,
        maxLines = 1,
        modifier = Modifier
            .border(1.dp, rim, RoundedCornerShape(6.dp))
            .padding(horizontal = 8.dp, vertical = 2.dp)
    )
}

/**
 * Neon Tokyo OS: after a hairline, the remote's round OK with the ring a hold draws round it, then
 * what the hold does: a square "Hold OK" cap in the line of square spec chips read as one more chip
 * (critic film rounds 9 and 13, whole-OS round 54).
 */
@Composable
private fun OsHoldWords(words: String, textColor: Color, shade: Shadow) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Spacer(Modifier.width(16.dp))
        Box(Modifier.size(width = 1.dp, height = 16.dp).background(textColor.copy(alpha = 0.28f)))
        Spacer(Modifier.width(16.dp))
        OsHoldOkMark()
        Spacer(Modifier.width(8.dp))
        Text(words, style = MaterialTheme.typography.bodyMedium.copy(shadow = shade), color = textColor.copy(alpha = 0.7f), maxLines = 1)
    }
}

/** A slow breath while the sources are read; only composed then, so it costs nothing after. */
@Composable
private fun BreathingDot(color: Color) {
    val pulse = rememberInfiniteTransition(label = "bestSourcePulse")
    val breath by pulse.animateFloat(
        initialValue = 0.3f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Reverse),
        label = "bestSourceBreath"
    )
    Box(
        Modifier
            .size(7.dp)
            .graphicsLayer { alpha = breath }
            .background(color, CircleShape)
    )
}

/** Neon Tokyo OS: whether the title page in view has moved up from its top (the corner's profile picture hides). */
internal object OsPageTop {
    var scrolled by mutableStateOf(false)
    /** A person's page is open (their photo stands where the profile badge would). */
    var person by mutableStateOf(false)
    /** Play was pressed: the page's signs are going out, and the badge with them. */
    var dark by mutableStateOf(false)
    /** The title whose page is open, for its corner ([com.lumera.app.ui.home.OsPageFold]). */
    var title by mutableStateOf<String?>(null)
}
