package com.lumera.app.launcher

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.filterNotNull
import android.util.Log
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Surface
import com.lumera.app.os.OsAccess
import com.lumera.app.os.OsGames
import com.lumera.app.os.PcFinder
import com.lumera.app.os.PcLibrary
import com.lumera.app.os.RetroLibrary
import com.lumera.app.os.SteamArt
import com.lumera.app.os.GameFaces
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Neon Tokyo OS: every game the owner has, in one view and one style, wherever it plays: the
 * PCs' games (streamed: OK wakes the PC, starts the game there and streams it here with the box's
 * controllers, see [PcLibrary]), the classic games (played on the box in RetroArch, see
 * [RetroLibrary]) and the games installed on the box.
 *
 * The game in focus fills the top as its own picture (a PC game's Steam library hero and logo, a
 * classic game's box in its console's light) with where it plays and what OK does; under it the
 * shelves (All, PC, Classic, On the box) and the covers, grouped by PC and by console. Covers come
 * by themselves: Steam's by the game's name, libretro's boxes by the classic game's name.
 */

internal enum class Shelf(val label: String) { All("All"), Pc("PC"), Classic("Classic"), Box("On the box") }

/** One game in the view, wherever it plays. */
internal class AnyGame(
    val key: String,
    val title: String,
    val shelf: Shelf,
    /** The group it is shown in: its PC's name, its console's name, or "On the box". */
    val group: String,
    val color: Color,
    val pc: PcLibrary.Game? = null,
    val classic: RetroLibrary.Game? = null,
    val app: InstalledApp? = null
)

/** The group of the games played last, wherever they play: first on the All shelf. */
internal const val LATELY = "Continue playing"

/** The group of the games marked Favourite in their options: after Continue playing. */
internal const val FAVOURITES = "Favourites"

/** The games of [games] marked Favourite ([keys]), in the view's order, as a group of their own. */
internal fun favouritesOf(games: List<AnyGame>, keys: Set<String>): List<AnyGame> =
    if (keys.isEmpty()) emptyList()
    else games.filter { it.key in keys }.map { g -> AnyGame("fav:${g.key}", g.title, g.shelf, FAVOURITES, g.color, g.pc, g.classic, g.app) }

/**
 * Fewest favourites on a shelf for them to have a row of their own: one or two stood alone beside
 * a row's worth of nothing (games visual critics 4 and 5); fewer than that are starred where they
 * stand instead.
 */
internal const val FAVOURITES_ROW_MIN = 3

/** [favourites] as a shelf shows them: their own row from [FAVOURITES_ROW_MIN] on, else none. */
internal fun favouritesRow(favourites: List<AnyGame>): List<AnyGame> =
    if (favourites.size >= FAVOURITES_ROW_MIN) favourites else emptyList()

/** The one group of the Classic shelf while no console has a row of its own. */
private const val EVERY_CLASSIC = "Classic games"

/**
 * The games played last across every shelf, newest first, at most [most]: each with when it was
 * played ([at]; the classic games after the last one have no time of their own and follow it in
 * RetroArch's own order). Fewer than two is no group at all.
 */
internal fun playedLately(games: List<AnyGame>, classicRecent: List<String>, at: (AnyGame) -> Long, most: Int = 6): List<AnyGame> {
    val timed = games.mapNotNull { g ->
        val t = at(g).takeIf { it > 0L }
            ?: g.classic?.let { c -> classicRecent.indexOf(c.path).takeIf { it >= 0 }?.let { i -> 1_000L - i } }
            ?: return@mapNotNull null
        g to t
    }
    val picked = timed.filter { !(it.first.pc?.isFrontEnd ?: false) }.sortedByDescending { it.second }.take(most).map { it.first }
    if (picked.size < 2) return emptyList()
    return picked.map { g -> AnyGame("lately:${g.key}", g.title, g.shelf, LATELY, g.color, g.pc, g.classic, g.app) }
}

/** The games of every shelf, in the view's order: the PCs', the classic consoles' (played lately first), the box's. */
internal fun allGames(pc: PcLibrary.Library, classic: RetroLibrary.Library, apps: List<InstalledApp>): List<AnyGame> {
    val out = ArrayList<AnyGame>()
    pc.games.forEach { g -> out += AnyGame("pc:${g.key}", g.title, Shelf.Pc, g.pcName, PcBlue, pc = g) }
    // (a console's games together, the console played last first, and in each the games played
    // last first, as the library's list is)
    val played = classic.recent.map { it.console.short }.distinct()
    val lately = classic.recent.map { it.path }
    fun rank(i: Int) = if (i < 0) Int.MAX_VALUE else i
    classic.games
        .sortedWith(compareBy<RetroLibrary.Game>({ rank(played.indexOf(it.console.short)) }, { it.console.name }, { rank(lately.indexOf(it.path)) }))
        .forEach { g -> out += AnyGame("classic:${g.path}", g.name, Shelf.Classic, g.console.name, g.console.color, classic = g) }
    apps.forEach { a -> out += AnyGame("app:${a.packageName}", a.label, Shelf.Box, "On the box", Color(0xFF86FF6A), app = a) }
    return out
}

internal val PcBlue = Color(0xFF8AB4FF)

