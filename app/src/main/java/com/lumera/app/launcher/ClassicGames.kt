package com.lumera.app.launcher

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
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.ui.layout.layout
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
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
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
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
 * A game's box, small (a card's slot): its art where there is some, else a box drawn in its
 * console's colour with the console's mark in the middle. The library's grid draws [CoverFace].
 */
@Composable
private fun BoxFace(game: RetroLibrary.Game, art: ImageBitmap?, shape: RoundedCornerShape, modifier: Modifier = Modifier) {
    val console = game.console
    Box(
        modifier
            .clip(shape)
            .background(
                Brush.verticalGradient(
                    0f to lerp(console.color, Color(0xFF0A1430), 0.35f),
                    0.62f to lerp(console.color, Color(0xFF050A1A), 0.72f),
                    1f to Color(0xFF050A1A)
                )
            )
    ) {
        if (art != null && art.width > art.height * 1.1f) {
            // A wide box (Super Nintendo's) whole in the upright slot, on a soft field of itself,
            // never cut to "RIO WORLD" (games critic 4)
            // (the same field as the game view's covers, [CoverFace]: a dim blurred copy read as two
            // dark bands here; visual critic 10)
            val field = remember(art) { runCatching { coloursOf(art) }.getOrNull() }
            if (field != null) Image(field, null, contentScale = ContentScale.FillBounds, modifier = Modifier.fillMaxSize())
            Image(art, null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
        } else if (art != null) {
            Image(art, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        } else {
            // (in a card's small slot: the console's mark small at the top, one line, and the
            // glyph of what it is, as the game view's and the library's plain covers draw it;
            // games visual critic 9 read lettered tiles here beside the glyph covers there)
            Box(Modifier.fillMaxWidth().height(3.dp).background(console.color.copy(alpha = 0.9f)))
            BasicText(
                cartridgeTag(console),
                style = TextStyle(
                    fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = 9.sp, letterSpacing = 0.5.sp,
                    color = Color.White.copy(alpha = 0.86f), textAlign = androidx.compose.ui.text.style.TextAlign.Center
                ),
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.align(Alignment.TopCenter).padding(top = 8.dp)
            )
            NeonGlyph(
                consoleGlyph(console),
                lerp(console.color, Color.White, 0.55f).copy(alpha = 0.7f),
                Modifier.align(Alignment.Center).padding(top = 10.dp).size(24.dp),
                plain = true, lines = true
            )
        }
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
internal fun ClassicLibrary(startAt: String? = null, onDone: () -> Unit) {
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
        val told = remember { booleanArrayOf(false) }
        // (the library steps back while a game's options stand over it, as the view of every game does)
        val away by animateFloatAsState(if (held != null) 0f else 1f, tween(if (held != null) 120 else 260), label = "ClassicAway")
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = away }.drawBehind {
            sheetNight(rise.value)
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
                Column(Modifier.offset(x = (-16).dp).width(230.dp).fillMaxHeight().onFocusChanged { inList = it.hasFocus }) {
                    BasicText(
                        "Classic games",
                        style = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = 30.sp, color = Color.White),
                        maxLines = 1,
                        modifier = Modifier.padding(start = 16.dp)
                    )
                    Spacer(Modifier.height(4.dp))
                    BasicText(
                        // (what is shown: one console's count once it is chosen; visual critic 6
                        // read "12 games · 6 consoles" over Mega Drive's one game)
                        if (chosen == null) "${library.games.size} games · ${library.consoles.size} consoles"
                        else (if (shown.size == 1) "1 game" else "${shown.size} games") + " · " + (shown.firstOrNull()?.console?.name ?: chosen),
                        style = TextStyle(fontFamily = OutfitFamily, fontSize = 13.sp, color = Color.White.copy(alpha = 0.66f)),
                        maxLines = 1,
                        modifier = Modifier.padding(start = 16.dp)
                    )
                    Spacer(Modifier.height(18.dp))
                    val rows = remember(library) { listOf<RetroLibrary.Console?>(null) + library.consoles }
                    LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        itemsIndexed(rows, key = { _, c -> c?.short ?: "all" }) { _, c ->
                            val count = if (c == null) library.games.size else library.games.count { it.console.short == c.short }
                            ConsoleRow(
                                title = c?.name ?: "All games",
                                count = count,
                                color = c?.color ?: OsChosen,
                                chosen = chosen == c?.short,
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
                // (10 of the 22 dp inside the grid: the box in focus grows past its cell, and the
                // grid's layer cut its left edge off; games critic round 3)
                Spacer(Modifier.width(12.dp))
                // The boxes
                val first = remember { FocusRequester() }
                var landed by remember { mutableStateOf(false) }
                FocusOnceShown(first) { landed }
                val grid = rememberLazyGridState()
                val landing = remember { FocusRequester() }
                val turned = channel?.turnedTo
                LaunchedEffect(turned?.own) {
                    val i = shown.indexOfFirst { anyGameOf(it).own == turned?.own }
                    if (turned == null || i < 0) return@LaunchedEffect
                    if (grid.layoutInfo.visibleItemsInfo.none { it.index == i }) grid.scrollToItem(i)
                    com.lumera.app.os.OsFocus.whenThere(landing)
                }
                // (another console starts at its first game, not as far down as the last one stood)
                LaunchedEffect(chosen) { grid.scrollToItem(0) }
                // (a wide box, a Super Nintendo's, in a 2:3 cover like the rest, whole over a field
                // of its own colours, as in the game view: spanning two columns broke the grid;
                // games visual critics 4 and 5)
                val wide = emptySet<String>()
                LazyVerticalGrid(
                    // (five across, 16 dp apart, as the game view's covers: round 43 found 3:4 plain
                    // covers here beside the game view's 2:3 ones)
                    columns = GridCells.Fixed(5),
                    state = grid,
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    // (the last column ends on the right keyline; a box in focus grows past it, as tvOS's do)
                    contentPadding = PaddingValues(top = 12.dp, bottom = 58.dp, start = 10.dp, end = 10.dp),
                    // (a row below the fold melts into the night above the foot instead of being
                    // cut straight through: round 44)
                    modifier = Modifier.weight(1f).fillMaxHeight()
                        .graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }
                        .drawWithContent {
                            drawContent()
                            val f = 56.dp.toPx()
                            drawRect(
                                Brush.verticalGradient(0f to Color.Black, 1f to Color.Transparent, startY = size.height - f, endY = size.height),
                                topLeft = Offset(0f, size.height - f),
                                size = androidx.compose.ui.geometry.Size(size.width, f),
                                blendMode = androidx.compose.ui.graphics.BlendMode.DstIn
                            )
                            // and a row scrolled up past the top melts there too, only the part of
                            // it that is cut (the box in focus is always whole, so never faded):
                            // games visual critic 8 read the top row cut straight at y 58
                            val info = grid.layoutInfo
                            val top = info.visibleItemsInfo.firstOrNull()
                            if (top != null && top.offset.y < info.viewportStartOffset) {
                                val left = (top.offset.y + top.size.height - info.viewportStartOffset).toFloat()
                                val t = (left + 8.dp.toPx()).coerceIn(1f, 64.dp.toPx())
                                drawRect(
                                    Brush.verticalGradient(0f to Color.Transparent, 1f to Color.Black, startY = 0f, endY = t),
                                    size = androidx.compose.ui.geometry.Size(size.width, t),
                                    blendMode = androidx.compose.ui.graphics.BlendMode.DstIn
                                )
                            }
                        }
                ) {
                    itemsIndexed(shown, key = { _, g -> g.path }, span = { _, g -> GridItemSpan(if (g.path in wide) minOf(2, maxLineSpan) else 1) }) { i, g ->
                        BoxCard(
                            g,
                            wide = g.path in wide,
                            modifier = when {
                                turned != null && anyGameOf(g).own == turned.own -> Modifier.focusRequester(landing).onGloballyPositioned { channel?.land(turned, it.boundsInWindow()) }
                                i == 0 -> Modifier.focusRequester(first)
                                else -> Modifier
                            },
                            waiting = i == 0 && !landed,
                            onFocus = {
                                if (!landed) { landed = true; Log.i("ClassicGames", "in focus ${g.name}") }
                            },
                            onHold = { held = g },
                            onPlay = { at ->
                                if (channel != null) channel?.again = true else channel = ChannelAsk(anyGameOf(g), shown.map(::anyGameOf), at, cover = true)
                            }
                        )
                    }
                }
            }
        }
    }
}

/** A console in the sheet's list: bare at rest, a white plate in focus; the one shown has its colour's mark. */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun ConsoleRow(title: String, count: Int, color: Color, chosen: Boolean, onFocus: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val lit by animateFloatAsState(if (focused) 1f else 0f, tween(if (focused) 150 else 220), label = "ConsoleRowLit")
    val ink = lerp(Color.White, Color(0xFF0A1222), lit)
    Surface(
        onClick = onFocus,
        modifier = Modifier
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

/**
 * A game's box in the sheet's grid, drawn as the game view draws its covers ([CoverFace]: 2:3, one
 * matte for boxes of another shape, the same plain cover): lifted with a white rim in focus, its
 * name (and console, when every console is shown) on one line under it.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun BoxCard(
    game: RetroLibrary.Game,
    wide: Boolean,
    modifier: Modifier,
    waiting: Boolean,
    onFocus: () -> Unit,
    onHold: () -> Unit,
    onPlay: (androidx.compose.ui.geometry.Rect?) -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val place = remember { arrayOfNulls<androidx.compose.ui.layout.LayoutCoordinates>(1) }
    GameAhead(focused, game.name, game.console.short, game)
    val lit by animateFloatAsState(if (focused || waiting) 1f else 0f, tween(if (focused || waiting) 180 else 240), label = "BoxCardLit")
    val art = rememberArt(game)
    val shape = RoundedCornerShape(10.dp)
    // (a wide box spans two columns and the 16 dp between them, at one column's 2:3 height)
    val gap = with(androidx.compose.ui.platform.LocalDensity.current) { 16.dp.toPx() }
    var cellShape by remember { mutableStateOf(CoverShape) }
    Column(modifier.fillMaxWidth()) {
        Surface(
            onClick = { onPlay(place[0]?.takeIf { it.isAttached }?.boundsInWindow()) },
            onLongClick = onHold,
            modifier = Modifier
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
            CoverFace(
                color = game.console.color,
                art = art,
                tag = cartridgeTag(game.console),
                glyph = consoleGlyph(game.console),
                title = game.name,
                lit = lit,
                modifier = Modifier.fillMaxSize(),
                frame = if (wide) cellShape else CoverShape
            )
        }
        Spacer(Modifier.height(6.dp))
        // The name under the box in focus only, as tvOS names the poster in focus: at rest the box
        // says it (its art, or the plain cover's own words; round 36 read every name twice). One
        // line, the whole width for the name (games visual critic 8 read "Super Bos… SNES": the
        // console there took the room; the list beside it and the box itself say the console)
        val said = if (art == null) 0f else lit
        BasicText(
            game.name,
            style = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = 13.sp, color = Color.White.copy(alpha = said)),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 2.dp)
        )
    }
}
