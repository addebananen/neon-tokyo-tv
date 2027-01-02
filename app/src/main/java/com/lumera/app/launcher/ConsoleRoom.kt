package com.lumera.app.launcher

import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lumera.app.os.OsAccess
import com.lumera.app.os.OsGames
import com.lumera.app.os.RetroLibrary
import com.lumera.app.os.glowOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The place that waits at the end of a console's shelf for its next game. */
private const val ADD = "add"
/** A console's shelves where its games don't all stand on one tall one. */
private val LowShelf = 146.dp

/**
 * Neon Tokyo OS: a console's own room, the right of the classic library. Its games stand on lit glass in
 * the shape their boxes had; the ones played last are the screens they were left at, on a shelf over them;
 * and after the last box there is an empty place in that console's shape, which the next game is sent to.
 * (In one grid of tall cells a console with one game was a box alone on a page; whole-OS round 71.)
 * [console] null: every console's games together.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class, androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
internal fun ConsoleShelves(
    shown: List<RetroLibrary.Game>, console: RetroLibrary.Console?, channel: ChannelAsk?,
    /** The first place on the shelves, which the library opens at. */ first: FocusRequester, landed: Boolean,
    /** The list's own row, where Left goes back to. */ list: () -> FocusRequester,
    onFocus: (RetroLibrary.Game?) -> Unit, onHold: (RetroLibrary.Game) -> Unit, onPlay: (RetroLibrary.Game, Rect?) -> Unit, onAdd: () -> Unit, modifier: Modifier
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    BoxWithConstraints(modifier) {
        // (the boxes' own room reaches out to the left of the keyline, so the first stands on it)
        val across = maxWidth
        val columns = (across / CellUnit).toInt().coerceAtLeast(1)
        val any = remember(shown) { shown.map(::anyGameOf) }
        // What was played here last, as screens: one's own console only, every console's are in the game view
        val played = remember(any, console, across) {
            if (console == null) emptyList()
            else onOneShelf(any.map { it to playedAt(context, it) }.filter { it.second > 0L }.sortedByDescending { it.second }.map { it.first }, across)
        }
        // (those are not boxes under it once more)
        val rest = remember(any, played) { any.filterNot { it in played } }
        val ghost = boxSize(console?.short ?: "", "", ShelfTall)
        // (all on one shelf: a tall one; else low ones, two of which are seen whole)
        val tall = if (played.isEmpty() && any.sumOf { spanFor(standsAs(it).width) } + spanFor(ghost.width) <= columns) ShelfTall else LowShelf
        val key = console?.short
        val grid = androidx.compose.runtime.key(key) { rememberLazyGridState() }
        var at by remember(key) { mutableStateOf<String?>(null) }
        var inside by remember { mutableStateOf(false) }
        val back = remember { FocusRequester() }

        // What the screens leave of their shelf
        val free = columns - played.sumOf { spanFor(screenSize(it).width) }
        val fills = played.isNotEmpty() && free > 0
        // The box turned to in the channel takes the focus behind it
        val landing = remember { FocusRequester() }
        val turned = channel?.turnedTo
        LaunchedEffect(turned?.own) {
            if (turned == null) return@LaunchedEffect
            // (its screen among those, else its box under them, after what the screens' shelf leaves free)
            val i = played.indexOfFirst { it.own == turned.own }.takeIf { it >= 0 }
                ?: rest.indexOfFirst { it.own == turned.own }.takeIf { it >= 0 }?.let { it + played.size + (if (fills) 1 else 0) } ?: return@LaunchedEffect
            if (grid.layoutInfo.visibleItemsInfo.none { it.index == i }) grid.scrollToItem(i)
            com.lumera.app.os.OsFocus.whenThere(landing)
        }

        // The light on the glass: under the box in focus, in its colour
        val pool = remember { Animatable(0f) }
        val lights = remember(any) { HashMap<String, Color>().apply { any.forEach { put(it.key, it.color); put("left:${it.key}", it.color) } } }
        // (the console's very own, as on its sign: through the floor for colour a Game Boy Color's gold room was an NES's red; visual critic 19)
        val own = console?.color ?: OsChosen
        val poolColor = androidx.compose.animation.animateColorAsState((lights[at] ?: own).let { ownLight(it, it) }, tween(260), label = "RoomPool")
        LaunchedEffect(at, key) {
            val k = at ?: return@LaunchedEffect
            snapshotFlow { grid.layoutInfo.visibleItemsInfo.firstOrNull { it.key == k }?.let { it.offset.x + it.size.width / 2f } }.collect { x ->
                x ?: return@collect
                if (pool.value == 0f || OsAccess.still) pool.snapTo(x) else if (x != pool.targetValue) pool.animateTo(x, tween(220, easing = FastOutSlowInEasing))
            }
        }
        // (the boxes stand in the light while the list is chosen from, and step back for the one in focus)
        val shade = animateFloatAsState(if (inside) 0.2f else 0.04f, tween(200), label = "RoomShade")
        // (another console: its shelves come up from a breath lower, there from their first frame)
        val come = remember(key) { Animatable(if (landed) 0.4f else 1f) }
        LaunchedEffect(key) { come.animateTo(1f, tween(if (OsAccess.still) 0 else 220)) }

        val pivot = remember(density) { LeadPivot(with(density) { 6.dp.toPx() }) }
        androidx.compose.runtime.CompositionLocalProvider(androidx.compose.foundation.gestures.LocalBringIntoViewSpec provides pivot) {
            LazyVerticalGrid(
                columns = GridCells.Fixed(columns), state = grid,
                verticalArrangement = Arrangement.spacedBy(ShelfGap), contentPadding = PaddingValues(top = 6.dp, bottom = 16.dp),
                modifier = Modifier.fillMaxSize()
                    .graphicsLayer {
                        alpha = come.value
                        if (!OsAccess.still) translationY = (1f - come.value) * 14.dp.toPx()
                        compositingStrategy = CompositingStrategy.Offscreen
                    }
                    .meltsAtEnds(grid)
                    .drawWithContent {
                        val info = grid.layoutInfo
                        var last = Int.MIN_VALUE
                        var burns = Float.NaN
                        for (i in info.visibleItemsInfo) {
                            val k = i.key as? String ?: continue
                            if (i.offset.y == last) continue
                            last = i.offset.y
                            val y = (i.offset.y - info.viewportStartOffset).toFloat() + (if (k.startsWith("left:")) PlayedRoom + PlayedTall else tall).toPx()
                            val lit = inside && info.visibleItemsInfo.any { it.key == at && it.offset.y == i.offset.y }
                            if (lit) burns = y
                            glassShelf(y, 0f, size.width, if (lit) poolColor.value else lights[k] ?: own, if (lit) pool.value else null, 1f)
                        }
                        drawContent()
                        if (!burns.isNaN()) shelfBurns(burns, 0f, size.width, poolColor.value, pool.value)
                    }
                    .focusProperties {
                        enter = { when { at != null && grid.layoutInfo.visibleItemsInfo.any { it.key == at } -> back; grid.firstVisibleItemIndex == 0 -> first; else -> FocusRequester.Default } }
                        exit = { if (it == FocusDirection.Left) list() else if (it == FocusDirection.Down || it == FocusDirection.Right) FocusRequester.Cancel else FocusRequester.Default }
                    }
                    .onFocusChanged { inside = it.hasFocus; if (!it.hasFocus) onFocus(null) }
                    .focusGroup()
            ) {
                fun spot(k: String, n: Int, lands: Boolean) = Modifier
                    .then(if (n == 0) Modifier.focusRequester(first) else Modifier)
                    .then(if (k == at) Modifier.focusRequester(back) else Modifier)
                    .then(if (lands) Modifier.focusRequester(landing) else Modifier)
                RetroLibrary.artCame
                played.forEachIndexed { n, g ->
                    val k = "left:${g.key}"
                    val lands = turned != null && g.own == turned.own
                    item(key = k, span = { GridItemSpan(spanFor(screenSize(g).width).coerceAtMost(maxLineSpan)) }, contentType = "screen") {
                        PlayedScreen(g, spot(k, n, lands), waiting = n == 0 && !landed, { at = k; g.classic?.let(onFocus) }, { r -> g.classic?.let { onPlay(it, r) } }, { g.classic?.let(onHold) }, placed = if (lands) { r -> channel?.land(turned!!, r) } else null)
                    }
                }
                // (the screens have their own shelf, however few they are)
                if (fills) item(key = "left:", span = { GridItemSpan(free) }, contentType = "room") { Spacer(Modifier.height(1.dp)) }
                rest.forEachIndexed { n, g ->
                    val lands = turned != null && g.own == turned.own
                    item(key = g.key, span = { GridItemSpan(spanFor(standsAs(g, tall).width).coerceAtMost(maxLineSpan)) }, contentType = "box") {
                        BoxOnShelf(
                            g, spot(g.key, played.size + n, lands), waiting = played.isEmpty() && n == 0 && !landed, starred = false,
                            { at = g.key; g.classic?.let(onFocus) }, { r -> g.classic?.let { onPlay(it, r) } }, { g.classic?.let(onHold) },
                            placed = if (lands) { r -> channel?.land(turned!!, r) } else null, tall = tall, shade = { shade.value }
                        )
                    }
                }
                item(key = ADD, span = { GridItemSpan(spanFor(boxSize(console?.short ?: "", "", tall).width).coerceAtMost(maxLineSpan)) }, contentType = ADD) {
                    NextBox(own, boxSize(console?.short ?: "", "", tall), tall, spot(ADD, played.size + rest.size, false), { at = ADD; onFocus(null) }, onAdd)
                }
            }
        }
    }
}

