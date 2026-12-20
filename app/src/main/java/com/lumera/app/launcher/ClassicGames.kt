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
    return produceState(RetroLibrary.cachedArt(game), game.path, came) {
        if (value == null) value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { RetroLibrary.art(context, game) }
    }.value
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
 * A game's box: its art where RetroArch has some, else a box of the game's own drawn in its
 * console's colour, the console's name at the top and the game's at the foot, as a plain cover.
 */
@Composable
private fun BoxFace(game: RetroLibrary.Game, art: ImageBitmap?, shape: RoundedCornerShape, small: Boolean, modifier: Modifier = Modifier) {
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
        if (art != null) {
            Image(art, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        } else if (small) {
            // (in a card's small slot: the console's mark alone, as a cartridge's label: always one
            // line in the middle; round 38 saw "SNES" on one line and "MEGA / DRIVE" on two)
            BasicText(
                cartridgeTag(console),
                style = TextStyle(
                    fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = 11.sp, letterSpacing = 0.5.sp,
                    color = Color.White.copy(alpha = 0.92f), textAlign = androidx.compose.ui.text.style.TextAlign.Center
                ),
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.align(Alignment.Center)
            )
        } else {
            // A thin line of the console's colour across the top, as a box's spine
            Box(Modifier.fillMaxWidth().height(4.dp).background(console.color.copy(alpha = 0.9f)))
            // (the console's mark as Home's small covers say it, one short line in the middle: round
            // 39 found "GB COLOR" and "PLAYSTATION" eyebrows here beside Home's centred "GBC")
            BasicText(
                cartridgeTag(console),
                style = TextStyle(
                    fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = 13.sp, letterSpacing = 1.sp,
                    color = Color.White.copy(alpha = 0.86f), textAlign = androidx.compose.ui.text.style.TextAlign.Center
                ),
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.align(Alignment.TopCenter).padding(top = 18.dp)
            )
            BasicText(
                game.name,
                style = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = 17.sp, color = Color.White, lineHeight = 20.sp),
                maxLines = 4,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.align(Alignment.BottomStart).padding(start = 12.dp, end = 10.dp, bottom = 14.dp)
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
        focusRequester = focus
    ) { _ ->
        Row(Modifier.fillMaxSize().padding(start = 9.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            BoxFace(game, art, RoundedCornerShape(7.dp), small = true, modifier = Modifier.size(width = 50.dp, height = 64.dp))
            Spacer(Modifier.width(11.dp))
            // (the name at the one height every card of the Games tab has it)
            Column(Modifier.weight(1f).align(Alignment.Top).padding(top = CardNameTop)) {
                BasicText(
                    game.name,
                    style = TextStyle(fontFamily = look.font, fontWeight = look.weight, fontSize = 14.sp, color = look.text, lineHeight = 16.sp),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                // The console under a box of art; a plain cover already names it, so there the
                // dump's region instead, or nothing (round 37: "SNES" under an SNES cover)
                val line = if (art != null) game.console.short else RetroLibrary.region(game.label)
                if (line != null) {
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
internal fun ClassicLibrary(onDone: () -> Unit) {
    val context = LocalContext.current
    val library = RetroLibrary.now
    // null = every console
    var chosen by remember { mutableStateOf<String?>(null) }
    val shown = remember(library, chosen) { if (chosen == null) library.games else library.games.filter { it.console.short == chosen } }
    LaunchedEffect(Unit) { Log.i("ClassicGames", "open ${library.games.size} games") }
    DisposableEffect(Unit) { onDispose { Log.i("ClassicGames", "closed") } }
    // The boxes of what is shown, brought into the cache as the console is chosen
    LaunchedEffect(shown) {
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { RetroLibrary.fetchArt(context, shown) }
    }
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
        LaunchedEffect(Unit) { rise.animateTo(1f, tween(if (OsAccess.still) 260 else 480, easing = FastOutSlowInEasing)) }
        val told = remember { booleanArrayOf(false) }
        Box(Modifier.fillMaxSize().drawBehind {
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
                        "${library.games.size} games · ${library.consoles.size} consoles",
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
                    Row(horizontalArrangement = Arrangement.spacedBy(26.dp), modifier = Modifier.padding(start = 16.dp)) {
                        // (in the list OK shows a console's games; in the boxes it plays: round 41)
                        SheetHint("OK", if (inList) "Show" else "Play")
                        SheetHint("Back", "Close")
                    }
                }
                Spacer(Modifier.width(22.dp))
                // The boxes
                val first = remember { FocusRequester() }
                var landed by remember { mutableStateOf(false) }
                FocusOnceShown(first) { landed }
                val grid = rememberLazyGridState()
                LazyVerticalGrid(
                    columns = GridCells.Fixed(4),
                    state = grid,
                    horizontalArrangement = Arrangement.spacedBy(22.dp),
                    verticalArrangement = Arrangement.spacedBy(20.dp),
                    // (the last column ends on the right keyline; a box in focus grows past it, as tvOS's do)
                    contentPadding = PaddingValues(top = 12.dp, bottom = 40.dp, start = 0.dp, end = 0.dp),
                    modifier = Modifier.weight(1f).fillMaxHeight()
                ) {
                    itemsIndexed(shown, key = { _, g -> g.path }) { i, g ->
                        BoxCard(
                            g,
                            showConsole = chosen == null,
                            modifier = if (i == 0) Modifier.focusRequester(first) else Modifier,
                            waiting = i == 0 && !landed,
                            onFocus = {
                                if (!landed) { landed = true; Log.i("ClassicGames", "in focus ${g.name}") }
                            },
                            onPlay = {
                                RetroLibrary.play(context, g)
                                onDone()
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
    return produceState(RetroLibrary.cachedScene(game), game.path, came) {
        if (value == null) value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { RetroLibrary.scene(context, game) }
    }.value
}

/** [game]'s box, small (the Games tab's "Continue playing" card shows the classic game left in it). */
@Composable
internal fun ClassicBox(game: RetroLibrary.Game, modifier: Modifier = Modifier) {
    BoxFace(game, rememberArt(game), RoundedCornerShape(7.dp), small = true, modifier = modifier)
}

/** A game's box in the sheet's grid: lifted with a white rim in focus, its name under it. */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun BoxCard(
    game: RetroLibrary.Game,
    showConsole: Boolean,
    modifier: Modifier,
    waiting: Boolean,
    onFocus: () -> Unit,
    onPlay: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val lit by animateFloatAsState(if (focused || waiting) 1f else 0f, tween(if (focused || waiting) 180 else 240), label = "BoxCardLit")
    val art = rememberArt(game)
    val shape = RoundedCornerShape(12.dp)
    Column(modifier.fillMaxWidth()) {
        Surface(
            onClick = onPlay,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(0.75f)
                .onFocusChanged {
                    focused = it.isFocused
                    if (it.isFocused) onFocus()
                },
            shape = ClickableSurfaceDefaults.shape(shape = shape),
            scale = ClickableSurfaceDefaults.scale(focusedScale = if (OsAccess.still) 1f else 1.07f, pressedScale = 0.97f),
            colors = ClickableSurfaceDefaults.colors(
                containerColor = Color.Transparent, contentColor = Color.White,
                focusedContainerColor = Color.Transparent, focusedContentColor = Color.White,
                pressedContainerColor = Color.Transparent, pressedContentColor = Color.White
            )
        ) {
            BoxFace(
                game, art, shape, small = false,
                modifier = Modifier
                    .fillMaxSize()
                    .drawWithContent {
                        drawContent()
                        // Dimmed a little at rest, full in focus, with a white rim
                        if (lit < 1f) drawRect(Color(0xFF050A1A).copy(alpha = 0.22f * (1f - lit)))
                        if (lit > 0f) drawRoundRect(
                            Color.White.copy(alpha = lit),
                            cornerRadius = CornerRadius(12.dp.toPx()),
                            style = Stroke(2.5.dp.toPx())
                        )
                    }
            )
        }
        Spacer(Modifier.height(8.dp))
        // The name under the box in focus only, as tvOS names the poster in focus: at rest the box
        // says it (its art, or the plain cover's own words; round 36 read every name twice). A
        // plain cover already wears the name and console, so under it nothing is said again
        val said = if (art == null) 0f else lit
        BasicText(
            game.name,
            style = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = 13.sp, color = Color.White.copy(alpha = said)),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 2.dp)
        )
        if (showConsole) BasicText(
            game.console.short,
            style = TextStyle(fontFamily = OutfitFamily, fontSize = 11.sp, color = Color.White.copy(alpha = 0.6f * said)),
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 2.dp)
        )
    }
}
