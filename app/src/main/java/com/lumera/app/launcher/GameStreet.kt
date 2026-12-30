package com.lumera.app.launcher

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
import com.lumera.app.os.PcLibrary
import com.lumera.app.os.RetroLibrary
import com.lumera.app.os.glowOf

/** One place games are played, as a sign on the Games tab's street: the PC, or a console by its short name. */
internal class GameSign(val key: String, val name: String, val console: String?, val count: Int, val glyph: Glyph, val color: Color)

/** The street's signs: the PC first, then every console there are games for, the one with most games first. */
internal fun signsOf(pc: PcLibrary.Library, classics: RetroLibrary.Library): List<GameSign> {
    val games = pc.games.count { !it.isFrontEnd }
    val first = if (games > 0) listOf(GameSign("pc", "PC games", null, games, Glyph.Pc, Color(0xFF8AB4FF))) else emptyList()
    val counts = classics.games.groupingBy { it.console.short }.eachCount()
    val consoles = classics.consoles.map { c -> GameSign(c.short, c.name, c.short, counts[c.short] ?: 0, consoleGlyph(c), c.color) }
    return first + consoles.sortedByDescending { it.count }
}

/**
 * Neon Tokyo OS: a console as a neon sign over a dark shop window. At rest its tubes are only glass,
 * a breath of their colour in them; in focus it is switched on: it catches, stutters once and burns.
 * Drawn on a pane as every card of the tab, so it lines up, grows and bumps as they do.
 */
@Composable
internal fun NeonSign(s: GameSign, shape: RoundedCornerShape, onFocusColor: (String?, String, Color) -> Unit, onSpot: (Spot) -> Unit, onClick: () -> Unit) {
    val look = LocalHomeLook.current
    val color = remember(s.color) { glowOf(s.color, Color(0xFF39C4FF)) }
    NeonTile(
        width = BigTile.first, height = BigTile.second, shape = shape, color = look.tint(color),
        onClick = onClick,
        onFocus = { onFocusColor(null, s.name, color) },
        onFocusRect = { onSpot(Spot(it, color)) }
    ) { focused ->
        val power = remember { Animatable(0f) }
        LaunchedEffect(focused) {
            when {
                !focused -> power.animateTo(0f, tween(180))
                OsAccess.still -> power.snapTo(1f)
                // (lit in the very next frame, so the press is answered; then it stutters, once)
                else -> { power.snapTo(0.7f); power.animateTo(1f, keyframes { durationMillis = 380; 0.85f at 50; 0.22f at 90; 0.9f at 150; 0.5f at 200; 1f at 300 }) }
            }
        }
        Row(
            Modifier.fillMaxSize().drawBehind {
                val p = power.value
                val c = CornerRadius(look.corner.toPx())
                // The dark window the sign hangs in, and its light on it
                drawRoundRect(Color(0xFF050A1A).copy(alpha = 0.62f), cornerRadius = c)
                if (p > 0f) drawRoundRect(
                    Brush.radialGradient(0f to color.copy(alpha = 0.42f * p), 0.55f to color.copy(alpha = 0.16f * p), 1f to color.copy(alpha = 0f), center = Offset(size.width * 0.2f, size.height * 0.5f), radius = size.width * 0.8f),
                    cornerRadius = c
                )
                // The tube round it
                val i = 6.dp.toPx()
                val round = CornerRadius((look.corner.toPx() - i).coerceAtLeast(4.dp.toPx()))
                fun ring(w: Float, of: Color) = drawRoundRect(of, topLeft = Offset(i, i), size = Size(size.width - i * 2f, size.height - i * 2f), cornerRadius = round, style = Stroke(w))
                if (p > 0f) { ring(8.dp.toPx(), color.copy(alpha = 0.16f * p)); ring(4.5.dp.toPx(), color.copy(alpha = 0.3f * p)) }
                ring(1.6.dp.toPx(), lerp(lerp(color, Color(0xFF8C9BB8), 0.55f).copy(alpha = 0.38f), lerp(color, Color.White, 0.6f), p))
            }.padding(start = 20.dp, end = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val mark = s.glyph.path
            Spacer(
                Modifier.size(38.dp).drawBehind {
                    val p = power.value
                    val k = size.minDimension / 100f
                    withTransform({ scale(k, k, Offset.Zero) }) {
                        fun line(w: Float, of: Color) = drawPath(mark, of, style = Stroke(w, cap = StrokeCap.Round, join = StrokeJoin.Round))
                        if (p > 0f) { line(20f, color.copy(alpha = 0.14f * p)); line(12f, color.copy(alpha = 0.32f * p)) }
                        line(5f, lerp(lerp(color, Color(0xFFB9C6DE), 0.5f).copy(alpha = 0.7f), lerp(color, Color.White, 0.82f), p))
                    }
                }
            )
            Spacer(Modifier.width(13.dp))
            Column(Modifier.weight(1f)) {
                val style = TextStyle(fontFamily = look.font, fontWeight = FontWeight.Medium, fontSize = 15.sp, lineHeight = 17.sp, color = look.text)
                androidx.compose.foundation.layout.Box {
                    BasicText(
                        s.name, style = style.copy(color = lerp(color, Color.White, 0.3f), shadow = Shadow(color, blurRadius = 26f)),
                        maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.graphicsLayer { alpha = power.value }
                    )
                    BasicText(s.name, style = style, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.graphicsLayer { alpha = 0.82f + 0.18f * power.value })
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
