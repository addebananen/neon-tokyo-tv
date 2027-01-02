package com.lumera.app.youtube.ui

import com.lumera.app.ui.motion.osTopFade
import com.lumera.app.ui.motion.osTrailingFade

import androidx.compose.foundation.focusGroup
import com.lumera.app.os.osArrive
import com.lumera.app.os.osEn

import androidx.compose.ui.focus.focusProperties

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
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
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Subscriptions
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material3.Icon
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.Celebration
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.layout
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.focus.focusRestorer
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
import com.lumera.app.youtube.Feed
import com.lumera.app.youtube.YtAccount
import com.lumera.app.youtube.YtModel
import com.lumera.app.youtube.YtRow
import com.lumera.app.youtube.YtScreen
import com.lumera.app.youtube.YtTab
import com.lumera.app.youtube.YtVideo
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import androidx.compose.foundation.gestures.animateScrollBy
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.takeWhile
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.aspectRatio

/** Opens a card: plays a video or song, or goes into a channel or playlist. */
typealias OpenCard = (video: YtVideo, row: YtRow?, music: Boolean) -> Unit

/** The tabs: a neon rail down the left, the chosen tab's rows beside it, a backdrop of the focused video behind. */
@OptIn(androidx.compose.animation.ExperimentalAnimationApi::class)
@Composable
fun YtTabs(model: YtModel, account: YtAccount?, open: OpenCard, modifier: Modifier = Modifier, onShorts: ((YtVideo, YtRow) -> Unit)? = null, onDoor: ((YtVideo) -> Unit)? = null) {
    val tab by model.tab.collectAsState()
    val guest by com.lumera.app.youtube.YtGuest.on.collectAsState()
    LaunchedEffect(tab) { model.ensure(tab) }
    Box(modifier.fillMaxSize()) {
        YtBackground()
        var railOpen by remember { mutableStateOf(false) }
        // The rail opens over the rows instead of pushing them: the feed keeps its width, so
        // opening the menu never re-measures every row and picture on each frame
        Box(Modifier.fillMaxSize()) {
            val railSpots = remember { railItems.associate { it.tab to FocusRequester() } }
            val across = androidx.compose.ui.platform.LocalFocusManager.current
            Box(Modifier.fillMaxSize().padding(start = RailClosed).onFocusChanged { model.pageHeld = it.hasFocus }
                // (Left from what stands at the page's own left edge is the menu, however narrow it is: the menu's
                // buttons are as wide as when it is open, and Home's Play ended before they did, so nothing
                // lay to its left; the walk of round 76)
                .then(if (!com.lumera.app.os.NeonOs.active) Modifier else Modifier.onKeyEvent { e ->
                    if (e.key != androidx.compose.ui.input.key.Key.DirectionLeft || e.type != androidx.compose.ui.input.key.KeyEventType.KeyDown) return@onKeyEvent false
                    if (!across.moveFocus(androidx.compose.ui.focus.FocusDirection.Left) && e.nativeKeyEvent.repeatCount == 0) runCatching { railSpots[tab]?.requestFocus() }
                    true
                })) {
                // (Neon Tokyo OS: a tab left is come back to where it was, its rows' places too; critic round 80)
                val tabPlaces = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
                AnimatedContent(
                    targetState = tab,
                    transitionSpec = {
                        val down = targetState.ordinal > initialState.ordinal
                        // The fade is done below, per draw: AnimatedContent's own fade copied the whole
                        // page into an offscreen buffer every frame of the switch
                        slideInVertically(tween(240)) { h -> if (down) h / 14 else -h / 14 } togetherWith
                            slideOutVertically(tween(220)) { h -> if (down) -h / 20 else h / 20 }
                    },
                    label = "tab"
                ) { t ->
                    val shown by transition.animateFloat(
                        transitionSpec = { if (targetState == androidx.compose.animation.EnterExitState.Visible) tween(260, 60) else tween(160) },
                        label = "tabFade"
                    ) { if (it == androidx.compose.animation.EnterExitState.Visible) 1f else 0f }
                    val depth = com.lumera.app.ui.motion.NeonMotion.enabled
                    Box(Modifier.fillMaxSize().graphicsLayer {
                        alpha = shown
                        compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.ModulateAlpha
                        // Neon Tokyo OS: the new tab comes forward out of depth, the old one passes you
                        if (depth && shown < 1f) {
                            val coming = transition.targetState == androidx.compose.animation.EnterExitState.Visible
                            val z = if (coming) 0.965f + 0.035f * shown else 1f + 0.025f * (1f - shown)
                            scaleX = z
                            scaleY = z
                        }
                    }) {
                    // (Neon Tokyo OS: Google signed the account out: the empty tabs say so, not as if no one had
                    // ever signed in; [YtEngine.lost])
                    val lost = com.lumera.app.youtube.YtEngine.lost.collectAsState().value?.takeIf { account == null && !guest }
                    val page: @Composable () -> Unit = { when (t) {
                        YtTab.Home -> FeedScreen(model, model.home, open, onDoor = onDoor, hero = true, music = false, empty = osEn("Inga videor just nu", "No videos right now"))
                        YtTab.Subscriptions -> FeedScreen(model, model.subscriptions, open, onDoor = onDoor, hero = true, music = false, empty = if (guest) "Nothing here yet\nChannels a guest follows show here until they leave"
                            else if (lost != null) "${lost.name} is signed out\nGoogle asked for a new sign-in. Sign in again and your subscriptions are back"
                            else osEn("Logga in för att se dina prenumerationer", "Sign in to see your subscriptions, or Follow a channel on its page"), onSignIn = if (account == null && !guest) ({ model.push(com.lumera.app.youtube.YtScreen.SignIn) }) else null)
                        YtTab.Music -> FeedScreen(model, model.music, open, onDoor = onDoor, hero = true, music = true, empty = osEn("Ingen musik just nu", "No music right now"))
                        YtTab.Library -> FeedScreen(model, model.library, open, onDoor = onDoor, hero = true, music = false, empty = if (guest) "Nothing here yet\nWhat a guest watches and likes shows here until they leave"
                            else if (lost != null) "${lost.name} is signed out\nGoogle asked for a new sign-in. Sign in again and your library is back"
                            else if (com.lumera.app.os.NeonOs.active && account == null)
                            // (signed out, what this TV keeps by itself comes first, Sign in after it: function critic round 19)
                            osEn("Inget sparat på TV:n än\nVideor du tittar på här, gillningar och Se senare hamnar här. Logga in för ditt YouTube-bibliotek",
                                "Nothing kept on this TV yet\nVideos you watch here, your likes and Watch later show up here. Sign in for your YouTube library")
                            else osEn("Logga in för att se ditt bibliotek", "Sign in to see your library"), onSignIn = if (account == null && !guest) ({ model.push(com.lumera.app.youtube.YtScreen.SignIn) }) else null)
                        YtTab.Explore -> FeedScreen(model, model.explore, open, onDoor = onDoor, hero = true, music = false, empty = osEn("Inget att utforska just nu", "Nothing to explore right now"))
                        YtTab.Search -> YtSearch(model, open)
                        YtTab.Account -> YtAccountScreen(model, account)
                        // (Shorts is never a page: its rail button opens the Shorts player)
                        YtTab.Shorts -> FeedScreen(model, model.home, open, onDoor = onDoor, hero = true, music = false, empty = osEn("Inga videor just nu", "No videos right now"))
                    } }
                    if (com.lumera.app.os.NeonOs.active && model.feedOf(t) != null && t != YtTab.Search && t != YtTab.Shorts) tabPlaces.SaveableStateProvider("$t ${model.places.intValue}") { page() } else page()
                    }
                }
            }
            // While the menu is open the page dims behind it, so the panel reads as a layer above
            // the rows instead of text written over them
            // (drawn as a plain rectangle read while drawing: no full-screen layer, no recomposition)
            val scrim = remember { androidx.compose.animation.core.Animatable(0f) }
            LaunchedEffect(railOpen) { scrim.animateTo(if (railOpen) 1f else 0f, tween(if (railOpen) 220 else 160)) }
            val os = com.lumera.app.os.NeonOs.active
            Box(Modifier.fillMaxSize().drawBehind {
                val a = scrim.value
                if (a <= 0.005f) return@drawBehind
                drawRect(Color.Black, alpha = 0.62f * a)
                // Neon Tokyo OS: deeper still along the open menu's edge, so a page title the menu
                // cuts in half there sinks away instead of showing its last letters (round 29)
                if (os) {
                    val edge = RailOpen.toPx()
                    val reach = 200.dp.toPx()
                    drawRect(
                        androidx.compose.ui.graphics.Brush.horizontalGradient(
                            0f to Color.Black.copy(alpha = 0.32f * a), 1f to Color.Transparent,
                            startX = edge, endX = edge + reach
                        ),
                        topLeft = androidx.compose.ui.geometry.Offset(edge, 0f),
                        size = androidx.compose.ui.geometry.Size(reach, size.height)
                    )
                }
            })
            val shortsScope = rememberCoroutineScope()
            val shortsJob = remember { arrayOfNulls<kotlinx.coroutines.Job>(1) }
            androidx.compose.runtime.DisposableEffect(Unit) { onDispose { com.lumera.app.youtube.YtPlayback.shortsAgain = null } }
            // (Neon Tokyo OS: a red dot on Subscriptions while one of one's channels streams)
            val homeMore by model.homeExtras.collectAsState()
            val onesLive = com.lumera.app.os.NeonOs.active && homeMore.subs?.items?.any { it.isLive } == true
            YtRail(tab, account, requesters = railSpots, live = onesLive, asleep = com.lumera.app.os.NeonOs.active && !model.touched, may = { !com.lumera.app.os.NeonOs.active || model.menuMay() }, onPlaying = { model.push(YtScreen.NowPlaying) }, onOpen = { railOpen = it; model.railOpen = it }, onPick = { picked ->
                // Neon Tokyo OS: Search from the music (its tab, or with Now Playing open) searches
                // YouTube Music first, as the music tab's own pill does; asked as the tab is left,
                // by focus or by OK alike (function critic round 7: by focus it kept the last
                // search's kind, by OK it read the tab once it was already Search)
                if (picked == YtTab.Search && com.lumera.app.os.NeonOs.active) {
                    shortsJob[0]?.cancel()
                    if (model.tab.value != YtTab.Search) model.openSearch(music = model.tab.value == YtTab.Music || model.stack.value.any { it == YtScreen.NowPlaying }, focus = false)
                    return@YtRail
                }
                if (picked != YtTab.Shorts) { shortsJob[0]?.cancel(); model.tab.value = picked; return@YtRail }
                // Neon Tokyo OS: Shorts opens straight into the Shorts player, as on YouTube's TV app
                // (straight in even while music or the corner video plays: through the card's way a
                // Short asked "Play or queue", and could end up in the music's queue; critic round 4)
                // (one ask at a time, and a slow answer opens nothing once you have moved on: critic
                // round 5 found a late answer taking over another screen)
                // (unless one went Back from it: pressed again it begins again, a dead press for as long as the
                // first ask took; critic round 76)
                if (shortsJob[0]?.isActive == true) {
                    if (!com.lumera.app.os.NeonOs.active || com.lumera.app.youtube.YtPlayback.shortsAwaited()) return@YtRail
                    shortsJob[0]?.cancel()
                }
                val stackWas = model.stack.value
                val tabWas = model.tab.value
                val pb = com.lumera.app.youtube.YtPlayback
                fun begin() { shortsJob[0] = shortsScope.launch {
                    val known = model.homeExtras.value.shorts
                    // (the player opens at the press, on the Short's own empty frame: it was a note at the top of
                    // the page for as long as YouTube took; critic round 75)
                    val ready = known?.items.orEmpty().filter { it.playable }.let { l -> l.isNotEmpty() && com.lumera.app.youtube.YtShortsSeen.fresh(l.map { if (it.isShorts) it else it.copy(isShorts = true) }).isNotEmpty() }
                    val ahead = !ready && pb.onlineNow()
                    if (ahead) {
                        pb.openShorts()
                        pb.shortsAgain = { begin() }
                        model.push(YtScreen.Player)
                    }
                    else if (known == null && com.lumera.app.os.NeonOs.active) { pb.say("No network. Shorts come from YouTube"); return@launch }
                    else if (known == null) pb.say("Loading Shorts\u2026")
                    fun gone() = if (ahead) !pb.shortsAwaited() || model.stack.value.lastOrNull() != YtScreen.Player else model.stack.value != stackWas || model.tab.value != tabWas
                    // (signed out, without the Shorts disliked or turned down on this TV: function critic round 21)
                    // (Home's own ask for them, when that is under way, is the same one)
                    val row = known ?: (if (com.lumera.app.os.NeonOs.active && model.shortsComing.value) kotlinx.coroutines.withTimeoutOrNull(6_000) { kotlinx.coroutines.flow.combine(model.homeExtras, model.shortsComing) { x, coming -> x.shorts to coming }.first { it.first != null || !it.second }.first } else null)
                        ?: kotlinx.coroutines.withTimeoutOrNull(10_000) { runCatching { com.lumera.app.youtube.YtEngine.shorts() }.getOrNull() }
                        ?.let { r -> com.lumera.app.youtube.YtLocalLists.without(listOf(r)).firstOrNull() }
                    if ((ahead || known == null) && gone()) {
                        android.util.Log.i("NeonYouTube", "shorts tab: came after you moved on, not opened")
                        return@launch
                    }
                    val shorts = row?.items.orEmpty().filter { it.playable }.map { if (it.isShorts) it else it.copy(isShorts = true) }
                    if (row == null || shorts.isEmpty()) {
                        android.util.Log.w("NeonYouTube", "shorts tab: YouTube sent no Shorts")
                        if (ahead) pb.noShorts() else com.lumera.app.youtube.YtPlayback.say("No Shorts right now, try again in a moment")
                        return@launch
                    }
                    // (on from where the last visit ended: those played here before are left out, and
                    // with all of them played the shelf's next part comes first; function critic round 46)
                    var fresh = com.lumera.app.youtube.YtShortsSeen.fresh(shorts)
                    if (fresh.isEmpty()) {
                        val more = kotlinx.coroutines.withTimeoutOrNull(6_000) { runCatching { com.lumera.app.youtube.YtEngine.more(row) }.getOrNull() ?: runCatching { com.lumera.app.youtube.YtEngine.shorts() }.getOrNull() }
                            ?.let { r -> com.lumera.app.youtube.YtLocalLists.without(listOf(r)).firstOrNull() }
                        if (gone()) return@launch
                        fresh = com.lumera.app.youtube.YtShortsSeen.fresh(more?.items.orEmpty().filter { it.playable }.map { if (it.isShorts) it else it.copy(isShorts = true) }).ifEmpty { shorts }
                    }
                    android.util.Log.i("NeonYouTube", "shorts tab: ${shorts.size} shorts, ${fresh.size} not played here")
                    onShorts?.invoke(fresh.first(), row.copy(items = fresh)) ?: open(fresh.first(), row.copy(items = fresh), false)
                } }
                begin()
            }, onSearchClick = { if (com.lumera.app.os.NeonOs.active) model.openSearch(music = model.searchMusic.value) else model.openSearch() },
                musicSearch = model.searchMusic.collectAsState().value)
        }
        if (com.lumera.app.os.NeonOs.active) HoldHint(model, away = railOpen || tab == YtTab.Search || tab == YtTab.Account)
        MiniPlayer(Modifier.align(Alignment.BottomEnd).padding(28.dp), onOpen = { model.push(it) })
    }
}

/** How many visits the hint below is shown on. */
private const val HOLD_HINTS = 3

/**
 * Neon Tokyo OS: "Hold OK: play next, save", on the card's own line of facts ([holdHintOn]; a pill
 * at the page's foot lay over the row below, far from the card it meant: looks critic round 44,
 * m-71), once a card has been rested on for a moment, on the first
 * three visits or until a card's menu has been opened (gap critic, 25 Dec: Play next, Watch later
 * and Don't recommend live behind a hold that nothing on the screen told of).
 */
@Composable
private fun HoldHint(model: YtModel, away: Boolean) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val settings = remember { com.lumera.app.youtube.YtSettings.get(context) }
    var done by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(settings.cardMenuKnown || settings.holdHints >= HOLD_HINTS) }
    val menu by YtCardMenu.shown.collectAsState()
    val at by model.focused.collectAsState()
    val hidden = away || !LocalTabsShown.current
    var shown by remember { mutableStateOf(false) }
    var counted by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    var leadSaid by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    val leadHas = remember { booleanArrayOf(false) }
    LaunchedEffect(menu != null) { if (menu != null && !settings.cardMenuKnown) { settings.cardMenuKnown = true; done = true; shown = false } }
    LaunchedEffect(at?.id, hidden, done) {
        // (a card's own line says it, so not on a card with no such line or none of those moves: a
        // Short, a channel, a mix; and the large card's, whose Play holds too, once, leaving the
        // rows' cards their own: function critic round 45)
        if (done || hidden || (leadSaid && model.focusedRow == "lead") || at?.let { holdHintFits(it) } != true) { shown = false; return@LaunchedEffect }
        // (from the large card down to a row's: that card's own, after its own moment)
        val onLead = model.focusedRow == "lead"
        if (shown && leadHas[0] && !onLead) { leadSaid = true; shown = false }
        if (!shown) { delay(2_500); leadHas[0] = onLead; shown = true }
    }
    LaunchedEffect(shown) {
        if (!shown) return@LaunchedEffect
        // (once a visit, however often the focus comes and goes within it)
        if (!counted) { counted = true; settings.holdHints++ }
        android.util.Log.i("NeonYouTube", "hold hint shown (${settings.holdHints})")
        delay(7_000)
        if (model.focusedRow == "lead") { leadSaid = true; shown = false } else done = true
    }
    androidx.compose.runtime.DisposableEffect(shown) { holdHintOn.value = shown; onDispose { holdHintOn.value = false } }
}

internal val RailClosed = 84.dp
private val RailOpen = 248.dp

private data class RailItem(val tab: YtTab, val icon: ImageVector)

/** Neon Tokyo OS: the Shorts tab's mark: a tall rounded frame with a play mark inside. */
private val ShortsGlyph: ImageVector by lazy {
    ImageVector.Builder("Shorts", 24.dp, 24.dp, 24f, 24f).apply {
        addPath(
            androidx.compose.ui.graphics.vector.PathParser().parsePathString(
                "M9.5,2.75h5c1.8,0 3.25,1.45 3.25,3.25v12c0,1.8 -1.45,3.25 -3.25,3.25h-5c-1.8,0 -3.25,-1.45 -3.25,-3.25v-12c0,-1.8 1.45,-3.25 3.25,-3.25z"
            ).toNodes(),
            fill = null, stroke = androidx.compose.ui.graphics.SolidColor(Color.Black), strokeLineWidth = 2f
        )
        addPath(
            androidx.compose.ui.graphics.vector.PathParser().parsePathString("M10.6,8.7L15.3,12L10.6,15.3Z").toNodes(),
            fill = androidx.compose.ui.graphics.SolidColor(Color.Black), strokeLineJoin = androidx.compose.ui.graphics.StrokeJoin.Round
        )
    }.build()
}

private val railItems = listOf(
    RailItem(YtTab.Search, Icons.Rounded.Search),
    RailItem(YtTab.Home, Icons.Rounded.Home),
    RailItem(YtTab.Shorts, Icons.Rounded.Bolt),
    RailItem(YtTab.Subscriptions, Icons.Rounded.Subscriptions),
    RailItem(YtTab.Music, Icons.Rounded.LibraryMusic),
    RailItem(YtTab.Library, Icons.Rounded.VideoLibrary),
    // (Neon Tokyo OS: YouTube's Trending, Gaming, News and Sports pages in one tab: function critics
    // asked where trending was, with Home the account's own feed)
    RailItem(YtTab.Explore, Icons.Rounded.Explore),
    RailItem(YtTab.Account, Icons.Rounded.AccountCircle)
)

/**
 * The menu down the left. Closed, a quiet column of icons; with focus it opens into a solid
 * panel over the dimmed page, names beside the icons, the one in focus a white pill as in
 * YouTube's own TV app. The account sits at the bottom, out of the way.
 */
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
private fun YtRail(selected: YtTab, account: YtAccount?, requesters: Map<YtTab, FocusRequester>, live: Boolean = false, onOpen: (Boolean) -> Unit, onPick: (YtTab) -> Unit, onSearchClick: () -> Unit, musicSearch: Boolean = false,
    /** Neon Tokyo OS: no key has been pressed yet: the focus rests here only because the page has nothing to put it on */
    asleep: Boolean = false,
    /** Whether the focus may come here as it is given out now ([YtModel.menuMay]) */
    may: () -> Boolean = { true },
    /** Neon Tokyo OS: OK held on the music's button */
    onPlaying: () -> Unit = {}
) {
    var open by remember { mutableStateOf(false) }
    // Coming into the rail lands on the tab you are on, never on Search just because it is on top
    // (Neon Tokyo OS: open while one of its own buttons has the focus, told by the buttons
    // themselves. The column's word for it stood at "has it" on a start with the page read from the
    // disk, its first card taking the focus just as the window got its own: the menu lay open over
    // the page for good, run 751's m-116 to m-119)
    val os = com.lumera.app.os.NeonOs.active
    val held = remember { mutableStateOf<Any?>(null) }
    val tells: (Any, Boolean) -> Unit = remember { fun(who: Any, on: Boolean) { if (on) held.value = who else if (held.value == who) held.value = null } }
    // (and shut until the first key: a cold start has nothing else to put the focus on, and the menu
    // stood open over Home until a key was pressed, the rows under it never given the focus; run 762)
    if (os) LaunchedEffect(held.value, asleep) {
        // (from one button to the next there may be a moment with none)
        if (held.value == null) delay(50)
        val now = held.value != null && !asleep
        if (open != now) {
            open = now
            onOpen(now)
            android.util.Log.i("NeonYouTube", if (now) "menu: open" else "menu: shut")
        }
    }
    // One spring opens the menu. It is read only while laying out and drawing: the menu's insides
    // are measured once at full width and shown through a widening window, so nothing is measured
    // again and the names never squeeze into "Pr…" on the way
    val reveal = remember { androidx.compose.animation.core.Animatable(0f) }
    LaunchedEffect(open) { reveal.animateTo(if (open) 1f else 0f, if (open) spring(dampingRatio = 0.9f, stiffness = 520f) else tween(150)) }
    val labels = { reveal.value.coerceIn(0f, 1f) }
    Column(
        Modifier
            .fillMaxHeight()
            .clipToBounds()
            .drawBehind {
                val l = labels()
                if (l > 0.01f) {
                    drawRect(Yt.Panel, alpha = l)
                    drawRect(Yt.Line, androidx.compose.ui.geometry.Offset(size.width - 1.dp.toPx(), 0f), androidx.compose.ui.geometry.Size(1.dp.toPx(), size.height), alpha = l)
                }
            }
            .onFocusChanged {
                if (!os && open != it.hasFocus) {
                    open = it.hasFocus
                    onOpen(it.hasFocus)
                }
            }
            .focusProperties { enter = { if (may()) requesters[selected] ?: FocusRequester.Default else FocusRequester.Cancel } }
            .focusGroup()
            .layout { m, c ->
                val full = RailOpen.roundToPx()
                val p = m.measure(androidx.compose.ui.unit.Constraints.fixed(full, c.maxHeight))
                val shut = RailClosed.roundToPx()
                layout((shut + (full - shut) * reveal.value).toInt().coerceIn(shut, full), p.height) { p.place(0, 0) }
            }
            .padding(top = 34.dp, bottom = 28.dp, start = 14.dp, end = 14.dp),
        // (Neon Tokyo OS: close enough that the music's button fits over the account's: with it there
        // the account slid half off the screen's foot; looks critic round 45, m-174)
        verticalArrangement = Arrangement.spacedBy(if (os) 2.dp else 4.dp)
    ) {
        // Neon Tokyo OS: on the Music tab (where YouTube Music opens) the mark and name are YouTube
        // Music's, as its own TV app shows them (round 39: "YT Music under YouTube's logo")
        // (and while YouTube Music is searched: looks critic round 30 found YouTube's mark over a
        // search for songs and albums, m-109)
        val music = com.lumera.app.os.NeonOs.active && (selected == YtTab.Music || (selected == YtTab.Search && musicSearch))
        Row(Modifier.height(40.dp).padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            YtLogo(music = music)
            Text(
                if (music) "Music" else "YouTube", style = Yt.body(18.sp, Yt.Text, FontWeight.Bold), maxLines = 1,
                modifier = Modifier.padding(start = 12.dp).graphicsLayer { alpha = labels() }
            )
        }
        Spacer(Modifier.height(if (os) 12.dp else 18.dp))
        railItems.filter { it.tab != YtTab.Account && ((it.tab != YtTab.Shorts && it.tab != YtTab.Explore) || com.lumera.app.os.NeonOs.active) }.forEach { item ->
            RailButton(item, selected == item.tab, labels, account, onPick, Modifier.focusRequester(requesters.getValue(item.tab)), onSearchClick, dot = live && item.tab == YtTab.Subscriptions, asleep = asleep, tells = tells)
        }
        Spacer(Modifier.weight(1f))
        RailMusicButton(labels, tells, onHold = onPlaying)
        railItems.first { it.tab == YtTab.Account }.let { item ->
            RailButton(item, selected == item.tab, labels, account, onPick, Modifier.focusRequester(requesters.getValue(item.tab)), onSearchClick, asleep = asleep, tells = tells)
        }
    }
}

/**
 * YouTube's own mark, the red rounded square with the white play triangle, with a soft red neon
 * glow round it. The glow flickers on like a sign being switched on when the screen opens, then
 * stays lit; the mark itself stays as it is. Nothing loops: a glow breathing forever here redrew
 * the screen 60 times a second all the time YouTube was open, under videos too.
 */
