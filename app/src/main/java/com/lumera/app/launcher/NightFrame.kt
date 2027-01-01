package com.lumera.app.launcher

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateOffsetAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp

/**
 * Neon Tokyo OS: the night Home's words stand on over a picture: one even side of it, from the top
 * of the screen to its foot, instead of a pool behind each word (round 61: soft black blots behind
 * the tabs and "Today" on a bright sky; the shelf's words on the rabbit's face). The picture's
 * subject stands clear between the sides.
 */
internal object NightFrame {
    val Night = Color(0xFF061022)

    /** Where a side has faded to this much of its depth, from the screen's edge (0) inwards (1): smooth, no line to see. */
    private val Fall = arrayOf(0f to 1f, 0.34f to 0.93f, 0.55f to 0.68f, 0.75f to 0.33f, 0.9f to 0.09f, 1f to 0f)

    fun left(size: Size, depth: Float, reach: Float, colour: Color = Night): Brush = Brush.horizontalGradient(
        *Fall.map { (at, of) -> at to colour.copy(alpha = depth * of) }.toTypedArray(), startX = 0f, endX = size.width * reach
    )

    fun right(size: Size, depth: Float, reach: Float, colour: Color = Night): Brush = Brush.horizontalGradient(
        *Fall.map { (at, of) -> at to colour.copy(alpha = depth * of) }.toTypedArray(), startX = size.width, endX = size.width * (1f - reach)
    )
}

internal fun DrawScope.nightLeft(depth: Float, reach: Float, colour: Color = NightFrame.Night) {
    if (depth > 0.01f) drawRect(NightFrame.left(size, depth.coerceAtMost(1f), reach, colour), size = Size(size.width * reach, size.height))
}

internal fun DrawScope.nightRight(depth: Float, reach: Float, colour: Color = NightFrame.Night) {
    if (depth > 0.01f) drawRect(
        NightFrame.right(size, depth.coerceAtMost(1f), reach, colour),
        topLeft = Offset(size.width * (1f - reach), 0f), size = Size(size.width * reach, size.height)
    )
}

/**
 * Neon Tokyo OS: how far a shelf's picture steps to the left, so what it is about stands between
 * the clock and the shelf's words and under neither.
 */
internal object ShelfAim {
    /** The furthest it goes, of the screen's width: its right end is under the words' night by then. */
    const val MOST = 0.2f

    /**
     * [busy]: how much there is to see in each upright strip of the picture, left to right (edges
     * and strong colour, in its upper half). The step that leaves most of it in the open middle
     * ([OPEN]); the shortest of those as good.
     */
    fun step(busy: FloatArray): Float {
        val all = busy.sum()
        if (busy.size < 8 || all <= 0f) return MOST / 2f
        var best = 0f
        var most = -1f
        for (i in 0..STEPS) {
            val step = MOST * i / STEPS
            var seen = 0f
            busy.forEachIndexed { x, b -> if ((x + 0.5f) / busy.size - step in OPEN) seen += b }
            val worth = seen / all - 0.05f * i / STEPS
            if (worth > most + 1e-4f) { most = worth; best = step }
        }
        return best
    }

    /** The open middle: right of the clock and the tabs under it, left of the words (h13: faces behind "All apps" and "Games"). */
    private val OPEN = 0.33f..0.58f
    private const val STEPS = 10
}

/**
 * Neon Tokyo OS: the light of the tile in focus on the water under it, as a neon sign lies in a wet
 * street at night: broken into short strokes that spread and fade away downwards. It takes the
 * app's own colour and glides after the focus; the strokes slide over each other as it goes, and
 * nothing moves (and no frame is asked for) while the focus rests.
 */
internal object NeonWater {
    class Stroke(val y: Float, val wide: Float, val aside: Float, val light: Float)

