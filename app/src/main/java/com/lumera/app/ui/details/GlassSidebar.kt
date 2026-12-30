package com.lumera.app.ui.details

import com.lumera.app.ui.motion.osBottomFade
import com.lumera.app.ui.motion.animatedWidth
import androidx.compose.animation.*
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.*
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.lumera.app.ui.home.DpadRepeatGate
import com.lumera.app.data.model.stremio.MetaVideo
import com.lumera.app.data.model.stremio.Stream
import com.lumera.app.data.stream.DevicePlaybackCaps
import com.lumera.app.data.stream.SourceRanker
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.lumera.app.data.tmdb.TmdbEpisodeEnrichment
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// --- STATE & UTILS ---

sealed class SidebarState {
    data object Closed : SidebarState()
    data class Episodes(val videos: List<MetaVideo>) : SidebarState()
    data class Sources(
        val streamTitle: String,
        val streams: List<Stream>?,
        val selectedStreamId: String? = null,
        // Sources the addons found that the profile's source filters keep out
        val hiddenByFilters: Int = 0,
        /** Neon Tokyo OS: where the sources that came after the list was opened begin, under the others. */
        val lateFrom: Int? = null
    ) : SidebarState()
}

// Handles Back key for sidebar dismissal. Left trapping is handled per-item via focusProperties.
private fun Modifier.dpadNavigation(onBack: () -> Unit, trapLeft: Boolean = true, repeatGate: DpadRepeatGate? = null) = this.onPreviewKeyEvent {
    if (repeatGate?.shouldConsume(it) == true) return@onPreviewKeyEvent true
    when {
        trapLeft && it.key == Key.DirectionLeft && it.type == KeyEventType.KeyDown -> true
        it.key == Key.Back && it.type == KeyEventType.KeyUp -> { onBack(); true }
        else -> false
    }
}

// --- MAIN SIDEBAR ---

@Composable
fun GlassSidebarScaffold(
    visible: Boolean,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    panelWidth: Dp = 500.dp,
    panelPadding: PaddingValues = PaddingValues(start = 24.dp, top = 24.dp, end = 24.dp, bottom = 0.dp),
    overlayAlpha: Float = 0.4f,
    enter: EnterTransition = slideInHorizontally { it },
    exit: ExitTransition = slideOutHorizontally { it },
    /**
     * A floating card of the player's glass (rounded, in from the screen's edges, the film through
     * it) instead of a black slab down the whole side: Neon Tokyo OS's Picture & sound, so it is
     * the same stuff as the player's popovers (critic film round 3)
     */
    card: Boolean = false,
    /**
     * Where a [card] stands: so far above the screen's foot, at its right edge, over the button that
     * opened it, as the player's popovers do (null: centred down the side). Neon Tokyo OS's
     * Picture & sound, which floated mid-screen over hidden controls, critic film rounds 14, 15.
     */
    cardBottom: Dp? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    // The veil over the film fades with the panel instead of switching on and off
    androidx.compose.animation.AnimatedVisibility(
        visible = visible,
        enter = androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(220)),
        exit = androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(200)),
        modifier = modifier.fillMaxSize()
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = overlayAlpha))
                .clickable(onClick = onDismiss)
        )
    }

    AnimatedVisibility(
        visible = visible,
        enter = enter,
        exit = exit,
        modifier = modifier.fillMaxSize()
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = if (card && cardBottom != null) Alignment.BottomEnd else Alignment.CenterEnd) {
            // (OS: a soft shadow off the sheet's edge, so it stands over the page rather than
            // slicing its chips and story along a hard line, critic film round 16)
            if (!card && com.lumera.app.os.NeonOs.active) Box(
                Modifier
                    .padding(end = panelWidth)
                    .width(48.dp)
                    .fillMaxHeight()
                    .background(Brush.horizontalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.42f))))
            )
            // (its right edge on the player's own edge, where the popovers end, and as tall as
            // its lines, centred, with as much air below them as above: critic film round 4)
            if (card) Column(
                Modifier
                    .padding(top = 36.dp, end = com.lumera.app.ui.player.base.PlayerEdge, bottom = cardBottom ?: 36.dp)
                    .width(panelWidth)
                    .clip(androidx.compose.foundation.shape.RoundedCornerShape(28.dp))
                    // (Neon Tokyo OS: the controls' deep night, so the film's colours never tint
                    // the grey words in it, critic film round 7)
                    .background(if (com.lumera.app.os.NeonOs.active) Color(0xE8081120) else Color.Black.copy(alpha = 0.55f))
                    .border(1.dp, Color.White.copy(alpha = 0.18f), androidx.compose.foundation.shape.RoundedCornerShape(28.dp))
                    .pointerInput(Unit) { detectTapGestures { } }
                    .padding(panelPadding)
            ) {
                content()
            } else Column(
                Modifier
                    .fillMaxHeight()
                    .width(panelWidth)
                    // (Neon Tokyo OS: the night of the OS's menus, not a black slab, round 6)
                    .background(if (com.lumera.app.os.NeonOs.active) Brush.horizontalGradient(
                        // (all but opaque: the page's story and chips read through at .9, round 7;
                        // then opaque, the story still ghosted along its edge, round 9)
                        0f to Color(0xFF0A1426), 1f to Color(0xFF081120)
                    ) else Brush.horizontalGradient(
                        colorStops = arrayOf(
                            0.0f to Color(0xCC000000),
                            0.15f to Color(0xD2000000),
                            0.3f to Color(0xD9000000),
                            0.45f to Color(0xE1000000),
                            0.6f to Color(0xE9000000),
                            0.75f to Color(0xF0000000),
                            0.88f to Color(0xF6000000),
                            1.0f to Color(0xFA000000)
                        )
                    ))
                    .pointerInput(Unit) { detectTapGestures { } }
                    .padding(panelPadding)
            ) {
                content()
            }
        }
    }
}

