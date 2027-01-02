package com.lumera.app.launcher

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Surface
import com.lumera.app.os.GameEvenings
import com.lumera.app.os.OsAccess
import com.lumera.app.os.OsGames
import com.lumera.app.overlay.GameCapture
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/*
 * What makes a game's channel a room of the household's own ([GameChannel]): the place each of the
 * others has in it, and the pictures of the last time it was played.
 */

/** Somebody else's place in a game, as its channel offers it. */
internal class Seat(val slot: Int, val name: String, val at: Long, val profile: HomeProfile?)

/**
 * One of the others' own screen, small, beside the buttons: where they left the game, their face on
 * its corner. In focus it is lit and the large screen shows it; OK makes it their turn.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun SeatScreen(seat: Seat, picture: ImageBitmap?, color: Color, modifier: Modifier, onFocus: (Boolean) -> Unit, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val lit by animateFloatAsState(if (focused) 1f else 0f, tween(if (focused) 120 else 180), label = "SeatLit")
    val shape = RoundedCornerShape(10.dp)
    val grown by animateFloatAsState(if (focused && !OsAccess.still) 1.08f else 1f, tween(if (focused) 120 else 180), label = "SeatGrown")
    // (their face on its corner, outside what the screen is cut by: it was sliced flat; visual critic 16)
    Box(modifier.size(SeatSize)) {
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxSize().onFocusChanged { focused = it.isFocused; onFocus(it.isFocused) }.drawBehind {
            // (lit as the large screen is: the game's own light round it)
            if (lit > 0f) for (i in 6 downTo 1) {
                val g = (1.6f * i).dp.toPx()
                drawRoundRect(color.copy(alpha = 0.13f * lit * (1f - i / 7f)), Offset(-g, -g), Size(size.width + 2 * g, size.height + 2 * g), CornerRadius(10.dp.toPx() + g))
            }
        },
        shape = ClickableSurfaceDefaults.shape(shape = shape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = if (OsAccess.still) 1f else 1.08f, pressedScale = 0.95f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.Transparent, contentColor = Color.White, focusedContainerColor = Color.Transparent, focusedContentColor = Color.White,
            pressedContainerColor = Color.Transparent, pressedContentColor = Color.White
        )
    ) {
        Box(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize().clip(shape).background(Color(0xFF16233F))) {
                if (picture != null) Image(
                    picture, null, contentScale = if (picture.width / picture.height.toFloat() in 1.05f..1.45f) ContentScale.FillBounds else ContentScale.Crop,
                    modifier = Modifier.fillMaxSize().graphicsLayer { alpha = 0.72f + 0.28f * lit }
                )
            }
            Box(Modifier.fillMaxSize().border((1f + 1.5f * lit).dp, lerp(Color.White.copy(alpha = 0.26f), Color.White, lit), shape))
        }
    }
    // (over the screen also in focus: it comes up over what stands beside it)
    SeatFace(seat, Modifier.align(Alignment.BottomEnd).zIndex(4f).offset(x = 6.dp, y = 6.dp).graphicsLayer { translationX = (grown - 1f) * SeatSize.width.toPx() / 2f; translationY = (grown - 1f) * SeatSize.height.toPx() / 2f })
    }
}

/** How large the small screens beside the buttons are, the shape of the TV they were left on. */
private val SeatSize = androidx.compose.ui.unit.DpSize(68.dp, 51.dp)

