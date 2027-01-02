package com.lumera.app.launcher

import android.util.Log
import android.view.KeyEvent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Surface
import com.lumera.app.os.GameFaces
import com.lumera.app.os.GameThemeMatch
import com.lumera.app.os.OsAccess
import com.lumera.app.os.OsGames
import com.lumera.app.os.PcFinder
import com.lumera.app.os.PcLibrary
import com.lumera.app.os.RetroLeft
import com.lumera.app.os.RetroLibrary
import com.lumera.app.os.RetroSaveFiles
import com.lumera.app.os.SteamArt
import com.lumera.app.os.glowOf
import com.lumera.app.overlay.GameHold
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

private const val TAG = "GameChannel"

/** A PC being woken: since when, and how far along it looks. */
@androidx.compose.runtime.Stable
internal class Waking(val name: String) {
    /** It really sleeps (the first look got no answer) and has been called. */
    var sure by mutableStateOf(false)
    /** What is said under the buttons meanwhile; empty until there is a wait to speak of. */
    var said by mutableStateOf("")
    /** OK pressed again: each press sends the packet anew. */
    var again by mutableIntStateOf(0)
    var from = 0L
    var takes = 30_000L
    fun along(): Float = if (!sure) 0f else com.lumera.app.os.PcWakeText.along(android.os.SystemClock.uptimeMillis() - from, takes)
}

/**
 * Whether [pc] is awake, woken first where it sleeps ([dark]: called as it is known to). True: it answers;
 * false: it was called and never came; null: the box can't tell (Moonlight has no number for it), so
 * Moonlight is left to try.
 */
private suspend fun wake(context: android.content.Context, pc: PcLibrary.Game, w: Waking, seen: () -> Boolean, dark: () -> Unit): Boolean? = kotlinx.coroutines.coroutineScope {
    val asked = launch { delay(200); w.said = "Reaching ${pc.pcName}" }
    val demo = OsGames.demo
    val known = if (demo) null else withContext(Dispatchers.IO) { com.lumera.app.os.PcWake.known(context, pc) }
    if (!demo) {
        if (known == null) { asked.cancel(); return@coroutineScope null }
        if (withContext(Dispatchers.IO) { com.lumera.app.os.PcWake.answers(known) } || seen()) { asked.cancel(); return@coroutineScope true }
        if (known.mac == null) { asked.cancel(); return@coroutineScope null }
    }
    asked.cancel()
    w.from = android.os.SystemClock.uptimeMillis()
    w.takes = if (demo) (HomeGamesHook.pcSleeps * 1000).toLong() else com.lumera.app.os.PcWake.takes(context, known!!.uuid)
    w.sure = true
    dark()
    Log.i(TAG, "waking ${pc.pcName}")
    fun gone() = android.os.SystemClock.uptimeMillis() - w.from
    val tell = launch { while (true) { w.said = "Waking ${pc.pcName}  \u00B7  ${com.lumera.app.os.PcWakeText.leftSaid(gone(), w.takes)}"; delay(500) } }
    var sent = -1
    var last = 0L
    var up = false
    while (!up && gone() < com.lumera.app.os.PcWake.LONGEST_MS) {
        if (demo) { delay(100); up = gone() >= w.takes; if (HomeGamesHook.channelFails && up) { tell.cancel(); return@coroutineScope false }; continue }
        // (called again every three seconds: a card half asleep misses the first, and at each press)
        if (sent != w.again || gone() - last > 3_000) { sent = w.again; last = gone(); withContext(Dispatchers.IO) { com.lumera.app.os.PcWake.send(known!!) } }
        up = seen() || withContext(Dispatchers.IO) { com.lumera.app.os.PcWake.answers(known!!) }
        // (it answers a breath before it can be used: once more, a second on)
        if (up && !seen()) { delay(1_000); up = withContext(Dispatchers.IO) { com.lumera.app.os.PcWake.answers(known!!) } }
        if (!up) delay(300)
    }
    tell.cancel()
    if (up && !demo) com.lumera.app.os.PcWake.took(context, known!!.uuid, gone())
    if (up) w.said = "${pc.pcName} is awake"
    up
}

/** What was pressed: a game, the games it stands among, and where on the screen its tile is. */
internal class ChannelAsk(
    val game: AnyGame,
    val games: List<AnyGame>,
    /** The tile or cover, in the window; null: the channel comes up from the middle. */
    from: Rect?,
    /** A cover was pressed: its picture grows into the channel, rather than the tile melting into it. */
    val cover: Boolean = false
) {
    /** The game the channel shows now: whoever opened it brings that game's own tile up behind it and says where it is ([land]). */
    var showing by mutableStateOf(game)
        private set
    private var moved by mutableStateOf(false)
    /** Whose tile [spot] is. */
    var spotOf = game.own
        private set
    var spot: Rect? = from
        private set

    /** The game turned to, where the channel was opened from another one's tile; null: the one that was pressed. */
    val turnedTo: AnyGame? get() = showing.takeIf { moved }

    /** Another game is shown (or the first again, turned back to): its tile takes the focus. */
    fun show(g: AnyGame) { if (g.own != showing.own) moved = true; showing = g }

    /** Where [g]'s own tile is: the channel sinks into it. */
    fun land(g: AnyGame, at: Rect) { spotOf = g.own; spot = at }

    /** OK pressed again before the channel had taken the keys: it starts the game. */
    var again by mutableStateOf(false)
    /** It was opened for its saves: they stand beside it once it is up. */
    var saves = false
    /** and from its beginning, where that was what was asked for. */
    var fresh = false
}

/** Whether [g] opens as a channel: every game does; a PC's desktop, Big Picture and the apps that only hold games open at once. */
internal fun hasChannel(g: AnyGame): Boolean = when {
    g.pc != null -> !g.pc.isFrontEnd
    g.classic != null -> true
    g.app != null -> OsGames.serviceOf(g.app.packageName) == null
    else -> false
}

internal fun anyGameOf(g: RetroLibrary.Game) = AnyGame("classic:${g.path}", g.name, Shelf.Classic, g.console.name, g.console.color, classic = g)
internal fun anyGameOf(g: PcLibrary.Game) = AnyGame("pc:${g.key}", g.title, Shelf.Pc, g.pcName, PcBlue, pc = g)

/** The key of the game itself, also where it stands in Continue playing or in Favourites. */
internal val AnyGame.own get() = key.removePrefix("lately:").removePrefix("fav:")

/** A game's theme and its pictures brought to the box while the focus rests on it, so its channel opens with all of it there. */
@Composable
internal fun GameAhead(focused: Boolean, title: String?, console: String?, classic: RetroLibrary.Game? = null) {
    val context = LocalContext.current
    // (and read again as a game has just been left with its card still in focus)
    LaunchedEffect(focused, title, RetroLeft.due) {
        if (!focused || title == null) return@LaunchedEffect
        delay(420)
        // (where it was left, for its screen to show from the first frame; root only where it has been
        // given already: Magisk never asks because the focus stood on a card)
        if (classic != null) launch(Dispatchers.IO) {
            runCatching { if (com.lumera.app.os.RootShell.granted || OsGames.demo) RetroLeft.look(context, classic) else RetroLeft.fromBox(context, classic) }
        }
        if (GameThemes.on(context) && com.lumera.app.os.NeonOs.box) GameThemePlayer.warm(context)
        GameThemes.ahead(context, title, console)
        if (console == null) steamFace(context, title)
    }
}

/** Out fast, in slowly: a page slides in and settles softly. */
private val Arrive = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)
/** The way in: it leaves the tile at the press, is seen on its way, and settles (visual critic 11: with [Arrive] seven tenths of it were over in seven frames). */
private val Grow = CubicBezierEasing(0.3f, 0.2f, 0.1f, 1f)
private val Leave = CubicBezierEasing(0.5f, 0f, 0.2f, 1f)
/** The start: the game's picture fills the TV, gathering way as it comes. */
private val Fill = CubicBezierEasing(0.45f, 0f, 0.55f, 1f)
/** The night a picture is blended into behind words: one blue, so no colour turns muddy on its way there. */
private val NightBlue = Color(0xFF0B1A3A)
private val Night = Color(0xFF050A1A)
private val Ink = Color(0xFF0A1222)

/**
 * Neon Tokyo OS: a game as a channel. Pressing a game anywhere in the OS grows its tile into a
 * screen of its own, edged by a neon tube that lights as it comes: its picture, its box turning in
 * under the light of its own screen, its name lit like a sign, and its own main theme
 * ([GameThemes]), which the light moves with. There the owner starts it, opens its options,
 * chooses its music, goes on to the next game (Left and Right past the buttons, or L1 and R1) or
 * goes back, and the screen sinks into its tile again.
 *
 * Start has the focus from the first frame, so a second OK starts the game at once. The game is
 * asked to start at the press; the light and the fading music cover the moment it takes.
 */
@Composable
internal fun GameChannel(ask: ChannelAsk, onStarted: () -> Unit, onDone: () -> Unit) {
    // (another game asked for while one is open is a channel of its own)
    androidx.compose.runtime.key(ask) { Channel(ask, onStarted, onDone) }
}