@Composable
private fun YtLogo(size: androidx.compose.ui.unit.Dp = 30.dp, music: Boolean = false) {
    // (one mark turns into the other: the round one is YouTube Music's)
    val round by animateFloatAsState(if (music) 1f else 0f, tween(260), label = "ytmMark")
    val power = remember { androidx.compose.animation.core.Animatable(0f) }
    LaunchedEffect(Unit) {
        power.animateTo(1f, androidx.compose.animation.core.keyframes {
            durationMillis = 900
            0f at 0; 0.9f at 70; 0.15f at 130; 1f at 210; 0.45f at 300; 1f at 420; 0.8f at 620; 1f at 900
        })
    }
    androidx.compose.foundation.Canvas(Modifier.size(size, size * 0.72f)) {
        val g = power.value
        val m = round
        // The red shape: YouTube's rounded box, closing into YouTube Music's disc
        val boxW = this.size.width + (this.size.height - this.size.width) * m
        val left = (this.size.width - boxW) / 2f
        val r = androidx.compose.ui.geometry.CornerRadius(this.size.height * (0.28f + 0.22f * m))
        val at = androidx.compose.ui.geometry.Offset(left, 0f)
        val box = androidx.compose.ui.geometry.Size(boxW, this.size.height)
        // the glow round the mark, widest and faintest first
        drawRoundRect(Yt.RedDeep, at, box, cornerRadius = r, style = androidx.compose.ui.graphics.drawscope.Stroke(9.dp.toPx()), alpha = 0.12f * g)
        drawRoundRect(Yt.RedGlow, at, box, cornerRadius = r, style = androidx.compose.ui.graphics.drawscope.Stroke(4.dp.toPx()), alpha = 0.30f * g)
        // YouTube's mark as it is
        drawRoundRect(Yt.Red, at, box, cornerRadius = r)
        if (m > 0.01f) {
            // YouTube Music's white ring round the play mark
            drawCircle(Color.White, radius = this.size.height * 0.3f, center = center, alpha = m, style = androidx.compose.ui.graphics.drawscope.Stroke(1.6.dp.toPx()))
        }
        val h = this.size.height * (0.40f - 0.12f * m)
        val cx = this.size.width * (0.52f - 0.01f * m)
        val cy = this.size.height / 2f
        val tri = androidx.compose.ui.graphics.Path().apply {
            moveTo(cx - h * 0.45f, cy - h / 2f); lineTo(cx + h * 0.55f, cy); lineTo(cx - h * 0.45f, cy + h / 2f); close()
        }
        drawPath(tri, Color.White)
    }
}

/**
 * The music, from any tab: while a song plays (or waits paused) a button above the account pauses
 * and carries it on. Closed, three small bars dance in the neon red while it plays and a play mark
 * shows while paused; open, the song's name sits beside it. Only drawing moves.
 */
