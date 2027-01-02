package com.lumera.app.launcher

import androidx.lifecycle.repeatOnLifecycle
import com.lumera.app.ui.motion.osTrailingFade
import com.lumera.app.launcher.glass.paneTrail
import android.content.Context
import android.content.Intent
import android.hardware.input.InputManager
import android.net.Uri
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.ui.layout.layout
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lumera.app.os.OsGames
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** The CI's way onto the Games tab (`--es tab games`): Home opens on it once. */
internal object HomeGamesHook {
    var open by mutableStateOf(false)
    /** The CI opens the controller test over the tab (`--es padtest 1`). */
    var padTest by mutableStateOf(false)
    /** The CI opens the pairing sheet over the tab (`--es padpair 1`). */
    var padPair by mutableStateOf(false)
    /** The CI opens the last game's options over the tab (`--es gameopts 1`). */
    var gameOptions by mutableStateOf(false)
    /** The CI opens the first kept game's options over the tab (`--es pcopts 1`). */
    var pcOptions by mutableStateOf(false)
    /** The CI opens the newest capture in the viewer (`--es viewcapture 1`): keys lost by a stalled emulator opened a controller instead. */
    var viewCapture by mutableStateOf(false)
    /** The CI opens the captures' wall over the tab (`--es capturewall 1`), hangs some first (`--ei democaptures 24`). */
    var captureWall by mutableStateOf(false)
    var demoCaptures by mutableStateOf(0)
    /** and holds a new one there in the darkroom's tray (`--ef developat 0.4`). */
    @Volatile var developAt: Float? = null
    /** The CI opens the pictures a game can wear over the tab (`--es gamepictures "Super Mario World"`). */
    var gamePictures by mutableStateOf<String?>(null)
    /** The CI opens the game view over the tab (`--es allgames all|pc|classic`). */
    var allGames by mutableStateOf<String?>(null)
    /** The CI opens the classic games' library over the tab (`--es classic 1`). */
    var classic by mutableStateOf(false)
    /** The CI opens "Add games" over the tab (`--es gamedrop 1`). */
    var gameDrop by mutableStateOf(false)
    /** "Your saves, on your phone too" is up, over a game's channel. */
    /** CI: a new game's film held this far off as it is started. */
    var filmAt: Float? = null
    var savesAway by mutableStateOf(false)
    /** The CI opens a game's channel over the tab, by its name (`--es channel "Super Mario World"`). */
    var channel by mutableStateOf<String?>(null)
    /** and holds its way in at this part of it, 0..1 (`--ef channelat 0.4`). */
    var channelAt by mutableStateOf<Float?>(null)
    /** and holds its start there the same way, once OK is pressed (`--ef channellift 0.4`). */
    var channelLift by mutableStateOf<Float?>(null)
    /** How full the stand-in controller is, below 0 on its cable (`--ei padlevel 9`, `--ei padlevel -9`). */
    @Volatile var padLevel: Int? = null
    /** and how long its picture is held over what opens (`--ef holdfor 12`). */
    @Volatile var holdFor = 0f
    /** The seconds of rest after which a channel plays itself (`--ef reelafter 4`). */
    @Volatile var reelAfter: Float? = null
    /** The game asked for never comes: what the channel does then. */
    @Volatile var channelFails = false
    /** The PC sleeps, and takes this many seconds to wake (`--ef pcsleeps 20`). */
    @Volatile var pcSleeps = 0f
    /** Another of the household has left this game last (`--es leftby "Super Mario World"`). */
    @Volatile var leftBy: String? = null
    /** The CI opens "Play from your PC" over the tab (`--es pcsetup 1`). */
    var pcSetup by mutableStateOf(false)
}

/**
 * Neon Tokyo OS: the Games tab. The game played last, first and large; the games on the box (its
 * own games, Steam Link and Moonlight from the PC, the cloud, the classic consoles); the
 * controllers that are connected with their batteries, game mode, and pairing another; and the
 * well-known ways to play that aren't on the box yet, each a press from its page in the store.
 */