@OptIn(ExperimentalAnimationApi::class)
@Composable
fun GlassSidebar(
    state: SidebarState,
    currentEpisodeId: String? = null,
    /** Where the list opens when nothing is playing: the episode you are up to */
    startEpisodeId: String? = null,
    episodeProgressMap: Map<String, DetailsViewModel.EpisodeProgress> = emptyMap(),
    episodeEnrichmentMap: Map<String, TmdbEpisodeEnrichment> = emptyMap(),
    onToggleWatched: (MetaVideo) -> Unit = {},
    onEpisodeSelected: (MetaVideo) -> Unit,
    /** Neon Tokyo OS: the episode the focus is on, so what it needs can be looked up. */
    onEpisodeFocused: ((MetaVideo?) -> Unit)? = null,
    onSourceSelected: (Stream) -> Unit,
    onBack: () -> Unit,
    onDismiss: () -> Unit
) {
    val isVisible = state !is SidebarState.Closed
    val focusRequester = remember { FocusRequester() }
    val episodesListState = rememberLazyListState()
    var savedSeason by remember { mutableStateOf<Int?>(null) }
    var savedIndex by remember { mutableIntStateOf(0) }
    var previousState by remember { mutableStateOf<SidebarState>(SidebarState.Closed) }

    // When sidebar opens with episodes, auto-navigate to the currently playing episode,
    // reset to the beginning if freshly opened from details (Closed→Episodes),
    // or preserve position when returning from sources (Sources→Episodes).
    LaunchedEffect(state, currentEpisodeId) {
        if (state is SidebarState.Episodes) {
            if (currentEpisodeId != null) {
                val seasonMap = state.videos.filter { it.season > 0 }.groupBy { it.season }
                for ((season, eps) in seasonMap) {
                    val idx = eps.indexOfFirst { ep ->
                        ep.id == currentEpisodeId || currentEpisodeId.endsWith(":${ep.season}:${ep.episode}")
                    }
                    if (idx >= 0) {
                        savedSeason = season
                        savedIndex = idx
                        break
                    }
                }
            } else if (previousState is SidebarState.Closed) {
                // Fresh open from the details page: at the episode you are up to (the one Resume
                // or Play would start), else at the very first one
                val start = startEpisodeId?.let { wanted ->
                    state.videos.filter { it.season > 0 }.groupBy { it.season }.firstNotNullOfOrNull { (season, eps) ->
                        eps.indexOfFirst { ep -> ep.id == wanted || wanted.endsWith(":${ep.season}:${ep.episode}") }
                            .takeIf { it >= 0 }?.let { season to it }
                    }
                }
                savedSeason = start?.first
                savedIndex = start?.second ?: 0
                if (start == null) runCatching { episodesListState.scrollToItem(0) }
            }
            // Sources→Episodes: keep savedSeason/savedIndex from the episode click
        }
        previousState = state
    }

    // The focus goes into the panel as it opens and stays there: once the sources it was waiting
    // for arrive, and when the content crossfades from one list to the next, the part that had it
    // is taken away, so it is put back until the panel has it again
    var panelHasFocus by remember { mutableStateOf(false) }
    val sourcesArrived = (state as? SidebarState.Sources)?.streams != null
    LaunchedEffect(isVisible, state::class, sourcesArrived) {
        if (!isVisible) return@LaunchedEffect
        delay(120)
        repeat(30) {
            if (!panelHasFocus) runCatching { focusRequester.requestFocus() }
            delay(50)
        }
    }

    val isEpisodes = state is SidebarState.Episodes
    GlassSidebarScaffold(
        visible = isVisible,
        onDismiss = onDismiss,
        panelWidth = 620.dp,
        // (OS: the page behind further back, so the sheet is plainly the one thing to read)
        overlayAlpha = if (com.lumera.app.os.NeonOs.active) 0.55f else 0.4f,
        // (OS: its cards end 64 px in from the screen's edge, on the line the page and the player
        // keep: at 24 dp they reached x 1248, whole-OS round 55 and critic film round 22)
        panelPadding = if (com.lumera.app.os.NeonOs.active) PaddingValues(start = 24.dp, top = 24.dp, end = 48.dp, bottom = 0.dp)
            else PaddingValues(start = 24.dp, top = 24.dp, end = 24.dp, bottom = 0.dp)
    ) {
        // A list that fills in stays the same list, rather than fading into a copy of itself
        updateTransition(state, label = "Sidebar").Crossfade(
            modifier = Modifier.onFocusChanged { panelHasFocus = it.hasFocus },
            contentKey = { it::class }
        ) { current ->
            when (current) {
                is SidebarState.Episodes -> EpisodesContent(
                    videos = current.videos,
                    listState = episodesListState,
                    savedSeason = savedSeason,
                    savedIndex = savedIndex,
                    currentEpisodeId = currentEpisodeId,
                    episodeProgressMap = episodeProgressMap,
                    episodeEnrichmentMap = episodeEnrichmentMap,
                    onToggleWatched = onToggleWatched,
                    focusRequester = focusRequester,
                    onEpisodeFocused = onEpisodeFocused,
                    onEpisodeClick = { ep, s, i -> savedSeason = s; savedIndex = i; onEpisodeSelected(ep) },
                    onSeasonChange = { savedSeason = it },
                    onDismiss = onDismiss
                )
                is SidebarState.Sources -> SourcesContent(
                    title = current.streamTitle,
                    streams = current.streams,
                    selectedStreamId = current.selectedStreamId,
                    hiddenByFilters = current.hiddenByFilters,
                    lateFrom = current.lateFrom,
                    focusRequester = focusRequester,
                    onSourceClick = onSourceSelected,
                    onBack = onBack
                )
                else -> {}
                }
            }
        }
}