/** One's own small screen before the others': where one is in the game, or dark where there is no place yet. It only shows; Start is its button. */
@Composable
internal fun MyScreen(picture: ImageBitmap?, /** What it opens with, for one who hasn't started it. */ opening: ImageBitmap?, color: Color, lit: Boolean, modifier: Modifier) {
    val context = LocalContext.current
    val me = remember { HomeProfiles.get(context).active() }
    val p by animateFloatAsState(if (lit) 1f else 0f, tween(if (lit) 120 else 180), label = "MineLit")
    val shape = RoundedCornerShape(10.dp)
    Box(modifier.size(SeatSize)) {
        Box(Modifier.fillMaxSize().clip(shape).background(Color(0xFF101B34))) {
            if (picture != null) Image(
                picture, null, contentScale = if (picture.width / picture.height.toFloat() in 1.05f..1.45f) ContentScale.FillBounds else ContentScale.Crop,
                modifier = Modifier.fillMaxSize().graphicsLayer { alpha = 0.6f + 0.36f * p }
            ) else {
                // (not begun: its title screen in the dark, and the word for it, the large screen has it lit. An empty one read as a picture that failed; whole-OS round 67)
                if (opening != null) Image(
                    opening, null, contentScale = if (opening.width / opening.height.toFloat() in 1.05f..1.45f) ContentScale.FillBounds else ContentScale.Crop,
                    modifier = Modifier.fillMaxSize().graphicsLayer { alpha = 0.2f }
                ) else Box(Modifier.fillMaxSize().drawBehind { drawRect(Brush.radialGradient(listOf(color.copy(alpha = 0.16f + 0.3f * p), Color.Transparent), radius = size.width * 0.7f)) })
                BasicText("New", style = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = 12.sp, color = Color.White, shadow = Shadow(Color(0xE0000000), blurRadius = 10f)), maxLines = 1, modifier = Modifier.align(Alignment.BottomStart).padding(start = 8.dp, bottom = 6.dp))
            }
        }
        Box(Modifier.fillMaxSize().drawBehind { drawRoundRect(lerp(Color.White.copy(alpha = 0.2f), lerp(color, Color.White, 0.5f), p), style = androidx.compose.ui.graphics.drawscope.Stroke(1.2.dp.toPx()), cornerRadius = CornerRadius(10.dp.toPx())) })
        SeatFace(Seat(0, me.name, 0L, me), Modifier.align(Alignment.BottomEnd).offset(x = 6.dp, y = 6.dp))
    }
}

/** Whose turn it became ([start]: how far the start has come): their face from beside the buttons to the middle of the game's screen, and along with it, then out with the light. */
@Composable
internal fun TurnFace(seat: Seat, /** Where the game's screen has its middle now, from its middle, px. */ at: (Size, Float) -> Offset, start: () -> Float) {
    Box(Modifier.fillMaxSize().graphicsLayer {
        val l = start()
        val go = (l / 0.42f).coerceIn(0f, 1f).let { 1f - (1f - it) * (1f - it) * (1f - it) }
        alpha = (l / 0.08f).coerceIn(0f, 1f) * (1f - (l - 0.78f) / 0.2f).coerceIn(0f, 1f)
        if (OsAccess.still) return@graphicsLayer
        val s = 0.26f + 0.74f * go
        scaleX = s; scaleY = s
        // (to the middle of the TV it lay between the screen and the room: games visual critic 19)
        val to = at(size, l)
        translationX = (to.x - size.width / 2f) * go + 150.dp.toPx() * (1f - go); translationY = (to.y - size.height / 2f) * go + 176.dp.toPx() * (1f - go) + 23.dp.toPx() * go
    }, contentAlignment = Alignment.Center) {
        // (in a pool of night: the name was lost over a bright picture)
        Column(Modifier.drawBehind {
            val night = Color(0xFF050A1A)
            val r = 230.dp.toPx()
            drawCircle(Brush.radialGradient(0f to night.copy(alpha = 0.86f), 0.45f to night.copy(alpha = 0.66f), 0.75f to night.copy(alpha = 0.22f), 1f to Color.Transparent, center = center, radius = r), r, center)
        }, horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size(100.dp).background(Color(0xFF050A1A), CircleShape), contentAlignment = Alignment.Center) { FaceOf(seat, 92.dp, 40.sp) }
            Spacer(Modifier.height(16.dp))
            BasicText("${seat.name}\u2019s turn", style = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = 24.sp, color = Color.White), maxLines = 1,
                modifier = Modifier.background(Color(0xFF050A1A).copy(alpha = 0.78f), CircleShape).padding(horizontal = 18.dp, vertical = 7.dp))
        }
    }
}