@Composable
private fun RailMusicButton(labels: () -> Float, tells: (Any, Boolean) -> Unit, onHold: () -> Unit = {}) {
    val now by com.lumera.app.youtube.YtPlayback.state.collectAsState()
    val player = com.lumera.app.youtube.YtPlayback.playerOrNull
    var playing by remember(player) { mutableStateOf(player?.isPlaying == true) }
    // (what the button says: Pause already while the song is on its way)
    var going by remember(player) { mutableStateOf(com.lumera.app.youtube.YtPlayback.isPlaying()) }
    LaunchedEffect(now.loading, now.video?.id, now.problem) { going = com.lumera.app.youtube.YtPlayback.isPlaying() }
    val pausing by com.lumera.app.youtube.YtPlayback.pausing.collectAsState()
    androidx.compose.runtime.DisposableEffect(player) {
        val l = object : androidx.media3.common.Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) { playing = isPlaying }
            override fun onEvents(player: androidx.media3.common.Player, events: androidx.media3.common.Player.Events) { going = com.lumera.app.youtube.YtPlayback.isPlaying() }
        }
        player?.addListener(l)
        onDispose { player?.removeListener(l) }
    }
    val shown = now.music && now.video != null
    androidx.compose.animation.AnimatedVisibility(shown, enter = androidx.compose.animation.fadeIn(tween(220)) + androidx.compose.animation.expandVertically(), exit = androidx.compose.animation.fadeOut(tween(160)) + androidx.compose.animation.shrinkVertically()) {
        var focused by remember { mutableStateOf(false) }
        val lit by animateFloatAsState(if (focused) 1f else 0f, tween(140), label = "musicLit")
        androidx.compose.runtime.DisposableEffect(Unit) { onDispose { tells("music", false) } }
        // The bars dance only while they can be seen: under a video or the music screen a loop
        // would redraw the whole screen every frame for nothing. Read only while drawing.
        // (Neon Tokyo OS: not at all there: they redrew every tab for as long as the music played, and
        // the song has its mark in the page's head, [PlayingCover]; here it is paused and carried on)
        val os = com.lumera.app.os.NeonOs.active
        val dancing = playing && !focused && !os && LocalTabsShown.current
        val phase = if (dancing) {
            androidx.compose.animation.core.rememberInfiniteTransition(label = "bars")
                .animateFloat(0f, 6.2832f, androidx.compose.animation.core.infiniteRepeatable(tween(1100, easing = androidx.compose.animation.core.LinearEasing)), label = "phase")
        } else remember { androidx.compose.runtime.mutableFloatStateOf(1.2f) }
        val beat by animateFloatAsState(if (playing) 1f else 0f, tween(260), label = "beat")
        Row(
            Modifier
                .padding(bottom = 6.dp)
                .fillMaxWidth()
                .height(44.dp)
                .drawBehind {
                    val r = androidx.compose.ui.geometry.CornerRadius(size.height / 2f)
                    if (lit > 0.01f) {
                        drawRoundRect(Yt.Glow, cornerRadius = r, alpha = 0.22f * lit, style = androidx.compose.ui.graphics.drawscope.Stroke(5.dp.toPx()))
                        drawRoundRect(Yt.GlowCore, cornerRadius = r, alpha = lit)
                    } else {
                        drawRoundRect(Yt.Glow, size = androidx.compose.ui.geometry.Size(size.height, size.height), cornerRadius = r, alpha = 0.14f * (1f - labels()))
                    }
                }
                .onFocusChanged { focused = it.isFocused; tells("music", it.isFocused) }
                // (held, it goes to what plays: Search and Account have no head with its sleeve in it)
                .then(if (os) Modifier.holdForMenu(onHold = onHold) else Modifier)
                .clickable(remember { MutableInteractionSource() }, indication = null) { com.lumera.app.youtube.YtPlayback.togglePause(byHand = true) },
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
                val ink = androidx.compose.ui.graphics.lerp(Yt.Glow, Color.Black, lit)
                if (focused || !playing || os) {
                    val pauses = if (com.lumera.app.os.NeonOs.active) going && !pausing else playing
                    Icon(if (pauses) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (pauses) osEn("Pausa musiken", "Pause music") else osEn("Spela musiken", "Play music"), tint = ink, modifier = Modifier.size(24.dp))
                } else {
                    androidx.compose.foundation.Canvas(Modifier.size(20.dp)) {
                        val w = size.width / 5f
                        for (i in 0..2) {
                            val wave = 0.5f + 0.5f * kotlin.math.sin(phase.value + i * 2.1f)
                            val h = size.height * (0.28f + 0.72f * wave * beat)
                            drawRoundRect(ink, androidx.compose.ui.geometry.Offset(w * (i * 2), size.height - h), androidx.compose.ui.geometry.Size(w, h), androidx.compose.ui.geometry.CornerRadius(w / 2f))
                        }
                    }
                }
            }
            Column(Modifier.padding(start = 10.dp, end = 12.dp).graphicsLayer { alpha = labels() }) {
                val ink = androidx.compose.ui.graphics.lerp(Yt.Text, Color.Black, lit)
                Text(if (if (os) going && !pausing else playing) osEn("Pausa musiken", "Pause music") else osEn("Spela musiken", "Play music"), style = Yt.body(14.sp, ink, FontWeight.Bold), maxLines = 1)
                // (in focus it says what holding it does, the song's name read on the way here)
                CutText(if (os && focused) "Hold OK to open the song" else now.title, style = Yt.body(11.sp, androidx.compose.ui.graphics.lerp(Yt.Muted, Color(0xFF555555), lit)), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun RailButton(item: RailItem, selected: Boolean, labels: () -> Float, account: YtAccount?, onPick: (YtTab) -> Unit, modifier: Modifier = Modifier, onSearchClick: () -> Unit = {}, dot: Boolean = false, asleep: Boolean = false, tells: (Any, Boolean) -> Unit = { _, _ -> }) {
    val guest by com.lumera.app.youtube.YtGuest.on.collectAsState()
    var focused by remember { mutableStateOf(false) }
    val lit by animateFloatAsState(if (focused && !asleep) 1f else 0f, tween(140), label = "lit")
    val ink = androidx.compose.ui.graphics.lerp(if (selected) Yt.Glow else Yt.Muted, Color.Black, lit)
    Row(
        modifier
            .fillMaxWidth()
            .height(44.dp)
            .drawBehind {
                val r = androidx.compose.ui.geometry.CornerRadius(size.height / 2f)
                // Focus: a pill lit like a neon tube, white-hot with a red halo. The tab you are on, with
                // the menu closed: its icon in the neon red on a faint red disc
                if (lit > 0.01f) {
                    drawRoundRect(Yt.Glow, cornerRadius = r, alpha = 0.22f * lit, style = androidx.compose.ui.graphics.drawscope.Stroke(5.dp.toPx()))
                    drawRoundRect(Yt.GlowCore, cornerRadius = r, alpha = lit)
                }
                // (Neon Tokyo OS: the same faint plate with the menu open, grown to the whole pill
                // under the name: looks critic round 17 found the tab marked by a plate closed and
                // by bold words alone open, m-78/m-110)
                val os = com.lumera.app.os.NeonOs.active
                val quiet = (if (selected) 1f else 0f) * (1f - lit) * (if (os) 1f else 1f - labels())
                // (but kept the icon's disc with the menu open, as it is closed: grown to the whole
                // pill it had the focus's own shape right over the focused tab; looks critic round 39, m-111)
                val w = size.height
                if (quiet > 0.01f) drawRoundRect(Yt.Glow, size = androidx.compose.ui.geometry.Size(w, size.height), cornerRadius = r, alpha = 0.12f * quiet)
            }
            .onFocusChanged { focused = it.isFocused; tells(item.tab, it.isFocused) }
            .clickable(remember { MutableInteractionSource() }, indication = null) { onPick(item.tab); if (item.tab == YtTab.Search) onSearchClick() },
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
            if (item.tab == YtTab.Account && account?.avatar != null) {
                AsyncImage(account.avatar, null, Modifier.size(26.dp).clip(CircleShape))
            } else if (com.lumera.app.os.NeonOs.active && item.tab == YtTab.Account && account != null) {
                InitialDisc(account.name.ifBlank { account.email }, 26.dp)
            } else {
                // (Neon Tokyo OS: Shorts with a glyph of its own, a tall frame that plays, not the
                // bolt, which read as a setting or power: looks critic round 26)
                Icon(if (com.lumera.app.os.NeonOs.active && item.tab == YtTab.Shorts) ShortsGlyph else item.icon, null, tint = ink, modifier = Modifier.size(24.dp))
            }
            // (on the icon's shoulder, with a rim of the night so it stands clear of the icon)
            if (dot) Box(Modifier.align(Alignment.TopEnd).padding(top = 7.dp, end = 6.dp).size(11.dp).drawBehind {
                drawCircle(Yt.Night)
                drawCircle(Yt.Red, size.minDimension / 2f - 1.5.dp.toPx())
            })
        }
        CutText(
            if (item.tab == YtTab.Account) account?.name?.takeIf { it.isNotBlank() } ?: if (guest) "Guest" else if (lostAccount() != null) "Sign in again" else osEn("Logga in", "Sign in") else item.tab.label,
            style = Yt.body(15.sp, ink, if (selected) FontWeight.Bold else FontWeight.Medium),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 10.dp, end = 12.dp).graphicsLayer { alpha = labels() }
        )
    }
    // Moving along the rail switches tabs as the YouTube TV app does, once focus rests on one:
    // passing over three tabs no longer builds three whole pages on the way
    // (Neon Tokyo OS: only as the focus comes to the tab, not again when the tab changes under a
    // focus resting there: a link opening another tab (the Home's music shortcut, the CI's account
    // tab) was put back to the tab the rail's focus rested on 220 ms later; run 665)
    val selectedNow by androidx.compose.runtime.rememberUpdatedState(selected)
    // (Neon Tokyo OS: the Short that OK opens, its still and its first seconds asked for while one rests on the
    // button: it opened on an empty column; critics round 77 and 78)
    if (com.lumera.app.os.NeonOs.active && item.tab == YtTab.Shorts) {
        val context = androidx.compose.ui.platform.LocalContext.current
        LaunchedEffect(focused) {
            if (!focused) return@LaunchedEffect
            delay(YT_REST)
            val v = YtModel.shortAhead() ?: return@LaunchedEffect
            coil.Coil.imageLoader(context).enqueue(underStill(context, v.id))
            restThenWarm(v, rest = 0L)
            android.util.Log.i("NeonYouTube", "shorts tab: ${v.id} read ahead")
        }
    }
    LaunchedEffect(focused, if (com.lumera.app.os.NeonOs.active) Unit else selected) {
        // (Shorts opens a player, not a page: only OK opens it; run 369's walk opened it by passing by)
        if (focused && !selectedNow && item.tab != YtTab.Account && item.tab != YtTab.Shorts) {
            delay(220)
            if (!com.lumera.app.os.NeonOs.active || !selectedNow) onPick(item.tab)
        }
    }
}

/**
 * A tab of rows. With [hero], the focused card's title and details stand large above the rows.
 */
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
fun FeedScreen(
    model: YtModel,
    feed: MutableStateFlow<Feed>,
    open: OpenCard,
    hero: Boolean,
    music: Boolean,
    empty: String,
    /** Neon Tokyo OS: a tab that needs an account, with no one signed in, offers the sign-in itself */
    onSignIn: (() -> Unit)? = null,
    /** Neon Tokyo OS: what stands by the door gone in to ([com.lumera.app.youtube.YtMine]) */
    onDoor: ((YtVideo) -> Unit)? = null
) {
    val raw by feed.collectAsState()
    // Home: where you left off first, then your recommendations, with one row of Shorts a few rows down
    val isHome = feed === model.home
    val extras by model.homeExtras.collectAsState()
    // (Neon Tokyo OS: Home leads with one thing, large, which its own row then leaves out: [HomeLead])
    // (Neon Tokyo OS: with no network, the songs whole on this TV come first, on Home and the music
    // tab: what else is there stands dimmed and could only fail; function critic round 45)
    val offline = com.lumera.app.os.NeonOs.active && com.lumera.app.youtube.YtPlayback.offline.collectAsState().value
    val appContext = androidx.compose.ui.platform.LocalContext.current.applicationContext
    val onDisk by androidx.compose.runtime.produceState<com.lumera.app.youtube.YtRow?>(null, offline, isHome || music) {
        // (the Library's too: what is there without a network is a part of it; critic round 79)
        value = if (!offline || !(isHome || music || feed === model.library)) null else kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { com.lumera.app.youtube.YtAhead.songs(appContext) }
            .takeIf { it.isNotEmpty() }?.let { android.util.Log.i("NeonYouTube", "offline: ${it.size} songs on this TV shown first"); com.lumera.app.youtube.YtRow(com.lumera.app.youtube.YtAhead.ROW, it, null, 0) }
    }
    // (how long one has, chosen beside Home's name: only what fits in it is shown, with what was found
    // for it; critic of finding something to watch, 26 Dec)
    val timeNow by model.homeTime.collectAsState()
    val forTime by model.forTime.collectAsState()
    val timed = isHome && com.lumera.app.os.NeonOs.active && !offline && timeNow != com.lumera.app.youtube.YtWhen.Time.Any
    val ownNews = if (isHome && com.lumera.app.os.NeonOs.active) com.lumera.app.youtube.YtMine.news.collectAsState().value else 0
    // (the frames kept, a row of the Library: [com.lumera.app.youtube.YtFrames])
    val framed = com.lumera.app.os.NeonOs.active && feed === model.library
    val frameNews = if (framed) com.lumera.app.youtube.YtFrames.news.collectAsState().value else 0
    val arranged = remember(raw.rows, extras, isHome, onDisk, if (timed) forTime else null, timed, ownNews, frameNews) {
        val rows = if (isHome) com.lumera.app.youtube.HomeRows.arrange(raw.rows, extras, model.focused.value?.id) else raw.rows
        // (under the first of them, which the page opens on)
        val frames = if (framed && (rows.isNotEmpty() || !raw.loading)) com.lumera.app.youtube.YtFrames.row() else null
        val page = if (frames == null) rows else rows.take(1) + frames + rows.drop(1)
        listOfNotNull(onDisk) + if (timed) com.lumera.app.youtube.YtWhen.fitting(page + forTime.rows, forTime.time) else page
    }
    val watchedNow = if (isHome) com.lumera.app.youtube.LocalResume.version.collectAsState().value else 0
    // (the first evening's question: under what leads, never pushed in over a row someone is in)
    val asked by com.lumera.app.youtube.YtTastes.now.collectAsState()
    val signedOut = com.lumera.app.youtube.YtEngine.account.collectAsState().value == null
    val moodNow by model.musicMood.collectAsState()
    val whoNow = asked?.takeIf { music && com.lumera.app.os.NeonOs.active && signedOut && moodNow == null && !offline && onDisk == null }
    val lead = remember(arranged, watchedNow) { onDisk?.takeIf { isHome || music }?.let { d -> com.lumera.app.youtube.HomeLead.onDisk(d, if (music) model.musicLeadNow(arranged) else null) { com.lumera.app.youtube.YtAhead.ready(it) } } ?: if (isHome) model.leadNow(arranged) else if (music) model.musicLeadNow(arranged) else null }
    if (isHome && com.lumera.app.os.NeonOs.active) androidx.compose.runtime.SideEffect { model.leads = lead?.video }
    // (the evening "Play something" dealt, still to go on with: [YtEvening])
    val evening by androidx.compose.runtime.produceState<com.lumera.app.youtube.YtEvening.Left?>(null, isHome, watchedNow, com.lumera.app.youtube.YtGuest.on.collectAsState().value) {
        value = if (!isHome || !com.lumera.app.os.NeonOs.active) null else kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { com.lumera.app.youtube.YtEvening.left() }
            ?.also { android.util.Log.i("NeonYouTube", "evening: goes on with ${it.at + 1} of ${it.run.size}") }
    }
    // (the rows' order as last laid: the one the focus is in stays where it stood)
    val laidAs = remember { arrayOf(emptyList<String>()) }
    // (Neon Tokyo OS: one's own order of the rows, without those one left out: [YtMine]. None of it while
    // the page is another one: what fits in half an hour, or what is on this TV with no network)
    val mineKey = if (!com.lumera.app.os.NeonOs.active || timed || onDisk != null) null else if (isHome) "home" else if (music) "music" else if (feed === model.library) "library" else null
    val mineNews = if (mineKey == null) 0 else com.lumera.app.youtube.YtMine.news.collectAsState().value
    var carried by remember { mutableStateOf<RowCarry?>(null) }
    // (a card of one's own row on its way along it: which, and the order it stood in; critic round 78)
    var cardCarried by remember { mutableStateOf<CardCarry?>(null) }
    var leftOut by remember { mutableStateOf<RowLeft?>(null) }
    val ownShown = androidx.compose.runtime.rememberUpdatedState(if (cardCarried == null) emptyList() else arranged.firstOrNull { it.raw == null && it.title == com.lumera.app.youtube.YtMine.ROW }?.items.orEmpty().map { it.id }.filter { it != lead?.video?.id })
    // (one's own row in larger cards, growing to them as it is asked: [com.lumera.app.youtube.YtMine.large])
    val large = if (isHome && mineKey != null) remember(mineNews) { com.lumera.app.youtube.YtMine.large() } else false
    val rowWide = androidx.compose.animation.core.animateDpAsState(if (large) LARGE_CARD else Yt.CardWidth, tween(260, easing = androidx.compose.animation.core.FastOutSlowInEasing), label = "rowWide")
    val largeRow by remember { androidx.compose.runtime.derivedStateOf { rowWide.value > Yt.CardWidth } }
    val asMine = remember(mineKey, mineNews) { if (mineKey == null) com.lumera.app.youtube.YtMine.Page() else com.lumera.app.youtube.YtMine.page(mineKey) }
    val keyed0 = remember(arranged, lead) {
        val rest = com.lumera.app.youtube.HomeLead.rest(arranged, lead)
        // (a short row to go on with isn't what the page opens on: under the first shelf of something new)
        (if (isHome && lead != null && com.lumera.app.os.NeonOs.active && !timed && onDisk == null) com.lumera.app.youtube.HomeLead.settled(rest, if (model.touched && laidAs[0].isNotEmpty()) model.focusedRow else null, laidAs[0]) else rest)
            .also { l -> laidAs[0] = l.map { it.first } }
    }
    val keyed = remember(keyed0, asMine, carried?.order, leftOut?.name) {
        // (a row left out just now stands there a moment more, as the line that can bring it back)
        val own = com.lumera.app.youtube.YtMine.arranged(keyed0, leftOut?.let { l -> asMine.copy(out = asMine.out - l.name) } ?: asMine)
        carried?.order?.let { o -> own.sortedBy { (k, _) -> o.indexOf(k).let { if (it < 0) o.size else it } } } ?: own
    }
    val state = remember(raw, keyed) { if (isHome || lead != null || onDisk != null || mineKey != null) raw.copy(rows = keyed.map { it.second }) else raw }
    // (what stands under each other on the music tab, said once it has settled: the CI finds its rows by it)
    if (music && com.lumera.app.os.NeonOs.active) {
        val names = remember(state.rows) { state.rows.joinToString("|") { it.title } }
        LaunchedEffect(names) { delay(1_500); android.util.Log.i("NeonYouTube", "music tab: $names") }
    }
    // (Explore opens with a door to each subject: [SubjectDoors])
    val doors = com.lumera.app.os.NeonOs.active && feed === model.explore
    // The list's items before its rows: the tab's name, and what leads
    // (the faces too, and the moods: with them the row brought back into sight was the one over it)
    var whoIn by remember { mutableStateOf(false) }
    val who = if (whoIn) whoNow else null
    val before = (if (hero) 1 else 0) + (if (lead != null || doors) 1 else 0) + (if (who != null) 1 else 0) +
        (if (music && com.lumera.app.os.NeonOs.active && model.musicMoods.collectAsState().value.isNotEmpty()) 1 else 0)
    val rowKeys = remember(keyed) { keyed.map { it.first } }
    // Home waits a moment for "Fortsätt titta" before it shows, so that row is there from the
    // start instead of arriving above the rows you are already looking at
    var waited by remember { mutableStateOf(false) }
    LaunchedEffect(isHome, raw.rows.isNotEmpty()) { if (raw.rows.isNotEmpty()) { delay(1_500); waited = true } }
    val holding = isHome && !extras.ready && !waited
    val list = rememberLazyListState()
    // (the doors' own place in their row: the first of them is only there to ask with the row at its start)
    val doorsAt = rememberLazyListState()
    // Neon Tokyo OS: the row in focus never ends in the screen's bottom edge, where a TV may crop
    // (critic round 18: the Shorts titles sat at 682-700 of 720). A safety net after the glide.
    // Kept by the row's key, not its place: rows that arrive above it (Continue watching, a row
    // that fills in) move it down, and round 19 found the focused Shorts card pushed off the
    // screen's foot that way, and again when YouTube came back with the focus restored deep down.
    var focusedKey by remember { mutableStateOf<Any?>(null) }
    val safeFoot = with(androidx.compose.ui.platform.LocalDensity.current) { 72.dp.roundToPx() }
    val restTop = with(androidx.compose.ui.platform.LocalDensity.current) { (if (hero) HEADER_H else 11.dp).roundToPx() }
    val keysNow = androidx.compose.runtime.rememberUpdatedState(rowKeys)
    val beforeNow = androidx.compose.runtime.rememberUpdatedState(before)
    val leadNow = androidx.compose.runtime.rememberUpdatedState(lead != null || doors)
    // (whether the focus is in the rows: the Library's Sign in under them takes it only from there)
    var feedFocused by remember { mutableStateOf(false) }
    if (com.lumera.app.os.NeonOs.active) LaunchedEffect(list) {
        // A quiet watch, not a flow on every frame: once the list has been still a moment, the
        // row in focus is brought whole above the foot (or back from below the screen)
        var stillFor = 0
        // (an arrow pressed while it glides takes the list over, and that ends the glide as a cancelled
        // one: it ended this watch too, for as long as the page stood, and a held Down could leave the
        // row in focus under the screen's foot; health pass, run 921)
        suspend fun glide(move: suspend () -> Unit) {
            try { move() } catch (e: kotlinx.coroutines.CancellationException) { kotlin.coroutines.coroutineContext.ensureActive() }
            stillFor = 0
        }
        while (true) {
            com.lumera.app.youtube.delayInFront(200)
            if (list.isScrollInProgress) { stillFor = 0; continue }
            if (++stillFor < 3) continue
            // (the card that leads in focus: the page at its top, whole. A page filling in over it left
            // it half under the header; looks critic round 45)
            if (focusedKey == null && model.focusedRow == "lead" && feedFocused && leadNow.value) {
                if (list.firstVisibleItemIndex > 0 || list.firstVisibleItemScrollOffset > 0) glide { list.animateScrollToItem(0) }
                continue
            }
            val key = focusedKey ?: continue
            val info = list.layoutInfo
            val item = info.visibleItemsInfo.firstOrNull { it.key == key }
            if (item != null) {
                val over = item.offset + item.size - (info.viewportEndOffset - safeFoot)
                // (never so far that the row's top goes under the header)
                val by = minOf(over, item.offset - restTop)
                if (over > 1 && by > 1) glide { list.animateScrollBy(by.toFloat(), androidx.compose.animation.core.spring(stiffness = 320f)) }
            } else {
                val index = keysNow.value.indexOf(key).takeIf { it >= 0 }?.plus(beforeNow.value)
                if (index != null && index > (info.visibleItemsInfo.lastOrNull()?.index ?: Int.MAX_VALUE)) {
                    glide {
                        list.scrollToItem(index)
                        list.animateScrollBy(-restTop.toFloat(), androidx.compose.animation.core.spring(stiffness = 320f))
                    }
                }
            }
        }
    }
    // Neon Tokyo OS: what Home showed this evening, a row still on screen for a moment and its first
    // cards: three evenings passed over and a card goes last in its row ([com.lumera.app.youtube.YtPassed])
    if (com.lumera.app.os.NeonOs.active && isHome) {
        val rowsNow = androidx.compose.runtime.rememberUpdatedState(state.rows)
        val leadsNow = androidx.compose.runtime.rememberUpdatedState(lead)
        val inSight = androidx.compose.runtime.rememberUpdatedState(LocalTabsShown.current)
        val life = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
        LaunchedEffect(list) {
            while (true) {
                com.lumera.app.youtube.delayInFront(3_000)
                // (only what someone sees: not behind Home or a video, nor on a screen left on)
                if (list.isScrollInProgress || !inSight.value || !life.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED) || com.lumera.app.youtube.YtNight.quiet() > 10 * 60_000L) continue
                val at = list.layoutInfo.visibleItemsInfo.map { it.index }
                if (at.isEmpty()) continue
                leadsNow.value?.takeIf { it.kind == com.lumera.app.youtube.HomeLead.Kind.Pick && 0 in at }?.let { com.lumera.app.youtube.YtPassed.leads(it.video.id) }
                com.lumera.app.youtube.YtPassed.rowsShown(at.mapNotNull { rowsNow.value.getOrNull(it - beforeNow.value) }.map { com.lumera.app.youtube.YtMine.name(it) })
                com.lumera.app.youtube.YtPassed.shown(at.mapNotNull { rowsNow.value.getOrNull(it - beforeNow.value) }.filter { it.raw != null || it.type != 0 || it.title.startsWith(com.lumera.app.youtube.YtBecause.WORDS) }.flatMap { it.items.take(4) })
            }
        }
    }
    val carryTop = restTop + with(androidx.compose.ui.platform.LocalDensity.current) { (if (hero) 24.dp else 4.dp).roundToPx() }
    // (what was left out, at the page's end: the last row stands whole over its chips, never cut off half
    // way with half the page empty under them; looks critic round 77)
    val atFoot by remember { androidx.compose.runtime.derivedStateOf { focusedKey == "left-out" } }
    LaunchedEffect(atFoot) {
        if (!atFoot || rowKeys.isEmpty()) return@LaunchedEffect
        kotlinx.coroutines.delay(40)
        runCatching { list.animateScrollToItem(beforeNow.value + keysNow.value.lastIndex, -carryTop) }
    }
    val first = remember { FocusRequester() }
    // (Neon Tokyo OS: a row taken up from a card's menu is carried with Up and Down, OK puts it down and
    // Back takes it home again, as a song in the queue is)
    val carrying = carried != null
    val aside = animateFloatAsState(if (carrying) 1f else 0f, tween(180), label = "carryAside")
    // (its name clear of the fade under the head, where the focus leaves a row: it stood half melted)
    LaunchedEffect(carried?.order) {
        val c = carried ?: return@LaunchedEffect
        androidx.compose.runtime.withFrameNanos {}
        val at = keysNow.value.indexOf(c.key)
        if (at >= 0) list.animateScrollToItem(at + beforeNow.value, -carryTop)
    }
    // (the row the last Undo brought back has the focus again)
    val undone = remember { FocusRequester() }
    var broughtBack by remember { mutableStateOf<String?>(null) }
    val focusHere = androidx.compose.ui.platform.LocalFocusManager.current
    /** The list itself: it hands the focus to a card in sight. */
    val whole = remember { FocusRequester() }
    val moodsFirst = remember { FocusRequester() }
    /** Each row's own way in, for the focus to be given back to the one nearest where it was lost. */
    val rowSpots = remember { HashMap<String, FocusRequester>() }
    val scope = rememberCoroutineScope()
    // Neon Tokyo OS test hook: the focus on the mood chips (the CI's walk to a mood)
    if (music && com.lumera.app.os.NeonOs.active) LaunchedEffect(Unit) {
        moodsAsked.collect { list.scrollToItem(0); delay(120); runCatching { moodsFirst.requestFocus() }; android.util.Log.i("NeonYouTube", "music moods: focused") }
    }
    // Back from deep in the feed glides up to the first row first, as on YouTube's TV app. On the
    // first row itself (the header just above it scrolled away) Back leaves at once: counting that
    // as deep made leaving YouTube take two presses, the first seeming to do nothing.
    // (with one thing leading, Back from the rows goes up to it first)
    val firstRow = if (lead != null || doors) 0 else if (hero) 1 else 0
    val deep by remember(firstRow) { androidx.compose.runtime.derivedStateOf { list.firstVisibleItemIndex > firstRow } }
    // (only while this feed is what shows: under Now Playing, a screen or a sheet, a feed scrolled
    // down took every Back for itself; run 387's Back never closed the song's menu or the party's
    // sheet over Now Playing, as the music tab under them had scrolled past its mood chips)
    val tabsShown = LocalTabsShown.current
    val menuNow by YtCardMenu.shown.collectAsState()
    val partyNow by model.partySheet.collectAsState()
    val addNow by model.pendingAdd.collectAsState()
    val nameNow by model.renaming.collectAsState()
    val uncovered = !com.lumera.app.os.NeonOs.active || (tabsShown && menuNow == null && !partyNow && addNow == null && nameNow == null)
    androidx.activity.compose.BackHandler(enabled = deep && uncovered) {
        scope.launch {
            list.animateScrollToItem(0)
            if (doors) { runCatching { doorsAt.scrollToItem(0) }; delay(40) }
            runCatching { first.requestFocus() }
        }
    }
    // (after the page's own Back, so it has the key first)
    androidx.activity.compose.BackHandler(enabled = cardCarried != null && uncovered) { cardCarried?.let { com.lumera.app.youtube.YtMine.rowOrder(it.was, down = false) }; cardCarried = null; android.util.Log.i("NeonYouTube", "mine: the card back where it was") }
    androidx.activity.compose.BackHandler(enabled = carrying && uncovered) { carried = null; android.util.Log.i("NeonYouTube", "mine: the row back where it was") }
    // The pictures of the first cards of each row are fetched as soon as the rows arrive, so
    // stepping down shows each row whole instead of its pictures popping in one by one
    val context = androidx.compose.ui.platform.LocalContext.current
    val density = androidx.compose.ui.platform.LocalDensity.current
    val fetched = remember { HashSet<String>() }
    val rowAt by remember(rowKeys) { androidx.compose.runtime.derivedStateOf { if (com.lumera.app.os.NeonOs.active) rowKeys.indexOf(focusedKey).coerceAtLeast(0) else 0 } }
    LaunchedEffect(state.rows, rowAt) {
        val loader = coil.Coil.imageLoader(context)
        // After the rows' first frame, a few at a time: fifty requests started at once held the
        // main thread (where each request begins) just as the feed appeared
        delay(250)
        var started = 0
        // (Neon Tokyo OS: the rows in sight and the next ones, more of them as one goes down: eight rows of
        // pictures at once stood before those in view after a fast run; critic round 75)
        (if (com.lumera.app.os.NeonOs.active) state.rows.drop(rowAt).take(4) else state.rows.take(8)).forEach { row ->
            val square = musicSquare(music, row)
            val vertical = !music && com.lumera.app.youtube.HomeRows.isShorts(row)
            row.items.take(if (vertical) 9 else if (square) 7 else 6).forEach { v ->
                // Each picture once: the rows arrive in pieces and the same ones were asked again
                val url = (if (square) com.lumera.app.youtube.CoverArt.known(v) else null) ?: v.thumb ?: return@forEach
                if (!fetched.add(url)) return@forEach
                val channel = v.kind == YtVideo.Kind.Channel
                // The very size the card will ask for, so the card finds it in memory
                val w = with(density) { (if (vertical) Yt.ShortCard else if (channel && com.lumera.app.os.NeonOs.active && feed === model.subscriptions) SMALL_DISC else if (square || channel) Yt.SquareCard else Yt.CardWidth).roundToPx() }
                val ratio = if (vertical) 9f / 16f else if (square || channel) 1f else 16f / 9f
                loader.enqueue(coil.request.ImageRequest.Builder(context).data(url).size(w, (w / ratio).toInt()).build())
                if (++started % 4 == 0) delay(16)
            }
        }
    }
    // The first visit lands on the first card, as YouTube does; coming back keeps where you were
    // (with the doors over them, Explore's rows are waited for under what can already be opened)
    val showing = (state.rows.isNotEmpty() || doors) && !holding
    val standsBack = animateFloatAsState(if (state.old) 0.4f else 1f, tween(if (state.old) 120 else 200), label = "old")
    val stoodBack by remember { androidx.compose.runtime.derivedStateOf { standsBack.value < 1f } }
    LaunchedEffect(showing) {
        // (Neon Tokyo OS: unless a key took the focus elsewhere meanwhile, to the menu above all: the
        // rows arriving pulled it back out of there; function critic round 45)
        val began = android.os.SystemClock.uptimeMillis()
        if (showing && model.lastFocus == null) runCatching {
            delay(120)
            if (model.stack.value.isEmpty() && !(com.lumera.app.os.NeonOs.active && (model.touched && (model.railOpen || model.touchedAt >= began)))) first.requestFocus()
        }
    }
    // (this TV's songs come first as the network goes, and leave as it returns: whatever they took the
    // place of may have had the focus, and nothing had it then; code critic, 25 Dec)
    if (com.lumera.app.os.NeonOs.active) {
        val offlineRow = onDisk != null
        val rowWas = remember { booleanArrayOf(offlineRow) }
        LaunchedEffect(offlineRow) {
            if (rowWas[0] == offlineRow) return@LaunchedEffect
            rowWas[0] = offlineRow
            delay(160)
            if (!feedFocused && !model.railOpen && model.stack.value.isEmpty() && tabsShown) runCatching { first.requestFocus() }
        }
    }
    // (the card in focus went, and its whole row with it, as rows came in under a held arrow: nothing was lit
    // for over a second. Whatever took it, the row nearest to where it stood has the focus at once; critic round 78)
    if (com.lumera.app.os.NeonOs.active) {
        val hadIt = remember { booleanArrayOf(false) }
        LaunchedEffect(feedFocused, uncovered) {
            if (feedFocused) { hadIt[0] = true; return@LaunchedEffect }
            if (!uncovered || !hadIt[0]) return@LaunchedEffect
            hadIt[0] = false
            // (one taken out from its menu has an heir of its own, first)
            delay(if (android.os.SystemClock.uptimeMillis() - YtCardMenu.closedAt < 600L) 320 else 140)
            if (model.held || model.stack.value.isNotEmpty() || model.feedOf(model.tab.value) !== feed) return@LaunchedEffect
            // (what leads had it, and another leads now: the network went or came back. The row under it took the
            // focus, and the page scrolled; critic round 79)
            if (model.focusedRow == "lead" && focusedKey == null && leadNow.value && runCatching { first.requestFocus() }.isSuccess) return@LaunchedEffect
            val rest = carryTop
            val near = list.layoutInfo.visibleItemsInfo.filter { rowSpots.containsKey(it.key) }.sortedBy { kotlin.math.abs(it.offset - rest) + if (it.key == focusedKey) -10_000 else 0 }
            val to = near.firstOrNull { rowSpots[it.key]?.let { s -> runCatching { s.requestFocus() }.isSuccess } == true }
            if (to == null) model.focusLost.tryEmit(Unit)
            else android.util.Log.i("NeonYouTube", "focus: lost as the rows changed, given to the row nearest it")
        }
    }
    // (the card to go back to went while a screen was over the page: the first one instead)
    if (com.lumera.app.os.NeonOs.active) LaunchedEffect(Unit) { model.focusLost.collect {
        // (one taken out from its menu has an heir, which takes a moment longer: asked at once, the page
        // jumped to its top and back down; critic round 76)
        delay(if (android.os.SystemClock.uptimeMillis() - YtCardMenu.closedAt < 600L) 260 else 60)
        if (model.held || model.stack.value.isNotEmpty() || model.feedOf(model.tab.value) !== feed) return@collect
        // (scrolled down, the first card isn't there to ask, or is a page away: the list gives it to one that is in sight)
        val down = list.firstVisibleItemIndex > 0
        if (down) runCatching { whole.requestFocus() }
        if (!model.held && runCatching { first.requestFocus() }.isFailure && !down) runCatching { whole.requestFocus() }
        if (model.pageHeld) android.util.Log.i("NeonYouTube", "focus: given back to the ${model.tab.value} page")
    } }
    if (com.lumera.app.os.NeonOs.active) LaunchedEffect(Unit) { model.toTop.collect { list.scrollToItem(0); if (doors) runCatching { doorsAt.scrollToItem(0) }; delay(60); runCatching { first.requestFocus() } } }
    // (Neon Tokyo OS: before the first key, a fresh answer that brings another first card takes the
    // focus to it: nothing was chosen yet)
    val firstCard = if (lead != null || doors) "lead" else state.rows.firstOrNull()?.items?.firstOrNull()?.key
    // (and what comes to lead the page while no key has been pressed on it takes the focus and the
    // page's top: the way back to the music arrived above the first shelf, unseen; run 748, m-171)
    val shownAt = remember(showing) { android.os.SystemClock.uptimeMillis() }
    val ledBy = remember { arrayOfNulls<Any>(1) }
    if (com.lumera.app.os.NeonOs.active) LaunchedEffect(firstCard, showing) {
        if (!showing || firstCard == null) return@LaunchedEffect
        val was = ledBy[0]
        val another = was != null && was != firstCard
        ledBy[0] = firstCard
        // (or none since the page came up, the focus still on the card it began with)
        val untouched = !model.touched || (feedFocused && model.touchedAt < shownAt && model.focused.value?.key == was)
        if (model.stack.value.isNotEmpty() || !(if (another) untouched else !model.touched && model.lastFocus == null)) return@LaunchedEffect
        delay(60)
        if (another && (list.firstVisibleItemIndex > 0 || list.firstVisibleItemScrollOffset > 0)) { list.scrollToItem(0); delay(40) }
        runCatching { first.requestFocus() }
    }
    LaunchedEffect(whoNow == null) {
        whoIn = false
        if (whoNow == null) return@LaunchedEffect
        while (feedFocused && focusedKey != null && list.firstVisibleItemIndex < 3) delay(300)
        whoIn = true
        android.util.Log.i("NeonYouTube", "tastes: asked under what leads")
    }
    // (something was put on and heard instead: that says it, and the page is come back to without the question)
    if (whoNow != null) LaunchedEffect(tabsShown) {
        if (tabsShown && whoNow.chosen.isEmpty() && whoIn && !kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { com.lumera.app.youtube.MusicListens.nothingYet() } && !com.lumera.app.youtube.YtTastes.testing) com.lumera.app.youtube.YtTastes.over()
    }
    // (the mix has come to lead: on to its Play, and the row folds away behind)
    LaunchedEffect(who?.made, lead?.kind) {
        if (who?.made != true || (lead?.kind != com.lumera.app.youtube.HomeLead.Kind.Mix && lead?.kind != com.lumera.app.youtube.HomeLead.Kind.Session)) return@LaunchedEffect
        // (an arrow that takes the list over ends this too: the question went on standing there answered)
        try {
            if (feedFocused && focusedKey == "who") {
                delay(80)
                list.animateScrollToItem(0)
                for (n in 1..10) { if (runCatching { first.requestFocus() }.isSuccess) break; delay(40) }
                delay(260)
            }
        } finally { com.lumera.app.youtube.YtTastes.over() }
    }
    // (Home opens on one picture with nothing over it: neither its own name nor how long one has, which is
    // asked for from beside Play and then stands here for as long as one is chosen; critic round 76)
    val staged = isHome && com.lumera.app.os.NeonOs.active && lead != null && lead.kind != com.lumera.app.youtube.HomeLead.Kind.Disk && lead.kind != com.lumera.app.youtube.HomeLead.Kind.Session
    var stageLit by remember { mutableStateOf(false) }
    val stageReach = remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
    var timeHeld by remember { mutableStateOf(false) }
    val timeSpot = remember { FocusRequester() }
    var timeAsked by remember { mutableStateOf(false) }
    // (the pill first, the focus on it, and only then the time: the button asked for it is gone with the
    // first one chosen, and the focus went with it)
    if (timeAsked) LaunchedEffect(Unit) { com.lumera.app.os.OsFocus.whenThere(timeSpot); model.stepTime(); withFrameNanos { }; timeAsked = false }
    val timeUp = !staged || timeAsked || timeHeld || timeNow != com.lumera.app.youtube.YtWhen.Time.Any
    // (nor does its name come back beside the time chosen, pushing it along, while what fits is looked for)
    val nameless = staged || (isHome && com.lumera.app.os.NeonOs.active && (timeHeld || timeAsked || timeNow != com.lumera.app.youtube.YtWhen.Time.Any))
    val title = model.tab.collectAsState().value.label
    // Neon Tokyo OS: YouTube Music's moods over the music tab (Relax, Workout, Energize...)
    val moods by model.musicMoods.collectAsState()
    val moodsShown = music && com.lumera.app.os.NeonOs.active && moods.isNotEmpty()
    // (Neon Tokyo OS: from the start, before anything has the focus: the first card to take it pulled
    // the page up under its own name, run 751's m-71)
    val rowZero = remember { booleanArrayOf(com.lumera.app.os.NeonOs.active) }
    // (the focus on a row's See all, on no card)
    var onTile by remember { mutableStateOf(false) }
    // (Neon Tokyo OS: someone has Subscriptions in front of them: what comes from now on is new next time)
    if (com.lumera.app.os.NeonOs.active && feed === model.subscriptions) {
        val inFront = LocalTabsShown.current && state.rows.isNotEmpty()
        val life = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
        LaunchedEffect(inFront) {
            if (!inFront) return@LaunchedEffect
            delay(3_000)
            while (true) {
                // (nor while it is only passed by, the menu at the left still open over it)
                if (model.railOpen) { delay(1_000); continue }
                if (life.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED) && com.lumera.app.youtube.YtNight.quiet() < 10 * 60_000L) com.lumera.app.youtube.YtLooked.looked(model.whoLooks())
                delay(5 * 60_000L)
            }
        }
    }
    // (the page's shape stood there first: what comes brightens into it)
    val ghosted = remember { booleanArrayOf(false) }
    val unasked = com.lumera.app.os.NeonOs.active && isHome && raw.loadedAt == 0L && state.error == null && !offline
    val moodScope = rememberCoroutineScope()
    // (the card read out at the top, for the light it throws there)
    val readOut = remember { mutableStateOf<YtVideo?>(null) }
    Box(Modifier.fillMaxSize()) {
    if (com.lumera.app.os.NeonOs.active && hero && !music) StageLight(readOut)
    if (com.lumera.app.os.NeonOs.active && isHome) LeadStage(lead?.takeIf { staged && !(holding && state.rows.isNotEmpty()) }, { stageLit }, list, Modifier.align(Alignment.TopEnd), reach = { stageReach.floatValue })
    Column(Modifier.fillMaxSize()) {
        when {
            // (nor is a page nothing has been asked for yet an empty one: "No videos right now" stood on
            // Home before the first answer; looks critic round 72)
            (state.rows.isEmpty() && (state.loading || unasked) && !doors && !(timed && raw.rows.isNotEmpty())) || (holding && state.rows.isNotEmpty()) -> {
                androidx.compose.runtime.SideEffect { ghosted[0] = true }
                if (hero) Header(title, onSearch = { model.openSearch() }, onParty = if (music) ({ model.partySheet.value = true }) else null, onNowPlaying = { model.push(com.lumera.app.youtube.YtScreen.NowPlaying) }, note = raw.note ?: if (offline) "Offline" else null, onGoOn = if (com.lumera.app.os.NeonOs.active) ({ v -> open(v, null, true) }) else null, onSignIn = { model.push(com.lumera.app.youtube.YtScreen.SignIn) }, onDoor = onDoor, ownSignIn = onSignIn != null, bare = isHome && com.lumera.app.os.NeonOs.active)
                if (moodsShown) MoodChips(model)
                YtSkeletonRows(square = music, lead = com.lumera.app.os.NeonOs.active && (isHome || music), bare = isHome)
            }
            state.rows.isEmpty() && !doors && !(timed && raw.rows.isNotEmpty()) -> {
                if (hero) Header(title, onSearch = { model.openSearch() }, onParty = if (music) ({ model.partySheet.value = true }) else null, onNowPlaying = { model.push(com.lumera.app.youtube.YtScreen.NowPlaying) }, note = raw.note ?: if (offline) "Offline" else null, onGoOn = if (com.lumera.app.os.NeonOs.active) ({ v -> open(v, null, true) }) else null, onSignIn = { model.push(com.lumera.app.youtube.YtScreen.SignIn) }, onDoor = onDoor, ownSignIn = onSignIn != null)
                if (moodsShown) MoodChips(model)
                // (signed out, the way in comes first: the empty account tab's own note is an error
                // too, and it stood with a Try again that could only fail again; function critic round 11)
                if (com.lumera.app.os.NeonOs.active && onSignIn != null) SignInNote(empty, onSignIn)
                // Neon Tokyo OS: a page that failed offers to try again (and loads by itself when the network returns)
                else if (com.lumera.app.os.NeonOs.active && state.error != null) RetryNote(state.error!!) { model.refresh(model.tab.value) }
                // (a guest's own tab, empty at first: said as the signed-out one is, with nothing to press)
                else if (com.lumera.app.os.NeonOs.active && state.error == null && '\n' in empty) SignInNote(empty, null)
                else if (com.lumera.app.os.NeonOs.active && isHome) RetryNote(empty) { model.refresh(model.tab.value) }
                else EmptyNote(state.error ?: empty)
            }
            // With the header on top, the first row's cards rest exactly where they are drawn (under
            // the header and the row's name), so landing on them never pushes the search half away;
            // deeper rows glide to that same place
            // (Neon Tokyo OS: the first row of the music, with the moods over it, stays where it is
            // drawn, the tab's name and the moods in sight; looks critic round 7 found the music tab
            // opening with both scrolled away, the first row pulled up to where deeper rows rest)
            // (Neon Tokyo OS: on any tab with its name on top, the first row stays where it is drawn:
            // pulled 7 dp up to the pivot, the list counted as scrolled and its top fade wiped the
            // tab's name and search away; looks critic round 19 found Explore with no name, m-114)
            // (Neon Tokyo OS: 28 dp of air between the card read out at the top and the row's own name:
            // 14 of them read as one block, looks critic round 66)
            else -> androidx.compose.runtime.CompositionLocalProvider(LocalYtOneVoice provides (feedFocused && com.lumera.app.os.NeonOs.active)) { YtRowsPivot(at = if (hero) HEADER_H + (if (com.lumera.app.os.NeonOs.active) 57.dp else 37.dp) else 48.dp, skip = { ((moodsShown || (hero && com.lumera.app.os.NeonOs.active)) && rowZero[0]) || focusedKey == "left-out" }) { LazyColumn(
                state = list,
                // Coming back down from the search, or in from the menu, lands on the card you left
                // (OS: once scrolled, the rows melt into the top of the screen)
                // (wholly gone at 75 dp, where the row above ends: at 62 the foot of the card that leads stood
                // as a bright sliver across the header; themes critic t9, 27 Dec)
                // (in from the menu for the first time: the page's first card, not the one nearest the
                // menu's own row; run 751's Right from Library landed on its second row, m-133)
                modifier = Modifier.focusRequester(whole).onFocusChanged { feedFocused = it.hasFocus }.focusRestorer { if (com.lumera.app.os.NeonOs.active && list.firstVisibleItemIndex == 0 && !(doors && doorsAt.firstVisibleItemIndex > 0)) first else FocusRequester.Default }.osTopFade(88.dp, clear = 0.94f) { list.firstVisibleItemIndex > 0 || list.firstVisibleItemScrollOffset > 0 }.then(if (com.lumera.app.os.NeonOs.active && ghosted[0]) Modifier.osArrive() else Modifier)
                    .then(if (!com.lumera.app.os.NeonOs.active) Modifier else Modifier.onPreviewKeyEvent { e -> cardCarryKeys(e, cardCarried, ownShown.value) { cardCarried = it } || rowCarryKeys(e, carried, { carried = it }) { c ->
                        val names = c.order.mapNotNull { k -> keyed.firstOrNull { it.first == k }?.second }.map(com.lumera.app.youtube.YtMine::name)
                        if (mineKey != null) com.lumera.app.youtube.YtMine.putDown(mineKey, c.name, names)
                        carried = null
                    } }),
                // (Neon Tokyo OS: room for the last row to rest where the others do, its whole foot in
                // sight: the faces of the Library's last row were cut flat by the screen; looks critic round 75)
                contentPadding = PaddingValues(top = 0.dp, bottom = if (com.lumera.app.os.NeonOs.active) 250.dp else 120.dp),
                verticalArrangement = Arrangement.spacedBy(if (com.lumera.app.os.NeonOs.active) 14.dp else 4.dp)
            ) {
                // The tab's name and the search scroll away with the rows, so going down shows more of them
                if (hero) item(key = "header") { Header(title, onSearch = { model.openSearch() }, onParty = if (music) ({ model.partySheet.value = true }) else null, onNowPlaying = { model.push(com.lumera.app.youtube.YtScreen.NowPlaying) }, note = raw.note ?: if (offline) "Offline" else null, onGoOn = if (com.lumera.app.os.NeonOs.active) ({ v -> open(v, null, true) }) else null, onSignIn = { model.push(com.lumera.app.youtube.YtScreen.SignIn) }, onDoor = onDoor, ownSignIn = onSignIn != null && feed === model.library && !state.loading && state.rows.size <= 3, time = if (isHome && com.lumera.app.os.NeonOs.active && !offline && timeUp) timeNow else null, onTime = { model.stepTime() }, bare = nameless, timeSpot = timeSpot, onTimeHeld = { timeHeld = it }) }
                if (moodsShown) item(key = "moods") { Box(Modifier.awayDim(offline)) { MoodChips(model, moodsFirst) { moodScope.launch { list.scrollToItem(0) } } } }
                if (lead != null) item(key = "lead") {
                    if (lead.kind == com.lumera.app.youtube.HomeLead.Kind.Session || lead.kind == com.lumera.app.youtube.HomeLead.Kind.Mix || lead.kind == com.lumera.app.youtube.HomeLead.Kind.Disk || lead.kind == com.lumera.app.youtube.HomeLead.Kind.Shelf) {
                        val shelf = lead.kind == com.lumera.app.youtube.HomeLead.Kind.Shelf
                        val does = LocalCardMove.current
                        YtMusicLeadCard(
                            lead, first,
                            onPlay = { if (shelf) { YtCardMenu.asCard(); does(lead.video, CardAction.PagePlay) } else open(lead.video, lead.row, true) },
                            onGoOn = lead.also?.let { left -> { open(left, null, true) } },
                            onOther = remember(state.rows, lead) {
                                if (shelf) return@remember { YtCardMenu.asCard(); does(lead.video, CardAction.PageShuffle) }
                                if (lead.kind == com.lumera.app.youtube.HomeLead.Kind.Disk) return@remember if ((lead.row?.items?.size ?: 0) < 2) null else ({ open(com.lumera.app.youtube.YtVideo.bare(com.lumera.app.youtube.YtAhead.CARD_SHUFFLED), null, true) })
                                val bare = com.lumera.app.youtube.YtVideo.bare(if (lead.kind == com.lumera.app.youtube.HomeLead.Kind.Mix) com.lumera.app.youtube.MusicListens.MIX_SHUFFLED else com.lumera.app.youtube.MusicListens.MIX_ID)
                                if (lead.kind == com.lumera.app.youtube.HomeLead.Kind.Mix || raw.rows.any { r -> r.items.any { it.id == com.lumera.app.youtube.MusicListens.MIX_ID } }) ({ open(bare, null, true) }) else null
                            },
                            onFocused = {
                                model.focused.value = lead.video; focusedKey = null; model.focusedRow = "lead"
                                rowZero[0] = true
                                if (list.firstVisibleItemIndex > 0 || list.firstVisibleItemScrollOffset > 0) scope.launch { list.animateScrollToItem(0) }
                            }
                        )
                        return@item
                    }
                    val some = remember(state.rows, timed) { model.something { it }.size >= 3 }
                    YtLeadCard(
                        lead, first,
                        onPlay = { open(lead.video, lead.row, false) },
                        onSomething = if (some) ({ open(com.lumera.app.youtube.YtVideo.bare(com.lumera.app.youtube.HomeLead.SOMETHING), null, false) }) else null,
                        // (an evening dealt with other time for it isn't this one's)
                        goOn = evening?.takeIf { !timed }?.let { "Your evening  \u00B7  ${it.at + 1} of ${it.run.size}" },
                        onGoOn = { open(com.lumera.app.youtube.YtVideo.bare(com.lumera.app.youtube.YtEvening.CARD), null, false) },
                        onStage = { stageLit = it },
                        onReach = { stageReach.floatValue = it },
                        onTime = if ((timeUp && !timeAsked) || offline) null else ({ timeAsked = true }),
                        onFocused = {
                            model.focused.value = lead.video; focusedKey = null; model.focusedRow = "lead"
                            rowZero[0] = true
                            if (list.firstVisibleItemIndex > 0 || list.firstVisibleItemScrollOffset > 0) scope.launch { list.animateScrollToItem(0) }
                        }
                    )
                }
                if (who != null) item(key = "who") {
                    TastesRow(who, onFocused = { model.focused.value = it; focusedKey = "who"; model.focusedRow = "who"; rowZero[0] = false; onTile = false }, onPick = { model.likes(it) })
                }
                if (doors) item(key = "doors") {
                    SubjectDoors(doorsAt, first, onFocused = {
                        model.focused.value = null; focusedKey = null; model.focusedRow = "lead"
                        rowZero[0] = true
                        if (list.firstVisibleItemIndex > 0 || list.firstVisibleItemScrollOffset > 0) scope.launch { list.animateScrollToItem(0) }
                    }) { s -> model.push(YtScreen.SubjectPage(s.name)) }
                }
                // (YouTube's own rows still on their way, or not coming: said under the doors, which open all the same)
                if (doors && state.rows.isEmpty()) item(key = "under-doors") {
                    if (state.loading) YtSkeletonRows()
                    else if (state.error != null) RetryNote(state.error!!, take = !feedFocused) { model.refresh(model.tab.value) }
                    else EmptyNote(empty)
                }
                if (timed && state.rows.isEmpty() && lead == null) item(key = "no-time") {
                    if (forTime.busy) { YtSkeletonRows(lead = true, bare = true); return@item }
                    Text(
                        if (forTime.busy) "" else if (timeNow == com.lumera.app.youtube.YtWhen.Time.Live) "Nothing live just now. Press OK for any length" else "Nothing that long just now. Press OK for another",
                        style = Yt.body(16.sp, Yt.Muted), modifier = Modifier.padding(start = LocalYtGutter.current, top = 26.dp)
                    )
                }
                itemsIndexed(state.rows, key = { i, _ -> rowKeys[i] }) { i, row ->
                    val squareRow = musicSquare(music, row) || row === onDisk
                    val shortsRow = !music && com.lumera.app.youtube.HomeRows.isShorts(row)
                    // (Neon Tokyo OS: Up from the first row goes up to the mood chips, the list
                    // brought to its top first: run 387 and 395 found Up there did nothing once the
                    // chips had scrolled away above it, and the moods could not be reached)
                    // (with a card leading, Up goes to that; and from it to the moods)
                    // (another mood picked: these are the last one's, stood back until its own come)
                    val isCarried = carried?.key == rowKeys[i]
                    val left = leftOut?.takeIf { it.key == rowKeys[i] }
                    if (left != null) {
                        RowLeftLine(left.title, left.tall, onGone = { hadFocus ->
                            if (leftOut !== left) return@RowLeftLine
                            if (hadFocus && !focusHere.moveFocus(androidx.compose.ui.focus.FocusDirection.Down)) focusHere.moveFocus(androidx.compose.ui.focus.FocusDirection.Up)
                            leftOut = null
                        }, onFocused = { model.focused.value = null; focusedKey = rowKeys[i]; model.focusedRow = rowKeys[i]; rowZero[0] = false; onTile = true }) {
                            broughtBack = rowKeys[i]
                            leftOut = null
                            if (mineKey != null) com.lumera.app.youtube.YtMine.bringBack(mineKey, left.name)
                            scope.launch { com.lumera.app.os.OsFocus.whenThere(undone); broughtBack = null }
                        }
                        return@itemsIndexed
                    }
                    Box((if (com.lumera.app.os.NeonOs.active) Modifier.focusRequester(rowSpots.getOrPut(rowKeys[i]) { FocusRequester() }) else Modifier).then(if (stoodBack) Modifier.graphicsLayer { alpha = standsBack.value } else Modifier).then(if (!com.lumera.app.os.NeonOs.active) Modifier else Modifier.then(if (carrying && !com.lumera.app.os.OsAccess.still) Modifier.animateItem(fadeInSpec = null, fadeOutSpec = null, placementSpec = tween(180)) else Modifier).graphicsLayer {
                        val back = if (isCarried) 0f else aside.value
                        alpha = 1f - 0.66f * back
                        scaleX = 1f - 0.03f * back; scaleY = scaleX
                        // (the one carried is off the page, over its place)
                        if (isCarried) translationY = -6.dp.toPx() * aside.value
                        transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0.5f)
                    }).then(if (moodsShown && i == 0 && lead == null && who == null) Modifier.onPreviewKeyEvent { e ->
                        if (e.key != androidx.compose.ui.input.key.Key.DirectionUp) return@onPreviewKeyEvent false
                        if (e.type == androidx.compose.ui.input.key.KeyEventType.KeyDown && e.nativeKeyEvent.repeatCount == 0) scope.launch {
                            list.animateScrollToItem(0)
                            runCatching { moodsFirst.requestFocus() }
                        }
                        true
                    } else Modifier)) {
                    // (the channels followed small over what they put up, and how old a video is before
                    // how many saw it: [YtWhen.paper])
                    val paper = com.lumera.app.os.NeonOs.active && feed === model.subscriptions
                    // (what a card's menu can do with the row it stands in)
                    val title0 = row.title
                    val spot = if (mineKey == null) null else remember(rowKeys[i], title0, keyed.size > 2, asMine.out.size) {
                        val name = com.lumera.app.youtube.YtMine.name(row)
                        val key = rowKeys[i]
                        RowSpot(if (name.isEmpty()) "" else if (title0.startsWith(com.lumera.app.youtube.YtBecause.WORDS)) com.lumera.app.youtube.YtBecause.WORDS else title0, keyed.size > 2, asMine.out.size,
                            carry = { carried = RowCarry(key, name, keysNow.value); android.util.Log.i("NeonYouTube", "mine: \"$name\" taken up, row ${keysNow.value.indexOf(key) + 1} of ${keysNow.value.size}") },
                            leave = { leftOut = RowLeft(key, name, title0, list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == key }?.size ?: 0); com.lumera.app.youtube.YtMine.leaveOut(mineKey, row) },
                            back = { com.lumera.app.youtube.YtMine.bringBack(mineKey) },
                            card = if (title0 != com.lumera.app.youtube.YtMine.ROW) null else ({ v -> cardCarried = CardCarry(v.id, com.lumera.app.youtube.YtMine.rowIds()); android.util.Log.i("NeonYouTube", "mine: ${v.id} taken up in your row") }),
                            call = if (title0 != com.lumera.app.youtube.YtMine.ROW) null else ({ model.renamingMine = true; model.renaming.value = com.lumera.app.youtube.YtVideo.bare(com.lumera.app.youtube.YtMine.ROW_ID, com.lumera.app.youtube.YtMine.ROW) }))
                    }
                    androidx.compose.runtime.CompositionLocalProvider(LocalYtRowSpot provides spot, LocalYtKeepsAge provides paper, LocalYtCalm provides (com.lumera.app.os.NeonOs.active && (isHome || feed === model.subscriptions || feed === model.explore)), LocalYtDisc provides if (paper && i == 0) SMALL_DISC else null,
                        LocalYtCardWidth provides if (!largeRow || title0 != com.lumera.app.youtube.YtMine.ROW) null else rowWide.value,
                        LocalYtCardWhole provides if (!largeRow || title0 != com.lumera.app.youtube.YtMine.ROW) null else if (large) LARGE_CARD else Yt.CardWidth) {
                    YtRowView(
                        row,
                        onOpen = { v, r -> open(v, r, music || r === onDisk) },
                        onSeeAllFocused = { onTile = true },
                        onFocused = {
                            onTile = false
                            model.focused.value = it; focusedKey = rowKeys[i]; model.focusedRow = rowKeys[i]
                            // (gone along: a row one uses)
                            if (mineKey != null && it.key != row.items.firstOrNull()?.key) com.lumera.app.youtube.YtPassed.rowUsed(com.lumera.app.youtube.YtMine.name(row))
                            rowZero[0] = i == 0 && lead == null && !doors
                            // (back up to the first row from deeper ones: the list to its top, the tab's name in sight)
                            if ((moodsShown || (hero && com.lumera.app.os.NeonOs.active)) && i == 0 && lead == null && !doors && (list.firstVisibleItemIndex > 0 || list.firstVisibleItemScrollOffset > 0)) scope.launch { list.animateScrollToItem(0) }
                        },
                        onNeedMore = { model.more(feed, it) },
                        square = squareRow,
                        vertical = shortsRow,
                        firstRequester = if (broughtBack == rowKeys[i]) undone else if (i == 0 && lead == null && !doors) first else null,
                        heading = if (isCarried) ({ CarriedName(if (row.title == com.lumera.app.youtube.YtMine.ROW && isHome) com.lumera.app.youtube.YtMine.rowName() else row.title) }) else if (isHome && row.raw == null && row.title == com.lumera.app.youtube.YtMine.ROW && com.lumera.app.os.NeonOs.active) ({ OwnRowName(row.items.size, cardCarried != null) }) else if (mineKey != null && isHome && spot?.goes == true) ({ RowName(row.title, com.lumera.app.youtube.YtMine.name(row), at = { focusedKey == rowKeys[i] && feedFocused && !onTile }) }) else null,
                        // (Neon Tokyo OS: each library row ends in its own page, with Play all:
                        // function critic round 22; a TV playlist's page is the live one)
                        onSeeAll = if (framed && row.title == com.lumera.app.youtube.YtFrames.ROW && row.raw == null) ({ model.push(com.lumera.app.youtube.YtScreen.Frames) })
                        else if (com.lumera.app.os.NeonOs.active && feed === model.library && !shortsRow) ({
                            val key = com.lumera.app.youtube.YtLocalLists.keyOfType(row.type)
                            if (key != null) model.push(com.lumera.app.youtube.YtScreen.Grid(row.title, "ON THIS TV") { com.lumera.app.youtube.YtLocalLists.listRow(key) })
                            else model.push(com.lumera.app.youtube.YtScreen.Grid(row.title, LIBRARY_PAGE, library = true) { model.libraryRow(row.title, row.type, row.list) })
                        })
                        // (Neon Tokyo OS: the music tab's Liked songs, narrowed from liked videos, end in
                        // a page of every song found, as many as were read: Adrian's liked music, 24 Dec)
                        else if (com.lumera.app.os.NeonOs.active && music && row.raw == null && row.title == osEn("Gillade låtar", "Liked songs") && model.likedSongsAll() != null) ({
                            model.push(com.lumera.app.youtube.YtScreen.Grid(row.title, "YOUR MUSIC", grows = model.likedCount) { model.likedSongsAll() })
                        })
                        // (and the row of the channels followed, the newest first, in all of them from A
                        // to Z: past a screenful one was only found by going through the row)
                        else if (com.lumera.app.os.NeonOs.active && feed === model.subscriptions && i == 0 && row.items.size > 6 && row.items.all { it.kind == YtVideo.Kind.Channel }) ({
                            model.push(com.lumera.app.youtube.YtScreen.Grid("All channels", "SUBSCRIPTIONS") { model.allChannels() })
                        }) else null,
                        seeAllNote = if (com.lumera.app.os.NeonOs.active && music && row.raw == null && row.title == osEn("Gillade låtar", "Liked songs")) {
                            val reading by model.likedReading.collectAsState()
                            // (counted as the songs come, past the row's 40: it stood at "40+"; function critic round 27)
                            val count by model.likedCount.collectAsState()
                            remember(count, reading) { model.likedSongsNote() }
                        } else if (framed && row.title == com.lumera.app.youtube.YtFrames.ROW && row.raw == null) "${row.items.size} frames" else null
                    )
                    }
                    }
                }
                // (Neon Tokyo OS: what one has left out of the page, at its end, each one press from being back)
                val away = asMine.out.filterKeys { it != leftOut?.name }
                if (away.isNotEmpty() && !carrying && (!(state.loading && state.rows.isNotEmpty()) || focusedKey == "left-out")) item(key = "left-out") {
                    LeftOutRows(away, onFocused = { model.focused.value = null; focusedKey = "left-out"; model.focusedRow = "left-out"; rowZero[0] = false; onTile = true }) { name, title ->
                        // (on from it first: the chip goes, and the focus with it, critic round 76)
                        if (away.size == 1) focusHere.moveFocus(androidx.compose.ui.focus.FocusDirection.Up)
                        if (mineKey != null) com.lumera.app.youtube.YtMine.bringBack(mineKey, name)
                        model.toast("\u201C$title\u201D is back on the page")
                    }
                }
                // (Neon Tokyo OS: signed out, a library of what this TV kept says under its few rows
                // what signing in adds, with the way in: one short row over an empty screen read as
                // a page that hadn't loaded; looks critic round 23, m-115)
                if (com.lumera.app.os.NeonOs.active && feed === model.library && onSignIn != null && !state.loading && state.rows.size <= 3) item(key = "lib-sign-in") {
                    // (the chip under the words, on their left edge: beside them it lined up with
                    // nothing; looks critic round 24, m-116)
                    Row(Modifier.padding(start = LocalYtGutter.current, top = 22.dp, end = 55.dp), verticalAlignment = Alignment.Top) {
                        Icon(Icons.Rounded.AccountCircle, null, tint = Yt.Text.copy(alpha = 0.55f), modifier = Modifier.padding(top = 1.dp).size(30.dp))
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.widthIn(max = 600.dp)) {
                            val lost = lostAccount()
                            Text(if (lost != null) "${lost.name.ifBlank { "Your account" }} is signed out" else "Your YouTube library comes with signing in", style = Yt.body(16.sp, Yt.Text, FontWeight.Medium))
                            Text(if (lost != null) "Google asked for a new sign-in. Your playlists, liked videos and history are back with it" else "Playlists, liked videos and history from any screen, plus what\u2019s saved on this TV", style = Yt.body(14.sp, Yt.Muted), modifier = Modifier.padding(top = 2.dp))
                            // (reached from the rows only: Right from the menu's Library, level with it, landed
                            // here instead of on the first card; run 643, m-116; and Right from it goes
                            // nowhere: it went on to the header's Search, function critic round 24)
                            TextChip("Sign in", lit = true, modifier = Modifier.padding(top = 14.dp).focusProperties {
                                canFocus = feedFocused
                                right = FocusRequester.Cancel
                            }) { onSignIn() }
                        }
                    }
                }
                if (com.lumera.app.os.NeonOs.active) {
                    // (more on its way: a row's own shape, not a ring under the last one)
                    if ((state.loading && state.rows.isNotEmpty()) || (timed && forTime.busy && state.rows.isNotEmpty())) item(key = "more-coming") { CardsComing(Modifier.padding(start = LocalYtGutter.current, top = 34.dp, bottom = 24.dp), square = music) }
                }
                else if (state.loading || (timed && forTime.busy && state.rows.isNotEmpty())) item { Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { NeonSpinner(size = 36.dp) } }
            } } }
        }
    }
    if (com.lumera.app.os.NeonOs.active && hero) ReadingLine(model, list, { focusedKey != null }, (feedFocused || menuNow != null) && !onTile && tabsShown && !partyNow && addNow == null && nameNow == null && !carrying, readOut)
    }
}

