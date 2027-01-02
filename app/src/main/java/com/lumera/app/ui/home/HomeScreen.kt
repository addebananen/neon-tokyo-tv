package com.lumera.app.ui.home

import com.lumera.app.ui.motion.fadeLayer
import com.lumera.app.ui.motion.osTopFade
import com.lumera.app.ui.motion.osBottomFade
import com.lumera.app.ui.theme.themed

import androidx.activity.compose.BackHandler
import com.lumera.app.data.profile.NeonTokyoStarterPack
import com.lumera.app.ui.components.NeonText
import com.lumera.app.ui.components.NeonType
import com.lumera.app.ui.components.NeonMetaDot
import com.lumera.app.ui.components.Synopsis
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import com.lumera.app.ui.components.TitleLogo
import com.lumera.app.ui.components.NeonGlowRoom
import com.lumera.app.ui.components.backdropRequest
import androidx.compose.ui.geometry.Offset
import com.lumera.app.R
import com.lumera.app.data.model.ProfileEntity
import com.lumera.app.data.model.WatchHistoryEntity
import com.lumera.app.data.model.stremio.MetaItem
import com.lumera.app.domain.DashboardTab
import com.lumera.app.domain.HeroConfig
import com.lumera.app.domain.HubGroupRow
import com.lumera.app.domain.CategoryRow
import com.lumera.app.domain.HomeRowItem
import com.lumera.app.domain.heroFor
import com.lumera.app.domain.layoutFor
import com.lumera.app.ui.components.LumeraBackground
import com.lumera.app.ui.components.LumeraCard
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val RAPID_VERTICAL_NAV_WINDOW_MS = 220L
private const val RAPID_PREVIEW_UPDATE_MIN_INTERVAL_MS = 120L
private const val DPAD_REPEAT_INTERVAL_HORIZONTAL_MS = 150L
private const val DPAD_REPEAT_INTERVAL_VERTICAL_MS = 200L

private class HomeFocusTimingTracker {
    var previous: Long = 0L
    var current: Long = 0L

    fun mark(now: Long = System.currentTimeMillis()) {
        previous = current
        current = now
    }

    fun isRapid(windowMs: Long): Boolean = current - previous in 1..windowMs
}

private class PreviewUpdateGate {
    var lastUpdateMs: Long = 0L
}

@Composable
fun HomeScreen(
    tab: DashboardTab,
    entryRequester: FocusRequester,
    drawerRequester: FocusRequester,
    viewModel: HomeViewModel = hiltViewModel(),
    currentProfile: ProfileEntity?,
    onMovieClick: (MetaItem) -> Unit,
    onViewMore: (String, List<MetaItem>, String) -> Unit = { _, _, _ -> }
) {
    val state by viewModel.state.collectAsState()
    val layoutMode = currentProfile?.layoutFor(tab) ?: "simple"
    val isTopNav = currentProfile?.navPosition == "top"
    val isLandscapeContinueWatching = currentProfile?.continueWatchingShape == "landscape"
    val infoTopPadding = if (isTopNav) 60.dp else 30.dp
    val startPadding = if (isTopNav) 50.dp else 120.dp

    val screenName = remember(tab) {
        when (tab) {
            DashboardTab.HOME -> "home"
            DashboardTab.MOVIES -> "movies"
            DashboardTab.SERIES -> "series"
        }
    }

    // During tab switch, ignore persisted focus/scroll until this tab is actually loaded.
    // This avoids one-frame carry-over from the previous tab.
    val isCurrentTabLoaded = state.loadedScreen == screenName && state.loadedProfileId == currentProfile?.id
    val lastFocusedKey = if (isCurrentTabLoaded) state.lastFocusedKey else null
    val rowScrollPositions = if (isCurrentTabLoaded) viewModel.getRowScrollPositions() else emptyMap()
    val verticalScrollPosition = if (isCurrentTabLoaded) viewModel.getVerticalScrollPosition() else Pair(0, 0)

    // Track if content has focus to conditionally enable BackHandler
    var isContentFocused by remember { mutableStateOf(false) }
    // Guards against double-back race: when returning from details, focus restoration
    // takes ~200ms. Until focus is established, keep BackHandler enabled so a quick
    // second back press doesn't exit the app. Resets on each fresh composition.
    var focusEverSet by remember { mutableStateOf(false) }

    // Only enable explicit back handling if:
    // 1. We are in Side-Nav mode (Always handle)
    // 2. We are in Top-Nav mode AND content is focused (Handle = Open Nav)
    // 3. Top-Nav mode AND focus not yet established (transition guard)
    // If Top-Nav mode AND content is NOT focused AND focus was already set, disable this
    // handler so TopNavigationBar's handler can "Close Nav" (return to content).
    BackHandler(enabled = !isTopNav || isContentFocused || !focusEverSet) {
        drawerRequester.requestFocus()
    }

    if (com.lumera.app.os.NeonOs.box) {
        val context = LocalContext.current
        LaunchedEffect(currentProfile?.id, isCurrentTabLoaded) {
            OsFolds.load(context, currentProfile?.id)
            if (com.lumera.app.NtTab.folds && OsFolds.list.isEmpty()) OsFolds.made(context)
        }
        LaunchedEffect(OsFolds.list, OsFolds.me, isCurrentTabLoaded) { if (isCurrentTabLoaded && tab == DashboardTab.HOME) viewModel.foldsChanged(currentProfile?.id) }
    }
    // Neon Tokyo OS: OK held on a title opens its menu (Play, its page, My list, watched)
    val osMenus = com.lumera.app.os.NeonOs.active
    var menuFor by remember { mutableStateOf<MetaItem?>(null) }
    var menuContinues by remember { mutableStateOf(false) }
    var okHeld by remember { mutableStateOf(false) }
    var eatOkUp by remember { mutableStateOf(false) }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .onFocusChanged {
                isContentFocused = it.hasFocus
                if (it.hasFocus) focusEverSet = true
            }
            .then(if (osMenus) Modifier.onPreviewKeyEvent { e ->
                if (e.key != Key.DirectionCenter && e.key != Key.Enter && e.key != Key.NumPadEnter) return@onPreviewKeyEvent false
                // The rest of the hold that opened the menu (its repeats and its release) goes
                // nowhere: in the first CI run they reached the menu's Play and started the film
                if (eatOkUp && !(e.type == KeyEventType.KeyDown && e.nativeKeyEvent.repeatCount == 0)) {
                    if (e.type == KeyEventType.KeyUp) { eatOkUp = false; okHeld = false }
                    return@onPreviewKeyEvent true
                }
                if (menuFor != null) return@onPreviewKeyEvent false
                when (e.type) {
                    KeyEventType.KeyDown -> {
                        val n = e.nativeKeyEvent
                        when {
                            n.repeatCount == 0 -> { okHeld = true; eatOkUp = false; false }
                            eatOkUp -> true
                            okHeld && OsTitleMenu.isHold(n) -> {
                                val item = OsTitleMenu.focused
                                if (item != null) {
                                    menuContinues = OsTitleMenu.focusedContinues
                                    menuFor = item
                                    eatOkUp = true
                                    true
                                } else false
                            }
                            else -> false
                        }
                    }
                    KeyEventType.KeyUp -> {
                        okHeld = false
                        if (eatOkUp) { eatOkUp = false; true } else false
                    }
                    else -> false
                }
            } else Modifier)
    ) {
        LumeraBackground {
        CompositionLocalProvider(com.lumera.app.ui.components.LocalWatchedIds provides state.watchedIds) {
        // LOGIC: If we are just starting OR the ViewModel is loading, show the Loading Box.
        // This box accepts focus immediately, which forces the NavDrawer to collapse.
        val loading = state.isLoading || state.loadedScreen != screenName || state.loadedProfileId != currentProfile?.id
        // (Neon Tokyo OS: the page's own shape once it takes longer than a moment, critic round 25)
        val ghosts = com.lumera.app.os.rememberOsWait(loading && com.lumera.app.os.NeonOs.active)
        if (loading || ghosts) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .focusRequester(entryRequester)
                    .focusable()
            ) {
                if (ghosts) OsRowsComing(startPadding = startPadding, top = infoTopPadding, words = layoutMode == "cinematic")
            }
        } else {
            // DATA IS READY: Show Content
            val hasInProgressHistory = remember(state.history, state.seriesNextUp) {
                state.history.any { !it.watched } || state.seriesNextUp.any { !it.isComplete }
            }
            if (layoutMode == "cinematic") {
                CinematicLayout(
                    infoTopPadding = infoTopPadding,
                    startPadding = startPadding,
                    isTopNav = isTopNav,
                    state = state,
                    onMovieClick = onMovieClick,
                    onViewMore = onViewMore,
                    onTitleFocus = { viewModel.aheadOf(it) },
                    onHubFocus = { viewModel.hubAhead(it) },
                    onHubClick = { hubItem ->
                        viewModel.openHub(hubItem) { title, items ->
                            onViewMore(title, items, hubItem.categoryId)
                        }
                    },
                    onLoadMore = { configId -> viewModel.loadMoreItems(configId) },
                    entryRequester = entryRequester,
                    drawerRequester = drawerRequester,
                    lastFocusedKey = lastFocusedKey,
                    rowScrollPositions = rowScrollPositions,
                    verticalScrollPosition = verticalScrollPosition,
                    historyScrollAdjustment = if (viewModel.needsHistoryScrollAdjustment(hasInProgressHistory)) 1 else 0,
                    onFocusChange = { viewModel.setLastFocusedKey(it) },
                    onScrollPositionChange = { key, pos -> viewModel.setRowScrollPosition(key, pos) },
                    onVerticalScrollChange = { viewModel.setVerticalScrollPosition(it, hasInProgressHistory) },
                    onPreviewItemVisible = { viewModel.ensureMetadataFallback(it); viewModel.ensureTmdbEnrichment(it); viewModel.ensureOsSeasons(it) },
                    isLandscapeContinueWatching = isLandscapeContinueWatching,
                    heroTrailer = viewModel.heroTrailer.collectAsState().value,
                    onHeroRest = { viewModel.requestHeroTrailer(it) },
                    // (the box: every channel and the guide read on Home, and a second picture decoded, is too much for the TCL)
                    showOnTvNow = com.lumera.app.os.NeonOs.box && tab == DashboardTab.HOME
                )
            } else {
                val heroConfig = currentProfile?.heroFor(tab) ?: HeroConfig(null, 10, 0)
                val heroItems = remember(state.heroRow, heroConfig.posterCount) {
                    state.heroRow?.items?.take(heroConfig.posterCount) ?: emptyList()
                }

                SimpleLayout(
                    startPadding = startPadding,
                    isTopNav = isTopNav,
                    state = state,
                    heroItems = heroItems,
                    heroAutoScrollSeconds = heroConfig.autoScrollSeconds,
                    onMovieClick = onMovieClick,
                    onViewMore = onViewMore,
                    onTitleFocus = { viewModel.aheadOf(it) },
                    onHubFocus = { viewModel.hubAhead(it) },
                    onHubClick = { hubItem ->
                        viewModel.openHub(hubItem) { title, items ->
                            onViewMore(title, items, hubItem.categoryId)
                        }
                    },
                    onLoadMore = { configId -> viewModel.loadMoreItems(configId) },
                    entryRequester = entryRequester,
                    drawerRequester = drawerRequester,
                    lastFocusedKey = lastFocusedKey?.takeIf { it != OsOnTvFocus.ROW_ID },
                    rowScrollPositions = rowScrollPositions,
                    verticalScrollPosition = verticalScrollPosition,
                    historyScrollAdjustment = if (
                        viewModel.needsHistoryScrollAdjustment(hasInProgressHistory) &&
                        (heroItems.isEmpty() || verticalScrollPosition.first > 0)
                    ) 1 else 0,
                    onFocusChange = { viewModel.setLastFocusedKey(it) },
                    onScrollPositionChange = { key, pos -> viewModel.setRowScrollPosition(key, pos) },
                    onVerticalScrollChange = { viewModel.setVerticalScrollPosition(it, hasInProgressHistory) },
                    onHeroItemVisible = { viewModel.ensureMetadataFallback(it); viewModel.ensureTmdbEnrichment(it); viewModel.ensureOsSeasons(it) },
                    isLandscapeContinueWatching = isLandscapeContinueWatching
                )
            }
        }
        } // CompositionLocalProvider
    }
        // Neon Tokyo OS: the title menu over the rows; closing it gives the focus back to the rows
        menuFor?.let { item ->
            OsTitleMenuSheet(
                item = item,
                continues = menuContinues,
                viewModel = viewModel,
                onOpen = onMovieClick,
                onDismiss = {
                    menuFor = null
                    runCatching { entryRequester.requestFocus() }
                }
            )
        }
}
}

