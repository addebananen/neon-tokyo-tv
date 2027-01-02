package com.lumera.app.ui.details

import androidx.compose.ui.graphics.lerp
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.lumera.app.os.NeonOs
import com.lumera.app.ui.components.NeonPalette
import kotlinx.coroutines.flow.collectLatest

/**
 * Neon Tokyo OS: a wait anywhere in the film app and its player, the same thin tube with a light
 * running through it as under a title whose source is being found: white rings still turned in the
 * player, the corner film and the page, two signs for one thing (critic film round 66).
 */
@Composable
internal fun OsTube(modifier: Modifier = Modifier, length: Dp = 120.dp, thick: Dp = 3.dp) {
    Box(modifier.size(width = length, height = thick * 5).osTubeWait(true, length, thick))
}

/**
 * Neon Tokyo OS: Play turns the page's lights off, sign by sign, as a street closes for the night:
 * the rows, the source, the facts, the story and last the button itself, each with a blink of its
 * tube, until the title alone is lit over a dark picture. It starts with the press, so the wait for
 * a source is part of the way into the film and not a ring over the page; a page whose source is
 * known goes straight on into the player's own dark. Nothing found: every sign comes on again.
 */
internal object OsSignsOut {
    /** All out in this long; what is left of the picture and the title goes last, with the veil. */
    // (all of them at once: the tube runs out over the page from the press, and with the buttons last
    // it ran through five of them, critic film rounds 69 and 70)
    const val OUT_MS = 120

    /** The way into the player from a page with signs: they go out where they stand, then the veil. (The player is not there before it: 330 were ninety more to wait for every film; speed critic 26.) */
    const val LEAVE_MS = 240

    /** A page with signs is in view, and whether they are out already (a source had to be found). */
    internal val here: Boolean get() = pages > 0
    // (counted: a page opened from another is there before the other has gone)
    internal var pages = 0
    @Volatile internal var allOut = false
    const val ON_MS = 200

    /** How lit the signs are once the page has gone [p] of its way to dark (0 to 1): full, a dip, nearly full again, then out. */
    fun light(p: Float): Float = when {
        p <= 0f -> 1f
        p < 0.22f -> 0.35f
        p < 0.4f -> 0.75f
        p < 1f -> 0.5f * (1f - (p - 0.4f) / 0.6f)
        else -> 0f
    }
}

/** 0 with the page lit, 1 with all but its title out: [off] while a source is found and the film opens. */
@Composable
internal fun rememberSignsOut(off: () -> Boolean): State<Float> {
    val out = remember { Animatable(0f) }
    val now by rememberUpdatedState(off)
    // (watched here, not read by the page: its press need not compose it all again)
    LaunchedEffect(Unit) {
        snapshotFlow { now() }.collectLatest { dark ->
            OsPageTop.dark = dark
            if (dark) {
                out.animateTo(1f, tween(OsSignsOut.OUT_MS, easing = LinearEasing))
                OsSignsOut.allOut = true
            } else {
                OsSignsOut.allOut = false
                if (out.value > 0f) out.animateTo(0f, tween(OsSignsOut.ON_MS))
            }
        }
    }
    DisposableEffect(Unit) {
        OsSignsOut.pages++
        OsSignsOut.allOut = false
        onDispose { OsSignsOut.pages--; OsSignsOut.allOut = false; OsPageTop.dark = false }
    }
    return out.asState()
}

/** One of the page's signs, read as it is drawn. */
internal fun Modifier.osSign(out: State<Float>): Modifier =
    if (!NeonOs.active) this else graphicsLayer { alpha = minOf(OsSignsOut.light(out.value), titleLight()) }

/**
 * The page's title: lit through the wait for a source, and gone as the film's own neon name comes up
 * in the dark behind it (two names lay over each other, critic film round 70).
 */
internal fun Modifier.osSignTitle(): Modifier =
    if (!NeonOs.active) this else graphicsLayer { alpha = titleLight() }

// (the page's words go with its title, never after it: the logo was gone over facts and buttons still lit, critic film round 72)
private fun titleLight(): Float = (1f - com.lumera.app.ui.motion.NeonMotion.veilNow / 0.38f).coerceIn(0f, 1f)

/**
 * The rows under the hero as one sign: what lies below [top] (px from the list's top, read as it is
 * drawn) goes out itself, down to [least] of its light. (Night drawn over it cut the picture behind
 * with a navy slab at the hero's foot, whole-OS critic round 62.)
 */
internal fun Modifier.osRowsOut(out: State<Float>, top: () -> Float, least: () -> Float): Modifier =
    if (!NeonOs.active) this else drawWithContent {
        val lit = OsSignsOut.light(out.value).coerceAtLeast(least())
        if (lit >= 1f) { drawContent(); return@drawWithContent }
        val from = top().coerceIn(0f, size.height)
        if (from > 0f) clipRect(bottom = from) { this@drawWithContent.drawContent() }
        if (lit > 0f && from < size.height) clipRect(top = from) {
            val canvas = drawContext.canvas
            canvas.saveLayer(Rect(0f, from, size.width, size.height), Paint().apply { alpha = lit })
            this@drawWithContent.drawContent()
            canvas.restore()
        }
    }

/**
 * The wait under the lit title: a thin dark tube with a light running through it, where the facts
 * stood. Only once the signs are out, so a source that is there at once never shows it.
 */
@Composable
internal fun Modifier.osTubeWait(waiting: Boolean, length: Dp = 240.dp, thick: Dp = 3.dp): Modifier {
    if (!NeonOs.active || !waiting) return this
    val run = rememberInfiniteTransition(label = "tubeWait")
    val at by run.animateFloat(0f, 1f, infiniteRepeatable(tween(1_100, easing = LinearEasing), RepeatMode.Restart), label = "tubeWaitAt")
    return drawBehind {
        val y = size.height / 2f
        val long = length.toPx().coerceAtMost(size.width)
        val w = thick.toPx()
        // (lit faintly all along between the runs: dark it was a grey dash over the film, critic film round 73)
        drawLine(NeonPalette.Cyan.copy(alpha = 0.09f), Offset(w, y), Offset(long, y), strokeWidth = w * 3.5f, cap = StrokeCap.Round)
        drawLine(lerp(NeonPalette.Cyan, Color.White, 0.2f).copy(alpha = 0.42f), Offset(w, y), Offset(long, y), strokeWidth = w, cap = StrokeCap.Round)
        val reach = long * 0.34f
        val mid = -reach * 0.6f + (long + 1.2f * reach) * at
        val from = (mid - reach).coerceIn(w, long)
        val to = (mid + reach).coerceIn(w, long)
        if (to > from) {
            val tube = Brush.horizontalGradient(
                listOf(Color.Transparent, NeonPalette.Cyan, Color.White, NeonPalette.Cyan, Color.Transparent), startX = mid - reach, endX = mid + reach
            )
            drawLine(tube, Offset(from, y), Offset(to, y), strokeWidth = w * 3.5f, cap = StrokeCap.Round, alpha = 0.16f)
            drawLine(tube, Offset(from, y), Offset(to, y), strokeWidth = w, cap = StrokeCap.Round)
        }
    }
}