/** Where focus asked for the view to open (`--es allgames pc|classic|1`). */
@OptIn(ExperimentalTvMaterial3Api::class, androidx.compose.ui.ExperimentalComposeUiApi::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
internal fun AllGamesView(apps: List<InstalledApp>, startOn: Shelf = Shelf.All, onDone: () -> Unit) {
    val context = LocalContext.current
    val demo = OsGames.demo
    // The box's own games: games, not the apps that play them (RetroArch, Moonlight, Steam Link
    // are ways in, and their games are listed themselves)
    val ways = remember { OsGames.services.flatMap { it.packages }.toSet() }
    val boxGames = remember(apps) { apps.filter { it.packageName !in ways && OsGames.isGame(context, it.packageName) } }
    val pcLibrary = PcLibrary.now
    val classics = RetroLibrary.now
    val games = remember(pcLibrary, classics, boxGames) { allGames(pcLibrary, classics, boxGames) }
    var shelf by remember { mutableStateOf(startOn) }
    // On the All shelf, the games played last come first, wherever they play (as a console's home has them)
    val lately = remember(games) {
        val lastClassic = RetroLibrary.lastGame(context)?.path
        playedLately(games, classics.recent.map { it.path }, at = { g ->
            when {
                g.pc != null -> PcLibrary.playedAt(context, g.pc)
                g.classic != null -> if (g.classic.path == lastClassic) RetroLibrary.lastAt(context) else 0L
                g.app != null -> OsGames.playedAt(context, g.app.packageName)
                else -> 0L
            }
        })
    }
    // The screens kept from games: a first row of a few games goes on with their wall
    var captures by remember { mutableStateOf(emptyList<com.lumera.app.overlay.GameCapture.Capture>()) }
    LaunchedEffect(Unit) { captures = withContext(Dispatchers.IO) { (com.lumera.app.overlay.GameCapture.list(context, 600) + com.lumera.app.overlay.GameClips.list(context, 100)).sortedByDescending { it.at } } }
    var wall by remember { mutableStateOf(false) }
    if (wall) CaptureWall(captures, onDeleted = { c -> captures = captures - c }) { wall = false }
    // OK held on a cover: that game's own options, over the view
    var held by remember { mutableStateOf<AnyGame?>(null) }
    // The view's Search (the CI opens it typed: `--es allgames search:<typed>`)
    val askedSearch = remember { HomeGamesHook.allGames?.takeIf { it.startsWith("search") }?.substringAfter("search:", "") }
    var searching by remember { mutableStateOf(false) }
    // (a moment after the view: its window first, the search's over it)
    LaunchedEffect(Unit) { if (askedSearch != null) { delay(800); searching = true } }
    // The games marked Favourite in their options: their own group after Continue playing, on
    // every shelf (each shelf its own of them)
    val storedFavourites = remember(games) {
        OsGames.readFavourites(context).ifEmpty {
            // (the CI's stand-ins: two marked, so the group is in its shots)
            if (demo) games.filter { it.title == "Super Mario World" || it.title == "Hades II" }.map { it.key }.toSet() else emptySet()
        }
    }
    // (the stand-ins shown as marked in their options too)
    LaunchedEffect(storedFavourites) { if (demo && storedFavourites.isNotEmpty()) OsGames.showFavourites(storedFavourites) }
    // (taken in as the game's options close, not while they are up: the covers don't shift under them)
    var favouriteKeys by remember(storedFavourites) { mutableStateOf(storedFavourites) }
    val favouritesNow = OsGames.favouritesNow
    LaunchedEffect(held, favouritesNow) { if (held == null && favouritesNow != null) favouriteKeys = favouritesNow }
    val favourites = remember(games, favouriteKeys) { favouritesOf(games, favouriteKeys) }
    val shown = remember(games, shelf, lately, favourites) {
        if (shelf == Shelf.All) lately + favouritesRow(favourites) + games
        // (each shelf its own of the games played last and of the favourites, first; visual critic 3)
        else lately.filter { it.shelf == shelf } + favouritesRow(favourites.filter { it.shelf == shelf }) + games.filter { it.shelf == shelf }
    }
    // (games only: a PC's desktop and Big Picture are ways in, shown last on its shelf and not
    // counted, so the count is the one the Games tab's tile gives)
    val counts = remember(games) {
        val real = games.filter { !(it.pc?.isFrontEnd ?: false) }
        Shelf.entries.associateWith { s -> if (s == Shelf.All) real.size else real.count { it.shelf == s } }
    }
    var focused by remember { mutableStateOf<AnyGame?>(null) }
    // A game pressed: its channel, grown out of its cover ([GameChannel]); a PC's desktop and Big
    // Picture, which are ways in and no games, open at once
    var channel by remember { mutableStateOf<ChannelAsk?>(null) }
    fun press(g: AnyGame, at: androidx.compose.ui.geometry.Rect?, among: List<AnyGame>) {
        channel?.let { it.again = true; return }
        if (hasChannel(g)) channel = ChannelAsk(g, among, at, cover = true)
        else { play(context, g); searching = false; onDone() }
    }
    if (searching) GameSearch(
        games,
        typed = askedSearch.orEmpty(),
        onPlay = { g, at, found -> press(g, at, found) },
        onHold = { g -> held = g },
        onDone = { searching = false }
    )
    held?.let { h ->
        val close = { held = null }
        // (its channel opens and starts at once: the press is answered there, not by Home standing
        // bare until the game has come; the speed critic, round 27)
        val playIt = {
            held = null
            if (hasChannel(h)) channel = ChannelAsk(h, listOf(h), null, cover = true).also { it.again = true }
            else { play(context, h); onDone() }
        }
        when {
            h.classic != null -> ClassicOptions(h.classic, onPlay = playIt, onDone = close, onFresh = { held = null; channel = ChannelAsk(h, listOf(h), null, cover = true).also { it.fresh = true; it.again = true } })
            h.pc != null -> PcGameOptions(h.pc, onPlay = playIt, onDone = close)
            h.app != null -> GameOptions(h.app, onDone = close)
        }
    }

    // (after the search, so it stands over it)
    channel?.let { c -> GameChannel(c, onStarted = { channel = null; searching = false; onDone() }, onDone = { channel = null }) }
    // The focused game's theme and pictures made ready, so its channel opens with them
    GameAhead(focused?.let(::hasChannel) == true && channel == null, focused?.title, focused?.classic?.console?.short, focused?.classic)

    LaunchedEffect(Unit) {
        com.lumera.app.os.OsHealth.behind("the game view", Unit) {
            val pc = PcLibrary.load(context, freshMs = if (demo) 0L else 60_000L)
            val cl = RetroLibrary.load(context, freshMs = if (demo) 0L else 10 * 60_000L)
            Log.i(TAG, "open ${pc.games.size + cl.games.size + boxGames.size} games (pc ${pc.games.size}, classic ${cl.games.size}, box ${boxGames.size})")
            SteamArt.fetch(context, pc.games.map { it.title })
            RetroLibrary.fetchArt(context, cl.games.take(48))
        }
    }
    DisposableEffect(Unit) { onDispose { Log.i(TAG, "closed") } }
    // The PCs on the network: whether the one a game is on is awake, busy, or will be woken
    val finder = remember { PcFinder(context.applicationContext) }
    DisposableEffect(finder) {
        finder.start()
        onDispose { finder.stop() }
    }
    val pads = rememberPads()
    VeilsHome()

    Dialog(
        onDismissRequest = onDone,
        properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnBackPress = true, dismissOnClickOutside = false)
    ) {
        val view = LocalView.current
        val blur = with(androidx.compose.ui.platform.LocalDensity.current) { 40.dp.toPx() }
        DisposableEffect(view) {
            val window = (view.parent as? DialogWindowProvider)?.window
            window?.setDimAmount(0f)
            blurBehind(window, blur)
            onDispose { }
        }
        val rise = remember { Animatable(0f) }
        LaunchedEffect(Unit) { rise.animateTo(1f, tween(if (OsAccess.still) 160 else 240, easing = FastOutSlowInEasing)) }
        val told = remember { booleanArrayOf(false) }
        // The picture behind follows the focus a moment after it settles, so a run along a row
        // doesn't swap pictures at every cover
        var settled by remember { mutableStateOf<AnyGame?>(null) }
        LaunchedEffect(focused?.key) {
            val f = focused ?: return@LaunchedEffect
            if (settled != null) delay(160)
            settled = f
        }
        // (the first game shows with the focus itself, not a pass later)
        val hero = settled ?: focused
        // For the CI's pictures: said once the frame that shows the game has gone to the screen
        LaunchedEffect(hero?.key) {
            val g = hero ?: return@LaunchedEffect
            delay(if (OsAccess.still) 60 else 480)
            if (android.os.Build.VERSION.SDK_INT >= 30) {
                view.viewTreeObserver.registerFrameCommitCallback { Log.i(TAG, "showing ${g.title}") }
                view.invalidate()
            } else Log.i(TAG, "showing ${g.title}")
        }
        // (a game's options step in over Home alone: the view goes first, quickly, so its keys and
        // words never stand under the sheet's; round 46 caught two rows of hints over each other)
        val gone = held != null || searching
        val away by animateFloatAsState(if (gone) 0f else 1f, tween(if (gone) 120 else 260), label = "AllGamesAway")
        BoxWithConstraints(Modifier.fillMaxSize().graphicsLayer { alpha = away }.drawBehind {
            sheetNight(rise.value)
            if (!told[0] && rise.value >= 1f) { told[0] = true; Log.i(TAG, "drawn") }
        }) {
            // The game in focus, its own picture over the top: gone by the covers' first heading,
            // so the shelves and the covers stand on one backdrop (round 42: it ended in a hard
            // edge across the covers)
            // (round 47: 30 dp shorter with the words over it, so the next row's heading peeks)
            val heroHeight = maxHeight * 0.43f
            // (past the first shelf the picture and the words give their room to the boxes: one shelf at a time was
            // seen however many games there were; visual critic 19. By the row of the one in focus, never by how far
            // it is scrolled: the room it gives would scroll it back)
            val grid = rememberLazyGridState()
            var deep by remember { mutableStateOf(false) }
            LaunchedEffect(focused?.key) {
                val key = focused?.key ?: return@LaunchedEffect
                deep = androidx.compose.runtime.snapshotFlow { grid.layoutInfo.visibleItemsInfo.firstOrNull { it.key == key }?.row }.filterNotNull().first() > 1
            }
            val low = animateFloatAsState(if (deep) 1f else 0f, tween(if (OsAccess.still) 0 else 260, easing = FastOutSlowInEasing), label = "AllGamesLow")
            val lowLight = androidx.compose.animation.animateColorAsState(focused?.color?.let { ownLight(it, it) } ?: PcBlue, tween(320), label = "AllGamesLowLight")
            Crossfade(hero, animationSpec = tween(if (OsAccess.still) 0 else 420), label = "AllGamesHero", modifier = Modifier.fillMaxWidth().height(heroHeight).graphicsLayer { alpha = rise.value * (1f - low.value); if (!OsAccess.still) translationY = -24.dp.toPx() * low.value }) { g ->
                if (g != null) HeroPicture(g)
            }
            // (its light stays over the top)
            Box(Modifier.fillMaxSize().drawBehind {
                val k = low.value * rise.value
                if (k > 0f) drawRect(Brush.radialGradient(
                    0f to lowLight.value.copy(alpha = 0.3f * k), 0.5f to lowLight.value.copy(alpha = 0.1f * k), 1f to lowLight.value.copy(alpha = 0f), center = Offset(size.width * 0.72f, 0f), radius = size.width * 0.5f
                ))
            })
            Column(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        alpha = rise.value
                        if (!OsAccess.still) translationY = (1f - rise.value) * 18.dp.toPx()
                    }
            ) {
                // (Up from the covers lands on the shelf that is shown, not on the first one, which
                // would change the shelf just by passing)
                val pillFocus = remember { Shelf.entries.associateWith { FocusRequester() } }
                // (OK plays only from a cover: the hint goes while a shelf's name has the focus)
                var inCovers by remember { mutableStateOf(true) }
                // What the game in focus is, where it plays and what OK does
                // (round 47: 26 dp less, with the shelves' row 4 dp less, so the second row of
                // covers peeks at the foot and the view reads as one that goes on)
                // (round 48: the next row showed only its heading in All and Classic: 12 dp less again)
                // (round 52: its eyebrow stood at y 28 of 720, over the title-safe line: the words
                // 16 dp lower, the room taken from inside them, so the covers stay where they were)
                Box(Modifier.fillMaxWidth().layout { m, c ->
                    val tall = androidx.compose.ui.util.lerp(152.dp.toPx(), 72.dp.toPx(), low.value).toInt()
                    val p = m.measure(c.copy(minHeight = 152.dp.roundToPx(), maxHeight = 152.dp.roundToPx()))
                    layout(p.width, tall) { p.place(0, 0) }
                }.padding(start = Side, end = Side, top = 28.dp)) {
                    hero?.let { g -> Box(Modifier.graphicsLayer { alpha = (1f - 2f * low.value).coerceIn(0f, 1f) }) { HeroWords(g, finder.found.toList(), pads) } }
                    hero?.let { g ->
                        val facts = remember(g.key) { factsOf(context, g) }
                        Row(Modifier.height(34.dp).graphicsLayer { alpha = (2f * low.value - 1f).coerceIn(0f, 1f) }, verticalAlignment = Alignment.Bottom) {
                            BasicText(g.title, style = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = 24.sp, lineHeight = 28.sp, color = Color.White), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false).alignByBaseline())
                            Spacer(Modifier.width(16.dp))
                            BasicText(
                                listOf(g.pc?.pcName ?: g.classic?.console?.name ?: "On the box", facts).filter { it.isNotEmpty() }.joinToString("  \u00B7  "),
                                style = TextStyle(fontFamily = OutfitFamily, fontSize = 14.sp, color = Color.White.copy(alpha = 0.72f)), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.alignByBaseline()
                            )
                        }
                    }
                }
                // The shelves, and what the keys do
                Row(
                    Modifier.fillMaxWidth().padding(start = Side - 4.dp, end = Side).height(34.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Shelf.entries.forEach { s ->
                        val n = counts[s] ?: 0
                        if (s == Shelf.All || games.any { it.shelf == s }) {
                            ShelfPill(s.label, n, chosen = shelf == s, modifier = Modifier.focusRequester(pillFocus.getValue(s))) {
                                if (shelf != s) Log.i(TAG, "shelf ${s.name}")
                                shelf = s
                                inCovers = false
                            }
                            Spacer(Modifier.width(8.dp))
                        }
                    }
                    // (and Search, after the shelves: a game found by its name among hundreds;
                    // function critic 4)
                    SearchPill(Modifier.onFocusChanged { if (it.isFocused) inCovers = false }) {
                        Log.i(TAG, "search")
                        searching = true
                    }
                }
                // A PC that lists only its desktop and Big Picture so far: how its games get here
                if (shelf != Shelf.Classic && shelf != Shelf.Box && pcLibrary.games.isNotEmpty() && pcLibrary.games.all { it.isFrontEnd }) {
                    BasicText(
                        "Your PC shows only its desktop so far. Games you add to Apollo on the PC come here by themselves.",
                        style = TextStyle(fontFamily = OutfitFamily, fontSize = 13.sp, color = Color.White.copy(alpha = 0.72f)),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(start = Side, end = Side, top = 4.dp)
                    )
                }
                Spacer(Modifier.height(2.dp))
                // The covers, grouped by PC and by console
                val first = remember { FocusRequester() }
                var landed by remember { mutableStateOf(false) }
                FocusOnceShown(first) { landed }
                // (the cover in focus gone from the view, as a favourite taken off in its own group
                // is: the focus goes to the first cover, not nowhere)
                LaunchedEffect(favourites) {
                    if (landed && inCovers && focused != null && shown.none { it.key == focused?.key }) runCatching { first.requestFocus() }
                }
                // How wide a shelf is, with what each box keeps free round it
                val across = this@BoxWithConstraints.maxWidth - (Side - BoxSide) * 2
                // The focus on the wall at the first shelf's end, not on a game
                var wallOn by remember { mutableStateOf(false) }
                val landing = remember { FocusRequester() }
                val turned = channel?.turnedTo
                LaunchedEffect(shelf) { if (grid.firstVisibleItemIndex > 0) grid.scrollToItem(0) }
                // (the screens of the first shelf: as many as stand on it)
                val groups = remember(shown, shelf, across) {
                    val by = shown.groupBy { it.group }.mapValues { (k, l) -> if (k == LATELY) onOneShelf(l, across) else l }
                    // (round 50: on the Classic shelf, consoles of a few games each left most of
                    // every row empty: while none fills a row they flow together under one name,
                    // the game in focus saying its console over the top)
                    val consoles = by.filterKeys { it != FAVOURITES && it != LATELY }
                    // (and on the All shelf as well: eight consoles of a game or two each were eight shelves
                    // with nothing on them but their first end)
                    val old = consoles.filterValues { it.first().classic != null }
                    if ((shelf == Shelf.Classic || shelf == Shelf.All) && old.size > 1 && old.values.all { it.size < 6 }) LinkedHashMap<String, List<AnyGame>>().apply {
                        for ((k, l) in by) if (k !in old) put(k, l) else if (EVERY_CLASSIC !in this) put(EVERY_CLASSIC, old.values.flatten())
                    }
                    else by
                }
                // The wall of captures, on what the screens leave of the first shelf
                val wallWide = remember(groups, across) {
                    val first = groups.entries.firstOrNull()?.takeIf { it.key == LATELY } ?: return@remember 0.dp
                    first.value.fold(across) { left, g -> left - cellFor(screenSize(g).width) }.takeIf { it >= 150.dp } ?: 0.dp
                }
                val wallThere = wallWide > 0.dp && captures.size > 2
                // (the newest clip kept of each: its screen plays it where it stands)
                val clipOf = remember(captures) { captures.filter { it.clip }.groupBy { it.game }.mapValues { it.value.first() } }
                // (another game turned to in the channel: its own cover takes the focus behind it)
                val turnedKey = turned?.let { t -> groups.values.firstNotNullOfOrNull { l -> l.firstOrNull { it.own == t.own } }?.key }
                LaunchedEffect(turnedKey) {
                    if (turnedKey == null) return@LaunchedEffect
                    var at = 0
                    var found = false
                    for ((_, list) in groups) {
                        val i = list.indexOfFirst { it.key == turnedKey }
                        if (i >= 0) { at += 1 + i; found = true; break }
                        // (the group's name, its covers, and the wall where a short first row has it)
                        at += 1 + list.size + (if (at == 0 && wallThere) 1 else 0)
                    }
                    if (!found) return@LaunchedEffect
                    if (grid.layoutInfo.visibleItemsInfo.none { it.index == at }) grid.scrollToItem(at)
                    com.lumera.app.os.OsFocus.whenThere(landing)
                }
                // (every box in the shape it had, standing on a shelf ([BoxOnShelf]): in a 2:3 frame each,
                // the wide ones had bands of smeared colour over and under them; whole-OS round 69)
                // (a cover in focus stands where the first row does, its group's name above it, clear
                // of the foot where the next row's heads melt out: 6 of padding, the name's 28, 12 between)
                val density = androidx.compose.ui.platform.LocalDensity.current
                // The light on the shelf: it slides along under the box in focus, and takes that game's colour
                val pool = remember { Animatable(0f) }
                val poolColor = androidx.compose.animation.animateColorAsState(focused?.color?.let { ownLight(it, it) } ?: PcBlue, tween(260), label = "ShelfPool")
                val shelfLight = remember(groups) { HashMap<String, Color>().apply { for ((_, l) in groups) for (g in l) put(g.key, ownLight(g.color, g.color)) } }
                LaunchedEffect(focused?.key) {
                    val key = focused?.key ?: return@LaunchedEffect
                    androidx.compose.runtime.snapshotFlow { grid.layoutInfo.visibleItemsInfo.firstOrNull { it.key == key }?.let { it.offset.x + it.size.width / 2f } }.collect { x ->
                        x ?: return@collect
                        val to = x + with(density) { (Side - BoxSide).toPx() }
                        if (pool.value == 0f || OsAccess.still) pool.snapTo(to) else if (to != pool.targetValue) pool.animateTo(to, tween(220, easing = FastOutSlowInEasing))
                    }
                }
                val lead = with(androidx.compose.ui.platform.LocalDensity.current) { 46.dp.toPx() }
                val pivot = remember(lead) { LeadPivot(lead) }
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    if (shown.isEmpty()) {
                        EmptyShelf(shelf, Modifier.padding(start = Side, top = 24.dp))
                    } else androidx.compose.runtime.CompositionLocalProvider(androidx.compose.foundation.gestures.LocalBringIntoViewSpec provides pivot) {
                        LazyVerticalGrid(
                            // (columns of a few dp, so that each takes the width its box needs)
                            columns = GridCells.Fixed((across / CellUnit).toInt().coerceAtLeast(1)),
                            state = grid,
                            verticalArrangement = Arrangement.spacedBy(ShelfGap),
                            contentPadding = PaddingValues(start = Side - BoxSide, end = Side - BoxSide, top = 6.dp, bottom = 92.dp),
                            modifier = Modifier
                                .fillMaxSize()
                                .coversFade(topOn = { grid.canScrollBackward }, low = { low.value })
                                .drawWithContent {
                                    // (one glass for each row there is something on, in its first game's light)
                                    val info = grid.layoutInfo
                                    val at = focused?.key
                                    var last = Int.MIN_VALUE
                                    var burns = Float.NaN
                                    for (i in info.visibleItemsInfo) {
                                        val k = i.key as? String ?: continue
                                        if (k.startsWith("head:") || i.offset.y == last) continue
                                        last = i.offset.y
                                        val tall = if (k.startsWith("lately:") || k == "wall") PlayedRoom + PlayedTall else ShelfTall
                                        val lit = if (inCovers && !wallOn) info.visibleItemsInfo.firstOrNull { it.key == at && it.offset.y == i.offset.y } else null
                                        val y = (i.offset.y - info.viewportStartOffset).toFloat() + tall.toPx()
                                        if (lit != null) burns = y
                                        glassShelf(
                                            y, Side.toPx() - BoxSide.toPx(), size.width - Side.toPx() + BoxSide.toPx(),
                                            if (lit != null) poolColor.value else shelfLight[k] ?: PcBlue, lit?.let { pool.value }, 1f
                                        )
                                    }
                                    drawContent()
                                    if (!burns.isNaN()) shelfBurns(burns, Side.toPx() - BoxSide.toPx(), size.width - Side.toPx() + BoxSide.toPx(), poolColor.value, pool.value)
                                }
                                .focusProperties {
                                    enter = { first }
                                    exit = {
                                        when (it) {
                                            androidx.compose.ui.focus.FocusDirection.Up -> pillFocus.getValue(shelf)
                                            // (Right from the last cover of a short row found a pill further
                                            // right above it, and the shelf changed)
                                            androidx.compose.ui.focus.FocusDirection.Left, androidx.compose.ui.focus.FocusDirection.Right -> FocusRequester.Cancel
                                            else -> FocusRequester.Default
                                        }
                                    }
                                }
                                .focusGroup()
                        ) {
                            RetroLibrary.artCame
                            var index = 0
                            groups.forEach { (group, list) ->
                                item(key = "head:$group", span = { GridItemSpan(maxLineSpan) }, contentType = "head") {
                                    // (a group's name whole or not at all: visual critic 6 read the next
                                    // group's name cut through its letters by the foot's melt, so a name
                                    // reaching into it steps out instead)
                                    val footTop = with(androidx.compose.ui.platform.LocalDensity.current) { (FootMelt - 4.dp).toPx() }
                                    val under = with(androidx.compose.ui.platform.LocalDensity.current) { HeadUnder.toPx() }
                                    val inMelt by remember(group) {
                                        derivedStateOf {
                                            val info = grid.layoutInfo
                                            val me = info.visibleItemsInfo.firstOrNull { it.key == "head:$group" }
                                            me != null && me.offset.y + me.size.height - under > info.viewportEndOffset - footTop
                                        }
                                    }
                                    val showHead by animateFloatAsState(if (inMelt) 0f else 1f, tween(if (OsAccess.still) 0 else 160), label = "GroupHeadMelt")
                                    Box(Modifier.padding(start = BoxSide, bottom = HeadUnder).graphicsLayer { alpha = showHead }) {
                                        GroupHead(group, list.count { !(it.pc?.isFrontEnd ?: false) }, list.first(), list.mapNotNull { g -> g.pc?.takeIf { it.isFrontEnd }?.let { g.title } })
                                    }
                                }
                                val screen = group == LATELY
                                // (a shelf goes from edge to edge of the page: what a whole number of boxes leaves is
                                // shared between them; the first stands at its start, the last at its end)
                                val columns = (across / CellUnit).toInt().coerceAtLeast(1)
                                val wides = list.map { spanFor(if (screen) screenSize(it).width else standsAs(it).width).coerceAtMost(columns) }
                                val alone = group == groups.keys.first() && wallThere
                                val each = when {
                                    screen -> if (alone || list.size < 3) 0 else list.size
                                    wides.distinct().size == 1 -> (columns / wides[0]).takeIf { it in 2..list.size } ?: 0
                                    else -> 0
                                }
                                val more = if (each == 0) 0 else ((columns - wides.take(each).sum()) / each).coerceIn(0, 40)
                                list.forEachIndexed { n, g ->
                                    val i = index++
                                    val bias = if (each < 2) 0f else (n % each) / (each - 1f) * 2f - 1f
                                    item(key = g.key, span = { GridItemSpan((wides[n] + more).coerceAtMost(maxLineSpan)) }, contentType = if (screen) "screen" else "box") {
                                        val at = when {
                                            turned != null && g.key == turnedKey -> Modifier.focusRequester(landing)
                                            i == 0 -> Modifier.focusRequester(first)
                                            else -> Modifier
                                        }
                                        val placed: ((androidx.compose.ui.geometry.Rect) -> Unit)? = if (turned != null && g.key == turnedKey) { r -> channel?.land(turned, r) } else null
                                        val onFocus = {
                                            if (!landed) { landed = true }
                                            if (focused?.key != g.key) Log.i(TAG, "in focus ${g.title}")
                                            focused = g
                                            inCovers = true
                                            wallOn = false
                                        }
                                        val onHold = {
                                            Log.i(TAG, "options for ${g.title}")
                                            held = g
                                        }
                                        if (screen) PlayedScreen(g, at, waiting = i == 0 && !landed, onFocus, onPlay = { r -> press(g, r, shown) }, onHold, placed, bias, clipOf[g.title])
                                        else BoxOnShelf(
                                            g, at, waiting = i == 0 && !landed,
                                            // (a favourite starred where it stands, but not in its own row)
                                            starred = g.group != FAVOURITES && g.key in favouriteKeys,
                                            onFocus, onPlay = { r -> press(g, r, shown) }, onHold, placed, bias
                                        )
                                    }
                                }
                                if (group == groups.keys.first() && wallThere) item(key = "wall", span = { GridItemSpan((wallWide / CellUnit).toInt().coerceIn(1, maxLineSpan)) }, contentType = "wall") {
                                    WallCover(captures, wallWide - BoxSide * 2, onFocus = { wallOn = it }) { Log.i(TAG, "to the wall"); wall = true }
                                }
                            }
                        }
                    }
                    // Scrolled into the covers: the name of the group in focus stays pinned over
                    // them (its own heading may have gone up with the rows above)
                    val pinned = focused?.takeIf { inCovers && grid.canScrollBackward }?.let { f -> groups.entries.firstOrNull { e -> e.value.any { it.key == f.key } } }
                    if (pinned != null) Box(Modifier.align(Alignment.TopStart).padding(start = Side, end = Side, top = 6.dp)) {
                        GroupHead(pinned.key, pinned.value.count { !(it.pc?.isFrontEnd ?: false) }, pinned.value.first(), pinned.value.mapNotNull { g -> g.pc?.takeIf { it.isFrontEnd }?.let { g.title } })
                    }
                    // The next group's name under the covers, where the grid has it, drawn over the
                    // foot's melt: it says there is more below without a cut cover saying it
                    // (visual critic 9: nothing told that a shelf went on)
                    val clearOfKeys = with(androidx.compose.ui.platform.LocalDensity.current) { 70.dp.toPx() }
                    val meltTop = with(androidx.compose.ui.platform.LocalDensity.current) { (FootMelt - 4.dp).toPx() }
                    val headUnder = with(androidx.compose.ui.platform.LocalDensity.current) { HeadUnder.toPx() }
                    val nextHead by remember(grid) {
                        derivedStateOf {
                            val info = grid.layoutInfo
                            info.visibleItemsInfo.firstOrNull { i ->
                                val foot = i.offset.y + i.size.height - headUnder
                                (i.key as? String)?.startsWith("head:") == true && foot > info.viewportEndOffset - meltTop && foot <= info.viewportEndOffset - clearOfKeys
                            }?.let { (it.key as String).removePrefix("head:") to (it.offset.y - info.viewportStartOffset) }
                        }
                    }
                    nextHead?.let { (name, y) ->
                        groups[name]?.let { list ->
                            Box(Modifier.align(Alignment.TopStart).padding(start = Side, end = Side).graphicsLayer { translationY = y.toFloat(); alpha = 0.62f }) {
                                GroupHead(name, list.count { !(it.pc?.isFrontEnd ?: false) }, list.first(), list.mapNotNull { g -> g.pc?.takeIf { it.isFrontEnd }?.let { g.title } })
                            }
                        }
                    }
                    // The same shelf going on under this one: which games are next there
                    val goesOn by remember(grid, groups) {
                        derivedStateOf {
                            val info = grid.layoutInfo
                            val rows = info.visibleItemsInfo.filter { (it.key as? String)?.startsWith("head:") == false && it.key != "wall" }.groupBy { it.offset.y }.toSortedMap()
                            val whole = rows.entries.lastOrNull { (y, l) -> y + l.first().size.height <= info.viewportEndOffset - clearOfKeys } ?: return@derivedStateOf null
                            val next = rows.entries.firstOrNull { it.key > whole.key } ?: return@derivedStateOf null
                            val group = groups.entries.firstOrNull { e -> e.value.any { it.key == next.value.first().key } } ?: return@derivedStateOf null
                            if (group.value.none { it.key == whole.value.first().key }) return@derivedStateOf null
                            val from = group.value.indexOfFirst { it.key == next.value.first().key }
                            Triple(group.value.first(), group.value.drop(from), next.key - info.viewportStartOffset)
                        }
                    }
                    if (nextHead == null) goesOn?.let { (any, rest, y) ->
                        Row(Modifier.align(Alignment.TopStart).padding(start = Side, end = Side).height(28.dp).graphicsLayer { translationY = y.toFloat(); alpha = 0.62f * (1f - low.value) }, verticalAlignment = Alignment.Bottom) {
                            BasicText(if (any.shelf == Shelf.Pc) "More on ${any.group}" else "More", style = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = 16.sp, color = Color.White.copy(alpha = 0.92f)), maxLines = 1)
                            Spacer(Modifier.width(8.dp))
                            BasicText(rest.take(3).joinToString(", ") { it.title } + if (rest.size > 3) " and ${rest.size - 3} more" else "", style = TextStyle(fontFamily = OutfitFamily, fontSize = 13.sp, color = Color.White.copy(alpha = 0.6f)), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    // What the keys do: at the foot left, as on every sheet (round 42: they stood on
                    // the game's picture, up by the shelves)
                    Row(
                        Modifier
                            .align(Alignment.BottomStart)
                            // (on the sheet alone, the covers gone before them: a pool under them read as a smudge; whole-OS round 64)
                            // (the keys on the line every games sheet says them on: games critic round 2 found them 13 px lower here)
                            .padding(start = Side, bottom = 24.dp, top = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(26.dp)
                    ) {
                        if (inCovers && shown.isNotEmpty()) {
                            SheetHint("OK", "Open")
                            SheetHint("Hold OK", "Options")
                        }
                        SheetHint("Back", "Close")
                    }
                    // How the saves' copies go, where they are made by themselves: known without looking for it
                    val copied by androidx.compose.runtime.produceState<String?>(null) { value = withContext(Dispatchers.IO) { com.lumera.app.os.RetroStick.line(context) } }
                    if (shelf != Shelf.Pc) copied?.let { w ->
                        Row(Modifier.align(Alignment.BottomEnd).padding(end = Side, bottom = 24.dp), verticalAlignment = Alignment.CenterVertically) {
                            NeonGlyph(Glyph.Stick, Color.White.copy(alpha = 0.62f), Modifier.size(15.dp), plain = true)
                            Spacer(Modifier.width(8.dp))
                            BasicText(w, style = TextStyle(fontFamily = OutfitFamily, fontSize = 13.sp, color = Color.White.copy(alpha = 0.62f)), maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}

/**
 * Where the covers' grid brings a cover in focus: its top a fixed way under the grid's own, so its
 * group's name stays above it and the row below shows its heads, whichever way the focus came.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
internal class LeadPivot(private val lead: Float) : androidx.compose.foundation.gestures.BringIntoViewSpec {
    @Deprecated("", level = DeprecationLevel.HIDDEN)
    override val scrollAnimationSpec: androidx.compose.animation.core.AnimationSpec<Float>
        get() = androidx.compose.animation.core.spring(
            stiffness = com.lumera.app.ui.motion.Glide.stiffness(),
            dampingRatio = androidx.compose.animation.core.Spring.DampingRatioNoBouncy
        )

    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
        val delta = offset - lead
        return if (kotlin.math.abs(delta) < 1f) 0f else delta
    }
}

/**
 * The covers melt out under the shelves once the grid has scrolled, and into the foot, where the
 * key hints stand on the sheet itself.
 */
private fun Modifier.coversFade(topOn: () -> Boolean, /** 0..1: how far the picture has given its room to the boxes. */ low: () -> Float): Modifier =
    graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }
        .drawWithContent {
            drawContent()
            // (round 51: the row above the one in focus peeked out cut hard under the shelves;
            // scrolled, the band over the focused row is clear of covers, the group's name pinned
            // there instead, and the covers come in just over the focused row's rim)
            // (round 52: the row above still showed its rims at y 34 dp, 30% through the ramp:
            // clear down to 35.5 dp, the row above's foot being at 46 - 12, then in by 38, where
            // the focused cover's top stands at 1.08 times its size)
            val t = 44.dp.toPx()
            if (topOn()) drawRect(
                Brush.verticalGradient(0f to Color.Transparent, 0.807f to Color.Transparent, 0.864f to Color.Black, 1f to Color.Black, startY = 0f, endY = t),
                size = androidx.compose.ui.geometry.Size(size.width, t),
                blendMode = androidx.compose.ui.graphics.BlendMode.DstIn
            )
            // (gone by the band of the key hints: round 43's shots read the next group's name
            // through "OK Play")
            // (and the next row's tops with it, across the whole width: round 43 still saw them
            // as bright strips beside "Back Close"; clear just under the focused cover's rim)
            // (games critic round 3: the next row was cut hard just over the hints: it melts out
            // over 40 dp now, clear of the 46 dp band the hints stand in)
            // (whole-OS round 55: the next row's tops and their no-art plates still stood behind
            // "OK Play": the covers end 80 dp over the foot, melted out over 28 dp, so the next
            // group's name still peeks and the hints stand on the sheet alone)
            // (with the picture's room given to the boxes the next ones are seen: they sink into the night slowly there)
            val k = low()
            val f = androidx.compose.ui.util.lerp(FootMelt.toPx(), 148.dp.toPx(), k)
            drawRect(
                // (round 44: the next row's tops still showed faintly at the band's top: gone
                // within a few pixels of the focused cover's rim)
                Brush.verticalGradient(0f to Color.Black, androidx.compose.ui.util.lerp(0.12f, 0.2f, k) to Color.Black.copy(alpha = 0.6f), androidx.compose.ui.util.lerp(0.26f, 0.43f, k) to Color.Transparent, 1f to Color.Transparent, startY = size.height - f, endY = size.height),
                topLeft = Offset(0f, size.height - f),
                size = androidx.compose.ui.geometry.Size(size.width, f),
                blendMode = androidx.compose.ui.graphics.BlendMode.DstIn
            )
        }

/** The area every PC game's logo is drawn at in the hero (dp²), whatever its shape. */
private const val LOGO_AREA = 6_400f

/** How far over the grid's foot the covers start melting out (gone 28 dp further down). */
private val FootMelt = 108.dp

private const val TAG = "AllGames"

/** Starts [g] where it plays: on its PC through Moonlight, in RetroArch, or the app itself. */
/** Plays [g] wherever it plays (the OS search's games line). */
/** [g]'s own picture, the widest there is of it: a PC game's hero, an old game's own moment, else its box; an app's banner. */
internal suspend fun gamePicture(context: android.content.Context, g: AnyGame): ImageBitmap? = withContext(Dispatchers.IO) {
    when {
        g.pc != null -> steamFace(context, g.title)?.let { it.hero ?: it.cover }
        g.classic != null -> com.lumera.app.os.RetroLeft.known(g.classic)?.picture ?: runCatching { com.lumera.app.os.RetroLeft.fromBox(context, g.classic) }.getOrNull()?.picture ?: RetroLibrary.art(context, g.classic)
        g.app != null -> appArt(context, g.app.packageName)
        else -> null
    }
}

internal fun playGame(context: android.content.Context, g: AnyGame) = play(context, g)

/** [g]'s cover for a small mark (the OS search's games line): the PC game's, the classic box, the app's art. */
@Composable
internal fun rememberGameCover(g: AnyGame): ImageBitmap? {
    val context = LocalContext.current
    return when {
        g.pc != null -> rememberPcCover(g.pc)
        g.classic != null -> produceState(RetroLibrary.cachedArt(g.classic), g.key) {
            // (the new game's own box first: the state outlives a change of game)
            value = RetroLibrary.cachedArt(g.classic)
            if (value == null) value = withContext(Dispatchers.IO) { RetroLibrary.art(context, g.classic) }
        }.value
        g.app != null -> rememberAppArt(g.app.packageName)
        else -> null
    }
}

private fun play(context: android.content.Context, g: AnyGame) {
    Log.i(TAG, "play ${g.title} (${g.shelf.name})")
    when {
        g.pc != null -> PcLibrary.play(context, g.pc)
        g.classic != null -> RetroLibrary.play(context, g.classic)
        g.app != null -> HomeApps.open(context, g.app.packageName)
    }
}

/** A shelf's name and how many games it holds: a white plate in focus, the shown one marked in cyan. */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun ShelfPill(label: String, count: Int, chosen: Boolean, modifier: Modifier = Modifier, onFocus: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Surface(
        onClick = onFocus,
        modifier = modifier.height(32.dp).onFocusChanged {
            focused = it.isFocused
            if (it.isFocused) onFocus()
        },
        shape = ClickableSurfaceDefaults.shape(shape = RoundedCornerShape(16.dp)),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (chosen) OsChosen.copy(alpha = 0.18f) else Color.White.copy(alpha = 0.06f),
            contentColor = Color.White,
            focusedContainerColor = Color.White,
            focusedContentColor = Color(0xFF0A1022),
            pressedContainerColor = Color.White,
            pressedContentColor = Color(0xFF0A1022)
        )
    ) {
        // (the ink from the plate's own content colour, so words and plate change in the same frame)
        val ink = androidx.tv.material3.LocalContentColor.current
        Row(Modifier.fillMaxHeight().padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            BasicText(label, style = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = 14.sp, color = ink))
            Spacer(Modifier.width(7.dp))
            BasicText(
                count.toString(),
                style = TextStyle(fontFamily = OutfitFamily, fontSize = 13.sp, color = if (focused) ink.copy(alpha = 0.6f) else if (chosen) OsChosen else ink.copy(alpha = 0.56f))
            )
        }
    }
}

/** Search, at the end of the shelves: a pill as theirs, with the glass's mark, that opens on OK (not on focus). */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun SearchPill(modifier: Modifier, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        modifier = modifier.height(32.dp),
        shape = ClickableSurfaceDefaults.shape(shape = RoundedCornerShape(16.dp)),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.White.copy(alpha = 0.06f),
            contentColor = Color.White,
            focusedContainerColor = Color.White,
            focusedContentColor = Color(0xFF0A1022),
            pressedContainerColor = Color.White,
            pressedContentColor = Color(0xFF0A1022)
        )
    ) {
        val ink = androidx.tv.material3.LocalContentColor.current
        Row(Modifier.fillMaxHeight().padding(start = 12.dp, end = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            NeonGlyph(Glyph.Search, ink, Modifier.size(15.dp), plain = true)
            Spacer(Modifier.width(7.dp))
            BasicText("Search", style = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = 14.sp, color = ink))
        }
    }
}

/** A group's name over its covers: the PC ("On Gaming PC") or the console, and how many. */
@Composable
private fun GroupHead(group: String, count: Int, any: AnyGame, waysIn: List<String> = emptyList()) {
    val name = when {
        group == LATELY || group == FAVOURITES -> group
        any.shelf == Shelf.Pc -> "On $group"
        else -> group
    }
    // (no dot before it: the shelf under it has its light)
    Row(Modifier.fillMaxWidth().height(28.dp), verticalAlignment = Alignment.Bottom) {
        BasicText(name, style = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = 16.sp, color = Color.White.copy(alpha = 0.92f)))
        Spacer(Modifier.width(8.dp))
        // (a PC's desktop and Big Picture are on its shelf, last, but no games: named after the
        // count, so the count and the tiles agree; visual critic games round 2)
        if (count > 0) BasicText(
            (if (count == 1) "1 game" else "$count games") + if (waysIn.isEmpty()) "" else " · " + waysIn.joinToString(" and "),
            style = TextStyle(fontFamily = OutfitFamily, fontSize = 13.sp, color = Color.White.copy(alpha = 0.6f))
        )
    }
}

/** What a shelf with nothing on it says, and how games get there. */
@Composable
private fun EmptyShelf(shelf: Shelf, modifier: Modifier) {
    val (title, line) = when (shelf) {
        Shelf.Pc -> "No PC games yet" to "Pair your PC in Moonlight once (Games › Play from your PC). Its games show here by themselves."
        Shelf.Classic -> "No classic games yet" to "Send games from a phone, a computer or a USB stick (Games › Add games). Their boxes come by themselves."
        Shelf.Box -> "No games on the box" to "Games installed from the Play Store show here."
        Shelf.All -> "No games yet" to "Pair your PC, or add classic games from a phone, a computer or a USB stick."
    }
    Column(modifier.widthIn(max = 520.dp)) {
        BasicText(title, style = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = 20.sp, color = Color.White))
        Spacer(Modifier.height(6.dp))
        BasicText(line, style = TextStyle(fontFamily = OutfitFamily, fontSize = 14.sp, lineHeight = 20.sp, color = Color.White.copy(alpha = 0.72f), lineBreak = androidx.compose.ui.text.style.LineBreak.Paragraph))
    }
}