/** Whose a small screen is, on its corner. */
@Composable
internal fun SeatFace(seat: Seat, modifier: Modifier) {
    Box(modifier.size(24.dp).background(Color(0xFF050A1A), CircleShape), contentAlignment = Alignment.Center) {
        FaceOf(seat, 21.dp, 11.sp)
    }
}

@Composable
private fun FaceOf(seat: Seat, size: androidx.compose.ui.unit.Dp, letter: androidx.compose.ui.unit.TextUnit) {
    if (seat.profile != null) ProfileFace(seat.profile, Modifier.size(size), letterSize = letter)
    else {
        val (a, b) = faceColours(1)
        Box(Modifier.size(size).background(Brush.linearGradient(listOf(a, b)), CircleShape), contentAlignment = Alignment.Center) {
            BasicText(seat.name.take(1).uppercase(), style = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.SemiBold, fontSize = letter, color = Color.White))
        }
    }
}

/** The kept pictures of [title], the newest first; empty until they have been looked for. */
@Composable
internal fun rememberKept(title: String, again: Int = 0): List<GameCapture.Capture> {
    val context = LocalContext.current
    // (another game: nothing of the one before it stands there meanwhile)
    return androidx.compose.runtime.key(title) { produceState(emptyList<GameCapture.Capture>(), again) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val of = GameCapture.key(title)
                // (its clips among them: the viewer plays them, and the room as it plays itself)
                (GameCapture.list(context, 200) + com.lumera.app.overlay.GameClips.list(context, 60)).filter { GameCapture.key(it.game) == of }.sortedByDescending { it.at }.also { CaptureShapes.learn(context, it.filterNot { c -> c.clip }.take(6)) }
            }.getOrDefault(emptyList())
        }
    } }.value
}

/**
 * The room remembers: the last pictures kept of the game, of the last time it was played, hung small on the
 * wall in the light of its screen, each in its own shape, with when that was under them.
 */