@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
private fun Channel(ask: ChannelAsk, onStarted: () -> Unit, onDone: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val still = OsAccess.still
    val games = remember(ask) {
        val all = ask.games.filter(::hasChannel).distinctBy { it.own }
        if (all.any { it.own == ask.game.own }) all else listOf(ask.game) + all
    }
    var at by remember { mutableIntStateOf(games.indexOfFirst { it.own == ask.game.own }.coerceAtLeast(0)) }
    var way by remember { mutableIntStateOf(1) }
    // (the way the key went, the page goes: Up and Down upright, the rest sideways)
    var upright by remember { mutableStateOf(false) }
    val game = games[at]
    val yours = remember { GameThemes.othersPlay(context) }
    val open = remember { Animatable(0f) }
    val tube = remember { Animatable(1f) }
    val lift = remember { Animatable(0f) }
    // The start's first moment: the words, the buttons and the box step out before the picture grows
    val leave = remember { Animatable(0f) }
    /** How far off the film of a game never started is ([shrinkWrap]). */
    val tear = remember { Animatable(0f) }
    // The one tube's way on from the TV's edges to the game's own screen, where it stays lit
    val settle = remember { Animatable(0f) }
    val player = remember { GameThemePlayer(context, scope) { while (open.value < 1f) delay(16) } }
    val console = game.classic?.console?.short
    var closing by remember { mutableStateOf(false) }
    var starting by remember { mutableStateOf(false) }
    var slow by remember { mutableStateOf(false) }
    // Why the game didn't open, once it hasn't
    var failed by remember { mutableStateOf<String?>(null) }
    var options by remember { mutableStateOf(false) }
    var pictures by remember { mutableStateOf(false) }
    // The pictures kept of it: the last evening's hang in the room, all of them open in the viewer
    var deleted by remember { mutableIntStateOf(0) }
    val hung = rememberKept(game.title, deleted)
    var viewing by remember(game.own) { mutableStateOf(false) }
    var music by remember { mutableStateOf(false) }
    // The game's saved moments up at the right, and the one looked at there: the game's own screen shows it
    var choosing by remember { mutableStateOf(false) }
    var looking by remember(game.own) { mutableStateOf<RetroLeft.Moment?>(null) }

    // (whose turn it is at the TV: everyone has a place of their own in it)
    val me = com.lumera.app.os.RetroPeople.me(context)

    // (what outlives a turn to another game reads the one shown now)
    val shown by androidx.compose.runtime.rememberUpdatedState(game)
    // When a start was called off after the game had been asked for: it may still come
    val late = remember { longArrayOf(0L) }
    // Whether the game's PC has been seen awake on the network while its channel was open
    val awake = remember(game.own) { booleanArrayOf(false) }
    val rise = remember { arrayOfNulls<kotlinx.coroutines.Job>(1) }
    // The PC sleeps: it is woken here, the channel standing dark until it answers
    var waking by remember { mutableStateOf<Waking?>(null) }
    val wakes = remember { arrayOfNulls<kotlinx.coroutines.Job>(1) }
    val dusk = remember { Animatable(0f) }
    // The room plays itself once nobody has touched it for a while: what stands on the large screen of it
    var played by remember(game.own) { mutableStateOf<ReelShot?>(null) }
    // (when it was last touched, and how often the reel was sent away: a key only writes a number, and nothing is drawn anew for it)
    val touched = remember { longArrayOf(android.os.SystemClock.uptimeMillis()) }
    var away by remember { mutableStateOf(false) }
    // Its picture as it stands at the start's end, held over the game until that has drawn ([GameHold])
    val holds = remember { arrayOfNulls<() -> GameHold.Look?>(1) }
    fun hold() {
        if (HomeGamesHook.channelLift != null || GameHold.up || (shown.classic == null && shown.pc == null)) return
        holds[0]?.invoke()?.let { GameHold.over(it, shown.classic) }
    }
    /** The game itself has been asked for: what comes over the channel now is it. */
    fun sent() = OsGames.demo || (if (shown.classic != null) RetroLibrary.launched else !com.lumera.app.os.MoonlightTune.busy)

    DisposableEffect(Unit) {
        Log.i(TAG, "open ${ask.game.title} (${at + 1} of ${games.size})")
        // (Home pressed while a game is still copied or fetched for: it doesn't open over Home later)
        // (why a game didn't open is said here, not by a banner over it as well)
        RetroLibrary.saidThere = true
        onDispose { RetroLibrary.saidThere = false; if (starting) { if (!RetroLibrary.launched) RetroLibrary.cancelStart(); com.lumera.app.os.MoonlightTune.cancelStart() }; player.release(keep = !starting); Log.i(TAG, "closed") }
    }
    VeilsHome()

    // The music comes with the picture; another game's fades out for it. A game only passed on the
    // way to another asks nothing of the network
    var turned by remember { mutableStateOf(false) }
    LaunchedEffect(game.own) {
        failed = null
        player.show(game.title, console, yours, after = if (turned) 300 else 0).join()
        Log.i(TAG, "music ${player.now} ${player.theme?.title.orEmpty()}")
        // (and the games beside it are made ready, so the next one opens with its own)
        delay(1200)
        for (d in intArrayOf(1, -1)) games.getOrNull(at + d)?.let {
            GameThemes.ahead(context, it.title, it.classic?.console?.short)
            if (it.pc != null) steamFace(context, it.title)
            // (its saves too, so its buttons stand where they will stay)
            it.classic?.let { c -> if (com.lumera.app.os.RootShell.granted || OsGames.demo) withContext(Dispatchers.IO) { runCatching { RetroLeft.look(context, c) } } }
        }
    }
    // (and its own tile is brought up behind, for the channel to sink into; not each one run past)
    LaunchedEffect(game.own) { if (turned) { delay(280); ask.show(game) } }
    // Its pictures, where none have been brought yet
    LaunchedEffect(game.own) {
        com.lumera.app.os.OsHealth.behind("a game's channel", Unit) {
            game.classic?.let { RetroLibrary.fetchArt(context, listOf(it)) }
            game.pc?.let { SteamArt.fetch(context, listOf(it.title)) }
        }
    }

    // (the game left last goes on where it was: also Dolphin's, which is still running behind; only
    // RetroArch's is promised to, as Dolphin may have been closed since)
    val left = remember(game.own, me) { game.classic != null && RetroLibrary.lastGame(context)?.path == game.classic.path && com.lumera.app.os.RetroPeople.mine(context, game.classic) }
    // (and so does every one RetroArch kept the moment of: it opens there, so the button says so)
    RetroLeft.came
    val moments = game.classic?.let(RetroLeft::knownMoments).orEmpty()
    // (as it opens, and again once its options have closed: its saves may have been deleted there)
    LaunchedEffect(game.own, options, me) {
        val c = game.classic?.takeIf(RetroLeft::keeps) ?: return@LaunchedEffect
        if (options) return@LaunchedEffect
        delay(120)
        com.lumera.app.os.OsHealth.behind("a game's kept moments", Unit) {
            // (and its title screen, for "From the beginning" to stand on)
            if (RetroLeft.look(context, c).isNotEmpty()) RetroLibrary.titleScreen(context, c)
        }
    }
    val kept = moments.firstOrNull { it.slot == RetroSaveFiles.AUTO }
    // (the others' places in it, the latest first: each a screen of its own beside the buttons)
    val seats = remember(moments) { moments.filter { it.whose != null }.sortedByDescending { it.at }.take(3).map { Seat(it.slot, it.whose!!, it.at, com.lumera.app.os.RetroPeople.profileOf(context, it.slot)) } }
    val seatScreens = remember(game.own) { androidx.compose.runtime.mutableStateMapOf<Int, RetroLeft.Moment>() }
    LaunchedEffect(seats) {
        val c = game.classic ?: return@LaunchedEffect
        if (seats.isNotEmpty()) for (s in moments.filter { m -> m.slot == RetroSaveFiles.AUTO || seats.any { it.slot == m.slot } }) if (seatScreens[s.slot]?.at != s.at)
            withContext(Dispatchers.IO) { runCatching { RetroLeft.shot(context, c, s) }.getOrNull() }?.let { seatScreens[s.slot] = it }
    }
    // (one who hasn't begun it among those who have: what the game opens with stands on their small screen)
    val opening = game.classic?.takeIf { seats.isNotEmpty() && kept == null }?.let { c ->
        val scene = rememberClassicScene(c)
        androidx.compose.runtime.produceState<ImageBitmap?>(null, c.path) { value = withContext(Dispatchers.IO) { runCatching { RetroLibrary.titleScreen(context, c) }.getOrNull() } }.value ?: scene
    }
    val continues = (left || kept != null) && game.classic != null && RetroLibrary.ownEngine(game.classic.console.short) == null

    var theirs by remember { mutableStateOf<Seat?>(null) }
    // Who was at the TV before somebody else was given their turn
    val before = remember { arrayOfNulls<String>(1) }
    /** Their turn never came (called off, or the game didn't open): the box is the one's it was. */
    fun givenBack() {
        val id = before[0] ?: return
        before[0] = null
        HomeProfiles.get(context).select(id)
        OsDayNight.follow(context)
        com.lumera.app.os.RetroPeople.me(context)
        Log.i(TAG, "the turn given back")
    }

    /** From the start's night to the channel as it was. (In the channel's own scope: an effect keyed on [starting] ends with it, and the TV stayed black.) */
    fun comeBack() {
        rise[0]?.cancel()
        GameHold.lift("the channel again")
        slow = false
        starting = false
        looking = null
        scope.launch {
            launch { lift.animateTo(0f, tween(260)) }
            // (a start called off: its film closes over it again; [com.lumera.app.os.GameSeal] opens only with the game)
            if (tear.value > 0f) launch { if (still || !com.lumera.app.os.GameSeal.sealed(shown.classic?.path)) tear.snapTo(0f) else tear.animateTo(0f, tween(240)) }
            leave.animateTo(0f, tween(220))
            Log.i(TAG, "stands again")
        }
        player.again()
        player.show(shown.title, shown.classic?.console?.short, yours)
    }

    fun stopWaking(why: String) {
        if (waking == null) return
        Log.i(TAG, "waking $why")
        wakes[0]?.cancel()
        val lit = waking?.along() ?: 0f
        scope.launch {
            // (from as light as it had become: it fell to the whole dark for a frame; visual critic 16)
            dusk.snapTo(dusk.value * (1f - lit))
            waking = null
            dusk.animateTo(0f, tween(260))
        }
    }

    fun close() {
        if (closing) return
        if (waking != null) { stopWaking("called off"); return }
        if (starting) {
            // (a disc still copied, a player still fetched, Moonlight still set up: called off. A game
            // already asked for may come all the same: the channel is back until it does)
            val asked = if (game.classic != null) RetroLibrary.launched else !com.lumera.app.os.MoonlightTune.busy
            Log.i(TAG, if (asked) "start left" else "start called off")
            if (asked) late[0] = android.os.SystemClock.uptimeMillis()
            else {
                RetroLibrary.cancelStart(); com.lumera.app.os.MoonlightTune.cancelStart()
                givenBack()
            }
            comeBack()
            return
        }
        closing = true
        Log.i(TAG, "back")
        scope.launch {
            launch { player.hush(280).join() }
            launch { tube.snapTo(0.8f) }
            // (turned to another game a moment ago: its tile may still be on its way up)
            if (ask.showing.own != game.own) { ask.show(game); repeat(6) { if (ask.spotOf != game.own) delay(16) } }
            open.animateTo(0f, tween(if (still) 160 else 380, easing = Leave))
            onDone()
        }
    }

    fun start(fresh: Boolean = false, moment: Int = RetroSaveFiles.AUTO, awakeNow: Boolean = false, /** Whose turn it is now, where it isn't the one's who was at the TV. */ turnOf: Seat? = null) {
        if (closing || starting) return
        before[0] = null
        val pc = game.pc
        if (pc != null && !awakeNow) {
            // (OK again while it wakes: the packet goes out again at once, and the light answers)
            waking?.let { w -> w.again++; return }
            if (!awake[0] && (!OsGames.demo || HomeGamesHook.pcSleeps > 0f)) {
                failed = null
                choosing = false
                options = false
                val w = Waking(pc.pcName).also { waking = it }
                Log.i(TAG, "start ${game.title}: is ${pc.pcName} awake?")
                wakes[0] = scope.launch {
                    val woke = wake(context, pc, w, seen = { awake[0] }) { scope.launch { dusk.animateTo(1f, tween(420)) } }
                    // (the picture whole again before Moonlight comes)
                    if (woke != false && w.sure) dusk.animateTo(0f, tween(if (still) 80 else 420))
                    else if (woke == false) dusk.snapTo(dusk.value * (1f - w.along()))
                    waking = null
                    if (woke != false) start(awakeNow = true)
                    else {
                        failed = "${pc.pcName} didn\u2019t wake. Turn it on, or let it wake by network in its own settings"
                        Log.i(TAG, "why: $failed")
                        dusk.animateTo(0f, tween(420))
                    }
                }
                return
            }
        }
        val aside = choosing || options
        choosing = false
        options = false
        starting = true
        failed = null
        late[0] = 0L
        theirs = turnOf
        Log.i(TAG, "start ${game.title}")
        // (asked for at the press; everything drawn here covers the wait)
        val c = game.classic
        // (its first start: the film it came in goes first, along the press; the game is on its way meanwhile)
        val isNew = c != null && com.lumera.app.os.GameSeal.sealed(c.path)
        if (turnOf != null && c != null) {
            // (the box is theirs from here, as from Profiles, and the game opens at their place. A moment
            // after the press: Home puts on their look behind, and that must not hold the light)
            Log.i(TAG, "${turnOf.name}'s turn")
            scope.launch {
                delay(if (still) 60 else 260)
                if (!starting) return@launch
                turnOf.profile?.let { p -> before[0] = HomeProfiles.get(context).active().id; HomeProfiles.get(context).select(p.id); OsDayNight.follow(context); com.lumera.app.os.RetroPeople.me(context) }
                RetroLibrary.play(context, c)
            }
        } else if (fresh && c != null) {
            // (it opens at its title: that is what fills the TV, not where it was left)
            if (looking == null) scope.launch {
                val title = withContext(Dispatchers.IO) { runCatching { RetroLibrary.titleScreen(context, c) }.getOrNull() }
                if (title != null && starting && looking == null && lift.value < 0.12f) looking = RetroLeft.Moment(Int.MIN_VALUE, 0L, title)
            }
            RetroLibrary.playFromStart(context, c)
        }
        else if (moment != RetroSaveFiles.AUTO && c != null) RetroLibrary.playAt(context, c, moment) { HomeApps.open(context, c.pkg) }
        else if (left && c != null) {
            Log.i("AllGames", "play ${game.title} (${game.shelf.name}, goes on)")
            RetroLibrary.continueGame(context, c) { HomeApps.open(context, c.pkg) }
        } else playGame(context, game)
        // (and nothing that was still being looked for is heard later, over the game)
        player.hush(300)
        rise[0] = scope.launch {
            if (isNew && !still) {
                Log.i(TAG, "its film comes off")
                tear.snapTo(0.02f)
                HomeGamesHook.filmAt?.let { h -> tear.snapTo(h); delay(1500); Log.i(TAG, "film held"); delay(24_000); HomeGamesHook.filmAt = null }
                // (and the screen comes as the film falls: a start never waits for the whole of it)
                launch { tear.animateTo(1f, tween(620, easing = androidx.compose.animation.core.LinearEasing)) }
                delay(340)
            }
            HomeGamesHook.channelLift?.let { h -> leave.snapTo(1f); lift.snapTo(h); delay(1500); Log.i(TAG, "lifted"); delay(12_000); HomeGamesHook.channelLift = null }
            launch { leave.animateTo(1f, tween(if (still) 80 else 170)) }
            // (the stage back in its place first, where it had stepped aside for the list)
            if (aside && !still) delay(300)
            if (!still) delay(90)
            lift.animateTo(1f, tween(if (still) 200 else 560, easing = Fill))
        }
    }
    LaunchedEffect(ask.again) { if (ask.again) start(fresh = ask.fresh) }

    // (the picture held over what opens, from when it fills the TV and the game has been asked for)
    LaunchedEffect(starting) {
        if (!starting || (OsGames.demo && HomeGamesHook.channelFails)) return@LaunchedEffect
        // (at its very end: what is held stands exactly where the channel has it)
        while (lift.value < 0.999f || !sent()) delay(16)
        hold()
    }
    LaunchedEffect(starting) {
        if (!starting) return@LaunchedEffect
        if (OsGames.demo && !HomeGamesHook.channelFails) { delay(if (HomeGamesHook.channelLift != null) 15_000 else 1600); onStarted(); return@LaunchedEffect }
        // (most games are up before this: a word that flashed on its way was one more thing to see)
        delay(1100)
        slow = true
        // (a disc may be copied first, a player fetched, Magisk ask: that is counted as its way there,
        // however long; the five seconds begin when the game itself has been asked for. A PC may have
        // to wake too, but Moonlight's own screen is up long before that)
        // (by the clock: counted by steps, a box drawing slowly made the five seconds a minute and more)
        var alone = 0L
        var last = android.os.SystemClock.uptimeMillis()
        while (alone < 5400) {
            delay(100)
            val now = android.os.SystemClock.uptimeMillis()
            val step = (now - last).coerceAtMost(400)
            last = now
            if (if (game.classic != null) RetroLibrary.underWay else com.lumera.app.os.MoonlightTune.busy) alone = 0L
            else if (game.classic != null && !RetroLibrary.opened) break
            else alone += step
        }
        // Nothing came over it: the channel comes back and says so, rather than a black screen
        Log.w(TAG, "${game.title} didn't open")
        failed = when {
            game.classic != null -> RetroLibrary.why ?: "It didn\u2019t open. Try again, or see what it plays in under Options"
            game.pc != null -> pcWhy(context, game.pc, awake[0])
            else -> "It didn\u2019t open. Try again, or look at App info under Options"
        }
        Log.i(TAG, "why: $failed")
        givenBack()
        comeBack()
    }

    // The game over it: the channel is gone when the owner comes back. Any other app over it (Home
    // twice, the screensaver): the music waits
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val eye = LifecycleEventObserver { _, e ->
            when (e) {
                Lifecycle.Event.ON_PAUSE -> { away = true; player.pause(); if (starting && sent() && !HomeGamesHook.channelFails) hold() }
                Lifecycle.Event.ON_RESUME -> { touched[0] = android.os.SystemClock.uptimeMillis(); away = false; if (!starting && !viewing) player.goOn() }
                // (the game has the sound and the memory: nothing of the channel's is kept under it)
                // (the screensaver over a long copy is no game: the channel stays for it)
                // (Home pressed while the PC wakes: nothing opens over what is there later)
                Lifecycle.Event.ON_STOP -> if (if (starting) shown.classic == null || RetroLibrary.launched else late[0] > 0L && android.os.SystemClock.uptimeMillis() - late[0] < 12_000) { player.release(keep = false); onStarted() } else stopWaking("left")
                else -> Unit
            }
        }
        owner.lifecycle.addObserver(eye)
        onDispose { owner.lifecycle.removeObserver(eye) }
    }

    val turnedAt = remember { longArrayOf(0L) }
    fun turn(by: Int, up: Boolean, held: Boolean): Boolean {
        val to = at + by
        // (a held key goes through the games at a pace the eye can follow; each press of its own counts)
        val t = android.os.SystemClock.uptimeMillis()
        if (held && t - turnedAt[0] < 220) return true
        if (closing || starting || music || choosing || options || to !in games.indices) return false
        turnedAt[0] = t
        stopWaking("left for another game")
        way = by
        upright = up
        turned = true
        at = to
        if (tear.value > 0f) scope.launch { tear.snapTo(0f) }
        Log.i(TAG, "turn to ${games[to].title}")
        return true
    }

    if (pictures) GamePictures(game) { pictures = false }
    // (only once the channel is up: asked for with it, its window came under the channel's)
    val up by remember { androidx.compose.runtime.derivedStateOf { open.value >= 1f } }
    val savesUp = HomeGamesHook.savesAway && up
    var savesAsked by remember { mutableIntStateOf(0) }
    if (savesUp) SavesSheet(game.classic, onOpen = { HomeGamesHook.savesAway = false; options = false; if (it.path == game.classic?.path) ask.saves = true; savesAsked++ }) { HomeGamesHook.savesAway = false }
    // (a game put back just now: its saves, once they have been read again)
    LaunchedEffect(up, savesAsked) {
        if (!up || !ask.saves) return@LaunchedEffect
        ask.saves = false
        kotlinx.coroutines.withTimeoutOrNull(2_500) { androidx.compose.runtime.snapshotFlow { game.classic?.let(RetroLeft::knownMoments).orEmpty() }.first { l -> l.any { it.slot != RetroSaveFiles.AUTO } } }
        if (!starting && !closing) { Log.i(TAG, "moments"); choosing = true }
    }
    // (a clip has a sound of its own, and nothing of the room is seen under it)
    LaunchedEffect(viewing) { if (viewing) player.pause() }
    if (viewing) CaptureViewer(hung, 0, onDeleted = { deleted++ }) { viewing = false; player.goOn() }
    // (taken off the box in its options: its channel closes too)
    fun optionsDone() { options = false; if (game.classic != null && !OsGames.demo && !RetroLibrary.has(game.classic)) { Log.i(TAG, "${game.title} is gone"); close() } }

    // Nothing touched for a while, and the game has pictures of its last evening: the lights go down and the
    // large screen goes through them, a clip first. Any press brings the room back as it stood, and does what it does
    val rests = hung.isNotEmpty() && !still && !starting && !closing && !music && !choosing && !options && !pictures && !viewing && waking == null && looking == null && failed == null && !away
    var reels by remember { mutableIntStateOf(0) }
    LaunchedEffect(reels, rests, game.own, hung) {
        played = null
        if (!rests) return@LaunchedEffect
        val after = HomeGamesHook.reelAfter?.let { (it * 1000f).toLong() } ?: 14_000L
        touched[0] = maxOf(touched[0], android.os.SystemClock.uptimeMillis() - 1)
        while (true) { val left = touched[0] + after - android.os.SystemClock.uptimeMillis(); if (left <= 0) break; delay(left) }
        val reel = withContext(Dispatchers.IO) { reelOf(context, hung) }
        if (reel.isEmpty()) return@LaunchedEffect
        Log.i(TAG, "plays itself: ${reel.size}")
        var i = 0
        while (true) {
            val c = reel[i++ % reel.size]
            if (c.clip) { played = ReelShot(c, null); delay(c.videoMs.coerceIn(4_000L, 60_000L)) }
            else {
                val pic = withContext(Dispatchers.IO) { reelPicture(context, c, if (game.pc != null) 1440 else 960) }
                if (pic != null) { played = ReelShot(c, pic); if (i == 1) Log.i(TAG, "reel stands") }
                delay(6_500)
            }
            // (one alone: it stands a minute, then the room is there again)
            if (reel.size == 1) { if (!c.clip) delay(53_500); played = null; break }
        }
    }
    val reeling by animateFloatAsState(if (played != null) 1f else 0f, tween(if (played != null) 1400 else 180, easing = FastOutSlowInEasing), label = "ChannelReel")

    // The clock of what moves, and the music's strength now; thirty times a second is enough for
    // light, and leaves the box's GPU the room
    val clock = remember { mutableFloatStateOf(0f) }
    val beat = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(still, pictures, viewing) {
        if (pictures || viewing) return@LaunchedEffect
        var last = 0L
        while (true) withFrameNanos { n ->
            if (last == 0L) last = n
            val dt = (n - last) / 1e9f
            if (dt >= 0.03f) {
                last = n
                if (!still) clock.floatValue += dt.coerceAtMost(0.1f)
                val l = player.level()
                val b = beat.floatValue
                beat.floatValue = if (l > b) b + (l - b) * 0.55f else b + (l - b) * 0.16f
            }
        }
    }

    Dialog(
        onDismissRequest = { if (options) optionsDone() else if (music) music = false else if (choosing) { choosing = false; looking = null } else close() },
        properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnBackPress = true, dismissOnClickOutside = false)
    ) {
        val view = LocalView.current
        DisposableEffect(view) {
            (view.parent as? DialogWindowProvider)?.window?.setDimAmount(0f)
            onDispose { }
        }
        // (while it sinks into its tile the keys are Home's again: an arrow right after Back was lost;
        // and a long copy never ends in the screensaver)
        LaunchedEffect(closing) { if (closing) (view.parent as? DialogWindowProvider)?.window?.addFlags(android.view.WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE) }
        DisposableEffect(starting, waking != null) { view.keepScreenOn = starting || waking != null; onDispose { view.keepScreenOn = false } }
        val color = lightOf(game)
        // Where the game's own screen stands, for the tube to settle round
        val moment = looking?.picture ?: opening ?: game.classic?.let { rememberGameScene(it) }
        val framed by androidx.compose.runtime.rememberUpdatedState(moment != null)
        fun Density.frame(size: Size): Rect? = moment?.let {
            val h = ScreenTall.toPx()
            val w = h * shapeOf(it, game)
            Rect(Offset(size.width - Side.toPx() - w, ScreenTop.toPx()), Size(w, h))
        }
        val aside by animateFloatAsState(if (music || choosing || options) 1f else 0f, tween(if (still) 0 else if (starting) 280 else 360, easing = FastOutSlowInEasing), label = "ChannelAside")
        val from = ask.spot?.takeIf { !still && it.width > 12f && it.height > 12f }
        // (the game shown now: after a turn its own cover melts back, not the one pressed)
        val picture = if (ask.cover) rememberCover(game) else null
        val art = if (game.pc != null) rememberSteamFace(game.title) else null
        androidx.compose.runtime.SideEffect {
            val size = Size(view.width.toFloat(), view.height.toFloat())
            holds[0] = look@{
                if (size.width < 1f) return@look null
                // (the line under the words goes on from where it is)
                val t = clock.floatValue
                if (moment != null) {
                    val w = minOf(size.width, size.height * shapeOf(moment, game))
                    return@look GameHold.Look(moment, Rect(Offset((size.width - w) / 2f, 0f), Size(w, size.height)), sharp = moment.height <= 480, late = !slow) { s -> StartsSaid(game, null, color, from = t, shown = s) }
                }
                val h = art?.hero ?: return@look null
                // (where the channel draws it now, its drift with it)
                val k = max(size.width / h.width, size.height / h.height) * if (still) 1f else heroGrown(clock.floatValue, 1f)
                val w = h.width * k
                val x = if (still) 0f else with(androidx.compose.ui.unit.Density(context.resources.displayMetrics.density)) { heroDrift(clock.floatValue).toPx() }
                GameHold.Look(h, Rect(Offset((size.width - w) / 2f + x, 0f), Size(w, h.height * k)), sharp = false, late = false) { s -> StartsSaid(game, art, color, from = t, shown = s) }
            }
        }

        LaunchedEffect(Unit) {
            // (the CI's stills of the way in: held there a while, as its emulator draws few frames of it)
            HomeGamesHook.channelAt?.let { h ->
                HomeGamesHook.channelAt = null
                open.snapTo(h); delay(1500); Log.i(TAG, "held"); delay(20_000)
            }
            // (the tube sets off for the game's screen as the zoom comes to rest, not after it: it
            // went across the words while they could already be used; visual critic 12)
            val round = launch {
                while (open.value < 0.9f) withFrameNanos { }
                if (framed && !still) settle.animateTo(1f, tween(440, easing = FastOutSlowInEasing))
                else tube.animateTo(0f, tween(420, easing = FastOutSlowInEasing))
            }
            open.animateTo(1f, tween(if (still) 200 else 700, easing = if (still) FastOutSlowInEasing else Grow))
            Log.i(TAG, "zoomed")
            round.join()
            settle.snapTo(1f)
            tube.snapTo(0f)
        }
        // For the CI's pictures: said once the frame that shows the game whole has gone to the screen
        LaunchedEffect(game.own, pictures) {
            if (pictures) return@LaunchedEffect
            while (open.value < 1f) delay(30)
            delay(if (still) 60 else 900)
            if (android.os.Build.VERSION.SDK_INT >= 30) {
                view.viewTreeObserver.registerFrameCommitCallback { Log.i(TAG, "showing ${game.title}") }
                view.invalidate()
            } else Log.i(TAG, "showing ${game.title}")
        }

        /** Where the channel's edges are, from the tile (0) to the whole screen (1). */
        fun edges(size: Size, p: Float): Rect {
            val whole = Rect(Offset.Zero, size)
            // (sunk back into its own tile only: another game's tile is somewhere else)
            val start = ask.spot?.takeIf { !still && it.width > 12f && it.height > 12f && ask.spotOf == games[at].own } ?: Rect(Offset(size.width * 0.12f, size.height * 0.12f), Size(size.width * 0.76f, size.height * 0.76f))
            return lerp(start, whole, p)
        }
        fun corner(d: Density, p: Float) = with(d) { 16.dp.toPx() } * (1f - p)

        // (the pictures it can wear stand on the night alone, in the game's light: nothing of what the
        // channel was opened over is read through them; whole-OS round 65)
        // (nor under the sheet of its saves: the two were read through one another; visual critic 17)
        val covered = pictures || savesUp
        val away by animateFloatAsState(if (covered) 0f else 1f, tween(if (covered) 120 else 260), label = "ChannelAway")
        if (away < 1f) Box(Modifier.fillMaxSize().drawBehind {
            drawRect(Night.copy(alpha = open.value))
            drawRect(Brush.radialGradient(0f to color.copy(alpha = 0.3f * (1f - away)), 1f to Color.Transparent, center = Offset(size.width * 0.2f, size.height * 0.4f), radius = size.width * 0.6f))
        })
        Box(
            Modifier
                .fillMaxSize()
                .onPreviewKeyEvent { e -> if (e.nativeKeyEvent.action == KeyEvent.ACTION_DOWN) { touched[0] = android.os.SystemClock.uptimeMillis(); if (played != null) { Log.i(TAG, "the room again"); reels++ } }; false }
                .graphicsLayer { alpha = away }
                .drawBehind { drawRect(Night.copy(alpha = 0.72f * open.value)) }
        ) {
            // The channel, seen through its edges
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val p = open.value
                        if (still) alpha = p
                        else if (p < 1f) {
                            alpha = (p / 0.1f).coerceAtMost(1f)
                            shape = Edges(edges(size, p), corner(this, p))
                            clip = true
                        }
                    }
            ) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            val p = open.value
                            if (!still && p < 1f) {
                                val r = edges(size, p)
                                val s = max(r.width / size.width, r.height / size.height)
                                transformOrigin = TransformOrigin(0f, 0f)
                                scaleX = s
                                scaleY = s
                                translationX = r.center.x - size.width * s / 2f
                                // (a wide tile shows it from near its top, so the game's screen isn't cut
                                // flat by the tile's edge on the way; visual critic 12)
                                translationY = r.top - 0.2f * (size.height * s - r.height)
                            }
                        }
                        .background(Night)
                ) {
                    // (one dusk for all of them: it doesn't begin anew with every game turned to)
                    var lowPad by remember { mutableStateOf<OsGames.Pad?>(null) }
                    val sun = rememberDusk { lowPad = it }
                    AnimatedContent(
                        at,
                        transitionSpec = {
                            if (still) fadeIn(tween(160)) togetherWith fadeOut(tween(120))
                            else if (upright) (slideInVertically(tween(420, easing = Arrive)) { h -> way * h / 6 } + fadeIn(tween(200))) togetherWith
                                (slideOutVertically(tween(360, easing = Arrive)) { h -> -way * h / 7 } + fadeOut(tween(160)))
                            else (slideInHorizontally(tween(520, easing = Arrive)) { w -> way * w / 4 } + fadeIn(tween(220))) togetherWith
                                (slideOutHorizontally(tween(420, easing = Arrive)) { w -> -way * w / 5 } + fadeOut(tween(180)))
                        },
                        label = "Channel",
                        modifier = Modifier.fillMaxSize()
                    ) { i ->
                        ChannelFace(games[i], dusk = sun, onAwake = { if (i == at) awake[0] = it }, waking = i == at && waking?.sure == true, night = { if (i == at) { clock.floatValue; dusk.value * (1f - (waking?.along() ?: 0f)) } else 0f }, over = (played?.picture ?: looking?.picture ?: opening).takeIf { i == at }, film = played?.c?.takeIf { i == at && it.clip }, kept = played?.c.takeIf { i == at }, reel = { if (i == at) reeling else 0f }, first = !turned, lift = { lift.value }, leave = { leave.value }, aside = { aside }, lit = { if (turned || still) 1f else ((settle.value - 0.8f) / 0.2f).coerceIn(0f, 1f) }, clock = { clock.floatValue }, beat = { beat.floatValue }, torn = { if (i == at) tear.value else 0f })
                    }
                    // (the dusk says what it is as it falls, and leaves the room to itself again)
                    LaunchedEffect(lowPad) { if (lowPad != null) { delay(6_000); lowPad = null } }
                    val pad = remember { arrayOfNulls<OsGames.Pad>(1) }.also { if (lowPad != null) it[0] = lowPad }[0]
                    val told by animateFloatAsState(if (lowPad != null && !starting) 1f else 0f, tween(if (lowPad != null) 420 else 260), label = "DuskSaid")
                    if (pad != null && told > 0f) Row(Modifier.align(Alignment.BottomEnd).padding(end = Side, bottom = 58.dp).graphicsLayer { alpha = told }, verticalAlignment = Alignment.CenterVertically) {
                        BatteryMark(pad.battery ?: 0, false)
                        Spacer(Modifier.width(9.dp))
                        BasicText("${OsGames.shortName(pad)} ${pad.battery}%", style = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = 13.sp, color = Color.White.copy(alpha = 0.86f)), maxLines = 1)
                    }
                    ChannelControls(
                        game, games.getOrNull(at - 1), games.getOrNull(at + 1), color, player,
                        continues = continues, left = kept?.at ?: 0L, seats = seats, screens = seatScreens, opening = opening, hung = hung, reel = { reeling },
                        saves = moments.any { it.slot != RetroSaveFiles.AUTO } || choosing,
                        said = failed, waking = waking,
                        busy = starting,
                        picking = music || choosing || options, aside = { max(aside, leave.value) },
                        open = { open.value }, beat = { beat.floatValue }, clock = { clock.floatValue },
                        onStart = ::start,
                        onOptions = { if (!starting && !closing) { Log.i(TAG, "options"); options = true } },
                        onMoments = { if (!starting && !closing) { Log.i(TAG, "moments"); choosing = true } },
                        onMusic = { if (!starting && !closing) { Log.i(TAG, "music"); music = true } },
                        onBack = ::close,
                        onTurn = { by, up, held -> turn(by, up, held) },
                        // (the large screen shows whose place the light is on)
                        onSeat = { s -> if (!choosing && !starting) looking = s?.let { seatScreens[it.slot] ?: RetroLeft.Moment(it.slot, it.at, DarkScreen) } },
                        onTheirTurn = { s -> if (!starting && !closing) start(turnOf = s) },
                        onKept = { if (hung.isNotEmpty() && !starting && !closing) { Log.i(TAG, "captures"); viewing = true } }
                    )
                    if (choosing) game.classic?.let { c -> MomentPicker(c, moments, color, onLook = { looking = it }, onFresh = { start(fresh = true) }, onStart = { start(moment = it) }) }
                    if (options) OptionPicker(game, color, onDone = ::optionsDone, onFresh = { start(fresh = true) }, onPictures = { Log.i(TAG, "pictures"); pictures = true }, kept = hung.size, onKept = { Log.i(TAG, "captures"); viewing = true })
                    if (music) MusicPicker(game, player, color, yours, onDone = { music = false })
                }
                // The pressed cover's own picture, growing with the edges and melting into the screen behind it
                if (picture != null && from != null) Box(Modifier.fillMaxSize().drawBehind {
                    val p = open.value
                    val a = 1f - p / 0.62f
                    if (a <= 0f) return@drawBehind
                    val r = edges(size, p)
                    val s = max(r.width / picture.width, r.height / picture.height)
                    drawImage(
                        picture,
                        dstOffset = IntOffset((r.center.x - picture.width * s / 2f).toInt(), (r.center.y - picture.height * s / 2f).toInt()),
                        dstSize = IntSize((picture.width * s).toInt(), (picture.height * s).toInt()),
                        alpha = a
                    )
                })
            }
            // Its edge: a tube of the game's own colour, lit as it leaves the tile, dark once the screen is whole
            if (!still) Canvas(Modifier.fillMaxSize()) {
                val f = frame(size)
                val l = lift.value
                if (l > 0f) {
                    // (the start: the game's own screen grows from where it stands to as tall as the TV,
                    // in its own shape, as the game itself opens: cut to the TV's it lost its top line
                    // and jumped as the game came; visual critic 12)
                    val g = (l / 0.72f).coerceAtMost(1f)
                    if (f != null && moment != null) {
                        val w = minOf(size.width, size.height * shapeOf(moment, game))
                        val r = lerp(f, Rect(Offset((size.width - w) / 2f, 0f), Size(w, size.height)), g)
                        val c = 20.dp.toPx() * (1f - g)
                        drawRect(Night.copy(alpha = g))
                        fills(moment, r, c, glass = 1f - l / 0.3f)
                        neonTube(r, c, color, (1f - (l - 0.56f) / 0.2f).coerceIn(0f, 1f))
                    }
                    return@Canvas
                }
                val a = tube.value * (open.value / 0.06f).coerceAtMost(1f)
                if (a <= 0.01f) return@Canvas
                val g = settle.value
                // (dimmer while it crosses the words)
                if (!closing && f != null && g > 0f) neonTube(lerp(edges(size, open.value), f, g), 20.dp.toPx() * g, color, a * (1f - 0.62f * sin(Math.PI.toFloat() * g)))
                else neonTube(edges(size, open.value), corner(this, open.value), color, a)
            }
            // The start: the game's light over everything, then night for the game to open in
            Canvas(Modifier.fillMaxSize()) {
                val l = lift.value
                if (l <= 0f) return@Canvas
                val f = frame(size)
                // (not over a PC game's art: that clears and stands whole instead)
                if (!still && (f != null || game.pc == null)) {
                    // (a breath of the game's light from where its picture is, gone as the picture is whole)
                    val glow = (if (l < 0.25f) l / 0.25f else 1f - (l - 0.25f) / 0.5f).coerceIn(0f, 1f)
                    val from = f?.center ?: Offset(size.width * 0.66f, size.height * 0.46f)
                    drawRect(
                        Brush.radialGradient(
                            0f to lerp(color, Color.White, 0.6f).copy(alpha = 0.34f * glow), 0.4f to color.copy(alpha = 0.16f * glow), 1f to Color.Transparent,
                            center = from, radius = size.width * (0.3f + 0.5f * l)
                        )
                    )
                }
                // (its own picture stands until the game itself has drawn; only where there is none does it go dark)
                if (still || (f == null && art?.hero == null)) drawRect(Night.copy(alpha = ((l - 0.8f) / 0.2f).coerceIn(0f, 1f) * 0.96f))
            }
            // A PC's game: its name stays, and what is under way is said under it (the whole TV was one colour without a word; whole-OS round 67)
            // (a classic one that takes its time says it the same way, over its own screen)
            val word by animateFloatAsState(if (slow) 1f else 0f, tween(if (slow) 220 else 120), label = "ChannelStarting")
            if (starting && (art?.hero != null || moment != null && word > 0f)) Box(Modifier.fillMaxSize()) {
                StartsSaid(game, art, color, shown = { if (art?.hero != null) leave.value else word }) { clock.floatValue }
                if (slow) Row(Modifier.align(Alignment.BottomStart).padding(start = Side, bottom = 22.dp)) { SheetHint("Back", "Cancel") }
            }
            // Whose turn it became: their face goes from its corner to the middle, and out into the night as the game comes
            val turnDensity = androidx.compose.ui.platform.LocalDensity.current
            theirs?.takeIf { starting }?.let { s -> TurnFace(s, at = { sz, l -> with(turnDensity) { frame(sz) }?.center?.let { c -> androidx.compose.ui.geometry.lerp(c, Offset(sz.width / 2f, sz.height / 2f), (l / 0.72f).coerceAtMost(1f)) } ?: Offset(sz.width / 2f, sz.height / 2f) }) { lift.value } }
            // (never over the channel come back: the reason stands there then; visual critic 15)
            if (starting && word > 0f && art?.hero == null && moment == null) Box(Modifier.fillMaxSize().graphicsLayer { alpha = word }, contentAlignment = Alignment.Center) { StartingWord("Starting ${game.title}", color, cancel = slow) { clock.floatValue } }
        }
    }
}

