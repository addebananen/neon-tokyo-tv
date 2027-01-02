package com.lumera.app.ui.details

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.wrapContentHeight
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.lumera.app.data.model.stremio.MetaVideo
import com.lumera.app.data.tmdb.TmdbEpisodeEnrichment
import com.lumera.app.livetv.okPress
import com.lumera.app.ui.home.DpadRepeatGate
import com.lumera.app.ui.home.FocusPivotSpec
import com.lumera.app.ui.motion.osLeadingFade
import com.lumera.app.ui.theme.Glass
import com.lumera.app.ui.theme.glassLift
import com.lumera.app.ui.theme.themed

/**
 * Neon Tokyo OS: a series' seasons and episodes right on its page, under Play, as the Apple TV app
 * lays them out. The season names in a line, the episodes of the one chosen as pictures in a row
 * (number, length, title, a few lines of story), a line of progress on one begun and a tick on
 * one seen. The episode Play would start is where the focus lands from the buttons above.
 *
 * OK plays an episode with the source Play would choose; OK held for a second opens its sources.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun OsEpisodeShelf(
    videos: List<MetaVideo>,
    progress: Map<String, DetailsViewModel.EpisodeProgress>,
    enrichment: Map<String, TmdbEpisodeEnrichment>,
    /** The episode Play would start (the one begun, or the next unseen): it carries the "Up next" mark. */
    upNext: MetaVideo?,
    /** Whether [upNext] is begun already (it says "Resume" then). */
    upNextBegun: Boolean,
    /** The focus target for Down from the buttons above: the up-next episode, or the season's first. */
    entryRequester: FocusRequester,
    /** Up from the top of the shelf: back to Play. */
    upRequester: FocusRequester,
    onPlay: (MetaVideo) -> Unit,
    /** Hold OK on an episode: its menu (a source, watched, watched up to here). */
    onHold: (MetaVideo) -> Unit,
    modifier: Modifier = Modifier,
    /** This profile keeps what lies ahead hidden: the stills and stories of the unseen episodes after [upNext]. */
    hideAhead: Boolean = false
) {
    // (an add-on may list an episode twice; the row is keyed by it, and the same key twice ends the app)
    val seasons = remember(videos) { videos.filter { it.season > 0 }.distinctBy { Triple(it.season, it.episode, it.id) }.groupBy { it.season }.toSortedMap() }
    if (seasons.isEmpty()) return
    val startSeason = remember(seasons, upNext) { upNext?.season?.takeIf { it in seasons } ?: seasons.firstKey() }
    // (kept while the page is scrolled past it or another title is looked at from here: coming back
    // it was the first season again)
    var season by rememberSaveable(seasons) { mutableIntStateOf(startSeason) }
    val episodes = remember(seasons, season) { seasons[season].orEmpty().sortedBy { it.episode } }
    val entryIndex = remember(episodes, upNext) {
        episodes.indexOfFirst { upNext != null && it.season == upNext.season && it.episode == upNext.episode }.takeIf { it >= 0 } ?: 0
    }
    val rowState = rememberLazyListState(initialFirstVisibleItemIndex = entryIndex)
    var rowSeason by rememberSaveable(seasons) { mutableIntStateOf(season) }
    LaunchedEffect(season) {
        // (only for another season: coming back to the page the row stands where it was left)
        if (rowSeason == season) return@LaunchedEffect
        rowSeason = season
        rowState.scrollToItem(entryIndex)
    }

    val tabRequesters = remember(seasons) { seasons.keys.associateWith { FocusRequester() } }
    val many = seasons.size > 1
    val density = LocalDensity.current
    val pivot = remember(density) {
        // (the card in focus grows to the right from the keyline, so the card, its grown edge and
        // its words all stand on the line, first or scrolled; critic film round 4: a scrolled
        // episode's words stood 15 dp in; round 6: grown from its middle it stood 14 dp past the
        // page's 48 dp line)
        FocusPivotSpec(customOffset = with(density) { 48.dp.toPx() }, stiffnessProvider = { com.lumera.app.ui.motion.Glide.stiffness() })
    }
    // (the seasons' line moves only as far as it must, with the next one still showing)
    val seasonLine = remember(density) {
        val edge = with(density) { 140.dp.toPx() }
        object : androidx.compose.foundation.gestures.BringIntoViewSpec {
            override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float = when {
                offset < edge -> offset - edge
                offset + size > containerSize - edge -> offset + size - (containerSize - edge)
                else -> 0f
            }
        }
    }
    // The card Down lands on: the one Play would start, or, once the row has been moved past it, the
    // one standing at its edge (Down did nothing then: the speed critic, round 19)
    val landing by remember(entryIndex) {
        derivedStateOf {
            val seen = rowState.layoutInfo.visibleItemsInfo
            if (seen.isEmpty() || seen.any { it.index == entryIndex }) entryIndex
            else (seen.firstOrNull { it.offset >= -8 } ?: seen.last()).index
        }
    }
    val repeatGate = remember { DpadRepeatGate(horizontalRepeatIntervalMs = 150L) }

    Column(modifier.fillMaxWidth()) {
        // The seasons: chosen by moving onto one (the row below follows at once), as tvOS does
        if (!many) Row(
            modifier = Modifier.padding(start = 48.dp, end = 48.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Season $season",
                style = MaterialTheme.typography.titleMedium.copy(fontSize = 19.sp, fontWeight = FontWeight.SemiBold).themed(),
                color = Color.White.copy(alpha = 0.92f)
            )
            // (the row's 8 dp and the line's own spaces made the gap before the dot twice the
            // one after it, as "Filmography · 65 titles" is not, critic film round 29)
            Text(
                text = "·  ${episodes.size} episode" + if (episodes.size == 1) "" else "s",
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp).themed(),
                color = Color.White.copy(alpha = 0.55f)
            )
        } else CompositionLocalProvider(LocalBringIntoViewSpec provides seasonLine) {
            // (a line that moves sideways: from eight seasons on they no longer fit the screen, and
            // the last ones had no width at all; the speed critic, round 19)
            val lineState = rememberLazyListState(initialFirstVisibleItemIndex = (seasons.keys.indexOf(season) - 1).coerceAtLeast(0))
            // (Up from an episode goes to its season's name: with the name out of sight it went nowhere)
            LaunchedEffect(seasons, season) {
                val at = seasons.keys.indexOf(season)
                if (at >= 0 && lineState.layoutInfo.visibleItemsInfo.none { it.index == at }) lineState.scrollToItem((at - 1).coerceAtLeast(0))
            }
            LazyRow(
                state = lineState,
                modifier = Modifier.fillMaxWidth().osLeadingFade(clearUntil = 34.dp, opaqueAt = 41.dp, tail = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                contentPadding = PaddingValues(horizontal = 48.dp)
            ) {
                itemsIndexed(seasons.keys.toList(), key = { _, number -> number }) { i, number ->
                    SeasonPill(
                        label = "Season $number",
                        chosen = number == season,
                        modifier = Modifier
                            .focusRequester(tabRequesters.getValue(number))
                            .focusProperties {
                                up = upRequester
                                down = entryRequester
                                if (i == 0) left = FocusRequester.Cancel
                            }
                            .onPreviewKeyEvent { repeatGate.shouldConsume(it) },
                        onFocused = { season = number }
                    )
                }
            }
        }
        Spacer(Modifier.height(14.dp))
        val rowFocus = rememberOsRowFocus()
        CompositionLocalProvider(LocalBringIntoViewSpec provides pivot) {
            LazyRow(
                state = rowState,
                // Episodes scrolled past the page's edge melt away there, as Home's rows do (critic
                // round 2: the last one's story stood cut at the screen's edge under the avatar)
                modifier = Modifier.osLeadingFade(clearUntil = 34.dp, opaqueAt = 41.dp, tail = 10.dp),
                // (room for the card in focus to grow to the right without reaching the next one)
                horizontalArrangement = Arrangement.spacedBy(30.dp),
                contentPadding = PaddingValues(start = 48.dp, end = 360.dp)
            ) {
                itemsIndexed(episodes, key = { _, ep -> "${ep.season}:${ep.episode}:${ep.id}" }) { index, ep ->
                    val key = "S${ep.season}:E${ep.episode}"
                    val p = progress[key]
                    val isUpNext = upNext != null && ep.season == upNext.season && ep.episode == upNext.episode
                    // (ahead of the viewer: unseen, after the one Play starts, or after the first of
                    // a series not begun; Plex's spoiler-free episodes, critic film round 22)
                    val ahead = hideAhead && p?.watched != true && !isUpNext && (p?.progress ?: 0f) <= 0.01f && when {
                        upNext != null -> ep.season > upNext.season || (ep.season == upNext.season && ep.episode > upNext.episode)
                        else -> !(ep.season == seasons.firstKey() && index == 0)
                    }
                    // (the ones after the card in focus part for it, its words with it, round 8:
                    // 236 dp grown by .12)
                    Box(Modifier.osMakeRoom(rowFocus, index, 28.dp)) {
                    OsEpisodeCard(
                        episode = ep,
                        enrichment = enrichment[key],
                        progress = p?.progress?.takeIf { !p.watched && it > 0.01f },
                        watched = p?.watched == true,
                        // (no "UP NEXT" on the first episode of a series not begun: it only said
                        // again what "Play S1 E1" says, critic film round 19)
                        mark = when {
                            !isUpNext -> null
                            upNextBegun -> "RESUME"
                            progress.values.none { it.watched || it.progress > 0.01f } -> null
                            else -> "UP NEXT"
                        },
                        modifier = Modifier
                            .then(if (index == landing) Modifier.focusRequester(entryRequester) else Modifier)
                            .focusProperties {
                                up = if (many) tabRequesters.getValue(season) else upRequester
                                if (index == 0) left = FocusRequester.Cancel
                            }
                            .onPreviewKeyEvent { repeatGate.shouldConsume(it) },
                        onPlay = { onPlay(ep) },
                        onChooseSource = { onHold(ep) },
                        spoilerFree = ahead
                    )
                    }
                }
            }
        }
    }
}