/** Where the next game will stand: its console's box drawn in light on the glass, with a plus. */
@Composable
private fun NextBox(color: Color, size: androidx.compose.ui.unit.DpSize, tall: Dp, modifier: Modifier, onFocus: () -> Unit, onPress: () -> Unit) {
    Standing(modifier, tall + ShelfUnder, size, ShelfUnder, false, onFocus, { onPress() }, null, null, under = { }) { lit ->
        Box(
            Modifier.fillMaxSize().drawBehind {
                val w = lerpF(1.2.dp.toPx(), 3.dp.toPx(), lit())
                val r = CornerRadius(5.dp.toPx())
                drawRoundRect(Brush.verticalGradient(0f to color.copy(alpha = 0.02f + 0.06f * lit()), 1f to color.copy(alpha = 0.1f + 0.16f * lit())), cornerRadius = r)
                drawRoundRect(
                    lerp(lerp(color, Color.White, 0.45f).copy(alpha = 0.5f), Color.White, lit()), Offset(w / 2f, w / 2f), Size(this.size.width - w, this.size.height - w), r,
                    style = Stroke(w, pathEffect = if (lit() > 0.5f) null else PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 5.dp.toPx())))
                )
                val c = Offset(this.size.width / 2f, this.size.height / 2f - 9.dp.toPx())
                val a = 10.dp.toPx()
                val ink = Color.White.copy(alpha = 0.66f + 0.34f * lit())
                drawLine(ink, c.copy(x = c.x - a), c.copy(x = c.x + a), 2.dp.toPx(), StrokeCap.Round)
                drawLine(ink, c.copy(y = c.y - a), c.copy(y = c.y + a), 2.dp.toPx(), StrokeCap.Round)
            },
            contentAlignment = Alignment.Center
        ) {
            BasicText(
                "Add a game", style = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = 13.sp, color = Color.White), maxLines = 1,
                modifier = Modifier.padding(top = 34.dp).graphicsLayer { alpha = 0.66f + 0.34f * lit() }
            )
        }
    }
}

