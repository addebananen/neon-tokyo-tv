package com.lumera.app.ui.motion

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.lumera.app.os.NeonOs

/**
 * Neon Tokyo OS: posters that have scrolled past a row's start melt away before the side menu
 * instead of standing cut off beside it (critic 2026-12-17, "ghost posters under the rail").
 *
 * Only the strip left of [opaqueAt] goes through a layer, a layer as small as that strip, so the
 * rest of the row draws as before and a focused card's lift and glow are never clipped above or
 * below. Nothing at all changes outside the OS.
 */
fun Modifier.osLeadingFade(clearUntil: Dp, opaqueAt: Dp, tail: Dp = 0.dp): Modifier =
    if (!NeonOs.active) this else drawWithContent {
        val from = clearUntil.toPx()
        val to = opaqueAt.toPx().coerceAtLeast(from + 1f)
        // A [tail] left of [clearUntil] keeps a trace of what is there (at most 5 %): a card's glow
        // runs on out and dies away there instead of stopping in a straight edge, while a poster
        // scrolled past stays all but gone
        val start = from - tail.toPx()
        val reach = 96.dp.toPx()
        val top = -reach
        val bottom = size.height + reach
        // The row as before, right of the strip
        clipRect(to, top, size.width + reach, bottom) { this@drawWithContent.drawContent() }
        // The strip, faded from nothing at [from] to all at [to]
        drawContext.canvas.saveLayer(Rect(start, top, to, bottom), Paint())
        clipRect(start, top, to, bottom) { this@drawWithContent.drawContent() }
        val at = if (to > start) (from - start) / (to - start) else 0f
        drawRect(
            if (at > 0f) Brush.horizontalGradient(0f to Color.Transparent, at to Color.Black.copy(alpha = 0.05f), 1f to Color.Black, startX = start, endX = to)
            else Brush.horizontalGradient(0f to Color.Transparent, 1f to Color.Black, startX = from, endX = to),
            topLeft = Offset(start, top),
            size = Size(to - start, bottom - top),
            blendMode = BlendMode.DstIn,
        )
        drawContext.canvas.restore()
    }

/**
 * Neon Tokyo OS: a scrolled list melts into the top of the screen over [height] instead of
 * running its titles up to the edge; while [on] is false (at the top) it draws as before.
 */
fun Modifier.osTopFade(height: Dp, clear: Float = 0.3f, on: () -> Boolean): Modifier =
    if (!NeonOs.active) this else drawWithContent {
        if (!on()) { drawContent(); return@drawWithContent }
        val h = height.toPx().coerceAtMost(size.height)
        val reach = 96.dp.toPx()
        clipRect(-reach, h, size.width + reach, size.height + reach) { this@drawWithContent.drawContent() }
        drawContext.canvas.saveLayer(Rect(-reach, 0f, size.width + reach, h), Paint())
        clipRect(-reach, 0f, size.width + reach, h) { this@drawWithContent.drawContent() }
        drawRect(
            // Nothing in the top third (the TV's overscan), then the rows come in
            Brush.verticalGradient(0f to Color.Transparent, clear to Color.Transparent, 1f to Color.Black, startY = 0f, endY = h),
            topLeft = Offset(-reach, 0f),
            size = Size(size.width + 2 * reach, h),
            blendMode = BlendMode.DstIn,
        )
        drawContext.canvas.restore()
    }

/**
 * Neon Tokyo OS: a row that runs on past its right edge fades out over [width] instead of a hard
 * cut. The fade eases (most of a card's words have gone before the last stretch) and is over
 * [clear] before the edge, so nothing reaches the screen's edge to be cut by it (round 25: a
 * straight fade to the very edge still read as a card cut off, words legible up to it).
 */
fun Modifier.osTrailingFade(width: Dp, clear: Dp = 0.dp, on: () -> Boolean = { true }): Modifier =
    if (!NeonOs.active) this else drawWithContent {
        // (none with Increase contrast on: a card half faded at the edge is a card half unreadable,
        // round 34 read "Pai…" there at almost the night's own colour)
        if (!on() || com.lumera.app.os.OsAccess.contrast) { drawContent(); return@drawWithContent }
        val w = width.toPx().coerceAtMost(size.width)
        val from = size.width - w
        val end = (size.width - clear.toPx()).coerceAtLeast(from + 1f)
        val reach = 96.dp.toPx()
        clipRect(-reach, -reach, from, size.height + reach) { this@drawWithContent.drawContent() }
        drawContext.canvas.saveLayer(Rect(from, -reach, end, size.height + reach), Paint())
        clipRect(from, -reach, end, size.height + reach) { this@drawWithContent.drawContent() }
        drawRect(
            Brush.horizontalGradient(
                // Gone well before the end of the stretch (round 39 still saw a step at x 1248:
                // a tenth of the card was left where the layer stopped), easing out to nothing
                0f to Color.Black,
                0.25f to Color.Black.copy(alpha = 0.64f),
                0.5f to Color.Black.copy(alpha = 0.24f),
                0.7f to Color.Black.copy(alpha = 0.05f),
                0.82f to Color.Transparent,
                1f to Color.Transparent,
                startX = from, endX = end
            ),
            topLeft = Offset(from, -reach),
            size = Size(end - from, size.height + 2 * reach),
            blendMode = BlendMode.DstIn,
        )
        drawContext.canvas.restore()
    }

