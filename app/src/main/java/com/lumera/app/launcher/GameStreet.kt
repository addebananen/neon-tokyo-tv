package com.lumera.app.launcher

import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.clip
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.foundation.layout.Box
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

/**
 * One console, as a sign on the Games tab's street. [warm]: played last. [minutes]: how long its games
 * have been played this last month: its tubes burn as bright at rest as it has been played.
 */
internal class GameSign(val key: String, val name: String, val count: Int, val glyph: Glyph, val color: Color, val warm: Boolean, val minutes: Int = 0) {
    /** How far lit it stands while nobody is at it, 0 (dark, not played for a month) to 0.62. */
    val rest: Float get() = maxOf(if (warm) 0.24f else 0f, if (minutes <= 0) 0f else (0.12f + 0.5f * kotlin.math.sqrt(minutes / 600f)).coerceAtMost(0.62f))
    val line: String get() = when {
        minutes >= 60 -> "${(minutes + 30) / 60} h this month"
        minutes >= 10 -> "$minutes min this month"
        else -> if (count == 1) "1 game" else "$count games"
    }
}

/** A sign's height: low over its row, as signs hang along a street. */
internal val SignTall = 60.dp

/**
 * The street's signs: every console there are games for, the one played last first ([last], by its
 * short name), then by how long each was played this month, then by how many games it has. (Not the PC: its games are the row right under it.)
 */