// ---------------------------------------------------------------------------------------------
// Art

/** A PC game's Steam art as soon as it is kept, or null. */
@Composable
internal fun rememberSteamArt(title: String): Triple<ImageBitmap?, ImageBitmap?, ImageBitmap?> {
    val face = rememberSteamFace(title) ?: return Triple(null, null, null)
    return Triple(face.cover, face.hero, face.logo)
}

/** A PC game's pictures, read once for everyone who draws them, and the light its wide one throws. */
internal class SteamFace(val cover: ImageBitmap?, val hero: ImageBitmap?, val logo: ImageBitmap?, val light: Color?) {
    val bytes get() = listOfNotNull(cover, hero, logo).sumOf { it.width * it.height * 4 }
}

@Composable
internal fun rememberSteamFace(title: String): SteamFace? {
    val context = LocalContext.current
    val came = SteamArt.came
    return produceState(steamFaces.get(title), title, came) {
        value = steamFaces.get(title)
        value = steamFace(context, title)
    }.value
}

/** [title]'s pictures, from memory or the box (never the network); null where none are kept yet. */
internal suspend fun steamFace(context: android.content.Context, title: String): SteamFace? = withContext(Dispatchers.IO) {
    // (the channel's three readers ask at once: the first reads, the others take what it read)
    steamGate.withLock {
        // (a picture of one's own stands before Steam's, also for a game Steam has none of)
        val a = SteamArt.cached(context, title)
        val ownHero = GameFaces.file(context, title, GameFaces.Slot.Picture)
        val ownCover = GameFaces.file(context, title, GameFaces.Slot.Cover)
        val coverFile = ownCover ?: a?.cover
        // (no art of it anywhere: the last screen kept from it)
        val heroFile = ownHero ?: a?.hero ?: LastKept.file(context, title)
        val kept = steamFaces.get(title)
        if (kept != null && (kept.cover != null || coverFile == null) && (kept.hero != null || heroFile == null) && (kept.logo != null || a?.logo == null)) return@withLock kept
        val hero = kept?.hero ?: heroFile?.let(::decode)
        SteamFace(kept?.cover ?: coverFile?.let(::decode), hero, kept?.logo ?: a?.logo?.let(::decode), kept?.light ?: hero?.let(::lightIn))
            .takeIf { it.bytes > 0 }?.also { steamFaces.put(title, it) }
    }
}

