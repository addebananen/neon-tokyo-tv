package com.lumera.app.ui.home

import com.lumera.app.ui.theme.themed

import androidx.activity.compose.BackHandler
import com.lumera.app.ui.components.NeonText
import com.lumera.app.ui.components.NeonType
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import com.lumera.app.ui.components.BrowseDecade
import com.lumera.app.ui.components.BrowseMinRatings
import com.lumera.app.ui.components.BrowsePill
import com.lumera.app.ui.components.BrowsePrefs
import com.lumera.app.ui.components.BrowseSort
import com.lumera.app.ui.components.filteredFor
import com.lumera.app.ui.details.osAhead
import com.lumera.app.ui.components.minRatingLabel
import com.lumera.app.ui.components.sortedFor
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import com.lumera.app.R
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import com.lumera.app.data.model.stremio.MetaItem
import com.lumera.app.ui.components.LumeraCard
import com.lumera.app.ui.utils.ImagePrefetcher

private const val COLUMNS = 6
private const val DPAD_REPEAT_INTERVAL_HORIZONTAL_MS = 150L
private const val DPAD_REPEAT_INTERVAL_VERTICAL_MS = 200L

private class GridFocusPivotSpec(
    private val pivotOffset: Float,
    private val stiffnessProvider: (() -> Float)? = null
) : BringIntoViewSpec {
    
    @Deprecated("", level = DeprecationLevel.HIDDEN)
    override val scrollAnimationSpec: androidx.compose.animation.core.AnimationSpec<Float>
        get() = androidx.compose.animation.core.spring(
            stiffness = stiffnessProvider?.invoke() ?: com.lumera.app.ui.motion.Glide.stiffness(),
            dampingRatio = androidx.compose.animation.core.Spring.DampingRatioNoBouncy,
            visibilityThreshold = 0.1f
        )
    
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
        // Calculate where we want the focused item to appear (at pivot point from top)
        val targetPosition = pivotOffset
        val currentPosition = offset
        return currentPosition - targetPosition
    }
}