@Composable
internal fun LastEvening(kept: List<GameCapture.Capture>, color: Color, beat: () -> Float, modifier: Modifier, /** What stands on the large screen and on the box: none of them hangs here once more. */ stands: List<ImageBitmap> = emptyList()) {
    val context = LocalContext.current
    // (not the one the large screen wears: the same picture hung twice; visual critic 16)
    val stills = remember(kept) { kept.filterNot { it.clip || CaptureUse.isFace(context, it) } }
    val some = remember(stills) { GameEvenings.last(stills.map { it.at }).map { stills[it] } }
    if (some.isEmpty()) return
    CaptureShapes.changed
    val shapes = some.map { CaptureShapes.of(it) }
    // (as many as the wall has room for, the latest of them)
    var from = 0
    fun wide() = shapes.drop(from).sumOf { (it.aspect * tall(some.size - from)).toDouble() } + GAP * (some.size - from - 1)
    while (from < some.size - 1 && wide() > WALL) from++
    var shown by remember(some) { mutableStateOf(false) }
    LaunchedEffect(some) { shown = true; android.util.Log.i("GameChannel", "the room remembers ${some.size - from} of ${kept.size}") }
    val come by animateFloatAsState(if (shown) 1f else 0f, tween(if (OsAccess.still) 0 else 320), label = "LastEvening")
    // (and not the very moment the screen stands at, or the box wears: one picture stood three times; whole-OS round 71)
    val pics = (from until some.size).map { i -> Triple(some[i], shapes[i], rememberHung(some[i], 680)) }
    // (looked at off the main thread: they are the graphics chip's own, and have to be read back; nor two of one moment side by side)
    val hangs by androidx.compose.runtime.produceState(emptyList<Triple<GameCapture.Capture, CaptureShape, ImageBitmap?>>(), pics, stands) {
        value = withContext(Dispatchers.Default) {
            val seen = stands.mapNotNull { lookOf(it) }.toMutableList()
            pics.filter { (_, shape, pic) -> val l = pic?.let { lookOf(it, shape) }; (l == null || seen.none { alike(it, l) }).also { if (it && l != null) seen += l } }
        }
    }
    if (hangs.isEmpty() || hangs.all { it.third == null }) return
    Column(modifier.graphicsLayer { alpha = come; compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.ModulateAlpha }) {
        Row(horizontalArrangement = Arrangement.spacedBy(GAP.dp)) {
            for ((c, shape, pic) in hangs) androidx.compose.runtime.key(c.uri) {
                Box(
                    Modifier.height(tall(hangs.size).dp).aspectRatio(shape.aspect.coerceIn(0.4f, 2.4f)).drawBehind {
                        // (the screen's light on its frame, breathing with the music)
                        for (n in 4 downTo 1) {
                            val g = (2.2f * n).dp.toPx()
                            drawRoundRect(color.copy(alpha = (0.05f + 0.05f * beat()) * (1f - n / 5f)), Offset(-g, -g), Size(size.width + 2 * g, size.height + 2 * g), CornerRadius(7.dp.toPx() + g))
                        }
                    }.clip(RoundedCornerShape(7.dp)).background(Color(0xFF101B34))
                ) {
                    if (pic != null) HungPicture(pic, shape, Modifier.fillMaxSize().graphicsLayer { alpha = 0.86f })
                    Box(Modifier.fillMaxSize().border(1.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(7.dp)))
                }
            }
        }
        Spacer(Modifier.height(9.dp))
        val now = System.currentTimeMillis()
        BasicText(
            "Last time here  \u00B7  " + GameEvenings.said(some.last().at, now, java.util.TimeZone.getDefault().getOffset(now).toLong()),
            style = TextStyle(fontFamily = OutfitFamily, fontSize = 13.sp, color = Color.White.copy(alpha = 0.7f), shadow = Shadow(Color(0xB0000000), blurRadius = 12f)), maxLines = 1
        )
    }
}

/** What a picture looks like from far off: whether each of 8 x 8 parts of it is brighter than the one to its right. Null for one all of a colour. */
internal fun lookOf(pic: ImageBitmap, shape: CaptureShape? = null): Long? = runCatching {
    val b = pic.asAndroidBitmap()
    val x = ((shape?.x ?: 0f) * b.width).toInt().coerceIn(0, b.width - 1)
    val y = ((shape?.y ?: 0f) * b.height).toInt().coerceIn(0, b.height - 1)
    val w = ((shape?.w ?: 1f) * b.width).toInt().coerceIn(1, b.width - x)
    val h = ((shape?.h ?: 1f) * b.height).toInt().coerceIn(1, b.height - y)
    val part = android.graphics.Bitmap.createBitmap(b, x, y, w, h).let { if (it.config == android.graphics.Bitmap.Config.HARDWARE) it.copy(android.graphics.Bitmap.Config.ARGB_8888, false) else it }
    val px = IntArray(72).also { android.graphics.Bitmap.createScaledBitmap(android.graphics.Bitmap.createScaledBitmap(part, 36, 32, true), 9, 8, true).getPixels(it, 0, 9, 0, 0, 9, 8) }
    val lum = FloatArray(72) { i -> (px[i] shr 16 and 255) * 0.3f + (px[i] shr 8 and 255) * 0.59f + (px[i] and 255) * 0.11f }
    if (lum.max() - lum.min() < 12f) return@runCatching null
    var bits = 0L
    for (r in 0 until 8) for (c in 0 until 8) if (lum[r * 9 + c] > lum[r * 9 + c + 1]) bits = bits or (1L shl (r * 8 + c))
    // (a dark screen with a few lights on it says next to nothing by this: two of them would pass for one)
    bits.takeIf { java.lang.Long.bitCount(it) in 14..50 }
}.getOrNull()