/** [title]'s pictures changed ([GameFaces]): read again here, so those shown change once, straight to the new ones. Never on the main thread. */
internal fun steamFaceChanged(context: android.content.Context, title: String) {
    val was = steamFaces.remove(title)
    val cover = steamCovers.remove(title)
    if (was != null) kotlinx.coroutines.runBlocking { steamFace(context, title) }
    if (cover != null || was != null) steamCover(context, title)
}

private val steamGate = kotlinx.coroutines.sync.Mutex()

/** The game shown and those beside it. */
private val steamFaces = object : android.util.LruCache<String, SteamFace>(64 shl 20) {
    override fun sizeOf(key: String, value: SteamFace) = value.bytes.coerceAtLeast(1)
}.also { com.lumera.app.os.OsMemory.keep(it) }

/** Steam's cover alone (the covers' grid). */
@Composable
internal fun rememberSteamCover(title: String): ImageBitmap? {
    val context = LocalContext.current
    val came = SteamArt.came
    return produceState<ImageBitmap?>(steamCovers.get(title), title, came) {
        // (the new title's own first: the state outlives a change of game)
        value = steamCovers.get(title)
        if (value == null) value = withContext(Dispatchers.IO) { steamCover(context, title) }
    }.value
}

private fun steamCover(context: android.content.Context, title: String): ImageBitmap? =
    (GameFaces.file(context, title, GameFaces.Slot.Cover) ?: SteamArt.cached(context, title)?.cover)?.let(::decode)?.also { steamCovers.put(title, it) }