/**
 * Neon Tokyo OS: the card in focus said large at the top of the page, its whole name and its facts,
 * once the page's own name has gone up out of sight: the names under the cards are small and cut to
 * two lines, and from a sofa one had to lean in to choose (critic of finding something to watch,
 * 26 Dec). It stands where the rows have melted away, and goes while the focus runs through them.
 */
@Composable
private fun BoxScope.ReadingLine(model: YtModel, list: androidx.compose.foundation.lazy.LazyListState, inRows: () -> Boolean, on: Boolean, out: androidx.compose.runtime.MutableState<YtVideo?>) {
    val card by model.focused.collectAsState()
    // (on its way from what leads down to the rows already: it came only once the page's head was wholly gone,
    // and the band over the rows stood empty meanwhile; critics round 77 to 79)
    val begins = with(androidx.compose.ui.platform.LocalDensity.current) { 24.dp.toPx() }
    val away by remember(list) { androidx.compose.runtime.derivedStateOf { list.firstVisibleItemIndex > 0 || (inRows() && list.firstVisibleItemScrollOffset > begins) } }
    val shown = on && away
    var said by out
    val pace = remember { NamePace() }
    LaunchedEffect(card, shown) {
        // (the same card told anew, a playlist just renamed: said as it is now, with no blink)
        if (shown && card != null && said?.key == card?.key) { said = card; return@LaunchedEffect }
        // (a menu or a sheet on its way out: the same name is back in a moment, never an empty band there; looks critic round 77)
        if (!shown || card == null) { if (away && said != null) delay(600); said = null; return@LaunchedEffect }
        // (the last name stays while the focus runs, as a page's head does: it stood empty; looks critic round 73)
        // (and is never the card before for long: the ring leads, the name follows; looks critic round 80)
        if (said != null) pace.wait()
        pace.told()
        said = card
    }
    AnimatedContent(
        said, contentKey = { it?.key },
        // (the page's own name on its way back there: the card's is gone at once, or two names stood on each other; looks critic round 72)
        transitionSpec = { fadeIn(tween(if (initialState == null) 120 else 110, if (initialState == null) 0 else 50)) togetherWith (if (list.firstVisibleItemIndex == 0) fadeOut(androidx.compose.animation.core.snap()) else fadeOut(tween(50))) using null },
        modifier = Modifier.align(Alignment.TopStart).graphicsLayer { alpha = if (toastUp.value) 0f else if (list.firstVisibleItemIndex > 0) 1f else if (!inRows()) 0f else ((list.firstVisibleItemScrollOffset - begins) / (begins * 1.9f)).coerceIn(0f, 1f) }.padding(start = LocalYtGutter.current, end = 55.dp, top = 14.dp).fillMaxWidth(), label = "readingLine"
    ) { v ->
        if (v == null) Spacer(Modifier.fillMaxWidth().height(50.dp))
        else Column(Modifier.widthIn(max = 620.dp).height(50.dp)) {
            val called = com.lumera.app.youtube.YtLists.nameOf(v)
            Text(remember(called) { playerTitle(called) }, style = Yt.body(24.sp, Yt.Text, FontWeight.SemiBold), maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            Text(remember(v) { com.lumera.app.youtube.HomeLead.facts(v) }, style = Yt.body(13.5.sp, Yt.Muted), maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.padding(top = 1.dp))
        }
    }
}

/**
 * Neon Tokyo OS: the colours of the card read out at the top, as faint light from the screen's corner
 * behind its name, once the focus has rested on it: the page's top is lit by what one looks at
 * (looks critic round 66: "the stage"). Its colours alone, a few pixels of its picture brought down to
 * night: the picture itself there was one more thing to look at (looks critic round 74).
 */
@Composable
private fun BoxScope.StageLight(out: androidx.compose.runtime.State<YtVideo?>) {
    var lit by remember { mutableStateOf<String?>(null) }
    val context = androidx.compose.ui.platform.LocalContext.current
    val v = out.value
    LaunchedEffect(v?.key) {
        // (while the focus runs the last one stays, and goes only with the line itself)
        delay(if (v == null) 420 else 300)
        lit = v?.takeIf { it.playable && it.kind == YtVideo.Kind.Video && it.id.length == 11 }?.thumb?.takeIf { it.isNotBlank() }
    }
    AnimatedContent(
        lit, transitionSpec = { fadeIn(tween(260)) togetherWith fadeOut(tween(260)) using null },
        modifier = Modifier.align(Alignment.TopEnd), label = "stageLight"
    ) { url ->
        if (url == null) Spacer(Modifier.width(STAGE_W).height(STAGE_H))
        else {
            // (faded in only once it is there: a still that took its time came in at one blow)
            var came by remember(url) { mutableStateOf(false) }
            val a by animateFloatAsState(if (came) 0.4f else 0f, tween(300), label = "stageCame")
            AsyncImage(
                remember(url) { ImageRequest.Builder(context).data(url).size(8, 8).precision(coil.size.Precision.EXACT).transformations(Dusk).build() },
                null, contentScale = ContentScale.Crop, alignment = androidx.compose.ui.BiasAlignment(0f, -0.35f),
                onSuccess = { came = true },
                modifier = Modifier.width(STAGE_W).height(STAGE_H)
                    .graphicsLayer { alpha = a; compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }
                    .drawWithContent {
                        drawContent()
                        drawRect(androidx.compose.ui.graphics.Brush.horizontalGradient(0f to Color.Transparent, 0.3f to Color.Black.copy(alpha = 0.16f), 0.62f to Color.Black.copy(alpha = 0.72f), 1f to Color.Black), blendMode = androidx.compose.ui.graphics.BlendMode.DstIn)
                        drawRect(androidx.compose.ui.graphics.Brush.verticalGradient(0f to Color.Black, 0.36f to Color.Black.copy(alpha = 0.78f), 0.72f to Color.Black.copy(alpha = 0.26f), 1f to Color.Transparent), blendMode = androidx.compose.ui.graphics.BlendMode.DstIn)
                    }
            )
        }
    }
}
private val STAGE_W = 480.dp
/** Where the rows' cards begin under the line ([YtRowsPivot] in the feed). */
private val STAGE_H = 122.dp

/** Neon Tokyo OS: a page's head: its name, or with [on] the card in focus read out in its place, under the page's name ([ReadingLine]). */
@Composable
internal fun HeadReading(model: YtModel, name: String, eyebrow: String?, on: Boolean, modifier: Modifier) =
    CardReading(model, on, { it.playable }, modifier.fillMaxWidth()) { v ->
        if (v == null) SectionTitle(name, eyebrow, Modifier.fillMaxWidth())
        else SectionTitle(
            remember(v.title) { playerTitle(v.title) },
            // (a head of one line stays one)
            if (eyebrow == null) null else remember(v, name) { listOf(name.uppercase(), com.lumera.app.youtube.HomeLead.facts(v)).filter { it.isNotBlank() }.joinToString("  \u00B7  ") }, Modifier.fillMaxWidth(), lines = 1
        )
    }

/** Neon Tokyo OS: the card in focus once the focus rests, for [content] to read out; null while it runs, with [on] false, or on what isn't [fit]. */
/**
 * When the name at the top of a page follows the focus: 90 ms after the card was met, and with an arrow held
 * one name in 180 ms. It waited 380 ms from the last press and named a card long left (looks critic round 80).
 */
internal class NamePace(private val clock: () -> Long = { android.os.SystemClock.uptimeMillis() }) {
    private var toldAt = 0L
    private var since = -1L
    /** How long until the next may be told. */
    fun left(): Long {
        val now = clock()
        if (since < 0) since = now
        return maxOf(since + 90L, toldAt + 180L) - now
    }
    fun told() { toldAt = clock(); since = -1L }
    suspend fun wait() { left().let { if (it > 0) delay(it) } }
}

@Composable
internal fun CardReading(model: YtModel, on: Boolean, fit: (YtVideo) -> Boolean, modifier: Modifier, content: @Composable (YtVideo?) -> Unit) =
    CardReading(model.focused.collectAsState().value, on, fit, modifier, content)

@Composable
internal fun CardReading(card: YtVideo?, on: Boolean, fit: (YtVideo) -> Boolean, modifier: Modifier, content: @Composable (YtVideo?) -> Unit) {
    var said by remember { mutableStateOf<YtVideo?>(null) }
    val pace = remember { NamePace() }
    LaunchedEffect(card, on) {
        // (the same card told anew, a playlist just renamed: said as it is now)
        if (on && card != null && said?.key == card.key && fit(card)) { said = card; return@LaunchedEffect }
        if (!on || card?.let(fit) != true) { said = null; return@LaunchedEffect }
        pace.wait()
        pace.told()
        said = card
    }
    AnimatedContent(
        said, contentKey = { it?.key },
        // (the old words out before the new come in: one name stood on the other; whole-OS critic round 62)
        transitionSpec = { fadeIn(tween(110, 50)) togetherWith fadeOut(tween(50)) using null },
        modifier = modifier.graphicsLayer { alpha = if (toastUp.value) 0f else 1f }, label = "cardReading"
    ) { v -> content(v) }
}

/** Neon Tokyo OS: the channels over Subscriptions' videos. */
private val SMALL_DISC = 92.dp

/**
 * The top of a tab: its name, and the search. The title of the card in focus is already written
 * under the card itself, so it isn't repeated large up here: the rows start high and three of
 * them fit on the screen at once.
 */
private val HEADER_H = 70.dp

/** Neon Tokyo OS: the account Google signed out, while no one is signed in since and no guest has the TV. */
@Composable
private fun lostAccount(): com.lumera.app.youtube.YtAccount? {
    if (!com.lumera.app.os.NeonOs.active) return null
    val account by com.lumera.app.youtube.YtEngine.account.collectAsState()
    val guest by com.lumera.app.youtube.YtGuest.on.collectAsState()
    val lost by com.lumera.app.youtube.YtEngine.lost.collectAsState()
    return lost?.takeIf { account == null && !guest }
}

@Composable
private fun Header(title: String, onSearch: () -> Unit, onParty: (() -> Unit)? = null, onNowPlaying: (() -> Unit)? = null, note: String? = null, onGoOn: ((YtVideo) -> Unit)? = null, onSignIn: (() -> Unit)? = null,
    /** Neon Tokyo OS, on Home: how long one has, each press the next ([com.lumera.app.youtube.YtWhen.Time]) */
    time: com.lumera.app.youtube.YtWhen.Time? = null, onTime: () -> Unit = {},
    /** Neon Tokyo OS: the page under it says itself that the account is signed out, with its own Sign in: once is enough (whole-OS critic round 63) */
    ownSignIn: Boolean = false,
    /** Neon Tokyo OS: what one keeps by the door gone in to */
    onDoor: ((YtVideo) -> Unit)? = null,
    /** Neon Tokyo OS: the page opens on a picture, and its name isn't said over it */
    bare: Boolean = false, timeSpot: FocusRequester? = null, onTimeHeld: (Boolean) -> Unit = {}
) {
    // (a guest has the TV: said beside every tab's name)
    val guest by com.lumera.app.youtube.YtGuest.on.collectAsState()
    // (and an account Google signed out, with the way back in at the top of every tab: it was said
    // under a short Library only, and Home looked like a stranger's with no word why; critics, round 47)
    val lost = lostAccount()?.takeUnless { ownSignIn }
    val said = note ?: if (guest) "Guest \u00B7 forgotten when you leave" else if (lost != null) "${lost.name.ifBlank { "Your account" }.take(32)} is signed out" else null
    // (what needs a network stands back while there is none, as the cards do: critics, round 46)
    val away = com.lumera.app.os.NeonOs.active && com.lumera.app.youtube.YtPlayback.offline.collectAsState().value
    Row(
        // (Neon Tokyo OS: the search ends on the OS's right keyline, 55 dp in, as Home's buttons
        // do; round 38 found it at 1226 px, past every other right edge)
        Modifier.fillMaxWidth().height(HEADER_H).padding(start = Yt.Gutter, top = 20.dp, end = if (com.lumera.app.os.NeonOs.active) 55.dp else 40.dp),
        verticalAlignment = Alignment.Top
    ) {
        if (time != null) Row(Modifier.weight(1f), verticalAlignment = Alignment.Top) {
            if (!bare) Text(title, style = YtType.headline(22.sp), maxLines = 1, modifier = Modifier.padding(top = 6.dp, end = 18.dp))
            TimePill(time, (if (timeSpot != null) Modifier.focusRequester(timeSpot) else Modifier).onFocusChanged { onTimeHeld(it.isFocused) }, onTime)
            if (said != null) Text(said, style = Yt.body(14.sp, Yt.Muted), maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.padding(start = 18.dp, end = 16.dp, top = 14.dp).weight(1f, fill = false))
        }
        else if (bare) Box(Modifier.weight(1f)) { if (said != null) Text(said, style = Yt.body(14.sp, Yt.Muted), maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.padding(top = 14.dp, end = 16.dp)) }
        else if (said == null) Text(title, style = YtType.headline(22.sp), maxLines = 1, modifier = Modifier.weight(1f).padding(top = 6.dp))
        // (Neon Tokyo OS: the last visit's rows, shown while no fresh ones come, say so and from when,
        // on the name's own line)
        else Row(Modifier.weight(1f).padding(top = 6.dp, end = 16.dp)) {
            Text(title, style = YtType.headline(22.sp), maxLines = 1, modifier = Modifier.alignByBaseline())
            Text(said, style = Yt.body(14.sp, Yt.Muted), maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.padding(start = 16.dp).weight(1f, fill = false).alignByBaseline())
        }
        // (Neon Tokyo OS: three things one goes back to, wherever one is: [com.lumera.app.youtube.YtMine])
        if (onDoor != null && com.lumera.app.os.NeonOs.active) {
            val kept = com.lumera.app.youtube.YtMine.news.collectAsState().value.let { n -> remember(n) { com.lumera.app.youtube.YtMine.door() } }
            // (the last of them ends on the page's right edge, as the card under it does, where nothing follows; critic round 76)
            val follows = onParty != null || (onNowPlaying != null && com.lumera.app.youtube.YtPlayback.state.collectAsState().value.let { it.music && it.video != null })
            kept.forEachIndexed { i, v -> androidx.compose.runtime.key(v.id) { DoorDisc(v, last = i == kept.lastIndex && !follows) { onDoor(v) } }; if (i < kept.lastIndex || follows) Spacer(Modifier.width(10.dp)) }
            if (kept.isNotEmpty() && follows) Spacer(Modifier.width(4.dp))
        }
        // Music on (a song, or a video put to Lyssna): one press up from the rows takes you back to it
        val now by com.lumera.app.youtube.YtPlayback.state.collectAsState()
        if (onNowPlaying != null && now.music && now.video != null) {
            if (com.lumera.app.os.NeonOs.active) PlayingCover(now, onNowPlaying)
            else HeaderPill(Icons.Rounded.GraphicEq, osEn("Spelas nu", "Now playing"), onClick = onNowPlaying)
            Spacer(Modifier.width(12.dp))
        }
        // (Neon Tokyo OS: the music a video took over from, one press away for the rest of the
        // evening; on the music tab its card says it)
        else if (onGoOn != null && onParty == null) {
            val back by com.lumera.app.youtube.YtSession.offer.collectAsState()
            back?.takeIf { com.lumera.app.youtube.YtSession.fresh() }?.let { card ->
                HeaderPill(Icons.Rounded.GraphicEq, "Back to your music") { onGoOn(card) }
                Spacer(Modifier.width(12.dp))
            }
        }
        if (lost != null && onSignIn != null) {
            Box(Modifier.awayDim(away)) { HeaderPill(Icons.Rounded.AccountCircle, "Sign in again", onClick = onSignIn) }
            Spacer(Modifier.width(12.dp))
        }
        if (onParty != null) {
            Box(Modifier.awayDim(away)) { HeaderPill(Icons.Rounded.Celebration, osEn("Lyssna tillsammans", "Listen together"), folds = com.lumera.app.os.NeonOs.active, onClick = onParty) }
            if (!com.lumera.app.os.NeonOs.active) Spacer(Modifier.width(12.dp))
        }
        // (Neon Tokyo OS: the menu at the left has the search, and from the music it is YouTube Music's: the
        // same door stood twice on every tab; whole-OS critic round 62)
        if (!com.lumera.app.os.NeonOs.active) SearchPill(onSearch, music = onParty != null)
    }
}

/** Neon Tokyo OS: a row on its way through the page: its key, what it is called and the rows' order as it stands now. */
/**
 * Neon Tokyo OS: a row's name, and beside it, the one time three evenings have gone by with no one
 * going along the row, what can be done about it: all of it began with OK held down, and nothing said
 * so (looks critic round 77). It stands until the focus leaves, and never comes back for that row.
 */
@Composable
private fun RowName(title: String, name: String, at: () -> Boolean) {
    val here by remember { androidx.compose.runtime.derivedStateOf { at() } }
    var told by remember(name) { mutableStateOf(false) }
    LaunchedEffect(here, name) {
        if (!here) { told = false; return@LaunchedEffect }
        if (!com.lumera.app.youtube.YtPassed.rowAsks(name)) return@LaunchedEffect
        delay(500)
        told = true
        com.lumera.app.youtube.YtPassed.rowTold(name)
    }
    Row(Modifier.padding(start = LocalYtGutter.current, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        if (title.isNotBlank()) Text(title, style = YtType.rowTitle(16.sp).copy(color = Yt.Text), maxLines = 1)
        AnimatedVisibility(told, enter = fadeIn(tween(200)), exit = fadeOut(tween(160))) {
            Text("Not for you? Hold OK to move it or leave it out", style = Yt.body(13.sp, Yt.Muted), maxLines = 1, modifier = Modifier.padding(start = 16.dp))
        }
    }
}

internal class RowCarry(val key: String, val name: String, val order: List<String>, /** the last step, so a held arrow goes at a pace one can stop at */ val at: Long = 0L) {
    fun step(by: Int): RowCarry? {
        val i = order.indexOf(key)
        val to = i + by
        if (i < 0 || to !in order.indices) return null
        return RowCarry(key, name, order.toMutableList().apply { add(to, removeAt(i)) }, android.os.SystemClock.uptimeMillis())
    }
}
private class RowLeft(val key: String, val name: String, val title: String, /** how high the row stood, px */ val tall: Int = 0)

/** The keys while a row is carried ([now]): all of them are its own until it is put down. */
private fun rowCarryKeys(e: androidx.compose.ui.input.key.KeyEvent, now: RowCarry?, onStep: (RowCarry) -> Unit, onDown: (RowCarry) -> Unit): Boolean {
    val ok = e.key == androidx.compose.ui.input.key.Key.DirectionCenter || e.key == androidx.compose.ui.input.key.Key.Enter || e.key == androidx.compose.ui.input.key.Key.NumPadEnter
    val down = e.type == androidx.compose.ui.input.key.KeyEventType.KeyDown
    if (now == null) {
        // (the OK that put it down ends here too: its lift is no press of the card)
        if (ok && !down && okSwallowed) { okSwallowed = false; return true }
        return false
    }
    val by = when (e.key) { androidx.compose.ui.input.key.Key.DirectionUp -> -1; androidx.compose.ui.input.key.Key.DirectionDown -> 1; else -> 0 }
    return when {
        by != 0 -> { if (down && (e.nativeKeyEvent.repeatCount == 0 || android.os.SystemClock.uptimeMillis() - now.at > 190L)) now.step(by)?.let(onStep); true }
        ok -> { if (down && e.nativeKeyEvent.repeatCount == 0) { okSwallowed = true; onDown(now) }; true }
        e.key == androidx.compose.ui.input.key.Key.DirectionLeft || e.key == androidx.compose.ui.input.key.Key.DirectionRight -> true
        else -> false
    }
}
private var okSwallowed = false

/** A card of one's own row being carried along it, with the order it was taken up from. */
internal class CardCarry(val id: String, val was: List<String>, val at: Long = 0L)

/** The keys while a card of one's own row is carried: Left and Right move it, OK puts it down. */
private fun cardCarryKeys(e: androidx.compose.ui.input.key.KeyEvent, now: CardCarry?, shown: List<String>, set: (CardCarry?) -> Unit): Boolean {
    if (now == null) return false
    // (gone from the row meanwhile, taken out from a phone: the arrows are the page's again)
    if (now.id !in shown) { set(null); return false }
    val mine = com.lumera.app.youtube.YtMine
    val down = e.type == androidx.compose.ui.input.key.KeyEventType.KeyDown
    val first = down && e.nativeKeyEvent.repeatCount == 0
    val by = when (e.key) { androidx.compose.ui.input.key.Key.DirectionLeft -> -1; androidx.compose.ui.input.key.Key.DirectionRight -> 1; else -> 0 }
    return when {
        by != 0 -> {
            val t = android.os.SystemClock.uptimeMillis()
            if (down && (first || t - now.at > 190L)) mine.stepped(mine.rowIds(), now.id, by, shown)?.let { mine.rowOrder(it, down = false); set(CardCarry(now.id, now.was, t)) }
            true
        }
        e.key == androidx.compose.ui.input.key.Key.DirectionCenter || e.key == androidx.compose.ui.input.key.Key.Enter || e.key == androidx.compose.ui.input.key.Key.NumPadEnter -> {
            if (first) { okSwallowed = true; mine.rowOrder(mine.rowIds(), down = true); set(null) }
            true
        }
        e.key == androidx.compose.ui.input.key.Key.DirectionUp || e.key == androidx.compose.ui.input.key.Key.DirectionDown -> true
        else -> false
    }
}

/** The name of the row of one's own, as one calls it, with what fills it while it is short and what the keys do while a card is carried. */
@Composable
private fun OwnRowName(cards: Int, carrying: Boolean) {
    val news = com.lumera.app.youtube.YtMine.news.collectAsState().value
    val name = remember(news) { com.lumera.app.youtube.YtMine.rowName() }
    val tint = remember(news) { com.lumera.app.youtube.YtMine.tint(com.lumera.app.youtube.YtMine.ROW_ID)?.let { Color(it) } }
    Row(Modifier.padding(start = LocalYtGutter.current, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        // (its colour, a short upright line before the name; critic round 79)
        if (tint != null) Box(Modifier.padding(end = 9.dp).size(3.dp, 15.dp).background(tint, RoundedCornerShape(1.5.dp)))
        Text(name, style = YtType.rowTitle(16.sp).copy(color = Yt.Text), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
        val says = if (carrying) "Left and Right move it. OK puts it here, Back undoes" else if (cards < 2 && name == com.lumera.app.youtube.YtMine.ROW) "Hold OK on anything to put it here" else null
        if (says != null) Text(says, style = Yt.body(13.sp, Yt.Muted), maxLines = 1, modifier = Modifier.padding(start = 16.dp, end = 55.dp))
    }
}

/** A card of one's own row where one likes them large. */
private val LARGE_CARD = 264.dp

/** The name of the row that is carried, and what the keys do with it. */
@Composable
private fun CarriedName(title: String) {
    Row(Modifier.padding(start = LocalYtGutter.current, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Rounded.SwapVert, null, tint = Color.White, modifier = Modifier.size(18.dp))
        Text(title, style = YtType.rowTitle(16.sp).copy(color = Color.White), maxLines = 1, modifier = Modifier.padding(start = 6.dp))
        Text("Up and Down move it. OK puts it here, Back undoes", style = Yt.body(13.sp, Yt.Muted), maxLines = 1, modifier = Modifier.padding(start = 16.dp))
    }
}

/** What stands a few seconds in the place of a row just left out: its name and the way back, then the rows close over it. */
@Composable
private fun RowLeftLine(title: String, tall: Int, onGone: (hadFocus: Boolean) -> Unit, onFocused: () -> Unit, onUndo: () -> Unit) {
    val ask = remember { FocusRequester() }
    var held by remember { mutableStateOf(false) }
    val heldNow by androidx.compose.runtime.rememberUpdatedState(held)
    val gone by androidx.compose.runtime.rememberUpdatedState(onGone)
    LaunchedEffect(Unit) {
        com.lumera.app.os.OsFocus.whenThere(ask)
        val began = android.os.SystemClock.uptimeMillis()
        // (gone when one goes on from it, or after six seconds)
        while (android.os.SystemClock.uptimeMillis() - began < 6_000L) { delay(120); if (!heldNow && android.os.SystemClock.uptimeMillis() - began > 700L) break }
        gone(heldNow)
    }
    // (the row's own height first, then the rows under it close over it: they stood 180 dp higher in one
    // frame; motion critic round 76)
    val fold = remember { androidx.compose.animation.core.Animatable(if (tall > 0 && !com.lumera.app.os.OsAccess.still) 1f else 0f) }
    LaunchedEffect(Unit) { fold.animateTo(0f, tween(200, easing = androidx.compose.animation.core.CubicBezierEasing(0.2f, 0f, 0f, 1f))) }
    Row(Modifier.layout { m, c ->
        val p = m.measure(c)
        layout(p.width, p.height + ((tall - p.height).coerceAtLeast(0) * fold.value).toInt()) { p.place(0, 0) }
    }.fillMaxWidth().osArrive().padding(start = LocalYtGutter.current, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("\u201C$title\u201D is left out", style = Yt.body(15.sp, Yt.Muted), maxLines = 1, modifier = Modifier.padding(bottom = 18.dp))
        TextChip("Undo", modifier = Modifier.padding(start = 16.dp).focusRequester(ask).onFocusChanged { held = it.isFocused; if (it.isFocused) onFocused() }) { onUndo() }
    }
}

/** The rows one left out of the page ([away]: their names as kept and as said), at its end: OK on one brings it back where it was. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun LeftOutRows(away: Map<String, String>, onFocused: () -> Unit, onBack: (String, String) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(start = LocalYtGutter.current, end = 55.dp, top = 18.dp).onFocusChanged { if (it.hasFocus) onFocused() }) {
        Text("Rows left out. OK brings one back", style = Yt.body(14.sp, Yt.Muted), maxLines = 1)
        androidx.compose.foundation.layout.FlowRow(Modifier.padding(top = 10.dp).focusGroup(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            val names = away.keys.toList()
            val spots = remember { HashMap<String, FocusRequester>() }
            away.forEach { (name, title) -> androidx.compose.runtime.key(name) { TextChip(title.take(40), modifier = Modifier.focusRequester(spots.getOrPut(name) { FocusRequester() })) {
                val at = names.indexOf(name)
                (names.getOrNull(at + 1) ?: names.getOrNull(at - 1))?.let { n -> runCatching { spots.getValue(n).requestFocus() } }
                onBack(name, title)
            } } }
        }
    }
}

/**
 * One of the three things by the door: its picture in a disc; in focus its name opens beside it, and
 * what going in there now is about ("S1 E12", "Go on, song 7 of 12").
 */
@Composable
private fun DoorDisc(v: YtVideo, last: Boolean = false, onClick: () -> Unit) {
    // (a record or a list is square, as its sleeve is: round it read as someone's account; critic round 76)
    val round = v.kind == YtVideo.Kind.Channel
    var focused by remember { mutableStateOf(false) }
    val lit by animateFloatAsState(if (focused) 1f else 0f, tween(if (focused) 90 else 120), label = "doorLit")
    val tint = com.lumera.app.youtube.YtMine.news.collectAsState().value.let { n -> remember(v.id, n) { com.lumera.app.youtube.YtMine.tintOf(v)?.let { Color(it) } } }
    val self = remember { FocusRequester() }
    val sink = LocalFocusSink.current
    // (one just put there grows into its place)
    val came = remember { androidx.compose.animation.core.Animatable(if (com.lumera.app.os.OsAccess.still) 1f else 0f) }
    LaunchedEffect(Unit) { came.animateTo(1f, tween(260, easing = androidx.compose.animation.core.FastOutSlowInEasing)) }
    val away = com.lumera.app.youtube.YtPlayback.offline.collectAsState().value && !v.id.startsWith(com.lumera.app.youtube.YtLocalLists.CARD)
    Row(
        Modifier.padding(top = 4.dp)
            .graphicsLayer { val sc = (0.6f + 0.4f * came.value) * (1f + 0.06f * lit); scaleX = sc; scaleY = sc; alpha = came.value * (if (away) 0.5f else 1f) }
            .focusRequester(self)
            .onFocusChanged { focused = it.isFocused; if (it.isFocused) sink(self) }
            .holdForMenu { YtCardMenu.ask(v) }
            .ytFocusSpot(focused)
            .clickable(remember { MutableInteractionSource() }, indication = null, onClickLabel = v.title, onClick = onClick)
            .drawBehind {
                val r = androidx.compose.ui.geometry.CornerRadius(if (round) size.height / 2f else 10.dp.toPx())
                // (a plate of its own under it, as the head's other buttons have: bare over Home's picture it
                // looked like a stray thumbnail; whole-OS critic round 68)
                if (lit < 0.99f) {
                    drawRoundRect(Color(0xFF0B1322), cornerRadius = r, alpha = 0.72f * (1f - lit))
                    // (a face's disc; a sleeve stands as it is, a ring round it read as the focus; looks critic round 80)
                    if (tint == null && round) drawRoundRect(Color.White, androidx.compose.ui.geometry.Offset(0.5.dp.toPx(), 0.5.dp.toPx()), androidx.compose.ui.geometry.Size(size.width - 1.dp.toPx(), size.height - 1.dp.toPx()), r, androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()), alpha = 0.3f * (1f - lit))
                }
                // (the colour one gave it, round its picture; critic round 77)
                if (tint != null && lit < 0.99f) drawRoundRect(
                    tint, androidx.compose.ui.geometry.Offset(1.25.dp.toPx(), 1.25.dp.toPx()), androidx.compose.ui.geometry.Size(37.5.dp.toPx(), 37.5.dp.toPx()),
                    if (round) androidx.compose.ui.geometry.CornerRadius(19.dp.toPx()) else androidx.compose.ui.geometry.CornerRadius(8.75.dp.toPx()), androidx.compose.ui.graphics.drawscope.Stroke(1.5.dp.toPx()), alpha = 1f - lit
                )
                if (lit > 0.01f) {
                    drawRoundRect(Yt.Glow, cornerRadius = r, alpha = 0.24f * lit, style = androidx.compose.ui.graphics.drawscope.Stroke(6.dp.toPx()))
                    drawRoundRect(Yt.GlowCore, cornerRadius = r, alpha = lit)
                }
            },
        verticalAlignment = Alignment.CenterVertically
    ) {
        val called = com.lumera.app.youtube.YtLists.nameOf(v)
        Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
            Box(Modifier.size(32.dp).clip(if (round) CircleShape else RoundedCornerShape(7.dp)).background(remember(v.id) { androidx.compose.ui.graphics.lerp(com.lumera.app.launcher.HomeCatalog.monogramColor(v.channel.ifBlank { v.title }.ifBlank { "?" }), Yt.Night, 0.35f) }), contentAlignment = Alignment.Center) {
                // (its first letter until the picture is there, or for good where there is none)
                Text(called.trim().take(1).uppercase(), style = Yt.body(15.sp, Color.White.copy(alpha = 0.9f), FontWeight.SemiBold))
                AsyncImage(v.thumb, called, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize().graphicsLayer { val z = barsZoom(v.thumb); scaleX = z; scaleY = z })
            }
        }
        AnimatedVisibility(
            focused,
            enter = fadeIn(tween(160, 60)) + androidx.compose.animation.expandHorizontally(tween(220), expandFrom = Alignment.Start),
            exit = fadeOut(tween(90)) + androidx.compose.animation.shrinkHorizontally(tween(200), shrinkTowards = Alignment.Start)
        ) {
            val says = remember(focused) { com.lumera.app.youtube.YtMine.doorSays(v) }
            Column(Modifier.padding(start = 8.dp, end = 18.dp).widthIn(max = 220.dp)) {
                Text(called, style = Yt.body(13.sp, Yt.Night, FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (says.isNotEmpty()) Text(says, style = Yt.body(11.sp, Yt.Night.copy(alpha = 0.72f)), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** Neon Tokyo OS: stood back while what it does needs a network that is away. */
private fun Modifier.awayDim(away: Boolean): Modifier = if (!com.lumera.app.os.NeonOs.active) this else this.composed {
    val a by animateFloatAsState(if (away) 0.5f else 1f, androidx.compose.animation.core.tween(260), label = "awayDim")
    Modifier.graphicsLayer { alpha = a; compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.ModulateAlpha }
}

/**
 * Neon Tokyo OS: how long one has, beside Home's name: each press takes the next ([YtWhen.Time]), and
 * Home shows what fits. Lit while a time is chosen, so a short page says why.
 */
@Composable
private fun TimePill(time: com.lumera.app.youtube.YtWhen.Time, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val chosen = time != com.lumera.app.youtube.YtWhen.Time.Any
    var focused by remember { mutableStateOf(false) }
    val lit by animateFloatAsState(if (focused) 1f else 0f, pillPace(focused), label = "timeLit")
    val on by animateFloatAsState(if (chosen) 1f else 0f, tween(220), label = "timeOn")
    Row(
        modifier
            .padding(top = 4.dp)
            .graphicsLayer { val sc = 1f + 0.06f * lit; scaleX = sc; scaleY = sc }
            .onFocusChanged { focused = it.isFocused }
            .clickable(remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, indication = null, onClick = onClick)
            .drawBehind {
                val r = androidx.compose.ui.geometry.CornerRadius(size.height / 2f)
                if (lit > 0.01f) drawRoundRect(Yt.Glow, cornerRadius = r, alpha = 0.24f * lit, style = androidx.compose.ui.graphics.drawscope.Stroke(6.dp.toPx()))
                drawRoundRect(androidx.compose.ui.graphics.lerp(androidx.compose.ui.graphics.lerp(Color(0x14FFFFFF), Yt.Glow.copy(alpha = 0.34f), on), Yt.GlowCore, lit), cornerRadius = r)
            }
            .animateContentSize(tween(200))
            .padding(horizontal = 14.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val ink = androidx.compose.ui.graphics.lerp(if (chosen) Color.White else Yt.Muted, Yt.Night, lit)
        // (what is on air by its red dot, as everywhere, not by a clock: looks critic round 66, m-174)
        if (time == com.lumera.app.youtube.YtWhen.Time.Live) Box(Modifier.size(17.dp), contentAlignment = Alignment.Center) { Box(Modifier.size(9.dp).clip(CircleShape).background(Yt.Red)) }
        else Icon(Icons.Rounded.Schedule, null, tint = ink, modifier = Modifier.size(17.dp))
        Text(time.word, style = Yt.body(13.5.sp, ink, FontWeight.Medium), maxLines = 1, softWrap = false, modifier = Modifier.padding(start = 8.dp))
    }
}

/** The head's pills change over at once in the OS, the white gone before the next has it: two stood white under a held arrow (looks critic round 75). */
private fun pillPace(on: Boolean): androidx.compose.animation.core.AnimationSpec<Float> = if (com.lumera.app.os.NeonOs.active) tween(if (on) 70 else 50) else Yt.focusSpring

/** A pill beside the search, lit the same way (the music tab's "listen together"). */
@Composable
private fun HeaderPill(icon: ImageVector, label: String, /** its mark alone until the focus comes */ folds: Boolean = false, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val lit by animateFloatAsState(if (focused) 1f else 0f, pillPace(focused), label = "pillLit")
    Row(
        Modifier
            .padding(top = 4.dp)
            .graphicsLayer { val sc = 1f + 0.06f * lit; scaleX = sc; scaleY = sc }
            .onFocusChanged { focused = it.isFocused }
            .clickable(remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, indication = null, onClick = onClick)
            .drawBehind {
                val r = androidx.compose.ui.geometry.CornerRadius(size.height / 2f)
                if (lit > 0.01f) drawRoundRect(Yt.Glow, cornerRadius = r, alpha = 0.24f * lit, style = androidx.compose.ui.graphics.drawscope.Stroke(6.dp.toPx()))
                drawRoundRect(androidx.compose.ui.graphics.lerp(Color(0x1FFFFFFF), Yt.GlowCore, lit), cornerRadius = r)
                drawRoundRect(Yt.Glow.copy(alpha = 0.30f * (1f - lit)), cornerRadius = r, style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()))
            }
            .then(if (folds) Modifier.animateContentSize(tween(200)) else Modifier)
            .padding(horizontal = if (folds && !focused) 12.dp else 18.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val ink = androidx.compose.ui.graphics.lerp(Color.White, Yt.Night, lit)
        Icon(icon, null, tint = androidx.compose.ui.graphics.lerp(Yt.Glow, Yt.Night, lit), modifier = Modifier.size(20.dp))
        if (!folds || focused) {
            Spacer(Modifier.width(10.dp))
            Text(label, style = Yt.body(14.sp, ink, FontWeight.Medium), maxLines = 1, softWrap = false)
        }
    }
}

/**
 * Neon Tokyo OS: the song that plays, as its own round sleeve in the head of every tab, how far it has
 * come as the ring round it; its name beside it in focus. The one mark for it on the page: a bar at
 * the foot, a sound wave up here and three bars in the menu all said the same (looks critic round 66).
 */
@Composable
private fun PlayingCover(now: com.lumera.app.youtube.YtNowPlaying, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val lit by animateFloatAsState(if (focused) 1f else 0f, pillPace(focused), label = "coverLit")
    val player = com.lumera.app.youtube.YtPlayback.playerOrNull
    // (once a second, and only while the tabs are what one looks at)
    val inFront = LocalTabsShown.current
    var done by remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
    var playing by remember { mutableStateOf(com.lumera.app.youtube.YtPlayback.isPlaying()) }
    LaunchedEffect(player, inFront, now.video?.id) {
        while (inFront && isActive) {
            val long = player?.duration ?: 0L
            done = if (player != null && long > 0L) (player.currentPosition.toFloat() / long).coerceIn(0f, 1f) else 0f
            playing = com.lumera.app.youtube.YtPlayback.isPlaying()
            com.lumera.app.youtube.delayInFront(1_000)
        }
    }
    // (the first few times, what holding the remote's Play/Pause does rolls out of the disc for a moment: a bar
    // of its own at the page's foot was a third mark for one song; looks critic round 75)
    var tip by remember { mutableStateOf(false) }
    val tipContext = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(now.music, inFront) {
        tip = false
        val settings = com.lumera.app.youtube.YtSettings.get(tipContext)
        if (!now.music || !inFront || settings.playHoldKnown || settings.playHoldHints >= 3) return@LaunchedEffect
        delay(2_500)
        settings.playHoldHints++
        tip = true
        delay(5_000)
        tip = false
    }
    val told by animateFloatAsState(if (tip && !focused) 1f else 0f, tween(200), label = "tipPlate")
    Row(
        Modifier
            .padding(top = 4.dp)
            .graphicsLayer { val sc = 1f + 0.06f * lit; scaleX = sc; scaleY = sc }
            .onFocusChanged { focused = it.isFocused }
            .clickable(remember { MutableInteractionSource() }, indication = null, onClickLabel = "Now playing", onClick = onClick)
            .drawBehind {
                val r = androidx.compose.ui.geometry.CornerRadius(size.height / 2f)
                if (told > 0.01f) drawRoundRect(Color(0x29FFFFFF), cornerRadius = r, alpha = told)
                if (lit > 0.01f) {
                    drawRoundRect(Yt.Glow, cornerRadius = r, alpha = 0.24f * lit, style = androidx.compose.ui.graphics.drawscope.Stroke(6.dp.toPx()))
                    drawRoundRect(Yt.GlowCore, cornerRadius = r, alpha = lit)
                }
            },
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier.size(40.dp).drawWithContent {
                drawContent()
                val w = 2.dp.toPx()
                val at = androidx.compose.ui.geometry.Offset(w / 2f, w / 2f)
                val box = androidx.compose.ui.geometry.Size(size.width - w, size.height - w)
                val line = androidx.compose.ui.graphics.drawscope.Stroke(w, cap = androidx.compose.ui.graphics.StrokeCap.Round)
                drawArc(androidx.compose.ui.graphics.lerp(Color(0x33FFFFFF), Color(0x33000000), lit), 0f, 360f, false, at, box, style = line)
                if (done > 0f) drawArc(Yt.Red, -90f, 360f * done, false, at, box, style = line)
            },
            contentAlignment = Alignment.Center
        ) {
            AsyncImage(
                now.video?.let { com.lumera.app.youtube.CoverArt.known(it) } ?: "https://i.ytimg.com/vi/${now.video?.id}/mqdefault.jpg", "Now playing",
                contentScale = ContentScale.Crop, modifier = Modifier.size(32.dp).clip(androidx.compose.foundation.shape.CircleShape)
            )
            if (!playing) Box(Modifier.size(32.dp).clip(androidx.compose.foundation.shape.CircleShape).background(Color.Black.copy(alpha = 0.5f)), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.Pause, null, tint = Color.White, modifier = Modifier.size(16.dp))
            }
        }
        androidx.compose.animation.AnimatedVisibility(
            tip && !focused,
            enter = fadeIn(tween(160, 60)) + androidx.compose.animation.expandHorizontally(tween(200), expandFrom = Alignment.Start),
            exit = fadeOut(tween(90)) + androidx.compose.animation.shrinkHorizontally(tween(200), shrinkTowards = Alignment.Start)
        ) { Text("Hold Play/Pause to open", style = Yt.body(13.sp, Yt.Text, FontWeight.Medium), maxLines = 1, softWrap = false, modifier = Modifier.padding(start = 8.dp, end = 18.dp)) }
        androidx.compose.animation.AnimatedVisibility(
            focused,
            enter = fadeIn(tween(160, 60)) + androidx.compose.animation.expandHorizontally(tween(220), expandFrom = Alignment.Start),
            exit = fadeOut(tween(90)) + androidx.compose.animation.shrinkHorizontally(tween(200), shrinkTowards = Alignment.Start)
        ) {
            Column(Modifier.padding(start = 8.dp, end = 18.dp).widthIn(max = 220.dp)) {
                Text(now.title.ifBlank { "Now playing" }, style = Yt.body(13.sp, Yt.Night, FontWeight.SemiBold), maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                if (now.channel.isNotBlank()) Text(now.channel, style = Yt.body(11.sp, Yt.Night.copy(alpha = 0.72f)), maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            }
        }
    }
}

/** The search, always at the top right: Up from the first row lands on it. */
@Composable
private fun SearchPill(onClick: () -> Unit, music: Boolean = false) {
    var focused by remember { mutableStateOf(false) }
    val lit by animateFloatAsState(if (focused) 1f else 0f, pillPace(focused), label = "searchLit")
    Row(
        Modifier
            .padding(top = 4.dp)
            .graphicsLayer { val sc = 1f + 0.06f * lit; scaleX = sc; scaleY = sc }
            .onFocusChanged { focused = it.isFocused }
            .clickable(remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, indication = null, onClick = onClick)
            .drawBehind {
                val r = androidx.compose.ui.geometry.CornerRadius(size.height / 2f)
                if (lit > 0.01f) drawRoundRect(Yt.Glow, cornerRadius = r, alpha = 0.24f * lit, style = androidx.compose.ui.graphics.drawscope.Stroke(6.dp.toPx()))
                drawRoundRect(androidx.compose.ui.graphics.lerp(Color(0x1FFFFFFF), Yt.GlowCore, lit), cornerRadius = r)
                drawRoundRect(Yt.Glow.copy(alpha = 0.30f * (1f - lit)), cornerRadius = r, style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()))
            }
            .padding(horizontal = 18.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val ink = androidx.compose.ui.graphics.lerp(Color.White, Yt.Night, lit)
        Icon(Icons.Rounded.Search, null, tint = ink, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        // (Neon Tokyo OS: on the music tab the search is YouTube Music's first, and says so)
        Text(if (music && com.lumera.app.os.NeonOs.active) "Search YouTube Music" else osEn("Sök på YouTube", "Search YouTube"), style = Yt.body(14.sp, ink, FontWeight.Medium))
    }
}

/** A grid of one group: a playlist, history, a channel's videos. */
/** The eyebrow of a Library row's own page (its See all). */
private const val LIBRARY_PAGE = "LIBRARY"

/** Neon Tokyo OS: the pages of an artist's records, square as their shelves are. */
private val SLEEVES = Regex("^(albums?|singles?|eps?)\\b", RegexOption.IGNORE_CASE)

/** Neon Tokyo OS: a list on its way: its cards as breathing shapes where they will stand. */
@Composable
private fun WaitingGrid(gutter: androidx.compose.ui.unit.Dp, sleeves: Boolean) {
    val breath = loadingBreath()
    Column(Modifier.fillMaxSize().padding(start = gutter, end = gutter, top = 12.dp), verticalArrangement = Arrangement.spacedBy(26.dp)) {
        repeat(3) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(22.dp)) {
                repeat(if (sleeves) 5 else 4) { c ->
                    Box(Modifier.weight(1f).aspectRatio(if (sleeves) 0.78f else 1.28f).drawBehind { ghostCard(breath.value, c, sleeves) })
                }
            }
        }
    }
}

/** A card of a grid on its way: its picture and its two lines, the [c]th of its line. */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.ghostCard(breath: Float, c: Int, sleeve: Boolean) {
    val a = 0.5f + 0.5f * breath
    val h = if (sleeve) size.width else size.width * 9f / 16f
    val line = androidx.compose.ui.geometry.CornerRadius(5.dp.toPx())
    drawRoundRect(Color.White, size = androidx.compose.ui.geometry.Size(size.width, h), cornerRadius = androidx.compose.ui.geometry.CornerRadius(Yt.CardCorner.toPx()), alpha = 0.09f * a)
    drawRoundRect(Color.White, androidx.compose.ui.geometry.Offset(0f, h + 11.dp.toPx()), androidx.compose.ui.geometry.Size(size.width * floatArrayOf(0.86f, 0.7f, 0.8f, 0.62f, 0.76f)[c % 5], 10.dp.toPx()), line, alpha = 0.1f * a)
    drawRoundRect(Color.White, androidx.compose.ui.geometry.Offset(0f, h + 28.dp.toPx()), androidx.compose.ui.geometry.Size(size.width * 0.44f, 8.dp.toPx()), line, alpha = 0.07f * a)
}

@Composable
fun YtGridScreen(
    model: YtModel, screen: YtScreen.Grid, open: OpenCard,
    /** Neon Tokyo OS: the whole list from its first, or mixed, however many pages it has. */
    onPlayList: (com.lumera.app.youtube.YtRow, Boolean) -> Unit = { _, _ -> },
    /** Neon Tokyo OS, signed in: the account's playlist of this id and name deleted, or let out of the library. */
    onDropList: (String, String, Boolean) -> Unit = { _, _, _ -> }
) {
    // (Neon Tokyo OS: on the line every page without the rail has, 55 dp: looks critic round 26 measured 54 px against 75, m-118)
    val gridGutter = if (com.lumera.app.os.NeonOs.active) YtPageGutter else Yt.Gutter
    // (Neon Tokyo OS: a list something was opened from stands as it stood, one opened again is there
    // at once: [YtPagesKept])
    val place = LocalYtPlace.current
    val kept = remember(screen) { if (com.lumera.app.os.NeonOs.active) screen.stood?.takeIf { place?.back == true } ?: screen.keep?.let { com.lumera.app.youtube.YtPagesKept.list(it) } else null }
    // (as it stood, less what has been turned down since: it was let go of only while the page was up)
    var row by remember(screen) {
        val stood = kept?.page as? YtRow
        val own = stood == null || screen.library || screen.grows != null || stood.list != null || stood.items.firstOrNull()?.kind == YtVideo.Kind.Channel || com.lumera.app.youtube.YtLocalLists.keyOfType(stood.type) != null
        mutableStateOf(if (own) stood else com.lumera.app.youtube.HomeRows.recommended(stood!!))
    }
    val readAt = remember(screen) { longArrayOf(kept?.at ?: 0L) }
    if (com.lumera.app.os.NeonOs.active) androidx.compose.runtime.DisposableEffect(screen) {
        onDispose {
            row?.takeIf { it.items.isNotEmpty() }?.let { r ->
                val now = com.lumera.app.youtube.YtPagesKept.Kept(readAt[0], r)
                screen.stood = now
                screen.keep?.let { com.lumera.app.youtube.YtPagesKept.keep(it, now) }
            }
        }
    }
    var loading by remember(screen) { mutableStateOf(row == null) }
    val shapes = com.lumera.app.os.rememberOsWait(loading && row == null)
    val scope = rememberCoroutineScope()
    val first = remember { FocusRequester() }
    // (Neon Tokyo OS: the corner video small on a playlist's page too: its grid runs under the
    // corner whatever has the focus, the head's Play all too; looks critic round 17 found it over
    // the last card's picture and name, m-90)
    if (com.lumera.app.os.NeonOs.active) {
        val me = remember { Any() }
        androidx.compose.runtime.DisposableEffect(Unit) { YtFocusSpot.holdSmall(me, true); onDispose { YtFocusSpot.holdSmall(me, false) } }
    }
    // (Neon Tokyo OS: a page that didn't come offers Try again, and loads by itself when the
    // network comes back, as the tabs do: function critic round 11 found it a dead end)
    var attempt by remember(screen) { mutableStateOf(0) }
    // (Neon Tokyo OS: a subject's page narrowed: the list before it stands dimmed until the other is there)
    var kind by remember(screen) { mutableStateOf(screen.kind) }
    var turning by remember(screen) { mutableStateOf(false) }
    var turned by remember(screen) { mutableStateOf(0) }
    if (com.lumera.app.os.NeonOs.active) LaunchedEffect(screen) {
        model.networkBack.collect { if (row == null && !loading) attempt++ }
    }
    LaunchedEffect(screen, attempt) {
        // (what the TV keeps itself is read again, at no cost: a card may have gone meanwhile)
        val own = row?.let { it.raw == null && (screen.library || screen.grows != null || com.lumera.app.youtube.YtLocalLists.keyOfType(it.type) != null) } == true
        if (attempt == 0 && kept != null && !own && com.lumera.app.youtube.YtPagesKept.fresh(kept, place?.back == true, list = true)) return@LaunchedEffect
        if (row == null) loading = true
        val asked = screen.kind
        val got = runCatching { (screen.kinds.getOrNull(asked)?.second ?: screen.load)() }.getOrNull()
        if (!isActive) return@LaunchedEffect
        // (another kind's list stands on the page already: this one came too late)
        if (screen.kind != asked) return@LaunchedEffect
        if (got != null || row == null) row = got
        if (got != null) readAt[0] = System.currentTimeMillis()
        loading = false
    }
    if (screen.kinds.isNotEmpty()) LaunchedEffect(screen, kind) {
        if (kind == screen.kind) { turning = false; return@LaunchedEffect }
        val to = kind
        turning = true
        // (passed by on the way to another: nothing asked for)
        delay(260)
        val got = runCatching { screen.kinds[to].second() }.getOrNull()
        if (!isActive) return@LaunchedEffect
        // (no answer is not an empty one: the list and its chip stay as they were)
        if (got == null) {
            android.util.Log.i("NeonYouTube", "${screen.title}, ${screen.kinds[to].first}: no answer")
            if (row != null) model.toast("YouTube didn\u2019t answer. Try \u201C${screen.kinds[to].first}\u201D again in a moment")
            turning = false
            loading = false
            kind = screen.kind
            return@LaunchedEffect
        }
        screen.kind = to
        loading = false
        row = got
        readAt[0] = System.currentTimeMillis()
        turning = false
        turned++
        android.util.Log.i("NeonYouTube", "${screen.title}, ${screen.kinds[to].first}: ${got.items.size}")
    }
    // (Neon Tokyo OS: one of the TV's own playlists: read again as it changes, and the page let go
    // once the list is deleted; function critic round 21 found a removed card still there and Play
    // all playing a deleted list)
    val listKey = row?.type?.let { com.lumera.app.youtube.YtLocalLists.keyOfType(it) }
    if (com.lumera.app.os.NeonOs.active && listKey != null) LaunchedEffect(screen, listKey) {
        com.lumera.app.youtube.YtLocalLists.changes.drop(1).collect {
            val now = runCatching { screen.load() }.getOrNull()
            if (now == null) { if (model.stack.value.lastOrNull() == screen) model.pop() } else row = now
        }
    }
    // (a Library row's own page: read again as what the TV keeps changes, and let go once the row
    // is empty: function critic round 23 found a card taken out of History still on its page)
    // (only a row of the TV's own: an account's row pages on, and function critic round 24 found
    // a signed-in History page put back to its first page every 30 s; marked on the page, not by
    // its eyebrow, which an artist named "Library" would share)
    if (com.lumera.app.os.NeonOs.active && screen.library) LaunchedEffect(screen) {
        kotlinx.coroutines.flow.merge(
            com.lumera.app.youtube.LocalResume.version.drop(1),
            com.lumera.app.youtube.MusicListens.changes.drop(1),
            com.lumera.app.youtube.YtLocalLists.changes.drop(1)
        ).collect {
            if (row?.raw != null) return@collect
            val now = runCatching { screen.load() }.getOrNull()
            if (now == null || now.items.isEmpty()) { if (model.stack.value.lastOrNull() == screen) model.pop() } else row = now
        }
    }
    // (a page still being read, Liked songs: opens with what is known and grows as more come, the
    // cards already there kept with the focus: function critic round 26 found it waited up to 15 s)
    val grows = screen.grows
    if (com.lumera.app.os.NeonOs.active && grows != null) LaunchedEffect(screen) {
        grows.drop(1).collect {
            if (row == null) return@collect
            val now = runCatching { screen.load() }.getOrNull() ?: return@collect
            if (now.items.size != row?.items?.size) row = now
        }
    }
    // (signed in, one of the account's lists, Watch later, a playlist, the likes, the history: what
    // is taken out of it goes from the page at once; critic of the signed-in evening, 25 Dec)
    val account by com.lumera.app.youtube.YtEngine.account.collectAsState()
    val accountList = row?.list?.takeIf { com.lumera.app.os.NeonOs.active && account != null }
    var ownList by remember(screen) { mutableStateOf(false) }
    var savedList by remember(screen) { mutableStateOf(false) }
    var called by remember(screen) { mutableStateOf<String?>(null) }
    if (accountList != null) {
        LaunchedEffect(screen, accountList) {
            if (com.lumera.app.youtube.YtLists.fixed(accountList)) return@LaunchedEffect
            // (whose list it is, asked for once when the Library hasn't been looked at yet)
            if (com.lumera.app.youtube.YtEngine.ownLists.isEmpty()) row?.items?.firstOrNull { it.playable }?.let { v -> runCatching { com.lumera.app.youtube.YtEngine.playlistsFor(v.id) } }
            ownList = accountList in com.lumera.app.youtube.YtEngine.ownLists
            // (unknown whose, neither is offered)
            savedList = com.lumera.app.youtube.YtEngine.ownLists.isNotEmpty() && accountList in com.lumera.app.youtube.YtEngine.savedLists
        }
        LaunchedEffect(screen, accountList) {
            com.lumera.app.youtube.YtEngine.changes.collect { c ->
                val r = row ?: return@collect
                val now = com.lumera.app.youtube.YtLists.after(r, c)
                if (now == null) { if (model.stack.value.lastOrNull() == screen) model.pop() } else if (now !== r) row = now
                if (c == com.lumera.app.youtube.YtChange.Lists) savedList = com.lumera.app.youtube.YtEngine.ownLists.isNotEmpty() && accountList in com.lumera.app.youtube.YtEngine.savedLists
            }
        }
    }
    // (a page of playlists' cards: one renamed or deleted, from its menu or its own page)
    if (com.lumera.app.os.NeonOs.active && account != null && accountList == null) LaunchedEffect(screen) {
        com.lumera.app.youtube.YtEngine.changes.collect { c ->
            if (c is com.lumera.app.youtube.YtChange.Renamed || c is com.lumera.app.youtube.YtChange.Dropped) row?.let { r -> com.lumera.app.youtube.YtLists.after(r, c)?.let { now -> if (now !== r) row = now } }
        }
    }
    // (every channel followed: one let go of from its menu here goes from the page)
    val channelPage = com.lumera.app.os.NeonOs.active && row?.type == com.lumera.app.youtube.YtLists.CHANNELS_TYPE
    if (channelPage) LaunchedEffect(screen, account == null) {
        val left: (YtRow) -> Unit = { now -> if (now.items.isEmpty()) { if (model.stack.value.lastOrNull() == screen) model.pop() } else if (now !== row) row = now }
        if (account == null) com.lumera.app.youtube.YtFollows.changes.drop(1).collect { model.allChannels()?.let(left) }
        else com.lumera.app.youtube.YtEngine.changes.collect { c -> row?.let { r -> com.lumera.app.youtube.YtLists.after(r, c)?.let(left) } }
    }
    val accountEmpty = accountList != null && row?.let { it.items.isEmpty() && !it.canGrow } == true
    val listEmpty = (listKey != null || accountEmpty) && row?.items?.isEmpty() == true
    var renaming by remember(screen) { mutableStateOf(false) }
    val renameChip = remember { FocusRequester() }
    val gridState = androidx.compose.foundation.lazy.grid.rememberLazyGridState()
    // (Neon Tokyo OS: the next page asked for by the page itself, near its end: asked by the last
    // cards, a card taken out meanwhile cut the ask short and the list never grew again)
    if (com.lumera.app.os.NeonOs.active) LaunchedEffect(screen) {
        androidx.compose.runtime.snapshotFlow {
            row?.takeIf { it.canGrow && (gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1) >= it.items.size - 28 }?.raw?.nextPageKey
        }.distinctUntilChanged().collectLatest { key ->
            if (key == null) return@collectLatest
            // (after the last wait it is the network coming back that asks again: it gave up for good; critic round 74)
            val waits = longArrayOf(5_000L, 10_000L, 30_000L, 60_000L)
            var turn = 0
            while (true) {
                val asked = row ?: return@collectLatest
                val more = kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) { runCatching { com.lumera.app.youtube.YtEngine.more(asked) }.getOrNull() }
                    ?.let { if (screen.kinds.isEmpty()) it else onSubject(it) }
                // (added to the list as it is by now)
                if (more != null) { row = row?.takeIf { it.raw?.nextPageKey == key }?.grownBy(more) ?: row; return@collectLatest }
                val wait = waits.getOrNull(turn++)
                if (wait == null) model.networkBack.first() else kotlinx.coroutines.withTimeoutOrNull(wait) { model.networkBack.first() }
            }
        }
    }
    // (Neon Tokyo OS: a playlist's Play all and Shuffle stand from the first frame, with the focus, and
    // one pressed is carried out as the list comes; critic round 72)
    val playsAll = com.lumera.app.os.NeonOs.active && screen.eyebrow == "PLAYLIST" && screen.kinds.isEmpty()
    var wish by remember(screen) { mutableStateOf(0) }
    val playChip = remember { FocusRequester() }
    if (playsAll) {
        LaunchedEffect(screen) { if (row == null && place?.back != true) { delay(60); if (runCatching { playChip.requestFocus() }.isSuccess) place?.settled = true } }
        LaunchedEffect(row != null, loading, wish) {
            val does = wish
            if (does == 0 || (row == null && loading)) return@LaunchedEffect
            wish = 0
            val r = row?.takeIf { l -> l.items.any { it.playable } } ?: return@LaunchedEffect
            onPlayList(r, does == 2)
        }
    }
    LaunchedEffect(row != null) { if (row != null) { if (wish != 0) place?.settled = true; place.settle(first, 60) { gridState.scrollToItem(0) } } }
    // (Neon Tokyo OS: a card taken out of the TV's own list hands the focus to the one that came
    // into its place, or to Delete playlist once none is left: function critic round 22 found the
    // focus lost with the last card)
    // (and a card moved up or down keeps the focus where it went)
    var focusedAt by remember(screen) { mutableStateOf(0) }
    var focusedId by remember(screen) { mutableStateOf<String?>(null) }
    var refocusAt by remember(screen) { mutableStateOf(-1) }
    var sizeWas by remember(screen) { mutableStateOf(-1) }
    val headHeld = remember(screen) { booleanArrayOf(false) }
    var headIn by remember(screen) { mutableStateOf(false) }
    val again = remember { FocusRequester() }
    // (turned down from its menu, here or from what was opened: not on this page either. What one keeps
    // oneself, a playlist, the likes, the history, stands as it is; critic, 26 Dec, round 3)
    if (com.lumera.app.os.NeonOs.active && !screen.library && screen.grows == null) LaunchedEffect(screen) {
        model.turnedDown.collect { out ->
            val r = row ?: return@collect
            if (r.list != null || channelPage || com.lumera.app.youtube.YtLocalLists.keyOfType(r.type) != null) return@collect
            val left = r.items.filterNot(out)
            if (left.size == r.items.size) return@collect
            // (the one in focus gone: to the one that came into its place)
            val held = focusedId?.let { id -> left.indexOfFirst { it.id == id } } ?: -1
            val to = if (held >= 0) held else focusedAt.coerceAtMost(left.lastIndex)
            row = r.copy(items = left)
            if (headHeld[0] || model.stack.value.lastOrNull() != screen) return@collect
            refocusAt = to
            delay(80)
            com.lumera.app.youtube.ui.YtCardMenu.shown.first { it == null }
            delay(60)
            if (headHeld[0] || model.stack.value.lastOrNull() != screen) return@collect
            runCatching { if (left.isEmpty()) first.requestFocus() else again.requestFocus() }
        }
    }
    // (another kind of the subject from its first; gone down among the old ones meanwhile, their card
    // left with them and the focus with it)
    LaunchedEffect(turned) {
        if (turned == 0) return@LaunchedEffect
        gridState.scrollToItem(0)
        if (headHeld[0] || model.stack.value.lastOrNull() != screen) return@LaunchedEffect
        delay(60)
        if (!headHeld[0]) runCatching { first.requestFocus() }
    }
    if (com.lumera.app.os.NeonOs.active && (listKey != null || screen.library || accountList != null || channelPage)) LaunchedEffect(row) {
        val items = row?.items ?: return@LaunchedEffect
        val n = items.size
        val was = sizeWas
        sizeWas = n
        if (was < 0) return@LaunchedEffect
        val movedTo = focusedId?.let { id -> items.indexOfFirst { it.id == id } } ?: -1
        when {
            n == was && movedTo >= 0 && movedTo != focusedAt -> refocusAt = movedTo
            // (one that went before it leaves the focus on the card it was on)
            n < was -> if (n > 0) refocusAt = if (movedTo >= 0) movedTo else focusedAt.coerceAtMost(n - 1)
            else -> return@LaunchedEffect
        }
        delay(80)
        // (never out of an open menu, nor off the buttons over the list)
        com.lumera.app.youtube.ui.YtCardMenu.shown.first { it == null }
        if (n > 0 && headHeld[0]) return@LaunchedEffect
        // (the last one taken out of a list with nothing else to do on its page: back to where it was opened)
        if (n == 0 && row?.canGrow == true) return@LaunchedEffect
        if (n == 0 && accountList != null && !ownList) { if (model.stack.value.lastOrNull() == screen) model.pop(); return@LaunchedEffect }
        runCatching { if (n == 0) first.requestFocus() else again.requestFocus() }
    }
    Box(Modifier.fillMaxSize()) {
        YtBackground()
        Column(Modifier.fillMaxSize().padding(top = 44.dp)) {
            // (a TV playlist's page carries its name as it is now: it can be renamed here)
            // (Neon Tokyo OS: how many it holds beside its eyebrow once it is all there, as an album's
            // page says "12 songs": looks critic round 27 found the grid page with no count, m-118)
            val countNote = row?.takeIf { com.lumera.app.os.NeonOs.active && !it.canGrow && it.items.isNotEmpty() && it.items.all { v -> v.playable } }?.let { r0 ->
                val songs = r0.items.count { it.kind == YtVideo.Kind.Music } > r0.items.size / 2
                // (and how long all of it is, once every one of them says so)
                val whole = if (r0.items.size > 1 && r0.items.all { it.durationMs > 0L }) (r0.items.sumOf { it.durationMs } + 30_000L) / 60_000L else 0L
                "${r0.items.size} " + (if (songs) (if (r0.items.size == 1) "SONG" else "SONGS") else (if (r0.items.size == 1) "VIDEO" else "VIDEOS")) +
                    when { whole < 2L -> ""; whole < 60L -> "  \u00B7  $whole MIN"; whole % 60L == 0L -> "  \u00B7  ${whole / 60L} H"; else -> "  \u00B7  ${whole / 60L} H ${whole % 60L} MIN" }
            }
                ?: row?.takeIf { channelPage }?.let { "${it.items.size} ${if (it.items.size == 1) "CHANNEL" else "CHANNELS"}" }
            val eyebrowShown = if (countNote != null) listOfNotNull(screen.eyebrow, countNote).joinToString("  \u00B7  ") else screen.eyebrow
            // (Neon Tokyo OS: once one walks among the cards the head reads the one in focus out large, its
            // page named over it: from a sofa the names under the cards are small; critic, 26 Dec, round 2.
            // The first line of them too, the page's own name said first as it opens: round 3)
            val pageName = called ?: if (listKey != null) row?.title ?: screen.title else screen.title
            var walked by androidx.compose.runtime.saveable.rememberSaveable(screen.title) { mutableStateOf(false) }
            if (focusedAt > 0) androidx.compose.runtime.SideEffect { walked = true }
            if (com.lumera.app.os.NeonOs.active) HeadReading(model, pageName, eyebrowShown, walked && !channelPage && !headIn, Modifier.padding(start = gridGutter, end = 55.dp, bottom = 12.dp))
            else SectionTitle(pageName, eyebrowShown, Modifier.padding(start = gridGutter, bottom = 12.dp))
            val r = row
            // A playlist plays straight through, or mixed up, from here
            val playable = r?.items?.filter { it.playable }.orEmpty()
            val ownPage = listKey != null || (accountList != null && (ownList || savedList))
            // (Neon Tokyo OS: the history, this TV's or the account's: found in by words, from its own page)
            val historyPage = com.lumera.app.os.NeonOs.active && screen.library && r != null && (r.list == com.lumera.app.youtube.YtLists.HISTORY || r.title == osEn("Historik på TV:n", "History on this TV"))
            val playsSoon = playsAll && r == null && loading
            if (playable.size > 1 || ownPage || playsSoon || screen.kinds.isNotEmpty()) {
                val asMusic = playable.count { it.kind == YtVideo.Kind.Music } > playable.size / 2
                Row(Modifier.padding(start = gridGutter, bottom = 4.dp).onFocusChanged { headHeld[0] = it.hasFocus; headIn = it.hasFocus }, horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (playable.size > 1 || playsSoon) {
                        TextChip(if (wish == 1) "Starting\u2026" else if (com.lumera.app.os.NeonOs.active) "Play all" else osEn("▶  Spela allt", "▶  Play all"), lit = true, modifier = Modifier.focusRequester(playChip), icon = if (com.lumera.app.os.NeonOs.active) androidx.compose.material.icons.Icons.Rounded.PlayArrow else null) { if (r == null) wish = 1 else if (com.lumera.app.os.NeonOs.active) onPlayList(r!!, false) else open(playable.first(), r!!.copy(items = playable), asMusic) }
                        // (Neon Tokyo OS: "Shuffle" in words alone, as the channel's and the albums' are: the
                        // small mark sat low beside it, looks critic round 18, m-90)
                        TextChip(if (wish == 2) "Starting\u2026" else if (com.lumera.app.os.NeonOs.active) "Shuffle" else osEn("⤮  Blanda", "⤮  Shuffle"), modifier = Modifier.onFocusChanged { if (it.isFocused && r == null) place?.settled = true }) { if (r == null) { wish = 2; return@TextChip }; if (com.lumera.app.os.NeonOs.active) { onPlayList(r!!, true); return@TextChip }; val mixed = playable.shuffled(); open(mixed.first(), r!!.copy(items = mixed), asMusic) }
                    }
                    screen.kinds.forEachIndexed { k, (name, _) -> TextChip(name, chosen = k == kind, filter = true) { kind = k } }
                    if (historyPage) TextChip("Search history", icon = Icons.Rounded.Search) {
                        model.push(com.lumera.app.youtube.YtScreen.ChannelSearch(com.lumera.app.youtube.OwnSearch.IN_HISTORY, "History"))
                    }
                    // (the TV's own list let go from its page, an emptied one too: OK once says what
                    // it does, OK again does it; function critic round 21)
                    if (listKey != null) {
                        // (renamed from its page: function critic round 22)
                        TextChip("Rename", modifier = Modifier.focusRequester(renameChip)) { renaming = true }
                        var armed by remember(listKey) { mutableStateOf(false) }
                        // (the ask lapses after a few seconds or when the focus leaves: function critic round 22)
                        LaunchedEffect(armed) { if (armed) { delay(4_000); armed = false } }
                        // (set apart from the others, in the red of what can't be taken back: critics, round 47)
                        // (only once it is empty: a red button stood over every list one came to play; holding OK
                        // on the list's card deletes it with songs in it; looks critic round 75)
                        if (listEmpty) Spacer(Modifier.width(10.dp))
                        if (listEmpty) TextChip(if (armed) "Press OK again to delete" else "Delete playlist", danger = true,
                            modifier = (if (listEmpty) Modifier.focusRequester(first) else Modifier).onFocusChanged { if (!it.isFocused && armed) armed = false }) {
                            if (armed) {
                                com.lumera.app.youtube.YtLocalLists.dropList(listKey)
                                model.toast("“${screen.title.take(40)}” deleted from this TV")
                            } else armed = true
                        }
                    }
                    // (signed in, the account's own the same way, someone else's let out of the library)
                    if (accountList != null && (ownList || savedList)) {
                        if (ownList) TextChip("Rename", modifier = Modifier.focusRequester(renameChip)) { renaming = true }
                        var armed by remember(accountList) { mutableStateOf(false) }
                        LaunchedEffect(armed) { if (armed) { delay(4_000); armed = false } }
                        if ((savedList && !ownList) || listEmpty) Spacer(Modifier.width(10.dp))
                        if ((savedList && !ownList) || listEmpty) TextChip(if (armed) (if (ownList) "Press OK again to delete" else "Press OK again to remove") else if (ownList) "Delete playlist" else "Remove from library", danger = ownList,
                            modifier = (if (listEmpty) Modifier.focusRequester(first) else Modifier).onFocusChanged { if (!it.isFocused && armed) armed = false }) {
                            if (armed) { armed = false; onDropList(accountList, called ?: screen.title, ownList) } else armed = true
                        }
                    }
                }
            }
            when {
                r == null && loading && com.lumera.app.os.NeonOs.active -> if (shapes) WaitingGrid(gridGutter, sleeves = SLEEVES.containsMatchIn(screen.title))
                r == null && loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { NeonSpinner() }
                r == null && com.lumera.app.os.NeonOs.active -> RetryNote("Couldn\u2019t load this right now", gutter = YtPageGutter) { attempt++ }
                r == null -> EmptyNote(osEn("Det här gick inte att hämta just nu", "Couldn't load this right now"))
                accountEmpty -> EmptyNote("Nothing left in this playlist. Hold OK on a video or song and choose Save to playlist.")
                screen.kinds.isNotEmpty() && r.items.isEmpty() && !r.canGrow -> EmptyNote("Nothing here under \u201C${screen.kinds.getOrNull(kind)?.first.orEmpty()}\u201D just now")
                listEmpty -> EmptyNote("Nothing in this playlist yet. Hold OK on a video or song and choose Save to a playlist on this TV.")
                else -> {
                    // (and a page of album sleeves, an artist's discography: square, as its shelf
                    // had them; function critic round 23)
                    // (but an artist's Videos and Live performances keep their 16:9 frames: function
                    // critic round 25 found them cut to squares)
                    val music = (r.items.count { it.kind == YtVideo.Kind.Music } > r.items.size / 2 &&
                        !(com.lumera.app.os.NeonOs.active && WIDE_MUSIC.containsMatchIn(screen.title) && r.items.count { it.thumb?.contains("ytimg.com") == true } > r.items.size / 2)) ||
                        (com.lumera.app.os.NeonOs.active && r.items.isNotEmpty() && r.items.all { it.kind == YtVideo.Kind.Playlist && it.thumb?.contains("googleusercontent.com") == true })
                    // (Neon Tokyo OS: each card keeps its key as others leave before it, so the one in focus stays in it)
                    val cardKeys = remember(r.items) {
                        if (!com.lumera.app.os.NeonOs.active) null
                        else { val seen = HashMap<String, Int>(); r.items.map { v -> val n = seen.merge(v.key, 1, Int::plus)!!; if (n == 1) v.key else "${v.key}#$n" } }
                    }
                    // (Neon Tokyo OS: this TV's history by its days, each under its name: one long wall
                    // of what was seen had no yesterday in it; critic, 26 Dec)
                    val days = if (!historyPage || r.raw != null) null else remember(r.items) {
                        com.lumera.app.youtube.YtWhen.days(r.items, { com.lumera.app.youtube.LocalResume.whenSeen(it) }) { com.lumera.app.youtube.KeptPages.dayWas(it) }
                            .takeIf { d -> d.any { it.first != null } }?.also { d -> android.util.Log.i("NeonYouTube", "history: ${d.size} days, ${d.take(3).joinToString { "${it.first} ${it.second}" }}") }
                    }
                    val cell: @Composable (Int, YtVideo) -> Unit = { i, v ->
                            if (i >= r.items.size - 8 && r.canGrow && !com.lumera.app.os.NeonOs.active) {
                                LaunchedEffect(r.items.size) { row = r.grownBy(runCatching { com.lumera.app.youtube.YtEngine.more(r) }.getOrNull()) }
                            }
                            // (the list it stands in for its menu, on its own page: function critic round 21)
                            androidx.compose.runtime.CompositionLocalProvider(LocalYtRowType provides r.type, LocalYtListPage provides (listKey != null), LocalYtAccountRow provides r.takeIf { it.list != null }) {
                                YtCard(
                                    v,
                                    onClick = { open(v, r, music) },
                                    onFocused = { model.focused.value = v; focusedAt = i; focusedId = v.id },
                                    square = music,
                                    modifier = (if (i == 0) Modifier.focusRequester(first) else Modifier)
                                        .then(if (i == refocusAt) Modifier.focusRequester(again) else Modifier),
                                    fill = true
                                )
                            }
                    }
                    LazyVerticalGrid(
                        state = gridState,
                        // (Neon Tokyo OS: rows scrolled up melt under the page's head, never sliced
                        // to a sliver of lengths at its edge: looks critic round 18, m-91/m-92)
                        modifier = if (com.lumera.app.os.NeonOs.active) Modifier
                            .graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen; alpha = if (turning) 0.45f else 1f }
                            .drawWithContent {
                                drawContent()
                                if (gridState.canScrollBackward) drawRect(
                                    androidx.compose.ui.graphics.Brush.verticalGradient(0f to Color.Transparent, 1f to Color.Black, startY = 0f, endY = 28.dp.toPx()),
                                    blendMode = androidx.compose.ui.graphics.BlendMode.DstIn
                                )
                            } else Modifier,
                        columns = GridCells.Fixed(if (channelPage) 6 else if (music) 5 else 4),
                        contentPadding = PaddingValues(start = gridGutter, end = gridGutter, top = 12.dp, bottom = 96.dp),
                        horizontalArrangement = Arrangement.spacedBy(22.dp),
                        verticalArrangement = Arrangement.spacedBy(26.dp)
                    ) {
                        if (days == null) itemsIndexed(r.items, key = { i, v -> cardKeys?.getOrNull(i) ?: "${v.key}#$i" }) { i, v -> cell(i, v) }
                        else {
                            var at = 0
                            days.forEachIndexed { d, (name, count) ->
                                val from = at
                                at += count
                                if (name != null) item(key = "day:$name#$d", span = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }) {
                                    Text(name, style = YtType.rowTitle(16.sp).copy(color = Yt.Text), maxLines = 1, modifier = Modifier.padding(top = if (d == 0) 0.dp else 6.dp))
                                }
                                val part = r.items.subList(from, from + count)
                                itemsIndexed(part, key = { i, v -> cardKeys?.getOrNull(from + i) ?: "${v.key}#${from + i}" }) { i, v -> cell(from + i, v) }
                            }
                        }
                        // (Neon Tokyo OS: more on its way has its shape at the foot, never an end that isn't one)
                        if (com.lumera.app.os.NeonOs.active && r.canGrow && !channelPage) {
                            val across = if (music) 5 else 4
                            items((across - r.items.size % across) % across + across, key = { "more:$it" }) { c ->
                                val breath = loadingBreath()
                                Box(Modifier.fillMaxWidth().aspectRatio(if (music) 0.78f else 1.28f).drawBehind { ghostCard(breath.value, c, music) })
                            }
                        }
                    }
                }
            }
        }
        if (renaming && accountList != null) RenameSheet(called ?: screen.title) { name ->
            renaming = false
            if (name != null && name != (called ?: screen.title)) {
                // (its new name at once, the old one again only if YouTube says no)
                val was = called
                called = name
                model.toast("Renamed")
                scope.launch {
                    if (!com.lumera.app.youtube.YtAtOnce.rename(accountList, name, was ?: screen.title)) {
                        if (called == name) called = was
                        model.toast("YouTube didn\u2019t take the name, try again")
                    }
                }
            }
            scope.launch { delay(80); runCatching { renameChip.requestFocus() } }
        }
        if (renaming && listKey != null) RenameSheet(row?.title ?: screen.title) { name ->
            renaming = false
            if (name != null) model.toast(if (com.lumera.app.youtube.YtLocalLists.rename(listKey, name)) "Renamed on this TV" else "Not renamed, try again")
            scope.launch { delay(80); runCatching { renameChip.requestFocus() } }
        }
    }
}

/** Neon Tokyo OS: a playlist renamed from its card, over the tab it stands on; [onDone] gives the focus back. */
@Composable
internal fun RenameOver(model: YtModel, onDone: () -> Unit) {
    val card = model.renaming.collectAsState().value ?: return
    val scope = rememberCoroutineScope()
    if (model.renamingMine) {
        // (one's own word for a channel, a record or a list, on this TV: at once wherever it stands)
        val id = remember(card) { com.lumera.app.youtube.YtMine.idOf(card) }
        val named = remember(card) { com.lumera.app.youtube.YtMine.calls(id) }
        if (id == com.lumera.app.youtube.YtMine.ROW_ID) {
            // (the row of one's own: a name, and a colour that stands before it)
            RenameSheet(named ?: card.title, "YOUR ROW\u2019S NAME AND COLOUR", "Its name", over = { YtTints(card, pictured = false) }, ideas = if (named != null) listOf(card.title) else listOf("Friday night", "For dinner", "Kids asleep")) { name ->
                model.renaming.value = null
                if (name != null && name != (named ?: card.title)) com.lumera.app.youtube.YtMine.call(id, name.takeIf { it != card.title })
                onDone()
            }
            return
        }
        // (its own name one press away once it has another, and its colour over the keys; critic round 77)
        RenameSheet(com.lumera.app.youtube.YtLists.nameOf(card), "YOUR NAME AND COLOUR", "Your name for it", ideas = if (named != null) listOf(card.title.take(34)) else emptyList(), over = { YtTints(card) }) { name ->
            model.renaming.value = null
            if (name != null && (name == card.title || name == card.title.take(34))) { if (named != null) { com.lumera.app.youtube.YtMine.call(id, null); model.toast("It goes by its own name again") } }
            else if (name != null && name != named) { com.lumera.app.youtube.YtMine.call(id, name); model.toast("\u201C${name.take(40)}\u201D it is, on this TV") }
            onDone()
        }
        return
    }
    val tvKey = com.lumera.app.youtube.YtLocalLists.keyOfCard(card.id)
    RenameSheet(tvKey?.let { com.lumera.app.youtube.YtLocalLists.listName(it) } ?: card.title) { name ->
        model.renaming.value = null
        if (name != null && name != card.title) {
            if (tvKey != null) model.toast(if (com.lumera.app.youtube.YtLocalLists.rename(tvKey, name)) "Renamed on this TV" else "Not renamed, try again")
            else com.lumera.app.youtube.YtLists.idOf(card)?.let { id ->
                model.rename(id, name, card.title)
            }
        }
        onDone()
    }
}

/** Neon Tokyo OS: a TV playlist's new name, typed over its page (OK on Done, Back leaves it as it was). */
@Composable
private fun RenameSheet(was: String, head: String = "RENAME PLAYLIST", hint: String = "Playlist name", ideas: List<String> = emptyList(), over: (@Composable () -> Unit)? = null, onDone: (String?) -> Unit) {
    androidx.activity.compose.BackHandler { onDone(null) }
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f)), contentAlignment = Alignment.Center) {
        Column(
            Modifier
                .width(440.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(Yt.Panel)
                .border(1.dp, Yt.Line, RoundedCornerShape(24.dp))
                .padding(horizontal = 24.dp, vertical = 20.dp)
        ) {
            Text(head, style = YtType.eyebrow(12.sp), modifier = Modifier.padding(bottom = 12.dp))
            NameTyping(was, done = "Done", hint = hint, ideas = ideas, over = over, tight = ideas.isNotEmpty() && over != null, onDone = onDone)
        }
    }
}

/** A channel: its avatar and name, then its shelves (videos, playlists, live) as rows. */
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
fun YtChannelScreen(model: YtModel, screen: YtScreen.Channel, open: OpenCard, onPlayAll: (List<YtVideo>, Boolean) -> Unit = { _, _ -> }) {
    // (Neon Tokyo OS: come back to from one of its videos it stands as it stood; opened again it is
    // there at once, read afresh behind it when it has been a while: [YtPagesKept])
    val place = LocalYtPlace.current
    val kept = remember(screen) { if (com.lumera.app.os.NeonOs.active) com.lumera.app.youtube.YtPagesKept.channel(screen.channelId) else null }
    val keptPage = kept?.page as? com.lumera.app.youtube.YtPagesKept.Channel
    val readAt = remember(screen) { longArrayOf(kept?.at ?: 0L) }
    // (its orders and its uploads' stand-in belong to that reading: afresh with it)
    val still = kept != null && remember(screen) { com.lumera.app.youtube.YtPagesKept.fresh(kept, place?.back == true) }
    val feed = remember(screen) { MutableStateFlow(if (keptPage != null) Feed(keptPage.rows, loadedAt = 1) else Feed(loading = true)) }
    val scope = rememberCoroutineScope()
    // (Neon Tokyo OS: the corner video small on a channel: its rows run under the corner whatever
    // has the focus, its head's buttons too; looks critic round 14, m-102/103)
    if (com.lumera.app.os.NeonOs.active) {
        val me = remember { Any() }
        androidx.compose.runtime.DisposableEffect(Unit) { YtFocusSpot.holdSmall(me, true); onDispose { YtFocusSpot.holdSmall(me, false) } }
    }
    // Neon Tokyo OS: Try again (or the network coming back) reads the channel afresh
    var attempt by remember(screen) { mutableStateOf(0) }
    if (com.lumera.app.os.NeonOs.active) LaunchedEffect(screen) {
        model.networkBack.collect { if (feed.value.rows.isEmpty() && !feed.value.loading) attempt++ }
    }
    LaunchedEffect(screen, attempt) {
        if (attempt == 0 && kept != null && com.lumera.app.youtube.YtPagesKept.fresh(kept, place?.back == true)) return@LaunchedEffect
        // (behind the one that stands there: it takes its place whole, or not at all)
        val quiet = attempt == 0 && keptPage != null
        if (attempt > 0) feed.value = Feed(loading = true)
        // (Neon Tokyo OS: asked for already, while its card was rested on: that answer is this page's)
        if (attempt == 0 && keptPage == null) com.lumera.app.youtube.YtPagesKept.channelComing(screen.channelId)?.let { coming ->
            // (row by row, as they come)
            val follow = launch { coming.rows.collect { r -> if (r.isNotEmpty()) feed.value = Feed(r, loading = true, loadedAt = 1) } }
            val c = kotlinx.coroutines.withTimeoutOrNull(if (coming.rows.value.isEmpty()) 12_000 else 20_000) { coming.whole.await() }
            follow.cancel()
            if (c == null) return@let
            readAt[0] = System.currentTimeMillis()
            feed.value = Feed(c.rows, loadedAt = 1)
            model.channelTitles[screen.channelId] = c.rows.flatMap { it.items }.filter { it.playable }.map { it.title }.distinct().take(200)
            return@LaunchedEffect
        }
        val rows = mutableListOf<YtRow>()
        val reader = launch {
            runCatching {
                // (OS: the flow ends at 16 rows; return@collect only left one chunk and the rest kept coming)
                val flow = com.lumera.app.youtube.YtEngine.channel(screen.channelId)
                (if (com.lumera.app.os.NeonOs.active) flow.takeWhile { rows.size < 16 } else flow).collect { chunk ->
                    rows += chunk
                    if (!quiet) feed.value = Feed(rows.toList().take(16), loading = true, loadedAt = 1)
                    if (rows.size >= 16) return@collect
                }
            }
        }
        // (OS: a channel that sends nothing in 15 s says so, with Try again, instead of grey rows for ever)
        // (the reader is let go of, not waited for: run 493's join waited on the engine's blocking
        // call and the grey rows stood on, Try again never came; function critic round 9. The first
        // time it is asked again once by itself, before the error)
        var gaveUp = false
        if (com.lumera.app.os.NeonOs.active) {
            val waited = android.os.SystemClock.uptimeMillis()
            // (the ask again waits longer: a slow YouTube answered past 15 s twice in run 517)
            val patience = if (attempt == 0) 15_000L else 30_000L
            while (reader.isActive && rows.isEmpty() && android.os.SystemClock.uptimeMillis() - waited < patience) delay(250)
            if (reader.isActive && rows.isEmpty()) {
                reader.cancel(); gaveUp = true
                android.util.Log.w("NeonYouTube", "channel ${screen.channelId}: nothing in ${patience / 1000} s${if (attempt == 0) ", asked again" else ""}")
            }
        }
        if (quiet) {
            if (!gaveUp) reader.join()
            if (isActive && rows.isNotEmpty()) { feed.value = Feed(rows.toList().take(16), loadedAt = 1); readAt[0] = System.currentTimeMillis() }
            return@LaunchedEffect
        }
        if (gaveUp && attempt == 0) { attempt++; return@LaunchedEffect }
        if (!gaveUp) reader.join()
        if (rows.isNotEmpty()) readAt[0] = System.currentTimeMillis()
        feed.value = feed.value.copy(loading = false, error = if (rows.isEmpty()) osEn("Kanalen gick inte att öppna", "Couldn't open the channel") else null)
        // (Neon Tokyo OS: the channel's own titles, for its search's suggestions: function critic
        // round 17 found it suggesting what all of YouTube searches for)
        if (com.lumera.app.os.NeonOs.active && rows.isNotEmpty()) model.channelTitles[screen.channelId] = rows.flatMap { it.items }.filter { it.playable }.map { it.title }.distinct().take(200)
    }
    val state by feed.collectAsState()
    // (Neon Tokyo OS: a channel whose page is slow to come shows its latest uploads from its public
    // feed meanwhile, and keeps them if the page never comes; looks critic round 11 / function
    // critic round 10 found the channel an error page alone, two runs running)
    // (asked at 3 s beside the page, and again with Try again; once shown it stays first and the
    // page's own rows come in under it, never swapped out from under the focus: function critic
    // round 11)
    var uploads by remember(screen) { mutableStateOf<YtRow?>(keptPage?.uploads?.takeIf { still }) }
    if (com.lumera.app.os.NeonOs.active) LaunchedEffect(screen, attempt) {
        if (uploads != null) return@LaunchedEffect
        delay(3_000)
        if (feed.value.rows.isNotEmpty()) return@LaunchedEffect
        val up = com.lumera.app.youtube.YtEngine.channelUploads(screen.channelId)
        android.util.Log.i("NeonYouTube", "channel ${screen.channelId}: ${up?.items?.size ?: 0} uploads from its feed")
        if (up != null) uploads = up
        // (then their lengths and LIVE marks, from the channel's own uploads list, if the page has
        // still not come)
        if (up != null && feed.value.rows.isEmpty()) com.lumera.app.youtube.YtEngine.withUploadLengths(screen.channelId, up)?.let { if (uploads === up) uploads = it }
    }
    // (once the page's own Videos row is there, it takes the feed row's place, the first row's slot
    // and key kept: the same uploads twice, the feed's without lengths, read as a fault; function
    // critic round 12)
    // (the row that holds the same uploads, by their ids, not by a name with "video" in it, which
    // "Popular videos" or "Music videos" also has; function critic round 13)
    val ownVideos = uploads?.let { up ->
        val ids = up.items.map { it.id }.toHashSet()
        state.rows.firstOrNull { r -> !com.lumera.app.youtube.HomeRows.isShorts(r) && r.items.count { it.id in ids } * 2 >= minOf(ids.size, r.items.size).coerceAtLeast(1) }
    }
    val pageRows = when {
        uploads == null -> state.rows
        ownVideos != null -> listOf(ownVideos) + state.rows.filter { it !== ownVideos }
        else -> listOf(uploads!!) + state.rows
    }
    // (Neon Tokyo OS: come by its id alone: the name its own videos carry; whole-OS critic round 63)
    val named = if (!com.lumera.app.os.NeonOs.active || screen.title.isNotBlank()) screen.title else remember(pageRows) {
        val all = pageRows.flatMap { it.items }.filter { it.playable && it.channel.isNotBlank() }
        val own = all.filter { it.channelId == screen.channelId }.ifEmpty { all.filter { it.channelId == null } }
        own.groupingBy { it.channel.trim() }.eachCount().maxByOrNull { it.value }?.takeIf { it.value >= 2 || own.size == 1 }?.key.orEmpty()
    }
    val whose = if (named == screen.title) screen else screen.copy(title = named)
    val first = remember { FocusRequester() }
    // Neon Tokyo OS: the channel's videos sorted as YouTube's own page offers (Latest, Popular,
    // Oldest): the chosen order takes the Videos row's place (function critic rounds 6 and 7)
    var sorts by remember(screen) { mutableStateOf<List<Pair<String, com.liskovsoft.mediaserviceinterfaces.data.MediaGroup>>>(keptPage?.sorts?.takeIf { still }.orEmpty()) }
    // (the order picked is this visit's: a channel opened again starts on its latest)
    var sortPick by remember(screen) { mutableStateOf(keptPage?.pick?.takeIf { place?.back == true } ?: 0) }
    var sortedAsks by remember(screen) { mutableStateOf<String?>(null) }
    var sorted by remember(screen) { mutableStateOf<YtRow?>(keptPage?.sorted?.takeIf { place?.back == true }) }
    if (com.lumera.app.os.NeonOs.active) androidx.compose.runtime.DisposableEffect(screen) {
        onDispose { if (feed.value.rows.isNotEmpty()) com.lumera.app.youtube.YtPagesKept.keep(screen.channelId, com.lumera.app.youtube.YtPagesKept.Channel(feed.value.rows, uploads, sorts, sortPick, sorted), readAt[0]) }
    }
    var sorting by remember(screen) { mutableStateOf(false) }
    // (the order whose videos stand there)
    var landed by remember(screen) { mutableStateOf(sortPick) }
    val sortJob = remember(screen) { arrayOfNulls<kotlinx.coroutines.Job>(1) }
    if (com.lumera.app.os.NeonOs.active) LaunchedEffect(screen, attempt) {
        if (sorts.isNotEmpty()) return@LaunchedEffect
        sorts = com.lumera.app.youtube.YtEngine.channelSorts(screen.channelId)
        android.util.Log.i("NeonYouTube", "channel ${screen.channelId}: sorts ${sorts.joinToString { it.first }.ifEmpty { "none" }}")
    }
    val sortDensity = androidx.compose.ui.platform.LocalDensity.current
    val sortContext = androidx.compose.ui.platform.LocalContext.current
    fun pickSort(i: Int) {
        val g = sorts.getOrNull(i)?.second ?: return
        // (the last one picked counts: a press while another order was on its way did nothing;
        // critic round 72)
        if (i == sortPick) return
        sortJob[0]?.cancel()
        sortPick = i
        if (i == 0) { sorted = null; landed = 0; sorting = false; return }
        if (i == landed) { sorting = false; return }
        sorting = true
        sortJob[0] = scope.launch {
            val row = com.lumera.app.youtube.YtEngine.channelSorted(g)
            if (!isActive || sortPick != i) return@launch
            // (its first pictures with it, half a second at most, while the last order still stands: it came
            // as a row of plain plates; whole-OS round 66, m-17)
            if (com.lumera.app.os.NeonOs.active && row != null) {
                val w = with(sortDensity) { Yt.CardWidth.roundToPx() }
                // (a second and a half at most: half of one was too short on a slow line, and coloured plates stood there; looks critic round 78)
                kotlinx.coroutines.withTimeoutOrNull(1_500) {
                    row.items.take(3).mapNotNull { it.thumb?.takeIf { t -> t.isNotBlank() } }.map { u -> coil.Coil.imageLoader(sortContext).enqueue(coil.request.ImageRequest.Builder(sortContext).data(u).size(w, w * 9 / 16).build()).job }.forEach { it.join() }
                }
                if (!isActive || sortPick != i) return@launch
            }
            sorting = false
            // (none came: the chip goes back to the order that stands there)
            if (row == null) { sortPick = landed; model.toast(osEn("Det gick inte att sortera just nu", "Couldn't sort the videos just now")); return@launch }
            landed = i
            sorted = row?.copy(title = osEn("Videor", "Videos") + "  \u00B7  " + sorts[i].first)
            android.util.Log.i("NeonYouTube", "channel ${screen.channelId}: sorted by ${sorts[i].first}: ${row?.items?.size ?: 0} videos")
        }
    }
    // (the sorted row in place of the channel's first Videos row, or first of all when it has none)
    // (the row that is all of them, by its own name: "Popular videos" or "Music videos" is another)
    val videosAt = pageRows.indexOfFirst { it !== uploads && VIDEOS_ROW.matches(it.title.trim()) && !com.lumera.app.youtube.HomeRows.isShorts(it) }
    val shownRows = sorted?.let { s -> if (videosAt >= 0) pageRows.toMutableList().also { it[videosAt] = s } else listOf(s) + pageRows } ?: pageRows
    // Neon Tokyo OS: the channel's own header (picture, name, subscribers, Play all, Shuffle,
    // Subscribe) heads the page and scrolls away with it; focus starts on Play all
    if (com.lumera.app.os.NeonOs.active) {
        androidx.compose.runtime.CompositionLocalProvider(LocalYtGutter provides YtPageGutter, LocalYtOwnChannel provides whose.title) {
        Box(Modifier.fillMaxSize()) {
            YtBackground()
            // (the head stays whole while its buttons have the focus: the rows' pivot would lift
            // Play all to the top line and cut the picture and the name off; run 326)
            val channelList = rememberLazyListState()
            // (the focused row's cards lower down, so its name sits below the top fade, read whole:
            // at 48 dp "Videos · Oldest" stood half faded, looks critic round 13, m-103)
            // (at 116 dp the head's chips go wholly under the fade, not as half arcs at the screen's
            // top: looks critic round 14, m-104)
            // (the sort chips hold the head whole above them, the picture and name in view: the
            // rows' pivot lifted them to its line and cut the head in half; looks critic round 15, m-103)
            var chipsFocused by remember { mutableStateOf(false) }
            // (the head gone up: whose page it is, and the card in focus, at the top of the screen)
            var inRows by remember { mutableStateOf(false) }
            // (the orders on the line of the row they sort, where the choice is read with what it
            // changes; they stood under the head as if they sorted the page: looks critic round 66)
            // (a channel with no such row has them on a line of their own over its rows)
            val sortable = sorts.size > 1 && pageRows.isNotEmpty()
            val sortsApart = sortable && videosAt < 0
            // (their row's heading is theirs from the start: they pushed the videos down as they came)
            val sortsAt = if (pageRows.isNotEmpty()) videosAt else -1
            val underHead = androidx.compose.runtime.rememberUpdatedState(sortsApart || sortsAt == 0)
            val spots = remember(sorts) { sorts.map { FocusRequester() } }
            val sortHead: @Composable (String) -> Unit = { name ->
                Row(
                    Modifier.padding(start = LocalYtGutter.current)
                        // (the chips carry 18 dp of air for the chosen one's dot: half of it is enough over the cards)
                        .layout { m, c -> val at = m.measure(c); layout(at.width, at.height - 9.dp.roundToPx()) { at.place(0, 0) } }
                        .onFocusChanged { f ->
                            chipsFocused = f.hasFocus
                            if (f.hasFocus) { inRows = false; if (underHead.value) scope.launch { delay(16); channelList.animateScrollToItem(0) } }
                        }
                        .focusProperties { enter = { spots.getOrNull(sortPick) ?: FocusRequester.Default } }
                        .focusGroup().heightIn(min = FILTER_H + 18.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically
                ) {
                    // (on the chips' own middle line; looks critic round 16, m-104)
                    Text(name, style = YtType.rowTitle(16.sp).copy(color = Yt.Text), maxLines = 1, modifier = Modifier.padding(end = 12.dp, bottom = 18.dp))
                    if (sorts.size > 1) sorts.forEachIndexed { n, (order, _) ->
                        TextChip(if (sorting && sortPick == n) "$order\u2026" else order, lit = sortPick == n, chosen = sortPick == n, filter = true, modifier = Modifier.focusRequester(spots[n])) { pickSort(n) }
                    }
                }
            }
            val headAway by remember { androidx.compose.runtime.derivedStateOf { channelList.firstVisibleItemIndex > 0 || channelList.firstVisibleItemScrollOffset > 160 } }
            YtRowsPivot(at = 142.dp, skip = { chipsFocused && underHead.value }) { LazyColumn(state = channelList, contentPadding = PaddingValues(bottom = 96.dp), verticalArrangement = Arrangement.spacedBy(14.dp),
                // (Neon Tokyo OS: what scrolls up fades out under the screen's top, never cut
                // through: whole-OS critic round 55 found the sort chips sliced at y 0, m-100)
                modifier = if (com.lumera.app.os.NeonOs.active) Modifier.ytTopFade(clear = 62.dp, whole = 76.dp) { channelList.canScrollBackward } else Modifier) {
                item(key = "header") {
                    Box(Modifier.onFocusChanged { f ->
                        if (f.hasFocus) { inRows = false; scope.launch { delay(16); channelList.animateScrollToItem(0) } }
                    }) {
                            ChannelHeader(whose, shownRows, onPlayAll, waiting = pageRows.isEmpty() && state.loading, sortName = sorts.getOrNull(sortPick)?.first?.takeIf { sorted != null }, sortedRow = sorted, onSignIn = { model.push(YtScreen.SignIn) }, onSearch = { model.push(YtScreen.ChannelSearch(screen.channelId, whose.title)) })
                    }
                }
                when {
                    pageRows.isEmpty() && state.loading -> item(key = "loading") { YtSkeletonRows() }
                    pageRows.isEmpty() && state.error != null -> item(key = "empty") { RetryNote(state.error!!) { attempt++ } }
                    pageRows.isEmpty() -> item(key = "empty") { EmptyNote("This channel is empty") }
                    else -> {
                        if (sortsApart) item(key = "orders") { sortHead(osEn("Videor", "Videos")) }
                        // (the videos keep their key as their orders come over them: the card in focus went with the row)
                        itemsIndexed(shownRows, key = { i, r -> if (i == 0 && uploads != null) "first-videos" else if (i == videosAt) "videos" else "${r.title}#$i" }) { i, row ->
                        val headed = i == sortsAt
                        // (down from the head to the order chosen, then to its videos, and up again the same way)
                        Box(if (!headed) Modifier else Modifier.focusProperties {
                            enter = { d -> if (d == androidx.compose.ui.focus.FocusDirection.Down) spots.getOrNull(sortPick) ?: FocusRequester.Default else FocusRequester.Default }
                        }.focusGroup()) {
                        YtRowView(
                            row,
                            onOpen = { v, r -> open(v, r, false) },
                            onFocused = { inRows = true; model.focused.value = it },
                            heading = if (!headed) null else ({ sortHead(row.title.substringBefore("  \u00B7  ")) }),
                            // (the sorted row grows on its own: it is not in the channel's feed. One that
                            // didn't get its page is asked for again by the row itself)
                            onNeedMore = { r -> if (r === sorted) scope.launch {
                                // (a page that doesn't come leaves the row able to grow: asked for again in a moment, once at a time; critic round 74)
                                val key = r.raw?.nextPageKey ?: return@launch
                                if (sortedAsks == key) return@launch
                                sortedAsks = key
                                val more = try { runCatching { com.lumera.app.youtube.YtEngine.more(r) }.getOrNull() } finally { sortedAsks = null }
                                if (more != null || !com.lumera.app.os.NeonOs.active) { if (sorted === r) sorted = r.grownBy(more) }
                            } else scope.launch { model.more(feed, r) } },
                            // (the channel's Shorts upright, as on Home: critic round 4 found them cropped wide)
                            vertical = com.lumera.app.youtube.HomeRows.isShorts(row)
                        )
                        }
                        }
                    }
                }
            } }
            ChannelLine(model, whose, headAway, inRows)
        }
        }
        return
    }
    LaunchedEffect(state.rows.isNotEmpty()) { if (state.rows.isNotEmpty()) runCatching { delay(80); first.requestFocus() } }
    Box(Modifier.fillMaxSize()) {
        YtBackground()
        Column(Modifier.fillMaxSize().padding(top = 44.dp)) {
            SectionTitle(screen.title, com.lumera.app.os.osEn("KANAL", "CHANNEL"), Modifier.padding(start = Yt.Gutter, bottom = 18.dp))
            when {
                state.rows.isEmpty() && state.loading -> YtSkeletonRows()
                state.rows.isEmpty() -> EmptyNote(state.error ?: osEn("Kanalen är tom", "This channel is empty"))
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

/** The name YouTube gives the row of all a channel's videos. */
private val VIDEOS_ROW = Regex("(?:latest |all |senaste |alla )?(?:videos|videor|uploads|uppladdningar)", RegexOption.IGNORE_CASE)

/** Neon Tokyo OS: a channel's head once it has gone up: its round picture, and the card in focus read out over the channel's name. */
@Composable
private fun BoxScope.ChannelLine(model: YtModel, screen: YtScreen.Channel, away: Boolean, inRows: Boolean) {
    androidx.compose.animation.AnimatedVisibility(away, enter = fadeIn(tween(220, 60)), exit = fadeOut(tween(120)), modifier = Modifier.align(Alignment.TopStart)) {
        Row(Modifier.padding(start = LocalYtGutter.current, end = 55.dp, top = 14.dp).height(48.dp), verticalAlignment = Alignment.CenterVertically) {
            val face = screen.avatar?.takeIf { it.isNotBlank() } ?: ChannelPictures.of(screen.channelId)
            if (face != null) {
                coil.compose.AsyncImage(face, null, contentScale = androidx.compose.ui.layout.ContentScale.Crop, modifier = Modifier.size(40.dp).clip(androidx.compose.foundation.shape.CircleShape))
                Spacer(Modifier.width(14.dp))
            }
            CardReading(model, away && inRows, { it.kind != YtVideo.Kind.Channel }, Modifier.fillMaxWidth()) { v ->
                // (the name alone stands in the middle of the picture beside it)
                Column(Modifier.fillMaxWidth().heightIn(min = 46.dp), verticalArrangement = Arrangement.Center) {
                    Text(if (v == null) screen.title else remember(v.title) { playerTitle(v.title) }, style = Yt.body(22.sp, Yt.Text, FontWeight.SemiBold), maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    if (v != null) Text(remember(v) { (listOf(screen.title) + com.lumera.app.youtube.HomeLead.facts(v).split("  \u00B7  ").filter { it.isNotBlank() && !it.equals(screen.title, ignoreCase = true) }).joinToString("  \u00B7  ") }, style = Yt.body(13.5.sp, Yt.Muted), maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.padding(top = 1.dp))
                }
            }
        }
    }
}

/** Rows glide up so the focused row (its title included) sits at one calm place near the top. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
internal fun YtRowsPivot(at: androidx.compose.ui.unit.Dp = 48.dp, skip: (() -> Boolean)? = null, named: (() -> Boolean)? = null, content: @Composable () -> Unit) {
    val density = androidx.compose.ui.platform.LocalDensity.current
    val pivot = remember(density, at) { com.lumera.app.ui.home.FocusPivotSpec(customOffset = with(density) { at.toPx() }, skipScrollProvider = skip,
        // (a row with its name over it rests lower, the name whole: it was cut in half under the chips; critic round 78)
        offsetProvider = named?.let { n -> { with(density) { (if (n()) 52.dp else at).toPx() } } }) }
    androidx.compose.runtime.CompositionLocalProvider(androidx.compose.foundation.gestures.LocalBringIntoViewSpec provides pivot, content = content)
}

/** Neon Tokyo OS: a signed-out tab, centred: its mark, what signing in brings, and the way in. */
@Composable
private fun SignInNote(text: String, onSignIn: (() -> Unit)?) {
    Box(Modifier.fillMaxSize().padding(bottom = 80.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(Icons.Rounded.AccountCircle, contentDescription = null, tint = Yt.Text.copy(alpha = 0.55f), modifier = Modifier.size(56.dp))
            Spacer(Modifier.height(16.dp))
            // (a second line, after a line break, says more in place of how to sign in)
            Text(text.substringBefore('\n'), style = Yt.body(20.sp, Yt.Text, FontWeight.Medium))
            Spacer(Modifier.height(6.dp))
            Text(
                text.substringAfter('\n', "").ifBlank { "With a code at youtube.com/activate on your phone or computer" },
                style = Yt.body(15.sp, Yt.Muted), textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.widthIn(max = 620.dp)
            )
            if (onSignIn != null) {
                Spacer(Modifier.height(22.dp))
                TextChip("Sign in", lit = true, onClick = onSignIn)
            }
        }
    }
}

/**
 * Whether a row of the music tab is drawn in square sleeves (songs, albums, playlists). Neon Tokyo
 * OS: a row of music videos keeps their 16:9 pictures (round 44: "Top 20 music videos" cut to
 * squares, faces and names clipped).
 */
private fun musicSquare(music: Boolean, row: com.lumera.app.youtube.YtRow): Boolean {
    val first = row.items.firstOrNull()
    if (!music || first?.kind == YtVideo.Kind.Channel) return false
    // (a "Music videos" shelf of songs that are videos too: wide, as YouTube Music shows them;
    // looks critic round 23 found square tiles cut from 16:9 frames, m-122)
    if (com.lumera.app.os.NeonOs.active && (first?.kind == YtVideo.Kind.Video || first?.kind == YtVideo.Kind.Music) && WIDE_MUSIC.containsMatchIn(row.title)) return false
    return true
}

/** Neon Tokyo OS: music shelves of videos, drawn wide: music videos, an artist's Videos and Live performances. */
internal val WIDE_MUSIC = Regex("video|\\blive\\b|framträdande", RegexOption.IGNORE_CASE)

/** Neon Tokyo OS: why a page shows nothing, and Try again under it (the focus starts there). */
@Composable
internal fun RetryNote(why: String, take: Boolean = true, gutter: androidx.compose.ui.unit.Dp? = null, onRetry: () -> Unit) {
    val again = remember { FocusRequester() }
    LaunchedEffect(why) { if (take) { delay(120); runCatching { again.requestFocus() } } }
    // (on the page's own edge: a list's page told no gutter, and its name, the note and the button had three; critic round 76)
    Column(Modifier.padding(horizontal = gutter ?: LocalYtGutter.current, vertical = 40.dp)) {
        Text(why, style = Yt.body(16.sp, Yt.Muted))
        Spacer(Modifier.height(16.dp))
        TextChip("Try again", lit = true, modifier = Modifier.focusRequester(again)) { onRetry() }
    }
}


/**
 * Neon Tokyo OS: YouTube Music's moods in a row of chips over the music tab, as YouTube Music has
 * them over its home: one picks that mood's shelves, the same one again (or All) goes back to all.
 */
/** Neon Tokyo OS test hook: asks the music tab to put the focus on its mood chips. */
internal val moodsAsked = kotlinx.coroutines.flow.MutableSharedFlow<Unit>(extraBufferCapacity = 1)

@Composable
private fun MoodChips(model: YtModel, first: FocusRequester? = null, onPick: () -> Unit = {}) {
    val moods by model.musicMoods.collectAsState()
    val picked by model.musicMood.collectAsState()
    var all by remember { mutableStateOf(false) }
    val fifth = remember { FocusRequester() }
    val openAll = rememberCoroutineScope()
    // (Neon Tokyo OS: a mood's shelves take a moment: a small spinner after the chips says so)
    val feed by model.music.collectAsState()
    val chips = androidx.compose.foundation.lazy.rememberLazyListState()
    // (what comes now is another page's: the last one's card is not read out over it, and the page stands at its top)
    fun pick(m: com.lumera.app.youtube.YtMusicParse.Mood?) { if (com.lumera.app.os.NeonOs.active) { model.focused.value = null; onPick() }; model.pickMood(m) }
    androidx.compose.foundation.lazy.LazyRow(
        state = chips,
        // (Neon Tokyo OS: the chips run out under a soft fade at the right, as the search's do:
        // looks critic round 7 found them cut hard at the screen's edge)
        contentPadding = PaddingValues(start = Yt.Gutter, end = if (com.lumera.app.os.NeonOs.active) 64.dp else Yt.Gutter),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxWidth().padding(top = 2.dp, bottom = 2.dp)
            .osTrailingFade(72.dp, clear = 8.dp) { chips.canScrollForward }
    ) {
        item(key = "all") { TextChip("All", lit = picked == null, chosen = picked == null, filter = true, modifier = if (first != null) Modifier.focusRequester(first) else Modifier) { if (picked != null) pick(null) } }
        // (four of them, and the rest behind one word: nine chips in a line over the music; critic round 76)
        val few = com.lumera.app.os.NeonOs.active && !all && moods.size > 6
        val some = if (few) (moods.take(4) + listOfNotNull(picked?.takeIf { p -> moods.indexOf(p) >= 4 })) else moods
        items(some.size, key = { "mood-" + some[it].name }) { i ->
            val m = some[i]
            TextChip(m.name, lit = picked == m, chosen = picked == m, filter = true, modifier = if (all && i == 4) Modifier.focusRequester(fifth) else Modifier) { pick(m) }
        }
        if (few) item(key = "more-moods") { TextChip("More", filter = true) { all = true; openAll.launch { com.lumera.app.os.OsFocus.whenThere(fifth) } } }
    }
}

/** Neon Tokyo OS: a list that runs on below the screen melts away over its last [height], while [on]
 * (more below): a row cut flat at the screen's foot read as broken (looks critic round 23, search). */
internal fun Modifier.ytFootFade(height: androidx.compose.ui.unit.Dp = 64.dp, on: () -> Boolean): Modifier = this
    .graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }
    .drawWithContent {
        drawContent()
        if (on()) {
            val h = height.toPx().coerceAtMost(size.height)
            drawRect(
                androidx.compose.ui.graphics.Brush.verticalGradient(0f to Color.Black, 1f to Color.Transparent, startY = size.height - h, endY = size.height),
                topLeft = androidx.compose.ui.geometry.Offset(0f, size.height - h),
                size = androidx.compose.ui.geometry.Size(size.width, h),
                blendMode = androidx.compose.ui.graphics.BlendMode.DstIn
            )
        }
    }

/** Neon Tokyo OS: a scrolled list fades out over its top 44 dp, while [on] (it has scrolled). */
internal fun Modifier.ytTopFade(clear: androidx.compose.ui.unit.Dp = 44.dp, whole: androidx.compose.ui.unit.Dp = 86.dp, on: () -> Boolean): Modifier = this
    .graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }
    .drawWithContent {
        drawContent()
        if (on()) drawRect(
            // (the top 22 dp clear, then over 52 dp more: at 44 dp the tops of the head's buttons stood as
            // ghost arcs at the screen's edge, looks critic round 12, m-102)
            // (and the top 44 dp wholly clear, then over 42 more: the chips' feet still stood as faint
            // arcs in the ramp, looks critic round 14, m-104)
            androidx.compose.ui.graphics.Brush.verticalGradient(0f to Color.Transparent, clear / whole to Color.Transparent, 1f to Color.Black, startY = 0f, endY = whole.toPx()),
            blendMode = androidx.compose.ui.graphics.BlendMode.DstIn
        )
    }