// --- CONTENT: SEASONS/EPISODES ---

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun EpisodesContent(
    videos: List<MetaVideo>,
    listState: LazyListState,
    savedSeason: Int?,
    savedIndex: Int,
    currentEpisodeId: String? = null,
    episodeProgressMap: Map<String, DetailsViewModel.EpisodeProgress> = emptyMap(),
    episodeEnrichmentMap: Map<String, TmdbEpisodeEnrichment> = emptyMap(),
    onToggleWatched: (MetaVideo) -> Unit = {},
    focusRequester: FocusRequester,
    onEpisodeFocused: ((MetaVideo?) -> Unit)? = null,
    onEpisodeClick: (MetaVideo, Int, Int) -> Unit,
    onSeasonChange: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    // (an add-on may list an episode twice; the list is keyed by it, and the same key twice ends the app)
    val seasons = remember(videos) { videos.filter { it.season > 0 }.distinctBy { Triple(it.season, it.episode, it.id) }.groupBy { it.season }.toSortedMap() }
    var selectedSeason by remember(savedSeason) { mutableIntStateOf(savedSeason ?: seasons.keys.minOrNull() ?: 1) }
    val episodes = seasons[selectedSeason] ?: emptyList()

    val tabRequester = remember { FocusRequester() }
    val scope = rememberCoroutineScope() // Needed for manual scrolling
    val repeatGate = remember { DpadRepeatGate(horizontalRepeatIntervalMs = 150L, verticalRepeatIntervalMs = 200L) }

    LaunchedEffect(selectedSeason) { onSeasonChange(selectedSeason) }

    // Scroll to the saved episode when the sidebar opens (or back to top when savedIndex is 0)
    LaunchedEffect(savedIndex, selectedSeason) {
        if (episodes.isNotEmpty() && savedIndex in episodes.indices) {
            runCatching { listState.scrollToItem(savedIndex) }
        }
    }

    Column {
        Text("Episodes", style = MaterialTheme.typography.headlineSmall, color = Color.White, modifier = Modifier.padding(bottom = 16.dp))

        if (seasons.isNotEmpty()) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 8.dp)) {
                itemsIndexed(seasons.keys.toList()) { idx, num ->
                    SeasonTab(
                        number = num,
                        isSelected = num == selectedSeason,
                        modifier = Modifier
                            .then(if (idx == 0) Modifier.onPreviewKeyEvent {
                                if (repeatGate.shouldConsume(it)) return@onPreviewKeyEvent true
                                it.key == Key.DirectionLeft && it.type == KeyEventType.KeyDown
                            } else Modifier.onPreviewKeyEvent { repeatGate.shouldConsume(it) })
                            .then(if (num == selectedSeason) Modifier.focusRequester(tabRequester) else Modifier)
                            .focusProperties { up = FocusRequester.Cancel },
                        onClick = {
                            selectedSeason = num
                            // Only reset scroll to top when manually changing seasons
                            scope.launch { listState.scrollToItem(0) }
                        }
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
        }

        LazyColumn(
            state = listState, // Using the hoisted state
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.dpadNavigation(onDismiss, trapLeft = false, repeatGate = repeatGate)
        ) {
            if (episodes.isEmpty()) item { Text("No episodes yet", color = Color.White.copy(alpha = 0.6f)) }
            else {
                itemsIndexed(episodes, key = { _, ep -> "${ep.season}:${ep.episode}:${ep.id}" }) { index, ep ->
                    // Focus Logic: Attach requester to saved index; Attach 'Up' navigation to first index
                    val isTarget = index == (if (savedIndex in episodes.indices) savedIndex else 0)
                    val mod = Modifier
                        .then(if (isTarget) Modifier.focusRequester(focusRequester) else Modifier)
                        .then(if (onEpisodeFocused != null) Modifier.onFocusChanged { onEpisodeFocused(if (it.isFocused) ep else null) } else Modifier)
                        .then(if (index == 0) Modifier.focusProperties { up = if (seasons.isNotEmpty()) tabRequester else FocusRequester.Cancel } else Modifier)

                    val isCurrentEpisode = currentEpisodeId != null && (
                        ep.id == currentEpisodeId ||
                        currentEpisodeId.endsWith(":${ep.season}:${ep.episode}")
                    )
                    val epKey = "S${ep.season}:E${ep.episode}"
                    val epProgress = episodeProgressMap[epKey]
                    val epEnrichment = episodeEnrichmentMap[epKey]
                    EpisodeItem(
                        episode = ep,
                        isPlaying = isCurrentEpisode,
                        progress = epProgress?.progress,
                        isWatched = epProgress?.watched ?: false,
                        enrichment = epEnrichment,
                        onToggleWatched = { onToggleWatched(ep) },
                        thumbnailModifier = mod,
                        listState = listState,
                        onClick = { onEpisodeClick(ep, selectedSeason, index) }
                    )
                }
            }
        }
    }
}

// --- CONTENT: SOURCES ---

private const val ALL_ADDONS = "All addons"

/** The title a sheet of sources is for, so each source's line can leave it out (Neon Tokyo OS). */
private val LocalOsSourceTitle = androidx.compose.runtime.staticCompositionLocalOf<String?> { null }

@Composable
fun SourcesContent(
    title: String,
    streams: List<Stream>?,
    selectedStreamId: String? = null,
    hiddenByFilters: Int = 0,
    lateFrom: Int? = null,
    focusRequester: FocusRequester,
    onSourceClick: (Stream) -> Unit,
    onBack: () -> Unit
) {
    // (one addon for every source: named once at the head, not on each card, critic film round 14)
    val oneAddon = remember(streams) { streams?.takeIf { it.size > 1 }?.map { osAddonOf(it) }?.distinct()?.singleOrNull() }
    // (every source instant: said once at the head, not as a chip on each card, where it told
    // nothing apart, critic film round 17)
    val sheetContext = LocalContext.current
    val allInstant = remember(streams) {
        streams?.takeIf { it.size > 1 }?.all { s ->
            runCatching { "Instant" in SourceRanker.labels(SourceRanker.features(s), DevicePlaybackCaps.get(sheetContext)) }.getOrDefault(false)
        } == true
    }
    androidx.compose.runtime.CompositionLocalProvider(LocalOsSourceTitle provides title, LocalOsOneAddon provides oneAddon, LocalOsAllInstant provides allInstant) {
        SourcesContentBody(title, streams, selectedStreamId, hiddenByFilters, lateFrom, focusRequester, onSourceClick, onBack)
    }
}

/** The addon every source of a sheet came from, when they all came from one (Neon Tokyo OS). */
private val LocalOsOneAddon = androidx.compose.runtime.staticCompositionLocalOf<String?> { null }
/** Whether every source of the sheet plays at once (said at its head, not on each card). */
private val LocalOsAllInstant = androidx.compose.runtime.staticCompositionLocalOf { false }