/** A window's shape anywhere in its layer: the channel's edges on their way from the tile. */
private class Edges(private val r: Rect, private val corner: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density) =
        if (corner < 0.5f) Outline.Rectangle(r) else Outline.Rounded(RoundRect(r, CornerRadius(corner)))
}

/** A game's own picture in [r], whole, its screen's glass over it as far as [glass]. */
private fun DrawScope.fills(scene: ImageBitmap, r: Rect, corner: Float, glass: Float) {
    val hole = androidx.compose.ui.graphics.Path().apply { addRoundRect(RoundRect(r, CornerRadius(corner))) }
    clipPath(hole) {
        drawImage(
            scene,
            srcOffset = IntOffset.Zero, srcSize = IntSize(scene.width, scene.height),
            dstOffset = IntOffset(r.left.toInt(), r.top.toInt()), dstSize = IntSize(kotlin.math.ceil(r.width).toInt() + 1, kotlin.math.ceil(r.height).toInt() + 1),
            filterQuality = pixelsOf(scene)
        )
        glassOver(r, glass)
    }
}

/**
 * A lit neon tube round [r]: its glow in eight widths, falling off by the square so no step of it is
 * seen (three widths read as frames round one another; visual critic 12), its glass near white.
 */
private fun DrawScope.neonTube(r: Rect, corner: Float, color: Color, a: Float) {
    if (a <= 0.01f) return
    val c = CornerRadius(corner)
    fun line(w: Float, of: Color) = drawRoundRect(of, topLeft = r.topLeft, size = r.size, cornerRadius = c, style = Stroke(w))
    for (i in 8 downTo 1) line((4 * i).dp.toPx(), color.copy(alpha = 0.42f * (17 - 2 * i) / 64f * a))
    line(3.dp.toPx(), lerp(color, Color.White, 0.62f).copy(alpha = a))
}

