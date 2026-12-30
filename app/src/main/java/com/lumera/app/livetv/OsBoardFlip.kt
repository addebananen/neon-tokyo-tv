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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.lumera.app.os.NeonOs
import com.lumera.app.os.OsAccess

/**
 * Neon Tokyo OS: the guide turns its times as the departure board at Shinjuku does. Right moves
 * the time line on, and every row's flaps fall over from the old hour to the new, in a wave from
 * the left; opened, or with another group, the board falls into place from blank (whole-OS critic
 * round 62: the guide was any TV's). The first flap falls in the frame of the press, all of it is
 * over in a third of a second, and pressed again before that the board is simply there.
 */
internal object OsBoard {
    /** How wide one flap is: a quarter of a half hour, whatever the programme. */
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
 * This row of the board: whenever [key] changes, what is drawn in here falls over to its new side.
 * [row] tells how far down it stands (its wave starts that much later). [arrives]: made while the
 * board opens, it falls into place from blank.
 */
@Composable
internal fun Modifier.osBoardFlip(key: Any, row: () -> Int, arrives: () -> Boolean = { false }): Modifier {
    if (!NeonOs.active) return this
    val a = rememberGraphicsLayer()
    val b = rememberGraphicsLayer()
    val at = remember { Animatable(1f) }
    val sides = remember { BoardSides(key, a, b).also { if (arrives()) it.turn(key, busy = false) } }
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
        flaps((if (sides.begun) p * OsBoard.ALL_MS else 0f).coerceAtLeast(24f), sides.was, now, row())
    }
}

private fun DrawScope.flaps(ms: Float, was: GraphicsLayer?, now: GraphicsLayer, row: Int) {
    val w = OsBoard.FLAP.toPx()
    val h = size.height
    val mid = h / 2f
    // (what stands out over the row's edges, the now line's ends, is cut while it turns)
    fun side(layer: GraphicsLayer?, x: Float, top: Float, bottom: Float) {
        if (layer == null || bottom - top < 0.5f) return
        clipRect(x, top, (x + w).coerceAtMost(size.width), bottom) { drawLayer(layer) }
    }
    var i = 0
    var x = 0f
    while (x < size.width) {
        val p = OsBoard.at(ms, i, row)
        when {
            p <= 0f -> side(was, x, 0f, h)
            p >= 1f -> side(now, x, 0f, h)
            else -> {
                val tall = mid * OsBoard.half(p)
                val falling = p < 0.5f
                // the half that falls: the old one's top tipping over, then the new one's foot landing
                val flap = if (falling) was else now
                val top = if (falling) mid - tall else mid
                val bottom = if (falling) mid else mid + tall
                // (the plates are glass: what the flap covers is left out, never drawn through it)
                if (falling) { side(now, x, 0f, top); side(was, x, mid, h) } else { side(now, x, 0f, mid); side(was, x, bottom, h) }
                if (flap != null && tall > 0.5f) {
                    withTransform({
                        clipRect(x, top, (x + w).coerceAtMost(size.width), bottom)
                        scale(1f, OsBoard.half(p).coerceAtLeast(0.01f), pivot = Offset(x, mid))
                    }) { drawLayer(flap) }
                    // the light goes off it as it turns from you
                    clipRect(x, top, (x + w).coerceAtMost(size.width), bottom) {
                        drawRect(Color.Black.copy(alpha = 0.34f * (1f - OsBoard.half(p))))
                    }
                }
                // its hinge
                drawLine(Color.Black.copy(alpha = 0.4f), Offset(x + 1f, mid), Offset((x + w - 1f).coerceAtMost(size.width), mid), strokeWidth = 1.dp.toPx())
            }
        }
        x += w
        i++
    }
}
