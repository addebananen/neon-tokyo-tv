package com.lumera.app.launcher

import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Surface
import com.lumera.app.os.OsAccess
import com.lumera.app.os.OsGames
import com.lumera.app.os.PcLibrary
import com.lumera.app.os.RetroLibrary
import com.lumera.app.os.RetroPeople
import com.lumera.app.os.RetroSaveFiles
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Neon Tokyo OS: the game view's shelves. Every game stands on a lit glass shelf in the shape its box
 * had, a Super Nintendo's wide and a Game Boy's square beside a PC game's tall one, never in a frame
 * of another shape with its colours smeared round it. What was played last stands first, as the
 * screens it was left at, each with when and whose on a tag under the shelf.
 */

/** How tall a shelf is, and the room under it for what it mirrors. */
internal val ShelfTall = 196.dp
internal val ShelfUnder = 21.dp
/** Between one shelf and the next, and what a shelf's name keeps free over its boxes. */
internal val ShelfGap = 5.dp
internal val HeadUnder = 7.dp
/** What a box keeps free on each side, for it to come forward in. */
internal val BoxSide = 8.dp
/** The screens of the first shelf, and their tags under it. */
internal val PlayedTall = 136.dp
/** What the one in focus grows into over it: cut flat there without. */
internal val PlayedRoom = 11.dp
internal val PlayedTag = 56.dp

private val Night = Color(0xFF050A1A)

/** The size [g]'s box stands at before its picture has come: its console's own shape, so nothing moves as it does. */
internal fun boxSize(g: AnyGame, on: Dp = ShelfTall): DpSize = boxSize(g.classic, on)

internal fun boxSize(c: RetroLibrary.Game?, on: Dp = ShelfTall): DpSize = boxSize(c?.console?.short, c?.path.orEmpty(), on)

/** The size a box of [console]'s stands at on a shelf [on] tall. */
internal fun boxSize(console: String?, name: String, on: Dp): DpSize {
    val japan = "(Japan" in name || "(J)" in name
    val (shape, tall) = when (console) {
        null -> (2f / 3f) to 0.94f
        "SNES", "N64" -> if (japan) 0.56f to 0.94f else 1.4f to 0.7f
        "Game Boy", "GB Color", "GBA", "PlayStation", "Dreamcast", "PC Engine", "Neo Geo Pocket", "WonderSwan" -> 1f to 0.72f
        "DS" -> 1.12f to 0.7f
        "PSP" -> 0.58f to 0.92f
        "Saturn", "Mega-CD" -> if (japan) 1f to 0.72f else 0.62f to 0.94f
        else -> 0.71f to 0.92f
    }
    val h = on * tall
    return DpSize(h * shape, h)
}

/** The size a box of [aspect] stands at in the room kept for [of]: its own shape, the whole of it. */
private fun standing(aspect: Float, of: DpSize, on: Dp): DpSize {
    if (kotlin.math.abs(aspect / (of.width / of.height) - 1f) <= 0.14f) return of
    val h = minOf(on * 0.94f, of.width / aspect)
    return DpSize(h * aspect, h)
}

/** The size [g]'s own box stands at, as far as its picture is at hand: what its place on a shelf is measured by, so the gaps are even. */
internal fun standsAs(g: AnyGame, on: Dp = ShelfTall): DpSize {
    val kept = boxSize(g, on)
    return g.classic?.let(com.lumera.app.os.RetroLibrary::cachedArt)?.let { standing(it.width / it.height.toFloat(), kept, on) } ?: kept
}

/** The screen [g] plays on: a PC's wide, an old TV's, a handheld's own. */
internal fun screenSize(g: AnyGame): DpSize = DpSize(
    PlayedTall * when (g.classic?.console?.short) {
        null, "PSP" -> 16f / 9f
        "Game Boy", "GB Color", "Game Gear" -> 10f / 9f
        "GBA" -> 3f / 2f
        else -> 4f / 3f
    }, PlayedTall
)

/** As many of the games played [lately] as stand on one shelf [wide] across: never a last one alone under it. */
internal fun onOneShelf(lately: List<AnyGame>, wide: Dp): List<AnyGame> {
    var left = wide
    return lately.takeWhile { g -> left -= screenSize(g).width + BoxSide * 2; left >= 0.dp }
}