@Composable
private fun SeasonPill(label: String, chosen: Boolean, modifier: Modifier, onFocused: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val lit by animateFloatAsState(if (focused) 1f else 0f, Glass.Fade, label = "seasonPill")
    val ink = androidx.compose.ui.graphics.lerp(Color.White.copy(alpha = if (chosen) 1f else 0.62f), Glass.OnFocused, lit)
    Box(
        modifier = modifier
            .onFocusChanged {
                focused = it.isFocused
                if (it.isFocused) onFocused()
            }
            .graphicsLayer { val s = 1f + (Glass.LIFT_SMALL - 1f) * lit; scaleX = s; scaleY = s }
            .clip(RoundedCornerShape(Glass.PillCorner))
            .background(
                when {
                    lit > 0.01f -> Glass.PaneFocused.copy(alpha = Glass.PaneFocused.alpha * lit)
                    chosen -> Color.White.copy(alpha = 0.16f)
                    else -> Color.Transparent
                }
            )
            .then(if (chosen && lit < 0.99f) Modifier.background(Color.White.copy(alpha = 0.16f * (1f - lit))) else Modifier)
            .focusable()
            .padding(horizontal = 16.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge.copy(fontSize = 15.sp, fontWeight = if (chosen || focused) FontWeight.SemiBold else FontWeight.Medium).themed(),
            color = ink,
            maxLines = 1,
            softWrap = false
        )
    }
}