/** The tube's foot gone to a sunset ([rememberDusk]: up to 1), or its light on the way up over the whole of it (1 to 2). */
private fun DrawScope.duskTube(r: Rect, corner: Float, sun: Float, a: Float) {
    val k = (if (sun <= 1f) sun else 1f - ((sun - 1.55f) / 0.45f).coerceIn(0f, 1f)) * a
    if (k <= 0.01f) return
    val up = (sun - 1f).coerceIn(0f, 1f)
    // (how high it reaches: under half of it at dusk, over its top at sunrise)
    val top = r.bottom - r.height * (0.6f + 1.2f * up)
    val amber = lerp(Color(0xFFFF7A3C), Color(0xFFFFD27A), up)
    fun line(w: Float, of: Color) = drawRoundRect(
        Brush.verticalGradient(0f to of.copy(alpha = 0f), 0.55f to of.copy(alpha = of.alpha * 0.55f), 1f to of, startY = top, endY = r.bottom), r.topLeft, r.size, CornerRadius(corner), style = Stroke(w)
    )
    for (i in 8 downTo 1) line((4.6f * i).dp.toPx(), amber.copy(alpha = 0.56f * (17 - 2 * i) / 64f * k))
    line(3.2.dp.toPx(), lerp(amber, Color.White, 0.12f + 0.4f * up).copy(alpha = k))
    onFloor(Offset(r.center.x, r.bottom + 28.dp.toPx()), r.width * 0.8f, 52.dp.toPx(), amber.copy(alpha = 0.78f * k))
}

/** What a screen's own glass does to its picture: faint lines across it, dimmer to its corners, a soft light across its top. */
private fun DrawScope.glassOver(r: Rect, a: Float) {
    if (a <= 0.01f) return
    val step = r.height / 112f
    var y = 0f
    while (y < r.height) {
        drawRect(Color.Black.copy(alpha = 0.13f * a), topLeft = Offset(r.left, r.top + y), size = Size(r.width, step * 0.4f))
        y += step
    }
    drawRect(Brush.radialGradient(0.6f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.42f * a), center = r.center, radius = r.width * 0.66f), topLeft = r.topLeft, size = r.size)
    drawRect(Brush.linearGradient(0f to Color.White.copy(alpha = 0.1f * a), 0.34f to Color.Transparent, start = r.topLeft, end = Offset(r.left + r.width * 0.6f, r.bottom)), topLeft = r.topLeft, size = r.size)
}

/** Light (or shadow) lying on the floor round [at], [across] to each side: a round one pressed flat, so it is gone on every side before it ends. */
private fun DrawScope.onFloor(at: Offset, across: Float, tall: Float, of: Color) {
    if (across <= 0f) return
    withTransform({ scale(1f, tall / across, at) }) {
        drawCircle(
            Brush.radialGradient(0f to of, 0.35f to of.copy(alpha = of.alpha * 0.62f), 0.7f to of.copy(alpha = of.alpha * 0.18f), 1f to of.copy(alpha = 0f), center = at, radius = across),
            radius = across, center = at
        )
    }
}

// ---------------------------------------------------------------------------------------------
// The game's own picture