@OptIn(ExperimentalComposeUiApi::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
internal fun GamesTab(
    apps: List<InstalledApp>,
    firstGame: FocusRequester,
    onFocusColor: (String?, String, Color) -> Unit,
    onSpot: (Spot) -> Unit
) {
    val context = LocalContext.current
    val look = LocalHomeLook.current
    val pack = LocalIconPack.current
    val shape = RoundedCornerShape(look.corner)
    val demo = OsGames.demo
    val games = remember(apps, demo) {
        val real = apps.filter { OsGames.isGame(context, it.packageName) }
        // The CI's stand-in (`--es games demo`): RetroArch, the game the game bar's test plays
        if (real.isEmpty() && demo) listOf(InstalledApp(OsGames.DEMO_GAME, "RetroArch", null)) else real
    }
    // The games kept from the apps that stream a PC (Moonlight's "Create shortcut") and the PCs
    // themselves, read as the tab opens and again as they change
    val shortcutsChanged = com.lumera.app.os.OsShortcuts.changed
    var streamed by remember { mutableStateOf(emptyList<com.lumera.app.os.OsShortcuts.Entry>()) }
    LaunchedEffect(demo, shortcutsChanged) {
        com.lumera.app.os.OsShortcuts.watch(context.applicationContext)
        streamed = com.lumera.app.os.OsHealth.behind("the Games tab (shortcuts)", emptyList()) { com.lumera.app.os.OsShortcuts.load(context) }
    }
    // (an app that gave the tab its shortcuts is on the box, so it isn't offered to get)
    val installed = remember(apps, games, streamed) { ((apps + games).map { it.packageName } + streamed.map { it.pkg }).toSet() }
    val last = remember(games) {
        OsGames.lastPlayed(context)?.let { p -> games.firstOrNull { it.packageName == p } }
            ?: games.firstOrNull { demo && it.packageName == OsGames.DEMO_GAME }
    }
    val others = remember(games, last) { games.filter { it != last } }
    val missing = remember(installed) { OsGames.services.filter { s -> s.packages.none { it in installed } } }
    // With few games of its own the Play row goes on with the ways to play there are to get, rather
    // than one card and an empty row (round 36), and the row of them below is left out
    val fill = if (last != null && others.size < 3) missing else emptyList()
    val pads = rememberPads()
    var mode by remember { mutableStateOf(OsGames.mode(context)) }
    var testing by remember { mutableStateOf(false) }
    var pairing by remember { mutableStateOf(false) }
    // The screens kept from games (the game bar's Create), newest first; read as the tab opens
    var captures by remember { mutableStateOf(emptyList<com.lumera.app.overlay.GameCapture.Capture>()) }
    // (kept from another game since: a new one is there when the tab is come back to)
    var newSince by remember { mutableStateOf(Long.MAX_VALUE) }
    var looked by remember { androidx.compose.runtime.mutableIntStateOf(0) }
    androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_RESUME) { looked++ }
    LaunchedEffect(HomeGamesHook.demoCaptures, com.lumera.app.overlay.GameClips.changed, looked) {
        // (the pictures and Instant replay's clips together, newest first)
        captures = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            if (HomeGamesHook.demoCaptures > 0) android.util.Log.i("HomeCaptures", "hung ${CaptureDemo.hang(context, HomeGamesHook.demoCaptures)}")
            (com.lumera.app.overlay.GameCapture.list(context, 600) + com.lumera.app.overlay.GameClips.list(context, 100))
                .sortedByDescending { it.at }
        }
        // (each one's own shape, for the row, the signs and the wall)
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { runCatching { CaptureShapes.learn(context, captures) } }
        val newest = captures.firstOrNull()?.at ?: return@LaunchedEffect
        // (the first time of all, only the newest is new; the CI's held one always)
        val seen = CaptureUse.seenAt(context)
        if (newSince == Long.MAX_VALUE) newSince = if (seen == 0L || HomeGamesHook.developAt != null) newest - 1 else seen
    }
    // Those come up as prints: seen once they have, not as the tab opens with the row still below
    val developedOnes = remember { mutableSetOf<android.net.Uri>() }
    val seenAll = {
        captures.firstOrNull()?.at?.let { newest -> newSince = newest; kotlin.concurrent.thread(name = "captures-seen") { CaptureUse.seen(context, newest) } }
    }
    // The classic games one by one (RetroArch's playlists), read behind as the tab opens; their
    // boxes brought into the cache for the row
    val classics = com.lumera.app.os.RetroLibrary.now
    val classicRow = remember(classics) { com.lumera.app.os.RetroLibrary.row(classics) }
    val again = rememberCoroutineScope()
    LaunchedEffect(demo) {
        com.lumera.app.os.OsHealth.behind("the Games tab (classics)", Unit) {
            val l = com.lumera.app.os.RetroLibrary.load(context, freshMs = if (demo) 0L else 10 * 60_000L)
            val row = com.lumera.app.os.RetroLibrary.row(l)
            com.lumera.app.os.RetroLibrary.fetchArt(context, row)
            // (the box had no network for a moment, as when it has just woken: once more, while the tab is up)
            if (!com.lumera.app.os.RetroCovers.reachable) again.launch { delay(45_000); com.lumera.app.os.OsHealth.behind("the row's boxes again", Unit) { com.lumera.app.os.RetroLibrary.fetchArt(context, row) } }
            // The players RetroArch has none for, fetched behind, so a game sent to the box plays
            // at the first press (the CI fetches one for real, once, to prove the way there)
            if (demo) com.lumera.app.os.RetroCores.ciFetchOnce(context)
            else com.lumera.app.os.RetroLibrary.prefetchCores(context, l)
        }
    }
    // Moonlight set up for the box behind as the tab opens (4K 60, HDR, the pads' motion), the
    // first time and when the box changes between a cable and Wi-Fi
    LaunchedEffect(Unit) {
        if (!demo) com.lumera.app.os.OsHealth.behind("the Games tab (Moonlight)", Unit) {
            com.lumera.app.os.PcFinder.moonlight(context)?.let { com.lumera.app.os.MoonlightTune.ensure(context.applicationContext, it) }
        }
    }
    // Every PC game Moonlight knows (Sunshine's or Apollo's lists), read behind as the tab opens,
    // their Steam art brought into the cache
    val pcLibrary = com.lumera.app.os.PcLibrary.now
    LaunchedEffect(demo) {
        com.lumera.app.os.OsHealth.behind("the Games tab (PC games)", Unit) {
            val l = com.lumera.app.os.PcLibrary.load(context, freshMs = if (demo) 0L else 10 * 60_000L)
            com.lumera.app.os.SteamArt.fetch(context, l.games.filter { !it.isFrontEnd }.take(12).map { it.title })
        }
    }
    val pcRow = remember(pcLibrary) { pcLibrary.games.filter { !it.isFrontEnd }.take(10) }
    // Their themes too, kept on the box while the tab is what is shown (never under a game or a film)
    val here = androidx.lifecycle.compose.LocalLifecycleOwner.current
    LaunchedEffect(demo, classicRow, pcRow) {
        if (demo) return@LaunchedEffect
        here.lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.RESUMED) {
            kotlinx.coroutines.delay(5000)
            GameThemes.library(context, classicRow.map { it.name to it.console.short } + pcRow.map { it.title to null })
        }
    }
    // (a game Moonlight was asked to keep as a shortcut and also in the PC's list shows once)
    // A game pressed on the tab: its channel ([GameChannel]), grown out of its card. The card in
    // focus says where it is as it takes the focus
    val spot = remember { arrayOfNulls<androidx.compose.ui.geometry.Rect>(1) }
    var channel by remember { mutableStateOf<ChannelAsk?>(null) }
    val spotted: (Spot) -> Unit = { s -> spot[0] = s.bounds; channel?.let { c -> c.turnedTo?.let { c.land(it, s.bounds) } }; onSpot(s) }
    // (pressed again before the channel has the keys: that press is its Start)
    val show: (ChannelAsk) -> Unit = { a -> channel?.let { it.again = true } ?: run { channel = a } }
    // (started from its options: its channel opens and starts at once, so the press is answered
    // there and a start that fails says so; it left Home standing as it was before, round 27)
    val startShown: (AnyGame) -> Unit = { g -> show(ChannelAsk(g, listOf(g), spot[0]).also { it.again = true }) }
    channel?.let { c -> GameChannel(c, onStarted = { channel = null }, onDone = { channel = null }) }
    LaunchedEffect(HomeGamesHook.channel, pcLibrary, classics) {
        val asked = HomeGamesHook.channel ?: return@LaunchedEffect
        val every = allGames(pcLibrary, classics, emptyList())
        val g = every.firstOrNull { it.title.equals(asked, ignoreCase = true) } ?: return@LaunchedEffect
        HomeGamesHook.channel = null
        HomeGamesHook.leftBy?.let { n ->
            HomeGamesHook.leftBy = null
            every.firstOrNull { it.title.equals(n, ignoreCase = true) }?.classic?.let { com.lumera.app.os.RetroPeople.leftBy(context, it, com.lumera.app.os.RetroPeople.DEMO_OTHER) }
        }
        channel = ChannelAsk(g, every.filter { it.shelf == g.shelf }, spot[0])
    }
    val streamedShown = remember(streamed, pcLibrary) {
        val titles = pcLibrary.games.map { it.title.lowercase() }.toSet()
        streamed.filter { !(it.pinned && it.name.lowercase() in titles) }
    }
    // Another game turned to in the channel: its own card takes the focus behind it, so the channel
    // sinks into that one and the focus is there (it went back to the first card; visual critic 11)
    val landing = remember { FocusRequester() }
    val pcAlong = androidx.compose.foundation.lazy.rememberLazyListState()
    val classicAlong = androidx.compose.foundation.lazy.rememberLazyListState()
    val rows = androidx.compose.foundation.lazy.rememberLazyListState()
    val landed = channel?.turnedTo?.own
    // The game view: every game, PC, classic and the box's, in one place
    var allGames by remember { mutableStateOf<Shelf?>(null) }
    val askedView = HomeGamesHook.allGames?.let { a -> when (a) { "pc" -> Shelf.Pc; "classic" -> Shelf.Classic; else -> Shelf.All } }
    (allGames ?: askedView)?.let { s -> AllGamesView(apps, s, onDone = { allGames = null; HomeGamesHook.allGames = null }) }
    val gameCount = pcLibrary.games.count { !it.isFrontEnd } + classics.games.size + games.count { it.packageName !in OsGames.services.flatMap { s -> s.packages } }
    var library by remember { mutableStateOf(false) }
    // (the sign in focus on the street: its mark goes with the one who goes in)
    var signAt by remember { mutableStateOf<androidx.compose.ui.geometry.Rect?>(null) }
    val signSpot = remember { arrayOfNulls<androidx.compose.ui.geometry.Rect>(1) }
    // (a console's sign pressed: its own games)
    var console by remember { mutableStateOf<String?>(null) }
    if (library || console != null || (HomeGamesHook.classic && !classics.isEmpty)) ClassicLibrary(console, signAt.takeIf { console != null }, onDone = { library = false; console = null; signAt = null; HomeGamesHook.classic = false })
    var adding by remember { mutableStateOf(false) }
    if (adding || HomeGamesHook.gameDrop) GameDropSheet(onClose = { adding = false; HomeGamesHook.gameDrop = false })
    var pcSetup by remember { mutableStateOf(false) }
    if (pcSetup || HomeGamesHook.pcSetup) {
        // (the PCs Moonlight already knows: it keeps a launcher shortcut for each, and its own list
        // of paired PCs, read with the PC games; function critic 10: a PC paired in Moonlight with
        // no shortcut opened Moonlight's list rather than playing)
        val known = remember(streamed, pcLibrary) { (streamed.filter { !it.pinned }.map { it.name } + streamed.mapNotNull { it.host } + pcLibrary.pcs).toSet() }
        PcSheet(known, onClose = { pcSetup = false; HomeGamesHook.pcSetup = false })
    }
    var viewing by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(HomeGamesHook.viewCapture, captures.isNotEmpty()) {
        if (HomeGamesHook.viewCapture && captures.isNotEmpty()) {
            HomeGamesHook.viewCapture = false
            android.util.Log.i("HomeCaptures", "open 1 (asked)")
            spot[0] = null
            viewing = 0
        }
    }
    viewing?.let { i -> CaptureViewer(captures, i, onDeleted = { c -> captures = captures - c }, from = spot[0]) { viewing = null } }
    // Every one of them, hung on one wall by game
    var wall by remember { mutableStateOf(false) }
    if ((wall || HomeGamesHook.captureWall) && captures.isNotEmpty()) CaptureWall(captures, onDeleted = { c -> captures = captures - c }) { wall = false; HomeGamesHook.captureWall = false }
    HomeGamesHook.gamePictures?.let { name -> gameNamed(name)?.let { g -> GamePictures(g) { HomeGamesHook.gamePictures = null } } }
    if (testing || HomeGamesHook.padTest) PadTest(onClose = { testing = false; HomeGamesHook.padTest = false })
    if (pairing || HomeGamesHook.padPair) PadPair(onClose = { pairing = false; HomeGamesHook.padPair = false })
    // A kept game's or a PC's options: OK held on its card
    var kept by remember { mutableStateOf<com.lumera.app.os.OsShortcuts.Entry?>(null) }
    (kept ?: streamed.firstOrNull()?.takeIf { HomeGamesHook.pcOptions })?.let { e ->
        ShortcutOptions(e, onDone = { kept = null; HomeGamesHook.pcOptions = false })
    }
    // A classic game's or a PC's game's: OK held on its card, as in the view of every game
    // (function critic 14: held here it did nothing)
    var classicHeld by remember { mutableStateOf<com.lumera.app.os.RetroLibrary.Game?>(null) }
    classicHeld?.let { g ->
        ClassicOptions(g, onPlay = { classicHeld = null; startShown(anyGameOf(g)) }, onFresh = { classicHeld = null; show(ChannelAsk(anyGameOf(g), listOf(anyGameOf(g)), spot[0]).also { it.fresh = true; it.again = true }) }, onDone = { classicHeld = null })
    }
    var pcHeld by remember { mutableStateOf<com.lumera.app.os.PcLibrary.Game?>(null) }
    pcHeld?.let { g ->
        PcGameOptions(g, onPlay = { pcHeld = null; if (hasChannel(anyGameOf(g))) startShown(anyGameOf(g)) else com.lumera.app.os.PcLibrary.play(context, g) }, onDone = { pcHeld = null })
    }
    // A game's own options: OK held on its card
    var options by remember { mutableStateOf<InstalledApp?>(null) }
    (options ?: last?.takeIf { HomeGamesHook.gameOptions })?.let { app ->
        GameOptions(app, onDone = { options = null; HomeGamesHook.gameOptions = false })
    }

    // A row in focus comes up whole under the tabs, its name on top, rather than stopping where
    // the tabs' edge cuts the row above it in half (run 164: the controllers cut over Captures).
    // Sideways a row moves a whole card at a time, so the first card seen always stands at the
    // keyline (round 23: a row scrolled to its end left a stub of a card there)
    val density = androidx.compose.ui.platform.LocalDensity.current
    val rowTop = remember(density) { RowTopSpec(with(density) { RowTileTop.toPx() }) }
    val sideways = remember(density) { with(density) { PitchSpec(Side.toPx(), (BigTile.first + Gap).toPx()) } }
    // (as bright as each has been played this month: read again as a game's time is added, behind)
    val month = androidx.compose.runtime.produceState(monthSeen, classics, OsGames.played, looked) {
        value = if (demo) mapOf("NES" to 420, "SNES" to 95, "GBA" to 25)
        else kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            classics.games.groupBy { it.console.short }.mapValues { (_, l) -> OsGames.monthMinutes(context, l.map { OsGames.classicKey(it.path) }) }
        }
        monthSeen = value
    }.value
    val signs = remember(classics, month) { signsOf(classics, com.lumera.app.os.RetroLibrary.lastGame(context)?.console?.short, month) }
    // The newest still from each console, behind its sign's glass
    val lastSeen = remember(captures, classics) {
        HashMap<String, com.lumera.app.overlay.GameCapture.Capture>().apply {
            for (c in captures) if (!c.clip) gameNamed(c.game)?.classic?.console?.short?.let { putIfAbsent(it, c) }
        }
    }
    LaunchedEffect(landed) {
        if (landed == null) return@LaunchedEffect
        val pc = pcRow.indexOfFirst { anyGameOf(it).own == landed }
        val classic = classicRow.indexOfFirst { anyGameOf(it).own == landed }
        if (pc < 0 && classic < 0) return@LaunchedEffect
        // (its row first, where it hasn't been drawn yet: the rows over it, then its card along it)
        val row = (if (last != null || others.isNotEmpty() || gameCount > 0) 1 else 0) + (if (signs.size > 1) 1 else 0) + (if (pc >= 0) 0 else 1)
        if (rows.layoutInfo.visibleItemsInfo.none { it.index == row }) rows.scrollToItem(row)
        (if (pc >= 0) pcAlong else classicAlong).let { a -> val i = maxOf(pc, classic); if (a.layoutInfo.visibleItemsInfo.none { it.index == i }) a.scrollToItem(i) }
        com.lumera.app.os.OsFocus.whenThere(landing)
    }
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize()) {
    // (room below the last row for it to come up to the top too: a row is about 120 dp, and
    // with less room the last one stopped half way, the one over it cut under the tabs, round 22)
    val tail = (maxHeight - RowHeight).coerceAtLeast(60.dp)
    CompositionLocalProvider(LocalBringIntoViewSpec provides rowTop, LocalRowSideways provides sideways) {
    LazyColumn(
        state = rows,
        verticalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(top = RowFade, bottom = tail),
        modifier = Modifier
            .fillMaxSize()
            // (the fade's room reaches up over the tabs' foot, so at rest the first row's name
            // stands where Home's does, and as one passes up it is gone by the tabs' middle)
            .layout { m, c ->
                val up = RowFade.roundToPx()
                val p = m.measure(c.copy(minHeight = c.minHeight + up, maxHeight = if (c.hasBoundedHeight) c.maxHeight + up else c.maxHeight))
                layout(p.width, p.height - up) { p.place(0, -up) }
            }
            // A row passing up under the tabs fades out rather than being cut flat at their foot
            // (only once the rows have moved up: at rest the first row's name stands there, and
            // run 177 faded "Play")
            .fadeEdges(top = RowFade, topOn = { rows.canScrollBackward })
            // Down from the tabs lands on the first card, not on whichever is under the tab
            .focusProperties { enter = { firstGame } }
            .focusGroup()
    ) {
        var first = true
        fun takeFirst(): FocusRequester? = if (first) { first = false; firstGame } else null

        if (last != null || others.isNotEmpty() || gameCount > 0) {
            val lead = takeFirst()
            item(key = "games") {
                Section(if (last != null) "Play" else "Your games") {
                    if (last != null) item(key = "last:${last.packageName}") {
                        GameTile(last, pack, shape, wide = true, focus = lead, onFocusColor = onFocusColor, onSpot = spotted, onHold = { options = last }) { g ->
                            show(ChannelAsk(g, if (g.classic != null) classicRow.map(::anyGameOf) else listOf(g), spot[0]))
                        }
                    }
                    // Every game in one view, in the OS's own style
                    item(key = "all-games") {
                        InfoTile(
                            glyph = Glyph.Grid,
                            title = "All your games",
                            // (one count with the view's own, and words that fit the tile: round 42)
                            // (no count while none has come in yet: whole-OS round 55 read "0 games"
                            // before the PC's and the classic lists had answered)
                            detail = when (gameCount) { 0 -> "Every game, one view"; 1 -> "1 game in one view"; else -> "$gameCount games in one view" },
                            brand = Color(0xFF39C4FF),
                            shape = shape,
                            focus = if (last == null) lead else null,
                            onFocusColor = onFocusColor,
                            onSpot = onSpot,
                            onClick = { allGames = Shelf.All }
                        )
                    }
                    itemsIndexed(others, key = { _, g -> g.packageName }) { _, g ->
                        GameTile(g, pack, shape, focus = null, onFocusColor = onFocusColor, onSpot = spotted, onHold = { options = g }) { a -> show(ChannelAsk(a, listOf(a), spot[0])) }
                    }
                    items(fill, key = { "get:${it.name}" }) { s -> WayTile(s, shape, onFocusColor, onSpot) }
                }
            }
        }

        // The street: a neon sign for each console there are games for, the one in focus lit
        if (signs.size > 1) item(key = "street") {
            Section("Consoles") {
                items(signs, key = { "sign:${it.key}" }) { s ->
                    NeonSign(s, lastSeen[s.key], shape, onFocusColor, { signSpot[0] = it.bounds; onSpot(it) }) {
                        signAt = signSpot[0]
                        android.util.Log.i("HomeGames", "sign ${s.name}")
                        console = s.key
                    }
                }
            }
        }

        run {
            // (always there: with nothing streamed yet, the way to set a PC up)
            val lead = takeFirst()
            item(key = "streamed") {
                Section("From your PC", pcAlong, across = PcTall.first) {
                    // The PCs' own games (Moonlight's lists): OK starts one on its PC
                    itemsIndexed(pcRow, key = { _, g -> "pcgame:${g.key}" }) { i, g ->
                        PcGameTile(g, shape, focus = if (landed == anyGameOf(g).own) landing else if (i == 0) lead else null, onFocusColor = onFocusColor, onSpot = spotted, onHold = { pcHeld = g }) {
                            show(ChannelAsk(anyGameOf(g), pcRow.map(::anyGameOf), spot[0]))
                        }
                    }
                    itemsIndexed(streamedShown, key = { _, e -> "pc:${e.key}" }) { i, e ->
                        StreamTile(e, shape, focus = if (i == 0 && pcRow.isEmpty()) lead else null, onFocusColor = onFocusColor, onSpot = onSpot, onHold = { kept = e })
                    }
                    if (pcLibrary.games.size > pcRow.size || pcRow.size >= 4) item(key = "pc:all") {
                        TallTile(
                            glyph = Glyph.Grid,
                            title = "All PC games",
                            detail = "${pcLibrary.games.count { !it.isFrontEnd }} games",
                            brand = Color(0xFF8AB4FF),
                            shape = shape,
                            onFocusColor = onFocusColor,
                            onSpot = onSpot,
                            onClick = { allGames = Shelf.Pc }
                        )
                    }
                    item(key = "pc:setup") {
                        TallTile(
                            glyph = Glyph.Pc,
                            title = if (streamed.isEmpty() && pcRow.isEmpty()) "Play from your PC" else "Manage PCs",
                            detail = if (streamed.isEmpty() && pcRow.isEmpty()) "Set up in four steps" else "Find and pair",
                            brand = Color(0xFF8AB4FF),
                            shape = shape,
                            focus = if (streamedShown.isEmpty() && pcRow.isEmpty()) lead else null,
                            onFocusColor = onFocusColor,
                            onSpot = onSpot,
                            onClick = { pcSetup = true }
                        )
                    }
                }
            }
        }

        run {
            // (always there: with no classic games yet, "Add games" alone, the way to send some)
            val lead = takeFirst()
            item(key = "classic") {
                Section("Classic games", classicAlong) {
                    itemsIndexed(classicRow, key = { _, g -> "classic:${g.path}" }) { i, g ->
                        ClassicCard(g, shape, focus = if (landed == anyGameOf(g).own) landing else if (i == 0) lead else null, onFocusColor = onFocusColor, onSpot = spotted, onHold = { classicHeld = g }) {
                            show(ChannelAsk(anyGameOf(g), classicRow.map(::anyGameOf), spot[0]))
                        }
                    }
                    if (classicRow.isNotEmpty()) item(key = "classic:all") {
                        InfoTile(
                            glyph = Glyph.Arcade,
                            title = "All classic games",
                            detail = "${classics.games.size} games · ${classics.consoles.size} consoles",
                            brand = Color(0xFFB58CFF),
                            shape = shape,
                            onFocusColor = onFocusColor,
                            onSpot = onSpot,
                            onClick = { library = true }
                        )
                    }
                    item(key = "classic:add") {
                        InfoTile(
                            glyph = Glyph.Download,
                            title = "Add games",
                            detail = "Phone, PC or USB stick",
                            brand = Color(0xFF39C4FF),
                            shape = shape,
                            focus = if (classicRow.isEmpty()) lead else null,
                            onFocusColor = onFocusColor,
                            onSpot = onSpot,
                            onClick = { adding = true }
                        )
                    }
                }
            }
        }

        val padsFirst = takeFirst()
        item(key = "pads") {
            // (round 47: the row holds game mode and instant replay too, not only pads)
            Section("Controllers & play") {
                itemsIndexed(pads, key = { _, p -> "pad:${p.id}" }) { i, p ->
                    PadTile(p, shape, focus = if (i == 0) padsFirst else null, onFocusColor = onFocusColor, onSpot = onSpot)
                }
                item(key = "mode") {
                    InfoTile(
                        glyph = Glyph.Pulse,
                        title = "Game mode",
                        detail = if (mode == OsGames.Mode.Auto) "On · low latency" else "Off",
                        // (the OS's blue, as the cards beside it and the banner: round 32 saw game
                        // mode pink here and white everywhere else; in a game the bar wears the game's own)
                        brand = Color(0xFF52D8FF),
                        shape = shape,
                        focus = if (pads.isEmpty()) padsFirst else null,
                        onFocusColor = onFocusColor,
                        onSpot = onSpot,
                        onClick = {
                            mode = if (mode == OsGames.Mode.Auto) OsGames.Mode.Off else OsGames.Mode.Auto
                            OsGames.setMode(context, mode)
                        }
                    )
                }
                item(key = "replay") {
                    // Instant replay: off, on (Android has said yes, the last half minute kept in
                    // every game), or on but paused since the box restarted (OK asks again)
                    @Suppress("UNUSED_VARIABLE") val seen = com.lumera.app.overlay.GameClips.changed
                    val on = com.lumera.app.overlay.GameClips.seconds(context) > 0
                    val allowed = com.lumera.app.overlay.GameClips.allowed
                    InfoTile(
                        glyph = Glyph.Replay,
                        title = "Instant replay",
                        detail = when {
                            !on -> "Off"
                            allowed -> "On · last ${com.lumera.app.overlay.GameClips.seconds(context)} seconds"
                            else -> "Paused · OK to resume"
                        },
                        brand = Color(0xFF45CCFF),
                        shape = shape,
                        onFocusColor = onFocusColor,
                        onSpot = onSpot,
                        onClick = {
                            if (on && allowed) com.lumera.app.overlay.GameClips.setSeconds(context, 0)
                            else com.lumera.app.overlay.GameClips.turnOn(context)
                        }
                    )
                }
                item(key = "test") {
                    InfoTile(
                        glyph = Glyph.Gamepad,
                        title = "Test a controller",
                        detail = "Buttons, sticks and drift",
                        brand = Color(0xFF39C6FF),
                        shape = shape,
                        onFocusColor = onFocusColor,
                        onSpot = onSpot,
                        onClick = { testing = true }
                    )
                }
                item(key = "pair") {
                    InfoTile(
                        glyph = Glyph.Bluetooth,
                        title = "Pair a controller",
                        detail = "DualSense, 8BitDo or Xbox",
                        brand = Color(0xFF3EB8FF),
                        shape = shape,
                        onFocusColor = onFocusColor,
                        onSpot = onSpot,
                        onClick = { pairing = true }
                    )
                }
            }
        }

        if (captures.isNotEmpty()) item(key = "captures") {
            Section("Captures", across = CaptureTile.first, ends = captures.size > 2) {
                // (the newest, then the way to all of them: the row held 48 cards, and what was kept a
                // month ago was as many presses away)
                val near = captures.take(CapturesInRow)
                val fresh = near.count { it.at > newSince }
                itemsIndexed(near, key = { _, c -> "cap:${c.uri}" }) { i, c ->
                    CaptureCard(c, shape, onFocusColor, spotted, new = c.at > newSince && c.uri !in developedOnes, after = (fresh - 1 - i).coerceAtLeast(0),
                        scrolledTo = { rows.canScrollBackward },
                        onDeveloped = { developedOnes += c.uri; if (near.none { it.at > newSince && it.uri !in developedOnes }) seenAll() }) { android.util.Log.i("HomeCaptures", "open ${i + 1}"); viewing = i }
                }
                if (captures.size > 2) item(key = "wall") { WallCard(captures, (androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp.dp - Side * 2 - near.fold(0.dp) { sum, c -> sum + (CaptureTile.second * CaptureShapes.of(c).aspect).coerceIn(138.dp, CaptureTile.first) + Gap } - 1.dp).coerceAtLeast(CaptureTile.first), shape, onFocusColor, onSpot) { android.util.Log.i("HomeCaptures", "to the wall"); seenAll(); wall = true } }
            }
        }

        if (missing.isNotEmpty() && fill.isEmpty()) item(key = "ways") {
            Section("Ways to play") {
                items(missing, key = { "way:${it.name}" }) { s -> WayTile(s, shape, onFocusColor, onSpot) }
            }
        }
    }
    }
    }
}