/** The addon a source came from, as its card names it. */
private fun osAddonOf(stream: Stream): String? =
    stream.name?.substringAfter("[", "")?.substringBefore("]")?.trim()?.takeIf { it.isNotEmpty() }
        ?: SourceRanker.addonLabel(stream)

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun SourcesContentBody(
    title: String,
    streams: List<Stream>?,
    selectedStreamId: String?,
    hiddenByFilters: Int,
    lateFrom: Int?,
    focusRequester: FocusRequester,
    onSourceClick: (Stream) -> Unit,
    onBack: () -> Unit
) {
    val actualStreams = streams ?: emptyList()
    var filter by remember { mutableStateOf(ALL_ADDONS) }

    val addonNames = remember(actualStreams) {
        listOf(ALL_ADDONS) + actualStreams.mapNotNull { it.name?.substringAfter("[")?.substringBefore("]") }.distinct()
    }

    val filtered = remember(actualStreams, filter) {
        actualStreams.filter { filter == ALL_ADDONS || (it.name?.contains(filter) == true) }
    }

    val bestStream = remember(actualStreams) {
        actualStreams.firstOrNull { !it.url.isNullOrBlank() || !it.infoHash.isNullOrBlank() }
    }

    val selectedIndex = remember(filtered, selectedStreamId) {
        if (selectedStreamId == null) 0
        else {
            val idx = filtered.indexOfFirst { s ->
                (s.addonTransportUrl ?: s.url) == selectedStreamId
            }
            if (idx >= 0) idx else 0
        }
    }

    val listState = rememberLazyListState()
    val repeatGate = remember { DpadRepeatGate(verticalRepeatIntervalMs = 200L) }

    LaunchedEffect(selectedIndex, filtered) {
        if (filtered.isNotEmpty() && selectedIndex > 0) {
            runCatching { listState.scrollToItem(selectedIndex) }
        }
    }

    // Held OK on Play opens this list while the thumb is still down: its release (and the
    // repeats before it) must not land on the first source and play it. Only an OK pressed
    // here counts.
    var okPressedHere by remember { mutableStateOf(false) }
    Column(
        Modifier.onPreviewKeyEvent { event ->
            val isOk = event.key == Key.DirectionCenter || event.key == Key.Enter || event.key == Key.NumPadEnter
            if (!isOk) return@onPreviewKeyEvent false
            when (event.type) {
                KeyEventType.KeyDown -> {
                    if (event.nativeKeyEvent.repeatCount == 0) {
                        okPressedHere = true
                        false
                    } else !okPressedHere
                }
                KeyEventType.KeyUp -> {
                    val stray = !okPressedHere
                    okPressedHere = false
                    stray
                }
                else -> false
            }
        }
    ) {
        val os = com.lumera.app.os.NeonOs.active
        if (os) {
            // Neon Tokyo OS: the sheet in the OS's own words and type (critic film round 6: the
            // grey Lumera sheet with its dropdown and icon lines stood apart from every other panel)
            // (headed in the small capitals every player panel has, SUBTITLES, PICTURE & SOUND, with
            // the film's name as its title: a large "Choose a source" stood apart, critic film round 19)
            Text(
                "SOURCES",
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold, letterSpacing = 1.2.sp, fontSize = 12.sp),
                color = Color.White.copy(alpha = 0.6f)
            )
            Spacer(Modifier.height(6.dp))
            Text(
                title.takeIf { it.isNotBlank() } ?: "Choose a source",
                style = MaterialTheme.typography.headlineSmall.copy(fontFamily = com.lumera.app.ui.theme.GlassFamily, fontWeight = FontWeight.SemiBold),
                color = Color.White,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(2.dp))
            Text(
                if (streams == null) "Finding sources…" else listOfNotNull(
                    streams?.size?.takeIf { it > 0 }?.let { (if (it == 1) "1 source" else "$it sources") + (LocalOsOneAddon.current?.let { a -> " from $a" } ?: "") + (if (LocalOsAllInstant.current) ", all instant" else "") }
                ).joinToString("  ·  "),
                style = MaterialTheme.typography.bodyMedium.copy(fontFamily = com.lumera.app.ui.theme.GlassFamily),
                color = Color.White.copy(alpha = 0.6f),
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(18.dp))
        } else {
            Text("Choose a source", style = MaterialTheme.typography.titleLarge, color = Color.White)
            Text(title, style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.6f), maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            Spacer(Modifier.height(16.dp))
        }

        // (OS: asked for here, above both, so the shapes stay their moment once they are shown)
        val ghosts = os && com.lumera.app.os.rememberOsWait(streams == null)
        if (streams == null || ghosts) {
            Box(
                Modifier.fillMaxSize()
                    .focusRequester(focusRequester)
                    .dpadNavigation(onBack)
                    .focusable(),
                contentAlignment = if (os) Alignment.TopStart else Alignment.Center
            ) {
                // (the OS: the cards' own places while the add-ons answer, so the list comes in
                // where it stands, and nothing at all when it was found before the sheet opened)
                if (os) {
                    if (ghosts) com.lumera.app.os.OsGhostRows(
                        com.lumera.app.os.rememberOsBreath(), count = 5, tall = 96.dp, gap = 10.dp, corner = 16.dp
                    )
                } else Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(
                        color = Color.White.copy(alpha = 0.92f),
                        strokeWidth = 3.dp,
                        strokeCap = androidx.compose.ui.graphics.StrokeCap.Round,
                        modifier = Modifier.size(36.dp)
                    )
                    Spacer(Modifier.height(16.dp))
                    Text("Finding sources…", color = Color.White.copy(alpha = 0.6f))
                }
            }
        } else {
            // (Neon Tokyo OS: the addons as a line of chips, and none at all when one addon sent
            // every source; not a dropdown that opens a second menu)
            if (os) {
                if (addonNames.size > 2) {
                    OsAddonChips(addonNames, filter) { filter = it }
                    Spacer(Modifier.height(14.dp))
                }
            } else {
                FilterDropdown(
                    currentValue = filter,
                    options = addonNames,
                    modifier = Modifier
                        .focusProperties { up = FocusRequester.Cancel }
                        .onPreviewKeyEvent { it.key == Key.DirectionLeft && it.type == KeyEventType.KeyDown },
                    onSelect = { filter = it }
                )
                Spacer(Modifier.height(16.dp))
            }
            // Neon Tokyo OS: the ranked list read in groups, so it says why #1 is first:
            // Recommended, then English, then other languages (only when it is in that order)
            val early = if (lateFrom != null && filter == ALL_ADDONS) filtered.take(lateFrom) else filtered
            val headers = remember(filtered, bestStream, lateFrom) {
                val groups: Map<Int, String> = if (!com.lumera.app.os.NeonOs.active || early.size < 3) emptyMap()
                else {
                    val tiers = early.map { com.lumera.app.data.stream.SourceRanker.speechTier(it, anime = false) }
                    val startAt = if (early.first() === bestStream) 1 else 0
                    val ordered = (startAt until tiers.size - 1).all { tiers[it] <= tiers[it + 1] }
                    if (!ordered) emptyMap() else buildMap {
                        if (startAt == 1) put(0, "Recommended")
                        // (language heads only where the sources' languages differ: "English" over
                        // a list that is all English said nothing, critic film round 20)
                        val mixed = (startAt until tiers.size).map { if (tiers[it] == 0) 0 else 1 }.distinct().size > 1
                        if (!mixed) { if (startAt == 1 && tiers.size > 1) put(1, "Other sources") }
                        else {
                            var last = -1
                            for (i in startAt until tiers.size) {
                                val g = if (tiers[i] == 0) 0 else 1
                                if (g != last) { put(i, if (g == 0) "English" else "Other languages"); last = g }
                            }
                        }
                        if (size < 2) clear()
                    }
                }
                if (early.size < filtered.size) groups + (early.size to "Came a little later") else groups
            }
            LazyColumn(
                state = listState,
                verticalArrangement = Arrangement.spacedBy(if (os) 10.dp else 8.dp),
                // (OS: the last source clear of the screen's foot)
                contentPadding = PaddingValues(bottom = if (os) 36.dp else 0.dp),
                // (OS: the card cut by the screen's foot fades out there, not a hard edge, while
                // more come below, critic film round 15)
                modifier = Modifier
                    .then(if (os) Modifier.osBottomFade(48.dp) { listState.canScrollForward } else Modifier)
                    .dpadNavigation(onBack, repeatGate = repeatGate)
            ) {
                if (filtered.isEmpty()) item {
                    Column(
                        Modifier.fillMaxWidth().padding(top = 32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text("No sources found", color = Color.White.copy(alpha = 0.7f), style = MaterialTheme.typography.bodyLarge)
                        if (hiddenByFilters > 0) {
                            Spacer(Modifier.height(8.dp))
                            Text(
                                if (hiddenByFilters == 1) "1 source is hidden by your source filters in Settings."
                                else "$hiddenByFilters sources are hidden by your source filters in Settings.",
                                color = Color.LightGray,
                                style = MaterialTheme.typography.bodyMedium,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                } else {
                    itemsIndexed(filtered, key = { index, s -> "${index}_${s.addonTransportUrl ?: s.url ?: index}" }) { index, s ->
                        headers[index]?.let { h ->
                            Text(
                                h.uppercase(),
                                style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 1.4.sp, fontWeight = FontWeight.SemiBold),
                                color = Color.White.copy(alpha = 0.55f),
                                // (OS: on the sheet's own line with its title: 4 dp in, they stood between
                                // the title and the cards' words, critic film round 21)
                                modifier = Modifier.padding(start = if (os) 0.dp else 4.dp, top = if (index == 0) 0.dp else 10.dp, bottom = 2.dp)
                            )
                        }
                        RawSourceItem(
                            stream = s,
                            isPlaying = index == selectedIndex && selectedStreamId != null,
                            // The one Play starts: first in the list, which is ranked best first
                            isBest = s === bestStream,
                            modifier = if (index == selectedIndex) Modifier.focusRequester(focusRequester) else Modifier
                        ) { onSourceClick(s) }
                    }
                }
            }
        }
    }
}

// --- ITEMS & UI COMPONENTS ---

@Composable
fun FilterDropdown(currentValue: String, options: List<String>, modifier: Modifier, onSelect: (String) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    var isFocused by remember { mutableStateOf(false) }

    // Size calculation for symmetry
    var rowWidth by remember { mutableStateOf(0.dp) }
    val density = LocalDensity.current

    val primary = MaterialTheme.colorScheme.primary

    Box(modifier) {
        Button(
            onClick = { expanded = true },
            colors = ButtonDefaults.buttonColors(containerColor = if (isFocused) Color.White.copy(0.1f) else Color.White.copy(0.05f)),
            modifier = Modifier
                .fillMaxWidth()
                .onFocusChanged { isFocused = it.isFocused }
                .onSizeChanged {
                    // Capture width of the button to apply to dropdown
                    rowWidth = with(density) { it.width.toDp() }
                }
                .border(if (isFocused) 2.dp else 0.dp, if (isFocused) primary else Color.Transparent, RoundedCornerShape(8.dp)),
            shape = RoundedCornerShape(8.dp)
        ) {
            Text(currentValue, color = if(isFocused) Color.White else Color.LightGray, modifier = Modifier.weight(1f))
            Icon(Icons.Default.ArrowDropDown, null, tint = if(isFocused) primary else Color.Gray)
        }

        // HACK: DropdownMenu in standard M3 doesn't support 'containerColor' param easily.
        // It uses the internal Surface color. To get transparency, we override the theme
        // strictly for this block to force the Surface to be transparent.
        MaterialTheme(
            colorScheme = MaterialTheme.colorScheme.copy(surface = Color.Transparent),
            shapes = MaterialTheme.shapes.copy(extraSmall = RoundedCornerShape(8.dp))
        ) {
            DropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false },
                modifier = Modifier
                    .width(rowWidth) // Enforce symmetry
                    // Apply the glass gradient here manually
                    .background(
                        brush = Brush.horizontalGradient(
                            colorStops = arrayOf(
                                0.0f to Color(0xCC000000),
                                0.15f to Color(0xD2000000),
                                0.3f to Color(0xD9000000),
                                0.45f to Color(0xE1000000),
                                0.6f to Color(0xE9000000),
                                0.75f to Color(0xF0000000),
                                0.88f to Color(0xF6000000),
                                1.0f to Color(0xFA000000)
                            )
                        ),
                        shape = RoundedCornerShape(8.dp)
                    )
                    // Clip ensures the background respects the rounded shape
                    .clip(RoundedCornerShape(8.dp))
                    .border(1.dp, Color.Gray.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
            ) {
                // Calculate which item should be focused based on currentValue
                val selectedIndex = remember(options, currentValue) { options.indexOf(currentValue).coerceAtLeast(0) }

                // Create a FocusRequester for every item so we can target the specific one
                val itemRequesters = remember(options.size) { List(options.size) { FocusRequester() } }

                // Trigger focus on the selected item when the menu opens
                LaunchedEffect(Unit) {
                    delay(100)
                    runCatching { itemRequesters[selectedIndex].requestFocus() }
                }

                options.forEachIndexed { index, opt ->
                    var isItemFocused by remember { mutableStateOf(false) }

                    DropdownMenuItem(
                        text = {
                            Text(
                                text = opt,
                                color = if (isItemFocused) primary else Color.White
                            )
                        },
                        onClick = { onSelect(opt); expanded = false },
                        modifier = Modifier
                            .focusRequester(itemRequesters[index])
                            .onFocusChanged { isItemFocused = it.isFocused }
                    )
                }
            }
        }
    }
}