/** What stands on a shelf, lit: the key under it, its rim, and how it comes forward. Its foot stays on the glass. */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun Standing(
    modifier: Modifier, tall: Dp, size: DpSize, foot: Dp, waiting: Boolean, onFocus: () -> Unit, onPress: (Rect?) -> Unit, onHold: (() -> Unit)?,
    placed: ((Rect) -> Unit)?, under: DrawScope.(Float) -> Unit, /** Where in the room it has it stands: -1 its start, 1 its end, so a shelf's ends are the page's. */ bias: Float = 0f,
    over: @Composable androidx.compose.foundation.layout.BoxScope.(() -> Float) -> Unit = {}, content: @Composable androidx.compose.foundation.layout.BoxScope.(() -> Float) -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val lit = animateFloatAsState(if (focused || waiting) 1f else 0f, tween(if (focused || waiting) 160 else 240), label = "StandingLit")
    val place = remember { arrayOfNulls<LayoutCoordinates>(1) }
    Surface(
        onClick = { onPress(place[0]?.takeIf { it.isAttached }?.boundsInWindow()) },
        onLongClick = onHold,
        modifier = modifier.fillMaxWidth().height(tall).onFocusChanged { focused = it.isFocused; if (it.isFocused) onFocus() },
        shape = ClickableSurfaceDefaults.shape(shape = RectangleShape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f, pressedScale = 0.98f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.Transparent, contentColor = Color.White, focusedContainerColor = Color.Transparent, focusedContentColor = Color.White,
            pressedContainerColor = Color.Transparent, pressedContentColor = Color.White
        )
    ) {
        Box(Modifier.fillMaxSize().padding(horizontal = BoxSide)) {
            Box(
                Modifier.align(androidx.compose.ui.BiasAlignment(bias, 1f)).padding(bottom = foot).requiredSize(size.width, size.height)
                    .graphicsLayer {
                        val s = if (OsAccess.still) 1f else 1f + 0.05f * lit.value
                        scaleX = s; scaleY = s
                        transformOrigin = TransformOrigin(0.5f, 1f)
                    }
                    .onGloballyPositioned { place[0] = it; placed?.invoke(it.boundsInWindow()) }
                    .drawBehind { under(lit.value) }
            ) { content { lit.value } }
            Box(Modifier.align(androidx.compose.ui.BiasAlignment(bias, 1f)).width(size.width).fillMaxHeight()) { over { lit.value } }
        }
    }
}

/** The rim of a screen: all of it outside the picture, which keeps every line it has. */
private fun DrawScope.rimRound(lit: Float, corner: Dp) {
    if (lit <= 0f) return
    val w = 3.dp.toPx()
    drawRoundRect(Color.White.copy(alpha = lit), Offset(-w / 2f, -w / 2f), Size(size.width + w, size.height + w), CornerRadius(corner.toPx() + w / 2f), style = Stroke(w))
}

/** A white rim round what is in focus, on its own edge, with a dark line inside it for a white box. */
private fun DrawScope.rim(lit: Float, corner: Dp) {
    if (lit <= 0f) return
    val w = 3.dp.toPx()
    drawRoundRect(Color.White.copy(alpha = lit), Offset(w / 2f, w / 2f), Size(size.width - w, size.height - w), CornerRadius((corner.toPx() - w / 2f).coerceAtLeast(1f)), style = Stroke(w))
    val i = w + 0.6.dp.toPx()
    drawRoundRect(Night.copy(alpha = 0.5f * lit), Offset(i, i), Size(size.width - i * 2f, size.height - i * 2f), CornerRadius((corner.toPx() - i).coerceAtLeast(1f)), style = Stroke(1.2.dp.toPx()))
}

/**
 * Where it touches the glass, and what the glass gives back of its foot ([foot], [footOf]): soft, and gone within
 * the glass's depth. (Drawn in slices it lay there as hard stripes, a bright box's as a bar of its own; whole-OS 71.)
 */
internal fun DrawScope.onGlass(foot: ImageBitmap?, color: Color, lit: Float) {
    val d = ShelfUnder.toPx()
    // (under the glass's bright edge, never over it)
    val edge = 1.4.dp.toPx()
    if (foot != null) drawImage(
        foot, IntOffset.Zero, IntSize(foot.width, foot.height), IntOffset(0, (size.height + edge).toInt()), IntSize(size.width.toInt(), (d - edge).toInt().coerceAtLeast(1)),
        alpha = 0.26f + 0.16f * lit, filterQuality = androidx.compose.ui.graphics.FilterQuality.Medium
    )
    else drawRect(Brush.verticalGradient(0f to color.copy(alpha = 0.16f + 0.12f * lit), 0.5f to color.copy(alpha = 0.05f + 0.04f * lit), 1f to color.copy(alpha = 0f), startY = size.height + edge, endY = size.height + d), Offset(0f, size.height + edge), Size(size.width, d - edge))
    // (its own weight: a breath of shade right under it)
    drawRect(Brush.verticalGradient(0f to Night.copy(alpha = 0.3f), 1f to Night.copy(alpha = 0f), startY = size.height + edge, endY = size.height + edge + 4.dp.toPx()), Offset(0f, size.height + edge), Size(size.width, 4.dp.toPx()))
}

/** What the glass gives back of [art]'s foot, made once behind. */
@Composable
internal fun rememberFoot(art: ImageBitmap?): ImageBitmap? = androidx.compose.runtime.key(art) {
    produceState<ImageBitmap?>(null, art) { if (art != null) value = withContext(Dispatchers.Default) { runCatching { footOf(art) }.getOrNull() } }.value
}

/**
 * [art]'s lowest part upside down, its colours run together as in glass, each step down fainter and its darks let
 * through (they lay on the shelf as a slab): a picture of a few pixels, drawn up softly.
 */