/** Each console's minutes as last read, so its sign stands in its place from the tab's first frame. */
private var monthSeen = emptyMap<String, Int>()

/** How many of the newest captures stand in the row; all of them hang on the wall after them. */
internal const val CapturesInRow = 3

/** Room over the first row, where a row passing up under the tabs fades out. */
private val RowFade = 16.dp
/**
 * Where a row's cards stop under the tabs: the row's name above them, whole and clear of the fade
 * (round 24: brought up to the list's very top, the name of the row in focus stood in the fade,
 * dimmed), and where the first row's cards stand at rest, so a row comes up to the same place.
 */
private val RowTileTop = RowFade + 23.dp
/** A row's name and its cards, as laid out by [Section], a little less so the last one can come up whole. */
private val RowHeight = 96.dp

/** The tab's own way of bringing a row into view (sideways, the rows keep the box's own). */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
private val LocalRowSideways = androidx.compose.runtime.staticCompositionLocalOf<BringIntoViewSpec?> { null }

/** Brings what takes the focus to [topPx] from the top of the list: its row up whole, its name over it. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
private class RowTopSpec(private val topPx: Float) : BringIntoViewSpec {
    @Deprecated("", level = DeprecationLevel.HIDDEN)
    override val scrollAnimationSpec: androidx.compose.animation.core.AnimationSpec<Float>
        get() = androidx.compose.animation.core.spring(
            stiffness = com.lumera.app.ui.motion.Glide.stiffness(),
            dampingRatio = androidx.compose.animation.core.Spring.DampingRatioNoBouncy
        )

    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
        val by = offset - topPx
        return if (kotlin.math.abs(by) < 1f) 0f else by
    }
}

/**
 * Sideways in a row of cards one pitch apart (all of the tab's cards are a tile wide, or two and
 * the gap): the card the focus moves to comes whole into view by whole cards, so whatever the row
 * shows starts at the [keyline], and a card that scrolled past it is gone, not a stub in the margin.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
private class PitchSpec(private val keyline: Float, private val pitch: Float) : BringIntoViewSpec {
    @Deprecated("", level = DeprecationLevel.HIDDEN)
    override val scrollAnimationSpec: androidx.compose.animation.core.AnimationSpec<Float>
        get() = androidx.compose.animation.core.spring(
            stiffness = com.lumera.app.ui.motion.Glide.stiffness(),
            dampingRatio = androidx.compose.animation.core.Spring.DampingRatioNoBouncy
        )

    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
        val from = offset - keyline
        val room = containerSize - 2f * keyline
        return when {
            // Left of the keyline: back to it
            from < -1f -> from
            // Past the right keyline: as few whole cards along as bring it in
            from + size > room + 1f -> {
                val slots = kotlin.math.floor((room - size + 1f) / pitch).coerceAtLeast(0f)
                from - slots * pitch
            }
            else -> 0f
        }
    }
}

/** A row's name over a row of cards that glides along under the focus. */
@OptIn(ExperimentalComposeUiApi::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun Section(title: String, along: androidx.compose.foundation.lazy.LazyListState = androidx.compose.foundation.lazy.rememberLazyListState(), /** How wide its cards are. */ across: androidx.compose.ui.unit.Dp = BigTile.first, /** Its cards end at the right keyline by themselves: nothing more to come. */ ends: Boolean = false, content: androidx.compose.foundation.lazy.LazyListScope.() -> Unit) {
    // Room round the tiles for a focused tile's glow, as on the other tabs
    val room = 12.dp
    val density = androidx.compose.ui.platform.LocalDensity.current
    val own = remember(density, across) { with(density) { PitchSpec(Side.toPx(), (across + Gap).toPx()) } }
    val sideways = if (across != BigTile.first) own else LocalRowSideways.current ?: LocalBringIntoViewSpec.current
    CompositionLocalProvider(LocalBringIntoViewSpec provides sideways) {
        Column {
            Box(Modifier.padding(start = Side)) { RowTitle(title) }
            // (the glass of the cards still to come melts with their words: round 40's card stood
            // at 40 % glass by the screen's edge with its words gone)
            // (gone by the right keyline, where every row of the OS ends: whole-OS round 58 read the
            // Games tab's fifth card stopping hard at x 1218, no row ending at 1206)
            val trail = remember(along) {
                com.lumera.app.launcher.glass.PaneTrail(
                    Side + 56.dp, Side, on = { along.canScrollForward },
                    // (and the glass of a card scrolled past cut where its words are)
                    startCut = { if (along.canScrollBackward && !along.isScrollInProgress) Side - Gap + 0.5.dp else null }
                )
            }
            androidx.compose.runtime.CompositionLocalProvider(com.lumera.app.launcher.glass.LocalPaneTrail provides trail) {
            // Room after the last card so that the row's far end is a whole number of cards along:
            // there the last card stands in the last whole place the screen has, and the first one
            // seen at the keyline (round 42: with one card's worth of room the far end was 51 dp
            // short of that, so a row at its end showed a cut card on the left and 270 px of
            // nothing on the right)
            val wide = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp.dp
            val pitch = across + Gap
            val places = kotlin.math.floor((wide - Side * 2 + Gap) / pitch).toInt().coerceAtLeast(1)
            val tail = if (ends) Side else (wide - Side - pitch * places + Gap).coerceAtLeast(Side)
            // A row left by the focus goes back to its start, so every row not in focus begins
            // with its first card at the keyline
            var held by remember { mutableStateOf(false) }
            // (and so does one whose list grew at its front while it wasn't in focus: a row keeps
            // its first card by name, so a PC game or a classic game come in after the row was
            // first drawn stood off the left edge, a sliver of it at x 0-55; games visual critic 5.
            // Never focused yet, it jumps there at once, else it glides back)
            var everHeld by remember { mutableStateOf(false) }
            LaunchedEffect(along) {
                snapshotFlow { !held && along.canScrollBackward }
                    .distinctUntilChanged()
                    .collectLatest { back ->
                        if (!back) return@collectLatest
                        if (!everHeld) along.scrollToItem(0)
                        else {
                            kotlinx.coroutines.delay(350)
                            along.animateScrollToItem(0)
                        }
                    }
            }
            LazyRow(
                state = along,
                horizontalArrangement = Arrangement.spacedBy(Gap),
                contentPadding = PaddingValues(start = Side, end = tail, top = 8.dp, bottom = room),
                // (a card that has slid past the left keyline fades out there, not cut by the
                // screen's edge into a sliver, round 22; once the row has moved, it is gone by the
                // gap before the keyline, not a stub in the margin, round 23)
                // (and the cards still to come melt into the right margin, not cut by the screen, round 24)
                // (while the row is moving the card leaving fades softly across the margin, words and
                // all: round 41 caught one mid-glide, its last letters cut flat at the gap)
                // (Right from a row's last card stays there: it went on to a card further right in
                // another row)
                modifier = Modifier.fillMaxWidth()
                    .focusProperties {
                        exit = { if (it == androidx.compose.ui.focus.FocusDirection.Left || it == androidx.compose.ui.focus.FocusDirection.Right) FocusRequester.Cancel else FocusRequester.Default }
                    }
                    .focusGroup()
                    .fadeEdges(start = Side, startOn = { along.canScrollBackward }, startCut = { if (along.canScrollBackward && !along.isScrollInProgress) Side - Gap + 0.5.dp else null })
                    .osTrailingFade(Side + 56.dp, clear = Side) { along.canScrollForward }
                    .paneTrail(trail)
                    .onFocusChanged { held = it.hasFocus; if (it.hasFocus) everHeld = true }
                    .focusGroup(),
                content = content
            )
            }
        }
    }
}

/** Where a card's name starts from its top, the same on every card of the tab. */
internal val CardNameTop = 20.dp

/** How lit a tile is, from 0 at rest to 1 in focus. */
@Composable
private fun lit(focused: Boolean) = animateFloatAsState(if (focused) 1f else 0f, tween(if (focused) 220 else 120, easing = FastOutSlowInEasing), label = "GameLit")

@Composable
private fun GameTile(
    app: InstalledApp,
    pack: IconPack,
    shape: RoundedCornerShape,
    wide: Boolean = false,
    focus: FocusRequester?,
    onFocusColor: (String?, String, Color) -> Unit,
    onSpot: (Spot) -> Unit,
    onHold: () -> Unit,
    onGame: (AnyGame) -> Unit
) {
    val context = LocalContext.current
    val look = LocalHomeLook.current
    val service = OsGames.serviceOf(app.packageName)
    val brand = service?.color ?: app.known?.color ?: HomeCatalog.monogramColor(app.label)
    // Where the game was left: its picture from the app switcher, else the last screen kept
    // from it (the game bar's Create), filling the card behind the words, as on a console
    val picture = if (!wide) null else androidx.compose.runtime.produceState(RecentApps.cachedShot(app.packageName).takeIf { service?.name != "RetroArch" }, app.packageName) {
        // (set anew for another game: the state outlives the change, and the last one's picture stood under it)
        val old = service?.name == "RetroArch"
        val now = RecentApps.cachedShot(app.packageName)
        value = now.takeIf { !old }
        // (without the black an old console's picture has at its sides: it stood as a bar at the card's end)
        if (now == null || old) value = (now ?: RecentApps.shot(context, app.packageName)
            ?: kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                // (a classic game's screens are kept under its own name)
                com.lumera.app.os.RetroLibrary.playingIn(app.packageName)?.let { lastCapture(context, it) } ?: lastCapture(context, app.name)
            })?.let { if (old) kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { withoutBars(it) } else it }
    }.value
    // RetroArch says the classic game started last in it from Home: its box in place of
    // RetroArch's mark, and RetroArch under its name (round 36: the card showed RetroArch's mark
    // and week over a game just started)
    val retro = wide && service?.name == "RetroArch"
    // (and a console's own emulator, Dolphin, the GameCube or Wii game started last in it: the card
    // went into Dolphin's own menu, function critic round 2)
    val classicGame = if (wide) remember(app.packageName, com.lumera.app.os.RetroLibrary.now) {
        // (the CI's stand-in: the game its captures and menu are of, not RetroArch's own name; games critic 3)
        if (retro) com.lumera.app.os.RetroLibrary.lastGame(context) ?: (if (OsGames.demo) com.lumera.app.os.RetroLibrary.demoPlaying() else null)
        else com.lumera.app.os.RetroLibrary.lastIn(context, app.packageName)
    } else null
    // (the card's backdrop is the game's own moment, as the game view's top, not its box: a box
    // cropped there read as a box's writing and spine dots; games critic round 3)
    val classicScene = classicGame?.let { rememberGameScene(it) }
    // (its box and scene fetched as the tab first shows, not only once the game view has been
    // opened: the card stood on a drawn tile until it was focused; games critic 4)
    androidx.compose.runtime.LaunchedEffect(classicGame?.path) {
        val g = classicGame ?: return@LaunchedEffect
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching { com.lumera.app.os.RetroLibrary.fetchArt(context, listOf(g)) }
        }
    }
    NeonTile(
        width = if (wide) BigTile.first * 2 + Gap else BigTile.first,
        height = BigTile.second,
        shape = shape,
        color = look.tint(brand),
        // The card names the classic game left last: OK goes back into it (RetroArch to the front
        // while it still has it, else the game started again where it was saved), never
        // RetroArch's own menu (function critic 1: the card showed the game and opened the menu)
        onClick = {
            // (its channel, where Continue has the focus; an app that only holds games, with none
            // of them known, opens itself)
            when {
                classicGame != null -> onGame(anyGameOf(classicGame))
                service == null -> onGame(AnyGame("app:${app.packageName}", app.label, Shelf.Box, "On the box", brand, app = app))
                else -> HomeApps.open(context, app.packageName)
            }
        },
        onFocus = { onFocusColor(app.packageName, app.name, brand) },
        onFocusRect = { onSpot(Spot(it, brand)) },
        focusRequester = focus,
        // OK held: the game's own options (its game mode, what the Guide button does)
        onLongClick = onHold,
        // (the wide card grows from its middle as every card does, by 6 dp a side, so 7 dp stay
        // before "All your games": whole-OS round 56 measured 4 px at 10 dp, games visual critic
        // 8 read it growing 26 px into the margin from its right edge)
        growFrom = 0.5f,
        wideGrow = if (wide) 6.dp else 10.dp,
        caption = if (wide) null else app.name,
        captionAlways = true,
        // The picture is the card's own face, so it stays inside the glass's rounded edge while the
        // words and icon lift off it in focus (run 50362687991: drawn with them, it grew 10 % past
        // the card with square corners)
        onGlass = { focused ->
            // (a picture chosen for it stands before the screen it was left on)
            val pic = picture.takeUnless { classicGame != null && com.lumera.app.os.GameFaces.has(context, classicGame.name, com.lumera.app.os.GameFaces.Slot.Picture) }
            if (pic == null && classicGame != null) {
                // No screen kept from it yet: the right of the card takes the game's own box art,
                // wide and soft, fading in from under the words, else its console's colour (round
                // 37: the wide card stood half empty)
                val l by lit(focused)
                // (Neon Tokyo OS, round 47: a gold console's wash still read tan over the glass,
                // 4k-80: the one colour floor every picture wash takes, as the game view's glow)
                val tone = if (com.lumera.app.os.NeonOs.active) com.lumera.app.os.glowOf(classicGame.console.color, shadeOf(classicGame.console.color)) else shadeOf(classicGame.console.color)
                Box(
                    Modifier
                        .fillMaxSize()
                        .clip(shape)
                        .background(
                            androidx.compose.ui.graphics.Brush.horizontalGradient(
                                0f to Color.Transparent,
                                0.34f to tone.copy(alpha = 0.06f),
                                1f to tone.copy(alpha = 0.44f)
                            )
                        )
                )
                // (no large console mark on the right without art: round 40 read it as the badge's
                // "MD" said twice; the console's colour alone carries that side)
                if (classicScene != null) {
                    androidx.compose.foundation.Image(
                        classicScene, null,
                        contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                        filterQuality = pixelsOf(classicScene),
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(0.58f)
                            .align(Alignment.CenterEnd)
                            .clip(shape)
                            .graphicsLayer {
                                alpha = 0.5f + 0.4f * l
                                compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen
                            }
                            .drawWithContent {
                                drawContent()
                                drawRect(
                                    androidx.compose.ui.graphics.Brush.horizontalGradient(
                                        0f to Color.Transparent, 0.55f to Color.Black.copy(alpha = 0.7f), 1f to Color.Black
                                    ),
                                    blendMode = androidx.compose.ui.graphics.BlendMode.DstIn
                                )
                            }
                    )
                    // A floor of night under the words, clearing toward the scene (visual critic 6:
                    // "Continue playing" read 3.1:1 and the name crossed a bright pipe at 3.7:1)
                    Box(
                        Modifier
                            .fillMaxSize()
                            .clip(shape)
                            .background(
                                androidx.compose.ui.graphics.Brush.horizontalGradient(
                                    0f to Color.Black.copy(alpha = 0.55f),
                                    0.55f to Color.Black.copy(alpha = 0.42f),
                                    0.85f to Color.Black.copy(alpha = 0.12f),
                                    1f to Color.Transparent
                                )
                            )
                    )
                }
            }
            if (pic != null) {
                val l by lit(focused)
                androidx.compose.foundation.Image(
                    pic, null,
                    contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(shape)
                        // Dimmed at rest, the picture comes up with the focus
                        .graphicsLayer { alpha = 0.62f + 0.38f * l }
                )
                // Night under the words, clearing towards the right so the picture reads there
                // (round 25: a busy capture's own small writing read through behind the words)
                Box(
                    Modifier
                        .fillMaxSize()
                        .clip(shape)
                        .background(
                            androidx.compose.ui.graphics.Brush.horizontalGradient(
                                0f to Color.Black.copy(alpha = 0.9f),
                                0.45f to Color.Black.copy(alpha = 0.84f),
                                0.62f to Color.Black.copy(alpha = 0.5f),
                                0.85f to Color.Black.copy(alpha = 0.1f),
                                1f to Color.Transparent
                            )
                        )
                )
            }
        }
    ) { focused ->
        val l by lit(focused)
        GameAhead(focused, classicGame?.name ?: app.label.takeIf { service == null }, classicGame?.console?.short, classicGame)
        if (wide) {
            val words = if (picture != null || classicScene != null) Color.White else look.text
            // Over a picture the small lines stand brighter and carry a soft shadow (round 35:
            // "Played ..." was hard to read over a busy capture)
            // (and over a game's scene too: visual critic 6)
            val busy = picture != null || classicScene != null
            val small = if (busy) 0.9f else 0.72f
            val shade = if (busy) androidx.compose.ui.graphics.Shadow(Color.Black.copy(alpha = 0.8f), androidx.compose.ui.geometry.Offset(0f, 1f), 6f) else null
            val classic = if (retro) classicGame?.name ?: remember(app.packageName) { com.lumera.app.os.RetroLibrary.lastName(context) } else classicGame?.name
            Row(Modifier.fillMaxSize().padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(width = 56.dp, height = 68.dp), contentAlignment = Alignment.Center) {
                    if (classicGame != null) ClassicBox(classicGame, Modifier.size(width = 52.dp, height = 68.dp))
                    else GlassFace(pack, listOf(app.packageName), app.name, shape, brand, 40.dp, lit = { l }) { ink ->
                        NeonGlyph(service?.glyph ?: Glyph.Gamepad, ink, Modifier.align(Alignment.Center).size(34.dp), plain = true)
                    }
                }
                Spacer(Modifier.width(14.dp))
                Column {
                    BasicText(
                        when {
                            // (the cover, or the cartridge mark beside it, already names the
                            // console: round 39 read "GBC" twice on the card)
                            classicGame != null -> "Continue playing"
                            classic != null -> "Continue playing · ${app.name}"
                            else -> "Continue playing"
                        },
                        style = TextStyle(fontFamily = look.font, fontSize = 11.sp, color = words.copy(alpha = small), shadow = shade),
                        maxLines = 1
                    )
                    BasicText(
                        classic ?: app.name,
                        style = TextStyle(fontFamily = look.font, fontWeight = look.weight, fontSize = 17.sp, color = words, shadow = shade),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    // How much it has been played this week, or when it last was (a classic game:
                    // where it runs and when it was started)
                    val line = remember(app.packageName, classic) {
                        if (classic != null) com.lumera.app.os.RetroLibrary.lastLine(context) else OsGames.playLine(context, app.packageName)
                    }
                    if (line != null) BasicText(line, style = TextStyle(fontFamily = look.font, fontSize = 11.5.sp, color = words.copy(alpha = small - 0.02f), shadow = shade), maxLines = 1)
                }
            }
        } else {
            GlassFace(pack, listOf(app.packageName), app.name, shape, brand, 34.dp, lit = { l }) { ink ->
                NeonGlyph(service?.glyph ?: Glyph.Gamepad, ink, Modifier.align(Alignment.Center).size(30.dp), plain = true)
            }
        }
    }
}

