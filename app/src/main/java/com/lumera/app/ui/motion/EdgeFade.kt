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
fun Modifier.osLeadingFade(clearUntil: Dp, opaqueAt: Dp): Modifier =
    if (!NeonOs.active) this else drawWithContent {
        val from = clearUntil.toPx()
        val to = opaqueAt.toPx().coerceAtLeast(from + 1f)
        val reach = 96.dp.toPx()
        val top = -reach
        val bottom = size.height + reach
        // The row as before, right of the strip
        clipRect(to, top, size.width + reach, bottom) { this@drawWithContent.drawContent() }
        // The strip, faded from nothing at [from] to all at [to]
        drawContext.canvas.saveLayer(Rect(from, top, to, bottom), Paint())
        clipRect(from, top, to, bottom) { this@drawWithContent.drawContent() }
        drawRect(
            Brush.horizontalGradient(0f to Color.Transparent, 1f to Color.Black, startX = from, endX = to),
            topLeft = Offset(from, top),
            size = Size(to - from, bottom - top),
            blendMode = BlendMode.DstIn,
        )
        drawContext.canvas.restore()
    }
