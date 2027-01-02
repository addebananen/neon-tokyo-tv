package com.lumera.app.launcher

import androidx.compose.ui.layout.boundsInWindow
import android.util.Log
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Surface
import com.lumera.app.os.OsAccess
import com.lumera.app.os.RetroLibrary

/**
 * Neon Tokyo OS: the classic games on the box one by one (RetroArch's playlists, see
 * [RetroLibrary]): a row of them on the Games tab, the ones played last first, and the whole
 * library as a sheet over Home, the consoles on the left and the games' boxes on the right, as a
 * console's own library is laid out. OK starts a game straight in RetroArch.
 */

/** The box art of [game] as soon as it is in the cache, or null while there is none. */
@Composable
private fun rememberArt(game: RetroLibrary.Game): ImageBitmap? {
    val context = LocalContext.current
    val came = RetroLibrary.artCame
    // (the state outlives a change of game, so the new game's own picture is set first: the
    // Continue card kept the last game's box under another game's name; games critic 4)
    return produceState(RetroLibrary.cachedArt(game), game.path, came) {
        value = RetroLibrary.cachedArt(game)
        if (value == null) value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { RetroLibrary.art(context, game) }
    }.value
}

/**
 * What kind of machine a console is, for a plain cover's glyph: a handheld, a disc console, an
 * arcade board, a PC, else a controller (games visual critic 8: ten of twelve plain covers wore
 * the same gamepad).
 */
internal fun consoleGlyph(console: RetroLibrary.Console): Glyph = when (console.short) {
    "GBA", "GB Color", "Game Boy", "DS", "Game Gear", "PSP", "Neo Geo Pocket", "Lynx", "WonderSwan" -> Glyph.Handheld
    "GameCube", "Mega-CD", "Saturn", "Dreamcast", "PS2", "PlayStation", "Famicom Disk" -> Glyph.Disc
    "Wii" -> Glyph.Wii
    "Arcade" -> Glyph.Arcade
    "DOS" -> Glyph.Pc
    "NES" -> Glyph.PadBrick
    "SNES" -> Glyph.PadBone
    "N64" -> Glyph.PadGrips
    "Mega Drive", "32X" -> Glyph.PadBend
    else -> Glyph.Gamepad
}

/**
 * A console's mark for a small plain cover, short enough for one line in 50 dp at 11 sp: its own
 * short name where that is short, else the mark retro players know it by.
 */
internal fun cartridgeTag(console: RetroLibrary.Console): String {
    val short = console.short
    if (short.length <= 6 && ' ' !in short) return short.uppercase()
    return when (short) {
        "Famicom Disk" -> "FDS"
        "GameCube" -> "GC"
        "GB Color" -> "GBC"
        "Game Boy" -> "GB"
        "Virtual Boy" -> "VB"
        "Mega Drive" -> "MD"
        "Master System" -> "SMS"
        "Game Gear" -> "GG"
        "Mega-CD" -> "MCD"
        "Dreamcast" -> "DC"
        "PlayStation" -> "PS1"
        "PC Engine" -> "PCE"
        "Neo Geo Pocket" -> "NGP"
        "Neo Geo" -> "NEO"
        "Atari 2600" -> "2600"
        "Atari 7800" -> "7800"
        else -> short.split(' ', '-').filter { it.isNotEmpty() }.joinToString("") { it.take(1) }.uppercase().take(4)
    }
}

/**
 * A game's box, small (a card's slot), in the shape it had, as on the game view's shelves ([BoxOnShelf]): a wide
 * one in a tall slot stood between two smeared bands. With no picture, its own sun over the sea ([PlainBox]).
 */
