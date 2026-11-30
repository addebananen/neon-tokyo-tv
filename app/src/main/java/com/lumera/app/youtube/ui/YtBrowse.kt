package com.lumera.app.youtube.ui

import androidx.compose.foundation.focusGroup

import androidx.compose.ui.focus.focusProperties

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Subscriptions
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.lumera.app.ui.components.NeonType
import com.lumera.app.ui.components.glowLayer
import com.lumera.app.youtube.Feed
import com.lumera.app.youtube.YtAccount
import com.lumera.app.youtube.YtModel
import com.lumera.app.youtube.YtRow
import com.lumera.app.youtube.YtScreen
import com.lumera.app.youtube.YtTab
import com.lumera.app.youtube.YtVideo
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/** Opens a card: plays a video or song, or goes into a channel or playlist. */
typealias OpenCard = (video: YtVideo, row: YtRow?, music: Boolean) -> Unit

/** The tabs: a neon rail down the left, the chosen tab's rows beside it, a backdrop of the focused video behind. */
@OptIn(androidx.compose.animation.ExperimentalAnimationApi::class)
@Composable
fun YtTabs(model: YtModel, account: YtAccount?, open: OpenCard, modifier: Modifier = Modifier) {
    val tab by model.tab.collectAsState()
    LaunchedEffect(tab) { model.ensure(tab) }
    Box(modifier.fillMaxSize()) {
        YtBackground()
        Backdrop(model)
        // The rail opens over the rows instead of pushing them: the feed keeps its width, so
        // opening the menu never re-measures every row and picture on each frame
        Box(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize().padding(start = RailClosed)) {
                AnimatedContent(
                    targetState = tab,
                    transitionSpec = {
                        val down = targetState.ordinal > initialState.ordinal
                        // The fade is done below, per draw: AnimatedContent's own fade copied the whole
                        // page into an offscreen buffer every frame of the switch
                        slideInVertically(tween(320)) { h -> if (down) h / 14 else -h / 14 } togetherWith
                            slideOutVertically(tween(220)) { h -> if (down) -h / 20 else h / 20 }
                    },
                    label = "tab"
                ) { t ->
                    val shown by transition.animateFloat(
                        transitionSpec = { if (targetState == androidx.compose.animation.EnterExitState.Visible) tween(260, 60) else tween(160) },
                        label = "tabFade"
                    ) { if (it == androidx.compose.animation.EnterExitState.Visible) 1f else 0f }
                    Box(Modifier.fillMaxSize().graphicsLayer {
                        alpha = shown
                        compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.ModulateAlpha
                    }) {
                    when (t) {
                        YtTab.Home -> FeedScreen(model, model.home, open, hero = true, music = false, empty = "Inga videor just nu")
                        YtTab.Subscriptions -> FeedScreen(model, model.subscriptions, open, hero = true, music = false, empty = "Logga in för att se dina prenumerationer")
                        YtTab.Music -> FeedScreen(model, model.music, open, hero = true, music = true, empty = "Ingen musik just nu")
                        YtTab.Library -> FeedScreen(model, model.library, open, hero = true, music = false, empty = "Logga in för att se ditt bibliotek")
                        YtTab.Search -> YtSearch(model, open)
                        YtTab.Account -> YtAccountScreen(model, account)
                    }
                    }
                }
            }
            YtRail(tab, account, onPick = { model.tab.value = it })
        }
        MiniPlayer(Modifier.align(Alignment.BottomEnd).padding(28.dp), onOpen = { model.push(it) })
    }
}

/**
 * The focused video, large and dim behind the top of the screen. Changes only once focus rests.
 * The next picture fades in over the one showing; alpha is applied per draw (no offscreen
 * layers) and the shade over it is drawn once, not once per picture, so the fade costs the
 * TV's GPU little more than the picture itself.
 */