@Composable
fun SeasonTab(number: Int, isSelected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    var isFocused by remember { mutableStateOf(false) }
    val primary = MaterialTheme.colorScheme.primary
    Box(
        modifier.clip(RoundedCornerShape(4.dp))
            .background(if (isFocused) Color.White else if (isSelected) primary else Color.DarkGray)
            .onFocusChanged { isFocused = it.isFocused }
            .clickable(onClick = onClick).focusable().padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        Text("Season $number", color = if (isSelected || isFocused) Color.Black else Color.White, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
fun EpisodeItem(
    episode: MetaVideo,
    isPlaying: Boolean = false,
    progress: Float? = null,
    isWatched: Boolean = false,
    enrichment: TmdbEpisodeEnrichment? = null,
    onToggleWatched: () -> Unit = {},
    thumbnailModifier: Modifier = Modifier,
    listState: LazyListState? = null,
    onClick: () -> Unit
) {
    var thumbnailFocused by remember { mutableStateOf(false) }
    var buttonFocused by remember { mutableStateOf(false) }
    val isFocused = thumbnailFocused || buttonFocused
    val primary = MaterialTheme.colorScheme.primary
    val thumbnailRequester = remember { FocusRequester() }
    val buttonRequester = remember { FocusRequester() }
    val scope = rememberCoroutineScope()

    // Counteract BringIntoView scroll when the mark button gets focus
    LaunchedEffect(buttonFocused) {
        if (buttonFocused && listState != null) {
            val savedIndex = listState.firstVisibleItemIndex
            val savedOffset = listState.firstVisibleItemScrollOffset
            delay(50) // Wait for BringIntoView to execute
            listState.scrollToItem(savedIndex, savedOffset) // Scroll back
        }
    }

    // Use TMDB data when available, fall back to addon data
    val title = enrichment?.title
        ?: episode.title.takeIf { it.isNotBlank() && it != "Episode" }
        ?: "Episode ${episode.episode}"
    val overview = enrichment?.overview ?: episode.overview
    val thumbnail = enrichment?.thumbnail ?: episode.thumbnail
    val runtime = enrichment?.runtimeMinutes
    val releaseDate = remember(enrichment?.airDate, episode.released) {
        enrichment?.airDate ?: episode.released?.take(10)
    }

    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.Top
    ) {
        // Thumbnail
        Box(
            thumbnailModifier
                .width(200.dp)
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(6.dp))
                .border(
                    if (thumbnailFocused) 2.dp else 0.dp,
                    if (thumbnailFocused) primary else Color.Transparent,
                    RoundedCornerShape(6.dp)
                )
                .focusRequester(thumbnailRequester)
                .focusProperties { left = FocusRequester.Cancel; right = buttonRequester }
                .onFocusChanged { thumbnailFocused = it.isFocused }
                .clickable(onClick = onClick)
                .focusable()
        ) {
            if (thumbnail != null) {
                AsyncImage(
                    thumbnail, null,
                    Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop
                )
            } else {
                Box(Modifier.fillMaxSize().background(Color.White.copy(0.08f)))
            }

            // Darken thumbnail for watched episodes
            if (isWatched) {
                Box(Modifier.fillMaxSize().background(Color.Black.copy(0.4f)))
            }

            // S:E label at bottom-left
            Box(
                Modifier
                    .align(Alignment.BottomStart)
                    .padding(6.dp)
                    .background(Color.Black.copy(0.7f), RoundedCornerShape(4.dp))
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            ) {
                Text(
                    "S${episode.season} : E${episode.episode}",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White
                )
            }

            // Progress bar floating near bottom of thumbnail
            if (progress != null && progress > 0f && !isWatched) {
                Box(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 5.dp)
                        .height(3.dp)
                        .clip(RoundedCornerShape(1.5.dp))
                        .background(Color.White.copy(0.3f))
                ) {
                    Box(
                        Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(progress.coerceIn(0f, 1f))
                            .clip(RoundedCornerShape(1.5.dp))
                            .background(primary)
                    )
                }
            }
        }

        Spacer(Modifier.width(14.dp))

        // Episode info with mark-as-watched button at bottom-right
        Box(Modifier.weight(1f)) {
            Column {
                // Title
                Text(
                    title,
                    color = when {
                        isWatched -> Color.White.copy(0.4f)
                        isFocused -> Color.White
                        else -> Color.White.copy(0.85f)
                    },
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                )

                // Synopsis
                if (!overview.isNullOrBlank()) {
                    Text(
                        overview,
                        color = Color.White.copy(0.5f),
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 4,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }

                // Runtime + release date + status
                Row(
                    modifier = Modifier.padding(top = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (runtime != null) {
                        Text(
                            "(${runtime} min)",
                            color = Color.White.copy(0.4f),
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    if (releaseDate != null) {
                        Text(
                            releaseDate,
                            color = Color.White.copy(0.35f),
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    if (isPlaying) {
                        Text(
                            "Playing",
                            style = MaterialTheme.typography.labelSmall,
                            color = primary
                        )
                    }
                }
            }

            // Mark as watched button — top-right
            WatchedToggleButton(
                isWatched = isWatched,
                isFocused = buttonFocused,
                focusRequester = buttonRequester,
                thumbnailRequester = thumbnailRequester,
                onFocusChanged = { buttonFocused = it },
                onClick = onToggleWatched,
                modifier = Modifier.align(Alignment.TopEnd)
            )
        }
    }
}

@Composable
private fun WatchedToggleButton(
    isWatched: Boolean,
    isFocused: Boolean,
    focusRequester: FocusRequester,
    thumbnailRequester: FocusRequester,
    onFocusChanged: (Boolean) -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val primary = MaterialTheme.colorScheme.primary

    val targetWidth = if (isFocused) if (isWatched) 100.dp else 138.dp else 24.dp
    val buttonWidth = animateDpAsState(
        targetValue = targetWidth,
        animationSpec = spring(stiffness = Spring.StiffnessMedium),
        label = "watchedBtnWidth"
    )

    val bgColor = when {
        isWatched && isFocused -> primary.copy(0.2f)
        isWatched -> primary.copy(0.1f)
        isFocused -> Color.White.copy(0.15f)
        else -> Color.White.copy(0.08f)
    }
    val borderColor = when {
        isFocused -> primary
        isWatched -> primary.copy(0.4f)
        else -> Color.White.copy(0.15f)
    }
    val iconColor = when {
        isWatched -> primary
        isFocused -> Color.White
        else -> Color.White.copy(0.5f)
    }

    Row(
        modifier = modifier
            .animatedWidth(buttonWidth)
            .height(24.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(bgColor)
            .border(1.dp, borderColor, RoundedCornerShape(12.dp))
            .focusRequester(focusRequester)
            .focusProperties { left = thumbnailRequester; right = FocusRequester.Cancel }
            .onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown && (event.key == Key.DirectionUp || event.key == Key.DirectionDown)) {
                    // Move to thumbnail first, then let the system handle up/down to adjacent episodes
                    thumbnailRequester.requestFocus()
                    false // Don't consume — let the key propagate from the thumbnail
                } else false
            }
            .onFocusChanged { onFocusChanged(it.isFocused) }
            .clickable(onClick = onClick)
            .focusable()
            .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        Text(
            if (isWatched) "✓" else "+",
            color = iconColor,
            style = MaterialTheme.typography.labelMedium
        )

        if (isFocused) {
            Spacer(Modifier.width(4.dp))
            Text(
                if (isWatched) "Watched" else "Mark as watched",
                color = if (isWatched) primary else Color.White,
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1
            )
        }
    }
}

@Composable
fun RawSourceItem(stream: Stream, isPlaying: Boolean = false, isBest: Boolean = false, modifier: Modifier = Modifier, onClick: () -> Unit) {
    var isFocused by remember { mutableStateOf(false) }
    val primary = MaterialTheme.colorScheme.primary
    val mainText = stream.description ?: stream.title ?: stream.name ?: "Unknown"
    val subText = stream.name ?: ""
    val context = LocalContext.current
    // What matters at a glance, read from the source's own text: 4K, Dolby Vision, Atmos, size
    val labels = remember(stream) {
        runCatching { SourceRanker.labels(SourceRanker.features(stream), DevicePlaybackCaps.get(context)) }.getOrDefault(emptyList())
    }
    if (com.lumera.app.os.NeonOs.active) {
        OsSourceItem(stream, mainText, labels, isPlaying, isBest, modifier, onClick)
        return
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = if (isFocused) Color.White.copy(0.1f) else Color.White.copy(0.05f)),
        modifier = modifier.fillMaxWidth().onFocusChanged { isFocused = it.isFocused }
            .border(
                if (isFocused) 3.dp else if (isBest) 1.dp else 0.dp,
                if (isFocused) primary else if (isBest) primary.copy(alpha = 0.45f) else Color.Transparent,
                RoundedCornerShape(8.dp)
            )
            .clickable(onClick = onClick)
    ) {
        Column(Modifier.padding(16.dp)) {
            if (labels.isNotEmpty() || isBest) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(bottom = 8.dp)
                ) {
                    if (isBest) SourceChip("Best", primary, filled = true)
                    labels.forEach { SourceChip(it, if (isFocused) Color.White else Color.LightGray) }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    mainText,
                    style = MaterialTheme.typography.bodyLarge,
                    color = if (isFocused) Color.White else Color.LightGray,
                    modifier = Modifier.weight(1f)
                )
                if (isPlaying) {
                    Text(
                        "Playing",
                        style = MaterialTheme.typography.labelSmall,
                        color = primary,
                        modifier = Modifier.padding(start = 8.dp)
                    )
                }
            }
            if (subText.isNotEmpty() && subText != mainText) {
                Text(subText, style = MaterialTheme.typography.labelSmall, color = if (isFocused) primary else Color.Gray, modifier = Modifier.padding(top = 4.dp))
            }
        }
    }
}

@Composable
private fun SourceChip(text: String, color: Color, filled: Boolean = false) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold, fontSize = 11.sp, letterSpacing = 0.3.sp),
        color = if (filled) Color.Black else color,
        maxLines = 1,
        modifier = Modifier
            .clip(RoundedCornerShape(5.dp))
            .background(if (filled) color else Color.White.copy(alpha = 0.08f))
            .padding(horizontal = 7.dp, vertical = 2.dp)
    )
}