private fun footOf(art: ImageBitmap): ImageBitmap {
    val b = art.asAndroidBitmap()
    val part = (b.height * 0.12f).toInt().coerceIn(1, b.height)
    val strip = android.graphics.Bitmap.createBitmap(b, 0, b.height - part, b.width, part)
    val soft = if (strip.config == android.graphics.Bitmap.Config.HARDWARE) strip.copy(android.graphics.Bitmap.Config.ARGB_8888, false) else strip
    val w = 80
    val h = 16
    var px = IntArray(w * h).also { android.graphics.Bitmap.createScaledBitmap(soft, w, h, true).getPixels(it, 0, w, 0, 0, w, h) }
    px = IntArray(w * h) { i -> px[(h - 1 - i / w) * w + i % w] }
    // (run together more the further from the edge it stands on)
    repeat(2) {
        val was = px
        px = IntArray(w * h) { i ->
            val x = i % w
            val y = i / w
            val reach = 1 + y / 5
            var r = 0; var g = 0; var c = 0; var n = 0
            for (yy in maxOf(0, y - 1)..minOf(h - 1, y + 1)) for (xx in maxOf(0, x - reach)..minOf(w - 1, x + reach)) { val p = was[yy * w + xx]; r += p shr 16 and 255; g += p shr 8 and 255; c += p and 255; n++ }
            android.graphics.Color.rgb(r / n, g / n, c / n)
        }
    }
    for (i in px.indices) {
        val p = px[i]
        val light = ((p shr 16 and 255) * 0.42f + (p shr 8 and 255) * 0.66f + (p and 255) * 0.3f - 10f).coerceIn(0f, 255f)
        val left = 1f - (i / w + 0.5f) / h
        px[i] = ((light * left * kotlin.math.sqrt(left)).toInt() shl 24) or (p and 0xFFFFFF)
    }
    return android.graphics.Bitmap.createBitmap(px, w, h, android.graphics.Bitmap.Config.ARGB_8888).asImageBitmap()
}