@Composable
private fun Backdrop(model: YtModel) {
    val focused by model.focused.collectAsState()
    var below by remember { mutableStateOf<YtVideo?>(null) }
    var above by remember { mutableStateOf<YtVideo?>(null) }
    val fade = remember { androidx.compose.animation.core.Animatable(1f) }
    val context = LocalContext.current
    LaunchedEffect(focused) {
        delay(280)
        val next = focused
        if (next?.key == above?.key) return@LaunchedEffect
        // Fades in only once its picture is in memory, never as an empty frame over the last one
        if (next != null) {
            kotlinx.coroutines.withTimeoutOrNull(1_500) {
                coil.Coil.imageLoader(context).execute(ImageRequest.Builder(context).data(next.wideThumb).size(1280, 720).build())
            }
        }
        // An unfinished fade leaves whichever picture shows most underneath
        below = if (fade.value >= 0.5f) above else below
        above = next
        fade.snapTo(0f)
        fade.animateTo(1f, tween(600))
        below = null
    }
    val modulate = androidx.compose.ui.graphics.CompositingStrategy.ModulateAlpha
    Box(Modifier.fillMaxSize()) {
        below?.let { v ->
            androidx.compose.runtime.key(v.key) { BackdropPicture(v, context) { if (above == null) 1f - fade.value else 1f } }
        }
        above?.let { v ->
            androidx.compose.runtime.key(v.key) { BackdropPicture(v, context) { fade.value } }
        }
        if (above != null || below != null) {
            // Night closes in from the left and from below, so text stays readable
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = if (above == null) 1f - fade.value else if (below == null) fade.value else 1f; compositingStrategy = modulate }
                    .background(Brush.horizontalGradient(0.25f to Yt.Deep, 0.62f to Yt.Deep.copy(alpha = 0.55f), 1f to Color.Transparent))
                    .background(Brush.verticalGradient(0.35f to Color.Transparent, 0.75f to Yt.Night))
            )
        }
    }
}

@Composable
private fun BoxScope.BackdropPicture(v: YtVideo, context: android.content.Context, alpha: () -> Float) {
    AsyncImage(
        model = remember(v.key) { ImageRequest.Builder(context).data(v.wideThumb).size(1280, 720).build() },
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = Modifier
            .align(Alignment.TopEnd)
            .fillMaxWidth(0.46f)
            .fillMaxHeight(0.40f)
            .graphicsLayer { this.alpha = 0.32f * alpha(); compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.ModulateAlpha }
    )
}

private val RailClosed = 84.dp

private data class RailItem(val tab: YtTab, val icon: ImageVector)

private val railItems = listOf(
    RailItem(YtTab.Search, Icons.Rounded.Search),
    RailItem(YtTab.Home, Icons.Rounded.Home),
    RailItem(YtTab.Subscriptions, Icons.Rounded.Subscriptions),
    RailItem(YtTab.Music, Icons.Rounded.LibraryMusic),
    RailItem(YtTab.Library, Icons.Rounded.VideoLibrary),
    RailItem(YtTab.Account, Icons.Rounded.AccountCircle)
)