@Composable
private fun BoxFace(game: RetroLibrary.Game, art: ImageBitmap?, shape: RoundedCornerShape, modifier: Modifier = Modifier) {
    Box(modifier, contentAlignment = Alignment.Center) {
        if (art != null) Image(
            art, null, contentScale = ContentScale.Fit,
            modifier = Modifier.aspectRatio(art.width / art.height.toFloat(), matchHeightConstraintsFirst = art.width < art.height).clip(RoundedCornerShape(4.dp))
                .drawWithContent { drawContent(); drawRoundRect(Color.White.copy(alpha = 0.16f), cornerRadius = androidx.compose.ui.geometry.CornerRadius(4.dp.toPx()), style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx())) }
        )
        else PlainBox(game.console.color, "", "", null, Modifier.fillMaxSize().clip(shape), of = game.name)
    }
}

/** One classic game on the Games tab's row: its box small on the left, its name and console beside it. */
@Composable
internal fun ClassicCard(
    game: RetroLibrary.Game,
    shape: RoundedCornerShape,
    focus: FocusRequester?,
    onFocusColor: (String?, String, Color) -> Unit,
    onSpot: (Spot) -> Unit,
    onHold: () -> Unit,
    onPlay: () -> Unit
) {
    val look = LocalHomeLook.current
    val brand = game.console.color
    val art = rememberArt(game)
    NeonTile(
        width = BigTile.first,
        height = BigTile.second,
        shape = shape,
        color = look.tint(brand),
        onClick = onPlay,
        onFocus = { onFocusColor(null, game.name, brand) },
        onFocusRect = { onSpot(Spot(it, brand)) },
        focusRequester = focus,
        onHold = onHold
    ) { focused ->
        GameAhead(focused, game.name, game.console.short, game)
        Row(Modifier.fillMaxSize().padding(start = 9.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            BoxFace(game, art, RoundedCornerShape(7.dp), modifier = Modifier.size(width = 50.dp, height = 64.dp))
            Spacer(Modifier.width(11.dp))
            // (the name at the one height every card of the Games tab has it)
            Column(Modifier.weight(1f).align(Alignment.Top).padding(top = CardNameTop)) {
                BasicText(
                    game.name,
                    style = TextStyle(fontFamily = look.font, fontWeight = look.weight, fontSize = 14.sp, color = look.text, lineHeight = 16.sp),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                // The console under every card: its short name under a box of art, its whole name
                // under a plain cover that already wears the short one (round 37: "SNES" under an
                // SNES cover; visual critic 6: the dump's region, "World", read as the console)
                // (the whole name always, short marks only on covers: games visual critic 8 read "SNES"
                // beside "Game Boy Color" in one row)
                val line = game.console.name
                run {
                    Spacer(Modifier.height(3.dp))
                    BasicText(
                        line,
                        style = TextStyle(fontFamily = look.font, fontSize = 11.5.sp, color = look.text.copy(alpha = 0.72f)),
                        maxLines = 1
                    )
                }
            }
        }
    }
}

/** The whole library over Home: the consoles on the left, their games' boxes in a grid on the right. */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun ClassicLibrary(startAt: String? = null, /** The sign on the street that was pressed, in the window: its mark leaves it and becomes the room's own. */ sign: androidx.compose.ui.geometry.Rect? = null, onDone: () -> Unit) {
    val context = LocalContext.current
    val library = RetroLibrary.now
    // null = every console
    var chosen by remember { mutableStateOf(startAt) }
    val shown = remember(library, chosen) { if (chosen == null) library.games else library.games.filter { it.console.short == chosen } }
    LaunchedEffect(Unit) { Log.i("ClassicGames", "open ${library.games.size} games") }
    DisposableEffect(Unit) { onDispose { Log.i("ClassicGames", "closed") } }
    // The boxes of what is shown, brought into the cache as the console is chosen
    LaunchedEffect(shown) {
        com.lumera.app.os.OsHealth.behind("the classics' boxes", Unit) { RetroLibrary.fetchArt(context, shown) }
    }
    VeilsHome()
    // OK held on a box: that game's own options, over the library (function critic 14: held here it did nothing)
    var held by remember { mutableStateOf<RetroLibrary.Game?>(null) }
    // A box pressed: the game's channel, grown out of it
    var channel by remember { mutableStateOf<ChannelAsk?>(null) }
    // The empty place at a shelf's end pressed: more games, over the library
    var adding by remember { mutableStateOf(false) }
    if (adding) GameDropSheet(library.consoles.firstOrNull { it.short == chosen }, onClose = { adding = false })
    held?.let { g ->
        // (started from here its channel opens and starts at once, round 27)
        ClassicOptions(g, onPlay = { held = null; channel = ChannelAsk(anyGameOf(g), listOf(anyGameOf(g)), null, cover = true).also { it.again = true } }, onDone = { held = null },
            onFresh = { held = null; channel = ChannelAsk(anyGameOf(g), listOf(anyGameOf(g)), null, cover = true).also { it.fresh = true; it.again = true } })
    }
    channel?.let { c -> GameChannel(c, onStarted = { channel = null; onDone() }, onDone = { channel = null }) }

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
        // The mark's way from the sign on the street to the head of its room
        val flight = remember { Animatable(if (sign == null || OsAccess.still) 1f else 0f) }
        LaunchedEffect(Unit) { if (flight.value < 1f) { flight.animateTo(1f, tween(420, easing = FastOutSlowInEasing)); Log.i("ClassicGames", "the sign is the room") } }
        val mark = remember { arrayOfNulls<androidx.compose.ui.layout.LayoutCoordinates>(1) }
        val told = remember { booleanArrayOf(false) }
        // (the library steps back while a game's options stand over it, as the view of every game does)
        val away by animateFloatAsState(if (held != null || adding) 0f else 1f, tween(if (held != null || adding) 120 else 260), label = "ClassicAway")
        val console = library.consoles.firstOrNull { it.short == chosen }
        // The room's light: the console's own, from the far corner over its shelves
        val light by androidx.compose.animation.animateColorAsState(console?.color?.let { ownLight(it, it) } ?: Color.Transparent, tween(if (OsAccess.still) 0 else 420), label = "ClassicRoom")
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = away }.drawBehind {
            sheetNight(rise.value)
            // (over the shelves themselves: from the far corner alone a blue console's room was Home's own blue; visual critic 19)
            val k = light.alpha * rise.value * ((flight.value - 0.5f) / 0.5f).coerceIn(0f, 1f)
            if (k > 0f) drawRect(Brush.radialGradient(
                0f to light.copy(alpha = 0.5f * k), 0.45f to light.copy(alpha = 0.22f * k), 1f to light.copy(alpha = 0f),
                center = Offset(size.width * 0.66f, size.height * 0.12f), radius = size.width * 0.8f
            ))
            if (!told[0] && rise.value >= 1f) { told[0] = true; Log.i("ClassicGames", "drawn") }
        }) {
            Row(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        alpha = rise.value
                        if (!OsAccess.still) translationY = (1f - rise.value) * 18.dp.toPx()
                    }
                    .padding(start = Side, end = Side, top = 44.dp, bottom = 24.dp)
            ) {
                // The consoles, as Settings' list: every console first
                // (the words on the keyline, the lit plate reaching out past it into the margin, as
                // tvOS lists do: round 38 found the words 16 dp in, at 95 px where Home's are at 73)
                var inList by remember { mutableStateOf(false) }
                val first = remember { FocusRequester() }
                var landed by remember { mutableStateOf(false) }
                val own = remember(library) { HashMap<String?, FocusRequester>().apply { put(null, FocusRequester()); library.consoles.forEach { put(it.short, FocusRequester()) } } }
                Column(Modifier.offset(x = (-16).dp).width(230.dp).fillMaxHeight().onFocusChanged { inList = it.hasFocus }) {
                    BasicText(
                        "Classic games",
                        style = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = 30.sp, color = Color.White),
                        maxLines = 1,
                        modifier = Modifier.padding(start = 16.dp)
                    )
                    Spacer(Modifier.height(4.dp))
                    BasicText(
                        // (the whole library's; what is shown of it is said over its shelves)
                        "${if (library.games.size == 1) "1 game" else "${library.games.size} games"} on ${if (library.consoles.size == 1) "1 console" else "${library.consoles.size} consoles"}",
                        style = TextStyle(fontFamily = OutfitFamily, fontSize = 13.sp, color = Color.White.copy(alpha = 0.66f)),
                        maxLines = 1,
                        modifier = Modifier.padding(start = 16.dp)
                    )
                    Spacer(Modifier.height(18.dp))
                    val rows = remember(library) { listOf<RetroLibrary.Console?>(null) + library.consoles }
                    // (opened at a console far down: its row is there from the start, and Left finds it)
                    val along = androidx.compose.foundation.lazy.rememberLazyListState((rows.indexOfFirst { it?.short == chosen } - 3).coerceAtLeast(0))
                    LazyColumn(Modifier.weight(1f), state = along, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        itemsIndexed(rows, key = { _, c -> c?.short ?: "all" }) { _, c ->
                            val count = if (c == null) library.games.size else library.games.count { it.console.short == c.short }
                            ConsoleRow(
                                title = c?.name ?: "All games",
                                count = count,
                                color = c?.color ?: OsChosen,
                                chosen = chosen == c?.short,
                                modifier = own[c?.short]?.let { Modifier.focusRequester(it) } ?: Modifier,
                                onPress = { runCatching { first.requestFocus() } },
                                onFocus = {
                                    if (chosen != c?.short) Log.i("ClassicGames", "console ${c?.short ?: "all"}")
                                    chosen = c?.short
                                }
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(20.dp), modifier = Modifier.padding(start = 16.dp)) {
                        // (in the list OK shows a console's games; in the boxes it plays: round 41)
                        // (two at most: a third had no room in this column and stood on end, a
                        // letter a line; that OK plays a game needs no saying, that holding it
                        // opens its options does)
                        if (inList) SheetHint("OK", "Show") else SheetHint("Hold OK", "Options")
                        SheetHint("Back", "Close")
                    }
                }
                Spacer(Modifier.width(14.dp))
                // The room: what is in focus by name over the shelves, and the games on them
                FocusOnceShown(first) { landed }
                var focused by remember { mutableStateOf<RetroLibrary.Game?>(null) }
                GameAhead(focused != null && channel == null, focused?.name, focused?.console?.short, focused)
                Column(Modifier.weight(1f).fillMaxHeight()) {
                    ConsoleHead(shown, console, focused, { mark[0] = it }, { if (flight.value >= 1f) 1f else 0f }, Modifier.padding(start = BoxSide).fillMaxWidth().height(44.dp))
                    Spacer(Modifier.height(8.dp))
                    ConsoleShelves(
                        shown, console, channel, first, landed, { own[chosen] ?: FocusRequester.Default },
                        onFocus = { g ->
                            if (!landed && g != null) { landed = true; Log.i("ClassicGames", "in focus ${g.name}") }
                            focused = g
                        },
                        onHold = { held = it },
                        onPlay = { g, at -> if (channel != null) channel?.again = true else channel = ChannelAsk(anyGameOf(g), shown.map(::anyGameOf), at, cover = true) },
                        onAdd = { Log.i("ClassicGames", "add to ${console?.short ?: "all"}"); adding = true },
                        modifier = Modifier.weight(1f).fillMaxWidth()
                    )
                }
            }
            if (sign != null && flight.value < 1f) Box(Modifier.fillMaxSize().drawBehind {
                val t = flight.value
                val to = mark[0]?.takeIf { it.isAttached }?.boundsInWindow() ?: return@drawBehind
                if (t >= 1f || console == null) return@drawBehind
                // (where the sign has its mark: 14 in, 29 across)
                val from = androidx.compose.ui.geometry.Rect(Offset(sign.left + 14.dp.toPx(), sign.center.y - 14.5f.dp.toPx()), androidx.compose.ui.geometry.Size(29.dp.toPx(), 29.dp.toPx()))
                neonMark(consoleGlyph(console).path, console.color, androidx.compose.ui.geometry.lerp(from, to, t), 1f)
            })
        }
    }
}

