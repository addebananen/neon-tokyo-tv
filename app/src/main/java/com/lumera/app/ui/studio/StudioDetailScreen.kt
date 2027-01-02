package com.lumera.app.ui.studio

import androidx.compose.ui.graphics.graphicsLayer

import com.lumera.app.ui.theme.themed

import androidx.compose.animation.core.Spring
import com.lumera.app.ui.components.NeonType
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.RectangleShape
import com.lumera.app.ui.theme.LocalRoundCorners
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import coil.compose.AsyncImage
import com.lumera.app.data.tmdb.TmdbDiscoverRail
import com.lumera.app.data.tmdb.TmdbEntityDetail
import com.lumera.app.data.tmdb.TmdbMetaPreview
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import com.lumera.app.os.osArrive
import com.lumera.app.ui.motion.osNeonRim
import androidx.compose.ui.focus.onFocusChanged
import com.lumera.app.ui.details.osAhead
import com.lumera.app.ui.home.DpadRepeatGate
import com.lumera.app.ui.home.FocusPivotSpec

@Composable
fun StudioDetailScreen(
    entityId: Int,
    entityKind: String,
    entityName: String,
    sourceType: String = "movie",
    onBackPress: () -> Unit = {},
    onNavigateToDetails: (type: String, id: String) -> Unit = { _, _ -> },
    viewModel: StudioDetailViewModel = hiltViewModel()
) {
    val uiState by viewModel.state.collectAsState()
    val bg = MaterialTheme.colorScheme.background
    val accentColor = MaterialTheme.colorScheme.primary
    val textColor = MaterialTheme.colorScheme.onBackground

    androidx.activity.compose.BackHandler { onBackPress() }

    // (OS: asked for here, over the page's states, so its shape stays its moment once it is shown)
    val coming = com.lumera.app.os.NeonOs.active && com.lumera.app.os.rememberOsWait(uiState is StudioDetailState.Loading)
    Box(modifier = Modifier.fillMaxSize().background(bg)) {
        if (coming) OsStudioComing(entityName, textColor) else when (val state = uiState) {
            is StudioDetailState.Loading -> {
                if (!com.lumera.app.os.NeonOs.active) CircularProgressIndicator(
                    modifier = Modifier.align(Alignment.Center),
                    color = accentColor
                )
            }
            is StudioDetailState.Error -> {
                if (com.lumera.app.os.NeonOs.active) com.lumera.app.ui.details.OsPageFailed("The film database didn\u2019t answer. It may work in a moment.") { viewModel.retry() }
                else Text(
                    text = state.message,
                    color = textColor.copy(alpha = 0.7f),
                    modifier = Modifier.align(Alignment.Center)
                )
            }
            is StudioDetailState.Success -> {
                val restoreFocusRequester = remember { FocusRequester() }
                val initialFocusRequester = remember { FocusRequester() }
                var restoreRowKey by rememberSaveable { mutableStateOf<String?>(null) }
                var restoreIndex by rememberSaveable { mutableStateOf(-1) }

                androidx.compose.runtime.LaunchedEffect(Unit) {
                    if (restoreRowKey != null && restoreIndex >= 0) {
                        runCatching { restoreFocusRequester.requestFocus() }
                        restoreRowKey = null
                        restoreIndex = -1
                    } else {
                        runCatching { initialFocusRequester.requestFocus() }
                    }
                }

                StudioContent(
                    entity = state.entity,
                    rails = state.rails,
                    bg = bg,
                    accentColor = accentColor,
                    textColor = textColor,
                    onNavigateToDetails = { type, id, rowKey, index ->
                        restoreRowKey = rowKey
                        restoreIndex = index
                        onNavigateToDetails(type, id)
                    },
                    onLoadMore = { mediaType, railType ->
                        viewModel.loadMoreRail(mediaType, railType)
                    },
                    restoreRowKey = restoreRowKey,
                    restoreIndex = restoreIndex,
                    restoreFocusRequester = restoreFocusRequester,
                    initialFocusRequester = initialFocusRequester
                )
            }
        }
    }
}

/**
 * Neon Tokyo OS: a studio's page on its way: its name at once where its mark will stand, and the
 * rows in the page's own shape, so nothing moves when they come.
 */