/** A game's box on its shelf: in its own shape, whole, standing on the glass. */
@Composable
internal fun BoxOnShelf(
    g: AnyGame, modifier: Modifier, waiting: Boolean, starred: Boolean, onFocus: () -> Unit, onPlay: (Rect?) -> Unit, onHold: () -> Unit, placed: ((Rect) -> Unit)? = null, bias: Float = 0f,
    /** How tall the shelf it stands on is. */ tall: Dp = ShelfTall, /** How much night lies over it while it isn't the one in focus. */ shade: () -> Float = { 0.2f }
) {
    val art = rememberCover(g)
    val foot = rememberFoot(art)
    val kept = boxSize(g, tall)
    val size = remember(art, kept) { art?.let { standing(it.width / it.height.toFloat(), kept, tall) } ?: kept }
    val corner = 5.dp
    val isNew = com.lumera.app.os.GameSeal.sealed(g.classic?.path)
    val wayIn = g.pc?.isFrontEnd == true
    val color = if (wayIn) Color(0xFF8E7CFF) else g.color
    Standing(
        modifier, tall + ShelfUnder, size, ShelfUnder, waiting, onFocus, onPlay, onHold, placed,
        under = { lit -> onGlass(foot, color, lit) }, bias = bias
    ) { lit ->
        val shape = RoundedCornerShape(corner)
        Box(Modifier.fillMaxSize().clip(shape).drawWithContent {
            drawContent()
            // (light from above along its upper edges, as on a printed box under a lamp)
            val w = 1.dp.toPx()
            drawRoundRect(Brush.verticalGradient(0f to Color.White.copy(alpha = 0.3f), 0.3f to Color.White.copy(alpha = 0.06f), 1f to Color.Transparent), Offset(w / 2f, w / 2f), Size(this.size.width - w, this.size.height - w), CornerRadius(corner.toPx()), style = Stroke(w))
            // (just come, never started: in its film still)
            if (isNew) shrinkWrap(this.size.width, this.size.height, 0f)
            if (lit() < 1f) drawRect(Night.copy(alpha = shade() * (1f - lit())))
            rim(lit(), corner)
        }) {
            if (art != null) Image(art, g.title, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            else PlainBox(color, g.title, g.classic?.console?.let { if (size.width < 120.dp) it.short else it.name } ?: if (g.pc != null) "PC" else "Game", if (wayIn) (if (g.title.contains("desktop", ignoreCase = true)) Glyph.Pc else Glyph.TvScreen) else null, Modifier.fillMaxSize(), low = size.height < 115.dp)
        }
        // (a small star on a disc of night, so it reads over any box)
        if (starred) Box(Modifier.align(Alignment.TopEnd).padding(7.dp).size(24.dp).background(Night.copy(alpha = 0.78f), CircleShape), contentAlignment = Alignment.Center) {
            NeonGlyph(Glyph.Star, Color(0xFFFFD36B), Modifier.size(14.dp), plain = true)
        }
    }
}

/** [games]' boxes side by side on a glass shelf of their own, to be seen and not chosen: as many as have room, then how many more there are. */
@Composable
internal fun QuietShelf(games: List<AnyGame>, tall: Dp, light: Color, modifier: Modifier, /** More that have no box here. */ others: Int = 0) {
    androidx.compose.foundation.layout.BoxWithConstraints(modifier.height(tall + ShelfUnder).drawBehind { glassShelf(tall.toPx(), 0f, size.width, light, null, 1f) }) {
        val arts = games.take(12).map { it to rememberCover(it) }
        var room = maxWidth - 52.dp
        val some = arts.map { (g, art) -> val kept = boxSize(g, tall); Triple(g, art, art?.let { standing(it.width / it.height.toFloat(), kept, tall) } ?: kept) }
            .takeWhile { room -= it.third.width + 12.dp; room >= (-12).dp }
        Row(Modifier.height(tall), horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Bottom) {
            for ((g, art, size) in some) androidx.compose.runtime.key(g.key) {
                val foot = rememberFoot(art)
                Box(Modifier.size(size.width, size.height).drawBehind { onGlass(foot, g.color, 0.3f) }.clip(RoundedCornerShape(4.dp))) {
                    if (art != null) Image(art, g.title, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                    else PlainBox(g.color, "", "", null, Modifier.fillMaxSize(), of = g.title)
                }
            }
            val more = games.size + others - some.size
            if (more > 0 && some.isNotEmpty()) BasicText("+$more", style = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = 15.sp, color = Color.White.copy(alpha = 0.66f)), modifier = Modifier.padding(start = 2.dp, bottom = 8.dp))
        }
    }
}

/**
 * A page's own light, for one that opens over a dark room (a game's channel), where there is nothing of Home's
 * to shine through: [color] from over its left, and a violet breath from under its right. [a] is its rise.
 */
internal fun DrawScope.pageLight(a: Float, color: Color = Color(0xFF2F6BFF), /** Where it comes from. */ from: Offset = Offset(size.width * 0.3f, -size.height * 0.08f)) {
    drawRect(Brush.radialGradient(0f to color.copy(alpha = 0.4f * a), 0.42f to color.copy(alpha = 0.17f * a), 1f to color.copy(alpha = 0f), center = from, radius = size.width * 0.66f))
    drawRect(Brush.radialGradient(0f to Color(0xFF7B5CFF).copy(alpha = 0.2f * a), 1f to Color(0xFF7B5CFF).copy(alpha = 0f), center = Offset(size.width * 0.96f, size.height * 1.02f), radius = size.width * 0.44f))
}

/**
 * A game played lately: the very screen it was left at, standing on the shelf in that screen's own
 * shape, and on a tag under the shelf its name, when it was played and, where several play here, whose.
 */
@Composable
internal fun PlayedScreen(
    g: AnyGame, modifier: Modifier, waiting: Boolean, onFocus: () -> Unit, onPlay: (Rect?) -> Unit, onHold: () -> Unit, placed: ((Rect) -> Unit)? = null, bias: Float = 0f,
    /** The newest clip kept of it: rested on, the screen plays it where it stands. */ clip: com.lumera.app.overlay.GameCapture.Capture? = null
) {
    val context = LocalContext.current
    val (pic, towards) = rememberPlayedPicture(g)
    val foot = rememberFoot(pic)
    // (rested on, where it was left comes alive; gone on from, it stands still again, and its player is let go)
    var here by remember { mutableStateOf(false) }
    var plays by remember { mutableStateOf(false) }
    LaunchedEffect(here, clip?.uri) { plays = false; if (here && clip != null && !OsAccess.still) { kotlinx.coroutines.delay(1_200); plays = true } }
    val size = screenSize(g)
    val corner = 8.dp
    val who = remember(g.key, RetroPeople.now) { whoLeft(context, g) }
    val at = remember(g.key) { playedWords(playedAt(context, g))?.removePrefix("Played ") }
    Standing(
        modifier.onFocusChanged { here = it.isFocused }, PlayedRoom + PlayedTall + PlayedTag, size, PlayedTag, waiting, onFocus, onPlay, onHold, placed,
        under = { lit -> onGlass(foot, g.color, lit) }, bias = bias,
        over = { lit ->
            Row(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(PlayedTag - ShelfUnder), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    BasicText(g.title, style = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = 14.sp, lineHeight = 17.sp, color = Color.White), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.graphicsLayer { alpha = 0.84f + 0.16f * lit() })
                    val line = listOfNotNull(who?.name, at).joinToString(" \u00B7 ").replaceFirstChar { it.uppercase() }
                    BasicText(line.ifEmpty { g.classic?.console?.name ?: g.pc?.pcName ?: "On the box" }, style = TextStyle(fontFamily = OutfitFamily, fontSize = 12.sp, lineHeight = 15.sp, color = Color.White.copy(alpha = 0.62f)), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    ) { lit ->
        Box(Modifier.fillMaxSize().drawWithContent { drawContent(); rimRound(lit(), corner) })
        Box(Modifier.fillMaxSize().clip(RoundedCornerShape(corner)).background(lerp(g.color, Night, 0.82f)).drawWithContent {
            drawContent()
            if (lit() < 1f) drawRect(Night.copy(alpha = 0.2f * (1f - lit())))
            drawRoundRect(Color.White.copy(alpha = 0.14f * (1f - lit())), Offset.Zero, this.size, CornerRadius(corner.toPx()), style = Stroke(1.dp.toPx()))
        }) {
            // (an old console's picture whole, in the shape its TV gave it: cropped to that shape it lost its lines;
            // a PC's wide one by the part of it there is most to see in)
            val whole = pic != null && g.classic != null && pic.width / pic.height.toFloat() in 1.05f..1.45f && size.width / size.height in 1.3f..1.4f
            if (pic != null) Image(pic, null, contentScale = if (whole) ContentScale.FillBounds else ContentScale.Crop, alignment = androidx.compose.ui.BiasAlignment(towards, 0f), filterQuality = pixelsOf(pic), modifier = Modifier.fillMaxSize())
            else {
                // (no screen and no wide picture: its box, whole, in its own colour's light)
                val box = rememberCover(g)
                if (box == null) PlainBox(g.color, "", "", null, Modifier.fillMaxSize(), of = g.title)
                else {
                    Box(Modifier.fillMaxSize().drawBehind { drawRect(Brush.radialGradient(0f to lerp(g.color, Night, 0.3f), 1f to lerp(g.color, Night, 0.86f), center = Offset(this.size.width / 2f, this.size.height * 0.45f), radius = this.size.width * 0.62f)) })
                    Image(box, null, contentScale = ContentScale.Fit, modifier = Modifier.align(Alignment.Center).padding(vertical = 9.dp).fillMaxHeight().clip(RoundedCornerShape(4.dp)))
                }
            }
            androidx.compose.animation.AnimatedVisibility(plays && clip != null, enter = androidx.compose.animation.fadeIn(tween(500)), exit = androidx.compose.animation.fadeOut(tween(160))) {
                clip?.let { ReelClip(it, Modifier.fillMaxSize()) }
            }
            // (whose it is, on the screen's own corner, as at the channel's seats)
            if (who != null) SeatFace(who, Modifier.align(Alignment.BottomEnd).padding(6.dp))
        }
    }
}

/** When [g] was played last from here (ms), 0 where nobody knows. */
internal fun playedAt(context: android.content.Context, g: AnyGame): Long = when {
    g.pc != null -> PcLibrary.playedAt(context, g.pc)
    g.classic != null -> RetroLibrary.playedAt(context, g.classic.path).takeIf { it > 0L } ?: if (RetroLibrary.lastGame(context)?.path == g.classic.path) RetroLibrary.lastAt(context) else 0L
    g.app != null -> OsGames.playedAt(context, g.app.packageName)
    else -> 0L
}

/** Whose [g] was left by, where more than one plays here and it is known. */
private fun whoLeft(context: android.content.Context, g: AnyGame): Seat? {
    val game = g.classic ?: return null
    if (!OsGames.demo && HomeProfiles.get(context).profiles.value.size < 2) return null
    val n = RetroPeople.owner(context, game) ?: return null
    val slot = RetroSaveFiles.by(n)
    val profile = RetroPeople.profileOf(context, slot)
    return Seat(slot, profile?.name ?: RetroPeople.nameOf(context, slot) ?: return null, 0L, profile)
}

/** The screens of games played lately, as they were read: scrolled back to, they stand there at once. */
private val screens = object : android.util.LruCache<String, Pair<Int, ImageBitmap>>(16 * 1024) {
    override fun sizeOf(key: String, value: Pair<Int, ImageBitmap>) = value.second.width * value.second.height / 256 + 1
}.let(com.lumera.app.os.OsMemory::keep)

/** What [g] showed last (an old game's own screen as it was left, the last one kept from a PC's or an app's, else its wide picture), and where across it there is most to see (-1 to 1). */
@Composable
private fun rememberPlayedPicture(g: AnyGame): Pair<ImageBitmap?, Float> {
    if (g.classic != null) return rememberGameScene(g.classic) to 0f
    val context = LocalContext.current
    val again = LastKept.changed
    val last = produceState<Pair<Boolean, ImageBitmap?>>(screens.get(g.title)?.takeIf { it.first == again }?.let { true to it.second } ?: (false to null), g.key, again) {
        if (value.first && screens.get(g.title)?.first == again) return@produceState
        value = withContext(Dispatchers.IO) {
            true to LastKept.file(context, g.title)?.let { f ->
                runCatching { android.graphics.BitmapFactory.decodeFile(f.path, android.graphics.BitmapFactory.Options().apply { inSampleSize = 2 })?.asImageBitmap() }.getOrNull()
            }?.also { screens.put(g.title, again to it) }
        }
    }.value
    val wide = if (last.first && last.second == null && g.pc != null) rememberSteamFace(g.title)?.hero else null
    val towards = produceState(busiest.get(g.title) ?: 0f, wide) {
        if (wide != null && busiest.get(g.title) == null) value = withContext(Dispatchers.Default) { busiestPart(wide) }.also { busiest.put(g.title, it) }
    }.value
    return when {
        last.second != null -> last.second to 0f
        // (not its wide picture for a moment, and then the screen kept from it)
        !last.first -> null to 0f
        g.pc != null -> wide to towards
        else -> rememberCover(g) to 0f
    }
}

private val busiest = android.util.LruCache<String, Float>(200)

/** Where a 16:9 part of a wide picture has most in it, as an alignment: cut about its middle, Cyberpunk's was a yellow wall. */
private fun busiestPart(pic: ImageBitmap): Float = runCatching {
    val b = pic.asAndroidBitmap()
    val soft = if (b.config == android.graphics.Bitmap.Config.HARDWARE) b.copy(android.graphics.Bitmap.Config.ARGB_8888, false) else b
    val w = 96
    val h = 32
    val px = IntArray(w * h).also { android.graphics.Bitmap.createScaledBitmap(soft, w, h, true).getPixels(it, 0, w, 0, 0, w, h) }
    fun lum(c: Int) = (c shr 16 and 255) * 0.3f + (c shr 8 and 255) * 0.59f + (c and 255) * 0.11f
    val busy = FloatArray(w) { x -> var s = 0f; for (y in 0 until h - 1) { val at = y * w + x; s += kotlin.math.abs(lum(px[at]) - lum(px[at + w])); if (x + 1 < w) s += kotlin.math.abs(lum(px[at]) - lum(px[at + 1])) }; s }
    val part = (w * (16f / 9f) / (pic.width / pic.height.toFloat())).toInt()
    if (part >= w - 2) return@runCatching 0f
    val best = (0..w - part).maxByOrNull { from -> var s = 0f; for (x in from until from + part) s += busy[x]; s } ?: return@runCatching 0f
    best / (w - part).toFloat() * 2f - 1f
}.getOrDefault(0f)

// ---------------------------------------------------------------------------------------------
// A box for a game that has none

/**
 * A game nobody has a box of wears one of the OS's own: a low sun over the sea in its console's
 * colour, never two alike, its name on the water. (A controller's outline on a brown field read as a
 * picture that hadn't come.) With a [glyph] it is a way in, not a game.
 */
@Composable
internal fun PlainBox(color: Color, title: String, console: String, glyph: Glyph?, modifier: Modifier, /** Whose sun it is, where its name isn't written on it. */ of: String = title, /** A low box: its name smaller, so two lines stay on the water. */ low: Boolean = false) {
    val seed = remember(of) { seaOf(of) }
    val c = remember(color) { shadeOf(color) }
    Box(modifier.drawBehind { ownSea(c, seed, sun = glyph == null, head = if (console.isEmpty()) 0f else 24.dp.toPx()) }) {
        if (console.isNotEmpty()) BasicText(
            console.uppercase(), style = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = 9.sp, letterSpacing = 1.1.sp, color = Color.White.copy(alpha = 0.8f)),
            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 10.dp, end = 8.dp, top = 10.dp)
        )
        if (glyph != null) NeonGlyph(glyph, Color.White.copy(alpha = 0.86f), Modifier.align(Alignment.Center).padding(bottom = 26.dp).size(50.dp), plain = true, lines = true)
        val longest = remember(title) { title.split(' ', '-').maxOf { it.length } }
        if (title.isNotEmpty()) BasicText(
            remember(title) { keepLastWord(title) },
            // (a long word a size down: "Midnight E / xpressway")
            style = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.SemiBold, fontSize = when { longest >= 12 -> 11.5f.sp; low || longest >= 10 -> 13.sp; else -> 15.sp }, lineHeight = if (low) 15.sp else 17.sp, color = Color.White, lineBreak = androidx.compose.ui.text.style.LineBreak.Heading),
            maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.align(Alignment.BottomStart).padding(start = 10.dp, end = 8.dp, bottom = 10.dp)
        )
    }
}