/** A console's [mark] as a neon tube in [at]. */
internal fun DrawScope.neonMark(mark: androidx.compose.ui.graphics.Path, color: Color, at: Rect, a: Float) {
    val k = minOf(at.width, at.height) / 100f
    withTransform({ translate(at.left, at.top); scale(k, k, Offset.Zero) }) {
        fun tube(w: Float, c: Color) = drawPath(mark, c, style = Stroke(w, cap = StrokeCap.Round, join = StrokeJoin.Round))
        tube(20f, color.copy(alpha = 0.14f * a)); tube(12f, color.copy(alpha = 0.3f * a)); tube(5.4f, lerp(color, Color.White, 0.8f).copy(alpha = a))
    }
}

private fun lerpF(a: Float, b: Float, t: Float) = a + (b - a) * t

/** A shelf further down melts into the night over the foot, and one scrolled by at the top; only where there is one. */
private fun Modifier.meltsAtEnds(grid: LazyGridState): Modifier = drawWithContent {
    drawContent()
    if (grid.canScrollForward) {
        val f = 52.dp.toPx()
        drawRect(Brush.verticalGradient(0f to Color.Black, 1f to Color.Transparent, startY = size.height - f, endY = size.height), Offset(0f, size.height - f), Size(size.width, f), blendMode = BlendMode.DstIn)
    }
    if (grid.canScrollBackward) {
        val t = 14.dp.toPx()
        drawRect(Brush.verticalGradient(0f to Color.Transparent, 1f to Color.Black, startY = 0f, endY = t), size = Size(size.width, t), blendMode = BlendMode.DstIn)
    }
}