/**
 * The rail: slim icons that open into a glass panel with names while it has focus, the chosen
 * tab marked by a neon bar that glides between them.
 */
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
private fun YtRail(selected: YtTab, account: YtAccount?, onPick: (YtTab) -> Unit) {
    var open by remember { mutableStateOf(false) }
    // Coming into the rail lands on the tab you are on, never on Search just because it is on top
    val requesters = remember { railItems.associate { it.tab to FocusRequester() } }
    val width by animateDpAsState(if (open) 228.dp else RailClosed, spring(dampingRatio = 0.85f, stiffness = 420f), label = "rail")
    val labels by animateFloatAsState(if (open) 1f else 0f, tween(if (open) 260 else 120), label = "labels")
    Column(
        Modifier
            .width(width)
            .fillMaxHeight()
            .drawBehind { drawRect(Brush.horizontalGradient(listOf(Yt.Deep.copy(alpha = 0.92f), Yt.Deep.copy(alpha = 0.6f * labels + 0.2f), Color.Transparent))) }
            .onFocusChanged { open = it.hasFocus }
            .focusProperties { enter = { requesters[selected] ?: FocusRequester.Default } }
            .focusGroup()
            .padding(vertical = 40.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(Modifier.padding(start = 26.dp, bottom = 26.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(32.dp).background(Brush.linearGradient(listOf(Yt.Magenta, Yt.Red)), RoundedCornerShape(9.dp)), contentAlignment = Alignment.Center) {
                Text("▶", style = Yt.body(14.sp, Color.White, FontWeight.Bold))
            }
            Text(
                "YouTube", style = NeonType.headline(20.sp), maxLines = 1,
                modifier = Modifier.padding(start = 12.dp).graphicsLayer { alpha = labels; translationX = -12.dp.toPx() * (1 - labels) }
            )
        }
        railItems.forEach { item ->
            RailButton(item, selected == item.tab, { labels }, account, onPick, Modifier.focusRequester(requesters.getValue(item.tab)))
        }
    }
}

@Composable
private fun RailButton(item: RailItem, selected: Boolean, labels: () -> Float, account: YtAccount?, onPick: (YtTab) -> Unit, modifier: Modifier = Modifier) {
    var focused by remember { mutableStateOf(false) }
    val lit by animateFloatAsState(if (focused) 1f else 0f, Yt.focusSpring, label = "lit")
    val mark by animateFloatAsState(if (selected) 1f else 0f, spring(dampingRatio = 0.6f, stiffness = 380f), label = "mark")
    Row(
        modifier
            .padding(horizontal = 14.dp)
            .fillMaxWidth()
            .height(48.dp)
            .graphicsLayer { scaleX = 1f + 0.04f * lit; scaleY = 1f + 0.04f * lit }
            .clip(RoundedCornerShape(14.dp))
            .background(Color.White.copy(alpha = 0.10f * lit))
            .onFocusChanged { focused = it.isFocused }
            .clickable(remember { MutableInteractionSource() }, indication = null) { onPick(item.tab) },
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier
                .padding(start = 2.dp)
                .width(4.dp)
                .height(22.dp)
                .graphicsLayer { scaleY = mark; alpha = mark }
                .background(Brush.verticalGradient(listOf(Yt.Magenta, Yt.Cyan)), RoundedCornerShape(2.dp))
        )
        Box(Modifier.padding(start = 14.dp).size(26.dp), contentAlignment = Alignment.Center) {
            if (item.tab == YtTab.Account && account?.avatar != null) {
                AsyncImage(account.avatar, null, Modifier.size(26.dp).clip(CircleShape))
            } else {
                Icon(item.icon, null, tint = if (selected || focused) Yt.Text else Yt.Muted, modifier = Modifier.size(24.dp))
            }
        }
        Text(
            item.tab.label,
            style = Yt.body(15.sp, if (selected || focused) Yt.Text else Yt.Muted, FontWeight.Medium),
            maxLines = 1,
            modifier = Modifier.padding(start = 16.dp).graphicsLayer { val l = labels(); alpha = l; translationX = -10.dp.toPx() * (1 - l) }
        )
    }
    // Moving along the rail switches tabs as the YouTube TV app does, once focus rests on one:
    // passing over three tabs no longer builds three whole pages on the way
    LaunchedEffect(focused, selected) {
        if (focused && !selected) {
            delay(220)
            onPick(item.tab)
        }
    }
}

/**
 * A tab of rows. With [hero], the focused card's title and details stand large above the rows.
 */
