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
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
    Surface(
        onClick = onClick,
        modifier = modifier.size(width = 64.dp, height = 48.dp).onFocusChanged { focused = it.isFocused; onFocus(it.isFocused) }.drawBehind {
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
            SeatFace(seat, Modifier.align(Alignment.BottomEnd).offset(x = 3.dp, y = 3.dp))
        }
    }
}

@Composable
private fun SeatFace(seat: Seat, modifier: Modifier) {
    Box(modifier.size(22.dp).background(Color(0xFF050A1A), CircleShape), contentAlignment = Alignment.Center) {
        if (seat.profile != null) ProfileFace(seat.profile, Modifier.size(19.dp), letterSize = 10.sp)
        else {
            val (a, b) = faceColours(1)
            Box(Modifier.size(19.dp).background(Brush.linearGradient(listOf(a, b)), CircleShape), contentAlignment = Alignment.Center) {
                BasicText(seat.name.take(1).uppercase(), style = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.SemiBold, fontSize = 10.sp, color = Color.White))
            }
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
                GameCapture.list(context, 200).filter { GameCapture.key(it.game) == of }.sortedByDescending { it.at }.also { CaptureShapes.learn(context, it.take(6)) }
            }.getOrDefault(emptyList())
        }
    } }.value
}

/**
 * The room remembers: the last pictures kept of the game, of the last time it was played, hung small on the
 * wall in the light of its screen, each in its own shape, with when that was under them.
 */
@Composable
internal fun LastEvening(kept: List<GameCapture.Capture>, color: Color, beat: () -> Float, modifier: Modifier) {
    val stills = remember(kept) { kept.filterNot { it.clip } }
    val some = remember(stills) { GameEvenings.last(stills.map { it.at }).map { stills[it] } }
    if (some.isEmpty()) return
    CaptureShapes.changed
    val shapes = some.map { CaptureShapes.of(it) }
    // (as many as the wall has room for, the latest of them)
    var from = 0
    fun wide() = shapes.drop(from).sumOf { (it.aspect * TALL).toDouble() } + GAP * (some.size - from - 1)
    while (from < some.size - 1 && wide() > WALL) from++
    var shown by remember(some) { mutableStateOf(false) }
    LaunchedEffect(some) { shown = true; android.util.Log.i("GameChannel", "the room remembers ${some.size - from} of ${kept.size}") }
    val come by animateFloatAsState(if (shown) 1f else 0f, tween(if (OsAccess.still) 0 else 320), label = "LastEvening")
    Column(modifier.graphicsLayer { alpha = come; compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.ModulateAlpha }) {
        Row(horizontalArrangement = Arrangement.spacedBy(GAP.dp)) {
            for (i in from until some.size) {
                val pic = rememberHung(some[i], 680)
                Box(
                    Modifier.height(TALL.dp).aspectRatio(shapes[i].aspect.coerceIn(0.4f, 2.4f)).drawBehind {
                        // (the screen's light on its frame, breathing with the music)
                        for (n in 4 downTo 1) {
                            val g = (2.2f * n).dp.toPx()
                            drawRoundRect(color.copy(alpha = (0.05f + 0.05f * beat()) * (1f - n / 5f)), Offset(-g, -g), Size(size.width + 2 * g, size.height + 2 * g), CornerRadius(7.dp.toPx() + g))
                        }
                    }.clip(RoundedCornerShape(7.dp)).background(Color(0xFF101B34))
                ) {
                    if (pic != null) HungPicture(pic, shapes[i], Modifier.fillMaxSize().graphicsLayer { alpha = 0.86f })
                    Box(Modifier.fillMaxSize().border(1.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(7.dp)))
                }
            }
        }
        Spacer(Modifier.height(9.dp))
        val now = System.currentTimeMillis()
        BasicText(
            GameEvenings.said(some.last().at, now, java.util.TimeZone.getDefault().getOffset(now).toLong()),
            style = TextStyle(fontFamily = OutfitFamily, fontSize = 13.sp, color = Color.White.copy(alpha = 0.7f), shadow = Shadow(Color(0xB0000000), blurRadius = 12f)), maxLines = 1
        )
    }
}

/** How tall the pictures hang, the gap between them and how wide a wall they have (dp). */
private const val TALL = 78f
private const val GAP = 10f
private const val WALL = 344f

/** What a pad's upper button is called on it. */
internal fun upperButton(pads: List<OsGames.Pad>): String = when { pads.any { it.kind == OsGames.PadKind.PlayStation } -> "\u25B3"; pads.any { it.kind == OsGames.PadKind.Switch } -> "X"; else -> "Y" }