private val steamCovers = object : android.util.LruCache<String, ImageBitmap>(40 shl 20) {
    override fun sizeOf(key: String, value: ImageBitmap) = value.width * value.height * 4
}.also { com.lumera.app.os.OsMemory.keep(it) }

private fun decode(f: java.io.File): ImageBitmap? =
    runCatching { android.graphics.BitmapFactory.decodeFile(f.path)?.asImageBitmap() }.getOrNull()

/** Moonlight's own box art for a PC game (Sunshine's), or null. */
@Composable
private fun rememberMoonlightArt(g: PcLibrary.Game): ImageBitmap? =
    produceState<ImageBitmap?>(null, g.key) { value = withContext(Dispatchers.IO) { g.boxArt?.let(::decode) } }.value

/** An app's banner, or its icon. Not on the main thread. */
internal fun appArt(context: android.content.Context, pkg: String): ImageBitmap? =
    runCatching {
        val pm = context.packageManager
        val d = pm.getApplicationBanner(pkg) ?: pm.getApplicationIcon(pkg)
        val w = d.intrinsicWidth.takeIf { it > 0 } ?: 320
        val h = d.intrinsicHeight.takeIf { it > 0 } ?: 180
        val b = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888)
        val c = android.graphics.Canvas(b)
        d.setBounds(0, 0, w, h)
        d.draw(c)
        b.asImageBitmap()
    }.getOrNull()