/** Everything a channel shows of its game but the buttons: its light, its picture or its screen and box, its name. */
@Composable
private fun ChannelFace(g: AnyGame, /** How low the controller in use is ([rememberDusk]). */ dusk: () -> Float, /** Its PC seen awake on the network, or not. */ onAwake: (Boolean) -> Unit, /** Its PC is being woken. */ waking: Boolean, /** How dark it stands while its PC sleeps. */ night: () -> Float, over: ImageBitmap?, /** A clip of it playing on its screen. */ film: com.lumera.app.overlay.GameCapture.Capture?, /** The kept one that stands there as the room plays itself. */ kept: com.lumera.app.overlay.GameCapture.Capture?, /** How far the lights are down for it. */ reel: () -> Float, first: Boolean, lift: () -> Float, leave: () -> Float, aside: () -> Float, lit: () -> Float, clock: () -> Float, beat: () -> Float, /** How far off its film is, as its first start tears it. */ torn: () -> Float = { 0f }) {
    val color = lightOf(g)
    val steam = if (g.pc != null) rememberSteamArt(g.title) else Triple(null, null, null)
    val hero = steam.second
    val logo = steam.third
    val cover = rememberCover(g)
    val scene = over ?: g.classic?.let { rememberGameScene(it) }
    val still = OsAccess.still
    Box(Modifier.fillMaxSize().background(Night)) {
        if (hero != null) {
            // (a slow drift, so a still picture lives)
            // (it goes out into the night beside the words over a short way, rather than each colour being
            // mixed with it: a yellow stood grey there, or olive; games critic 13)
            Image(
                hero, null, contentScale = ContentScale.Crop, alignment = Alignment.TopCenter,
                modifier = Modifier.fillMaxSize().drawWithContent {
                    drawContent()
                    val k = (1f - lift() / 0.43f).coerceIn(0f, 1f)
                    // (the night laid over it, as it stands on the night: cut out of the picture, it was a
                    // whole screen's layer more in every frame of its drift; speed critic round 28)
                    if (k > 0f) {
                        intoNight(k, 0.34f, 0.66f, lean = 0.26f, over = Night)
                        // (the game's own light on the room beside it: that half stood switched off; visual critic 18)
                        drawRect(Brush.radialGradient(0f to color.copy(alpha = 0.16f * k), 0.5f to color.copy(alpha = 0.07f * k), 1f to color.copy(alpha = 0f), center = Offset(size.width * 0.5f, size.height * 0.45f), radius = size.width * 0.6f))
                    }
                }.graphicsLayer {
                    val s = heroGrown(clock(), lift())
                    scaleX = s; scaleY = s
                    translationX = heroDrift(clock()).toPx()
                    // (from its top edge: grown from its middle, its foot came up as scraps under the start)
                    transformOrigin = TransformOrigin(0.5f, 0f)
                }
            )
            // (the room plays itself: the owner's own pictures of it, where its own stood)
            val down by remember { androidx.compose.runtime.derivedStateOf { reel() > 0.01f } }
            if (kept != null || down) {
                var last by remember { mutableStateOf(kept to over) }
                if (kept != null && kept.uri != last.first?.uri) last = kept to over
                Box(Modifier.fillMaxSize().graphicsLayer { alpha = reel() }) {
                    androidx.compose.animation.Crossfade(last, animationSpec = tween(700), label = "ChannelReelWide") { (c, pic) ->
                        if (c?.clip == true) ReelClip(c, Modifier.fillMaxSize())
                        else if (pic != null) Image(pic, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                    }
                }
            }
            // (its PC asleep: the picture stands in the dark and comes up as the PC does)
            Box(Modifier.fillMaxSize().drawBehind { val n = night(); if (n > 0.003f) drawRect(Night.copy(alpha = 0.74f * n)) })
            // (the start: the night behind the words lifts, and the picture stands whole a moment)
            Box(Modifier.fillMaxSize().drawBehind {
                val k = (1f - lift() / 0.43f).coerceIn(0f, 1f)
                    .let { it * (1f - 0.5f * reel()) }
                if (k <= 0f) return@drawBehind
                // (the foot wholly night, so nothing of the picture is left as a strip along it)
                drawRect(Brush.verticalGradient(0.54f to Color.Transparent, 0.78f to Night.copy(alpha = 0.55f * k), 0.94f to Night.copy(alpha = 0.96f * k), 1f to Night.copy(alpha = k)))
            })
        } else {
            // The room lit by the game's own screen: one colour, its strongest, thrown wide from where
            // the screen stands and gone before the words, stronger with the music (a field of all its
            // colours, a console's colour and two nights over each other fought; whole-OS round 61)
            Box(Modifier.fillMaxSize().drawBehind {
                val b = beat()
                // (the room playing itself: its lights go down, and what is left of them is round the screen)
                val r = reel()
                val dim = 1f - 0.65f * r
                val warm = color.red > 0.8f && color.green in 0.35f..0.85f && color.blue < 0.45f
                // (it goes with the screen as that steps aside for a list: left behind, the list's own
                // shade cut it into a pillar; visual critic 15)
                val from = Offset(size.width * (0.74f - 0.24f * r) - 330.dp.toPx() * aside(), size.height * (0.4f + 0.05f * r))
                drawRect(
                    Brush.radialGradient(
                        // (over the night itself, not its blue: that put out a gold or an orange to grey, with a
                        // band of navy beside it; visual critic 16)
                        // (a gold goes down by way of a deep amber: straight into the night it stood brown; visual critic 17)
                        0f to lerp(Night, color, (if (warm) 0.42f + 0.16f * b else 0.54f + 0.18f * b) * dim), (if (warm) 0.55f else 0.34f) to (if (warm) lerp(Night, Color(0xFF5A2E08), (0.66f + 0.1f * b) * dim) else lerp(Night, color, (0.3f + 0.1f * b) * dim)),
                        0.78f to (if (warm) lerp(Night, Color(0xFF5A2E08), 0.22f * dim) else lerp(Night, color, 0.09f * dim)), 1f to Night.copy(alpha = 0f),
                        center = from, radius = size.width * 0.62f
                    )
                )
                drawRect(Brush.verticalGradient(0.6f to Color.Transparent, 0.9f to Night.copy(alpha = 0.86f), 1f to Night))
            })
            val stage = remember { mutableIntStateOf(0) }
            Box(
                Modifier.fillMaxSize().onSizeChanged { stage.intValue = it.width }.graphicsLayer {
                    // (the music chosen: the stage steps aside for the list and plays on)
                    val s = 1f - 0.12f * aside()
                    scaleX = s; scaleY = s
                    translationX = -330.dp.toPx() * aside()
                    transformOrigin = TransformOrigin(0.68f, 0.45f)
                }
            ) {
                if (scene != null) GameScreen(
                    scene, color, beat, lit = { lit() * (1f - 0.45f * reel()) }, film = film, melt = if (kept != null) 700 else 200,
                    aspect = shapeOf(scene, g), dusk = dusk,
                    // (the start draws it itself, on its way to the TV's edges)
                    modifier = Modifier.align(Alignment.TopEnd).padding(end = Side, top = ScreenTop).graphicsLayer {
                        alpha = if (lift() > 0f && !still) 0f else 1f
                        // (the lights down: it comes forward into the middle of the room, and is never quite still there)
                        val r = reel()
                        if (r > 0f) {
                            val s = 1f + (ReelTall / ScreenTall - 1f) * r
                            scaleX = s; scaleY = s
                            val t = clock()
                            translationX = (size.width / 2f + Side.toPx() - stage.intValue / 2f) * r + (if (still) 0f else 6.dp.toPx() * sin(t / 7f) * r)
                            translationY = (ReelMiddle.toPx() - ScreenTop.toPx() - size.height / 2f) * r + (if (still) 0f else 3.dp.toPx() * sin(t / 9f) * r)
                        }
                    }
                )
                val spin = remember { Animatable(if (still) 0f else 1f) }
                LaunchedEffect(Unit) { if (!still) { delay(if (first) 120 else 40); spin.animateTo(0f, tween(1100, easing = Arrive)) } }
                // (the way in: from flat, as its tile showed it; the next game's: turning in from its spine)
                // (the start: it turns to its spine and goes down through the floor, as a game goes in)
                val angle = { -26f + (if (first) 26f else 118f) * spin.value + (if (still) 0f else 4f * sin(clock() / 2.6f) - (if (scene != null) 52f * leave() else 0f)) }
                val place = Modifier.align(Alignment.TopStart).offset(x = if (scene != null) 404.dp else 500.dp, y = if (scene != null) 176.dp else 84.dp)
                    .size(width = if (scene != null) 230.dp else 360.dp, height = if (scene != null) 214.dp else 300.dp)
                    // (the start: out of the way of its screen; the only thing there is, it comes forward itself)
                    .graphicsLayer {
                        if (scene != null) {
                            val l = leave()
                            alpha = (1f - l * l) * (1f - reel())
                            if (!still) translationY = 74.dp.toPx() * l
                        } else if (!still) {
                            val l = lift()
                            scaleX = 1f + 0.5f * l; scaleY = scaleX; alpha = 1f - l * l
                        }
                    }
                // (no box known anywhere: one of the OS's own, in its console's colour)
                val context = LocalContext.current
                val isNew = com.lumera.app.os.GameSeal.sealed(g.classic?.path)
                val tearing by remember { androidx.compose.runtime.derivedStateOf { torn() > 0f } }
                // (a box that is only the screen's own picture once more: the OS's own instead, unless the owner chose it)
                GameFaces.changed
                val again by androidx.compose.runtime.produceState(false, cover, scene, g.title, GameFaces.changed) {
                    value = cover != null && scene != null && withContext(Dispatchers.Default) { !GameFaces.has(context, g.title, GameFaces.Slot.Cover) && lookOf(cover)?.let { a -> lookOf(scene)?.let { b -> alike(a, b) } } == true }
                }
                (cover.takeIf { !again } ?: rememberOwnBox(context, g))?.let { GameBox(it, color, angle, beat, place, film = if (isNew || tearing) torn else null) }
            }
        }
        // (a PC game has no screen with an edge here: its picture's foot takes the dusk)
        if (g.classic == null) Box(Modifier.fillMaxSize().drawBehind {
            val sun = dusk()
            val k = if (sun <= 1f) sun else 1f - ((sun - 1.55f) / 0.45f).coerceIn(0f, 1f)
            if (k > 0.01f) {
                val up = (sun - 1f).coerceIn(0f, 1f)
                val amber = lerp(Color(0xFFFF7A3C), Color(0xFFFFD27A), up)
                drawRect(Brush.radialGradient(0f to amber.copy(alpha = 0.42f * k), 0.5f to amber.copy(alpha = 0.14f * k), 1f to amber.copy(alpha = 0f), center = Offset(size.width * 0.72f, size.height * (1.04f - 0.6f * up)), radius = size.width * 0.42f))
            }
        })
        // (the room playing itself: when what is seen was kept, under it)
        // (its words go out with it, not before)
        val keptLast = remember { arrayOfNulls<com.lumera.app.overlay.GameCapture.Capture>(1) }
        if (kept != null) keptLast[0] = kept
        val dark by remember { androidx.compose.runtime.derivedStateOf { reel() > 0.01f } }
        keptLast[0]?.takeIf { kept != null || dark }?.let { k ->
            val said = momentSaid(k.at).replaceFirstChar { it.uppercase() }
            BasicText(
                said, style = TextStyle(fontFamily = OutfitFamily, fontSize = 14.sp, color = Color.White.copy(alpha = 0.78f), shadow = Shadow(Color(0xB0000000), blurRadius = 12f)), maxLines = 1,
                modifier = Modifier.align(Alignment.BottomEnd).padding(end = Side, bottom = 50.dp).graphicsLayer { alpha = reel() }
            )
        }
        // Its name, lit like a sign; where it plays over it, what is known of it under it
        // (once, as the channel opens: a sign that flickered at every game was restless)
        val ignite = remember { Animatable(if (still || !first) 1f else 0f) }
        LaunchedEffect(Unit) {
            if (still || !first) return@LaunchedEffect
            delay(260)
            ignite.animateTo(1f, keyframes { durationMillis = 640; 0.8f at 60; 0.15f at 130; 0.9f at 220; 0.4f at 290; 1f at 430 })
        }
        val context = LocalContext.current
        // (not where the line under the buttons says when it was left: said twice, and the name stood higher for it)
        // (nor for any other whose saves are looked for: the name moved as they were found; visual critic 15)
        val facts = remember(g.key) { if (g.classic?.let(RetroLeft::keeps) == true) "" else factsOf(context, g, saves = false) }
        Column(
            Modifier.align(Alignment.BottomStart).padding(start = Side, bottom = ButtonsFoot + 74.dp).width(if (hero != null || scene == null) 420.dp else 338.dp).graphicsLayer { alpha = (1f - max(aside(), leave())) * (1f - reel()); compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.ModulateAlpha }
        ) {
            // (its name is the start's own from there: drawn by both, it was seen twice; visual critic 17)
            WhereLine(g, waking, onAwake)
            Spacer(Modifier.height(8.dp))
            if (logo != null) NameMark(logo, g.title) { 0.3f + 0.7f * ignite.value }
            else {
                val size = when { g.title.length <= (if (scene == null) 24 else 18) -> 42.sp; g.title.length <= 34 -> 35.sp; else -> 28.sp }
                val style = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = size, lineHeight = size * 1.06f, color = Color.White)
                Box {
                    // (the glow under it, moving with the music; the words themselves stay steady to read)
                    BasicText(
                        keepLastWord(g.title),
                        style = style.copy(color = lerp(color, Color.White, 0.3f), shadow = Shadow(color, blurRadius = 42f)),
                        maxLines = 3, overflow = TextOverflow.Ellipsis,
                        // (each stroke by its own alpha: a layer of its own cut the glow square at the words' edges)
                        modifier = Modifier.graphicsLayer { alpha = ignite.value * (0.55f + 0.45f * beat()); compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.ModulateAlpha }
                    )
                    BasicText(
                        keepLastWord(g.title), style = style, maxLines = 3, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.graphicsLayer { alpha = 0.35f + 0.65f * ignite.value }
                    )
                }
            }
            if (facts.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                BasicText(
                    facts,
                    style = TextStyle(fontFamily = OutfitFamily, fontSize = 14.sp, lineHeight = 19.sp, color = Color.White.copy(alpha = 0.76f), shadow = Shadow(Color(0xB0000000), blurRadius = 12f)),
                    maxLines = 2, overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/** A PC game's own lettering, as large as its shape lets it be there. */
@Composable
private fun NameMark(logo: ImageBitmap, title: String, lit: () -> Float) {
    val aspect = (logo.width / logo.height.toFloat()).coerceIn(0.5f, 12f)
    val tall = kotlin.math.sqrt(22000f / aspect).coerceIn(56f, 132f)
    val across = (tall * aspect).coerceAtMost(400f)
    Image(
        logo, title, contentScale = ContentScale.Fit, alignment = Alignment.BottomStart,
        modifier = Modifier.size(across.dp, (across / aspect).dp).graphicsLayer { alpha = lit() }
    )
}

/** What [g]'s start says over its picture ([StartsThere]); with no [clock] given, by one of its own. */
@Composable
private fun StartsSaid(g: AnyGame, art: SteamFace?, color: Color, /** Where that clock begins. */ from: Float = 0f, /** How far it has come, its night with it. */ shown: () -> Float = { 1f }, clock: (() -> Float)? = null) {
    val own = remember { mutableFloatStateOf(from) }
    if (clock == null) LaunchedEffect(Unit) { val first = withFrameNanos { it }; while (true) withFrameNanos { own.floatValue = from + (it - first) / 1e9f } }
    StartsThere(if (g.pc != null) "Starting on ${g.pc.pcName}" else "Starting", color, clock ?: { own.floatValue }, shown) {
        val logo = art?.logo
        if (logo != null) NameMark(logo, g.title) { 1f }
        else {
            val size = when { g.title.length <= 18 -> 42.sp; g.title.length <= 34 -> 35.sp; else -> 28.sp }
            BasicText(
                keepLastWord(g.title), style = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = size, lineHeight = size * 1.06f, color = Color.White, shadow = Shadow(Color(0xB0000000), blurRadius = 18f)),
                maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.width(400.dp)
            )
        }
    }
}

/** A PC game's wide picture, never quite still: how large it stands [t] seconds on, [lift] of the way into the start, and how far to the side. */
private fun heroGrown(t: Float, lift: Float): Float = 1.05f + 0.03f * sin(t / 9f) + 0.1f * lift
private fun heroDrift(t: Float) = (sin(t / 13f) * 10f).dp

/**
 * What was just drawn gone into the night left of [from] (of its width) and whole right of [to], [k]
 * of the way. Its colours go first, close to where it is all but dark, so none of them is ever seen
 * mixed with the blue of the night.
 */
internal fun DrawScope.intoNight(k: Float, from: Float, to: Float, /** How far its edge leans, as a light's does (0: upright, a wall). */ lean: Float = 0f, /** What the picture stands on, laid over it; null cuts the picture itself (it needs a layer of its own). */ over: Color? = null) {
    val span = to - from
    fun at(x: Float) = from + span * x
    // (across the picture, turned a little so that it reaches further in at the top than at the foot)
    val start = Offset(0f, size.height / 2f)
    val end = Offset(size.width, size.height / 2f + size.width * lean)
    drawRect(
        Brush.linearGradient(0f to NightBlue.copy(alpha = k), at(0.3f) to NightBlue.copy(alpha = k), at(if (lean > 0f) 0.86f else 0.5f) to NightBlue.copy(alpha = 0f), start = start, end = end),
        blendMode = androidx.compose.ui.graphics.BlendMode.Color
    )
    fun left(a: Float) = (a + (1f - a) * (1f - k)).let { over?.copy(alpha = 1f - it) ?: Color.Black.copy(alpha = it) }
    drawRect(
        Brush.linearGradient(0f to left(0f), from to left(0f), at(0.36f) to left(0.04f), at(0.6f) to left(0.26f), at(0.82f) to left(0.8f), to to left(1f), start = start, end = end),
        blendMode = if (over != null) androidx.compose.ui.graphics.BlendMode.SrcOver else androidx.compose.ui.graphics.BlendMode.DstIn
    )
}

/** The game's screen in the channel: how tall, and how far from the top. */
internal val ScreenTall = 284.dp
/** and with the room's lights down, and how far down the TV its middle is then. */
private val ReelTall = 412.dp
private val ReelMiddle = 240.dp
internal val ScreenTop = 78.dp

/** A console for the TV showed 4:3 whatever its pixels; a handheld has its own screen's shape. */
internal fun shapeOf(scene: ImageBitmap, g: AnyGame): Float =
    (scene.width / scene.height.toFloat()).let { if (it in 1.05f..1.45f && !handheld(g)) 4f / 3f else it.coerceIn(0.64f, 1.8f) }

/** The light a game's channel is lit in: the strongest colour of its own picture, else its console's. */
@Composable
private fun lightOf(g: AnyGame): Color =
    // (it turns with the game, and as a picture of it comes in: never from one frame to the next)
    androidx.compose.animation.animateColorAsState(lightNow(g), tween(if (OsAccess.still) 0 else 360), label = "ChannelLight").value

@Composable
private fun lightNow(g: AnyGame): Color {
    val plain = ownLight(g.color, PcBlue)
    // (a wide picture's light is worked out as it is read, not while the screen composes)
    if (g.pc != null) return rememberSteamFace(g.title)?.light?.let { ownLight(it, plain) } ?: plain
    val picture = when {
        g.classic != null -> rememberGameScene(g.classic) ?: rememberCover(g)
        else -> null
    // (no picture of it anywhere: the colour of the plain box standing there; games critic 13)
    // (nearly: a pure gold over the night went grey)
    } ?: return lerp(g.color, plain, 0.1f)
    return remember(picture) { lightIn(picture)?.let { ownLight(it, plain) } } ?: plain
}

/**
 * [c] as the light of a room: the OS's thin washes turn a gold to coral so it never goes brown on the night, but
 * a tube and a start of a yellow game's were red (visual critic 17). Here it stays gold, a strong amber of it.
 */
internal fun ownLight(c: Color, fallback: Color): Color {
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(c.toArgb(), hsv)
    if (hsv[0] !in 15f..78f || hsv[1] < 0.25f || hsv[2] < 0.14f) return glowOf(c, fallback)
    return Color(android.graphics.Color.HSVToColor(floatArrayOf(hsv[0].coerceAtMost(41f), hsv[1].coerceAtLeast(0.84f), hsv[2].coerceAtLeast(0.94f))))
}

/** The strongest colour in [picture], or null where it has none. */
internal fun lightIn(picture: ImageBitmap): Color? = runCatching {
    val b = picture.asAndroidBitmap()
    val soft = if (b.config == android.graphics.Bitmap.Config.HARDWARE) b.copy(android.graphics.Bitmap.Config.ARGB_8888, false) else b
    val small = android.graphics.Bitmap.createScaledBitmap(soft, 40, 22, true)
    strongestHue(IntArray(40 * 22).also { small.getPixels(it, 0, 40, 0, 0, 40, 22) })?.let { Color(android.graphics.Color.HSVToColor(floatArrayOf(it[0], 0.72f, it[1]))) }
}.getOrNull()

/**
 * The hue (and how bright) of the colour there is most of in [pixels], vivid and bright ones weighing
 * most; null for a grey picture. One that is there: the mean of an orange and a blue was a magenta
 * neither had (visual critic 15).
 */
internal fun strongestHue(pixels: IntArray): FloatArray? {
    val n = 24
    val weight = FloatArray(n); val x = FloatArray(n); val y = FloatArray(n); val bright = FloatArray(n)
    for (p in pixels) {
        val r = (p shr 16 and 255) / 255f; val g = (p shr 8 and 255) / 255f; val b = (p and 255) / 255f
        val v = max(r, max(g, b)); val d = v - minOf(r, g, b)
        val s = if (v > 0f) d / v else 0f
        val w = s * s * v * v
        if (w <= 0.01f) continue
        val h = (60f * (if (v == r) (g - b) / d else if (v == g) 2f + (b - r) / d else 4f + (r - g) / d) + 360f) % 360f
        val i = (h / (360f / n)).toInt().coerceIn(0, n - 1)
        val a = Math.toRadians(h.toDouble())
        weight[i] += w; x[i] += (cos(a) * w).toFloat(); y[i] += (sin(a) * w).toFloat(); bright[i] += v * w
    }
    if (weight.sum() < 0.25f) return null
    fun near(of: FloatArray, i: Int) = of[(i + n - 1) % n] + of[i] + of[(i + 1) % n]
    val i = (0 until n).maxByOrNull { near(weight, it) } ?: return null
    val h = ((Math.toDegrees(kotlin.math.atan2(near(y, i), near(x, i)).toDouble()) + 360.0) % 360.0).toFloat()
    return floatArrayOf(h, (near(bright, i) / near(weight, i)).coerceIn(0.75f, 0.92f))
}

private fun handheld(g: AnyGame) = g.classic?.let { consoleGlyph(it.console) == Glyph.Handheld } == true

/** Where the game plays, over its name: its console, or its PC and whether that is awake. */
@Composable
private fun WhereLine(g: AnyGame, waking: Boolean, onAwake: (Boolean) -> Unit) {
    val context = LocalContext.current
    // (its console by name also when it was opened from Continue playing)
    val words = if (g.pc == null) (g.classic?.console?.name ?: "On the box").uppercase() else {
        val finder = remember { PcFinder(context.applicationContext) }
        DisposableEffect(finder) { finder.start(); onDispose { finder.stop() } }
        val pc = finder.found.firstOrNull { it.name.equals(g.pc.pcName, ignoreCase = true) }
        androidx.compose.runtime.SideEffect { onAwake(pc != null && !(OsGames.demo && HomeGamesHook.pcSleeps > 0f)) }
        val state = when {
            waking -> "WAKING"
            pc == null -> "WAKES AS IT STARTS"
            pc.state == PcFinder.Pc.State.Playing -> "IN A GAME"
            else -> "READY"
        }
        "${g.pc.pcName.uppercase()} · $state"
    }
    BasicText(
        words,
        style = TextStyle(
            fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = 13.sp, letterSpacing = 1.4.sp,
            color = lerp(if (g.pc == null) g.color else glowOf(g.color, PcBlue), Color.White, 0.45f), shadow = Shadow(Color(0xB0000000), blurRadius = 12f)
        ),
        maxLines = 1, overflow = TextOverflow.Ellipsis
    )
}

/** [ownBox], painted behind; only once a cover on the box has had its moment to come, so the box never changes picture as its channel opens. */
@Composable
internal fun rememberOwnBox(context: android.content.Context, g: AnyGame): ImageBitmap? {
    val key = "${g.key.removePrefix("lately:").removePrefix("fav:")} ${g.color.toArgb()}"
    return androidx.compose.runtime.produceState<ImageBitmap?>(null, g.key) {
        value = null
        delay(110)
        value = ownBoxes.get(key) ?: withContext(Dispatchers.Default) { runCatching { ownBox(context, g) }.getOrNull() }?.also { ownBoxes.put(key, it) }
    }.value
}

private val ownBoxes = object : android.util.LruCache<String, ImageBitmap>(8 shl 20) {
    override fun sizeOf(key: String, value: ImageBitmap) = value.width * value.height * 4
}.also { com.lumera.app.os.OsMemory.keep(it) }

/**
 * A box for a game that has none, as it stands on its shelf ([PlainBox]), so it turns on the floor like
 * the others. (Not its name: that is lit beside it, and stood there three times over; visual critic 12.)
 */
private fun ownBox(context: android.content.Context, g: AnyGame): ImageBitmap {
    // (the shape such boxes had: the Game Boys' square, the Super Nintendo's and Nintendo 64's wide)
    val console = g.classic?.console?.short
    val w = when (console) { "SNES", "N64" -> 720; "Game Boy", "GB Color", "GBA" -> 600; else -> 520 }
    val h = when (console) { "SNES", "N64" -> 510; "Game Boy", "GB Color", "GBA" -> 600; else -> 720 }
    val b = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888)
    val c = android.graphics.Canvas(b)
    val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG or android.graphics.Paint.DITHER_FLAG)
    val color = shadeOf(g.color)
    // (the very picture it wears on the shelf: the low sun over the sea, its own for each game)
    val name = g.classic?.console?.name ?: if (g.pc != null) "PC" else "Game"
    val seed = seaOf(g.title)
    androidx.compose.ui.graphics.drawscope.CanvasDrawScope().draw(
        androidx.compose.ui.unit.Density(1f), androidx.compose.ui.unit.LayoutDirection.Ltr, androidx.compose.ui.graphics.Canvas(c), androidx.compose.ui.geometry.Size(w.toFloat(), h.toFloat())
    ) { ownSea(color, seed) }
    // The console's name at its head, as every maker had its own there
    val text = android.text.TextPaint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { typeface = androidx.core.content.res.ResourcesCompat.getFont(context, com.lumera.app.R.font.outfit_medium); this.color = android.graphics.Color.WHITE; alpha = 210 }
    text.textSize = 30f
    text.letterSpacing = 0.12f
    val tag = name.uppercase()
    while (text.measureText(tag) > w - 76f && text.textSize > 16f) text.textSize -= 1f
    c.drawText(tag, 38f, 66f, text)
    // (its edge catches the light, so it stands off the night)
    p.style = android.graphics.Paint.Style.STROKE
    p.strokeWidth = 2f
    p.color = lerp(color, Color.White, 0.5f).copy(alpha = 0.25f).toArgb()
    c.drawRect(1f, 1f, w - 1f, h - 1f, p)
    return b.asImageBitmap()
}

/** The game's own moment on a screen of its own: its pixels sharp, faint lines across them as its TV had, a tube of its colour round it. */
@Composable
internal fun GameScreen(scene: ImageBitmap, color: Color, beat: () -> Float, lit: () -> Float, aspect: Float, modifier: Modifier, /** A clip of it, playing over its picture. */ film: com.lumera.app.overlay.GameCapture.Capture? = null, /** How long one picture takes into the next, ms. */ melt: Int = 200, /** The controller's low light ([rememberDusk]). */ dusk: () -> Float = { 0f }) {
    Box(
        modifier
            .height(ScreenTall)
            .aspectRatio(aspect)
            .drawBehind {
                val b = beat()
                neonTube(Rect(Offset.Zero, size), 20.dp.toPx(), color, (0.62f + 0.38f * b) * lit())
                // (its light on the floor under it, which gives way to the dusk's: the two together were a grey fog; visual critic 19)
                val sun = dusk()
                onFloor(Offset(size.width / 2f, size.height + 28.dp.toPx()), size.width * 0.7f, 40.dp.toPx(), color.copy(alpha = (0.36f + 0.22f * b) * lit() * (1f - 0.85f * sun.coerceAtMost(1f) * (1f - ((sun - 1.55f) / 0.45f).coerceIn(0f, 1f)))))
                if (sun > 0f) duskTube(Rect(Offset.Zero, size), 20.dp.toPx(), sun, lit())
            }
            .padding(3.dp)
            .clip(RoundedCornerShape(17.dp))
            .background(Color.Black)
            .drawWithContent {
                drawContent()
                glassOver(Rect(Offset.Zero, size), 1f)
            }
    ) {
        // (another moment of the game: one picture melts into the next, on the same screen)
        androidx.compose.animation.Crossfade(scene, animationSpec = tween(if (OsAccess.still) 0 else melt), label = "GameScreen") { s ->
            Image(s, null, contentScale = ContentScale.FillBounds, filterQuality = pixelsOf(s), modifier = Modifier.fillMaxSize())
        }
        if (film != null) androidx.compose.runtime.key(film.uri) { ReelClip(film, Modifier.fillMaxSize()) }
    }
}

/**
 * The game's box as it stands on a shelf: its front and its spine turned [angle] degrees, lit by the
 * screen behind it, its reflection on the floor under it.
 */
@Composable
internal fun GameBox(art: ImageBitmap, color: Color, angle: () -> Float, beat: () -> Float, modifier: Modifier, /** How far the film it came in has gone: 0 whole round it, 1 off; null for a box without. */ film: (() -> Float)? = null) {
    val front = remember(art) { art.asAndroidBitmap() }
    // (the spine wears the front's own outermost edge in four broad fields, as a printed one has: drawn out line
    // by line it was a smear; visual critic 17)
    val spine = remember(art) {
        runCatching {
            val w = (front.width * 0.012f).toInt().coerceAtLeast(1)
            // (a little in from the edge: the very edge is a printed line, and made the spine a grey slab)
            val x = (front.width * 0.03f).toInt().coerceAtMost(front.width - w)
            val soft = if (front.config == android.graphics.Bitmap.Config.HARDWARE) front.copy(android.graphics.Bitmap.Config.ARGB_8888, false) else front
            val edge = IntArray(w * front.height).also { soft.getPixels(it, 0, w, x, 0, w, front.height) }
            val fields = IntArray(4) { n ->
                var r = 0L; var g = 0L; var b = 0L
                val a = edge.size * n / 4; val z = edge.size * (n + 1) / 4
                for (i in a until z) { r += edge[i] shr 16 and 255; g += edge[i] shr 8 and 255; b += edge[i] and 255 }
                val c = (z - a).coerceAtLeast(1)
                android.graphics.Color.rgb((r / c).toInt(), (g / c).toInt(), (b / c).toInt())
            }
            android.graphics.Bitmap.createScaledBitmap(android.graphics.Bitmap.createBitmap(fields, 1, 4, android.graphics.Bitmap.Config.ARGB_8888), 8, 64, true)
        }.getOrNull()
    }
    val paint = remember { android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG or android.graphics.Paint.FILTER_BITMAP_FLAG or android.graphics.Paint.DITHER_FLAG) }
    val shade = remember { android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG) }
    val mask = remember { android.graphics.Paint().apply { xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.DST_IN) } }
    val turnBy = remember { android.graphics.Matrix() }
    val outline = remember { android.graphics.Path() }
    Canvas(modifier) {
        val aspect = front.width / front.height.toFloat()
        val h = minOf(size.height, size.width / aspect)
        val w = h * aspect
        val d = minOf(w, h) * 0.15f
        val a = Math.toRadians(angle().toDouble())
        val ca = cos(a).toFloat()
        val sa = sin(a).toFloat()
        val eye = h * 4.2f
        val cx = size.width / 2f
        val cy = size.height - h / 2f
        // (x across, z into the picture; the box turns about its own middle)
        fun corner(x: Float, y: Float, z: Float, into: FloatArray, i: Int) {
            val rx = x * ca + z * sa
            val rz = -x * sa + z * ca
            val f = eye / (eye + rz)
            into[i] = cx + rx * f
            into[i + 1] = cy + y * f
        }
        val l = -w / 2f; val r = w / 2f; val t = -h / 2f; val b = h / 2f; val near = -d / 2f; val far = d / 2f
        val face = FloatArray(8)
        corner(l, t, near, face, 0); corner(r, t, near, face, 2); corner(r, b, near, face, 4); corner(l, b, near, face, 6)
        val left = FloatArray(8)
        corner(l, t, far, left, 0); corner(l, t, near, left, 2); corner(l, b, near, left, 4); corner(l, b, far, left, 6)
        val right = FloatArray(8)
        corner(r, t, near, right, 0); corner(r, t, far, right, 2); corner(r, b, far, right, 4); corner(r, b, near, right, 6)
        fun shown(q: FloatArray) = (q[2] - q[0]) * (q[7] - q[1]) - (q[3] - q[1]) * (q[6] - q[0]) > 1f
        // Its foot's soft shadow, and the light it stands in
        onFloor(Offset(cx, size.height + 2.dp.toPx()), w * 0.78f, 17.dp.toPx(), Color.Black.copy(alpha = 0.8f))
        drawIntoCanvas { c ->
            val n = c.nativeCanvas
            fun quad(bitmap: android.graphics.Bitmap, q: FloatArray, dark: Int) {
                val bw = bitmap.width.toFloat()
                val bh = bitmap.height.toFloat()
                turnBy.setPolyToPoly(floatArrayOf(0f, 0f, bw, 0f, bw, bh, 0f, bh), 0, q, 0, 4)
                n.drawBitmap(bitmap, turnBy, paint)
                if (dark != 0) {
                    outline.rewind()
                    outline.moveTo(q[0], q[1]); outline.lineTo(q[2], q[3]); outline.lineTo(q[4], q[5]); outline.lineTo(q[6], q[7]); outline.close()
                    shade.shader = null
                    shade.color = dark
                    n.drawPath(outline, shade)
                }
            }
            fun sides(flip: Boolean) {
                fun of(q: FloatArray) = if (!flip) q else floatArrayOf(q[0], 2f * q[7] - q[1], q[2], 2f * q[5] - q[3], q[4], q[5], q[6], q[7])
                val turned = abs(sa)
                if (spine != null && shown(left)) quad(spine, of(left), android.graphics.Color.argb((255 * (0.3f + 0.25f * ca)).toInt().coerceIn(0, 255), 5, 10, 26))
                if (spine != null && shown(right)) quad(spine, of(right), android.graphics.Color.argb((255 * (0.3f + 0.25f * ca)).toInt().coerceIn(0, 255), 5, 10, 26))
                if (shown(face)) quad(front, of(face), android.graphics.Color.argb((255 * 0.5f * turned * turned).toInt().coerceIn(0, 255), 5, 10, 26))
            }
            // (the floor's picture of it, fading as it goes down)
            val deep = h * 0.2f
            val top = size.height - 2.dp.toPx()
            val kept = n.saveLayer(cx - w * 0.75f, top, cx + w * 0.75f, top + deep, null)
            sides(flip = true)
            // (over the whole layer, and gone a little before its foot: a row of pixels left out
            // of the fade drew a hairline there; visual critic 12)
            mask.shader = android.graphics.LinearGradient(0f, top, 0f, top + deep - 3f, android.graphics.Color.argb(84, 0, 0, 0), 0, android.graphics.Shader.TileMode.CLAMP)
            n.drawPaint(mask)
            n.restoreToCount(kept)
            sides(flip = false)
            // The light of the screen along the front's edge, and a sheen across it as it turns
            if (shown(face)) {
                outline.rewind()
                outline.moveTo(face[0], face[1]); outline.lineTo(face[2], face[3]); outline.lineTo(face[4], face[5]); outline.lineTo(face[6], face[7]); outline.close()
                val x = face[0] + (face[2] - face[0]) * (0.5f - sa * 1.4f)
                val band = w * 0.3f
                shade.shader = android.graphics.LinearGradient(
                    x - band, face[1], x + band, face[5],
                    intArrayOf(0x00FFFFFF, 0x2BFFFFFF, 0x00FFFFFF), floatArrayOf(0f, 0.5f, 1f), android.graphics.Shader.TileMode.CLAMP
                )
                n.drawPath(outline, shade)
                shade.shader = null
            }
        }
        // The film a new game stands in, on its front, until its first start tears it off
        val off = film?.invoke() ?: 1f
        if (off < 1f && shown(face)) drawIntoCanvas { c ->
            val n = c.nativeCanvas
            val k = n.save()
            turnBy.setPolyToPoly(floatArrayOf(0f, 0f, w, 0f, w, h, 0f, h), 0, face, 0, 4)
            n.concat(turnBy)
            // (its light goes across it as the box sways)
            shrinkWrap(w, h, off, sheen = (0.5f - sa * 1.6f).coerceIn(0f, 1f))
            n.restoreToCount(k)
            if (shown(left)) {
                val j = n.save()
                turnBy.setPolyToPoly(floatArrayOf(0f, 0f, d, 0f, d, h, 0f, h), 0, left, 0, 4)
                n.concat(turnBy)
                shrinkWrapSide(d, h, off)
                n.restoreToCount(j)
            }
        }
        if (shown(face)) drawLine(
            lerp(color, Color.White, 0.5f).copy(alpha = 0.45f + 0.4f * beat()),
            Offset(face[2], face[3]), Offset(face[4], face[5]), strokeWidth = 1.5.dp.toPx()
        )
    }
}