/**
 * Over the shelves: the console by its mark and its name, how much it is played; with a box in focus
 * ([game]) that game, where it is from and when it was played last.
 */
@Composable
internal fun ConsoleHead(shown: List<RetroLibrary.Game>, console: RetroLibrary.Console?, game: RetroLibrary.Game?, /** Where its mark stands, told once it is laid out. */ onMark: (androidx.compose.ui.layout.LayoutCoordinates) -> Unit, /** How far its mark is there itself. */ markLit: () -> Float, modifier: Modifier) {
    val context = LocalContext.current
    val played = OsGames.played
    val month = produceState(0, shown, played) {
        value = if (OsGames.demo) when (console?.short) { null -> 540; "NES" -> 420; "SNES" -> 95; else -> 0 }
        else withContext(Dispatchers.Default) { OsGames.monthMinutes(context, shown.map { OsGames.classicKey(it.path) }) }
    }.value
    val of = game?.console ?: console
    val color = remember(of) { of?.color ?: OsChosen }
    val mark = (of?.let(::consoleGlyph) ?: Glyph.Gamepad).path
    val title = game?.name ?: console?.name ?: "All games"
    val line = if (game != null) {
        val at = remember(game.path) { playedWords(playedAt(context, anyGameOf(game))) }
        listOfNotNull(game.console.name, at ?: "Not started yet".takeIf { com.lumera.app.os.GameSeal.sealed(game.path) }, "Picks up where you left it".takeIf { at != null && RetroLibrary.ownEngine(game.console.short) == null })
    } else listOfNotNull(
        if (shown.size == 1) "1 game" else "${shown.size} games",
        when { month >= 60 -> "${(month + 30) / 60} h this month"; month >= 10 -> "$month min this month"; else -> null }
    )
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Spacer(Modifier.size(36.dp).onGloballyPositioned(onMark).drawBehind { if (markLit() > 0f) neonMark(mark, color, Rect(Offset.Zero, size), markLit()) })
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            BasicText(title, style = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = 22.sp, lineHeight = 26.sp, color = Color.White), maxLines = 1, overflow = TextOverflow.Ellipsis)
            BasicText(line.joinToString("  \u00B7  "), style = TextStyle(fontFamily = OutfitFamily, fontSize = 13.sp, lineHeight = 17.sp, color = Color.White.copy(alpha = 0.7f)), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