/** An app's own banner (else its icon), for a game on the box. */
@Composable
private fun rememberAppArt(pkg: String): ImageBitmap? {
    val context = LocalContext.current
    return produceState<ImageBitmap?>(null, pkg) {
        value = withContext(Dispatchers.IO) {
            appArt(context, pkg)
        }
    }.value
}

/** A PC game's cover: Steam's by its name, else the one Moonlight keeps, or null. */
@Composable
internal fun rememberPcCover(g: PcLibrary.Game): ImageBitmap? = rememberSteamCover(g.title) ?: rememberMoonlightArt(g)

/** The cover of [g]: Steam's, Moonlight's, the classic game's box, the app's banner, or null. */
@Composable
internal fun rememberCover(g: AnyGame): ImageBitmap? = when {
    g.pc != null -> rememberPcCover(g.pc)
    g.classic != null -> rememberClassicArt(g.classic)
    g.app != null -> rememberAppArt(g.app.packageName)
    else -> null
}

// ---------------------------------------------------------------------------------------------
// The game in focus

/**
 * The picture behind the game in focus: a PC game's wide hero; else its cover, large, in its own
 * light. It goes into the sheet with its night: whole down to the shelves, gone by the covers'
 * first heading (no edge across them).
 */
@Composable
private fun HeroPicture(g: AnyGame) {
    val steam = if (g.pc != null) rememberSteamArt(g.title) else Triple(null, null, null)
    val wide = steam.second
    val cover = rememberCover(g)
    // A classic game's own moment (a frame of play, else its title screen), wide over the right
    val scene = g.classic?.let { rememberGameScene(it) }
    val lately = g.group == LATELY && g.classic != null
    Box(Modifier.fillMaxSize()) {
    Box(
        Modifier
            .fillMaxSize()
            .graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                drawRect(
                    Brush.verticalGradient(0f to Color.Black, 0.68f to Color.Black, 0.86f to Color.Black.copy(alpha = 0.4f), 1f to Color.Transparent),
                    blendMode = androidx.compose.ui.graphics.BlendMode.DstIn
                )
            }
    ) {
        if (wide != null) {
            Image(
                wide, null, contentScale = ContentScale.Crop, alignment = Alignment.TopCenter,
                modifier = Modifier.fillMaxSize()
                    .graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }
                    .drawWithContent { drawContent(); intoNight(1f, 0.24f, 0.6f, lean = 0.16f) }
            )
        } else if (scene != null || lately) {
            // The light of its own screen, which stands whole over it (below): drawn up over the whole top its
            // few hundred lines were blocks as large as the words (visual critic 17)
            val light = remember(scene, g.color) { scene?.let(::lightIn)?.let { com.lumera.app.os.glowOf(it, it) } ?: com.lumera.app.os.glowOf(g.color, g.color) }
            Box(Modifier.fillMaxSize().drawBehind {
                drawRect(Brush.radialGradient(
                    0f to light.copy(alpha = 0.46f), 0.4f to light.copy(alpha = 0.2f), 0.74f to light.copy(alpha = 0.05f), 1f to light.copy(alpha = 0f),
                    center = Offset(size.width - Side.toPx() - 100.dp.toPx(), 104.dp.toPx()), radius = size.width * 0.52f
                ))
            })
        } else {
            // The game's own light: its colour (or its cover's) glowing from the right
            Box(
                Modifier.fillMaxSize().drawBehind {
                    drawRect(
                        Brush.radialGradient(
                            // (through the OS's one floor for colour on the night: a gold glow
                            // went brown there, round 46)
                            0f to com.lumera.app.os.glowOf(g.color, g.color).copy(alpha = 0.34f),
                            0.55f to com.lumera.app.os.glowOf(g.color, g.color).copy(alpha = 0.12f),
                            1f to Color.Transparent,
                            center = Offset(size.width * 0.74f, size.height * 0.42f),
                            radius = size.width * 0.5f
                        )
                    )
                }
            )
            if (cover != null) {
                // (blurred where the box can, a soft field of the cover's own colours)
                Image(
                    cover, null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { alpha = 0.6f }
                        .then(if (android.os.Build.VERSION.SDK_INT >= 31) Modifier.blurSoft() else Modifier.graphicsLayer { alpha = 0.18f })
                )
                // (the box itself isn't drawn here: it stands in the grid right under it, and twice it
                // read as a fault; whole-OS round 61)
            } else g.classic?.let { c ->
                // (no box, no scene anywhere: a soft field of the console's colour over the right
                // and its plain cover standing where a box would, as in the grid below; the large
                // faint console letters read as a placeholder: games visual critic 7, whole-OS 58)
                val ink = com.lumera.app.os.glowOf(g.color, g.color)
                Box(
                    Modifier.fillMaxSize().drawBehind {
                        drawRect(
                            Brush.radialGradient(
                                0f to ink.copy(alpha = 0.22f),
                                0.55f to ink.copy(alpha = 0.08f),
                                1f to Color.Transparent,
                                center = Offset(size.width * 0.82f, size.height * 0.32f),
                                radius = size.width * 0.42f
                            )
                        )
                    }
                )
            }
        }
        // Night from the left behind the words (a bright picture would take them: round 42), and
        // a little from the top
        Box(
            Modifier.fillMaxSize().drawBehind {
                // (the picture's own colour taken out under the words first, so a bright yellow
                // goes to navy there and never to olive: round 44 still read olive, 50,50,14,
                // behind Cyberpunk's logo)
                // (a PC game's has gone into the night there by itself, [intoNight])
                if (wide == null) drawRect(
                    Brush.horizontalGradient(0f to NightBlue, 0.42f to NightBlue, 0.78f to Color.Transparent),
                    blendMode = androidx.compose.ui.graphics.BlendMode.Color
                )
                if (wide == null) drawRect(
                    Brush.horizontalGradient(
                        0f to Night.copy(alpha = 0.92f),
                        0.3f to Night.copy(alpha = 0.76f),
                        0.56f to Night.copy(alpha = 0.36f),
                        0.8f to Color.Transparent
                    )
                )
                drawRect(Brush.verticalGradient(0f to Night.copy(alpha = 0.3f), 0.22f to Color.Transparent))
                // and the picture going to night itself as it fades, so a bright one never passes
                // through a muddy mix of its colour and the sheet's (round 43: Cyberpunk's yellow
                // went olive on its way out)
                drawRect(Brush.verticalGradient(0.5f to Color.Transparent, 0.9f to Night.copy(alpha = 0.8f), startY = 0f, endY = size.height))
            }
        )
    }
    if (wide == null && lately) {
        // (its screen stands on the shelf right under: up here its box, turned a little, as in its channel)
        val context = LocalContext.current
        val light = com.lumera.app.os.glowOf(g.color, g.color)
        (cover ?: rememberOwnBox(context, g))?.let { GameBox(it, light, { -24f }, { 0.3f }, Modifier.align(Alignment.TopEnd).padding(end = Side, top = 34.dp).size(250.dp, 138.dp)) }
    } else if (wide == null && scene != null) {
        val light = remember(scene, g.color) { lightIn(scene)?.let { com.lumera.app.os.glowOf(it, it) } ?: g.color }
        GameScreen(scene, light, beat = { 0f }, lit = { 0.7f }, aspect = shapeOf(scene, g), modifier = Modifier.align(Alignment.TopEnd).padding(end = Side, top = 28.dp).height(150.dp))
    }
    }
}

/** A soft blur (Android 12 and later). */
private fun Modifier.blurSoft(): Modifier = this.blur(56.dp)

private val Night = Color(0xFF050A1A)
private val NightBlue = Color(0xFF0B1A30)

/** The hero's words keep a soft shadow: they may lie on any picture. */
private val OnPicture = androidx.compose.ui.graphics.Shadow(Color(0xB0000000), blurRadius = 12f)

/** "Played today", "Played yesterday", "Played 3 days ago", "Played 2 weeks ago"; null for never (0). */
internal fun playedWords(at: Long, now: Long = System.currentTimeMillis()): String? {
    if (at <= 0L) return null
    val days = ((now - at) / 86_400_000L).toInt()
    return when {
        days <= 0 -> "Played today"
        days == 1 -> "Played yesterday"
        days < 7 -> "Played $days days ago"
        days < 14 -> "Played a week ago"
        days < 60 -> "Played ${days / 7} weeks ago"
        else -> "Played a while ago"
    }
}