/**
 * A game kept from an app that streams it from a PC (its box art where the app gave it, as
 * Moonlight does), or a PC itself: OK starts it in that app (Moonlight wakes the PC first).
 */
@Composable
private fun StreamTile(
    e: com.lumera.app.os.OsShortcuts.Entry,
    shape: RoundedCornerShape,
    focus: FocusRequester?,
    onFocusColor: (String?, String, Color) -> Unit,
    onSpot: (Spot) -> Unit,
    onHold: () -> Unit
) {
    val context = LocalContext.current
    val look = LocalHomeLook.current
    val brand = e.service?.color ?: Color(0xFF8AB4FF)
    val art = androidx.compose.runtime.produceState(com.lumera.app.os.OsShortcuts.cachedIcon(e), e.key) {
        value = com.lumera.app.os.OsShortcuts.cachedIcon(e)
        if (value == null) value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { com.lumera.app.os.OsShortcuts.icon(context, e) }
    }.value
    // (a PC's own icon is the app's drawing of a computer: the OS's own mark stands in for it)
    val picture = art?.takeIf { e.pinned }
    // Where a game plays (the PC), or by what a PC is reached
    val app = e.service?.name ?: "Moonlight"
    val line = if (e.pinned) e.host?.let { "On $it" } ?: app else app
    if (e.pinned) CoverTile(picture, e.name, line, "PC", Glyph.Gamepad, brand, RoundedCornerShape(minOf(look.corner, 14.dp)), focus, onFocusColor, onSpot, onHold, onClick = { com.lumera.app.os.OsShortcuts.open(context, e) })
    // OK held: play, where it plays, its app, and taking it off the tab
    else TallTile(Glyph.Pc, e.name, line, brand, shape, focus, onHold, onFocusColor, onSpot) { com.lumera.app.os.OsShortcuts.open(context, e) }
}

