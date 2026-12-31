package com.lumera.app.launcher

import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.draw.clip
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.Image
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lumera.app.os.OsAccess
import com.lumera.app.os.RetroLibrary
import com.lumera.app.os.glowOf
import kotlinx.coroutines.delay

/** One console, as a sign on the Games tab's street. [warm]: played last, so its tubes never go quite dark. */
internal class GameSign(val key: String, val name: String, val count: Int, val glyph: Glyph, val color: Color, val warm: Boolean)

/**
 * The street's signs: every console there are games for, the one played last first ([last], by its
 * short name), then the one with most games. (Not the PC: its games are the row right under it.)
 */
internal fun signsOf(classics: RetroLibrary.Library, last: String?): List<GameSign> {
    val counts = classics.games.groupingBy { it.console.short }.eachCount()
    return classics.consoles.map { c -> GameSign(c.short, c.name, counts[c.short] ?: 0, consoleGlyph(c), c.color, warm = c.short == last) }
        .sortedWith(compareByDescending<GameSign> { it.warm }.thenByDescending { it.count })
}

/**
 * Neon Tokyo OS: a console as a neon sign over a dark shop window. At rest its tubes hold a low
 * light of their own colour, the console played last a stronger one; in focus it is switched on and
 * burns, and the first time the owner stops at it, it stutters once as it catches.
 * Drawn on a pane as every card of the tab, so it lines up, grows and bumps as they do.
 */
@Composable
internal fun NeonSign(s: GameSign, last: com.lumera.app.overlay.GameCapture.Capture?, shape: RoundedCornerShape, onFocusColor: (String?, String, Color) -> Unit, onSpot: (Spot) -> Unit, onClick: () -> Unit) {
    val look = LocalHomeLook.current
    // (its light goes through the OS's one floor for colour on the night; its tube and its mark are
    // the console's own colour, so a gold one isn't the same red as the one beside it)
    val color = remember(s.color) { glowOf(s.color, Color(0xFF39C4FF)) }
    val own = s.color
    val rest = if (s.warm) 0.36f else 0f
    val power = remember { Animatable(rest) }
    val caught = remember { booleanArrayOf(false) }
    var on by remember { mutableStateOf(false) }
    LaunchedEffect(on, rest) {
        when {
            !on -> power.animateTo(rest, tween(180))
            OsAccess.still -> power.snapTo(1f)
            else -> {
                // (lit in the very next frame, so the press is answered; the stutter only where
                // the owner stops, and once: at every step along the street it was restless)
                power.snapTo(0.72f)
                power.animateTo(1f, tween(130))
                if (!caught[0]) {
                    delay(60)
                    caught[0] = true
                    power.animateTo(1f, keyframes { durationMillis = 300; 0.9f at 20; 0.3f at 70; 0.95f at 130; 0.6f at 180; 1f at 270 })
                }
            }
        }
    }
    NeonTile(
        width = BigTile.first, height = BigTile.second, shape = shape, color = look.tint(color),
        onClick = onClick,
        onFocus = { android.util.Log.i("HomeGames", "sign lit ${s.name}"); onFocusColor(null, s.name, color) },
        onFocusRect = { onSpot(Spot(it, color)) },
        onGlass = { focused ->
            LaunchedEffect(focused) { on = focused }
            // (drawn on the pane itself: with the words it lifted off it in focus, and the tube was
            // cut square at the card's corners; games critic 13)
            Box(Modifier.fillMaxSize().clip(shape)) {
                // What was last seen there, behind the dark glass: the street remembers where one has been
                val pic = last?.let { rememberHung(it, 480) }
                if (pic != null) Image(
                    pic, null, contentScale = ContentScale.Crop,
                    // (past the black an old console's picture has at its sides)
                    modifier = Modifier.fillMaxSize().graphicsLayer { scaleX = 1.36f; scaleY = 1.36f; alpha = 0.16f + 0.5f * power.value }
                )
                Box(Modifier.fillMaxSize().drawBehind {
                    if (pic != null) drawRect(Brush.horizontalGradient(0f to Color(0xFF050A1A).copy(alpha = 0.72f), 0.55f to Color(0xFF050A1A).copy(alpha = 0.5f), 1f to Color(0xFF050A1A).copy(alpha = 0.06f)))
                    val p = power.value
                    val c = CornerRadius(look.corner.toPx())
                    // The dark window the sign hangs in, and its light on it
                    drawRoundRect(Color(0xFF050A1A).copy(alpha = 0.42f), cornerRadius = c)
                    if (p > 0f) drawRoundRect(
                        Brush.radialGradient(0f to color.copy(alpha = 0.42f * p), 0.55f to color.copy(alpha = 0.16f * p), 1f to color.copy(alpha = 0f), center = Offset(size.width * 0.2f, size.height * 0.5f), radius = size.width * 0.8f),
                        cornerRadius = c
                    )
                    // The tube round it, on the pane's own edge: one line round the sign, not two
                    val i = 1.dp.toPx()
                    val round = CornerRadius((look.corner.toPx() - i).coerceAtLeast(4.dp.toPx()))
                    fun ring(w: Float, of: Color) = drawRoundRect(of, topLeft = Offset(i, i), size = Size(size.width - i * 2f, size.height - i * 2f), cornerRadius = round, style = Stroke(w))
                    ring(14.dp.toPx(), own.copy(alpha = 0.05f + 0.09f * p))
                    ring(9.dp.toPx(), own.copy(alpha = 0.07f + 0.13f * p))
                    ring(5.dp.toPx(), own.copy(alpha = 0.1f + 0.22f * p))
                    ring(1.8.dp.toPx(), lerp(lerp(own, Color(0xFF8C9BB8), 0.2f).copy(alpha = 0.68f), lerp(own, Color.White, 0.6f), p))
                })
            }
        }
    ) { _ ->
        Row(
            Modifier.fillMaxSize().padding(start = 16.dp, end = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val mark = s.glyph.path
            Spacer(
                Modifier.size(36.dp).drawBehind {
                    val p = power.value
                    val k = size.minDimension / 100f
                    withTransform({ scale(k, k, Offset.Zero) }) {
                        fun line(w: Float, of: Color) = drawPath(mark, of, style = Stroke(w, cap = StrokeCap.Round, join = StrokeJoin.Round))
                        line(20f, own.copy(alpha = 0.05f + 0.1f * p))
                        line(12f, own.copy(alpha = 0.09f + 0.24f * p))
                        line(5.4f, lerp(lerp(own, Color(0xFFD5DEEE), 0.25f).copy(alpha = 0.86f), lerp(own, Color.White, 0.82f), p))
                    }
                }
            )
            Spacer(Modifier.width(11.dp))
            Column(Modifier.weight(1f)) {
                val style = TextStyle(fontFamily = look.font, fontWeight = FontWeight.Medium, fontSize = 14.5.sp, lineHeight = 17.sp, color = look.text)
                androidx.compose.foundation.layout.Box {
                    BasicText(
                        s.name, style = style.copy(color = lerp(color, Color.White, 0.3f), shadow = Shadow(color, blurRadius = 26f)),
                        maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.graphicsLayer { alpha = power.value }
                    )
                    BasicText(s.name, style = style, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.graphicsLayer { alpha = 0.9f + 0.1f * power.value })
                }
                Spacer(Modifier.height(2.dp))
                BasicText(
                    if (s.count == 1) "1 game" else "${s.count} games",
                    style = TextStyle(fontFamily = look.font, fontSize = 11.5.sp, color = look.text.copy(alpha = 0.72f)), maxLines = 1
                )
            }
        }
    }
}