/**
 * Neon Tokyo OS: one source as the OS's lists draw a line: the release's own name (without the
 * service's lines of icons, which the chips already say), then its chips and the addon, quiet; in
 * focus the white plate with dark ink every list in the OS uses.
 */
@Composable
private fun OsSourceItem(
    stream: Stream,
    text: String,
    labels: List<String>,
    isPlaying: Boolean,
    isBest: Boolean,
    modifier: Modifier,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(16.dp)
    val ink = if (focused) Color(0xFF0A1530) else Color.White
    // (without the title and year the sheet's head already says, round 8: every line led with
    // "Dune Part Two 2024" and ran onto two lines)
    val sheetTitle = LocalOsSourceTitle.current
    val release = remember(text, sheetTitle) { osReleaseShort(osReleaseName(text), sheetTitle) }
    // (chips only for what the line doesn't say: "2160p … Atmos 7.1" over 4K and Atmos 7.1 said
    // it twice, critic film round 10)
    // (round 12: the scene name led the row, "HEVC TrueHD"; now what it is in a viewer's words
    // first, "4K · Dolby Vision · Atmos 7.1 · Remux", and the name small and grey under it)
    val headline = remember(release, labels) { osSourceHeadline(release, labels) }
    val allInstant = LocalOsAllInstant.current
    val chips = remember(labels, release, headline, allInstant) {
        (if (headline != null) labels.filter { osSourceChipOnly(it) && it.isNotBlank() } else osChipsBeside(labels, release))
            .filterNot { allInstant && it == "Instant" }
    }
    val oneAddon = LocalOsOneAddon.current
    val addon = remember(stream, oneAddon) { osAddonOf(stream)?.takeIf { oneAddon == null } }
    Column(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (focused) Color(0xFFF4F7FC) else Color.White.copy(alpha = if (isBest) 0.09f else 0.05f))
            .border(1.dp, if (focused) Color.Transparent else Color.White.copy(alpha = if (isBest) 0.18f else 0.07f), shape)
            .onFocusChanged { focused = it.isFocused }
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 14.dp)
    ) {
        Text(
            headline ?: release,
            style = MaterialTheme.typography.bodyLarge.copy(fontFamily = com.lumera.app.ui.theme.GlassFamily, fontWeight = FontWeight.Medium),
            color = ink,
            maxLines = 1,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
        )
        if (headline != null && release.isNotBlank()) {
            Spacer(Modifier.height(2.dp))
            Text(
                release,
                style = MaterialTheme.typography.labelMedium.copy(fontFamily = com.lumera.app.ui.theme.GlassFamily),
                // (a solid slate on the white plate: Ink at .5 was about 3:1, critic film round 17)
                // (the release's own words read in full on the card in focus, faint on the others:
                // on every card at half ink, the list read as rows of jargon, critic film round 35;
                // kept on all, so no card changes height as the focus moves)
                // (at .3 about 3.3:1 on navy, under the 4.5 text needs: the panel's quiet grey,
                // still a step under the card's name, critic film round 39)
                color = if (focused) Color(0xFF3A4452) else Color.White.copy(alpha = 0.52f),
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (isBest) OsSourceChip("Best", focused, best = true)
            chips.take(6).forEach { OsSourceChip(it, focused) }
            val tail = listOfNotNull(addon, if (isPlaying) "Playing" else null).joinToString("  ·  ")
            if (tail.isNotEmpty()) Text(
                tail,
                style = MaterialTheme.typography.labelMedium.copy(fontFamily = com.lumera.app.ui.theme.GlassFamily),
                color = if (focused) Color(0xFF3A4452) else Color.White.copy(alpha = 0.55f),
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 4.dp)
            )
        }
    }
}