/** One of a PC's games on the Games tab: its cover small on the left, its name and its PC beside it; OK starts it there. */
@Composable
private fun PcGameTile(
    g: com.lumera.app.os.PcLibrary.Game,
    shape: RoundedCornerShape,
    focus: FocusRequester?,
    onFocusColor: (String?, String, Color) -> Unit,
    onSpot: (Spot) -> Unit,
    onHold: () -> Unit,
    onPlay: () -> Unit
) {
    val context = LocalContext.current
    val brand = Color(0xFF8AB4FF)
    val look = LocalHomeLook.current
    val onePc = com.lumera.app.os.PcLibrary.now.pcs.size <= 1
    // (which PC only where there are several to tell apart; else when it was last played from here,
    // and HDR beside it)
    val line = remember(g.key, onePc, com.lumera.app.os.PcLibrary.now.at) {
        if (!onePc) "On ${g.pcName}"
        else listOfNotNull(playedWords(com.lumera.app.os.PcLibrary.playedAt(context, g)) ?: "Not played yet", "HDR".takeIf { g.hdr }).joinToString(" \u00B7 ")
    }
    CoverTile(rememberPcCover(g), g.title, line, "PC", Glyph.Gamepad, brand, RoundedCornerShape(minOf(look.corner, 14.dp)), focus, onFocusColor, onSpot, onHold, onPlay) { GameAhead(it, g.title, null) }
}