/** The same sun for the same game wherever it stands. */
internal fun seaOf(title: String): Int = title.fold(7) { h, c -> h * 31 + c.code } and 0x7fffffff

/** [PlainBox]'s picture: the sky going from night to [c], the sun cut by its bands, and its light lying on the sea. */
internal fun DrawScope.ownSea(c: Color, seed: Int, sun: Boolean = true, /** What is written over the sky, px: the sun stands clear of it. */ head: Float = 0f) {
    val w = size.width
    val h = size.height
    val horizon = h * 0.6f
    val warm = lerp(c, Color(0xFFFF6FA8), 0.34f)
    drawRect(Brush.verticalGradient(0f to lerp(c, Night, 0.78f), 0.6f to lerp(c, Night, 0.34f), 1f to lerp(warm, Night, 0.1f), startY = 0f, endY = horizon), size = Size(w, horizon + 1f))
    drawRect(Brush.verticalGradient(0f to lerp(c, Night, 0.56f), 0.3f to lerp(c, Night, 0.76f), 1f to lerp(c, Night, 0.9f), startY = horizon, endY = h), Offset(0f, horizon), Size(w, h - horizon))
    if (!sun) return
    val r = minOf(w, h) * (0.25f + 0.05f * (seed % 5) / 4f)
    val at = Offset(w * (0.36f + 0.28f * (seed / 7 % 9) / 8f), (horizon - r * (0.34f + 0.5f * (seed / 63 % 6) / 5f)).coerceAtLeast((head + r).coerceAtMost(horizon)))
    drawCircle(Brush.radialGradient(0f to warm.copy(alpha = 0.6f), 1f to warm.copy(alpha = 0f), center = at, radius = r * 2.3f), r * 2.3f, at)
    clipPath(Path().apply { addRect(Rect(0f, 0f, w, horizon)) }) {
        clipPath(Path().apply {
            // (whole above, its bands wider the lower they lie)
            var y = at.y - r
            var n = 0
            addRect(Rect(at.x - r, y, at.x + r, at.y))
            y = at.y
            while (y < at.y + r) {
                val gap = r * (0.035f + 0.022f * n)
                addRect(Rect(at.x - r, y + gap, at.x + r, y + r * 0.2f))
                y += r * 0.2f; n++
            }
        }) { drawCircle(Brush.verticalGradient(0f to Color(0xFFFFF1D2), 0.5f to lerp(warm, Color.White, 0.5f), 1f to warm, startY = at.y - r, endY = at.y + r), r, at) }
    }
    // (its light on the water, in strokes that part as they come nearer)
    for (i in 0..5) {
        val y = horizon + (h - horizon) * (0.05f + 0.022f * i * i)
        val half = r * (0.92f - 0.13f * i) * (if ((seed shr i) and 1 == 0) 1f else 0.7f)
        val x = at.x + r * 0.1f * (((seed shr (i + 3)) and 3) - 1.5f)
        drawRoundRect(lerp(warm, Color.White, 0.4f).copy(alpha = 0.66f - 0.1f * i), Offset(x - half, y), Size(half * 2f, h * 0.008f + 1f), CornerRadius(h * 0.01f))
    }
    drawRect(Color.White.copy(alpha = 0.24f), Offset(0f, horizon), Size(w, (h * 0.003f).coerceAtLeast(1f)))
}