internal fun signsOf(classics: RetroLibrary.Library, last: String?, minutes: Map<String, Int> = emptyMap()): List<GameSign> {
    val counts = classics.games.groupingBy { it.console.short }.eachCount()
    return classics.consoles.map { c -> GameSign(c.short, c.name, counts[c.short] ?: 0, consoleGlyph(c), c.color, warm = c.short == last, minutes = minutes[c.short] ?: 0) }
        .sortedWith(compareByDescending<GameSign> { it.warm }.thenByDescending { it.minutes }.thenByDescending { it.count })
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
    val rest = s.rest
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
                // (only the ones that have stood dark: a sign lit every evening just comes up)
                if (!caught[0] && rest < 0.1f) {
                    delay(60)
                    caught[0] = true
                    power.animateTo(1f, keyframes { durationMillis = 300; 0.9f at 20; 0.3f at 70; 0.95f at 130; 0.6f at 180; 1f at 270 })
                }
            }
        }
    }
    // Where its words end: what was last seen there is dark until there, and comes up after them
    val pic = last?.let { rememberHung(it, 480) }
    val measure = androidx.compose.ui.text.rememberTextMeasurer()
    val density = androidx.compose.ui.platform.LocalDensity.current
    val (name, wordsEnd) = remember(s.name, s.key, s.line, pic != null, look.font, density) {
        fun wide(words: String, size: Float, weight: FontWeight) = with(density) { measure.measure(words, TextStyle(fontFamily = look.font, fontWeight = weight, fontSize = size.sp), maxLines = 1).size.width.toDp() }
        val line = wide(s.line, 11.5f, FontWeight.Normal)
        // (one line on a low sign: a long name by its short one)
        val long = if (s.name.length <= 18) s.name else s.key
        fun end(n: String) = 54.dp + maxOf(wide(n, 14f, FontWeight.Medium), line)
        long to end(long)
    }
    NeonTile(
        width = BigTile.first, height = SignTall, shape = shape, color = look.tint(color),
        onClick = onClick,
        onFocus = { android.util.Log.i("HomeGames", "sign lit ${s.name}"); onFocusColor(null, s.name, color) },
        onFocusRect = { onSpot(Spot(it, color)) },
        onGlass = { focused ->
            LaunchedEffect(focused) { on = focused }
            // (drawn on the pane itself: with the words it lifted off it in focus, and the tube was
            // cut square at the card's corners; games critic 13)
            Box(Modifier.fillMaxSize().clip(shape)) {
                // What was last seen there, behind the dark glass: the street remembers where one has been
                CaptureShapes.changed
                Box(Modifier.fillMaxSize().drawBehind { drawRect(Color(0xFF050A1A).copy(alpha = if (pic != null) 0.72f else 0.5f)) })
                // (at its far end, whole from top to foot in the shape its TV gave it, melting into the dark towards
                // the words: across all of the sign under a deep night it was half a logo; visual critic 18)
                if (pic != null) HungPicture(
                    pic, CaptureShapes.of(last),
                    Modifier.align(Alignment.CenterEnd).fillMaxHeight().aspectRatio(CaptureShapes.of(last).aspect.coerceIn(1f, 1.5f)).graphicsLayer { alpha = 0.55f + 0.45f * power.value; compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }.drawWithContent {
                        drawContent()
                        // (it comes up from where the words end, however long they are)
                        val from = ((wordsEnd + 8.dp).toPx() - (BigTile.first.toPx() - size.width)).coerceIn(0f, size.width * 0.6f)
                        drawRect(Brush.horizontalGradient(0f to Color.Transparent, 1f to Color.Black, startX = from, endX = from + 44.dp.toPx()), blendMode = androidx.compose.ui.graphics.BlendMode.DstIn)
                    }
                )
                Box(Modifier.fillMaxSize().drawBehind {
                    val p = power.value
                    val c = CornerRadius(look.corner.toPx())
                    // Its light on the dark window it hangs in
                    if (p > 0f) drawRoundRect(
                        Brush.radialGradient(0f to color.copy(alpha = 0.42f * p), 0.55f to color.copy(alpha = 0.16f * p), 1f to color.copy(alpha = 0f), center = Offset(size.width * 0.2f, size.height * 0.5f), radius = size.width * 0.8f),
                        cornerRadius = c
                    )
                    // The tube round it, on the pane's own edge: one line round the sign, not two
                    val i = 1.dp.toPx()
                    val round = CornerRadius((look.corner.toPx() - i).coerceAtLeast(4.dp.toPx()))
                    fun ring(w: Float, of: Color) = drawRoundRect(of, topLeft = Offset(i, i), size = Size(size.width - i * 2f, size.height - i * 2f), cornerRadius = round, style = Stroke(w))
                    // (burning only where one stands: four frames lit at once shouted each other down; whole-OS
                    // round 69. At rest the mark alone says whose it is, and how much it has been played)
                    val near = ((p - rest) / (1f - rest).coerceAtLeast(0.01f)).coerceIn(0f, 1f)
                    if (near > 0f) {
                        ring(14.dp.toPx(), own.copy(alpha = 0.14f * near))
                        ring(9.dp.toPx(), own.copy(alpha = 0.2f * near))
                        ring(5.dp.toPx(), own.copy(alpha = 0.32f * near))
                    }
                    ring((1f + 0.8f * near).dp.toPx(), lerp(lerp(own, Color(0xFF8C9BB8), 0.72f).copy(alpha = 0.26f), lerp(own, Color.White, 0.6f), near))
                })
            }
        }
    ) { _ ->
        Row(
            Modifier.fillMaxSize().padding(start = 14.dp, end = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val mark = s.glyph.path
            Spacer(
                Modifier.size(29.dp).drawBehind {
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
                val style = TextStyle(fontFamily = look.font, fontWeight = FontWeight.Medium, fontSize = 14.sp, lineHeight = 17.sp, color = look.text)
                androidx.compose.foundation.layout.Box {
                    BasicText(
                        name, style = style.copy(color = lerp(color, Color.White, 0.3f), shadow = Shadow(color, blurRadius = 26f)),
                        maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.graphicsLayer { alpha = power.value; compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.ModulateAlpha }
                    )
                    BasicText(name, style = style, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.graphicsLayer { alpha = 0.9f + 0.1f * power.value })
                }
                Spacer(Modifier.height(1.dp))
                BasicText(
                    s.line,
                    style = TextStyle(fontFamily = look.font, fontSize = 11.5.sp, color = look.text.copy(alpha = 0.78f), shadow = Shadow(Color(0xFF050A1A), blurRadius = 8f)), maxLines = 1
                )
            }
        }
    }
}