// ---------------------------------------------------------------------------------------------
// What is chosen there

/** The first of the others' places, as the row counts what is in focus. */
private const val SEAT = 10

/** From the screen's foot to the row of buttons. */
private val ButtonsFoot = 86.dp

/**
 * The buttons, what they do, the games on either side peeking in at the edges, and the music's
 * name. The row stays put while the games slide behind it, so the focus never moves by itself.
 */
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
private fun ChannelControls(
    g: AnyGame, before: AnyGame?, after: AnyGame?, color: Color, player: GameThemePlayer,
    continues: Boolean, /** When it was left, or 0. */ left: Long, /** Whether it has other saved moments than that. */ saves: Boolean, /** Who else has a place of their own in it, the last one there first, and their screens. */ seats: List<Seat>, screens: Map<Int, RetroLeft.Moment>, /** What it opens with, where the one at the TV hasn’t begun it. */ opening: ImageBitmap?, /** The pictures kept of it. */ hung: List<com.lumera.app.overlay.GameCapture.Capture>, /** How far the lights are down. */ reel: () -> Float, said: String?, /** Its PC being woken. */ waking: Waking?, busy: Boolean, picking: Boolean, aside: () -> Float,
    open: () -> Float, beat: () -> Float, clock: () -> Float,
    onStart: () -> Unit, onOptions: () -> Unit, onMoments: () -> Unit, onMusic: () -> Unit, onBack: () -> Unit, onTurn: (Int, Boolean, Boolean) -> Boolean,
    onSeat: (Seat?) -> Unit, onTheirTurn: (Seat) -> Unit, onKept: () -> Unit
) {
    val first = remember { FocusRequester() }
    val musicButton = remember { FocusRequester() }
    val momentButton = remember { FocusRequester() }
    val optionButton = remember { FocusRequester() }
    val opened = remember { intArrayOf(2) }
    var on by remember { mutableIntStateOf(-1) }
    FocusOnceShown(first) { on >= 0 }
    // (the picker closed: back on the button that opened it)
    var picked by remember { mutableStateOf(false) }
    LaunchedEffect(picking) {
        if (picking) picked = true
        else if (picked) { picked = false; repeat(6) { if (runCatching { (when (opened[0]) { 4 -> momentButton; 1 -> optionButton; else -> musicButton }).requestFocus() }.isSuccess && on == opened[0]) return@LaunchedEffect; delay(40) } }
    }
    // Another game: Start again, so OK plays the one that is seen (the focus stayed on "Games", and
    // OK closed the channel; function critic 15)
    val shownFirst = remember { g.key }
    LaunchedEffect(g.key) { if (g.key != shownFirst || on > 0) runCatching { first.requestFocus() } }
    // (why it didn't open is said under Start: there again, wherever it was started from; function critic 18)
    LaunchedEffect(said) { if (said != null) { delay(60); picked = false; runCatching { first.requestFocus() } } }
    val pads = rememberPads()
    /** Each thing a moment after the one before it, as the screen settles. */
    fun Modifier.comes(i: Int, /** There also while the room plays itself: all else goes out with its lights. */ stays: Boolean = false) = graphicsLayer {
        val p = ((open() - 0.55f - 0.05f * i) / 0.22f).coerceIn(0f, 1f)
        alpha = if (stays) p else p * (1f - reel())
        // (each thing drawn thinner: a layer of its own cut the button's light square on its way in; visual critic 16)
        compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.ModulateAlpha
        if (!OsAccess.still) translationY = (1f - p) * 16.dp.toPx()
    }
    Box(
        Modifier.fillMaxSize().graphicsLayer { alpha = 1f - aside() }.onPreviewKeyEvent { e ->
            val k = e.nativeKeyEvent
            if (k.action != KeyEvent.ACTION_DOWN || picking) return@onPreviewKeyEvent false
            when (k.keyCode) {
                KeyEvent.KEYCODE_BUTTON_L1, KeyEvent.KEYCODE_MEDIA_PREVIOUS, KeyEvent.KEYCODE_CHANNEL_DOWN -> { onTurn(-1, false, k.repeatCount > 0); true }
                KeyEvent.KEYCODE_BUTTON_R1, KeyEvent.KEYCODE_MEDIA_NEXT, KeyEvent.KEYCODE_CHANNEL_UP -> { onTurn(1, false, k.repeatCount > 0); true }
                // (one press to the next game on a remote, wherever along the buttons the focus is,
                // Down the next one as in every list; function critic 16, visual critic 12)
                KeyEvent.KEYCODE_DPAD_UP -> { onTurn(-1, true, k.repeatCount > 0); true }
                KeyEvent.KEYCODE_DPAD_DOWN -> { onTurn(1, true, k.repeatCount > 0); true }
                // Left past the first button and Right past the last go on to the game there
                KeyEvent.KEYCODE_DPAD_LEFT -> if (on == 0) { onTurn(-1, false, k.repeatCount > 0); true } else false
                KeyEvent.KEYCODE_BUTTON_Y, KeyEvent.KEYCODE_INFO -> { if (k.repeatCount == 0) onKept(); hung.isNotEmpty() }
                KeyEvent.KEYCODE_DPAD_RIGHT -> if (on == (if (seats.isEmpty()) 3 else SEAT + seats.lastIndex)) { onTurn(1, false, k.repeatCount > 0); true } else false
                else -> false
            }
        }
    ) {
        // (over a PC game's art they cut into its picture: there only once the owner goes along the row)
        val beside by animateFloatAsState(if (g.pc == null || on > 0) 1f else 0f, tween(200), label = "ChannelBeside")
        androidx.compose.animation.Crossfade(before, Modifier.align(Alignment.TopStart).graphicsLayer { alpha = beside }.comes(3), tween(if (OsAccess.still) 0 else 260), label = "ChannelBefore") { b -> if (b != null) Peek(b, left = true) }
        androidx.compose.animation.Crossfade(after, Modifier.align(Alignment.TopEnd).graphicsLayer { alpha = beside }.comes(3), tween(if (OsAccess.still) 0 else 260), label = "ChannelAfter") { b -> if (b != null) Peek(b, left = false) }
        Column(Modifier.align(Alignment.BottomStart).padding(start = Side, bottom = ButtonsFoot - 34.dp)) {
            Row(
                Modifier.focusGroup(),
                horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically
            ) {
                ChannelButton(if (waking?.sure == true) Glyph.Power else Glyph.Play, if (waking?.sure == true) "Waking" else if (continues) "Continue" else "Start", color, Modifier.focusRequester(first).comes(0), { if (it) on = 0 }, onStart, always = true, along = waking?.takeIf { it.sure }?.let { w -> { clock(); w.along() } })
                if (saves) ChannelButton(Glyph.Replay, "Saves", color, Modifier.focusRequester(momentButton).comes(1), { if (it) on = 4 }, { opened[0] = 4; onMoments() })
                ChannelButton(Glyph.Sliders, "Options", color, Modifier.focusRequester(optionButton).comes(1), { if (it) on = 1 }, { opened[0] = 1; onOptions() })
                ChannelButton(Glyph.Note, "Music", color, Modifier.focusRequester(musicButton).comes(2), { if (it) on = 2 }, { opened[0] = 2; onMusic() })
                ChannelButton(Glyph.Grid, "Games", color, Modifier.comes(3), { if (it) on = 3 }, onBack)
                if (seats.isNotEmpty()) {
                    // (whose turn it is: one's own screen, lit while Start is what OK does, and the others' after it)
                    Spacer(Modifier.width(6.dp))
                    MyScreen(screens[RetroSaveFiles.AUTO]?.picture, opening, color, lit = on < SEAT, Modifier.comes(4))
                }
                seats.forEachIndexed { i, s ->
                    SeatScreen(s, screens[s.slot]?.picture, color, Modifier.comes(4), { if (it) { on = SEAT + i; onSeat(s) } else if (on == SEAT + i) onSeat(null) }) { onTheirTurn(s) }
                }
            }
            // The button in focus by name and what it does (three of them wear only a mark, each in
            // its own place: one that opened to its word pushed the others along the row; critic 12)
            BasicText(
                // (why it didn't open, until the owner goes on along the buttons)
                said?.takeIf { on <= 0 } ?: waking?.said?.takeIf { it.isNotEmpty() } ?: when (on) {
                    1 -> "Options  \u00B7  More for this game"
                    2 -> "Music  \u00B7  Choose what plays here"
                    3 -> "Back to your games"
                    4 -> "Saves  \u00B7  Start from another moment"
                    in SEAT..SEAT + 9 -> seats.getOrNull(on - SEAT)?.let { "${it.name}\u2019s turn  \u00B7  Goes on where ${it.name} left it, ${momentSaid(it.at)}" }.orEmpty()
                    else -> when {
                        continues -> "Picks up where you left it" + if (left > 0L) "  \u00B7  " + momentSaid(left) else ""
                        seats.isNotEmpty() -> "Begins your own  \u00B7  ${seats.first().name}\u2019s place stays as it is"
                        g.pc != null -> "Starts on ${g.pc.pcName} and plays here"
                        else -> "Plays here on the box"
                    }
                },
                style = TextStyle(fontFamily = OutfitFamily, fontSize = 14.sp, color = Color.White.copy(alpha = 0.8f), shadow = Shadow(Color(0xB0000000), blurRadius = 12f)),
                maxLines = 1,
                modifier = Modifier.padding(top = 12.dp).height(22.dp).comes(1).graphicsLayer { alpha = if (busy) 0f else 1f }.drawBehind {
                    // (what went wrong has a mark of its own, before its words)
                    if (said != null && on <= 0) drawCircle(Color(0xFFFF7A6B), 3.dp.toPx(), Offset(3.dp.toPx(), 9.5.dp.toPx()))
                }.padding(start = if (said != null && on <= 0) 15.dp else 0.dp)
            )
        }
        // The room remembers: the last evening's pictures on its wall
        androidx.compose.runtime.key(g.own) { LastEvening(hung, color, beat, Modifier.align(Alignment.TopStart).padding(start = Side, top = ScreenTop).comes(4), stands = listOfNotNull(g.classic?.let { rememberGameScene(it) }, rememberCover(g).takeIf { g.classic != null })) }
        // What the keys do, at the foot left as on every sheet; the music's name at the right
        Row(
            Modifier.align(Alignment.BottomStart).padding(start = Side, bottom = 22.dp).comes(4).graphicsLayer { alpha = if (busy) 0f else 1f },
            horizontalArrangement = Arrangement.spacedBy(26.dp), verticalAlignment = Alignment.CenterVertically
        ) {
            if (waking != null) SheetHint("Back", "Cancel")
            else {
                if (before != null || after != null) SheetHint(if (pads.isEmpty()) "\u25B2  \u25BC" else "L1  R1", "Other games")
                if (pads.isNotEmpty() && hung.isNotEmpty()) SheetHint(upperButton(pads), "Your captures")
            }
        }
        NowPlaying(g, player, color, beat, clock, Modifier.align(Alignment.BottomEnd).padding(end = Side, bottom = 22.dp).comes(4, stays = true))
    }
}