/** A card of the PC's row: as tall as a game's cover (whole-OS round 63: every row of the tab was the same card). */
internal val PcTall = 96.dp to 144.dp

/**
 * A game standing in its cover, as on a shelf: the cover is the card, its name and when it was
 * played come up at its foot in focus.
 */
@Composable
private fun CoverTile(
    cover: androidx.compose.ui.graphics.ImageBitmap?, title: String, line: String, tag: String, glyph: Glyph, brand: Color, shape: RoundedCornerShape,
    focus: FocusRequester?, onFocusColor: (String?, String, Color) -> Unit, onSpot: (Spot) -> Unit, onHold: () -> Unit, onClick: () -> Unit,
    ahead: @Composable (Boolean) -> Unit = {}
) {
    val look = LocalHomeLook.current
    NeonTile(
        width = PcTall.first, height = PcTall.second, shape = shape, color = look.tint(brand),
        onClick = onClick, onHold = onHold,
        onFocus = { onFocusColor(null, title, brand) },
        onFocusRect = { onSpot(Spot(it, brand)) },
        focusRequester = focus,
        onGlass = { focused ->
            val l by lit(focused)
            CoverFace(brand, cover, tag, glyph, "", lit = 1f, rim = false, modifier = Modifier.fillMaxSize().clip(shape))
            Box(
                Modifier.fillMaxSize().clip(shape).graphicsLayer { alpha = if (cover != null) l else 1f }
                    .background(androidx.compose.ui.graphics.Brush.verticalGradient(0.42f to Color.Transparent, 0.74f to Color(0xFF040914).copy(alpha = 0.78f), 1f to Color(0xFF040914).copy(alpha = 0.95f))),
                contentAlignment = Alignment.BottomStart
            ) {
                Column(Modifier.padding(start = 9.dp, end = 8.dp, bottom = 9.dp)) {
                    // (a cover without a picture says its name always)
                    BasicText(keepLastWord(title), style = TextStyle(fontFamily = look.font, fontWeight = look.weight, fontSize = 12.sp, lineHeight = 14.sp, color = Color.White), maxLines = if (cover != null) 2 else 3, overflow = TextOverflow.Ellipsis)
                    BasicText(line, style = TextStyle(fontFamily = look.font, fontSize = 10.5.sp, color = Color.White.copy(alpha = 0.8f)), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
                }
            }
            PictureRim(focused, shape)
        }
    ) { focused -> ahead(focused) }
}

/** What else the PC's row leads to, on a card as tall as the covers beside it: its mark over its words. */
@Composable
private fun TallTile(
    glyph: Glyph, title: String, detail: String, brand: Color, shape: RoundedCornerShape, focus: FocusRequester? = null,
    onHold: (() -> Unit)? = null, onFocusColor: (String?, String, Color) -> Unit, onSpot: (Spot) -> Unit, onClick: () -> Unit
) {
    val look = LocalHomeLook.current
    NeonTile(
        width = PcTall.first, height = PcTall.second, shape = shape, color = look.tint(brand),
        onClick = onClick, onLongClick = onHold,
        onFocus = { onFocusColor(null, title, brand) },
        onFocusRect = { onSpot(Spot(it, brand)) },
        focusRequester = focus
    ) { focused ->
        val l by lit(focused)
        Column(Modifier.fillMaxSize().padding(start = 12.dp, end = 8.dp, top = 16.dp, bottom = 13.dp)) {
            NeonGlyph(glyph, { lerp(Color.White.copy(alpha = 0.9f), brand, l) }, Modifier.size(30.dp), plain = look.glassy)
            Spacer(Modifier.weight(1f))
            BasicText(title, style = TextStyle(fontFamily = look.font, fontWeight = look.weight, fontSize = 13.5.sp, lineHeight = 16.sp, color = look.text), maxLines = 3, overflow = TextOverflow.Ellipsis)
            BasicText(detail, style = TextStyle(fontFamily = look.font, fontSize = 11.sp, lineHeight = 13.sp, color = look.text.copy(alpha = 0.72f)), maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 3.dp))
        }
    }
}