/** Neon Tokyo OS: a page of rows on its way: the words of its first title, then its posters, each where it will stand. */
@Composable
private fun OsRowsComing(startPadding: androidx.compose.ui.unit.Dp, top: androidx.compose.ui.unit.Dp, words: Boolean) {
    val breath = com.lumera.app.os.rememberOsBreath()
    Column(Modifier.fillMaxSize()) {
        if (words) Column(Modifier.weight(0.45f).padding(start = startPadding, top = top)) {
            Spacer(Modifier.height(34.dp))
            com.lumera.app.os.OsGhostLine(breath, 330.dp, 44.dp)
            Spacer(Modifier.height(24.dp))
            com.lumera.app.os.OsGhostLine(breath, 220.dp, 12.dp)
            Spacer(Modifier.height(20.dp))
            repeat(3) {
                com.lumera.app.os.OsGhostLine(breath, if (it == 2) 250.dp else 400.dp, 10.dp)
                Spacer(Modifier.height(8.dp))
            }
        } else Spacer(Modifier.height(if (top > 30.dp) 91.dp else 71.dp))
        Column(Modifier.weight(0.55f).padding(start = startPadding)) {
            repeat(2) {
                com.lumera.app.os.OsGhostLine(breath, 180.dp, 14.dp)
                Spacer(Modifier.height(22.dp))
                com.lumera.app.os.OsGhostPosters(breath, count = 8, gap = 20.dp, width = 140.dp, tall = 210.dp, captions = false, modifier = Modifier.wrapContentWidth(Alignment.Start, unbounded = true))
                Spacer(Modifier.height(36.dp))
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun CinematicLayout(
    infoTopPadding: androidx.compose.ui.unit.Dp,
    startPadding: androidx.compose.ui.unit.Dp,
    isTopNav: Boolean,
    state: HomeViewModel.HomeState,
    onMovieClick: (MetaItem) -> Unit,
    onViewMore: (String, List<MetaItem>, String) -> Unit,
    onHubClick: (com.lumera.app.domain.HubItem) -> Unit,
    /** The title in focus, for what is read ahead of OK (the shown ones, fifteen at a time, are not it). */
    onTitleFocus: (MetaItem) -> Unit,
    onHubFocus: (com.lumera.app.domain.HubItem) -> Unit,
    onLoadMore: (String) -> Unit,
    entryRequester: FocusRequester,
    drawerRequester: FocusRequester,
    lastFocusedKey: String?,
    rowScrollPositions: Map<String, Pair<Int, Int>>,
    verticalScrollPosition: Pair<Int, Int>,
    historyScrollAdjustment: Int,
    onFocusChange: (String) -> Unit,
    onScrollPositionChange: (String, Pair<Int, Int>) -> Unit,
    onVerticalScrollChange: (Pair<Int, Int>) -> Unit,
    onPreviewItemVisible: (MetaItem) -> Unit,
    isLandscapeContinueWatching: Boolean = false,
    /** Neon Tokyo OS on the box: the hero's trailer ("type:id" to its YouTube key), once fetched. */
    heroTrailer: Pair<String, String>? = null,
    /** The hero has settled on a title: fetch its trailer. */
    onHeroRest: (MetaItem) -> Unit = {},
    /** Neon Tokyo OS, the film home: the "On TV now" row after the first row. */
    showOnTvNow: Boolean = false
) {
    var instantFocusItem by remember { mutableStateOf<MetaItem?>(null) }
    // Neon Tokyo OS: what is on now across the household's channels, read from the box as the
    // title pages read it; loaded a moment after Home has settled, never before its first rows
    var liveNow by remember { androidx.compose.runtime.mutableLongStateOf(System.currentTimeMillis()) }
    if (showOnTvNow) LaunchedEffect(Unit) {
        while (true) {
            delay(30_000)
            liveNow = System.currentTimeMillis()
        }
    }
    val onTvNow = if (showOnTvNow) rememberOnTvNow(liveNow / 60_000L) else emptyList()
    // (every key pressed on Home: the motion hero waits for a rest after the last one)
    val osHomeKeys = remember { mutableIntStateOf(0) }
    var displayedItem by remember { mutableStateOf<MetaItem?>(null) }
    // Folder card in focus: the hero shows the folder instead of a title
    var focusedHub by remember { mutableStateOf<FocusedHub?>(null) }
    var hasRequestedFocus by remember { mutableStateOf(false) }
    val previewUpdateGate = remember { PreviewUpdateGate() }

    // Cache the history items transformation to avoid allocating new list on every recomposition
    // Stable key: only rebuild when items/order/watched-state change, not when images update
    val historyKey = remember(state.history) {
        state.history.map { "${it.id}:${it.watched}:${it.lastWatched}:${it.poster != null}" }
    }
    val nextUpKey = remember(state.seriesNextUp) {
        state.seriesNextUp.map { "${it.seriesId}:${it.isComplete}:${it.nextSeason}:${it.nextEpisode}:${it.updatedAt}:${it.poster != null}" }
    }
    val historyItems = remember(historyKey, nextUpKey) {
        buildContinueWatchingItems(state.history, state.seriesNextUp)
    }

    // Proactive metadata fetch for continue watching cards (posters + landscape)
    LaunchedEffect(historyItems) {
        historyItems.take(15).forEach { item -> onPreviewItemVisible(item) }
    }

    // Redirect stale continue-watching focus key after progress was cleared
    // (Neon Tokyo OS: what had the focus is gone, a channel no longer on: the page's first card has it)
    var focusLost by remember { mutableStateOf(false) }
    val effectiveLastFocusedKey = remember(lastFocusedKey, historyItems, focusLost) {
        if (focusLost && lastFocusedKey == OsOnTvFocus.ROW_ID) null else resolveEffectiveFocusKey(lastFocusedKey, historyItems)
    }
    val historyFocusRedirected = effectiveLastFocusedKey != lastFocusedKey

    val restoredPreviewItem = remember(effectiveLastFocusedKey, state.mixedRows, historyItems) {
        resolveCinematicPreviewItem(
            lastFocusedKey = effectiveLastFocusedKey,
            mixedRows = state.mixedRows,
            historyItems = historyItems
        )
    }
    val renderedPreviewItem = remember(displayedItem, state.mixedRows, state.heroRow, historyItems, state.enrichedMeta) {
        resolveLatestPreviewItem(
            current = displayedItem,
            state = state,
            historyItems = historyItems
        )
    }

    LaunchedEffect(state.rows, state.history, restoredPreviewItem, effectiveLastFocusedKey) {
        if (instantFocusItem == null && focusedHub == null) {
            val first = when {
                restoredPreviewItem != null -> restoredPreviewItem
                // Returning from details with a saved focus key: avoid showing the wrong
                // poster while focus restoration is still in progress.
                effectiveLastFocusedKey != null -> null
                else -> historyItems.firstOrNull() ?: state.rows.firstOrNull()?.items?.firstOrNull()
            }
            instantFocusItem = first
            displayedItem = first
            if (first != null) {
                onPreviewItemVisible(first)
            }
        }

        // SMART FOCUS:
        // We are now safe to request focus because HomeScreen ensures we only reach here when data is ready.
        if (!hasRequestedFocus && (historyItems.isNotEmpty() || state.mixedRows.isNotEmpty())) {
            if (com.lumera.app.os.NeonOs.active) {
                if (!com.lumera.app.os.OsFocus.whenThere(entryRequester) && lastFocusedKey == OsOnTvFocus.ROW_ID && !focusLost) {
                    focusLost = true
                    return@LaunchedEffect
                }
            } else {
                delay(100)
                entryRequester.requestFocus()
            }
            hasRequestedFocus = true
        }
    }

    LaunchedEffect(instantFocusItem) {
        val target = instantFocusItem ?: return@LaunchedEffect
        delay(300)
        displayedItem = target
    }

    val density = LocalDensity.current
    // Adjust pivot with 40dp offset to prevent slide-up (5.dp content padding + 40.dp)
    val titleHeadroomPx = remember(density) { with(density) { 45.dp.toPx() } }
    
    // Skip vertical scroll on restoration (when we have a saved focus key)
    val isVerticalRestoration = effectiveLastFocusedKey != null
    var skipVerticalScroll by remember { mutableStateOf(isVerticalRestoration) }

    // Reset skip flag after restoration is complete
    LaunchedEffect(isVerticalRestoration) {
        if (isVerticalRestoration) {
            delay(300)
            skipVerticalScroll = false
        }
    }

    // Track focus timing without triggering recomposition on every focus hop.
    val verticalFocusTiming = remember { HomeFocusTimingTracker() }

    val verticalPivot = remember(titleHeadroomPx) {
        FocusPivotSpec(
            customOffset = titleHeadroomPx,
            skipScrollProvider = { skipVerticalScroll },
            stiffnessProvider = { com.lumera.app.ui.motion.Glide.stiffness() }
        )
    }
    
    // Wrap onFocusChange to track timing for vertical dynamic stiffness
    val wrappedOnFocusChange: (String) -> Unit = remember(onFocusChange) {
        { key ->
            verticalFocusTiming.mark()
            onFocusChange(key)
        }
    }

    fun updatePreviewItem(item: MetaItem?) {
        OsTitleMenu.focused = item
        OsTitleMenu.focusedContinues = false
        // Neon Tokyo OS: a service's hero stays until the title's own picture is ready (below)
        if (!com.lumera.app.ui.motion.NeonMotion.enabled) focusedHub = null
        if (item == null) return
        onTitleFocus(item)
        onPreviewItemVisible(item)
        val now = System.currentTimeMillis()
        val isRapid = verticalFocusTiming.isRapid(RAPID_VERTICAL_NAV_WINDOW_MS)
        val allowUpdate = !isRapid || now - previewUpdateGate.lastUpdateMs >= RAPID_PREVIEW_UPDATE_MIN_INTERVAL_MS
        if (allowUpdate && (instantFocusItem?.id != item.id || instantFocusItem?.type != item.type)) {
            instantFocusItem = item
            previewUpdateGate.lastUpdateMs = now
        } else if (allowUpdate) {
            previewUpdateGate.lastUpdateMs = now
        }
    }

    Box(modifier = Modifier.fillMaxSize().then(
        if (com.lumera.app.BuildConfig.NEON_OS) Modifier.onPreviewKeyEvent { e ->
            if (e.type == KeyEventType.KeyDown) osHomeKeys.intValue++
            false
        } else Modifier
    )) {
        // Only show background when TMDB enrichment is done (or disabled) to prevent flash
        val bgItem = if (!state.tmdbEnabled || renderedPreviewItem == null ||
            state.tmdbEnrichedIds.contains("${renderedPreviewItem.type}:${renderedPreviewItem.id}")) {
            renderedPreviewItem
        } else null
        // The backdrop showing: the next one takes over once its picture is decoded and in memory.
        // Neon Tokyo OS hangs the hero text on the same state, so words and picture change in one frame.
        val backdropShown = rememberBackdropReady(bgItem, hold = focusedHub != null)
        if (com.lumera.app.ui.motion.NeonMotion.enabled) {
            // Leaving a streaming service for a title: its scene gives way once the title's
            // backdrop is in memory, so the hero never stands empty in between (4 s safety net)
            val wanted = instantFocusItem
            LaunchedEffect(wanted?.id, backdropShown?.id) {
                if (focusedHub == null || wanted == null) return@LaunchedEffect
                if (backdropShown != null && backdropShown.id == wanted.id && backdropShown.type == wanted.type) { focusedHub = null; return@LaunchedEffect }
                delay(4_000)
                focusedHub = null
            }
        }
        // Neon Tokyo OS on the box: a few seconds' rest on a title and its trailer plays silent where
        // its backdrop is, as the Apple TV app's and Netflix's heroes do (critic film round 21);
        // any key takes it away, a folder in focus never has one
        val shownId = backdropShown?.let { "${it.type}:${it.id}" }
        if (com.lumera.app.BuildConfig.NEON_OS) LaunchedEffect(shownId) {
            val item = backdropShown ?: return@LaunchedEffect
            delay(1_500)
            onHeroRest(item)
        }
        val heroKey = heroTrailer?.takeIf { com.lumera.app.BuildConfig.NEON_OS && it.first == shownId && focusedHub == null }?.second
        // (On TV now in focus: no film's picture behind a live programme, the last poster held
        // under it showed through the channel's night, CI run 668)
        CinematicBackground(if (focusedHub?.rowId == OsOnTvFocus.ROW_ID) null else backdropShown, motion = if (heroKey == null) null else { m ->
            com.lumera.app.ui.details.OsHeroMotion(heroKey, active = true, keys = osHomeKeys, modifier = m)
        })
        Crossfade(targetState = focusedHub?.let { Triple(it.title, it.serviceCode, it.rowId) }, animationSpec = tween(400), label = "HubGlow") { hub ->
            val serviceCode = hub?.second
            val live = OsOnTvFocus.live
            when {
                hub == null -> Unit
                // ("On TV now": the channel's logo on the night, not the last film's still)
                hub.third == OsOnTvFocus.ROW_ID && live != null -> OsOnTvBackdrop(live)
                // A streaming service or genre shows its own scene, other folders a glow in their colour
                serviceCode != null -> ServiceHeroArt(serviceCode)
                else -> HubHeroGlow(hub.first)
            }
        }

        Column(modifier = Modifier.fillMaxSize().zIndex(2f)) {
            // INFO SECTION
            Box(
                modifier = Modifier
                    .weight(0.45f)
                    .fillMaxWidth()
                    .padding(start = startPadding, top = infoTopPadding),
                contentAlignment = Alignment.TopStart
            ) {
                // Neon Tokyo OS: the focus has gone on to another title: this one's words step back in
                // the frame of the press, and come forward with the new ones; a title slow to come
                // (its facts and picture on their way) is named meanwhile. The Odyssey stood in
                // focus under Home Alone's logo and story (whole-OS critic round 62)
                val wantedNow = instantFocusItem
                val behind = com.lumera.app.os.NeonOs.active && focusedHub == null && wantedNow != null && backdropShown != null &&
                    (backdropShown.id != wantedNow.id || backdropShown.type != wantedNow.type)
                var lateTitle by remember { mutableStateOf<MetaItem?>(null) }
                LaunchedEffect(behind, wantedNow?.id) {
                    lateTitle = null
                    if (behind) { delay(560); lateTitle = wantedNow }
                }
                val heroWords = animateFloatAsState(
                    if (!behind) 1f else if (lateTitle != null) 0f else 0.22f,
                    tween(if (behind) 90 else 140), label = "heroWords"
                )
                if (com.lumera.app.os.NeonOs.active) {
                    val lateWords = animateFloatAsState(if (lateTitle != null) 1f else 0f, tween(if (lateTitle != null) 180 else 90), label = "lateWords")
                    // (kept while it fades)
                    val lastLate = remember { arrayOfNulls<MetaItem>(1) }
                    lateTitle?.let { lastLate[0] = it }
                    lastLate[0]?.let { late ->
                        Column(Modifier.graphicsLayer { alpha = lateWords.value }) {
                            Box(Modifier.width(700.dp).height(90.dp), contentAlignment = Alignment.BottomStart) {
                                NeonText(
                                    text = late.name,
                                    style = NeonType.headline(34.sp, glow = MaterialTheme.colorScheme.primary).themed(),
                                    color = Color.White,
                                    maxLines = 2,
                                    softWrap = true,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                            Spacer(modifier = Modifier.height(10.dp))
                            com.lumera.app.ui.components.osArtCaption(late.type, late.releaseInfo)?.let {
                                Text(it, style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp), color = Color.White.copy(alpha = 0.85f), maxLines = 1)
                            }
                        }
                    }
                }
                // The fades get room around the text, so a glowing title isn't clipped while they run
                AnimatedContent(
                    targetState = if (com.lumera.app.ui.motion.NeonMotion.enabled) (if (focusedHub != null) null else backdropShown) else renderedPreviewItem,
                    transitionSpec = {
                        if (com.lumera.app.ui.motion.NeonMotion.enabled) {
                            // On the backdrop's own curve and time (LayeredFade, 700 ms), so the words
                            // and the picture arrive as one, the old words gone before the new ones read
                            // and from a service's words they wait for those to go: never two layers of text at once
                            // (OS: the words sooner, they are what is read first; the old ones have
                            // stepped back since the press)
                            if (com.lumera.app.os.NeonOs.active) fadeIn(tween(420, delayMillis = 80)).togetherWith(fadeOut(tween(110)))
                            else fadeIn(tween(700, delayMillis = 150)).togetherWith(fadeOut(tween(240)))
                        } else fadeIn(tween(400)).togetherWith(fadeOut(tween(200)))
                    },
                    label = "Info",
                    modifier = Modifier.offset(x = -NeonGlowRoom).graphicsLayer { alpha = heroWords.value }
                ) { item ->
                    if (item != null) {
                        // Hide info content while waiting for TMDB enrichment
                        val itemReady = !state.tmdbEnabled || state.tmdbEnrichedIds.contains("${item.type}:${item.id}")
                        Column(modifier = Modifier.padding(horizontal = NeonGlowRoom).alpha(if (itemReady) 1f else 0f)) {
                            Box(
                                modifier = Modifier
                                    .width(700.dp)
                                    .height(90.dp),
                                contentAlignment = Alignment.BottomStart
                            ) {
                                if (!item.logo.isNullOrEmpty()) {
                                    TitleLogo(
                                        url = item.logo.orEmpty(),
                                        name = item.name,
                                        modifier = Modifier
                                            .widthIn(max = 500.dp)
                                            .heightIn(max = 90.dp),
                                        // (OS: every logo as large to the eye, critic film round 22)
                                        fit = if (com.lumera.app.os.NeonOs.active) HeroLogoFit else null,
                                        fallback = {
                                            NeonText(
                                                text = item.name,
                                                style = NeonType.headline(34.sp, glow = MaterialTheme.colorScheme.primary).themed(),
                                                color = Color.White,
                                                maxLines = 2,
                                                softWrap = true,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.fillMaxWidth()
                                            )
                                        }
                                    )
                                } else {
                                    NeonText(
                                        text = item.name,
                                        style = NeonType.headline(34.sp, glow = MaterialTheme.colorScheme.primary).themed(),
                                        color = Color.White,
                                        maxLines = 2,
                                        softWrap = true,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(10.dp))
                            // Neon Tokyo OS: a film left part way says how much is left, as the
                            // Top Shelf and the Apple TV app do
                            val leftMs = if (com.lumera.app.os.NeonOs.active) remember(item.id, state.history) {
                                state.history.firstOrNull { it.id == item.id && !it.watched && it.duration > 0L && it.position > 60_000L }
                                    ?.let { it.duration - it.position }?.takeIf { it > 60_000L }
                            } else null
                            val leftOf = if (leftMs != null) remember(item.id, state.history) {
                                state.history.firstOrNull { it.id == item.id }?.let { it.position.toFloat() / it.duration }
                            } else null
                            HomeMetaStrip(item = item, leftMs = leftMs, done = leftOf)
                            Spacer(modifier = Modifier.height(10.dp))
                            Synopsis(
                                text = item.description ?: "",
                                maxLines = if (isTopNav || com.lumera.app.os.NeonOs.active) 3 else 4,
                                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp, letterSpacing = 0.sp, lineHeight = 1.2.em),
                                color = Color.White.copy(0.85f),
                                // (Neon Tokyo OS: narrower, so its lines end before the picture
                                // brightens, round 1 measured 3:1 at their ends)
                                modifier = Modifier.width(if (com.lumera.app.os.NeonOs.active) 400.dp else 450.dp)
                            )
                        }
                    }
                }
                AnimatedContent(
                    // Neon Tokyo OS: the service's words leave as soon as the focus does, even while
                    // its scene is still held under the next title's picture
                    targetState = if (com.lumera.app.ui.motion.NeonMotion.enabled && instantFocusItem != null) null else focusedHub,
                    transitionSpec = {
                        if (com.lumera.app.ui.motion.NeonMotion.enabled) fadeIn(tween(400, delayMillis = 240)).togetherWith(fadeOut(tween(150)))
                        else fadeIn(tween(400)).togetherWith(fadeOut(tween(200)))
                    },
                    label = "HubInfo",
                    modifier = Modifier.offset(x = -NeonGlowRoom)
                ) { hub ->
                    if (hub != null && hub.rowId != OsOnTvFocus.ROW_ID) {
                        HubHero(
                            title = hub.title,
                            rowTitle = hub.rowTitle,
                            rowId = hub.rowId,
                            modifier = Modifier.padding(horizontal = NeonGlowRoom)
                        )
                    }
                }
                // Neon Tokyo OS: "On TV now" in focus, the programme it shows (its own layer, on
                // the focus alone: inside the folder words' AnimatedContent it never showed, CI
                // run 663)
                val liveHero = OsOnTvFocus.live?.takeIf { focusedHub?.rowId == OsOnTvFocus.ROW_ID }
                // (the focus gone on to a film whose picture is on its way: the programme's words step
                // back in the frame of the press, as a film's do, critic film round 68)
                val liveWords = animateFloatAsState(if (instantFocusItem == null) 1f else 0.22f, tween(if (instantFocusItem == null) 140 else 90), label = "liveWords")
                androidx.compose.animation.AnimatedVisibility(
                    visible = liveHero != null,
                    enter = fadeIn(tween(320, delayMillis = 120)),
                    exit = fadeOut(tween(150)),
                    modifier = Modifier.offset(x = -NeonGlowRoom)
                ) {
                    val shownLive = liveHero ?: OsOnTvFocus.live
                    if (shownLive != null) OsOnTvHero(shownLive, liveNow, modifier = Modifier.graphicsLayer { alpha = liveWords.value }.padding(horizontal = NeonGlowRoom))
                }
            }

            // LIST SECTION
            Box(modifier = Modifier.weight(0.55f)) {
                CompositionLocalProvider(LocalBringIntoViewSpec provides verticalPivot) {
                    // Use persisted vertical scroll position for instant restoration.
                    // When the continue watching row first appears at index 0, all saved
                    // indices are off by 1 — adjust the initial index to compensate.
                    val verticalListState = rememberLazyListState(
                        initialFirstVisibleItemIndex = verticalScrollPosition.first + historyScrollAdjustment,
                        initialFirstVisibleItemScrollOffset = verticalScrollPosition.second
                    )

                    LaunchedEffect(focusLost) { if (focusLost) verticalListState.scrollToItem(0) }

                    // Global UP key debouncer to prevent accidental navbar navigation
                    val upKeyDebouncer = remember { UpKeyDebouncer() }
                    val dpadRepeatGate = remember {
                        DpadRepeatGate(
                            horizontalRepeatIntervalMs = DPAD_REPEAT_INTERVAL_HORIZONTAL_MS,
                            verticalRepeatIntervalMs = DPAD_REPEAT_INTERVAL_VERTICAL_MS
                        )
                    }

                    PersistLazyListPosition(
                        listState = verticalListState,
                        key = "cinematic_vertical",
                        minOffsetDeltaPx = 36,
                        onPositionChanged = onVerticalScrollChange
                    )

                    // Pre-scroll warmup: compose off-screen row to populate recycler + compile GPU shaders
                    LaunchedEffect(Unit) {
                        withFrameNanos { }
                        val idx = verticalListState.firstVisibleItemIndex
                        val off = verticalListState.firstVisibleItemScrollOffset
                        verticalListState.scrollToItem(idx + 1)
                        verticalListState.scrollToItem(idx, off)
                    }

                    val mixedRow: @Composable (Int, HomeRowItem) -> Unit = { index, item ->
                            when (item) {
                                is HubGroupRow -> {

                                    // Create list state with saved scroll position for this hub row
                                    // Reset when focus was redirected from a removed history item to this first row
                                    val hubKey = "hub_${item.id}"
                                    val resetScroll = historyFocusRedirected && historyItems.isEmpty() && index == 0
                                    val savedHubPosition = if (resetScroll) null else rowScrollPositions[hubKey]
                                    val hubListState = com.lumera.app.ui.motion.rememberRowState(
                                        initialFirstVisibleItemIndex = savedHubPosition?.first ?: 0,
                                        initialFirstVisibleItemScrollOffset = savedHubPosition?.second ?: 0
                                    )

                                    PersistLazyListPosition(
                                        listState = hubListState,
                                        key = "cinematic_$hubKey",
                                        minOffsetDeltaPx = 36,
                                        onPositionChanged = { onScrollPositionChange(hubKey, it) }
                                    )

                                    HubRow(
                                        hubGroup = item,
                                        startPadding = startPadding,
                                        onHubClick = onHubClick,
                                        onFocused = { hubItem, focusKey ->
                                            OsTitleMenu.focused = null
                                            onHubFocus(hubItem)
                                            instantFocusItem = null
                                            displayedItem = null
                                            focusedHub = FocusedHub(
                                                title = hubItem.title,
                                                rowTitle = item.title,
                                                rowId = item.id,
                                                serviceCode = NeonTokyoStarterPack.artCode(hubItem.categoryId, hubItem.title)
                                            )
                                            wrappedOnFocusChange("hub_$focusKey")
                                        },
                                        entryRequester = entryRequester,
                                        drawerRequester = drawerRequester,
                                        locallyFocusedItemId = if (effectiveLastFocusedKey?.startsWith("hub_") == true) effectiveLastFocusedKey else null,
                                        isTopNav = isTopNav,
                                        rowIndex = index,
                                        externalListState = hubListState,
                                        upKeyDebouncer = upKeyDebouncer,
                                        repeatGate = dpadRepeatGate,
                                        isLastRow = index == state.mixedRows.lastIndex,
                                        isFirstRow = historyItems.isEmpty() && index == 0,
                                        isGlobalFocusPresent = effectiveLastFocusedKey != null
                                    )
                                }
                                is CategoryRow -> {
                                    // Create list state with saved scroll position for this row
                                    // Reset when focus was redirected from a removed history item to this first row
                                    val rowKey = item.id
                                    val resetScroll = historyFocusRedirected && historyItems.isEmpty() && index == 0
                                    val savedPosition = if (resetScroll) null else rowScrollPositions[rowKey]

                                    val initialIndex = savedPosition?.first ?: 0
                                    val initialOffset = savedPosition?.second ?: 0

                                    val rowListState = com.lumera.app.ui.motion.rememberRowState(
                                        initialFirstVisibleItemIndex = initialIndex,
                                        initialFirstVisibleItemScrollOffset = initialOffset
                                    )

                                    PersistLazyListPosition(
                                        listState = rowListState,
                                        key = "cinematic_$rowKey",
                                        minOffsetDeltaPx = 36,
                                        onPositionChanged = { onScrollPositionChange(rowKey, it) }
                                    )
                                    
                                    // Lazy pagination: load more items when scrolling near the end
                                    // Use snapshotFlow to avoid reading layoutInfo during composition
                                    val itemId = item.id
                                    // (the size as it is now: the first page's, kept, asked for another page
                                    // at every step right once one had come)
                                    val itemSize by rememberUpdatedState(item.items.size)
                                    LaunchedEffect(rowListState, itemId) {
                                        snapshotFlow {
                                            rowListState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                                        }.collect { lastVisibleIndex ->
                                            if (itemSize > 0 && lastVisibleIndex >= itemSize - 10) {
                                                onLoadMore(itemId)
                                            }
                                        }
                                    }

                                    InfiniteLoopRow(
                                        startPadding = startPadding,
                                        isTopNav = isTopNav,
                                        rowIndex = index,
                                        title = item.title,
                                        items = item.items,
                                        onMovieClick = onMovieClick,
                                        onViewMore = remember(item.title, item.items, item.id, onViewMore) {
                                            { onViewMore(item.title, item.items, item.id) }
                                        },
                                        onFocused = remember(wrappedOnFocusChange) {
                                            { focusItem: MetaItem?, key: String ->
                                                updatePreviewItem(focusItem)
                                                OsTitleMenu.focusedContinues = false
                                                wrappedOnFocusChange(key)
                                            }
                                        },
                                        entryRequester = entryRequester,
                                        drawerRequester = drawerRequester,
                                        locallyFocusedItemId = if (effectiveLastFocusedKey?.startsWith("${index}_") == true) effectiveLastFocusedKey else null,
                                        isGlobalFocusPresent = effectiveLastFocusedKey != null,
                                        isFirstRow = historyItems.isEmpty() && index == 0,
                                        isInfiniteLoopEnabled = item.isInfiniteLoopEnabled,
                                        visibleItemCount = item.visibleItemCount,
                                        isInfiniteScrollingEnabled = item.isInfiniteScrollingEnabled,
                                        externalListState = rowListState,
                                        upKeyDebouncer = upKeyDebouncer,
                                        repeatGate = dpadRepeatGate
                                    )
                                }
                            }
                        }

                    // (the top lists, "#1" on their first poster, by their keys in this list)
                    val rankedRowKeys = remember(state.mixedRows) {
                        state.mixedRows.mapNotNull { r ->
                            (r as? CategoryRow)?.takeIf { row ->
                                row.items.firstOrNull()?.badge?.let { b -> b.startsWith("#") && b.length > 1 && b.drop(1).all { it.isDigit() } } == true
                            }?.let { "row_${it.id}" }
                        }.toSet()
                    }
                    val fadeDensity = androidx.compose.ui.platform.LocalDensity.current
                    // (under the row's name, 18 dp over its posters, and gone at their top)
                    val rankFadeFromPx = with(fadeDensity) { 26.dp.toPx() }
                    val rankFadeGonePx = with(fadeDensity) { 40.dp.toPx() }
                    val defaultFadePx = with(fadeDensity) { 64.dp.toPx() }
                    LazyColumn(
                        state = verticalListState,
                        modifier = Modifier
                            .fillMaxSize() // Focus managed by items
                            // Neon Tokyo OS: the foot of a row scrolled up under the hero melts away
                            // rather than showing as a strip of poster edges under the words. Only the
                            // list's top edge: the row in focus sits just under it, and its heading
                            // (some 17 dp down) stays whole
                            // (8 dp, the list's own top room and a little: over 15 dp it caught the
                            // tops of the focused row's heading, critic film round 12)
                            .osTopFade(8.dp, clear = 0f) { verticalListState.firstVisibleItemIndex > 0 || verticalListState.firstVisibleItemScrollOffset > 0 }
                            // ...and the next row's heading at the frame's foot melts into it, a hint of
                            // more below rather than a bare heading under the title-safe line (critic
                            // film round 18)
                            // (64 dp: under the short On TV now row the next row's posters peeked
                            // up and ended near the bezel through a 40 dp fade, critic film round 63)
                            // (a top list peeking there: its head alone, the posters gone before
                            // their numerals would show, as under the poster rows: four poster tops
                            // stood in from the head with gaps where the numbers were, critic film
                            // round 64)
                            .osBottomFade(64.dp, on = { verticalListState.canScrollForward }, band = {
                                val info = verticalListState.layoutInfo
                                val last = info.visibleItemsInfo.lastOrNull()
                                if (last == null || last.key.toString() !in rankedRowKeys || last.offset + last.size <= info.viewportEndOffset) null
                                else {
                                    val top = (last.offset + info.beforeContentPadding).toFloat()
                                    val from = top + rankFadeFromPx
                                    val tall = (info.viewportEndOffset + info.beforeContentPadding).toFloat()
                                    if (from >= tall - defaultFadePx) null else from to (top + rankFadeGonePx)
                                }
                            }),
                        contentPadding = PaddingValues(top = 5.dp, bottom = 400.dp),
                        // (Neon Tokyo OS: some 28 dp between the poster in focus and the next row's
                        // heading; at -12 the heading sat 4 dp under the lifted poster, critic round 2)
                        verticalArrangement = Arrangement.spacedBy(if (com.lumera.app.os.NeonOs.active) 6.dp else (-12).dp)
                    ) {
                        if (historyItems.isNotEmpty()) {
                            item(key = "history_header", contentType = "row") {
                                // Reset scroll position when focus was redirected (cleared item removed)
                                val savedPosition = if (historyFocusRedirected) Pair(0, 0)
                                    else rowScrollPositions["history"] ?: Pair(0, 0)
                                val historyRowState = com.lumera.app.ui.motion.rememberRowState(
                                    initialFirstVisibleItemIndex = savedPosition.first,
                                    initialFirstVisibleItemScrollOffset = savedPosition.second
                                )

                                PersistLazyListPosition(
                                    listState = historyRowState,
                                    key = "cinematic_history",
                                    minOffsetDeltaPx = 36,
                                    onPositionChanged = { onScrollPositionChange("history", it) }
                                )

                                InfiniteLoopRow(
                                    startPadding = startPadding,
                                    isTopNav = isTopNav,
                                    rowIndex = -1,
                                    title = "Continue Watching",
                                    items = historyItems,
                                    onMovieClick = onMovieClick,
                                    onViewMore = { onViewMore("Continue Watching", historyItems, "") },
                                    onFocused = remember(wrappedOnFocusChange) {
                                        { item: MetaItem?, key: String ->
                                            updatePreviewItem(item)
                                            OsTitleMenu.focusedContinues = true
                                            wrappedOnFocusChange(key)
                                        }
                                    },
                                    entryRequester = entryRequester,
                                    drawerRequester = drawerRequester,
                                    locallyFocusedItemId = if (effectiveLastFocusedKey?.startsWith("-1_") == true) effectiveLastFocusedKey else null,
                                    isGlobalFocusPresent = effectiveLastFocusedKey != null,
                                    isFirstRow = true,
                                    isInfiniteLoopEnabled = false,
                                    visibleItemCount = 15,
                                    isInfiniteScrollingEnabled = true,
                                    externalListState = historyRowState,
                                    upKeyDebouncer = upKeyDebouncer,
                                    repeatGate = dpadRepeatGate,
                                    isLandscapeCards = isLandscapeContinueWatching,
                                    enrichedItems = state.enrichedMeta,
                                    rowHeight = if (isLandscapeContinueWatching) 140.dp else 210.dp
                                )
                            }
                        }

                        itemsIndexed(
                            items = if (onTvNow.isEmpty()) state.mixedRows else state.mixedRows.take(1),
                            key = { _, item -> 
                                when(item) {
                                    is HubGroupRow -> "hub_row_${item.id}"
                                    is CategoryRow -> "row_${item.id}"
                                    else -> "unknown_${item.id}"
                                }
                            },
                            contentType = { _, item -> 
                                when(item) {
                                    is HubGroupRow -> "hub_row"
                                    is CategoryRow -> "row"
                                    else -> "unknown"
                                }
                            }
                        ) { index, item -> mixedRow(index, item) }
                        // Neon Tokyo OS: "On TV now" after the first row, what is on across the
                        // household's channels (critic film round 36)
                        if (onTvNow.isNotEmpty()) {
                            item(key = OsOnTvFocus.ROW_ID, contentType = "os_on_tv") {
                                OsOnTvNowRow(
                                    list = onTvNow,
                                    startPadding = startPadding,
                                    drawerRequester = drawerRequester,
                                    now = liveNow,
                                    // (come back to while it had the focus, from a channel or a
                                    // film gone to the corner: it has it again. Kept nowhere, the
                                    // focus fell to the profile with the menu open, critic film
                                    // round 67)
                                    entry = entryRequester.takeIf { effectiveLastFocusedKey == OsOnTvFocus.ROW_ID },
                                    onFocused = { l ->
                                        focusLost = false
                                        wrappedOnFocusChange(OsOnTvFocus.ROW_ID)
                                        OsTitleMenu.focused = null
                                        instantFocusItem = null
                                        displayedItem = null
                                        OsOnTvFocus.live = l
                                        focusedHub = FocusedHub(title = l.show.title, rowTitle = "On TV now", rowId = OsOnTvFocus.ROW_ID, serviceCode = null)
                                    },
                                    onTune = { l -> com.lumera.app.livetv.LiveTv.want(l.channel.id) }
                                )
                                // (the next row's head where every row's stands at the foot: under this
                                // short one it came 120 px early, over nothing, critic film round 66)
                                Spacer(Modifier.height(64.dp))
                            }
                            itemsIndexed(
                                items = state.mixedRows.drop(1),
                                key = { _, item -> 
                                when(item) {
                                    is HubGroupRow -> "hub_row_${item.id}"
                                    is CategoryRow -> "row_${item.id}"
                                    else -> "unknown_${item.id}"
                                }
                            },
                            contentType = { _, item -> 
                                when(item) {
                                    is HubGroupRow -> "hub_row"
                                    is CategoryRow -> "row"
                                    else -> "unknown"
                                }
                            }
                            ) { index, item -> mixedRow(index + 1, item) }
                        }
                    }
                }
                // Neon Tokyo OS: a poster scrolled past the start goes away under a soft shade, so it
                // never shows through beside the menu rail
                if (com.lumera.app.ui.motion.NeonMotion.enabled && !isTopNav) {
                    val shade = androidx.compose.material3.MaterialTheme.colorScheme.background
                    Spacer(
                        Modifier
                            .align(Alignment.CenterStart)
                            .fillMaxHeight()
                            .width(startPadding - 4.dp)
                            .zIndex(3f)
                            // Its top edge fades in too, so it never shows as a band under the hero
                            .graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }
                            .drawWithContent {
                                drawContent()
                                drawRect(Brush.verticalGradient(0f to Color.Transparent, 0.34f to Color.Black), blendMode = androidx.compose.ui.graphics.BlendMode.DstIn)
                            }
                            .background(
                                // (easing away over half its width: whole to three quarters and gone at
                                // the end, it stood beside the rows as a box, critic film round 66)
                                Brush.horizontalGradient(
                                    0f to shade, 0.42f to shade.copy(alpha = 0.96f), 0.62f to shade.copy(alpha = 0.78f),
                                    0.8f to shade.copy(alpha = 0.42f), 0.92f to shade.copy(alpha = 0.12f), 1f to shade.copy(alpha = 0f)
                                )
                            )
                    )
                }
            }
        }
    }
}

/** A folder card in focus, for the hero: its title, its row's title and id, and its service's or genre's scene if it has one. */
private data class FocusedHub(val title: String, val rowTitle: String, val rowId: String, val serviceCode: String?)

/**
 * Redirect the saved continue-watching focus key when the row has changed since navigation:
 * 1. Item removed (progress cleared) → focus first remaining item, or first regular row
 * 2. Item reordered (e.g. resumed playback bumped it to front) → update to new index
 */
private fun resolveEffectiveFocusKey(
    lastFocusedKey: String?,
    historyItems: List<MetaItem>
): String? {
    if (lastFocusedKey == null || !lastFocusedKey.startsWith("-1_")) return lastFocusedKey

    val firstSep = lastFocusedKey.indexOf('_')
    if (firstSep < 0) return lastFocusedKey
    val remainder = lastFocusedKey.substring(firstSep + 1)
    val itemId = remainder.substringBeforeLast("_")
    val savedIndex = remainder.substringAfterLast("_").toIntOrNull()

    val currentIndex = historyItems.indexOfFirst { it.id == itemId }

    if (currentIndex < 0) {
        // Item was removed: redirect to first remaining item, or null (first regular row gets focus)
        return if (historyItems.isNotEmpty()) {
            "-1_${historyItems.first().id}_0"
        } else {
            null
        }
    }

    // Item exists but moved position (e.g. became most-recently-watched after playback)
    if (savedIndex != null && currentIndex != savedIndex) {
        return "-1_${itemId}_${currentIndex}"
    }

    return lastFocusedKey
}

private fun resolveCinematicPreviewItem(
    lastFocusedKey: String?,
    mixedRows: List<HomeRowItem>,
    historyItems: List<MetaItem>
): MetaItem? {
    if (lastFocusedKey.isNullOrEmpty()) return null
    if (lastFocusedKey.startsWith("hub_") || lastFocusedKey.startsWith("hero_")) return null

    val firstSeparator = lastFocusedKey.indexOf('_')
    if (firstSeparator <= 0) return null

    val rowToken = lastFocusedKey.substring(0, firstSeparator)
    val itemToken = lastFocusedKey.substring(firstSeparator + 1).substringBeforeLast("_")
    if (itemToken.isEmpty() || itemToken == "viewmore") return null

    if (rowToken == "-1") {
        return historyItems.firstOrNull { it.id == itemToken }
    }

    val rowIndex = rowToken.toIntOrNull() ?: return null
    val row = mixedRows.getOrNull(rowIndex) as? CategoryRow ?: return null
    return row.items.firstOrNull { it.id == itemToken }
}

private fun buildContinueWatchingItems(
    history: List<WatchHistoryEntity>,
    seriesNextUp: List<com.lumera.app.data.model.SeriesNextUpEntity> = emptyList()
): List<MetaItem> = com.lumera.app.domain.continueWatching(history, seriesNextUp).map { entry ->
    MetaItem(
        id = entry.id,
        type = entry.type,
        name = entry.name,
        poster = entry.poster,
        background = entry.background,
        logo = entry.logo,
        progress = entry.progress,
        hasNewEpisode = entry.hasNewEpisode
    )
}

private fun resolveLatestPreviewItem(
    current: MetaItem?,
    state: HomeViewModel.HomeState,
    historyItems: List<MetaItem>
): MetaItem? {
    val item = current ?: return null

    // Check enriched metadata cache (handles items not in any category row, e.g. from search)
    val enriched = state.enrichedMeta["${item.type}:${item.id}"]
    if (enriched != null && !enriched.logo.isNullOrEmpty()) return enriched

    val fromHistory = historyItems.firstOrNull { it.type == item.type && it.id == item.id }
    if (fromHistory != null && !fromHistory.logo.isNullOrEmpty()) return fromHistory

    val fromHero = state.heroRow?.items?.firstOrNull { it.type == item.type && it.id == item.id }
    if (fromHero != null && !fromHero.logo.isNullOrEmpty()) return fromHero

    val fromRows = state.mixedRows
        .asSequence()
        .filterIsInstance<CategoryRow>()
        .flatMap { row -> row.items.asSequence() }
        .firstOrNull { it.type == item.type && it.id == item.id }
    if (fromRows != null && !fromRows.logo.isNullOrEmpty()) return fromRows

    return item
}

@OptIn(ExperimentalTvMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun SimpleLayout(
    startPadding: androidx.compose.ui.unit.Dp,
    isTopNav: Boolean,
    state: HomeViewModel.HomeState,
    heroItems: List<MetaItem> = emptyList(),
    heroAutoScrollSeconds: Int = 0,
    onMovieClick: (MetaItem) -> Unit,
    onViewMore: (String, List<MetaItem>, String) -> Unit,
    onHubClick: (com.lumera.app.domain.HubItem) -> Unit,
    /** The title in focus, for what is read ahead of OK (the shown ones, fifteen at a time, are not it). */
    onTitleFocus: (MetaItem) -> Unit,
    onHubFocus: (com.lumera.app.domain.HubItem) -> Unit,
    onLoadMore: (String) -> Unit,
    entryRequester: FocusRequester,
    drawerRequester: FocusRequester,
    lastFocusedKey: String?,
    rowScrollPositions: Map<String, Pair<Int, Int>>,
    verticalScrollPosition: Pair<Int, Int>,
    historyScrollAdjustment: Int,
    onFocusChange: (String) -> Unit,
    onScrollPositionChange: (String, Pair<Int, Int>) -> Unit,
    onVerticalScrollChange: (Pair<Int, Int>) -> Unit,
    onHeroItemVisible: (MetaItem) -> Unit,
    isLandscapeContinueWatching: Boolean = false
) {
    var hasRequestedFocus by remember { mutableStateOf(false) }
    // Stable key: only rebuild when items/order/watched-state change, not when images update
    val historyKey = remember(state.history) {
        state.history.map { "${it.id}:${it.watched}:${it.lastWatched}:${it.poster != null}" }
    }
    val nextUpKey = remember(state.seriesNextUp) {
        state.seriesNextUp.map { "${it.seriesId}:${it.isComplete}:${it.nextSeason}:${it.nextEpisode}:${it.updatedAt}:${it.poster != null}" }
    }
    val historyItems = remember(historyKey, nextUpKey) {
        buildContinueWatchingItems(state.history, state.seriesNextUp)
    }

    // Proactive metadata fetch for continue watching cards (posters + landscape)
    LaunchedEffect(historyItems) {
        historyItems.take(15).forEach { item -> onHeroItemVisible(item) }
    }

    // Redirect stale continue-watching focus key after progress was cleared
    val effectiveLastFocusedKey = remember(lastFocusedKey, historyItems) {
        resolveEffectiveFocusKey(lastFocusedKey, historyItems)
    }
    val historyFocusRedirected = effectiveLastFocusedKey != lastFocusedKey

    // Global UP key debouncer to prevent accidental navbar navigation
    val upKeyDebouncer = remember { UpKeyDebouncer() }
    val dpadRepeatGate = remember {
        DpadRepeatGate(
            horizontalRepeatIntervalMs = DPAD_REPEAT_INTERVAL_HORIZONTAL_MS,
            verticalRepeatIntervalMs = DPAD_REPEAT_INTERVAL_VERTICAL_MS
        )
    }
    // Focus requester for the first row's pivot item (used by hero carousel DOWN key)
    val firstRowPivotRequester = remember { FocusRequester() }

    LaunchedEffect(state.rows, historyItems) {
        if (!hasRequestedFocus && (state.rows.isNotEmpty() || historyItems.isNotEmpty())) {
            if (com.lumera.app.os.NeonOs.active) com.lumera.app.os.OsFocus.whenThere(entryRequester) else {
                delay(100)
                entryRequester.requestFocus()
            }
            hasRequestedFocus = true
        }
    }

    // Smooth vertical scrolling pivot for Simple layout
    val density = LocalDensity.current

    // Skip vertical scroll on restoration (when we have a saved focus key)
    val isVerticalRestoration = effectiveLastFocusedKey != null
    var skipVerticalScroll by remember { mutableStateOf(isVerticalRestoration) }

    // Reset skip flag after restoration is complete
    LaunchedEffect(isVerticalRestoration) {
        if (isVerticalRestoration) {
            delay(300)
            skipVerticalScroll = false
        }
    }

    val verticalPivotPx = remember(density, isTopNav) { with(density) { (if (isTopNav) 91.dp else 71.dp).toPx() } }

    val verticalPivot = remember(verticalPivotPx) {
        FocusPivotSpec(
            customOffset = verticalPivotPx,
            skipScrollProvider = { skipVerticalScroll },
            stiffnessProvider = { com.lumera.app.ui.motion.Glide.stiffness() }
        )
    }

    // Wrap onFocusChange to track timing for vertical dynamic stiffness
    val wrappedOnFocusChange: (String) -> Unit = remember(onFocusChange) {
        { key ->
            onFocusChange(key)
        }
    }
    
    CompositionLocalProvider(LocalBringIntoViewSpec provides verticalPivot) {
        // Use persisted vertical scroll position for instant restoration.
        // When the continue watching row first appears at index 0, all saved
        // indices are off by 1 — adjust the initial index to compensate.
        val verticalListState = rememberLazyListState(
            initialFirstVisibleItemIndex = verticalScrollPosition.first + historyScrollAdjustment,
            initialFirstVisibleItemScrollOffset = verticalScrollPosition.second
        )

        PersistLazyListPosition(
            listState = verticalListState,
            key = "simple_vertical",
            minOffsetDeltaPx = 36,
            onPositionChanged = onVerticalScrollChange
        )

        // Pre-scroll warmup: compose off-screen row to populate recycler + compile GPU shaders
        LaunchedEffect(Unit) {
            withFrameNanos { }
            val idx = verticalListState.firstVisibleItemIndex
            val off = verticalListState.firstVisibleItemScrollOffset
            verticalListState.scrollToItem(idx + 1)
            verticalListState.scrollToItem(idx, off)
        }

        LazyColumn(
            state = verticalListState,
            modifier = Modifier.fillMaxSize(), // Focus managed by items
            contentPadding = PaddingValues(top = if (heroItems.isNotEmpty()) 0.dp else if (isTopNav) 60.dp else 40.dp, bottom = 0.dp),
            verticalArrangement = Arrangement.spacedBy(15.dp)
        ) {
            if (heroItems.isNotEmpty()) {
                item(key = "hero_carousel") {
                    HeroCarousel(
                        items = heroItems,
                        autoScrollSeconds = heroAutoScrollSeconds,
                        onItemClick = onMovieClick,
                        startPadding = startPadding,
                        onFocusChange = { wrappedOnFocusChange("hero_$it") },
                        onCurrentItemVisible = onHeroItemVisible,
                        entryRequester = if (effectiveLastFocusedKey == null || effectiveLastFocusedKey.startsWith("hero_")) entryRequester else null,
                        drawerRequester = drawerRequester,
                        isFirstItem = true,
                        isTopNav = isTopNav,
                        upKeyDebouncer = upKeyDebouncer,
                        repeatGate = dpadRepeatGate,
                        onNavigateDown = { firstRowPivotRequester.requestFocus() },
                        restoreItemId = if (effectiveLastFocusedKey?.startsWith("hero_") == true) effectiveLastFocusedKey.removePrefix("hero_") else null,
                        tmdbEnabled = state.tmdbEnabled,
                        tmdbEnrichedIds = state.tmdbEnrichedIds
                    )
                }
            }

            if (historyItems.isNotEmpty()) {
                item(key = "simple_history_header", contentType = "row") {
                    // Reset scroll position when focus was redirected (cleared item removed)
                    val savedPosition = if (historyFocusRedirected) Pair(0, 0)
                        else rowScrollPositions["history"] ?: Pair(0, 0)
                    val historyRowState = com.lumera.app.ui.motion.rememberRowState(
                        initialFirstVisibleItemIndex = savedPosition.first,
                        initialFirstVisibleItemScrollOffset = savedPosition.second
                    )

                    PersistLazyListPosition(
                        listState = historyRowState,
                        key = "simple_history",
                        minOffsetDeltaPx = 36,
                        onPositionChanged = { onScrollPositionChange("history", it) }
                    )

                    InfiniteLoopRow(
                        startPadding = startPadding,
                        isTopNav = isTopNav,
                        rowIndex = -1,
                        title = "Continue Watching",
                        items = historyItems,
                        onMovieClick = onMovieClick,
                        onViewMore = { onViewMore("Continue Watching", historyItems, "") },
                        onFocused = remember(wrappedOnFocusChange) {
                            { item: MetaItem?, key: String ->
                                OsTitleMenu.focused = item
                                item?.let(onTitleFocus)
                                OsTitleMenu.focusedContinues = true
                                wrappedOnFocusChange(key)
                            }
                        },
                        entryRequester = entryRequester,
                        drawerRequester = drawerRequester,
                        locallyFocusedItemId = if (effectiveLastFocusedKey?.startsWith("-1_") == true) effectiveLastFocusedKey else null,
                        isGlobalFocusPresent = effectiveLastFocusedKey != null,
                        isFirstRow = heroItems.isEmpty(),
                        isInfiniteLoopEnabled = false,
                        visibleItemCount = 15,
                        isInfiniteScrollingEnabled = true,
                        externalListState = historyRowState,
                        upKeyDebouncer = upKeyDebouncer,
                        repeatGate = dpadRepeatGate,
                        pivotFocusRequester = if (heroItems.isNotEmpty()) firstRowPivotRequester else null,
                        isLandscapeCards = isLandscapeContinueWatching,
                        enrichedItems = state.enrichedMeta,
                        rowHeight = if (isLandscapeContinueWatching) 140.dp else 210.dp
                    )
                }
            }

            itemsIndexed(
                items = state.mixedRows,
                key = { _, item -> 
                    when(item) {
                        is HubGroupRow -> "simple_hub_${item.id}"
                        is CategoryRow -> "simple_row_${item.id}"
                        else -> "simple_unknown_${item.id}"
                    }
                },
                contentType = { _, item -> 
                    when(item) {
                        is HubGroupRow -> "hub_row"
                        is CategoryRow -> "row"
                        else -> "unknown"
                    }
                }
            ) { rowIndex, item ->
                when (item) {
                    is HubGroupRow -> {

                        // Create list state with saved scroll position for this hub row
                        // Reset when focus was redirected from a removed history item to this first row
                        val hubKey = "hub_${item.id}"
                        val resetScroll = historyFocusRedirected && historyItems.isEmpty() && rowIndex == 0
                        val savedHubPosition = if (resetScroll) null else rowScrollPositions[hubKey]
                        val hubListState = com.lumera.app.ui.motion.rememberRowState(
                            initialFirstVisibleItemIndex = savedHubPosition?.first ?: 0,
                            initialFirstVisibleItemScrollOffset = savedHubPosition?.second ?: 0
                        )

                        PersistLazyListPosition(
                            listState = hubListState,
                            key = "simple_$hubKey",
                            minOffsetDeltaPx = 36,
                            onPositionChanged = { onScrollPositionChange(hubKey, it) }
                        )

                        HubRow(
                            hubGroup = item,
                            startPadding = startPadding,
                            onHubClick = onHubClick,
                            onFocused = { hubItem, focusKey ->
                                OsTitleMenu.focused = null
                                onHubFocus(hubItem)
                                wrappedOnFocusChange("hub_$focusKey")
                            },
                            entryRequester = entryRequester,
                            drawerRequester = drawerRequester,
                            locallyFocusedItemId = if (effectiveLastFocusedKey?.startsWith("hub_") == true) effectiveLastFocusedKey else null,
                            isTopNav = isTopNav,
                            rowIndex = rowIndex,
                            isFirstRow = heroItems.isEmpty() && historyItems.isEmpty() && rowIndex == 0, // Only steal focus if no hero/history row
                            externalListState = hubListState,
                            upKeyDebouncer = upKeyDebouncer,
                            repeatGate = dpadRepeatGate,
                            isLastRow = rowIndex == state.mixedRows.lastIndex,
                            pivotFocusRequester = if (heroItems.isNotEmpty() && historyItems.isEmpty() && rowIndex == 0) firstRowPivotRequester else null,
                            isGlobalFocusPresent = effectiveLastFocusedKey != null
                        )
                    }
                    is CategoryRow -> {
                        // Create list state with saved scroll position for this row
                        // Reset when focus was redirected from a removed history item to this first row
                        val rowKey = item.id
                        val resetScroll = historyFocusRedirected && historyItems.isEmpty() && rowIndex == 0
                        val savedPosition = if (resetScroll) null else rowScrollPositions[rowKey]

                        val initialIndex = savedPosition?.first ?: 0
                        val initialOffset = savedPosition?.second ?: 0

                        val rowListState = com.lumera.app.ui.motion.rememberRowState(
                            initialFirstVisibleItemIndex = initialIndex,
                            initialFirstVisibleItemScrollOffset = initialOffset
                        )

                        PersistLazyListPosition(
                            listState = rowListState,
                            key = "simple_$rowKey",
                            minOffsetDeltaPx = 36,
                            onPositionChanged = { onScrollPositionChange(rowKey, it) }
                        )
                        
                        // Lazy pagination: load more items when scrolling near the end
                        // Use snapshotFlow to avoid reading layoutInfo during composition
                        val itemId = item.id
                        val itemSize by rememberUpdatedState(item.items.size)
                        LaunchedEffect(rowListState, itemId) {
                            snapshotFlow {
                                rowListState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                            }.collect { lastVisibleIndex ->
                                if (itemSize > 0 && lastVisibleIndex >= itemSize - 10) {
                                    onLoadMore(itemId)
                                }
                            }
                        }
                        
                        // Custom row height: 193dp for last row in Top Nav, 210dp standard
                        val rowHeight = if (isTopNav && rowIndex == state.mixedRows.lastIndex) 193.dp else 210.dp

                        // STABILIZE LAMBDAS:
                        // These specific lambda instances must remain referentially equal
                        // across recompositions to allow InfiniteLoopRow to skip logic.
                        val onRowViewMore = remember(item.items, item.title, item.id, onViewMore) {
                            { onViewMore(item.title, item.items, item.id) }
                        }
                        
                        val onRowFocused = remember(wrappedOnFocusChange) {
                            { item: MetaItem?, key: String ->
                                OsTitleMenu.focused = item
                                item?.let(onTitleFocus)
                                OsTitleMenu.focusedContinues = false
                                wrappedOnFocusChange(key)
                            }
                        }

                        InfiniteLoopRow(
                            startPadding = startPadding,
                            isTopNav = isTopNav,
                            rowIndex = rowIndex,
                            title = item.title,
                            items = item.items,
                            onMovieClick = onMovieClick,
                            onViewMore = onRowViewMore,
                            onFocused = onRowFocused,
                            entryRequester = entryRequester,
                            drawerRequester = drawerRequester,
                            locallyFocusedItemId = if (effectiveLastFocusedKey?.startsWith("${rowIndex}_") == true) effectiveLastFocusedKey else null,
                            isGlobalFocusPresent = effectiveLastFocusedKey != null,
                            isFirstRow = heroItems.isEmpty() && historyItems.isEmpty() && rowIndex == 0,
                            isInfiniteLoopEnabled = item.isInfiniteLoopEnabled,
                            visibleItemCount = item.visibleItemCount,
                            isInfiniteScrollingEnabled = item.isInfiniteScrollingEnabled,
                            externalListState = rowListState,
                            rowHeight = rowHeight,
                            upKeyDebouncer = upKeyDebouncer,
                            repeatGate = dpadRepeatGate,
                            pivotFocusRequester = if (heroItems.isNotEmpty() && historyItems.isEmpty() && rowIndex == 0) firstRowPivotRequester else null
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PersistLazyListPosition(
    listState: androidx.compose.foundation.lazy.LazyListState,
    key: String,
    minOffsetDeltaPx: Int = 32,
    onPositionChanged: (Pair<Int, Int>) -> Unit
) {
    var lastIndex by remember(key, listState) { mutableIntStateOf(Int.MIN_VALUE) }
    var lastOffset by remember(key, listState) { mutableIntStateOf(Int.MIN_VALUE) }

    LaunchedEffect(key, listState) {
        snapshotFlow {
            Pair(listState.firstVisibleItemIndex, listState.firstVisibleItemScrollOffset)
        }.collect { (index, offset) ->
            val shouldEmit =
                lastIndex == Int.MIN_VALUE ||
                    index != lastIndex ||
                    kotlin.math.abs(offset - lastOffset) >= minOffsetDeltaPx

            if (shouldEmit) {
                lastIndex = index
                lastOffset = offset
                onPositionChanged(Pair(index, offset))
            }
        }
    }

    DisposableEffect(key, listState) {
        onDispose {
            val finalIndex = listState.firstVisibleItemIndex
            val finalOffset = listState.firstVisibleItemScrollOffset
            if (finalIndex != lastIndex || finalOffset != lastOffset) {
                onPositionChanged(Pair(finalIndex, finalOffset))
            }
        }
    }
}

/**
 * The item whose backdrop should show: the next one takes over once its picture is decoded and in
 * memory. It used to fade in while still loading, so the old one went away over an empty frame and
 * the hero blinked to the bare background.
 */
/** Neon Tokyo OS: the title the film app's hero showed last, for a hero that never opens empty. */
private object HeroMemory { @Volatile var last: MetaItem? = null }

@Composable
internal fun rememberBackdropReady(item: MetaItem?, hold: Boolean = false): MetaItem? {
    val context = LocalContext.current
    // Neon Tokyo OS: back from a title's page, the hero opens on the picture it showed last
    // instead of an empty frame while the focus finds its way back
    var ready by remember { mutableStateOf(item ?: if (com.lumera.app.ui.motion.NeonMotion.enabled) HeroMemory.last else null) }
    if (com.lumera.app.ui.motion.NeonMotion.enabled) ready?.let { HeroMemory.last = it }
    LaunchedEffect(item, hold) {
        val next = item
        val os = com.lumera.app.ui.motion.NeonMotion.enabled
        // Neon Tokyo OS: while a streaming service's scene covers the hero, the last picture
        // stays underneath, so leaving the service never uncovers an empty frame
        if (next == null && os && hold) return@LaunchedEffect
        // Neon Tokyo OS: the hero is never cleared while the next title's details are on their
        // way; the last one stays unless nothing comes for a while
        if (next == null && os && ready != null) {
            delay(1_500)
            ready = null
            return@LaunchedEffect
        }
        if (next != null) {
            val request = backdropRequest(context, next.background, next.poster)?.request
            kotlinx.coroutines.withTimeoutOrNull(1_500) {
                val loader = coil.Coil.imageLoader(context)
                // Neon Tokyo OS: the title logo loads with the picture, so all of it comes in at once
                val logo = if (os) next.logo?.takeIf { it.isNotBlank() }?.let { url ->
                    launch { loader.execute(com.lumera.app.ui.components.logoRequest(context, url)) }
                } else null
                if (request != null) loader.execute(request)
                logo?.join()
            }
        }
        ready = next
    }
    return ready
}

@Composable
fun CinematicBackground(item: MetaItem?, motion: (@Composable (Modifier) -> Unit)? = null) {
    // Use the theme's actual background color
    val backgroundColor = androidx.compose.material3.MaterialTheme.colorScheme.background
    // Glass themes paint a picture behind the page, so the backdrop fades out instead of into a colour
    val glass = com.lumera.app.ui.theme.isGlass

    Box(modifier = Modifier.fillMaxSize().zIndex(0f)) {
        Box(modifier = Modifier.align(Alignment.TopEnd).fillMaxWidth(0.65f).fillMaxHeight(0.65f)) {
            // The next backdrop fades in over the one showing, alpha applied per draw, and the
            // fades and grain are drawn once over both: a focus change no longer composites two
            // offscreen copies of the whole hero for 0.7 s on the TV's GPU
            val context = LocalContext.current
            // [item] is already the one whose picture is in memory (rememberBackdropReady)
            val ready = item
            com.lumera.app.ui.motion.LayeredFade(
                target = ready,
                durationMs = 700,
                modifier = Modifier.fillMaxSize().then(if (glass) Modifier.backdropFades(backgroundColor, mask = true) else Modifier)
            ) { currentItem, alpha ->
                val backdrop = remember(currentItem.background, currentItem.poster) {
                    backdropRequest(context, currentItem.background, currentItem.poster)
                }
                val wash = if (backdrop?.wash == true) 0.7f else 1f
                AsyncImage(
                    model = backdrop?.request,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .fadeLayer { alpha() * wash }
                )
            }
            // (the title's trailer over its picture, under the same fades, OS on the box only)
            motion?.invoke(Modifier.fillMaxSize().then(if (glass) Modifier.backdropFades(backgroundColor, mask = true) else Modifier))
            val presence = com.lumera.app.ui.motion.rememberFadePresence(ready)
            Box(Modifier.fillMaxSize().fadeLayer(presence)) {
                if (!glass) Spacer(modifier = Modifier.fillMaxSize().backdropFades(backgroundColor))
                // Neon Tokyo OS on a glass look: the picture only fades out onto the look there,
                // so a pool of night lies under where the words run (the synopsis ended on the bright
                // picture at about 3:1 in Midnight, Ice and Ember, critic round 1)
                if (glass && com.lumera.app.os.NeonOs.active) Spacer(
                    Modifier.fillMaxSize().drawBehind {
                        // an ellipse round the picture's left edge, reaching out over the words
                        // left of it too, flat enough to end inside the picture's foot
                        val c = Offset(0f, size.height * 0.42f)
                        scale(1f, 0.6f, pivot = c) {
                            drawRect(
                                Brush.radialGradient(
                                    0f to Color(0xFF050B1E).copy(alpha = 0.62f),
                                    0.55f to Color(0xFF050B1E).copy(alpha = 0.3f),
                                    1f to Color.Transparent,
                                    center = c,
                                    radius = size.width * 0.5f
                                ),
                                topLeft = Offset(-size.width * 0.5f, c.y - size.width * 0.5f),
                                size = androidx.compose.ui.geometry.Size(size.width, size.width)
                            )
                        }
                    }
                )
                com.lumera.app.ui.components.NoiseOverlay()
            }
        }
    }
}

/**
 * The fades over a hero backdrop, which sits at the top right of the screen. Only the left
 * and bottom edges fade, into the page and the rows; the left fade reaches past the end of
 * the description, and a soft shade sits where the title and text are, so lettering in a
 * backdrop stays behind the title.
 */
internal fun Modifier.backdropFades(backgroundColor: Color, mask: Boolean = false): Modifier =
    (if (mask) graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen } else this)
        .drawWithCache {
    // As a mask the picture itself fades out, onto whatever backdrop the theme paints behind it
    fun shade(a: Float) = if (mask) Color.Black.copy(alpha = 1f - a) else backgroundColor.copy(alpha = a)
    val blend = if (mask) androidx.compose.ui.graphics.BlendMode.DstIn else androidx.compose.ui.graphics.BlendMode.SrcOver
    val leftFade = Brush.horizontalGradient(
        colorStops = arrayOf(
            0.0f to shade(1f),
            0.1f to shade(0.96f),
            0.25f to shade(0.88f),
            0.4f to shade(0.74f),
            0.55f to shade(0.54f),
            0.7f to shade(0.32f),
            0.85f to shade(0.12f),
            1.0f to shade(0f)
        ),
        startX = 0f,
        // (Neon Tokyo OS, as a mask over a look's coloured night: the picture comes in whole a
        // little sooner, so a face in it keeps its own colour instead of the look's, critic round 0
        // saw Aurora's green on it)
        endX = size.width * if (mask && com.lumera.app.os.NeonOs.active) 0.6f else 0.7f
    )
    val bottomFade = Brush.verticalGradient(
        colorStops = arrayOf(
            0.0f to shade(0f),
            0.2f to shade(0.05f),
            0.35f to shade(0.15f),
            0.45f to shade(0.25f),
            0.55f to shade(0.38f),
            0.65f to shade(0.52f),
            0.75f to shade(0.68f),
            0.85f to shade(0.82f),
            0.92f to shade(0.92f),
            1.0f to shade(1f)
        )
    )
    val textShade = Brush.radialGradient(
        colorStops = arrayOf(
            0.0f to shade(0.7f),
            0.55f to shade(0.34f),
            1.0f to shade(0f)
        ),
        center = Offset(0f, size.height * 0.4f),
        radius = size.width * 0.6f
    )
    onDrawWithContent {
        drawContent()
        drawRect(brush = leftFade, blendMode = blend)
        drawRect(brush = bottomFade, blendMode = blend)
        drawRect(brush = textShade, blendMode = blend)
    }
}

@Composable
fun Badge(text: String, color: Color, textColor: Color) {
    Text(text = text, color = textColor, style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), modifier = Modifier.background(color, RoundedCornerShape(4.dp)).padding(horizontal = 8.dp, vertical = 4.dp))
}

@Composable
private fun HomeMetaStrip(item: MetaItem, leftMs: Long? = null, done: Float? = null) {
    val os = com.lumera.app.os.NeonOs.active
    // Neon Tokyo OS: "Film" and "Series", as every other word of the OS says it (round 1: "Movie")
    val typeLabel = if (os) (if (item.type == "movie") "Film" else if (item.type == "series") "Series" else item.type.replaceFirstChar { it.uppercase() })
        else item.type.replaceFirstChar { it.uppercase() }
    val genreLabel = item.genres
        ?.firstOrNull()
        ?.replaceFirstChar { it.uppercase() }
    // Catalogs that send no genre or year just leave those out instead of showing placeholders
    val yearLabel = extractHomePrimaryYear(item.releaseInfo).takeIf { it != "----" }
    val valueColor = Color.White.copy(alpha = 0.92f)
    // (Neon Tokyo OS: the title page's facts style, so a title's facts read the same on Home and on its
    // page; semibold 14 sp here against medium 16 sp there were two of three styles, critic film round 18)
    val textStyle = if (os) MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium)
        else MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold)

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(text = typeLabel, style = textStyle, color = valueColor)
        genreLabel?.let {
            HomeMetaDot()
            Text(text = it, style = textStyle, color = valueColor)
        }
        // (Neon Tokyo OS: a film not out yet says its day in the year's place, in cyan: "Out 13
        // Feb"; after the age box and the year it could be squeezed off the line's end)
        val coming = if (os && item.type == "movie") remember(item.id) { com.lumera.app.os.OsComingSoon.dayFor(item.id, null) } else null
        if (coming != null) {
            HomeMetaDot()
            // ("In cinemas tomorrow" for a cinema day, critic film round 27)
            Text(text = com.lumera.app.os.OsComingSoon.outLine(coming.first, cinema = coming.second), style = textStyle, color = com.lumera.app.os.OsOn.lit.copy(alpha = 0.95f), maxLines = 1)
        } else yearLabel?.let {
            HomeMetaDot()
            Text(text = it, style = textStyle, color = valueColor)
        }
        // (Neon Tokyo OS: the age rating in its box, where and as the title page has it: the hero
        // left it out, critic film round 24)
        if (os) OsHomeSeasons.ages[item.id]?.takeIf { it.isNotBlank() }?.let {
            HomeMetaDot()
            Text(
                text = it,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                // (in the line's own ink, as the title page: grey on a white line, round 28)
                color = valueColor,
                maxLines = 1,
                modifier = Modifier
                    .border(1.dp, Color.White.copy(alpha = 0.3f), RoundedCornerShape(4.dp))
                    .padding(horizontal = 6.dp, vertical = 1.dp)
            )
        }

        // (Neon Tokyo OS: a series says how many seasons it has where the title page does, when
        // its episodes are known: "Series · Drama · 2026" alone was thin, critic film round 20)
        if (os && item.type == "series") {
            val counted = remember(item.videos) { item.videos.orEmpty().map { it.season }.filter { it > 0 }.distinct().size }
            // (a catalog's series comes without its episodes: TMDB's count then, critic film round 22)
            val seasons = if (counted > 0) counted else OsHomeSeasons.known[item.id] ?: 0
            if (seasons > 0) {
                HomeMetaDot()
                Text(text = if (seasons == 1) "1 season" else "$seasons seasons", style = textStyle, color = valueColor)
            }
            // (and when it goes on: "S2 E5 on Friday", or "New episode" in its first week, in the
            // OS's cyan, critic film round 21)
            val airing = remember(item.videos) { com.lumera.app.ui.details.osNextAiring(item.videos) }
            airing?.let {
                HomeMetaDot()
                Text(text = it.line, style = textStyle, color = com.lumera.app.os.OsOn.lit.copy(alpha = 0.95f), maxLines = 1)
            }
        }
        // (Neon Tokyo OS: a series' runtime is one episode's, which read as the length of the show)
        item.runtime?.filter { it.isDigit() }?.toIntOrNull()?.takeIf { !(os && item.type == "series") }?.let { mins ->
            HomeMetaDot()
            val hours = mins / 60
            val m = mins % 60
            // Neon Tokyo OS: one way of writing a length everywhere ("1 h 4 min", as the guide and Top Shelf)
            val display = if (os) com.lumera.app.ui.details.osLength(mins)
                else if (hours > 0) "${hours}h ${m}m" else "${m}m"
            Text(text = display, style = textStyle, color = valueColor)
        }

        item.imdbRating?.takeIf { it.isNotBlank() && (it.toFloatOrNull() ?: 1f) > 0f }?.let { rating ->
            HomeMetaDot()
            HomeImdbBadge()
            Text(text = rating, style = textStyle, color = valueColor)
        }

        if (leftMs != null) {
            HomeMetaDot()
            // how far in, as a short bar, then the time left ("1 h 4 min left", as the guide)
            if (done != null) Box(
                Modifier
                    .width(44.dp)
                    .height(3.dp)
                    .clip(RoundedCornerShape(1.5.dp))
                    .background(Color.White.copy(alpha = 0.25f))
            ) {
                Box(
                    Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(done.coerceIn(0.04f, 1f))
                        .background(MaterialTheme.colorScheme.primary)
                )
            }
            val left = (leftMs / 60_000L).coerceAtLeast(1L)
            Text(
                text = if (left >= 60) "${left / 60} h ${left % 60} min left".replace(" 0 min", "") else "$left min left",
                style = textStyle,
                color = valueColor
            )
        }
    }
}

@Composable
private fun HomeMetaDot() {
    NeonMetaDot(MaterialTheme.colorScheme.primary.copy(alpha = 0.85f))
}

@Composable
private fun HomeImdbBadge() {
    Image(
        painter = painterResource(id = R.drawable.imdb_logo),
        contentDescription = "IMDb",
        modifier = Modifier.height(16.dp)
    )
}

private fun extractHomePrimaryYear(releaseInfo: String?): String {
    if (releaseInfo.isNullOrBlank()) return "----"
    return Regex("\\d{4}").find(releaseInfo)?.value ?: releaseInfo.take(4)
}

private val HeroLogoFit = com.lumera.app.ui.components.OsHeroLogoFit