/** A button of the channel's: a white plate in focus, night glass at rest; the first wears its word ([always]), the others only their mark. */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun ChannelButton(glyph: Glyph, label: String, color: Color, modifier: Modifier, onFocus: (Boolean) -> Unit, onClick: () -> Unit, always: Boolean = false, /** How far what it waits for has come: the light goes across it. */ along: (() -> Float)? = null) {
    var focused by remember { mutableStateOf(false) }
    val lit by animateFloatAsState(if (focused) 1f else 0f, tween(if (focused) 120 else 180), label = "ChannelButtonLit")
    val shape = RoundedCornerShape(50)
    Surface(
        onClick = onClick,
        modifier = modifier
            .height(48.dp)
            .widthIn(min = if (always) 142.dp else 48.dp)
            .onFocusChanged { focused = it.isFocused; onFocus(it.isFocused) }
            .drawBehind {
                // (its light: plates one round another, each fainter, so it ends in nothing; a gradient
                // cut by its own bounds drew a line over the button)
                if (lit > 0f) repeat(8) { i ->
                    val g = (2f + 2.1f * i).dp.toPx()
                    drawRoundRect(
                        color.copy(alpha = 0.085f * lit * (1f - i / 9f)), topLeft = Offset(-g, -g),
                        size = Size(size.width + g * 2f, size.height + g * 2f), cornerRadius = CornerRadius(size.height / 2f + g)
                    )
                }
            },
        shape = ClickableSurfaceDefaults.shape(shape = shape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = if (OsAccess.still) 1f else 1.06f, pressedScale = 0.94f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.Transparent, contentColor = Color.White,
            focusedContainerColor = Color.Transparent, focusedContentColor = Color.White,
            pressedContainerColor = Color.Transparent, pressedContentColor = Color.White
        )
    ) {
        Row(
            Modifier
                .fillMaxHeight()
                .widthIn(min = if (always) 142.dp else 48.dp)
                .drawBehind {
                    val c = CornerRadius(size.height / 2f)
                    drawRoundRect(lerp(Color(0xFF16233F), Color.White, lit).copy(alpha = 0.72f + 0.28f * lit), cornerRadius = c)
                    along?.let { a -> drawRoundRect(lerp(color, Color.White, 0.5f).copy(alpha = 0.4f + 0.45f * lit), size = size.copy(width = (size.width * a()).coerceAtLeast(size.height)), cornerRadius = c) }
                    if (lit < 1f) drawRoundRect(Color.White.copy(alpha = 0.2f * (1f - lit)), cornerRadius = c, style = Stroke(1.dp.toPx()))
                }
                .padding(horizontal = if (always) 22.dp else 13.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center
        ) {
            if (glyph == Glyph.Play) Canvas(Modifier.size(22.dp)) {
                // (filled, as a start is on every remote: a thin outline read as not ready)
                val p = androidx.compose.ui.graphics.Path().apply { moveTo(size.width * 0.27f, size.height * 0.17f); lineTo(size.width * 0.84f, size.height * 0.5f); lineTo(size.width * 0.27f, size.height * 0.83f); close() }
                val of = lerp(Color.White, Ink, lit)
                drawPath(p, of)
                drawPath(p, of, style = Stroke(size.width * 0.1f, join = androidx.compose.ui.graphics.StrokeJoin.Round))
            } else NeonGlyph(glyph, { lerp(Color.White, Ink, lit) }, Modifier.size(22.dp), plain = true)
            if (always) {
                Spacer(Modifier.width(9.dp))
                BasicText(label, style = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = 17.sp, color = lerp(Color.White, Ink, lit)), maxLines = 1)
            }
        }
    }
}

/** The game on one side: its box standing on the same floor at the screen's edge, turned towards the one that is shown. */
@Composable
private fun Peek(g: AnyGame, left: Boolean) {
    val context = LocalContext.current
    val cover = rememberCover(g)
    val art = cover ?: rememberOwnBox(context, g) ?: return
    GameBox(
        art, glowOf(g.color, PcBlue), angle = { if (left) -62f else 62f }, beat = { 0f },
        modifier = Modifier.offset(x = if (left) (-84).dp else 74.dp, y = 200.dp).size(width = 150.dp, height = 190.dp)
            // (each thing drawn thinner, not a cut-out of them all: that ended the box's light on the floor in a square)
            .graphicsLayer { alpha = 0.56f; compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.ModulateAlpha }
    )
}

/** What is heard, at the foot right: bars that move with it, its name and whose it is. */
@Composable
private fun NowPlaying(g: AnyGame, player: GameThemePlayer, color: Color, beat: () -> Float, clock: () -> Float, modifier: Modifier) {
    val now = player.now
    val words = when (now) {
        GameThemePlayer.Now.Playing -> player.name
        GameThemePlayer.Now.Looking -> player.name ?: "Finding its theme"
        GameThemePlayer.Now.Yours -> "Your own music plays on"
        // (nothing heard, nothing said: the list behind Music tells why)
        else -> null
    } ?: return
    // (whose it is only where that is one who made it: a rip's uploader is no composer)
    val by = player.maker?.takeIf { now == GameThemePlayer.Now.Playing || now == GameThemePlayer.Now.Looking }
    Row(modifier.height(22.dp).widthIn(max = 420.dp), verticalAlignment = Alignment.CenterVertically) {
        Canvas(Modifier.size(width = 17.dp, height = 14.dp)) {
            val b = beat()
            val t = clock()
            val w = 2.5.dp.toPx()
            repeat(4) { i ->
                val sway = 0.5f + 0.5f * sin(t * (5.2f + i * 1.7f) + i * 2.1f)
                val h = when (now) {
                    GameThemePlayer.Now.Playing -> size.height * (0.18f + 0.82f * (b * (0.45f + 0.55f * sway)))
                    GameThemePlayer.Now.Looking -> size.height * (0.18f + 0.3f * (0.5f + 0.5f * sin(t * 4f - i * 0.9f)))
                    else -> size.height * 0.18f
                }
                drawRoundRect(lerp(color, Color.White, 0.35f), topLeft = Offset(i * (w + 2.dp.toPx()), size.height - h), size = Size(w, h), cornerRadius = CornerRadius(w / 2f))
            }
        }
        Spacer(Modifier.width(9.dp))
        BasicText(
            words, style = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = 13.sp, color = Color.White.copy(alpha = 0.9f)),
            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false)
        )
        if (by != null) {
            Spacer(Modifier.width(8.dp))
            BasicText(
                by, style = TextStyle(fontFamily = OutfitFamily, fontSize = 13.sp, color = Color.White.copy(alpha = 0.58f)),
                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false)
            )
        }
    }
}

/** A start that takes its time (a PC waking, a large disc): one quiet line, a light running under it. */
@Composable
private fun StartingWord(words: String, color: Color, cancel: Boolean, clock: () -> Float) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        BasicText(words, style = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = 20.sp, color = Color.White.copy(alpha = 0.92f)), maxLines = 1)
        Spacer(Modifier.height(16.dp))
        Canvas(Modifier.size(width = 180.dp, height = 3.dp)) {
            val c = CornerRadius(size.height / 2f)
            drawRoundRect(Color.White.copy(alpha = 0.14f), cornerRadius = c)
            val w = size.width * 0.34f
            val x = (size.width - w) * (0.5f - 0.5f * cos(clock() * 2.6f))
            drawRoundRect(lerp(color, Color.White, 0.4f), topLeft = Offset(x, 0f), size = Size(w, size.height), cornerRadius = c)
        }
        // (its place is kept from the first frame, so nothing moves as it comes)
        Box(Modifier.padding(top = 26.dp).graphicsLayer { alpha = if (cancel) 1f else 0f }) { SheetHint("Back", "Cancel") }
    }
}

// ---------------------------------------------------------------------------------------------
// Its music

/**
 * The music of one game's channel: what was found for it, the one that plays marked. OK plays
 * another at once and keeps it for this game; or no music for this game, or for none.
 */
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
private fun MusicPicker(g: AnyGame, player: GameThemePlayer, color: Color, yours: Boolean, onDone: () -> Unit) {
    val context = LocalContext.current
    val console = g.classic?.console?.short
    var tick by remember { mutableIntStateOf(0) }
    val found = remember(tick, player.now, g.own) { GameThemes.known(context, g.title, console) }
    val on = remember(tick) { GameThemes.on(context) }
    val first = remember { FocusRequester() }
    var has by remember { mutableStateOf(false) }
    FocusOnceShown(first) { has }
    val rise by animateFloatAsState(if (has) 1f else 0f, tween(260, easing = FastOutSlowInEasing), label = "MusicRise")
    val others = found?.others.orEmpty()
    fun play(t: GameThemes.Theme?) {
        // (marked at the press; the sound follows)
        GameThemes.choose(context, g.title, console, t)
        if (!GameThemes.on(context)) GameThemes.turn(context, true)
        tick++
        player.choose(t, g.title)
    }
    Box(Modifier.fillMaxSize().drawBehind {
        drawRect(Brush.horizontalGradient(0.55f to Color.Transparent, 0.63f to Night.copy(alpha = 0.4f * rise), 0.74f to Night.copy(alpha = 0.8f * rise), 1f to Night.copy(alpha = 0.94f * rise)))
    }) {
        Column(
            Modifier
                .align(Alignment.CenterEnd)
                .fillMaxHeight()
                .width(392.dp)
                .graphicsLayer { alpha = rise; if (!OsAccess.still) translationX = (1f - rise) * 26.dp.toPx() }
                .padding(end = Side - 14.dp, top = 52.dp, bottom = 24.dp)
                .onFocusChanged { if (it.hasFocus) has = true }
                .focusProperties { exit = { d -> if (d == FocusDirection.Left || d == FocusDirection.Right || d == FocusDirection.Up || d == FocusDirection.Down) FocusRequester.Cancel else FocusRequester.Default } }
                .focusGroup()
        ) {
            BasicText("Music", style = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = 26.sp, color = Color.White), modifier = Modifier.padding(start = 17.dp))
            BasicText(
                when {
                    others.isNotEmpty() -> "For ${g.title}"
                    player.now == GameThemePlayer.Now.Looking -> "Finding its theme\u2026"
                    found == null -> "YouTube can\u2019t be reached now"
                    else -> "Nothing found is surely this game\u2019s theme, so none plays"
                },
                style = TextStyle(fontFamily = OutfitFamily, fontSize = 13.sp, color = Color.White.copy(alpha = 0.66f)),
                maxLines = if (others.isEmpty()) 2 else 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 17.dp, top = 4.dp, bottom = 12.dp)
            )
            val silent = !on || (found?.chosen == true && found.now == null)
            // (all but the keys' own line, so the finds have the whole height there is)
            Column(Modifier.weight(1f)) {
            val along = rememberScrollState()
            val names = remember(others) { others.map { GameThemeMatch.shown(it.title, g.title) } }
            // (whole names or none: what scrolls past the list's ends melts there; whole-OS round 61
            // read names cut through their letters)
            Column(
                Modifier.weight(1f, fill = false).softEnds(top = { along.canScrollBackward }, foot = { along.canScrollForward }).verticalScroll(along).padding(3.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                others.forEachIndexed { i, t ->
                    val chosen = !silent && found?.now?.id == t.id
                    MusicRow(
                        // (two of one name are told apart by the length under it)
                        names[i],
                        // (whose it is where that is its maker; else what tells it from the others, never an uploader's name)
                        listOfNotNull(
                            t.by.removeSuffix(" - Topic").takeIf { GameThemeMatch.maker(it) },
                            when { t.ms in 1..74_999 -> "Short"; t.ms > 6 * 60_000 -> "Long"; else -> null },
                            if (t.ms > 0) "%d:%02d".format(t.ms / 60_000, t.ms / 1000 % 60) else null
                        ).joinToString("  \u00B7  "),
                        chosen, color, if (i == 0) Modifier.focusRequester(first) else Modifier
                    ) { Log.i(TAG, "music chosen ${t.title}"); play(t) }
                }
            }
            Box(Modifier.padding(horizontal = 14.dp, vertical = 8.dp).fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.14f)))
            // (in line with the names over them, whose list keeps 3 dp for its plate)
            Column(Modifier.padding(horizontal = 3.dp)) {
            MusicRow("No music for this game", null, silent && on, color, if (others.isEmpty()) Modifier.focusRequester(first) else Modifier) { Log.i(TAG, "music none"); play(null) }
            MusicRow("Find other music", null, false, color, Modifier) {
                Log.i(TAG, "music looked for again")
                GameThemes.forget(context, g.title, console)
                if (!GameThemes.on(context)) GameThemes.turn(context, true)
                tick++
                player.show(g.title, console, yours)
            }
            MusicRow("Music when a game opens", if (on) "On" else "Off", false, color, Modifier) {
                val to = !on
                GameThemes.turn(context, to)
                tick++
                Log.i(TAG, "music in channels ${if (to) "on" else "off"}")
                if (to) player.show(g.title, console, yours) else player.choose(null, g.title)
            }
            }
            }
            Row(Modifier.padding(start = 17.dp, top = 12.dp), horizontalArrangement = Arrangement.spacedBy(26.dp)) {
                SheetHint("OK", "Choose")
                SheetHint("Back", "Close")
            }
        }
    }
}

/** "today 21:04", "yesterday 18:30", "12 min ago": when a moment was, after other words. */
internal fun momentSaid(at: Long): String {
    val now = System.currentTimeMillis()
    return RetroSaveFiles.whenSaid(at, now, java.util.TimeZone.getDefault().getOffset(now).toLong())
        .let { if (it.startsWith("Today") || it.startsWith("Yesterday") || it.startsWith("Just")) it.replaceFirstChar { c -> c.lowercase() } else it }
}