/** The newest screen kept from [game] (by its name, as the captures are named), small, or null. */
private fun lastCapture(context: Context, game: String): androidx.compose.ui.graphics.ImageBitmap? {
    if (android.os.Build.VERSION.SDK_INT < 29) return null
    val capture = com.lumera.app.overlay.GameCapture.list(context).firstOrNull { it.game == game } ?: return null
    return runCatching {
        context.contentResolver.loadThumbnail(capture.uri, android.util.Size(960, 540), null).asImageBitmap()
    }.getOrNull()
}

@Composable
private fun PadTile(
    pad: OsGames.Pad,
    shape: RoundedCornerShape,
    focus: FocusRequester?,
    onFocusColor: (String?, String, Color) -> Unit,
    onSpot: (Spot) -> Unit
) {
    val look = LocalHomeLook.current
    val context = androidx.compose.ui.platform.LocalContext.current
    val brand = when (pad.kind) {
        OsGames.PadKind.PlayStation -> Color(0xFF4D8BFF)
        OsGames.PadKind.EightBitDo -> Color(0xFFFF8A3D)
        OsGames.PadKind.Xbox -> Color(0xFF86FF6A)
        OsGames.PadKind.Switch -> Color(0xFFFF4D4D)
        OsGames.PadKind.Other -> Color(0xFFB58CFF)
    }
    val name = OsGames.shortName(pad)
    NeonTile(
        width = BigTile.first,
        height = BigTile.second,
        shape = shape,
        color = look.tint(brand),
        // OK on a controller's card helps find it: it rumbles and its light flashes
        onClick = { OsGames.find(context, pad.id) },
        onFocus = { onFocusColor(null, name, brand) },
        onFocusRect = { onSpot(Spot(it, brand)) },
        focusRequester = focus
    ) { focused ->
        val l by lit(focused)
        // (the name at the same height as the other cards' names in the row)
        Row(Modifier.fillMaxSize().padding(horizontal = 14.dp)) {
            NeonGlyph(OsGames.glyphOf(pad.kind), { lerp(Color.White.copy(alpha = 0.94f), brand, l) }, Modifier.align(Alignment.CenterVertically).size(28.dp), plain = look.glassy)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f).padding(top = CardNameTop)) {
                // (a long name, "8BitDo Ultimate 2C", wraps onto a second line at the size the
                // other cards' names have: run 161 cut it, round 21 found it set smaller)
                BasicText(
                    name,
                    style = TextStyle(fontFamily = look.font, fontWeight = look.weight, fontSize = 14.sp, color = look.text, lineHeight = 16.sp),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                val battery = pad.battery
                if (battery != null) {
                    Spacer(Modifier.height(6.dp))
                    // The battery as the game bar draws it, red when it runs low, with its number
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        BatteryMark(battery, pad.charging)
                        Spacer(Modifier.width(6.dp))
                        BasicText(
                            "$battery%" + if (pad.charging) " · charging" else "",
                            style = TextStyle(fontFamily = look.font, fontSize = 11.sp, color = look.text.copy(alpha = 0.75f)),
                            maxLines = 1
                        )
                    }
                } else {
                    BasicText("Connected", style = TextStyle(fontFamily = look.font, fontSize = 11.sp, color = look.text.copy(alpha = 0.7f)))
                }
            }
        }
    }
}

