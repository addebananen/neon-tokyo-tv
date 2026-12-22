package com.lumera.app.launcher

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.nativeCanvas
import kotlin.math.hypot

/**
 * Neon Tokyo OS, the old set's way to wake ("Old TV" in the theme picker's Wake tab): a point of
 * light in the middle of the dark glass draws out into a bright line across it, the line opens
 * top and bottom into the picture, Home comes up overexposed with the set's lines over it and
 * settles as the set warms, and the greeting stands in the corner in an old set's green letters.
 * About two and a half seconds; a key brings it to an end at once.
 *
 * [night] is the colour the TV went dark on (the sleep cover's), so the first frame is no change.
 */
@Composable
internal fun CrtWake(
    tag: String,
    skip: Boolean,
    night: Color,
    onDone: () -> Unit,
    held: Float? = null
) {
    val clock = remember { Animatable(0f) }
    val paint = remember { crtPaint() }
    LaunchedEffect(Unit) {
        // The CI's picture: one moment held for a few seconds (the emulator draws too few frames to catch one)
        if (held != null) {
            clock.snapTo(held.coerceIn(0f, 1f))
            kotlinx.coroutines.delay(8000)
            onDone()
            return@LaunchedEffect
        }
        com.lumera.app.os.OsSounds.play(com.lumera.app.os.OsSounds.Kind.On)
        clock.animateTo(1f, tween(CRT_MS, easing = LinearEasing))
        onDone()
    }
    // A key: what is left runs in a quarter of a second
    LaunchedEffect(skip) {
        if (!skip || clock.value >= 1f) return@LaunchedEffect
        clock.animateTo(1f, tween(240, easing = LinearEasing))
        onDone()
    }
    Canvas(Modifier.fillMaxSize()) { crtFrame(clock.value, night, tag, paint) }
}

/** The whole wake in ms (the picture is open after a third of it; the rest is it settling). */
internal const val CRT_MS = 2600

/** The paint the greeting is written in: a bold fixed-width face, as an old set's on-screen letters. */
internal fun crtPaint() = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
    typeface = android.graphics.Typeface.create(android.graphics.Typeface.MONOSPACE, android.graphics.Typeface.BOLD)
    letterSpacing = 0.08f
}

private fun span(t: Float, from: Float, to: Float) = ((t - from) / (to - from)).coerceIn(0f, 1f)
private fun smooth(x: Float) = x * x * (3f - 2f * x)

/**
 * One moment [t] (0 to 1) of the old set waking, over whatever is drawn under it: the dark glass
 * round the opening, the point and the line of light, the picture's glare, its lines and dark
 * corners, and [tag] in the corner ([osd]: the letters' height as a share of the screen's).
 * Shared by the wake itself and its card in the theme picker.
 */