    /** The strokes from the tile's foot (0) to the end of the light (1): each a little lower, thinner in light and further astray. */
    val strokes: List<Stroke> = List(COUNT) { i ->
        val y = (i + 0.5f) / COUNT
        // (a fixed scatter: the same water every time)
        val a = ((i * 37 + 11) % 17) / 16f
        val b = ((i * 53 + 5) % 19) / 18f
        Stroke(y, (0.86f - 0.42f * y) * (0.55f + 0.45f * a), (b - 0.5f) * (0.1f + 0.34f * y), (1f - y) * (1f - y) * (0.6f + 0.4f * b))
    }

    /** How far stroke [i] has slid, of the tile's width, with the light's middle [at] tile widths along: back at the same place whenever the light is. */
    fun sway(i: Int, at: Float): Float = kotlin.math.sin(at * 6.2832f * (0.5f + 0.13f * (i % 4)) + i * 1.7f) * 0.05f * strokes[i].y

    private const val COUNT = 11
}

@Composable
internal fun NeonWaterLight(spot: () -> Spot?, spotOn: () -> Boolean, lower: () -> Float = { 0f }, /** How much open water lies under the tile: none where cards stand, and the light is a glow alone there. */ open: () -> Float = { 1f }, ignite: () -> Float) {
    // (read here, so a move of the focus redraws this alone and not all of Home)
    val target = spot() ?: return
    // (another window over Home has the focus: its tiles are not lit either)
    val on = spotOn() && androidx.compose.ui.platform.LocalWindowInfo.current.isWindowFocused
    val follow = spring<Offset>(dampingRatio = 0.9f, stiffness = 520f)
    val foot by animateOffsetAsState(Offset(target.bounds.center.x, target.bounds.bottom), follow, label = "WaterSpot")
    val width by animateFloatAsState(target.bounds.width, spring(dampingRatio = 0.9f, stiffness = 520f), label = "WaterWidth")
    val colour by animateColorAsState(target.color, tween(180), label = "WaterColour")
    val strength by animateFloatAsState(if (on) 1f else 0f, tween(if (on) 160 else 320), label = "WaterOn")
    Spacer(
        Modifier.fillMaxSize().graphicsLayer().drawBehind {
            val a = strength * ignite()
            val w = width
            if (a <= 0.01f || w <= 0f) return@drawBehind
            val top = foot.y + lower() + 4.dp.toPx()
            val depth = minOf(108.dp.toPx(), size.height - top)
            if (depth <= 8.dp.toPx()) return@drawBehind
            // The light lying on the water, squashed flat, and its strokes
            val glow = Offset(foot.x, top)
            val r = w * 0.78f
            scale(scaleX = 1f, scaleY = depth * 0.8f / r, pivot = glow) {
                drawCircle(
                    Brush.radialGradient(0f to colour.copy(alpha = 0.26f), 0.5f to colour.copy(alpha = 0.1f), 1f to Color.Transparent, center = glow, radius = r),
                    radius = r, center = glow, alpha = a
                )
            }
            val bright = lerp(colour, Color.White, 0.22f)
            val thick = depth / NeonWater.strokes.size * 0.42f
            // (over the cards under the row the strokes lay as striped bars, and a stroke with an edge is a
            // bar on the water too: each has soft edges now, t15)
            val clear = open()
            if (clear > 0.01f) NeonWater.strokes.forEachIndexed { i, s ->
                val sw = w * s.wide
                val x = foot.x + w * (s.aside + NeonWater.sway(i, foot.x / w)) - sw / 2f
                // (three flat bars in each other, so the edge is soft. Squashed circles of light did it too, and
                // the software-drawn emulator stood two minutes in a frame with eleven of them, run 1129)
                for (k in 1..3) {
                    val t = thick * 0.66f * k
                    drawRoundRect(
                        Brush.horizontalGradient(listOf(Color.Transparent, bright.copy(alpha = 0.13f * s.light), Color.Transparent), startX = x, endX = x + sw),
                        topLeft = Offset(x, top + depth * s.y - t / 2f), size = Size(sw, t), cornerRadius = CornerRadius(t / 2f), alpha = a * clear
                    )
                }
            }
        }
    )
}
