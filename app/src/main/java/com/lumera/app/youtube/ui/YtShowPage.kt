package com.lumera.app.youtube.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import androidx.compose.ui.unit.sp
import com.lumera.app.ui.motion.Glide
import com.lumera.app.youtube.LocalResume
import com.lumera.app.youtube.YtModel
import com.lumera.app.youtube.YtScreen
import com.lumera.app.youtube.YtSeries
import com.lumera.app.youtube.YtShows
import com.lumera.app.youtube.YtVideo
import kotlinx.coroutines.delay

/** Neon Tokyo OS: what a card calls its video, where the page already says part of its name (null: its title). */
internal val LocalYtTitleAs = androidx.compose.runtime.staticCompositionLocalOf<((YtVideo) -> String?)?> { null }

/**
 * Neon Tokyo OS: a show's page: its name and whose it is over the picture of the episode to go on
 * with, that episode a press away, and every episode found in its order, each with how far it was
 * seen here. It opens at once with the episodes known on this TV and fills in as the channel's own
 * are found ([YtShows.find]), the card in focus staying where it is.
 */
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
internal fun YtShowScreen(
    model: YtModel, screen: YtScreen.Show, open: OpenCard,
    /** the head's own buttons: they play, whatever a card picked while something plays does */
    play: OpenCard = open
) {
    val show = screen.show
    DisposableEffect(Unit) { YtFocusSpot.holdSmall(show, true); onDispose { YtFocusSpot.holdSmall(show, false) } }
    var looking by remember(show.id) { mutableStateOf(!YtShows.complete(show)) }
    var again by remember(show.id) { mutableStateOf(0) }
    LaunchedEffect(show.id, again) {
        looking = !YtShows.complete(show)
        YtShows.find(show)
        looking = false
        // (YouTube didn't answer: asked again by itself, a little later each time; the page stood with
        // "1 episode" as if that was all there is, run 1056; critic round 77)
        if (!YtShows.complete(show) && again < 3) { delay(20_000L * (again + 1)); again++ }
    }
    // (the network back: what it couldn't find then is looked for again)
    LaunchedEffect(show.id) { model.networkBack.collect { if (!YtShows.complete(show)) again++ } }
    val grown by YtShows.grown.collectAsState()
    val seenNow by LocalResume.version.collectAsState()
    val whole = remember(show, grown, seenNow) { YtShows.page(show) }
    val on = remember(whole) { YtShows.goOn(show, whole.items) }
    // (a show of several seasons a season at a time, from the one it is at: function critic round 46)
    val seasons = remember(whole) { whole.items.mapNotNull { v -> YtSeries.of(v.title)?.season?.takeIf { it > 0 } }.distinct().sorted() }
    var picked by androidx.compose.runtime.saveable.rememberSaveable(show.id) { mutableStateOf<Int?>(null) }
    // (the season in focus is shown once the focus rests on it: a held arrow filled the page with
    // every season it went past, the speed critic, round 24)
    var resting by remember(show.id) { mutableStateOf<Int?>(null) }
    LaunchedEffect(resting) {
        if (resting == null || resting == picked) return@LaunchedEffect
        delay(180)
        picked = resting
    }
    val season = if (seasons.size < 2) null else picked?.takeIf { it in seasons } ?: (on ?: whole.items.firstOrNull())?.let { YtSeries.of(it.title)?.season }?.takeIf { it in seasons } ?: seasons.first()
    val row = remember(whole, season) { if (season == null) whole else whole.copy(items = whole.items.filter { v -> YtSeries.of(v.title)?.season.let { it == season || (it == 0 && season == seasons.first()) } }) }
    val items = row.items
    DisposableEffect(whole) { YtCardMenu.episodes = whole.items; onDispose { YtCardMenu.episodes = emptyList() } }
    val channel = remember(whole) { YtShows.channelOf(whole.items + show.known) ?: "" }
    val at = items.indexOfFirst { it.id == on?.id }.coerceAtLeast(0)
    val grid = rememberLazyGridState(initialFirstVisibleItemIndex = at)
    val here = remember { FocusRequester() }
    // The episode to go on with has the focus, until a key says otherwise
    var moved by remember(show.id) { mutableStateOf(false) }
    LaunchedEffect(picked) { if (picked != null) runCatching { grid.scrollToItem(at) } }
    LaunchedEffect(on?.id, items.isEmpty()) {
        if (moved || items.isEmpty()) return@LaunchedEffect
        delay(60)
        runCatching { grid.scrollToItem(at) }
        delay(30)
        runCatching { here.requestFocus() }
    }
    val called = remember(whole) { YtShows.called(show, whole.items) }
    val names = remember(whole) { whole.items.associate { it.id to YtSeries.ownName(it.title, called) } }
    val titleAs: (YtVideo) -> String? = remember(names) { { v: YtVideo -> names[v.id] } }
    // (past the first episodes the head is one line: it took the room of a row, and the picture behind
    // it stood still while the page went by; looks critic round 66)
    val folded by remember { derivedStateOf { moved && grid.firstVisibleItemIndex > 0 } }
    val fold by animateFloatAsState(if (folded) 1f else 0f, spring(1f, Glide.PRESS), label = "showHead")
    Box(Modifier.fillMaxSize().onPreviewKeyEvent { moved = true; false }) {
        YtBackground()
        val face = on ?: whole.items.lastOrNull()
        val heroUp = with(LocalDensity.current) { 262.dp.toPx() }
        if (face != null) {
            var step by remember(face.id) { mutableStateOf(0) }
            // (its sharpest still; one that was never made gives way to the one every video has)
            // (a frame of it first, for the show's name to stand over: [frameFor])
            val frame = frameFor(face.id, large = true)
            val still = if (frame == null) null else (listOfNotNull(frame.takeIf { it.isNotEmpty() }) + listOf("maxresdefault", "hq720", "hqdefault").map { "https://i.ytimg.com/vi/${face.id}/$it.jpg" }).getOrNull(step)
            if (still != null) ArtistHero(still, what = "show", onFail = { step++ }, behind = true) { fold * heroUp }
        }
        // (read as it is laid out: read as it is composed, the page was made anew with every frame of it)
        Column(Modifier.fillMaxSize().layout { m, c ->
            val top = (44.dp - 20.dp * fold).roundToPx()
            val p = m.measure(c.offset(vertical = -top))
            layout(p.width, p.height + top) { p.place(0, top) }
        }) {
                val word = whole.items.firstOrNull()?.let { YtSeries.allWord(it.title).removePrefix("All ") } ?: "episodes"
                val seen = whole.items.count { it.watchedPercent >= 95 }
                val facts = listOfNotNull(
                        channel.takeIf { it.isNotEmpty() },
                        if (looking && whole.items.size < 2) " ".takeIf { channel.isEmpty() } else if (looking) "${whole.items.size}+ $word" else if (!YtShows.complete(show)) "The rest didn\u2019t come" else "${whole.items.size} ${if (whole.items.size == 1) word.removeSuffix("s") else word}",
                        if (seen > 0 && seen == whole.items.size && !looking) "All seen" else if (seen > 0) "$seen seen" else null
                    ).joinToString("  \u00B7  ")
                AnimatedContent(
                    folded, modifier = Modifier.padding(start = YtPageGutter, end = YtPageGutter),
                    transitionSpec = { fadeIn(tween(200, 60)) togetherWith fadeOut(tween(110)) using SizeTransform(clip = false) { _, _ -> spring(1f, Glide.PRESS) } }, label = "showName"
                ) { small ->
                    if (small) Row(verticalAlignment = Alignment.Bottom) {
                        Text(called, style = YtType.headline(20.sp), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false).alignByBaseline())
                        Text(facts, style = Yt.body(13.sp, Yt.Muted), maxLines = 1, modifier = Modifier.padding(start = 18.dp).alignByBaseline())
                    }
                    else Column(Modifier.widthIn(max = 560.dp)) {
                        Text("SERIES", style = YtType.eyebrow(11.sp))
                        Text(called, style = YtType.headline(28.sp), maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(facts, style = Yt.body(13.sp, Yt.Muted), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
                    }
                }
            Row(Modifier.padding(start = YtPageGutter, top = 12.dp, bottom = 4.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                val first = whole.items.firstOrNull()
                // (one button whatever it says, so the focus stays on it as the last episode ends)
                (on ?: first)?.let { v ->
                    TextChip("${if (on == null) "Play again from" else if (v.watchedPercent >= 1 && !com.lumera.app.youtube.YtLists.over(v.watchedPercent, v.durationMs)) "Continue" else "Play"} ${said(v.title)}", lit = true, icon = Icons.Rounded.PlayArrow) { play(v, whole, false) }
                }
                if (on != null && first != null && first.id != on.id) TextChip("Start from ${said(first.title)}") { play(first, whole, false) }
                // (it stays while it looks: it went from under the thumb, and the focus with it; critic round 78)
                if (!YtShows.complete(show) && (!looking || again > 0)) TextChip(if (looking) "Looking\u2026" else "Try again") { if (!looking) { looking = true; again++ } }
            }
            if (season != null) {
                val spots = remember(seasons) { seasons.associateWith { FocusRequester() } }
                Row(
                    // (as many as there are, scrolled along: past eight they had no room)
                    // (left before it came to rest: the season shown stays, never swapped under the card in focus)
                    Modifier.onFocusChanged { if (!it.hasFocus) resting = picked }
                        .focusProperties { enter = { spots[season] ?: FocusRequester.Default } }.focusGroup()
                        .horizontalScroll(rememberScrollState()).padding(start = YtPageGutter, end = YtPageGutter, top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    seasons.forEach { n -> TextChip("Season $n", lit = n == season, chosen = n == season, filter = true, modifier = Modifier.focusRequester(spots.getValue(n)).onFocusChanged { if (it.isFocused) resting = n }) { resting = n; picked = n } }
                }
            }
            CompositionLocalProvider(LocalYtTitleAs provides titleAs, LocalYtOwnChannel provides channel.ifEmpty { null }) {
                // (a row in focus stands whole under the head, never the half of one)
                YtRowsPivot(at = 40.dp) { LazyVerticalGrid(
                    state = grid,
                    modifier = Modifier
                        .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                        .drawWithContent {
                            drawContent()
                            // (wholly gone under the buttons: the row above ended in a ghost of its facts there)
                            if (grid.canScrollBackward) drawRect(Brush.verticalGradient(0f to Color.Transparent, 0.6f to Color.Transparent, 1f to Color.Black, startY = 0f, endY = 38.dp.toPx()), blendMode = BlendMode.DstIn)
                        },
                    columns = GridCells.Fixed(4),
                    contentPadding = PaddingValues(start = YtPageGutter, end = YtPageGutter, top = 12.dp, bottom = 96.dp),
                    horizontalArrangement = Arrangement.spacedBy(22.dp),
                    verticalArrangement = Arrangement.spacedBy(26.dp)
                ) {
                    itemsIndexed(items, key = { _, v -> v.id }) { i, v ->
                        YtCard(
                            v, onClick = { open(v, whole, false) }, onFocused = { model.focused.value = v },
                            modifier = if (i == at) Modifier.focusRequester(here) else Modifier, fill = true
                        )
                    }
                } }
            }
        }
    }
}

/** "episode 8", "S2 E8": an episode's number inside a sentence. */
private fun said(title: String): String {
    val l = YtSeries.label(title) ?: return "it"
    return if (l.length > 1 && l[1].isLowerCase()) l.replaceFirstChar { it.lowercaseChar() } else l
}