// ---------------------------------------------------------------------------------------------
// The film a new game stands in

/**
 * The shrink-wrap over a box's front, [w] by [h] at the origin: one broad light across it that goes as the box
 * turns ([sheen], 0 to 1), its folds at the corners and the strip it is opened by. [off] of the way off (0 whole):
 * the strip runs along under the lid, then the film parts there, its lid up and away and the rest down at the
 * box's foot, where it crumples and is gone.
 */
internal fun DrawScope.shrinkWrap(w: Float, h: Float, off: Float, sheen: Float = 0.3f) {
    val cut = h * StripAt
    val along = androidx.compose.animation.core.FastOutSlowInEasing.transform((off / 0.42f).coerceIn(0f, 1f))
    val fall = ((off - 0.4f) / 0.6f).coerceIn(0f, 1f).let { it * it }
    fun film(top: Float, foot: Float) {
        val a = 1f - fall
        drawRect(Color.White.copy(alpha = 0.06f * a), Offset(0f, top), Size(w, foot - top))
        clipPath(Path().apply { addRect(Rect(0f, top, w, foot)) }) {
            val x = w * (-0.2f + 1.1f * sheen)
            val lean = h * 0.34f
            drawPath(
                Path().apply { moveTo(x, 0f); lineTo(x + w * 0.3f, 0f); lineTo(x + w * 0.3f - lean, h); lineTo(x - lean, h); close() },
                Brush.linearGradient(0f to Color.Transparent, 0.34f to Color.White.copy(alpha = 0.3f * a), 0.5f to Color.White.copy(alpha = 0.2f * a), 1f to Color.Transparent, start = Offset(x - lean / 2f, h / 2f), end = Offset(x + w * 0.3f - lean / 2f, h / 2f + w * 0.1f))
            )
            for (f in Folds) drawPath(Path().apply { moveTo(w * f[0], h * f[1]); lineTo(w * f[2], h * f[3]); lineTo(w * f[4], h * f[5]); close() }, Color.White.copy(alpha = 0.18f * a))
        }
        // (its edge, drawn tight round the box)
        drawRect(Color.White.copy(alpha = 0.2f * a), Offset(0.5f, top + 0.5f), Size(w - 1f, foot - top - 1f), style = Stroke(1f))
    }
    if (fall <= 0f) film(0f, h) else {
        drawContext.canvas.save()
        drawContext.transform.translate(w * 0.06f * fall, -h * 0.22f * fall)
        film(0f, cut)
        drawContext.canvas.restore()
        // (never through the floor it stands on)
        clipPath(Path().apply { addRect(Rect(-w, -h, w * 2f, h)) }) {
            drawContext.canvas.save()
            drawContext.transform.translate(-w * 0.04f * fall, h * 0.35f * fall)
            drawContext.transform.rotate(-12f * fall, Offset(0f, h))
            drawContext.transform.scale(1f, 1f - 0.3f * fall, Offset(0f, h))
            film(cut, h)
            drawContext.canvas.restore()
        }
    }
    // (the strip: gold as they were, its tab at the far end, gone as far as it has been pulled, a glint where it is now)
    if (along < 1f) {
        val x = w * along
        val thick = h * StripTall
        val gold = Brush.verticalGradient(0f to Color(0xFFFFEFC2), 0.5f to Color(0xFFE9BC5C), 1f to Color(0xFFC98F2E), startY = cut - thick / 2f, endY = cut + thick / 2f)
        drawRect(gold, Offset(x, cut - thick / 2f), Size(w - x, thick), alpha = 0.94f)
        if (along == 0f) drawRoundRect(gold, Offset(w - thick * 2.6f, cut - thick / 2f), Size(thick * 1.8f, thick * 2.1f), CornerRadius(thick * 0.5f), alpha = 0.94f)
        if (along > 0f) drawCircle(Brush.radialGradient(0f to Color.White, 0.3f to Color(0x99FFE9B0), 1f to Color(0x00FFE9B0), center = Offset(x, cut), radius = w * 0.16f), w * 0.16f, Offset(x, cut))
    }
}