/** Whether two looks ([lookOf]) are of one picture. */
internal fun alike(a: Long, b: Long): Boolean = java.lang.Long.bitCount(a xor b) <= 9

// ---------------------------------------------------------------------------------------------
// Dusk

/**
 * The controller running low is told by the room and not by a banner: 0 by day, 1 when one in use is under
 * 15 % or there, the light along the screen's foot gone to a sunset; put on its cable it goes on from 1 to 2, the
 * sun coming up once over the whole screen, and it is day again.
 */
@Composable
internal fun rememberDusk(/** The one that just ran low, for a word about it. */ onLow: (com.lumera.app.os.OsGames.Pad) -> Unit = {}): () -> Float {
    val context = LocalContext.current
    val sun = remember { androidx.compose.animation.core.Animatable(0f) }
    LaunchedEffect(Unit) {
        var low = false
        while (true) {
            val pads = withContext(Dispatchers.Default) { runCatching { com.lumera.app.os.OsGames.pads(context) }.getOrDefault(emptyList()) }
            val now = pads.any { !it.charging && (it.battery ?: 100) in 1..15 }
            if (now != low) {
                val charged = low && pads.any { it.charging }
                low = now
                if (now) pads.firstOrNull { !it.charging && (it.battery ?: 100) in 1..15 }?.let(onLow)
                android.util.Log.i("GameChannel", if (now) "dusk" else if (charged) "sunrise" else "day")
                when {
                    now -> { if (sun.value > 1f) sun.snapTo(0f); sun.animateTo(1f, tween(if (OsAccess.still) 0 else 1400)) }
                    charged && !OsAccess.still -> { sun.animateTo(2f, tween(1500)); sun.snapTo(0f) }
                    else -> sun.animateTo(0f, tween(if (OsAccess.still) 0 else 600))
                }
            }
            // (looked at often only while it is low: the cable is answered within a breath)
            kotlinx.coroutines.delay(if (low) 1_500 else 30_000)
        }
    }
    return { sun.value }
}

/** How tall [n] pictures hang: one alone larger, not a stamp in a corner. */
private fun tall(n: Int) = when (n) { 1 -> 108f; 2 -> 94f; else -> 78f }

/** The gap between them and how wide a wall they have (dp). */
private const val GAP = 10f
private const val WALL = 344f

// ---------------------------------------------------------------------------------------------
// The room plays itself

/** One of the last evening's pictures on the large screen: [picture], or [c] as a clip that plays. */
internal class ReelShot(val c: GameCapture.Capture, val picture: ImageBitmap?)

/**
 * What the room shows once nobody has touched anything for a while: the last evening's own pictures and clips
 * of the game in the order they were kept, the newest clip first. None where all there is hangs there already.
 */
internal fun reelOf(context: android.content.Context, kept: List<GameCapture.Capture>): List<GameCapture.Capture> {
    val some = kept.filterNot { !it.clip && CaptureUse.isFace(context, it) }
    val evening = GameEvenings.last(some.map { it.at }, most = 12).map { some[it] }
    val clip = kept.firstOrNull { it.clip }
    return listOfNotNull(clip) + evening.filter { it.uri != clip?.uri }
}

/** [c] as the game's own screen is drawn: whole, without the black beside it, no larger than it stands there. Not for the main thread. */
internal fun reelPicture(context: android.content.Context, c: GameCapture.Capture, tall: Int): ImageBitmap? = runCatching {
    val whole = CaptureUse.picture(context, c) ?: return null
    val k = minOf(1f, tall / whole.height.toFloat())
    (if (k >= 1f) whole else android.graphics.Bitmap.createScaledBitmap(whole, (whole.width * k).toInt(), tall, true)).asImageBitmap()
}.getOrNull()