@Composable
private fun OsSourceChip(text: String, focused: Boolean, best: Boolean = false) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall.copy(fontFamily = com.lumera.app.ui.theme.GlassFamily, fontWeight = FontWeight.SemiBold, fontSize = 11.sp, letterSpacing = 0.3.sp),
        color = if (best) Color(0xFF06223A) else if (focused) Color(0xFF0A1530).copy(alpha = 0.8f) else Color.White.copy(alpha = 0.85f),
        maxLines = 1,
        modifier = Modifier
            .clip(RoundedCornerShape(5.dp))
            .background(if (best) com.lumera.app.ui.components.NeonPalette.Cyan else if (focused) Color(0x140A1530) else Color.White.copy(alpha = 0.1f))
            .padding(horizontal = 7.dp, vertical = 2.dp)
    )
}

/** The addons a sheet of sources came from, as one line of chips; the chosen one white. */
@Composable
private fun OsAddonChips(names: List<String>, chosen: String, onChoose: (String) -> Unit) {
    Row(
        Modifier
            .horizontalScroll(rememberScrollState())
            .focusProperties { up = FocusRequester.Cancel },
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        names.forEach { name ->
            var focused by remember { mutableStateOf(false) }
            val on = name == chosen
            Text(
                if (name == ALL_ADDONS) "All" else name,
                style = MaterialTheme.typography.labelLarge.copy(fontFamily = com.lumera.app.ui.theme.GlassFamily, fontWeight = FontWeight.Medium),
                color = if (focused || on) Color(0xFF0A1530) else Color.White.copy(alpha = 0.85f),
                maxLines = 1,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(if (focused) Color(0xFFF4F7FC) else if (on) Color.White.copy(alpha = 0.78f) else Color.White.copy(alpha = 0.08f))
                    .onFocusChanged { focused = it.isFocused }
                    .clickable { onChoose(name) }
                    .padding(horizontal = 14.dp, vertical = 7.dp)
            )
        }
    }
}

/**
 * The chips a source keeps beside its release line: the ones the line doesn't already say ("4K"
 * beside "2160p", "Atmos 7.1" beside "DDP5.1 Atmos" go), so size, "Instant" and the like stay.
 */