private val DarkScreen by lazy {
    android.graphics.Bitmap.createBitmap(64, 48, android.graphics.Bitmap.Config.ARGB_8888).apply { eraseColor(0xFF0A1124.toInt()) }.asImageBitmap()
}

/**
 * A classic game's saved moments: where it was left, its quick save and slots, and where it stood
 * before one of them was gone back to. The one in focus is on the game's own screen beside the list;
 * OK starts the game right there, and what was left stands by, so nothing is lost by going back.
 */
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
private fun MomentPicker(g: RetroLibrary.Game, known: List<com.lumera.app.os.RetroSaves.Slot>, color: Color, onLook: (RetroLeft.Moment?) -> Unit, onFresh: () -> Unit, onStart: (Int) -> Unit) {
    val context = LocalContext.current
    // (the list at once from what is known of it; the pictures one by one as they are read, the one looked at first)
    val pictures = remember(g.path) { androidx.compose.runtime.mutableStateMapOf<Int, RetroLeft.Moment>() }
    val read = remember(g.path) { androidx.compose.runtime.mutableStateMapOf<Int, Long>() }
    val rows = remember(known) { known.filterNot { it.earlier }.sortedWith(compareBy({ it.slot != RetroSaveFiles.AUTO }, { it.slot != RetroSaveFiles.WAS }, { -it.at })) }
    // (the game's own save as it was earlier days, at the list's foot)
    val days = remember(known) { known.filter { it.earlier }.sortedByDescending { it.at } }
    val first = remember { FocusRequester() }
    var has by remember { mutableStateOf(false) }
    var on by remember { mutableIntStateOf(RetroSaveFiles.AUTO) }
    FocusOnceShown(first) { has }
    LaunchedEffect(on, rows, days) {
        // (a day's own picture as it is looked at, and the one after it)
        val near = days.indexOfFirst { it.slot == on }.let { i -> if (i < 0) emptyList() else days.subList(i, minOf(i + 2, days.size)) }
        for (s in (near + rows).sortedBy { it.slot != on }) if (pictures[s.slot]?.at != s.at) {
            withContext(Dispatchers.IO) { runCatching { RetroLeft.shot(context, g, s) }.getOrNull() }?.let { pictures[s.slot] = it }
            read[s.slot] = s.at
        }
        Log.i(TAG, "moments of ${g.name}: ${pictures.size}")
    }
    // (from the beginning: the game's own title screen, or a frame of it where nobody has kept that)
    val scene = rememberClassicScene(g)
    var title by remember(g.path) { mutableStateOf<ImageBitmap?>(null) }
    var asked by remember(g.path) { mutableStateOf(false) }
    LaunchedEffect(g.path) { title = withContext(Dispatchers.IO) { runCatching { RetroLibrary.titleScreen(context, g) }.getOrNull() }; asked = true }
    val opening = title ?: scene.takeIf { asked }
    // (a dark screen for one whose picture isn't there: never another save's under this one's name.
    // One still being read has a moment first, so the list never opens by way of a black screen)
    LaunchedEffect(on, pictures[on], read[on], opening, asked) {
        val s = (rows + days).firstOrNull { it.slot == on }
        val waits = if (on == Int.MIN_VALUE) opening == null && !asked else s != null && pictures[on] == null && read[on] != s.at
        if (waits) delay(220)
        onLook(
            if (on == Int.MIN_VALUE) RetroLeft.Moment(on, 0L, opening ?: DarkScreen)
            else if (s == null) null else RetroLeft.Moment(s.slot, s.at, // (an earlier day opens at the title: that is what stands there, the day’s own screen in its row)
                opening.takeIf { s.earlier } ?: pictures[on]?.picture ?: DarkScreen)
        )
    }
    val rise by animateFloatAsState(if (has) 1f else 0f, tween(260, easing = FastOutSlowInEasing), label = "MomentsRise")
    Box(Modifier.fillMaxSize().drawBehind {
        drawRect(Brush.horizontalGradient(0.55f to Color.Transparent, 0.63f to Night.copy(alpha = 0.4f * rise), 0.74f to Night.copy(alpha = 0.8f * rise), 1f to Night.copy(alpha = 0.94f * rise)))
    }) {
        Column(
            Modifier
                .align(Alignment.CenterEnd)
                .fillMaxHeight()
                .width(392.dp)
                .graphicsLayer { alpha = rise; if (!OsAccess.still) translationX = (1f - rise) * 26.dp.toPx() }
                .padding(end = Side - 14.dp, top = 52.dp, bottom = 24.dp)
                .onFocusChanged { if (it.hasFocus) has = true }
                .focusProperties { exit = { d -> if (d == FocusDirection.Left || d == FocusDirection.Right || d == FocusDirection.Up || d == FocusDirection.Down) FocusRequester.Cancel else FocusRequester.Default } }
                .focusGroup()
        ) {
            BasicText("Saves", style = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = 26.sp, color = Color.White), modifier = Modifier.padding(start = 17.dp))
            BasicText(
                // (somebody else's alone: there is no place of one's own yet to be kept)
                rows.mapNotNull { it.whose }.firstOrNull()?.takeIf { rows.none { it.slot == RetroSaveFiles.AUTO } }?.let { "$it\u2019s place stays as it is" } ?: "Going back keeps where you left it",
                style = TextStyle(fontFamily = OutfitFamily, fontSize = 13.sp, color = Color.White.copy(alpha = 0.66f)),
                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 17.dp, top = 4.dp, bottom = 12.dp)
            )
            val along = rememberScrollState()
            Column(
                Modifier.weight(1f).softEnds(top = { along.canScrollBackward }, foot = { along.canScrollForward }).verticalScroll(along).padding(3.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                rows.forEachIndexed { i, s ->
                    MusicRow(
                        s.name, momentSaid(s.at).replaceFirstChar { it.uppercase() }.let { if (s.slot == RetroSaveFiles.WAS) "$it \u00B7 undoes going back" else it }, false, color,
                        (if (i == 0) Modifier.focusRequester(first) else Modifier).onFocusChanged { if (it.isFocused) on = s.slot },
                        shows = { pictures[s.slot]?.picture }, tall = 64.dp,
                        face = s.whose?.let { w -> remember(s.slot) { Seat(s.slot, w, s.at, com.lumera.app.os.RetroPeople.profileOf(context, s.slot)) } }
                    ) { Log.i(TAG, "moment ${s.slot}"); onStart(s.slot) }
                }
                MusicRow(
                    "From the beginning", if (rows.any { it.whose == null }) "Your saves stay" else "Begins your own", false, color,
                    (if (rows.isEmpty()) Modifier.focusRequester(first) else Modifier).onFocusChanged { if (it.isFocused) on = Int.MIN_VALUE },
                    shows = { opening }, tall = 64.dp
                ) { Log.i(TAG, "from the beginning"); onFresh() }
                if (days.isNotEmpty()) {
                    BasicText(
                        "The game\u2019s own save, day by day  \u00B7  Opens at its title",
                        style = TextStyle(fontFamily = OutfitFamily, fontSize = 13.sp, color = Color.White.copy(alpha = 0.66f)),
                        maxLines = 1, modifier = Modifier.padding(start = 14.dp, top = 16.dp, bottom = 6.dp)
                    )
                    days.forEach { s ->
                        MusicRow(
                            momentSaid(s.at).replaceFirstChar { it.uppercase() }, null, false, color,
                            Modifier.onFocusChanged { if (it.isFocused) on = s.slot },
                            shows = { pictures[s.slot]?.picture ?: opening }, tall = 64.dp
                        ) { Log.i(TAG, "earlier day ${s.slot}"); onStart(s.slot) }
                    }
                }
            }
            Row(Modifier.padding(start = 17.dp, top = 12.dp), horizontalArrangement = Arrangement.spacedBy(26.dp)) {
                SheetHint("OK", "Start there")
                SheetHint("Back", "Close")
            }
        }
    }
}

/** A list's ends melted over 18 dp where it goes on, whole where it doesn't. */
internal fun Modifier.softEnds(top: () -> Boolean, foot: () -> Boolean) = graphicsLayer {
    compositingStrategy = if (top() || foot()) androidx.compose.ui.graphics.CompositingStrategy.Offscreen else androidx.compose.ui.graphics.CompositingStrategy.Auto
}.drawWithContent {
    drawContent()
    // (over a whole row's height at the foot: in 18 dp its words were cut in two; visual critic 17)
    val e = 24.dp.toPx()
    val f = 44.dp.toPx()
    if (top()) drawRect(Brush.verticalGradient(0f to Color.Transparent, 1f to Color.Black, startY = 0f, endY = e), size = Size(size.width, e), blendMode = androidx.compose.ui.graphics.BlendMode.DstIn)
    if (foot()) drawRect(Brush.verticalGradient(0f to Color.Black, 1f to Color.Transparent, startY = size.height - f, endY = size.height), topLeft = Offset(0f, size.height - f), size = Size(size.width, f), blendMode = androidx.compose.ui.graphics.BlendMode.DstIn)
}

/** Why a PC's game didn't come, as far as the box can tell. */
private fun pcWhy(context: android.content.Context, g: PcLibrary.Game, awake: Boolean): String = when {
    PcFinder.moonlight(context) == null && !OsGames.demo -> "Moonlight shows PC games here, and it isn\u2019t on the box yet"
    !awake && !PcLibrary.refused -> "${g.pcName} isn\u2019t answering. See that it is on, then try again"
    PcLibrary.refused -> "Moonlight couldn\u2019t be opened. See that it is up to date"
    else -> "Moonlight didn\u2019t come up. Try again"
}

/**
 * The game's options beside its own screen, as its music and its saves are: what each does is said at
 * the foot for the one in focus, so the list stands still.
 */
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
private fun OptionPicker(g: AnyGame, color: Color, onDone: () -> Unit, onFresh: () -> Unit, onPictures: () -> Unit, kept: Int, onKept: () -> Unit) {
    val context = LocalContext.current
    var tick by remember { mutableIntStateOf(0) }
    com.lumera.app.os.GameFaces.changed
    val rows = channelRows(context, g, tick, { tick++ }, onDone, onFresh, onPictures, kept, onKept)
    val first = remember { FocusRequester() }
    var has by remember { mutableStateOf(false) }
    var on by remember { mutableStateOf<String?>(null) }
    FocusOnceShown(first) { has }
    LaunchedEffect(Unit) { Log.i(TAG, "options of ${g.title}: ${rows.size}") }
    val rise by animateFloatAsState(if (has) 1f else 0f, tween(260, easing = FastOutSlowInEasing), label = "OptionsRise")
    Box(Modifier.fillMaxSize().drawBehind {
        drawRect(Brush.horizontalGradient(0.55f to Color.Transparent, 0.63f to Night.copy(alpha = 0.4f * rise), 0.74f to Night.copy(alpha = 0.8f * rise), 1f to Night.copy(alpha = 0.94f * rise)))
    }) {
        Column(
            Modifier
                .align(Alignment.CenterEnd)
                .fillMaxHeight()
                .width(392.dp)
                .graphicsLayer { alpha = rise; if (!OsAccess.still) translationX = (1f - rise) * 26.dp.toPx() }
                .padding(end = Side - 14.dp, top = 52.dp, bottom = 24.dp)
                .onFocusChanged { if (it.hasFocus) has = true }
                .focusProperties { exit = { d -> if (d == FocusDirection.Left || d == FocusDirection.Right || d == FocusDirection.Up || d == FocusDirection.Down) FocusRequester.Cancel else FocusRequester.Default } }
                .focusGroup()
        ) {
            BasicText("Options", style = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = 26.sp, color = Color.White), modifier = Modifier.padding(start = 17.dp))
            BasicText(
                "For ${g.title}",
                style = TextStyle(fontFamily = OutfitFamily, fontSize = 13.sp, color = Color.White.copy(alpha = 0.66f)),
                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 17.dp, top = 4.dp, bottom = 12.dp)
            )
            val along = rememberScrollState()
            Column(
                Modifier.weight(1f).softEnds(top = { along.canScrollBackward }, foot = { along.canScrollForward }).verticalScroll(along).padding(3.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                rows.forEachIndexed { i, r ->
                    androidx.compose.runtime.key(r.key) {
                        val turn = com.lumera.app.os.rememberOsTurn(r.key, r.on, r.act)
                        val toggle = r.kind == RowKind.Toggle
                        MusicRow(
                            r.title, null, false, color,
                            (if (i == 0) Modifier.focusRequester(first) else Modifier).onFocusChanged { if (it.isFocused) on = r.key },
                            value = r.value.takeUnless { toggle }, switch = if (toggle) turn.shown else null, quiet = r.kind == RowKind.Info
                        ) { Log.i(TAG, "option ${r.key}"); if (toggle) turn.press() else r.act() }
                    }
                }
            }
            // (three lines kept for it, so nothing moves as it changes)
            BasicText(
                rows.firstOrNull { it.key == on }?.note.orEmpty(),
                style = TextStyle(fontFamily = OutfitFamily, fontSize = 13.sp, lineHeight = 18.sp, color = Color.White.copy(alpha = 0.76f)),
                maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 17.dp, end = 14.dp, top = 12.dp).height(56.dp)
            )
            Row(Modifier.padding(start = 17.dp, top = 10.dp), horizontalArrangement = Arrangement.spacedBy(26.dp)) {
                SheetHint("OK", "Choose")
                SheetHint("Back", "Close")
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun MusicRow(
    title: String, line: String?, chosen: Boolean, color: Color, modifier: Modifier, /** A small picture at its left, once there is one; null: a row of words. */ shows: (() -> ImageBitmap?)? = null, tall: androidx.compose.ui.unit.Dp? = null,
    /** Said at its right. */ value: String? = null, /** On or off, as a switch at its right. */ switch: Boolean? = null, /** It only says something: OK does nothing there. */ quiet: Boolean = false, /** Whose it is, on its picture’s corner. */ face: Seat? = null, onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val lit by animateFloatAsState(if (focused) 1f else 0f, tween(if (focused) 100 else 160), label = "MusicRowLit")
    val shape = RoundedCornerShape(14.dp)
    Surface(
        onClick = onClick,
        modifier = modifier.fillMaxWidth().height(tall ?: if (line == null) 40.dp else 48.dp).onFocusChanged { focused = it.isFocused }
            // (only the plate comes out, so the words don't move under the eye; whole-OS round 61)
            .drawBehind {
                if (lit <= 0f) return@drawBehind
                val o = if (OsAccess.still) 0f else 3.dp.toPx() * lit
                drawRoundRect(Color.White.copy(alpha = if (quiet) 0.13f * lit else lit), topLeft = Offset(-o, -o), size = Size(size.width + o * 2f, size.height + o * 2f), cornerRadius = CornerRadius(14.dp.toPx() + o))
            },
        shape = ClickableSurfaceDefaults.shape(shape = shape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f, pressedScale = 0.98f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.Transparent, contentColor = Color.White,
            focusedContainerColor = Color.Transparent, focusedContentColor = Color.White,
            pressedContainerColor = Color.Transparent, pressedContentColor = Color.White
        )
    ) {
        val ink = if (quiet) 0f else lit
        Row(
            Modifier.fillMaxSize().padding(start = if (shows != null) 8.dp else 14.dp, end = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (shows != null) {
                Box(Modifier.size(width = 68.dp, height = 50.dp)) {
                    Box(Modifier.fillMaxSize().clip(RoundedCornerShape(9.dp)).background(Night.copy(alpha = 0.55f))) {
                        shows()?.let { Image(it, null, contentScale = if (it.width / it.height.toFloat() in 1.05f..1.45f) ContentScale.FillBounds else ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
                    }
                    if (face != null) SeatFace(face, Modifier.align(Alignment.BottomEnd).offset(x = 5.dp, y = 4.dp))
                }
                Spacer(Modifier.width(13.dp))
            }
            Column(Modifier.weight(1f)) {
                BasicText(title, style = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = 16.sp, color = lerp(if (quiet) Color.White.copy(alpha = 0.7f) else Color.White, Ink, ink)), maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (!line.isNullOrEmpty()) BasicText(line, style = TextStyle(fontFamily = OutfitFamily, fontSize = 12.sp, color = lerp(Color.White.copy(alpha = 0.6f), Ink.copy(alpha = 0.7f), lit)), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (value != null) {
                Spacer(Modifier.width(12.dp))
                BasicText(value, style = TextStyle(fontFamily = OutfitFamily, fontSize = 14.sp, color = lerp(Color.White.copy(alpha = 0.62f), Ink.copy(alpha = 0.7f), ink)), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 170.dp))
            }
            if (switch != null) {
                Spacer(Modifier.width(12.dp))
                com.lumera.app.os.OsSwitch(switch, { lit })
            }
            if (chosen) {
                Spacer(Modifier.width(10.dp))
                NeonGlyph(Glyph.Check, { lerp(lerp(color, Color.White, 0.3f), Ink, lit) }, Modifier.size(20.dp), plain = true)
            }
        }
    }
}