/** A clip in the game's own screen, the black beside an old console's picture left outside it. */
@Composable
internal fun ReelClip(c: GameCapture.Capture, modifier: Modifier) {
    val s = remember(c.uri) { CaptureShapes.ofClip(c) }
    Box(modifier.clip(androidx.compose.ui.graphics.RectangleShape)) {
        ClipPlayer(c.uri, playing = true, silent = true, modifier = Modifier.layout { m, k ->
            val w = (k.maxWidth / s.w).toInt()
            val h = (k.maxHeight / s.h).toInt()
            val p = m.measure(androidx.compose.ui.unit.Constraints.fixed(w, h))
            layout(k.maxWidth, k.maxHeight) { p.place(-(s.x * w).toInt(), -(s.y * h).toInt()) }
        })
    }
}

// ---------------------------------------------------------------------------------------------
// The start

/**
 * What is said over a game's own picture while it opens: [name] as its channel has it, [said] under it and the
 * light of the button gone on as a thin line, in a pool of night where the words stand.
 */
@Composable
internal fun StartsThere(said: String, color: Color, clock: () -> Float, /** How far it has come. */ shown: () -> Float = { 1f }, name: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize().drawBehind {
        val a = shown()
        if (a <= 0f) return@drawBehind
        val night = Color(0xFF050A1A)
        // (a slope of night out of the corner the words stand in. Its colours go first, close to where it is all but
        // dark: laid straight over a yellow the night was an olive stain, and a yellow without its colour a pale
        // blue one; visual critic 17)
        val start = Offset(0f, size.height)
        val end = Offset(size.width * 0.3f, size.height * 0.28f)
        val blue = Color(0xFF0B1A3A)
        drawRect(Brush.linearGradient(0f to blue.copy(alpha = a), 0.3f to blue.copy(alpha = a), 0.8f to blue.copy(alpha = 0f), start = start, end = end), blendMode = androidx.compose.ui.graphics.BlendMode.Color)
        drawRect(Brush.linearGradient(0f to night.copy(alpha = 0.96f * a), 0.36f to night.copy(alpha = 0.94f * a), 0.6f to night.copy(alpha = 0.74f * a), 0.8f to night.copy(alpha = 0.28f * a), 0.93f to night.copy(alpha = 0.05f * a), 1f to night.copy(alpha = 0f), start = start, end = end))
    }.graphicsLayer { alpha = shown() }) {
        Box(Modifier.align(Alignment.BottomStart).padding(start = Side, bottom = NameFoot)) { name() }
        Column(Modifier.align(Alignment.BottomStart).padding(start = Side, bottom = NameFoot - 58.dp)) {
            BasicText(said, style = TextStyle(fontFamily = OutfitFamily, fontSize = 16.sp, color = Color.White.copy(alpha = 0.92f), shadow = Shadow(Color(0xB0000000), blurRadius = 12f)), maxLines = 1)
            Spacer(Modifier.height(13.dp))
            androidx.compose.foundation.Canvas(Modifier.size(width = 220.dp, height = 3.dp)) {
                val c = CornerRadius(size.height / 2f)
                drawRoundRect(Color.White.copy(alpha = 0.2f), cornerRadius = c)
                val w = size.width * 0.34f
                val x = (size.width - w) * (0.5f - 0.5f * kotlin.math.cos(clock() * 2.6f))
                drawRoundRect(lerp(color, Color.White, 0.55f), topLeft = Offset(x, 0f), size = Size(w, size.height), cornerRadius = c)
            }
        }
    }
}

/** From the screen's foot to that of the game's name in its channel. */
internal val NameFoot = 160.dp

/** What a pad's upper button is called on it. */
internal fun upperButton(pads: List<OsGames.Pad>): String = when { pads.any { it.kind == OsGames.PadKind.PlayStation } -> "\u25B3"; pads.any { it.kind == OsGames.PadKind.Switch } -> "X"; else -> "Y" }
