package com.lumera.app.os

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Neon Tokyo OS: one soft pool of night shaped to a block of words, deepest right under them and
 * fading out over [padStart] / [padEnd] / [padY] past their edges, so a title never stands on the
 * brightest light of the picture behind it while the rest of the picture stays clear.
 *
 * A circle of night (what the screens drew before) is deepest at its middle, so a long title's
 * ends stood on haze: this pool is as deep at the last word as at the first (round 47: the
 * YouTube title's end over a poster's lettering, the music and film shelves' first words on grey).
 *
 * [alpha] is read when drawing, so it can follow a state without recomposing.
 */
fun Modifier.wordPool(
    alpha: () -> Float,
    padStart: Dp = 48.dp,
    padEnd: Dp = 48.dp,
    padY: Dp = 28.dp,
    colour: Color = Color(0xFF020814)
): Modifier = drawBehind {
    val a = alpha().coerceIn(0f, 1f)
    if (a <= 0f) return@drawBehind
    val ps = padStart.toPx()
    val pe = padEnd.toPx()
    val py = padY.toPx()
    val l = -ps
    val t = -py
    val w = size.width + ps + pe
    val h = size.height + 2 * py
    if (w <= 0f || h <= 0f) return@drawBehind
    val s0 = ps / w
    val e0 = 1f - pe / w
    val across = Brush.horizontalGradient(
        0f to colour.copy(alpha = 0f),
        s0 * 0.5f to colour.copy(alpha = a * 0.55f),
        s0 to colour.copy(alpha = a),
        e0 to colour.copy(alpha = a),
        (e0 + 1f) * 0.5f to colour.copy(alpha = a * 0.55f),
        1f to colour.copy(alpha = 0f),
        startX = l, endX = l + w
    )
    val v0 = py / h
    val down = Brush.verticalGradient(
        0f to Color.Transparent,
        v0 * 0.5f to Color.Black.copy(alpha = 0.55f),
        v0 to Color.Black,
        1f - v0 to Color.Black,
        1f - v0 * 0.5f to Color.Black.copy(alpha = 0.55f),
        1f to Color.Transparent,
        startY = t, endY = t + h
    )
    drawIntoCanvas { it.saveLayer(Rect(l, t, l + w, t + h), Paint()) }
    drawRect(across, Offset(l, t), Size(w, h))
    drawRect(down, Offset(l, t), Size(w, h), blendMode = BlendMode.DstIn)
    drawIntoCanvas { it.restore() }
}

fun Modifier.wordPool(alpha: Float, padStart: Dp = 48.dp, padEnd: Dp = 48.dp, padY: Dp = 28.dp, colour: Color = Color(0xFF020814)): Modifier =
    wordPool({ alpha }, padStart, padEnd, padY, colour)