@Composable
private fun OsStudioComing(name: String, textColor: Color) {
    val breath = com.lumera.app.os.rememberOsBreath()
    Column(Modifier.fillMaxSize()) {
        Box(
            modifier = Modifier.weight(0.40f).fillMaxWidth().padding(start = 48.dp, end = 48.dp, top = 48.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            Text(
                text = name,
                style = MaterialTheme.typography.headlineLarge.copy(fontWeight = FontWeight.Bold),
                color = textColor,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        Column(Modifier.weight(0.60f).padding(start = 48.dp, top = 5.dp)) {
            com.lumera.app.os.OsGhostLine(breath, 170.dp, 16.dp)
            Spacer(Modifier.height(16.dp))
            com.lumera.app.os.OsGhostPosters(
                breath, gap = 22.dp, captions = false,
                modifier = Modifier.wrapContentWidth(Alignment.Start, unbounded = true)
            )
        }
    }
}

/** The still of [film] behind a studio's page, out of the words' way; it changes once the focus rests. */
@Composable
private fun OsStudioLight(film: TmdbMetaPreview?, bg: Color) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var shown by remember { mutableStateOf(film?.backdrop) }
    androidx.compose.runtime.LaunchedEffect(film?.backdrop) {
        val next = film?.backdrop?.takeIf { it.isNotBlank() } ?: return@LaunchedEffect
        if (shown != null && shown != next) kotlinx.coroutines.delay(350)
        shown = next
    }
    Box(Modifier.fillMaxSize()) {
        androidx.compose.animation.Crossfade(shown, animationSpec = androidx.compose.animation.core.tween(450), label = "studioLight") { url ->
            val picture = remember(url) { com.lumera.app.ui.components.backdropRequest(context, url, null) }
            if (picture != null) AsyncImage(picture.request, contentDescription = null, contentScale = ContentScale.Crop, alpha = 0.8f, modifier = Modifier.fillMaxSize())
        }
        Box(
            Modifier.fillMaxSize()
                .background(androidx.compose.ui.graphics.Brush.horizontalGradient(0f to bg.copy(alpha = 0.96f), 0.36f to bg.copy(alpha = 0.92f), 0.56f to bg.copy(alpha = 0.78f), 0.76f to bg.copy(alpha = 0.3f), 1f to bg.copy(alpha = 0.12f)))
                .background(androidx.compose.ui.graphics.Brush.verticalGradient(0f to bg.copy(alpha = 0.2f), 0.3f to Color.Transparent, 0.52f to bg.copy(alpha = 0.72f), 1f to bg.copy(alpha = 0.95f)))
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun StudioContent(
    entity: TmdbEntityDetail,
    rails: List<TmdbDiscoverRail>,
    bg: Color,
    accentColor: Color,
    textColor: Color,
    onNavigateToDetails: (type: String, id: String, rowKey: String, index: Int) -> Unit,
    onLoadMore: (mediaType: String, railType: String) -> Unit,
    restoreRowKey: String?,
    restoreIndex: Int,
    restoreFocusRequester: FocusRequester,
    initialFocusRequester: FocusRequester
) {
    val density = LocalDensity.current
    val verticalPivotPx = remember(density) { with(density) { 45.dp.toPx() } }
    val verticalPivot = remember(verticalPivotPx) {
        FocusPivotSpec(
            customOffset = verticalPivotPx,
            stiffnessProvider = { com.lumera.app.ui.motion.Glide.stiffness() }
        )
    }

    // (OS: the page stands in the still of its first film, then of the one in focus: a studio is
    // what it made, and flat navy said nothing of it, whole-OS critic round 63)
    var inFocus by remember { mutableStateOf<TmdbMetaPreview?>(null) }
    if (com.lumera.app.os.NeonOs.active) OsStudioLight(inFocus ?: rails.firstOrNull()?.items?.firstOrNull { !it.backdrop.isNullOrBlank() }, bg)

    Column(modifier = Modifier.fillMaxSize().osArrive()) {
        // Fixed hero section (40%)
        Box(
            modifier = Modifier
                .weight(0.40f)
                .fillMaxWidth()
                .padding(start = 48.dp, end = 48.dp, top = 48.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            HeroSection(entity, accentColor, textColor, inFocus)
        }

        // Scrollable rails section (60%)
        Box(modifier = Modifier.weight(0.60f)) {
            CompositionLocalProvider(LocalBringIntoViewSpec provides verticalPivot) {
                LazyColumn(
                    state = rememberLazyListState(),
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(top = 5.dp, bottom = 100.dp),
                    verticalArrangement = Arrangement.spacedBy(20.dp)
                ) {
                    rails.forEachIndexed { railIndex, rail ->
                        val rowKey = "${rail.mediaType}_${rail.railType}"
                        item(key = rowKey) {
                            DiscoverRailSection(
                                rail = rail,
                                accentColor = accentColor,
                                textColor = textColor,
                                onItemClick = { type, id, index ->
                                    onNavigateToDetails(type, id, rowKey, index)
                                },
                                onLoadMore = { onLoadMore(rail.mediaType, rail.railType) },
                                onFocused = { inFocus = it },
                                restoreIndex = if (restoreRowKey == rowKey) restoreIndex else -1,
                                restoreFocusRequester = if (restoreRowKey == rowKey) restoreFocusRequester else null,
                                initialFocusRequester = if (railIndex == 0) initialFocusRequester else null
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HeroSection(entity: TmdbEntityDetail, accentColor: Color, textColor: Color, inFocus: TmdbMetaPreview? = null) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(24.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Logo or fallback name
        if (entity.logo != null) {
            Box(
                modifier = Modifier
                    .width(200.dp)
                    .height(100.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                // (OS: a black mark on the night is lit, as titles' logos are: Syncopy's could not be
                // read, whole-OS critic round 62)
                val logoContext = androidx.compose.ui.platform.LocalContext.current
                AsyncImage(
                    model = if (com.lumera.app.os.NeonOs.active) remember(entity.logo) { com.lumera.app.ui.components.logoRequest(logoContext, entity.logo) } else entity.logo,
                    contentDescription = entity.name,
                    contentScale = ContentScale.Fit,
                    // (OS: on the page's line, its rows' and the title's under it)
                    alignment = if (com.lumera.app.os.NeonOs.active) Alignment.CenterStart else Alignment.Center,
                    modifier = Modifier.fillMaxSize()
                )
            }
        } else {
            Text(
                text = entity.name,
                style = MaterialTheme.typography.headlineLarge.copy(fontWeight = FontWeight.Bold),
                color = textColor,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }

        // Info column
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            val kindLabel = if (entity.kind == "network") "Network" else if (com.lumera.app.os.NeonOs.active) "Studio" else "Production Company"
            // (OS: the title in focus named beside the mark, as the film home names it: the posters
            // carry no words, and a studio's town said nothing one looks for, critic film round 68)
            if (com.lumera.app.os.NeonOs.active) {
                Text(
                    listOfNotNull(kindLabel, entity.originCountry).joinToString("  \u00B7  "),
                    style = MaterialTheme.typography.bodyMedium, color = textColor.copy(alpha = 0.66f), maxLines = 1
                )
                androidx.compose.animation.Crossfade(inFocus, animationSpec = androidx.compose.animation.core.tween(160), label = "studioTitle") { film ->
                    Column {
                        Text(
                            film?.name.orEmpty(), maxLines = 1, overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.SemiBold), color = textColor
                        )
                        Text(
                            listOfNotNull(
                                film?.let { if (it.type == "series") "Series" else "Film" },
                                film?.releaseInfo?.take(4)?.takeIf { it.isNotBlank() },
                                film?.rating?.takeIf { it > 0.0 }?.let { "\u2605 " + String.format(java.util.Locale.ROOT, "%.1f", it) }
                            ).joinToString("  \u00B7  "),
                            style = MaterialTheme.typography.bodyMedium, color = textColor.copy(alpha = 0.78f), maxLines = 1
                        )
                    }
                }
            } else {
            Text(
                text = kindLabel,
                style = MaterialTheme.typography.bodySmall,
                color = accentColor
            )

            val metaParts = listOfNotNull(
                entity.originCountry,
                entity.headquarters
            )
            if (metaParts.isNotEmpty()) {
                Text(
                    text = metaParts.joinToString(" · "),
                    style = MaterialTheme.typography.bodyMedium,
                    color = textColor.copy(alpha = 0.6f)
                )
            }

            entity.description?.let {
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodyMedium,
                    color = textColor.copy(alpha = 0.7f),
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
            }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DiscoverRailSection(
    rail: TmdbDiscoverRail,
    accentColor: Color,
    textColor: Color,
    onItemClick: (type: String, id: String, index: Int) -> Unit,
    onLoadMore: () -> Unit,
    onFocused: (TmdbMetaPreview) -> Unit = {},
    restoreIndex: Int = -1,
    restoreFocusRequester: FocusRequester? = null,
    initialFocusRequester: FocusRequester? = null
) {
    val density = LocalDensity.current
    val repeatGate = remember { DpadRepeatGate(horizontalRepeatIntervalMs = 150L) }
    val startPad = 48.dp
    val paddingPx = remember(density) { with(density) { startPad.toPx() } }
    val screenWidth = LocalConfiguration.current.screenWidthDp.dp
    val endPadding = (screenWidth - startPad - 120.dp).coerceAtLeast(120.dp)
    val rowState = rememberLazyListState()

    val pivotSpec = remember(paddingPx) {
        FocusPivotSpec(
            customOffset = paddingPx,
            stiffnessProvider = { com.lumera.app.ui.motion.Glide.stiffness() }
        )
    }

    // Rail title
    val mediaLabel = if (rail.mediaType == "tv") "TV Shows" else "Movies"
    val typeLabel = when (rail.railType) {
        "top_rated" -> "Top Rated"
        "recent" -> "Recent"
        else -> "Popular"
    }

    // Auto-load more when near end
    // (told apart from the row's every scrolled pixel, which composed the whole rail again)
    val nearEnd by remember(rowState, rail.items.size) {
        androidx.compose.runtime.derivedStateOf { (rowState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) >= rail.items.size - 4 }
    }
    androidx.compose.runtime.LaunchedEffect(nearEnd, rail.items.size, rail.hasMore) {
        if (nearEnd && rail.hasMore) onLoadMore()
    }

    Column {
        Text(
            // (OS: as the rest of the film app says it, "Popular films", "Top rated series")
            text = if (com.lumera.app.os.NeonOs.active) {
                val what = if (rail.mediaType == "tv") "series" else "films"
                when (rail.railType) { "top_rated" -> "Top rated $what"; "recent" -> "New $what"; else -> "Popular $what" }
            } else "$mediaLabel · $typeLabel",
            style = NeonType.rowTitle().themed(),
            color = textColor.copy(alpha = 0.9f),
            modifier = Modifier.padding(start = 48.dp)
        )

        Spacer(modifier = Modifier.height(if (com.lumera.app.os.NeonOs.active) 14.dp else 8.dp))

        CompositionLocalProvider(LocalBringIntoViewSpec provides pivotSpec) {
            LazyRow(
                state = rowState,
                horizontalArrangement = Arrangement.spacedBy(if (com.lumera.app.os.NeonOs.active) 22.dp else 10.dp),
                contentPadding = PaddingValues(start = startPad, end = endPadding)
            ) {
                itemsIndexed(rail.items, key = { i, it -> "${it.tmdbId}_$i" }) { index, item ->
                    Box(modifier = Modifier.onPreviewKeyEvent {
                        if (repeatGate.shouldConsume(it)) return@onPreviewKeyEvent true
                        if (it.type == KeyEventType.KeyDown && it.key == Key.DirectionLeft && index == 0) true else false
                    }) {
                        PosterCard(
                            item = item,
                            accentColor = accentColor,
                            modifier = when {
                                restoreFocusRequester != null && index == restoreIndex -> Modifier.focusRequester(restoreFocusRequester)
                                initialFocusRequester != null && index == 0 -> Modifier.focusRequester(initialFocusRequester)
                                else -> Modifier
                            }.onFocusChanged { if (it.isFocused) onFocused(item) }.osAhead { this.title(if (item.type == "series") "series" else "movie", "tmdb:${item.tmdbId}", null, item.name, item.backdrop, item.poster) }
                        ) {
                            val stremioType = if (item.type == "series") "series" else "movie"
                            onItemClick(stremioType, "tmdb:${item.tmdbId}", index)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PosterCard(
    item: TmdbMetaPreview,
    accentColor: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val roundCorners = LocalRoundCorners.current
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    val cardShape = if (roundCorners) RoundedCornerShape(if (isFocused && !com.lumera.app.os.NeonOs.active) 16.dp else 12.dp) else RectangleShape
    val rim by animateFloatAsState(if (isFocused) 1f else 0f, androidx.compose.animation.core.tween(if (isFocused) 180 else 150), label = "posterRim")
    val scale by animateFloatAsState(if (isFocused) 1.05f else 1f, label = "posterScale")

    Box(
        modifier = modifier
            .width(120.dp)
            .height(180.dp)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            // (OS: the posters' own soft neon, not a blue line of this page's own, round 63)
            .then(if (com.lumera.app.os.NeonOs.active) Modifier.osNeonRim(if (roundCorners) 12.dp else 0.dp) { rim } else Modifier)
            .clip(cardShape)
            .background(Color.White.copy(0.06f))
            .then(if (com.lumera.app.os.NeonOs.active) Modifier else Modifier.border(
                width = if (isFocused) 2.dp else 0.dp,
                color = if (isFocused) accentColor else Color.Transparent,
                shape = cardShape
            ))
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
    }
}