@Composable
fun FeedScreen(
    model: YtModel,
    feed: MutableStateFlow<Feed>,
    open: OpenCard,
    hero: Boolean,
    music: Boolean,
    empty: String
) {
    val raw by feed.collectAsState()
    // Home: where you left off first, then your recommendations, with one row of Shorts a few rows down
    val isHome = feed === model.home
    val extras by model.homeExtras.collectAsState()
    val state = remember(raw, extras, isHome) { if (isHome) raw.copy(rows = com.lumera.app.youtube.HomeRows.arrange(raw.rows, extras)) else raw }
    val list = rememberLazyListState()
    val first = remember { FocusRequester() }
    val scope = rememberCoroutineScope()
    // Back from deep in the feed glides up to the first row first, as on YouTube's TV app
    val deep by remember { androidx.compose.runtime.derivedStateOf { list.firstVisibleItemIndex > 0 } }
    androidx.activity.compose.BackHandler(enabled = deep) {
        scope.launch {
            list.animateScrollToItem(0)
            runCatching { first.requestFocus() }
        }
    }
    // The pictures of the first cards of each row are fetched as soon as the rows arrive, so
    // stepping down shows each row whole instead of its pictures popping in one by one
    val context = androidx.compose.ui.platform.LocalContext.current
    val density = androidx.compose.ui.platform.LocalDensity.current
    val fetched = remember { HashSet<String>() }
    LaunchedEffect(state.rows) {
        val loader = coil.Coil.imageLoader(context)
        state.rows.take(8).forEach { row ->
            val square = music && row.items.firstOrNull()?.kind != YtVideo.Kind.Channel
            row.items.take(6).forEach { v ->
                // Each picture once: the rows arrive in pieces and the same ones were asked again
                val url = v.thumb ?: return@forEach
                if (!fetched.add(url)) return@forEach
                val channel = v.kind == YtVideo.Kind.Channel
                val w = with(density) { (if (square || channel) Yt.SquareCard else Yt.CardWidth).roundToPx() }
                loader.enqueue(
                    coil.request.ImageRequest.Builder(context).data(v.thumb)
                        .size(w, if (square || channel) w else w * 9 / 16).build()
                )
            }
        }
    }
    // The first visit lands on the first card, as YouTube does; coming back keeps where you were
    LaunchedEffect(state.rows.isNotEmpty()) {
        if (state.rows.isNotEmpty() && model.lastFocus == null) runCatching { delay(120); first.requestFocus() }
    }
    Column(Modifier.fillMaxSize()) {
        if (hero) Hero(model, music, onSearch = { model.tab.value = com.lumera.app.youtube.YtTab.Search })
        when {
            state.rows.isEmpty() && state.loading -> YtSkeletonRows(square = music)
            state.rows.isEmpty() -> EmptyNote(state.error ?: empty)
            else -> YtRowsPivot { LazyColumn(
                state = list,
                contentPadding = PaddingValues(top = 0.dp, bottom = 120.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                itemsIndexed(state.rows, key = { i, r -> "${r.title}#$i" }) { i, row ->
                    val squareRow = music && row.items.firstOrNull()?.kind != YtVideo.Kind.Channel
                    val shortsRow = !music && com.lumera.app.youtube.HomeRows.isShorts(row)
                    YtRowView(
                        row,
                        onOpen = { v, r -> open(v, r, music) },
                        onFocused = { model.focused.value = it },
                        onNeedMore = { model.more(feed, it) },
                        square = squareRow,
                        vertical = shortsRow,
                        firstRequester = if (i == 0) first else null
                    )
                }
                if (state.loading) item { Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { NeonSpinner(size = 36.dp) } }
            } }
        }
    }
}

/**
 * A slim line above the rows: what the focused card is, and the search. It used to be a big
 * two-line headline taking a fifth of the screen; now the rows start high and more of them show.
 */
@Composable
private fun Hero(model: YtModel, music: Boolean, onSearch: () -> Unit) {
    // The title follows focus once it rests (140 ms), so a held arrow doesn't stack a dozen
    // half-faded titles and relayout the headline on every card it passes
    var focused by remember { mutableStateOf(model.focused.value) }
    LaunchedEffect(model) {
        model.focused.collectLatest { v ->
            if (focused != null) delay(140)
            focused = v
        }
    }
    Row(
        Modifier.fillMaxWidth().height(96.dp).padding(start = 56.dp, top = 26.dp, end = 40.dp),
        verticalAlignment = Alignment.Top
    ) {
        Box(Modifier.weight(1f)) {
            AnimatedContent(
                focused,
                transitionSpec = { (fadeIn(tween(220)) + slideInVertically(tween(260)) { it / 5 }) togetherWith fadeOut(tween(120)) },
                contentKey = { it?.key },
                label = "hero"
            ) { v ->
                // The glowing title is drawn once into a layer of its own and reused while rows scroll
                Column(Modifier.glowLayer()) {
                    if (v == null) {
                        Text(if (music) "MUSIK" else "YOUTUBE", style = NeonType.eyebrow(11.sp))
                        Text(if (music) "Din musik" else "För dig", style = NeonType.headline(24.sp, if (music) Yt.Cyan else Yt.Magenta))
                    } else {
                        val eyebrow = when {
                            v.isLive -> "● LIVE"
                            v.isShorts -> "SHORTS"
                            v.kind == YtVideo.Kind.Channel -> "KANAL"
                            v.kind == YtVideo.Kind.Playlist -> "SPELLISTA"
                            v.kind == YtVideo.Kind.Music || music -> "MUSIK"
                            else -> "VIDEO"
                        }
                        val meta = listOf(v.channel, v.subtitle.takeIf { it != v.channel }.orEmpty(), formatDuration(v.durationMs))
                            .filter { it.isNotBlank() }.joinToString("  •  ")
                        Text(
                            if (meta.isEmpty()) eyebrow else "$eyebrow   ·   $meta",
                            style = NeonType.eyebrow(11.sp, if (v.isLive) Yt.Red else Yt.Cyan),
                            maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            v.title, style = NeonType.headline(24.sp, if (music) Yt.Cyan else Yt.Magenta),
                            maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
        Spacer(Modifier.width(24.dp))
        SearchPill(onSearch)
    }
}

/** The search, always at the top right: Up from the first row lands on it. */
@Composable
private fun SearchPill(onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val lit by animateFloatAsState(if (focused) 1f else 0f, Yt.focusSpring, label = "searchLit")
    Row(
        Modifier
            .padding(top = 4.dp)
            .graphicsLayer { val sc = 1f + 0.06f * lit; scaleX = sc; scaleY = sc }
            .onFocusChanged { focused = it.isFocused }
            .clickable(remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, indication = null, onClick = onClick)
            .drawBehind {
                val r = androidx.compose.ui.geometry.CornerRadius(size.height / 2f)
                drawRoundRect(androidx.compose.ui.graphics.lerp(Color(0x26FFFFFF), Color.White, lit), cornerRadius = r)
                drawRoundRect(Color.White.copy(alpha = 0.22f * (1f - lit)), cornerRadius = r, style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()))
            }
            .padding(horizontal = 18.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val ink = androidx.compose.ui.graphics.lerp(Color.White, Yt.Night, lit)
        Icon(Icons.Rounded.Search, null, tint = ink, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Text("Sök på YouTube", style = Yt.body(14.sp, ink, FontWeight.Medium))
    }
}

/** A grid of one group: a playlist, history, a channel's videos. */
@Composable
fun YtGridScreen(model: YtModel, screen: YtScreen.Grid, open: OpenCard) {
    var row by remember(screen) { mutableStateOf<YtRow?>(null) }
    var loading by remember(screen) { mutableStateOf(true) }
    val scope = rememberCoroutineScope()
    val first = remember { FocusRequester() }
    LaunchedEffect(screen) {
        row = runCatching { screen.load() }.getOrNull()
        loading = false
    }
    LaunchedEffect(row != null) { if (row != null) runCatching { delay(60); first.requestFocus() } }
    Box(Modifier.fillMaxSize()) {
        YtBackground()
        Column(Modifier.fillMaxSize().padding(top = 44.dp)) {
            SectionTitle(screen.title, screen.eyebrow, Modifier.padding(start = 56.dp, bottom = 12.dp))
            val r = row
            // A playlist plays straight through, or mixed up, from here
            val playable = r?.items?.filter { it.playable }.orEmpty()
            if (playable.size > 1) {
                val asMusic = playable.count { it.kind == YtVideo.Kind.Music } > playable.size / 2
                Row(Modifier.padding(start = 56.dp, bottom = 4.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    TextChip("▶  Spela allt", lit = true) { open(playable.first(), r!!.copy(items = playable), asMusic) }
                    TextChip("⤮  Blanda") { val mixed = playable.shuffled(); open(mixed.first(), r!!.copy(items = mixed), asMusic) }
                }
            }
            when {
                r == null && loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { NeonSpinner() }
                r == null -> EmptyNote("Det här gick inte att hämta just nu")
                else -> {
                    val music = r.items.count { it.kind == YtVideo.Kind.Music } > r.items.size / 2
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(if (music) 5 else 4),
                        contentPadding = PaddingValues(start = 56.dp, end = 56.dp, top = 12.dp, bottom = 96.dp),
                        horizontalArrangement = Arrangement.spacedBy(22.dp),
                        verticalArrangement = Arrangement.spacedBy(26.dp)
                    ) {
                        itemsIndexed(r.items, key = { i, v -> "${v.key}#$i" }) { i, v ->
                            if (i >= r.items.size - 8 && r.canGrow) {
                                LaunchedEffect(r.items.size) {
                                    val more = runCatching { com.lumera.app.youtube.YtEngine.more(r) }.getOrNull()
                                    row = r.grownBy(more)
                                }
                            }
                            YtCard(
                                v,
                                onClick = { open(v, r, music) },
                                onFocused = { model.focused.value = v },
                                square = music,
                                modifier = if (i == 0) Modifier.focusRequester(first) else Modifier,
                                fill = true
                            )
                        }
                    }
                }
            }
        }
    }
}

/** A channel: its avatar and name, then its shelves (videos, playlists, live) as rows. */
@Composable
fun YtChannelScreen(model: YtModel, screen: YtScreen.Channel, open: OpenCard) {
    val feed = remember(screen) { MutableStateFlow(Feed(loading = true)) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(screen) {
        val rows = mutableListOf<YtRow>()
        runCatching {
            com.lumera.app.youtube.YtEngine.channel(screen.channelId).collect { chunk ->
                rows += chunk
                feed.value = Feed(rows.toList().take(16), loading = true, loadedAt = 1)
                if (rows.size >= 16) return@collect
            }
        }
        feed.value = feed.value.copy(loading = false, error = if (rows.isEmpty()) "Kanalen gick inte att öppna" else null)
    }
    val state by feed.collectAsState()
    val first = remember { FocusRequester() }
    LaunchedEffect(state.rows.isNotEmpty()) { if (state.rows.isNotEmpty()) runCatching { delay(80); first.requestFocus() } }
    Box(Modifier.fillMaxSize()) {
        YtBackground()
        Column(Modifier.fillMaxSize().padding(top = 44.dp)) {
            SectionTitle(screen.title, "KANAL", Modifier.padding(start = 56.dp, bottom = 18.dp))
            when {
                state.rows.isEmpty() && state.loading -> YtSkeletonRows()
                state.rows.isEmpty() -> EmptyNote(state.error ?: "Kanalen är tom")
                else -> YtRowsPivot { LazyColumn(contentPadding = PaddingValues(bottom = 96.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    itemsIndexed(state.rows, key = { i, r -> "${r.title}#$i" }) { i, row ->
                        YtRowView(
                            row,
                            onOpen = { v, r -> open(v, r, false) },
                            onFocused = { model.focused.value = it },
                            onNeedMore = { r -> scope.launch { model.more(feed, r) } },
                            firstRequester = if (i == 0) first else null
                        )
                    }
                } }
            }
        }
    }
}

/** Rows glide up so the focused row (its title included) sits at one calm place near the top. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
internal fun YtRowsPivot(content: @Composable () -> Unit) {
    val density = androidx.compose.ui.platform.LocalDensity.current
    val pivot = remember(density) { com.lumera.app.ui.home.FocusPivotSpec(customOffset = with(density) { 48.dp.toPx() }) }
    androidx.compose.runtime.CompositionLocalProvider(androidx.compose.foundation.gestures.LocalBringIntoViewSpec provides pivot, content = content)
}