/** The same film on the box's spine, [d] wide: the strip goes round the whole box, or it held nothing. */
internal fun DrawScope.shrinkWrapSide(d: Float, h: Float, off: Float) {
    val a = (1f - off / 0.5f).coerceIn(0f, 1f)
    if (a <= 0f) return
    drawRect(Color.White.copy(alpha = 0.09f * a), Offset.Zero, Size(d, h))
    val thick = h * StripTall
    if (off < 0.04f) drawRect(Brush.verticalGradient(0f to Color(0xFFE9CF94), 1f to Color(0xFF9A6C22), startY = h * StripAt - thick / 2f, endY = h * StripAt + thick / 2f), Offset(0f, h * StripAt - thick / 2f), Size(d, thick))
}

private const val StripAt = 0.07f
private const val StripTall = 0.022f

/** Where the film folds: thin slips of light from the corners in. */
private val Folds = listOf(
    floatArrayOf(0f, 0f, 0.16f, 0.012f, 0f, 0.035f), floatArrayOf(1f, 0f, 0.87f, 0.03f, 1f, 0.05f), floatArrayOf(1f, 1f, 0.8f, 0.985f, 1f, 0.955f),
    floatArrayOf(0f, 1f, 0.13f, 0.97f, 0f, 0.94f), floatArrayOf(0.44f, 1f, 0.5f, 0.955f, 0.52f, 1f)
)