/** The day an episode comes out, or null once it is out (or when its date can't be read). */
private fun comingOn(released: String?): String? {
    val day = released?.take(10)?.takeIf { it.length == 10 } ?: return null
    val date = runCatching { java.time.LocalDate.parse(day) }.getOrNull() ?: return null
    if (!date.isAfter(java.time.LocalDate.now())) return null
    return date.format(java.time.format.DateTimeFormatter.ofPattern("EEE d MMM", java.util.Locale.ENGLISH))
}

@Composable
private fun OsEpisodeCard(
    episode: MetaVideo,
    enrichment: TmdbEpisodeEnrichment?,
    progress: Float?,
    watched: Boolean,
    mark: String?,
    modifier: Modifier,
    onPlay: () -> Unit,
    onChooseSource: () -> Unit,
    /** Its still drawn from a tiny copy, soft as frosted glass, and its story kept back. */
    spoilerFree: Boolean = false
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(Glass.CardCorner)
    val title = enrichment?.title?.takeIf { it.isNotBlank() }
        ?: episode.title.takeIf { it.isNotBlank() && it != "Episode" }
        ?: "Episode ${episode.episode}"
    val story = (enrichment?.overview ?: episode.overview)?.trim()?.takeIf { it.isNotEmpty() }
    val picture = enrichment?.thumbnail ?: episode.thumbnail
    val minutes = enrichment?.runtimeMinutes
    val coming = remember(episode.released, enrichment?.airDate) { comingOn(enrichment?.airDate ?: episode.released) }
    val textLit by animateFloatAsState(if (focused) 1f else 0f, tween(180), label = "episodeText")

    Column(modifier = Modifier.width(236.dp)) {
        Box(
            modifier = modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .onFocusChanged { focused = it.isFocused }
                .glassLift(focused, shape, pinLeft = true)
                .clip(shape)
                .background(Color.White.copy(alpha = 0.07f))
                .okPress(onClick = onPlay, onHold = onChooseSource)
                .focusable()
        ) {
            if (picture != null && spoilerFree) {
                // (a 32 x 18 copy drawn large: only its light and colour are left, on every box,
                // where a blur needs Android 12)
                // (a real blur where the box has one, Android 12 on; before it, the tiny copy
                // smoothed bicubic: drawn plain it showed as blocks, a mosaic that read as a broken
                // picture, critic film round 29)
                val context = androidx.compose.ui.platform.LocalContext.current
                val blur = android.os.Build.VERSION.SDK_INT >= 31
                val tiny = remember(picture, blur) {
                    if (blur) coil.request.ImageRequest.Builder(context).data(picture).size(240, 135).memoryCacheKey("$picture#ahead-blur").build()
                    else coil.request.ImageRequest.Builder(context).data(picture).size(24, 14).memoryCacheKey("$picture#ahead").build()
                }
                AsyncImage(
                    model = tiny,
                    contentDescription = title,
                    contentScale = ContentScale.Crop,
                    filterQuality = androidx.compose.ui.graphics.FilterQuality.High,
                    modifier = Modifier
                        .fillMaxSize()
                        .then(if (blur) Modifier.blur(24.dp) else Modifier)
                        .graphicsLayer { alpha = if (coming != null) 0.45f else 0.8f }
                )
                // (a veil and, off focus, the mark that it is kept back on purpose)
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.3f)))
                Icon(
                    androidx.compose.material.icons.Icons.Outlined.VisibilityOff,
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.6f),
                    modifier = Modifier.align(Alignment.Center).size(26.dp).graphicsLayer { alpha = 1f - textLit }
                )
            } else if (picture != null) {
                AsyncImage(
                    model = picture,
                    contentDescription = title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize().graphicsLayer { alpha = if (coming != null) 0.45f else 1f }
                )
            } else {
                // No still: the episode's number large on the night, so the row never shows a hole
                Box(
                    Modifier.fillMaxSize().background(
                        Brush.linearGradient(listOf(Color(0xFF143152), Color(0xFF0A1628)))
                    ),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        "${episode.episode}",
                        style = MaterialTheme.typography.displaySmall.copy(fontSize = 44.sp, fontWeight = FontWeight.SemiBold).themed(),
                        color = Color.White.copy(alpha = 0.3f)
                    )
                }
            }
            // A soft floor so the marks on the picture read over any still
            if (progress != null || mark != null) {
                Box(
                    Modifier.fillMaxSize().background(
                        Brush.verticalGradient(0.55f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.55f))
                    )
                )
            }
            if (mark != null || coming != null) {
                Text(
                    text = coming?.let { "COMING $it".uppercase() } ?: mark.orEmpty(),
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp).themed(),
                    color = Color.White,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(10.dp)
                        .background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(Glass.PillCorner))
                        .padding(horizontal = 9.dp, vertical = 4.dp)
                )
            }
            if (watched) {
                Box(
                    Modifier
                        .align(Alignment.TopEnd)
                        .padding(10.dp)
                        .size(22.dp)
                        .background(Color.White.copy(alpha = 0.92f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Default.Check, contentDescription = "Watched", tint = Glass.OnFocused, modifier = Modifier.size(15.dp))
                }
            }
            if (progress != null) {
                Box(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .padding(start = 12.dp, end = 12.dp, bottom = 10.dp)
                        .fillMaxWidth()
                        .height(3.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(Color.White.copy(alpha = 0.3f))
                ) {
                    Box(Modifier.fillMaxWidth(progress.coerceIn(0.04f, 1f)).height(3.dp).background(Color.White))
                }
            }
            // In focus, a play mark sits in the middle of the picture: OK plays this one
            if (textLit > 0.01f && coming == null) {
                Box(
                    Modifier
                        // (in the corner, where the trailers have theirs: in the middle it lay over the
                        // face the still was picked for, critic film round 69)
                        .align(Alignment.BottomEnd)
                        .padding(end = 12.dp, bottom = 12.dp)
                        .graphicsLayer { alpha = textLit; val s = 0.85f + 0.15f * textLit; scaleX = s; scaleY = s }
                        // (one play mark with the trailers' own, disc and glyph, critic film round 9)
                        .size(34.dp)
                        .background(Color.Black.copy(alpha = 0.5f), CircleShape)
                        // (a hairline rim so the disc reads on a dark still as on a light one: on a dark robe it all
                        // but vanished, critic film round 28)
                        .border(1.dp, Color.White.copy(alpha = 0.28f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Default.PlayArrow, contentDescription = null, tint = Color.White, modifier = Modifier.size(21.dp))
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        // One way of writing a length across the OS: "1 h", "1 h 11 min", "54 min" (round 1 found
        // "1 H 0 MIN" in capitals)
        val facts = listOfNotNull(
            "Episode ${episode.episode}",
            minutes?.takeIf { it > 0 }?.let { osLength(it) }
        ).joinToString("  ·  ")
        Text(
            text = facts,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.3.sp).themed(),
            color = Color.White.copy(alpha = 0.5f + 0.15f * textLit),
            maxLines = 1
        )
        Spacer(Modifier.height(3.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall.copy(fontSize = 16.sp, fontWeight = FontWeight.SemiBold).themed(),
            color = Color.White.copy(alpha = if (watched) 0.62f + 0.38f * textLit else 0.86f + 0.14f * textLit),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        // (one height for every card, whatever its story: a card of three lines coming into the
        // row on a sideways press made the row taller and lifted the page 11 px, critic film
        // round 53)
        Column(Modifier.height(55.dp)) {
        if (story != null && spoilerFree) {
            Spacer(Modifier.height(4.dp))
            // (said on the card in focus only, with the way to the stories: the same line under
            // every card read as a fault repeated, with no way out, critic film round 24)
            // (the hold told with the OK keycap, as the Watchlist and the search tell theirs: in
            // words alone it was a third way of saying it, critic film round 29)
            Column(Modifier.graphicsLayer { alpha = textLit }) {
                Text(
                    text = "Story kept back",
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp, lineHeight = 17.sp).themed(),
                    color = Color.White.copy(alpha = 0.52f),
                    maxLines = 1
                )
                Spacer(Modifier.height(6.dp))
                com.lumera.app.os.OsKeyHint("Hold OK", "Show stories", wordColor = Color.White.copy(alpha = 0.6f), small = true)
            }
        } else if (story != null) {
            Spacer(Modifier.height(4.dp))
            // (cut on a whole word: "naviga…", "s…" read as broken, critic film round 18)
            // (the card in focus tells two lines more, into the room under the row: "Meanwhile, in
            // Osaka…" was cut with 60 px free below, critic film round 67. The row keeps its height)
            val most = if (textLit > 0.5f) 5 else 3
            var shown by remember(story, most) { mutableStateOf(story) }
            Text(
                text = shown,
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp, lineHeight = 17.sp).themed(),
                color = Color.White.copy(alpha = 0.52f + 0.16f * textLit),
                maxLines = most,
                modifier = Modifier.wrapContentHeight(Alignment.Top, unbounded = true),
                overflow = if (shown != story) TextOverflow.Ellipsis else TextOverflow.Clip,
                onTextLayout = { r ->
                    if (shown == story && r.hasVisualOverflow) shown = com.lumera.app.os.osWordCut(story, r.getLineEnd(r.lineCount - 1))
                }
            )
        }
        }
    }
}

/** A length as the OS writes it everywhere: "1 h", "1 h 11 min", "54 min". */
internal fun osLength(minutes: Int): String = when {
    minutes >= 60 && minutes % 60 == 0 -> "${minutes / 60} h"
    minutes >= 60 -> "${minutes / 60} h ${minutes % 60} min"
    else -> "$minutes min"
}