internal fun osChipsBeside(labels: List<String>, release: String): List<String> {
    val line = release.lowercase()
    if (line.isBlank()) return labels
    return labels.filterNot { chip ->
        val c = chip.trim().lowercase()
        when {
            c.isEmpty() -> true
            c == "4k" -> "2160p" in line || "uhd" in line || Regex("\\b4k\\b").containsMatchIn(line)
            c == "dolby vision" -> "dolby vision" in line || Regex("\\bdv\\b").containsMatchIn(line)
            c.endsWith(" gb") || c.endsWith(" mb") -> false
            else -> c.split(' ').filter { it.isNotEmpty() }.all { it in line }
        }
    }
}

/**
 * What a release is, in a viewer's words, from its scene name: "2160p UHD Remux DV HDR10 HEVC TrueHD
 * Atmos 7.1" is "4K  ·  Dolby Vision  ·  Atmos 7.1  ·  Remux"; null when the name says none of it.
 */
internal fun osSourceHeadline(release: String, labels: List<String> = emptyList()): String? {
    val l = release.lowercase()
    fun has(re: String) = Regex(re).containsMatchIn(l)
    val kindOf = when {
        has("remux") -> "Remux"
        has("blu.?ray|bdrip|brrip") -> "Blu-ray"
        has("web.?dl|webrip|\\bweb\\b") -> "Web"
        has("hdtv") -> "TV"
        else -> null
    }
    // The ranker's own words for the picture and sound first ("4K", "Dolby Vision", "Atmos 7.1"):
    // they know what this TV can show (a Dolby Vision file reads HDR on a panel without it)
    // ...and what it speaks, as far as its name says (critic film round 18: languages only showed
    // once playing)
    val tongue = osSourceLanguages(release)
    val said = labels.filterNot { osSourceChipOnly(it) }
    if (said.isNotEmpty()) return (said + listOfNotNull(kindOf, tongue)).joinToString("  ·  ")
    val size = when {
        has("2160p|\\b4k\\b|\\buhd\\b") -> "4K"
        has("1080p|1080i") -> "1080p"
        has("720p") -> "720p"
        has("480p|576p|\\bsd\\b|dvdrip") -> "SD"
        else -> null
    }
    val light = when {
        has("\\bdv\\b|dolby.?vision|\\bdovi\\b") -> "Dolby Vision"
        has("hdr10\\+|hdr10plus") -> "HDR10+"
        has("\\bhdr(10)?\\b|\\bhlg\\b") -> "HDR"
        else -> null
    }
    val channels = Regex("(?<![\\d.])([257])\\.([01])(?![\\d])").find(l)?.value
    val sound = when {
        has("atmos") -> "Atmos" + (channels?.takeIf { it != "2.0" }?.let { " $it" } ?: "")
        has("dts.?x\\b|dtsx") -> "DTS:X"
        has("truehd") -> "TrueHD" + (channels?.let { " $it" } ?: "")
        has("dts.?hd") -> "DTS-HD" + (channels?.let { " $it" } ?: "")
        channels == "2.0" -> "Stereo"
        channels != null -> "$channels surround"
        else -> null
    }
    return listOfNotNull(size, light, sound, kindOf, tongue).takeIf { it.isNotEmpty() }?.joinToString("  ·  ")
}

/**
 * Neon Tokyo OS: the languages a release's name says it has, in words: "Multi-audio" (MULTi),
 * "Swedish" (SWEDiSH, SWE), "Nordic subs" (NORDiC), "Dubbed" (DUBBED); null when it says none.
 */
internal fun osSourceLanguages(release: String): String? {
    val l = release.lowercase()
    fun has(re: String) = Regex(re).containsMatchIn(l)
    return listOfNotNull(
        "Multi-audio".takeIf { has("\\bmulti\\b|\\bdual[ .-]?audio\\b") },
        "Swedish".takeIf { has("\\bswedish\\b|\\bswe\\b|\\bsvenska\\b") },
        "Nordic subs".takeIf { has("\\bnordic\\b") },
        "Dubbed".takeIf { has("\\bdubbed\\b") },
        // (subtitles for the deaf and hard of hearing, and a described track, where the name says
        // so, critic film round 24: what each source offers for access)
        "SDH".takeIf { has("\\bsdh\\b") },
        "Audio description".takeIf { has("\\baudio[ ._-]?description\\b|\\baudiodescription\\b") }
    ).takeIf { it.isNotEmpty() }?.joinToString(", ")
}

/** A source's label that is about getting it, not what it is: its size, "Instant", its seeds. */
internal fun osSourceChipOnly(label: String): Boolean {
    val c = label.trim().lowercase()
    return c.endsWith(" gb") || c.endsWith(" mb") || c == "instant" || c.endsWith(" seeds") || c.isEmpty()
}

/**
 * A release's name for a sheet of sources that already says the title: "Dune.Part.Two.2024.2160p.
 * WEB-DL.DDP5.1" under "Dune: Part Two" is "2160p WEB-DL DDP5.1". Dots and underscores read as
 * spaces; a name that does not start with the title is only spaced.
 */
internal fun osReleaseShort(release: String, title: String?): String {
    // dots and underscores as spaces, but not in "7.1", "H.264" or "DDP5.1"
    val spaced = release
        .replace(Regex("""(?<=\b(?:19|20)\d\d)\."""), " ")
        .replace(Regex("""\.(?!\d)|(?<![\dHhx])\.|\.(?=\d{3,4}[pP]\b)"""), " ")
        .replace('_', ' ')
        .replace(Regex(" +"), " ")
        .trim()
    val titleWords = title.orEmpty().lowercase().split(Regex("""[^\p{L}\p{N}]+""")).filter { it.isNotEmpty() }
    if (titleWords.isEmpty()) return spaced
    val words = spaced.split(' ')
    fun plain(w: String) = w.lowercase().replace(Regex("""[^\p{L}\p{N}]"""), "")
    var i = 0
    var t = 0
    while (i < words.size && t < titleWords.size) {
        val w = plain(words[i])
        if (w.isEmpty()) { i++; continue }
        if (w != titleWords[t]) return spaced
        i++; t++
    }
    if (t < titleWords.size) return spaced
    // the year after the title, "2024" or "(2024)", and a dash before the rest
    while (i < words.size && (plain(words[i]).matches(Regex("""(19|20)\d\d""")) || words[i] == "-")) i++
    return words.drop(i).joinToString(" ").ifBlank { spaced }
}

/**
 * A source's own name for the release, without the lines the services add of icons and numbers
 * ("💾 62.4 GB", "👤 34", "⚙️ Torrentio"): the lines that start with a letter or a digit, joined.
 */
internal fun osReleaseName(text: String): String {
    val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
    val words = lines.filter { it.first().isLetterOrDigit() || it.first() == '[' || it.first() == '(' }
    return (words.ifEmpty { lines }).joinToString(" ").replace(Regex(" +"), " ").ifEmpty { text }
}
