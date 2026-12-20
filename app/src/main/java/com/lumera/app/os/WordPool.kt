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
    // Each edge fades on a smoothstep curve over its whole feather, so no edge of the pool reads
    // as a box's side (round 48: a 3-step fade showed the pool's top and left edge over a bright sky)
    fun ramp(from: Float, to: Float, ink: (Float) -> Color): Array<Pair<Float, Color>> =
        Array(Steps.size) { i -> (from + (to - from) * Steps[i]) to ink(Ease[i]) }
    val v0 = py / h
    val across = Brush.horizontalGradient(
        *ramp(0f, s0) { colour.copy(alpha = a * it) },
        *ramp(1f, e0) { colour.copy(alpha = a * it) }.reversedArray(),
        startX = l, endX = l + w
    )
    val down = Brush.verticalGradient(
        *ramp(0f, v0) { Color.Black.copy(alpha = it) },
        *ramp(1f, 1f - v0) { Color.Black.copy(alpha = it) }.reversedArray(),
        startY = t, endY = t + h
    )
    drawIntoCanvas { it.saveLayer(Rect(l, t, l + w, t + h), Paint()) }
    drawRect(across, Offset(l, t), Size(w, h))
    drawRect(down, Offset(l, t), Size(w, h), blendMode = BlendMode.DstIn)
    drawIntoCanvas { it.restore() }
}

private val Steps = floatArrayOf(0f, 0.2f, 0.4f, 0.6f, 0.8f, 1f)

/** smoothstep at [Steps]: 0, .104, .352, .648, .896, 1 */
private val Ease = FloatArray(Steps.size) { i -> Steps[i].let { it * it * (3f - 2f * it) } }

fun Modifier.wordPool(alpha: Float, padStart: Dp = 48.dp, padEnd: Dp = 48.dp, padY: Dp = 28.dp, colour: Color = Color(0xFF020814)): Modifier =
    wordPool({ alpha }, padStart, padEnd, padY, colour)

/**
 * Neon Tokyo OS: the night a pool of words takes over a picture of colour [c]: the picture's own
 * hue, deep (value 0.18) and plainly coloured, so a pool over a pink sky is plum shade and
 * never grey smoke (round 49: a navy-black pool over a warm picture read as a haze of grey).
 */
fun poolShade(c: Color?): Color {
    if (c == null) return Color(0xFF020814)
    val hsv = FloatArray(3)
    android.graphics.Color.RGBToHSV((c.red * 255).toInt(), (c.green * 255).toInt(), (c.blue * 255).toInt(), hsv)
    if (hsv[1] < 0.12f) return Color(0xFF020814)
    // (round 50: at 0.4 and value 0.13 the pool over a pale picture came out a taupe of
    // saturation 0.18; fuller, and a little lighter, it reads as the picture's own shade)
    hsv[1] = hsv[1].coerceIn(0.55f, 0.75f)
    hsv[2] = 0.18f
    val shade = Color(android.graphics.Color.HSVToColor(hsv))
    // (round 51: a yellow or orange light made the pool mud brown; warm hues are laid over the
    // sea's night blue instead, which reads as a deep warm-tinted night, never brown)
    if (hsv[0] in 18f..80f) return androidx.compose.ui.graphics.lerp(shade, Color(0xFF0B1A3A), 0.55f)
    return shade
}