/** A console in the sheet's list: bare at rest, a white plate in focus; the one shown has its colour's mark. */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun ConsoleRow(title: String, count: Int, color: Color, chosen: Boolean, modifier: Modifier, onPress: () -> Unit, onFocus: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val lit by animateFloatAsState(if (focused) 1f else 0f, tween(if (focused) 150 else 220), label = "ConsoleRowLit")
    val ink = lerp(Color.White, Color(0xFF0A1222), lit)
    Surface(
        onClick = onPress,
        modifier = modifier
            .fillMaxWidth()
            .height(42.dp)
            .onFocusChanged {
                focused = it.isFocused
                if (it.isFocused) onFocus()
            },
        shape = ClickableSurfaceDefaults.shape(shape = RoundedCornerShape(12.dp)),
        scale = ClickableSurfaceDefaults.scale(focusedScale = if (OsAccess.still) 1f else 1.025f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.Transparent, contentColor = Color.White,
            focusedContainerColor = Color.Transparent, focusedContentColor = Color.White,
            pressedContainerColor = Color.Transparent, pressedContentColor = Color.White
        )
    ) {
        Row(
            Modifier
                .fillMaxSize()
                .drawBehind {
                    val r = CornerRadius(12.dp.toPx())
                    if (lit > 0f) drawRoundRect(Color.White.copy(alpha = 0.95f * lit), cornerRadius = r)
                    // (the console shown while the focus is in the grid: a short bar of its colour)
                    if (chosen && lit < 1f) drawRoundRect(
                        color.copy(alpha = 1f - lit),
                        topLeft = Offset(4.dp.toPx(), size.height * 0.28f),
                        size = androidx.compose.ui.geometry.Size(3.dp.toPx(), size.height * 0.44f),
                        cornerRadius = CornerRadius(2.dp.toPx())
                    )
                }
                .padding(start = 16.dp, end = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            BasicText(
                title,
                style = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = 15.sp, color = ink.copy(alpha = if (chosen || focused) 1f else 0.82f)),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(12.dp))
            BasicText(
                "$count",
                style = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = 13.sp, color = ink.copy(alpha = 0.6f)),
                maxLines = 1
            )
        }
    }
}