// ---------------------------------------------------------------------------------------------
// The glass itself

/**
 * A shelf's edge at [y], across from [left] to [right], lit in [color]; where the box in focus stands
 * ([light], null on every other shelf) it burns, and throws its light down through the glass.
 */
internal fun DrawScope.glassShelf(y: Float, left: Float, right: Float, color: Color, light: Float?, k: Float) {
    val w = right - left
    val thin = 1.4.dp.toPx()
    // (its body a pool as well, gone before its ends: as a band it was cut off square at the page's edge; visual critic 19)
    clipRect(left, y, right, y + ShelfUnder.toPx()) {
        drawContext.transform.translate(left + w / 2f, y)
        drawContext.transform.scale(1f, ShelfUnder.toPx() / (w / 2f), Offset.Zero)
        drawCircle(Brush.radialGradient(0f to Color.White.copy(alpha = 0.06f), 0.7f to Color.White.copy(alpha = 0.035f), 1f to Color.White.copy(alpha = 0f), center = Offset.Zero, radius = w / 2f), w / 2f, Offset.Zero)
    }
    drawRect(
        Brush.horizontalGradient(0f to lerp(color, Color.White, 0.3f).copy(alpha = 0.46f), 0.6f to lerp(color, Color.White, 0.4f).copy(alpha = 0.2f), 1f to Color.White.copy(alpha = 0f), startX = left, endX = right),
        Offset(left, y), Size(w, thin)
    )
    if (light == null || k <= 0f) return
    val reach = 190.dp.toPx()
    drawContext.canvas.save()
    drawContext.transform.translate(light, y)
    drawContext.transform.scale(1f, 0.16f, Offset.Zero)
    drawCircle(Brush.radialGradient(0f to color.copy(alpha = 0.5f * k), 0.5f to color.copy(alpha = 0.16f * k), 1f to color.copy(alpha = 0f), center = Offset.Zero, radius = reach), reach, Offset.Zero)
    drawContext.canvas.restore()
}

/** The glass's edge burning under the box in focus: drawn last, over every box's foot, so it is one line and not dashes. */
internal fun DrawScope.shelfBurns(y: Float, left: Float, right: Float, color: Color, light: Float) {
    val thin = 1.4.dp.toPx()
    val reach = 190.dp.toPx()
    val from = (light - reach).coerceAtLeast(left)
    drawRect(
        Brush.horizontalGradient(0f to Color.Transparent, 0.5f to lerp(color, Color.White, 0.66f).copy(alpha = 0.95f), 1f to Color.Transparent, startX = light - reach, endX = light + reach),
        Offset(from, y - thin * 0.2f), Size(((light + reach).coerceAtMost(right) - from).coerceAtLeast(0f), thin * 1.5f)
    )
}