/** What is known of [g], on one line: when it was played, its picture, that it goes on where it was left. */
internal fun factsOf(context: android.content.Context, g: AnyGame, saves: Boolean = true): String = when {
    g.pc != null -> listOfNotNull(playedWords(PcLibrary.playedAt(context, g.pc)) ?: "Not played from here yet", "In HDR".takeIf { g.pc.hdr })
    g.classic != null -> listOfNotNull(
        // (its own time this week, kept per game, else when it was last played)
        (if (OsGames.demo) null else OsGames.playLine(context, OsGames.classicKey(g.classic.path)))
            ?: playedWords(if (RetroLibrary.lastGame(context)?.path == g.classic.path) RetroLibrary.lastAt(context) else 0L),
        // (RetroArch's moment kept as it is left; Dolphin keeps only the game's own saves)
        "Picks up where you left it".takeIf { saves && RetroLibrary.ownEngine(g.classic.console.short) == null }
    )
    g.app != null -> listOfNotNull(OsGames.playLine(context, g.app.packageName))
    else -> emptyList()
}.joinToString("  \u00B7  ")

/**
 * The game in focus in words: where it plays, its logo or name, what OK does and the controllers
 * it will play with, and a line of what is known of it (when it was played, HDR, its save).
 */
@Composable
private fun HeroWords(g: AnyGame, pcs: List<PcFinder.Pc>, pads: List<OsGames.Pad>) {
    val context = LocalContext.current
    val logo = if (g.pc != null) rememberSteamArt(g.title).third else null
    val (where, does) = when {
        g.pc != null -> {
            val pc = pcs.firstOrNull { it.name.equals(g.pc.pcName, ignoreCase = true) }
            val state = when {
                pc == null -> "asleep, wakes as it starts"
                pc.state == PcFinder.Pc.State.Playing -> pc.game?.let { "playing $it" } ?: "in a game"
                else -> "ready"
            }
            "${g.pc.pcName.uppercase()} · ${state.uppercase()}" to "Starts on ${g.pc.pcName} and plays here"
        }
        g.classic != null -> g.classic.console.name.uppercase() to "Plays here on the box"
        else -> "ON THE BOX" to "Opens the game"
    }
    val facts = remember(g.key) { factsOf(context, g) }
    val words = TextStyle(fontFamily = OutfitFamily, fontSize = 15.sp, color = Color.White.copy(alpha = 0.9f), shadow = OnPicture)
    Column(Modifier.fillMaxSize()) {
        BasicText(
            where,
            style = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = 12.sp, letterSpacing = 1.2.sp, color = lerp(g.color, Color.White, 0.45f), shadow = OnPicture),
            maxLines = 1
        )
        Spacer(Modifier.height(2.dp))
        // (every logo in the one box on the keyline, cut to its ink when it was kept: Steam's
        // float in a clear field and came out small and uneven, round 42)
        Box(Modifier.height(58.dp).width(340.dp), contentAlignment = Alignment.CenterStart) {
            if (logo != null) {
                // (clear of the eyebrow above and the line under it: a logo cut to its ink ran
                // the box's full height, 8 px under the eyebrow; games visual critic 5)
                // (one weight for every logo: sized by its area, not fitted to the box, so a wide
                // word mark no longer stands twice the size of a square one; whole-OS round 58,
                // 4k-74)
                val aspect = (logo.width / logo.height.toFloat()).coerceIn(0.5f, 12f)
                // (a square mark may stand taller, to 52 of the box's 58 dp, and the wide ones
                // a little smaller: games visual critic 8 still read Baldur's Gate 3 at half
                // Cyberpunk's weight, held to 46 dp high)
                // (48 dp at most and standing on the box's foot, so every mark keeps one line
                // under it and room under the eyebrow: games visual critic 9 read Baldur's Gate 3
                // 8 px under the eyebrow at 52 dp, centred)
                val tall = kotlin.math.sqrt(LOGO_AREA / aspect).coerceAtMost(48f)
                val across = (tall * aspect).coerceAtMost(340f)
                Image(logo, g.title, contentScale = ContentScale.Fit, alignment = Alignment.BottomStart, modifier = Modifier.align(Alignment.BottomStart).padding(bottom = 2.dp).size(across.dp, (across / aspect).dp))
            } else {
                BasicText(
                    g.title,
                    style = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = 28.sp, lineHeight = 29.sp, color = Color.White, shadow = OnPicture),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Spacer(Modifier.height(4.dp))
        // (one line under the name: what is known of it, else what OK does; four stacked lines read as
        // a form; whole-OS round 64)
        // (kept off the hero's art at the right: a PC game's longer line names one controller,
        // games critic round 3 found two running into Hades II's picture)
        Row(Modifier.widthIn(max = 540.dp), verticalAlignment = Alignment.CenterVertically) {
            BasicText(facts.ifEmpty { does }, style = words, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
            if (pads.isNotEmpty()) {
                Spacer(Modifier.width(16.dp))
                Box(Modifier.size(3.dp).clip(RoundedCornerShape(2.dp)).background(Color.White.copy(alpha = 0.5f)))
                Spacer(Modifier.width(16.dp))
                // The controllers it will play with, as they are now (by their short names, as
                // the Games tab says them)
                // (one for every game, the classic one's scene comes in as far left; games critic 4)
                pads.take(1).forEachIndexed { i, p ->
                    if (i > 0) Spacer(Modifier.width(16.dp))
                    BasicText(OsGames.shortName(p), style = words, maxLines = 1)
                    p.battery?.let { b ->
                        Spacer(Modifier.width(7.dp))
                        BatteryMark(b, p.charging)
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// A cover

internal const val CoverShape = 2f / 3f

/** The shelves' columns: a box takes as many of them as it is wide. */
internal val CellUnit = 2.dp
internal fun spanFor(wide: androidx.compose.ui.unit.Dp): Int = kotlin.math.ceil((wide + BoxSide * 2) / CellUnit).toInt()
internal fun cellFor(wide: androidx.compose.ui.unit.Dp) = CellUnit * spanFor(wide)

/** The gap between two covers across the search's grid. */
internal val CoverGap = 18.dp

/**
 * A game's cover in the grid (2:3, as Steam's covers are: round 42 had them cut to 3:4, their
 * lettering at the edges): its art, lifted with a white rim in focus. Art of another shape (a
 * Super Nintendo box is wide) stands whole on a dimmed field of itself; a game with no art yet has
 * a plain cover in its colour with its name.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun Cover(g: AnyGame, wide: Boolean, modifier: Modifier, waiting: Boolean, onFocus: () -> Unit, onPlay: (androidx.compose.ui.geometry.Rect?) -> Unit, onHold: () -> Unit, named: Boolean = true, starred: Boolean = false) {
    var focused by remember { mutableStateOf(false) }
    val lit by animateFloatAsState(if (focused || waiting) 1f else 0f, tween(if (focused || waiting) 180 else 240), label = "CoverLit")
    val art = rememberCover(g)
    val shape = RoundedCornerShape(10.dp)
    // (a wide box spans two columns and the gap between them, at one column's 2:3 height)
    val gap = with(androidx.compose.ui.platform.LocalDensity.current) { CoverGap.toPx() }
    var cellShape by remember { mutableStateOf(CoverShape) }
    // (where it stands as it is pressed: its channel grows out of it)
    val place = remember { arrayOfNulls<androidx.compose.ui.layout.LayoutCoordinates>(1) }
    Surface(
        onClick = { onPlay(place[0]?.takeIf { it.isAttached }?.boundsInWindow()) },
        onLongClick = onHold,
        modifier = modifier
            .onPlaced { place[0] = it }
            .fillMaxWidth()
            .then(
                if (!wide) Modifier.aspectRatio(CoverShape)
                else Modifier.layout { m, c ->
                    val w = c.maxWidth
                    val h = (((w - gap) / 2f) / CoverShape).toInt().coerceAtLeast(1)
                    cellShape = w / h.toFloat()
                    val p = m.measure(androidx.compose.ui.unit.Constraints.fixed(w, h))
                    layout(w, h) { p.place(0, 0) }
                }
            )
            .onFocusChanged {
                focused = it.isFocused
                if (it.isFocused) onFocus()
            },
        shape = ClickableSurfaceDefaults.shape(shape = shape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = if (OsAccess.still) 1f else 1.08f, pressedScale = 0.97f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.Transparent, contentColor = Color.White,
            focusedContainerColor = Color.Transparent, focusedContentColor = Color.White,
            pressedContainerColor = Color.Transparent, pressedContentColor = Color.White
        )
    ) {
        // (a PC's way in, its desktop or Big Picture, isn't a game: a light of its own and its
        // own tag, so it never reads as a game with no art; games critic round 3)
        val wayIn = g.pc?.isFrontEnd == true
        CoverFace(
            color = if (wayIn) Color(0xFF8E7CFF) else g.color,
            art = art,
            tag = when {
                g.classic != null -> cartridgeTag(g.classic.console)
                // (a way in says PC too, told by its light and its mark: whole-OS round 55 read
                // two labels for one PC)
                g.pc != null -> "PC"
                else -> "GAME"
            },
            glyph = when {
                g.pc?.isFrontEnd == true -> if (g.title.contains("desktop", ignoreCase = true)) Glyph.Pc else Glyph.TvScreen
                g.classic != null -> consoleGlyph(g.classic.console)
                else -> Glyph.Gamepad
            },
            // (left off where the name is written under the cover, the search's: games critic 4
            // read "Mario Kart 64" twice)
            title = if (named) g.title else "",
            lit = lit,
            stands = true,
            frame = if (wide) cellShape else CoverShape,
            modifier = Modifier.fillMaxSize()
        )
        // A favourite: a small star in the cover's top corner, on a disc of night so it reads
        // over any box (the Favourites row is kept for three or more)
        if (starred) Box(
            Modifier
                .align(Alignment.TopEnd)
                .padding(top = 7.dp, end = 7.dp)
                .size(24.dp)
                .background(Night.copy(alpha = 0.78f), androidx.compose.foundation.shape.CircleShape),
            contentAlignment = Alignment.Center
        ) {
            NeonGlyph(Glyph.Star, Color(0xFFFFD36B), Modifier.size(14.dp), plain = true)
        }
    }
}

/** [title] with its last space unbreakable when the last word is three letters or fewer ("Mario Kart 64"). */
/**
 * A console's colour as it may be thinned or darkened over the night: a yellow (Game Boy Color's
 * gold) taken down toward navy goes olive (round 45, 4k-76/4k-79), so yellows turn to amber first,
 * as real gold does in its shade, and stay full of colour. Other colours are left as they are.
 */
internal fun shadeOf(c: Color): Color {
    val hsv = FloatArray(3)
    android.graphics.Color.RGBToHSV((c.red * 255).toInt(), (c.green * 255).toInt(), (c.blue * 255).toInt(), hsv)
    if (hsv[1] < 0.2f || hsv[0] !in 34f..74f) return c
    hsv[0] = 28f + (hsv[0] - 34f) * 0.12f
    hsv[1] = hsv[1].coerceAtLeast(0.76f)
    return Color(android.graphics.Color.HSVToColor(hsv)).copy(alpha = c.alpha)
}

/** The colours of [art] for a [frame] ([coloursOf]), made off the main thread, and once for each picture: null until then. */
@Composable
internal fun rememberColoursOf(art: ImageBitmap, frame: Float = CoverShape): ImageBitmap? {
    // (a state of its own for each picture: kept from the one before, a cover stood in another's colours
    // for a frame or three; speed critic, round 31)
    return androidx.compose.runtime.key(art, frame) {
        val field by androidx.compose.runtime.produceState(ColoursKept.of(art, frame)) {
            value = ColoursKept.of(art, frame) ?: kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { runCatching { coloursOf(art, frame) }.getOrNull() }?.also { ColoursKept.keep(art, frame, it) }
        }
        field
    }
}

private object ColoursKept {
    private val kept = java.util.WeakHashMap<android.graphics.Bitmap, HashMap<Float, ImageBitmap>>()
    fun of(art: ImageBitmap, frame: Float): ImageBitmap? = synchronized(kept) { kept[art.asAndroidBitmap()]?.get(frame) }
    fun keep(art: ImageBitmap, frame: Float, field: ImageBitmap) = synchronized(kept) { kept.getOrPut(art.asAndroidBitmap()) { HashMap() }[frame] = field }
}

/**
 * A picture's colours without its shapes, to fill round a box of another shape: taken down to
 * 3 x 4 and drawn back up in steps, smoothly (a blur would need Android 12, and is dearer).
 */
internal fun coloursOf(art: ImageBitmap, frame: Float = CoverShape): ImageBitmap {
    var w = 3
    var h = 4
    // (the box's own middle, cut to the cover's shape, softened by scaling down and up: the
    // field goes on from the box's own colours above and below it, as a blurred copy would;
    // games visual critic 7 read the whole box squashed and darkened as dead bands)
    val whole = art.asAndroidBitmap()
    val cutW = minOf(whole.width, (whole.height * frame).toInt()).coerceAtLeast(1)
    val cutH = minOf(whole.height, (whole.width / frame).toInt()).coerceAtLeast(1)
    val middle = android.graphics.Bitmap.createBitmap(whole, (whole.width - cutW) / 2, (whole.height - cutH) / 2, cutW, cutH)
    var b = android.graphics.Bitmap.createScaledBitmap(middle, w, h, true)
    // (the colours over the box stand under it too, a little darker: the foot's own were Super
    // Mario World's black and red spine, which read as a cover sinking into red; visual critic 9)
    val field = b.copy(android.graphics.Bitmap.Config.ARGB_8888, true)
    for (x in 0 until w) {
        for (y in h / 2 until h) {
            val c = field.getPixel(x, h - 1 - y)
            field.setPixel(
                x, y,
                android.graphics.Color.rgb(
                    (android.graphics.Color.red(c) * 0.8f).toInt(),
                    (android.graphics.Color.green(c) * 0.8f).toInt(),
                    (android.graphics.Color.blue(c) * 0.8f).toInt()
                )
            )
        }
    }
    b = field
    while (w < 48) {
        w *= 2; h *= 2
        b = android.graphics.Bitmap.createScaledBitmap(b, w, h, true)
    }
    return b.asImageBitmap()
}

/**
 * A title that may wrap never leaves its last word alone on a line: the last two words are held
 * together by a no-break space where there are three words or more, or the last is short ("64",
 * "II"); round 44 read "Mario Kart / 64", round 46 "Rockin' Around The Christmas / Tree".
 */
internal fun keepLastWord(title: String): String {
    val t = title.trimEnd()
    val at = t.lastIndexOf(' ')
    if (at <= 0) return title
    val last = t.length - at - 1
    val words = t.count { it == ' ' } + 1
    if (last > 12 || (last > 3 && words < 3)) return title
    return t.substring(0, at) + "\u00A0" + t.substring(at + 1)
}

/**
 * A game's cover as every grid of games draws it (the game view's and the classic library's):
 * a 2:3 picture whole; a box of another shape whole, edge to edge, on a field of its own colours,
 * lifted by a soft shadow; no picture = its console's mark, a glyph of what it is and its name, in its
 * colour's light. Dimmed a little at rest, a white rim as [lit] rises.
 */
@Composable
internal fun CoverFace(color: Color, art: ImageBitmap?, tag: String, glyph: Glyph, title: String, lit: Float, modifier: Modifier = Modifier, frame: Float = CoverShape, /** The shape its box had, where it has no picture, and whether it is still in its film. */ own: Float = frame, film: Boolean = false, /** Its own white rim in focus; not where the card puts one over it. */ rim: Boolean = true, /** A box of another shape stands on the frame's foot as it is, with nothing round it. */ stands: Boolean = false) {
    val aspect0 = art?.let { it.width / it.height.toFloat() } ?: own
    if (stands && kotlin.math.abs(aspect0 / frame - 1f) > 0.2f) {
        val own = aspect0
        Box(modifier, contentAlignment = Alignment.BottomCenter) {
            val round = RoundedCornerShape(5.dp)
            val shaped = Modifier.aspectRatio(own, matchHeightConstraintsFirst = own < frame).clip(round).drawWithContent {
                drawContent()
                if (film) shrinkWrap(size.width, size.height, 0f)
                if (lit < 1f) drawRect(Night.copy(alpha = 0.2f * (1f - lit)))
                val w = 3.dp.toPx()
                if (lit > 0f) drawRoundRect(Color.White.copy(alpha = lit), Offset(w / 2f, w / 2f), androidx.compose.ui.geometry.Size(size.width - w, size.height - w), CornerRadius(4.dp.toPx()), style = Stroke(w))
            }
            if (art != null) Image(art, null, contentScale = ContentScale.Crop, modifier = shaped)
            else Box(shaped) { PlainBox(color, title, tag, glyph.takeIf { it == Glyph.Pc || it == Glyph.TvScreen }, Modifier.fillMaxSize()) }
        }
        return
    }
    val shape = RoundedCornerShape(10.dp)
    Box(
        modifier
            .clip(shape)
            .background(
                Brush.verticalGradient(
                    // (the colours of the plain box in its channel: gold there stood brown here)
                    0f to lerp(color, Night, 0.34f),
                    0.55f to lerp(color, Night, 0.7f),
                    1f to lerp(color, Night, 0.88f)
                )
            )
            .drawWithContent {
                drawContent()
                if (film) shrinkWrap(size.width, size.height, 0f)
                if (lit < 1f) drawRect(Color(0xFF050A1A).copy(alpha = 0.24f * (1f - lit)))
                if (rim && lit > 0f) {
                    val broad = 3.5.dp.toPx()
                    drawRoundRect(Color.White.copy(alpha = lit), cornerRadius = CornerRadius(10.dp.toPx()), style = Stroke(broad))
                    // (a dark line inside the white rim, so it reads on a white box too: games
                    // visual critic 8 found Super Boss Gaiden's focus invisible, white on white)
                    val line = 1.5.dp.toPx()
                    val inset = broad / 2f + line / 2f
                    drawRoundRect(
                        Night.copy(alpha = 0.62f * lit),
                        topLeft = Offset(inset, inset),
                        size = androidx.compose.ui.geometry.Size(size.width - inset * 2f, size.height - inset * 2f),
                        cornerRadius = CornerRadius((10.dp.toPx() - inset).coerceAtLeast(0f)),
                        style = Stroke(line)
                    )
                }
            }
    ) {
        if (art != null) {
            val aspect = art.width / art.height.toFloat()
            // (round 47: a box within a fifth of 2:3, a NES or Mega Drive box, fills the cover, its
            // edges cut a little, as a store's shelf shows it; only a box of a truly other shape,
            // the wide Super Nintendo and Nintendo 64 ones, stands whole on its colours)
            // (the cover's own shape: 2:3, or a wide box's two columns)
            if (kotlin.math.abs(aspect / frame - 1f) <= 0.2f) {
                Image(art, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            } else {
                // Another shape (a Super Nintendo box lies wide): the whole box edge to edge across
                // the cover, never cut, on a field of its own colours that fills the rest, lifted
                // by a soft shadow; one rule for every such box (round 43: one stood on a ghost of
                // itself, one on flat grey; round 45: a box inset in a matte read as a small
                // picture in a frame, not as the cover)
                val field = rememberColoursOf(art, frame)
                if (field != null) Image(field, null, contentScale = ContentScale.FillBounds, modifier = Modifier.fillMaxSize())
                else Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to lerp(shadeOf(color), Night, 0.72f), 1f to lerp(shadeOf(color), Night, 0.9f))))
                // (the foot darkened by little: games visual critic 8 read Super Mario World's sinking to
                // crimson-black; visual critic 9 still read the foot going to black: none there now)
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Night.copy(alpha = 0.14f), 0.5f to Night.copy(alpha = 0.04f), 1f to Night.copy(alpha = 0.06f))))
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Image(
                        art, null,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .aspectRatio(aspect, matchHeightConstraintsFirst = aspect < frame)
                            .graphicsLayer { shadowElevation = 12.dp.toPx() }
                    )
                }
            }
        } else {
            // (the OS's own box: a sun over the sea in its console's colour; a PC's ways in keep their mark)
            PlainBox(color, title, tag, glyph.takeIf { it == Glyph.Pc || it == Glyph.TvScreen }, Modifier.fillMaxSize())
        }
    }
}