@OptIn(ExperimentalTvMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun GridViewScreen(
    title: String,
    items: List<MetaItem>,
    /** Remembers the chosen order per kind of list ("movie", "series"). */
    sortKey: String = "grid",
    lastFocusedIndex: Int?,
    onFocusChange: (Int) -> Unit,
    onMovieClick: (MetaItem) -> Unit,
    onBack: () -> Unit,
    onLoadMore: () -> Unit = {},
    // Scroll position persistence for instant restoration
    initialScrollIndex: Int = 0,
    initialScrollOffset: Int = 0,
    onScrollPositionChange: (Int, Int) -> Unit = { _, _ -> },
    watchedIds: Set<String> = emptySet(),
    /** Neon Tokyo OS: opened before its titles are here. */
    coming: Boolean = false,
    /** Their shapes in their places meanwhile (the page says when: OsSteady's rules). */
    ghosts: Boolean = false,
    /** None came: say so, and try again. */
    failed: Boolean = false,
    onRetry: () -> Unit = {}
) {
    val context = LocalContext.current
    val density = LocalDensity.current

    // ── Sort and filter: per profile, applied to what's loaded; more pages keep coming in
    var sort by remember { mutableStateOf(BrowsePrefs.sort(context, sortKey)) }
    var decade by remember { mutableStateOf(BrowseDecade.ANY) }
    var minRating by remember { mutableStateOf(0f) }
    var hideWatched by remember { mutableStateOf(BrowsePrefs.hideWatched(context)) }
    val catalogItems = items
    val shown = remember(catalogItems, sort, decade, minRating, hideWatched, watchedIds) {
        catalogItems
            .filteredFor(decade = decade, minRating = minRating, hideIds = if (hideWatched) watchedIds else emptySet())
            .sortedFor(sort)
    }
    // Stable keys so a new order glides the posters to their new places instead of popping
    val shownKeys = remember(shown) {
        val seen = HashMap<String, Int>()
        shown.map { item ->
            val n = seen.merge(item.id, 1, Int::plus) ?: 1
            if (n == 1) item.id else "${item.id}#$n"
        }
    }
    val narrowed = decade != BrowseDecade.ANY || minRating > 0f || hideWatched
    
    @Suppress("NAME_SHADOWING")
    val items = shown

    val startPadding = 50.dp
    
    // Header height for pivot calculation
    val headerHeight = 48.dp
    val headerHeightPx = with(density) { headerHeight.toPx() }
    
    val dpadRepeatGate = remember {
        DpadRepeatGate(
            horizontalRepeatIntervalMs = DPAD_REPEAT_INTERVAL_HORIZONTAL_MS,
            verticalRepeatIntervalMs = DPAD_REPEAT_INTERVAL_VERTICAL_MS
        )
    }
    
    // Create pivot spec - items scroll to just below the fixed header
    val pivotSpec = remember(headerHeightPx) { 
        GridFocusPivotSpec(
            pivotOffset = headerHeightPx + 16f,
            stiffnessProvider = { com.lumera.app.ui.motion.Glide.stiffness() }
        )
    }
    
    // Grid state with restored position - start at exact item index for instant restoration
    val gridState = rememberLazyGridState(
        initialFirstVisibleItemIndex = lastFocusedIndex ?: initialScrollIndex,
        initialFirstVisibleItemScrollOffset = initialScrollOffset
    )
    var lastSavedScrollIndex by remember { mutableIntStateOf(Int.MIN_VALUE) }
    var lastSavedScrollOffset by remember { mutableIntStateOf(Int.MIN_VALUE) }

    // Persist scroll state with throttling, then flush exact final position on dispose.
    LaunchedEffect(gridState) {
        snapshotFlow { Pair(gridState.firstVisibleItemIndex, gridState.firstVisibleItemScrollOffset) }
            .collect { (index, offset) ->
                val shouldPersist =
                    lastSavedScrollIndex == Int.MIN_VALUE ||
                        index != lastSavedScrollIndex ||
                        kotlin.math.abs(offset - lastSavedScrollOffset) >= 36

                if (shouldPersist) {
                    lastSavedScrollIndex = index
                    lastSavedScrollOffset = offset
                    onScrollPositionChange(index, offset)
                }
            }
    }

    DisposableEffect(gridState) {
        onDispose {
            val finalIndex = gridState.firstVisibleItemIndex
            val finalOffset = gridState.firstVisibleItemScrollOffset
            if (finalIndex != lastSavedScrollIndex || finalOffset != lastSavedScrollOffset) {
                onScrollPositionChange(finalIndex, finalOffset)
            }
        }
    }
    
    // Lazy pagination: load more items when scrolling near the end
    // (read on their own: the layout is new every frame of a scroll, and read here it drew the
    // whole page again each time)
    val lastVisibleIndex by remember(gridState) { derivedStateOf { gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0 } }
    val laidOut by remember(gridState) { derivedStateOf { gridState.layoutInfo.totalItemsCount > 0 } }
    // While a filter leaves only a few, keep fetching pages so the matches fill in by themselves
    LaunchedEffect(lastVisibleIndex, items.size, catalogItems.size) {
        if (catalogItems.isEmpty()) return@LaunchedEffect
        val nearEnd = items.isNotEmpty() && lastVisibleIndex >= items.size - 12
        val thin = narrowed && items.size < 24 && catalogItems.size < 800
        if (nearEnd || thin) onLoadMore()
    }
    
    // Entry focus requester
    val entryRequester = remember { FocusRequester() }
    val backIconRequester = remember { FocusRequester() }
    val cardRequesters = remember { mutableMapOf<Int, FocusRequester>() }
    var pendingDirectionalTargetIndex by remember { mutableStateOf<Int?>(null) }
    var isBackIconFocused by remember { mutableStateOf(false) }
    val backIconScale by animateFloatAsState(
        targetValue = if (isBackIconFocused) 1.05f else 1f,
        label = "grid_back_icon_scale"
    )
    var lastFocusedPosterIndex by remember {
        mutableIntStateOf((lastFocusedIndex ?: 0).coerceIn(0, (items.lastIndex).coerceAtLeast(0)))
    }
    
    // A new order or filter starts at the top so you see what changed
    var filterGeneration by remember { mutableIntStateOf(0) }
    val sortPillRequester = remember { FocusRequester() }
    LaunchedEffect(filterGeneration) {
        if (filterGeneration > 0) {
            lastFocusedPosterIndex = 0
            pendingDirectionalTargetIndex = null
            gridState.animateScrollToItem(0)
        }
    }
    val pillsDown: (androidx.compose.ui.input.key.KeyEvent) -> Boolean = { event ->
        if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionDown) {
            if (items.isNotEmpty()) {
                val target = lastFocusedPosterIndex.coerceIn(0, items.lastIndex)
                val requester = cardRequesters[target]
                if (requester != null) requester.requestFocus() else pendingDirectionalTargetIndex = target
            }
            true
        } else event.type == KeyEventType.KeyDown && event.key == Key.DirectionUp
    }

    // Prefetch image URLs list
    val imageUrls = remember(items) { items.map { it.poster } }
    
    // Track if focus has been restored to prevent re-triggering
    var focusRestored by remember { mutableStateOf(false) }

    BackHandler {
        if (isBackIconFocused) {
            onBack()
        } else {
            backIconRequester.requestFocus()
        }
    }

    // Focus restoration - just request focus, no scrolling needed since grid starts at correct position
    LaunchedEffect(lastFocusedIndex, laidOut) {
        if (!focusRestored && laidOut) {
            // Small delay to ensure item is composed; the card may be gone (hidden as watched),
            // which must not crash the page
            kotlinx.coroutines.delay(16)
            runCatching { entryRequester.requestFocus() }
            focusRestored = true
        }
    }

    // If UP/DOWN fallback used native scroll, re-apply focus as soon as the intended target is composed.
    LaunchedEffect(gridState) {
        snapshotFlow { pendingDirectionalTargetIndex to gridState.layoutInfo.visibleItemsInfo.map { it.index } }
            .collect { (pendingTarget, visibleIndexes) ->
                if (pendingTarget != null && visibleIndexes.contains(pendingTarget)) {
                    cardRequesters[pendingTarget]?.requestFocus()
                }
            }
    }

    // Use theme background color
    val backgroundColor = MaterialTheme.colorScheme.background
    
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(backgroundColor)
    ) {
        // ══════════════════════════════════════════════════════════════
        // SCROLLABLE GRID - Positioned first so header overlays it
        // ══════════════════════════════════════════════════════════════
        CompositionLocalProvider(LocalBringIntoViewSpec provides pivotSpec) {
            LazyVerticalGrid(
                columns = GridCells.Fixed(COLUMNS),
                state = gridState,
                contentPadding = PaddingValues(
                    start = startPadding,
                    end = 50.dp,
                    top = headerHeight + 8.dp, // Start below header
                    bottom = 78.dp
                ),
                horizontalArrangement = Arrangement.spacedBy(20.dp),
                verticalArrangement = Arrangement.spacedBy(24.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                itemsIndexed(
                    items = items,
                    key = { index, _ -> shownKeys.getOrElse(index) { "i$index" } }
                ) { index, item ->
                    
                    // The card to land on: the last one, kept inside what a filter now shows
                    val shouldRequestFocus = index == (lastFocusedIndex ?: 0).coerceIn(0, items.lastIndex.coerceAtLeast(0))
                    val itemRequester = remember(index) { FocusRequester() }
                    val effectiveRequester = if (shouldRequestFocus) entryRequester else itemRequester
                    DisposableEffect(index, effectiveRequester) {
                        cardRequesters[index] = effectiveRequester
                        onDispose {
                            if (cardRequesters[index] === effectiveRequester) {
                                cardRequesters.remove(index)
                            }
                        }
                    }
                    
                    LumeraCard(
                        title = item.name,
                        posterUrl = item.poster,
                        onClick = { onMovieClick(item) },
                        isWatched = item.id in watchedIds,
                        badge = item.badge,
                        foldId = item.id,
                        modifier = Modifier
                            .animateItem(
                                fadeInSpec = androidx.compose.animation.core.tween(260),
                                placementSpec = androidx.compose.animation.core.spring(
                                    dampingRatio = 0.82f,
                                    stiffness = androidx.compose.animation.core.Spring.StiffnessMediumLow,
                                    visibilityThreshold = IntOffset.VisibilityThreshold
                                ),
                                fadeOutSpec = androidx.compose.animation.core.tween(160)
                            )
                            .aspectRatio(2f / 3f)
                            .onPreviewKeyEvent { keyEvent ->
                                if (dpadRepeatGate.shouldConsume(keyEvent)) return@onPreviewKeyEvent true
                                if (keyEvent.type == KeyEventType.KeyDown) {
                                    when (keyEvent.key) {
                                        // Block UP navigation on first row
                                        Key.DirectionUp -> {
                                            if (index < COLUMNS) {
                                                pendingDirectionalTargetIndex = null
                                                backIconRequester.requestFocus()
                                                return@onPreviewKeyEvent true
                                            }
                                            val targetIndex = index - COLUMNS
                                            val targetRequester = cardRequesters[targetIndex]
                                            if (targetRequester != null) {
                                                pendingDirectionalTargetIndex = null
                                                targetRequester.requestFocus()
                                                return@onPreviewKeyEvent true
                                            } else {
                                                // Let native focus/scroll happen, then correct to the intended same-column target.
                                                pendingDirectionalTargetIndex = targetIndex
                                                return@onPreviewKeyEvent false
                                            }
                                        }
                                        Key.DirectionDown -> {
                                            // (over a last row that is shorter, Down goes to its last poster)
                                            val targetIndex = if (index / COLUMNS < items.lastIndex / COLUMNS) minOf(index + COLUMNS, items.lastIndex) else items.size
                                            if (targetIndex >= items.size) {
                                                pendingDirectionalTargetIndex = null
                                                return@onPreviewKeyEvent true
                                            }
                                            val targetRequester = cardRequesters[targetIndex]
                                            if (targetRequester != null) {
                                                pendingDirectionalTargetIndex = null
                                                targetRequester.requestFocus()
                                                return@onPreviewKeyEvent true
                                            } else {
                                                // Let native focus/scroll happen, then correct to the intended same-column target.
                                                pendingDirectionalTargetIndex = targetIndex
                                                return@onPreviewKeyEvent false
                                            }
                                        }
                                        // Block LEFT navigation on first column (no exit on left key)
                                        Key.DirectionLeft -> {
                                            pendingDirectionalTargetIndex = null
                                            if (index % COLUMNS == 0) {
                                                return@onPreviewKeyEvent true
                                            }
                                        }
                                        Key.DirectionRight -> {
                                            pendingDirectionalTargetIndex = null
                                        }
                                    }
                                }
                                false
                            }
                            .onFocusChanged {
                                if (it.isFocused) {
                                    ImagePrefetcher.prefetchAround(context, imageUrls, index, count = 12)
                                    onFocusChange(index)
                                    lastFocusedPosterIndex = index
                                    val pendingTarget = pendingDirectionalTargetIndex
                                    if (pendingTarget != null) {
                                        if (index == pendingTarget) {
                                            // Correction reached intended item.
                                            pendingDirectionalTargetIndex = null
                                        } else {
                                            // Keep pending until correction actually succeeds.
                                            cardRequesters[pendingTarget]?.requestFocus()
                                        }
                                    }
                                }
                            }
                            .osAhead { this.title(item.type, item.id, item.addonBaseUrl, item.name, item.background, item.poster, card = item) }
                            .focusRequester(effectiveRequester)
                    )
                }
            }
        }
        
        if (coming) {
            if (failed && !ghosts) com.lumera.app.ui.details.OsPageFailed(onRetry = onRetry)
            else {
                // (the page has the focus meanwhile, so its keys stay in it, and Back leaves at once)
                val here = remember { FocusRequester() }
                LaunchedEffect(Unit) { com.lumera.app.os.OsFocus.whenThere(here) }
                Box(Modifier.fillMaxSize().focusRequester(here).focusable()) {
                    if (ghosts) {
                        val breath = com.lumera.app.os.rememberOsBreath()
                        Column(
                            verticalArrangement = Arrangement.spacedBy(24.dp),
                            modifier = Modifier.padding(start = startPadding, end = 50.dp, top = headerHeight + 8.dp)
                        ) {
                            repeat(2) {
                                Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                                    repeat(COLUMNS) {
                                        Box(Modifier.weight(1f)) { com.lumera.app.os.OsGhostPosters(breath, count = 1, width = 140.dp, tall = 210.dp, captions = false) }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            BackHandler { onBack() }
        }

        if (items.isEmpty() && catalogItems.isNotEmpty()) {
            Column(
                modifier = Modifier.align(Alignment.Center),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                androidx.tv.material3.Text(
                    text = "Nothing matches",
                    color = Color.White,
                    fontSize = 22.sp,
                    fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold
                )
                Spacer(Modifier.height(6.dp))
                androidx.tv.material3.Text(
                    text = "Loosen a filter above to see more.",
                    color = Color.White.copy(alpha = 0.6f),
                    fontSize = 16.sp
                )
            }
            // Opened with nothing to show (all watched and hidden): start on the filters, not on a
            // card that isn't there. A filter changed from the pills keeps its focus.
            LaunchedEffect(Unit) { if (filterGeneration == 0) runCatching { sortPillRequester.requestFocus() } }
        }

        // ══════════════════════════════════════════════════════════════
        // FIXED HEADER - Overlays grid with gradient fade
        // ══════════════════════════════════════════════════════════════
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopStart)
                .zIndex(10f)
        ) {
            // Gradient background - extends beyond header for smooth fade
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(headerHeight + 48.dp) // Extended gradient
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                backgroundColor,
                                backgroundColor,
                                backgroundColor,
                                backgroundColor.copy(alpha = 0.95f),
                                backgroundColor.copy(alpha = 0.7f),
                                backgroundColor.copy(alpha = 0.3f),
                                Color.Transparent
                            ),
                            startY = 0f,
                            endY = with(density) { (headerHeight + 48.dp).toPx() }
                        )
                    )
            )
            
            // Header content - tight padding
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        start = startPadding,
                        top = 10.dp,
                        end = 50.dp,
                        bottom = 0.dp
                    ),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Back indicator (mirrored view more arrow)
                Box(
                    modifier = Modifier
                        .focusRequester(backIconRequester)
                        .onFocusChanged { isBackIconFocused = it.isFocused }
                        .onPreviewKeyEvent { event ->
                            if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                            when (event.key) {
                                Key.DirectionDown -> {
                                    if (items.isNotEmpty()) {
                                        val targetIndex = lastFocusedPosterIndex.coerceIn(0, items.lastIndex)
                                        val targetRequester = cardRequesters[targetIndex]
                                        if (targetRequester != null) {
                                            pendingDirectionalTargetIndex = null
                                            targetRequester.requestFocus()
                                        } else {
                                            pendingDirectionalTargetIndex = targetIndex
                                        }
                                    }
                                    true
                                }
                                Key.Enter, Key.NumPadEnter, Key.DirectionCenter, Key.Back -> {
                                    onBack()
                                    true
                                }
                                Key.DirectionUp, Key.DirectionLeft -> true
                                else -> false
                            }
                        }
                        .focusable()
                        .size(30.dp)
                        .graphicsLayer {
                            scaleX = -backIconScale // Mirror horizontally + animated scale
                            scaleY = backIconScale
                        }
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_view_more_arrow),
                        contentDescription = "Back",
                        tint = if (isBackIconFocused) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.5f),
                        modifier = Modifier.fillMaxSize()
                    )
                }
                
                Spacer(modifier = Modifier.width(10.dp))
                
                // Category title
                NeonText(
                    text = title,
                    style = NeonType.headline(28.sp, glow = MaterialTheme.colorScheme.primary).themed()
                )

                Spacer(modifier = Modifier.weight(1f))

                if (narrowed || sort != BrowseSort.POPULAR) {
                    androidx.tv.material3.Text(
                        text = if (items.size == 1) "1 title" else "${items.size} titles",
                        color = Color.White.copy(alpha = 0.55f),
                        fontSize = 13.sp,
                        modifier = Modifier.padding(end = 14.dp)
                    )
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.onPreviewKeyEvent(pillsDown)
                ) {
                    BrowsePill(
                        label = sort.label,
                        leading = "⇅",
                        active = sort != BrowseSort.POPULAR,
                        modifier = Modifier.focusRequester(sortPillRequester),
                        onClick = {
                            sort = sort.next()
                            BrowsePrefs.setSort(context, sortKey, sort)
                            filterGeneration++
                        }
                    )
                    BrowsePill(
                        label = decade.label,
                        active = decade != BrowseDecade.ANY,
                        onClick = { decade = decade.next(); filterGeneration++ }
                    )
                    BrowsePill(
                        label = minRatingLabel(minRating),
                        active = minRating > 0f,
                        onClick = {
                            val i = BrowseMinRatings.indexOf(minRating)
                            minRating = BrowseMinRatings[(i + 1) % BrowseMinRatings.size]
                            filterGeneration++
                        }
                    )
                    BrowsePill(
                        label = if (hideWatched) "Watched hidden" else "Hide watched",
                        active = hideWatched,
                        onClick = {
                            hideWatched = !hideWatched
                            BrowsePrefs.setHideWatched(context, hideWatched)
                            filterGeneration++
                        }
                    )
                }
            }
        }
    }
}