internal fun DrawScope.crtFrame(t: Float, night: Color, tag: String?, paint: android.graphics.Paint?, osd: Float = 0.034f) {
    val w = size.width
    val h = size.height
    val cx = w / 2f
    val cy = h / 2f
    // (in shares of the screen, so a card in the picker draws the same set small)
    val unit = h / 540f
    val dot = span(t, 0f, 0.07f)
    val line = span(t, 0.05f, 0.17f)
    val open = span(t, 0.17f, 0.32f)
    val settle = span(t, 0.3f, 0.78f)
    val thick = 1.6f * unit
    // The opening the picture shows through: a line drawn out from the middle, then opened top and bottom
    val halfW = cx * (1f - (1f - line) * (1f - line) * (1f - line))
    val halfH = thick / 2f + (cy - thick / 2f) * smooth(open)
    if (open < 1f) {
        drawRect(night, Offset.Zero, Size(w, (cy - halfH).coerceAtLeast(0f)))
        drawRect(night, Offset(0f, cy + halfH), Size(w, (h - cy - halfH).coerceAtLeast(0f)))
        if (halfW < cx) {
            drawRect(night, Offset(0f, cy - halfH), Size(cx - halfW, halfH * 2f))
            drawRect(night, Offset(cx + halfW, cy - halfH), Size(cx - halfW, halfH * 2f))
        }
    }
    // The point of light the set starts from, gone into the line as it draws out
    val point = dot * (1f - line)
    if (point > 0f) {
        val r = 26f * unit
        drawCircle(
            Brush.radialGradient(
                0f to Color(0xFFF6FBFF).copy(alpha = point),
                0.16f to Color(0xFFCFE6FF).copy(alpha = 0.55f * point),
                1f to Color.Transparent,
                center = Offset(cx, cy),
                radius = r
            ),
            r,
            Offset(cx, cy)
        )
    }
    // The line of light, white hot in its own glow, until it opens
    if (line > 0f && open < 1f) {
        val glow = (1f - open) * line
        val band = 14f * unit
        drawRect(
            Brush.verticalGradient(
                0f to Color.Transparent,
                0.5f to Color(0xFFBFDFFF).copy(alpha = 0.45f * glow),
                1f to Color.Transparent,
                startY = cy - halfH - band,
                endY = cy + halfH + band
            ),
            Offset(cx - halfW, cy - halfH - band),
            Size(halfW * 2f, halfH * 2f + band * 2f)
        )
        if (open <= 0f) drawRect(Color(0xFFF4F9FF), Offset(cx - halfW, cy - halfH), Size(halfW * 2f, halfH * 2f))
    }
    if (open <= 0f) return
    val top = cy - halfH
    val tall = halfH * 2f
    // The picture's glare as it opens, settling as the set warms
    val glare = ((1f - smooth(open)) * 0.85f + 0.22f * (1f - settle)).coerceIn(0f, 1f)
    if (glare > 0.005f) drawRect(Color(0xFFF2F7FF).copy(alpha = glare), Offset(0f, top), Size(w, tall))
    // the opening's two bright edges while it moves
    if (open < 1f) {
        val edge = (1f - open) * 0.9f
        val band = 10f * unit
        for (y in floatArrayOf(top, cy + halfH)) drawRect(
            Brush.verticalGradient(
                0f to Color.Transparent,
                0.5f to Color(0xFFEAF4FF).copy(alpha = edge),
                1f to Color.Transparent,
                startY = y - band,
                endY = y + band
            ),
            Offset(0f, y - band),
            Size(w, band * 2f)
        )
    }
    // The set's lines, and its corners darker, both gone once it has warmed
    val lines = (1f - settle) * 0.3f
    if (lines > 0.01f) {
        val step = 3f * unit
        val dark = Color.Black.copy(alpha = lines)
        var y = top
        while (y < top + tall) {
            drawRect(dark, Offset(0f, y), Size(w, unit))
            y += step
        }
    }
    val corners = (1f - settle) * 0.75f
    if (corners > 0.01f) drawRect(
        Brush.radialGradient(
            0f to Color.Transparent,
            0.62f to Color.Transparent,
            1f to Color.Black.copy(alpha = corners),
            center = Offset(cx, cy),
            radius = hypot(cx, cy)
        ),
        Offset(0f, top),
        Size(w, tall)
    )
    // The greeting in the corner, as an old set says its channel: in as the picture opens, out at the end
    val said = span(t, 0.3f, 0.36f) * (1f - span(t, 0.86f, 1f))
    if (tag != null && paint != null && said > 0f) {
        // (it flickers once as it comes, as such letters did)
        val flicker = if (t in 0.33f..0.345f) 0.35f else 1f
        val a = said * flicker
        paint.textSize = h * osd
        paint.color = android.graphics.Color.argb((a * 240).toInt(), 156, 255, 176)
        paint.setShadowLayer(h * osd * 0.45f, 0f, 0f, android.graphics.Color.argb((a * 200).toInt(), 60, 255, 120))
        drawContext.canvas.nativeCanvas.drawText(tag, w * 0.065f, h * 0.1f + h * osd, paint)
    }
}