@Composable
private fun InfoTile(
    glyph: Glyph,
    title: String,
    detail: String,
    brand: Color,
    shape: RoundedCornerShape,
    focus: FocusRequester? = null,
    dim: Boolean = false,
    growFrom: Float = 0.5f,
    onFocusColor: (String?, String, Color) -> Unit,
    onSpot: (Spot) -> Unit,
    onClick: () -> Unit
) {
    val look = LocalHomeLook.current
    NeonTile(
        width = BigTile.first,
        height = BigTile.second,
        shape = shape,
        color = look.tint(brand),
        onClick = onClick,
        onFocus = { onFocusColor(null, title, brand) },
        onFocusRect = { onSpot(Spot(it, brand)) },
        focusRequester = focus,
        growFrom = growFrom
    ) { focused ->
        val l by lit(focused)
        // Not on the box yet: said by a small "Get" at the corner rather than by greying the card
        // out (round 21: the row read as switched off)
        // (a word, not a shout: round 31 found the capitals louder than the card's name)
        // (under the service's mark, not in the corner: round 39 found the corner's chip touching
        // "GeForce NOW", the names running right up to it)
        // The name sits at one height on every card, whether its line under it takes one line or
        // two (round 28: centred, Moonlight's and GeForce NOW's names rode higher than Steam Link's)
        Row(Modifier.fillMaxSize().padding(horizontal = 14.dp)) {
            // (visual critic 6: the chip under the mark hung there like the icon's caption; "Get"
            // leads the card's own line now, brighter than the rest of it)
            Column(Modifier.align(Alignment.CenterVertically).width(30.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                NeonGlyph(glyph, { lerp(Color.White.copy(alpha = 0.9f), brand, l) }, Modifier.size(30.dp), plain = look.glassy)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f).padding(top = CardNameTop)) {
                TileName(title, 14.sp)
                Spacer(Modifier.height(3.dp))
                BasicText(
                    if (!dim) androidx.compose.ui.text.AnnotatedString(detail)
                    else androidx.compose.ui.text.buildAnnotatedString {
                        pushStyle(androidx.compose.ui.text.SpanStyle(fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold, color = look.text.copy(alpha = 0.95f)))
                        append("Get")
                        pop()
                        append(" \u00B7 ")
                        append(detail)
                    },
                    style = TextStyle(fontFamily = look.font, fontSize = 11.5.sp, color = look.text.copy(alpha = 0.72f)),
                    // (one line on every card, so the names and their lines stand at one height)
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/** The controllers connected now, kept up to date as they come and go (and their batteries every minute). */
@Composable
internal fun rememberPads(): List<OsGames.Pad> {
    val context = LocalContext.current
    var pads by remember { mutableStateOf(OsGames.pads(context)) }
    DisposableEffect(Unit) {
        val input = context.getSystemService(InputManager::class.java)
        val listener = object : InputManager.InputDeviceListener {
            override fun onInputDeviceAdded(deviceId: Int) { pads = OsGames.pads(context) }
            override fun onInputDeviceRemoved(deviceId: Int) { pads = OsGames.pads(context) }
            override fun onInputDeviceChanged(deviceId: Int) { pads = OsGames.pads(context) }
        }
        input?.registerInputDeviceListener(listener, null)
        onDispose { input?.unregisterInputDeviceListener(listener) }
    }
    LaunchedEffect(Unit) {
        while (true) {
            delay(60_000L)
            pads = OsGames.pads(context)
        }
    }
    return pads
}

/** Bluetooth's pairing page, where a controller in pairing mode shows up. */
internal fun openPairing(context: Context) {
    val intent = Intent(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { context.startActivity(intent) }
}

/** A way to play that isn't on the box yet, dimmed: OK opens its page in the store. */
@Composable
private fun WayTile(s: OsGames.Service, shape: RoundedCornerShape, onFocusColor: (String?, String, Color) -> Unit, onSpot: (Spot) -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    InfoTile(
        glyph = s.glyph,
        title = s.name,
        detail = s.blurb,
        brand = s.color,
        shape = shape,
        dim = true,
        onFocusColor = onFocusColor,
        onSpot = onSpot,
        onClick = { openStore(context, s.packages.first()) }
    )
}

/** [pkg]'s page in the store, to get it. */
private fun openStore(context: Context, pkg: String) {
    val market = Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$pkg")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { context.startActivity(market) }.onFailure {
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=$pkg")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }
}

/**
 * A controller's battery, drawn the one way the OS draws it (the Games tab's cards, the game bar):
 * a small outlined cell filled to its level, green while it charges and red when it runs low.
 */
@Composable
internal fun BatteryMark(level: Int, charging: Boolean, modifier: Modifier = Modifier) {
    val low = level < 20 && !charging
    val colour = when { charging -> Color(0xFF5CF29A); low -> Color(0xFFFF6B6B); else -> Color.White.copy(alpha = 0.88f) }
    androidx.compose.foundation.Canvas(modifier.size(26.dp, 10.dp)) {
        val r = androidx.compose.ui.geometry.CornerRadius(2.5.dp.toPx())
        val tip = 2.dp.toPx()
        val body = androidx.compose.ui.geometry.Size(size.width - tip, size.height)
        drawRoundRect(Color.White.copy(alpha = 0.4f), size = body, cornerRadius = r, style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()))
        // (the cap at its end, as a battery has)
        drawRoundRect(
            Color.White.copy(alpha = 0.4f),
            topLeft = androidx.compose.ui.geometry.Offset(body.width + 0.5.dp.toPx(), size.height * 0.3f),
            size = androidx.compose.ui.geometry.Size(tip - 0.5.dp.toPx(), size.height * 0.4f),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(1.dp.toPx())
        )
        val inset = 2.dp.toPx()
        drawRoundRect(
            colour,
            topLeft = androidx.compose.ui.geometry.Offset(inset, inset),
            size = androidx.compose.ui.geometry.Size((body.width - 2 * inset) * level.coerceIn(0, 100) / 100f, size.height - 2 * inset),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(1.dp.toPx())
        )
    }
}

/**
 * Fades what is drawn towards the [top] and [start] edges to nothing, so content that scrolls
 * past them goes softly instead of being cut flat.
 */
internal fun Modifier.fadeEdges(
    top: androidx.compose.ui.unit.Dp = 0.dp,
    start: androidx.compose.ui.unit.Dp = 0.dp,
    topOn: () -> Boolean = { true },
    // whether the start's fade is drawn now (a row scrolled back to its first card has nothing
    // past the keyline to fade, and then needs no offscreen layer of its own: round 6)
    startOn: () -> Boolean = { true },
    // instead of the start's fade, read as it draws: nothing left of this line, in 2 dp (where a
    // card scrolled past ends, so a focused card's growth at the keyline is left whole)
    startCut: () -> androidx.compose.ui.unit.Dp? = { null }
): Modifier =
    // (an offscreen layer only while a fade is drawn: the whole tab's column, a 4K target drawn
    // again on every focus frame, had one even at rest with no fade on it: the speed critic, round 5)
    graphicsLayer {
        compositingStrategy = if ((start > 0.dp && startOn()) || (top > 0.dp && topOn())) androidx.compose.ui.graphics.CompositingStrategy.Offscreen
        else androidx.compose.ui.graphics.CompositingStrategy.Auto
    }
        .drawWithContent {
            drawContent()
            val t = top.toPx()
            val s = start.toPx()
            if (t > 0f && topOn()) drawRect(
                Brush.verticalGradient(0f to Color.Transparent, 1f to Color.Black, startY = 0f, endY = t),
                size = androidx.compose.ui.geometry.Size(size.width, t),
                blendMode = androidx.compose.ui.graphics.BlendMode.DstIn
            )
            if (s > 0f && startOn()) drawRect(
                Brush.horizontalGradient(0f to Color.Transparent, 1f to Color.Black, startX = startCut()?.toPx() ?: (s * 0.25f), endX = startCut()?.let { (it + 2.dp).toPx() } ?: s),
                size = androidx.compose.ui.geometry.Size(s, size.height),
                blendMode = androidx.compose.ui.graphics.BlendMode.DstIn
            )
        }