/** Neon Tokyo OS: a list that runs on past its foot fades out over [height] instead of a hard cut. */
fun Modifier.osBottomFade(
    height: Dp,
    clearFoot: Dp = 0.dp,
    /** Where the fade starts and where it has gone, in px from the top, in place of [height]. */
    band: () -> Pair<Float, Float>? = { null },
    // (last: the callers pass it as their trailing lambda)
    on: () -> Boolean = { true }
): Modifier =
    if (!NeonOs.active) this else drawWithContent {
        if (!on()) { drawContent(); return@drawWithContent }
        val own = band()?.takeIf { (a, b) -> a >= 0f && b > a && a < size.height }
        val h = own?.let { size.height - it.first } ?: height.toPx().coerceAtMost(size.height)
        val from = size.height - h
        // (gone [clearFoot] before the foot, so a mark drawn there, the "more" chevron, stands on
        // nothing: on the last line's faded words it read as part of them, critic film round 29)
        val end = own?.second?.coerceAtMost(size.height) ?: (size.height - clearFoot.toPx()).coerceAtLeast(from + 1f)
        val reach = 96.dp.toPx()
        clipRect(-reach, -reach, size.width + reach, from) { this@drawWithContent.drawContent() }
        drawContext.canvas.saveLayer(Rect(-reach, from, size.width + reach, size.height), Paint())
        clipRect(-reach, from, size.width + reach, size.height) { this@drawWithContent.drawContent() }
        drawRect(
            Brush.verticalGradient(0f to Color.Black, 1f to Color.Transparent, startY = from, endY = end),
            topLeft = Offset(-reach, from),
            size = Size(size.width + 2 * reach, h),
            blendMode = BlendMode.DstIn,
        )
        drawContext.canvas.restore()
    }

/**
 * Neon Tokyo OS: a small chevron at a scrolling card's foot, in its middle, while more lies below
 * it: a fade alone that fell on a gap between lines read as the card's own padding (critic film
 * round 25: the channel menu and Picture & sound looked to end where they went on).
 */
/**
 * Neon Tokyo OS: an up chevron at a scrolled list's top right, the [osMoreBelow] cue's twin: the
 * foot said more was below, the top said nothing of what had gone up (critic film round 34).
 */
fun Modifier.osMoreAbove(on: () -> Boolean): Modifier =
    if (!NeonOs.active) this else drawWithContent {
        drawContent()
        if (!on()) return@drawWithContent
        val w = 12.dp.toPx()
        val h = 5.dp.toPx()
        val cx = size.width - 22.dp.toPx()
        val y0 = 6.dp.toPx()
        val ink = Color.White.copy(alpha = 0.5f)
        val stroke = 2.dp.toPx()
        drawLine(ink, Offset(cx - w / 2f, y0 + h), Offset(cx, y0), strokeWidth = stroke, cap = androidx.compose.ui.graphics.StrokeCap.Round)
        drawLine(ink, Offset(cx + w / 2f, y0 + h), Offset(cx, y0), strokeWidth = stroke, cap = androidx.compose.ui.graphics.StrokeCap.Round)
    }

fun Modifier.osMoreBelow(on: () -> Boolean): Modifier =
    if (!NeonOs.active) this else drawWithContent {
        drawContent()
        if (!on()) return@drawWithContent
        // (the up cue's twin, at the same right end and size: one centred at the foot and one at
        // the head's right end read as two kinds of cue, critic film round 37)
        val w = 12.dp.toPx()
        val h = 5.dp.toPx()
        val cx = size.width - 22.dp.toPx()
        val y0 = size.height - 10.dp.toPx() - h
        val ink = Color.White.copy(alpha = 0.5f)
        val stroke = 2.dp.toPx()
        drawLine(ink, Offset(cx - w / 2f, y0), Offset(cx, y0 + h), strokeWidth = stroke, cap = androidx.compose.ui.graphics.StrokeCap.Round)
        drawLine(ink, Offset(cx + w / 2f, y0), Offset(cx, y0 + h), strokeWidth = stroke, cap = androidx.compose.ui.graphics.StrokeCap.Round)
    }
