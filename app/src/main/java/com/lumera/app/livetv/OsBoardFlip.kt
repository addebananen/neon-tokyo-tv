package com.lumera.app.livetv

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.layer.CompositingStrategy
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.lumera.app.os.NeonOs
import com.lumera.app.os.OsAccess

/**
 * Neon Tokyo OS: the guide turns its times as the departure board at Shinjuku does. Right moves
 * the time line on, and every programme's flap falls over from the old hour to the new, in a wave
 * from the left (whole-OS critic round 62: the guide was any TV's). Only then: opened, or with
 * another group, it held the words back for nothing (critic film round 67). The first flap falls in the frame of the press, all of it is
 * over in a third of a second, and pressed again before that the board is simply there.
 */
internal object OsBoard {
    /** The wave's step: a flap starts [STEP_MS] later for each of these it stands from the left. */
    val FLAP: Dp = 40.dp
    /** One flap falls in this long, each starts so long after its neighbour, and after the row above. */
    const val ONE_MS = 130
    const val STEP_MS = 9
    const val ROW_MS = 12
    /** Rows further down than this start together (none stands there). */
    const val ROWS = 7
    const val ALL_MS = ONE_MS + 16 * STEP_MS + ROWS * ROW_MS

    /** Where flap [i] of row [row] is at [ms]: 0 the old side whole, 0.5 on edge, 1 the new side down. */
    fun at(ms: Float, i: Int, row: Int): Float =
        ((ms - i * STEP_MS - row.coerceIn(0, ROWS) * ROW_MS) / ONE_MS).coerceIn(0f, 1f)

    /** How tall a falling half stands at [p] (from the hinge): 1 to 0 as it tips over, then 0 to 1 as it lands. */
    fun half(p: Float): Float {
        val a = if (p < 0.5f) p * 2f else (1f - p) * 2f
        // (it falls: slow off the top, fast on edge)
        return 1f - a * a
    }
}

/** A row's two sides: what it showed when last drawn, and what it shows now. */
private class BoardSides(var key: Any, private val a: GraphicsLayer, private val b: GraphicsLayer) {
    var now = a
    var was: GraphicsLayer? = null
    var drawn = false
    var turning = false
    // (its clock has begun: until then the clock still stands at the last turn's end)
    var begun = false

    fun turn(to: Any, busy: Boolean) {
        key = to
        begun = false
        // (pressed again while it turns: straight there, a held key never waits for the board)
        if (busy || OsAccess.reduceMotion) { turning = false; was = null; return }
        was = if (drawn) now else null
        if (drawn) now = if (now === a) b else a
        turning = true
    }
}

/**
 * This row of the board: whenever [key] changes, what is drawn in here falls over to its new side,
 * one flap a cell: [cuts] says where one ends and the next begins, so no word is ever cut (flaps
 * all one width had their edges through "03:23", critic film round 67). [row] tells how far down it
 * stands (its wave starts that much later). [hinge]: its cells are plates, with a hinge across.
 */
@Composable
internal fun Modifier.osBoardFlip(key: Any, row: () -> Int, hinge: Boolean = true, cuts: Density.(width: Float) -> List<Float>): Modifier {
    if (!NeonOs.active) return this
    val a = rememberGraphicsLayer()
    val b = rememberGraphicsLayer()
    val at = remember { Animatable(1f) }
    val sides = remember { BoardSides(key, a, b) }
    // (turned as it is composed, so the very next frame is the board already falling)
    if (sides.key != key) sides.turn(key, busy = sides.turning)
    LaunchedEffect(key) {
        if (!sides.turning) { at.snapTo(1f); return@LaunchedEffect }
        try {
            at.snapTo(0f)
            sides.begun = true
            at.animateTo(1f, tween(OsBoard.ALL_MS, easing = LinearEasing))
        } finally {
            if (sides.key == key) { sides.turning = false; sides.was = null }
        }
    }
    return drawWithContent {
        val p = at.value
        val turning = sides.turning && !(sides.begun && p >= 1f)
        val now = sides.now
        now.compositingStrategy = if (turning) CompositingStrategy.Offscreen else CompositingStrategy.Auto
        now.record { this@drawWithContent.drawContent() }
        sides.drawn = true
        if (!turning) { drawLayer(now); return@drawWithContent }
        // (the first flap is on its way in the press's own frame, before the clock's first tick)
        flaps((if (sides.begun) p * OsBoard.ALL_MS else 0f).coerceAtLeast(24f), sides.was, now, row(), hinge, boardCells(size.width, cuts(size.width)))
    }
}

/** The flaps of a row [width] wide from its [cuts]: each from one cut to the next, none a sliver. */
internal fun boardCells(width: Float, cuts: List<Float>, least: Float = 12f): List<Pair<Float, Float>> {
    val edges = mutableListOf(0f)
    for (c in cuts.sorted()) if (c - edges.last() >= least && width - c >= least) edges += c
    edges += width
    return edges.zipWithNext()
}

private fun DrawScope.flaps(ms: Float, was: GraphicsLayer?, now: GraphicsLayer, row: Int, hinge: Boolean, cells: List<Pair<Float, Float>>) {
    val step = OsBoard.FLAP.toPx()
    // (the plates stand 1.5 dp in from their cell's ends: shade and hinge stay on them)
    val rim = 1.5.dp.toPx()
    val h = size.height
    val mid = h / 2f
    // (what stands out over the row's edges, the now line's ends, is cut while it turns)
    for ((x, end) in cells) {
        fun side(layer: GraphicsLayer?, top: Float, bottom: Float) {
            if (layer == null || bottom - top < 0.5f) return
            clipRect(x, top, end, bottom) { drawLayer(layer) }
        }
        val p = OsBoard.at(ms, (x / step).toInt(), row)
        when {
            p <= 0f -> side(was, 0f, h)
            p >= 1f -> side(now, 0f, h)
            else -> {
                val tall = mid * OsBoard.half(p)
                val falling = p < 0.5f
                // the half that falls: the old one's top tipping over, then the new one's foot landing
                val flap = if (falling) was else now
                val top = if (falling) mid - tall else mid
                val bottom = if (falling) mid else mid + tall
                // (the plates are glass: what the flap covers is left out, never drawn through it)
                if (falling) { side(now, 0f, top); side(was, mid, h) } else { side(now, 0f, mid); side(was, bottom, h) }
                if (flap != null && tall > 0.5f) {
                    withTransform({
                        clipRect(x, top, end, bottom)
                        scale(1f, OsBoard.half(p).coerceAtLeast(0.01f), pivot = Offset(x, mid))
                    }) { drawLayer(flap) }
                    // the light goes off it as it turns from you
                    if (hinge) clipRect(x + rim, top, end - rim, bottom) {
                        drawRect(Color.Black.copy(alpha = 0.22f * (1f - OsBoard.half(p))))
                    }
                }
                // its hinge, there only while the flap is on its way
                if (hinge) drawLine(
                    Color.Black.copy(alpha = 0.2f * (1f - OsBoard.half(p))),
                    Offset(x + rim, mid), Offset(end - rim, mid), strokeWidth = 1.dp.toPx()
                )
            }
        }
    }
}
