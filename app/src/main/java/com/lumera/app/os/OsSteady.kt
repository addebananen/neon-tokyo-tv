package com.lumera.app.os

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/**
 * Neon Tokyo OS: what stands on the screen while something is on its way (Adrian, 30 December:
 * perceived latency). The rules, for every page:
 *
 * - what is there within [OsSteady.AFTER] shows no waiting at all;
 * - after that the page's own shape stands there, each thing where it will be ([osGhost]), so
 *   nothing moves when it comes; a turning ring only where nothing is known of what comes;
 * - once shown, the shape stays [OsSteady.LEAST], so it never blinks past;
 * - what is known already is written at once (the name on the card that was pressed).
 */
object OsSteady {
    /** Up to here a wait goes unseen: the press itself is still being taken in. */
    const val AFTER = 160L

    /** Something shown for less than this reads as a flash. */
    const val LEAST = 420L

    /** What comes takes the shape's place over this. */
    const val SWAP = 220
}

/** Whether the waiting shape is to be drawn for [waiting]: late to come, and never a flash. */
@Composable
fun rememberOsWait(waiting: Boolean, after: Long = OsSteady.AFTER, least: Long = OsSteady.LEAST): Boolean {
    var shown by remember { mutableStateOf(false) }
    var since by remember { mutableLongStateOf(0L) }
    LaunchedEffect(waiting) {
        if (waiting) {
            if (!shown) {
                delay(after)
                since = System.nanoTime() / 1_000_000L
                shown = true
            }
        } else if (shown) {
            val left = since + least - System.nanoTime() / 1_000_000L
            if (left > 0) delay(left)
            shown = false
        }
    }
    return shown
}

/** The slow breath every shape of a page shares, read only as they are drawn. */
@Composable
fun rememberOsBreath(): State<Float> = rememberInfiniteTransition(label = "osGhost").animateFloat(
    initialValue = 0f, targetValue = 1f,
    animationSpec = infiniteRepeatable(tween(1_300, easing = LinearEasing), RepeatMode.Reverse),
    label = "osGhostBreath"
)

/** The place of something on its way: its shape in a faint light that breathes. */
fun Modifier.osGhost(breath: State<Float>, corner: Dp = 8.dp): Modifier = drawBehind {
    // (eased in the draw: a slow start and a slow end, with nothing composed)
    val b = breath.value
    val eased = b * b * (3f - 2f * b)
    drawRoundRect(Color.White, cornerRadius = CornerRadius(corner.toPx()), alpha = 0.05f + 0.05f * eased)
}

/**
 * What came takes the place of its shape: light comes up in it over [OsSteady.SWAP], from faint
 * rather than from nothing, so the page never goes dark in between.
 */
@Composable
fun Modifier.osArrive(): Modifier {
    if (!NeonOs.active) return this
    val light = remember { Animatable(0.35f) }
    LaunchedEffect(Unit) { light.animateTo(1f, tween(OsSteady.SWAP)) }
    return graphicsLayer { alpha = light.value }
}

/** A line of words on its way, as tall as its letters. */
@Composable
fun OsGhostLine(breath: State<Float>, width: Dp, height: Dp = 12.dp, modifier: Modifier = Modifier) =
    Box(modifier.width(width).height(height).osGhost(breath, height / 2))

/** A row of [count] posters on their way, [gap] apart, with the two lines under each when [captions]. */
@Composable
fun OsGhostPosters(breath: State<Float>, count: Int = 8, gap: Dp = 24.dp, width: Dp = 120.dp, tall: Dp = 180.dp, captions: Boolean = true, modifier: Modifier = Modifier) =
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(gap)) {
        repeat(count) {
            Column(Modifier.width(width)) {
                Box(Modifier.size(width, tall).osGhost(breath, 12.dp))
                if (captions) {
                    Spacer(Modifier.height(14.dp))
                    OsGhostLine(breath, width * 0.8f, 10.dp)
                    Spacer(Modifier.height(8.dp))
                    OsGhostLine(breath, width * 0.5f, 8.dp)
                }
            }
        }
    }

/** A list of [count] rows on their way, each [tall], as a panel's choices stand. */
@Composable
fun OsGhostRows(breath: State<Float>, count: Int, tall: Dp, gap: Dp = 8.dp, corner: Dp = 14.dp, modifier: Modifier = Modifier) =
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(gap)) {
        repeat(count) { Box(Modifier.fillMaxWidth().height(tall).osGhost(breath, corner)) }
    }