/** [game]'s box art where RetroArch has some (brought from the cache, or read behind), else null. */
@Composable
internal fun rememberClassicArt(game: RetroLibrary.Game): ImageBitmap? = rememberArt(game)

/** A moment of [game] (a frame of play, else its title screen) as soon as it is kept, or null. */
@Composable
internal fun rememberClassicScene(game: RetroLibrary.Game): ImageBitmap? {
    val context = LocalContext.current
    val came = RetroLibrary.artCame
    // (a new game's own scene first, never the last game's kept on; games critic 4)
    return produceState(RetroLibrary.cachedScene(game), game.path, came) {
        value = RetroLibrary.cachedScene(game)
        if (value == null) value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { RetroLibrary.scene(context, game) }
    }.value
}

/** An old console's few pixels are drawn up square and sharp; a picture of one's own, of many, softly. */
internal fun pixelsOf(scene: ImageBitmap): androidx.compose.ui.graphics.FilterQuality =
    if (scene.height > 480) androidx.compose.ui.graphics.FilterQuality.Medium else androidx.compose.ui.graphics.FilterQuality.None

/** [game]'s box, small (the Games tab's "Continue playing" card shows the classic game left in it). */
@Composable
internal fun ClassicBox(game: RetroLibrary.Game, modifier: Modifier = Modifier) {
    BoxFace(game, rememberArt(game), RoundedCornerShape(7.dp), modifier = modifier)
}
