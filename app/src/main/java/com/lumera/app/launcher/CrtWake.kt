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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.graphics.nativeCanvas
import kotlin.math.hypot

/**
 * Neon Tokyo OS, the old set's way to wake ("Old TV" in the theme picker's Wake tab): a point of
 * light in the middle of the dark glass draws out into a bright line across it, the line opens
 * top and bottom into the picture, the wallpaper comes up overexposed with the set's lines and dark
 * rounded corners over it and settles as the set warms, the greeting standing alone in the corner
 * in an old set's green letters; Home's clock and rows come up once the letters have gone (round
 * t1: the greeting stood over the clock). About three seconds; a key brings it to an end at once.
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
    // (the weather under the greeting, as the tide's wake says it: round t3 found the old set's
    // greeting the only one without it)
    val context = androidx.compose.ui.platform.LocalContext.current
    val weather = remember { runCatching { wakeWeatherLine(context) }.getOrNull() }
    // Home's own things wait under the set's picture and come up once the greeting has gone,
    // as the tide holds them (see TideVeil)
    LaunchedEffect(Unit) {
        snapshotFlow { clock.value }.collect { t ->
            val k = span(t, CRT_UI_FROM, 1f)
            TideVeil.amount.floatValue = 1f - smooth(k)
        }
    }
    DisposableEffect(Unit) { onDispose { TideVeil.amount.floatValue = 0f } }
    LaunchedEffect(Unit) {
        // The CI's picture: one moment held for a few seconds (the emulator draws too few frames to catch one)
        if (held != null) {
            clock.snapTo(held.coerceIn(0f, 1f))
            kotlinx.coroutines.delay(11000)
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
    Canvas(Modifier.fillMaxSize()) { crtFrame(clock.value, night, tag, paint, second = weather) }
}

/** The whole wake in ms (the picture is open after a third of it; the rest is it settling). */
internal const val CRT_MS = 3000

/** Where Home's clock and rows start to come up (the greeting has gone by then). */
private const val CRT_UI_FROM = 0.8f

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
internal fun DrawScope.crtFrame(t: Float, night: Color, tag: String?, paint: android.graphics.Paint?, osd: Float = 0.058f, second: String? = null) {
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
    // (the opening rounded at its ends and corners as a tube's face is, from the first line on:
    // round t2 found the band square-ended, its corners only coming once it had settled)
    if (open < 1f) {
        val rr = minOf(halfH, h * 0.11f)
        val dark = Path().apply {
            fillType = PathFillType.EvenOdd
            addRect(Rect(0f, 0f, w, h))
            addRoundRect(RoundRect(cx - halfW, cy - halfH, cx + halfW, cy + halfH, CornerRadius(minOf(rr * 1.5f, halfW), rr)))
        }
        drawPath(dark, night)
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
    // The line of light, white hot in its own glow, until it opens: brightest in the middle and
    // thinning out to its ends (round t1: its glow ended in a hard box at both sides)
    if (line > 0f && open < 1f && halfW > 0.5f) {
        val glow = (1f - open) * line
        val band = 16f * unit + halfH
        val reach = halfW * 1.04f
        withTransform({ scale(reach / band, 1f, Offset(cx, cy)) }) {
            drawCircle(
                Brush.radialGradient(
                    0f to Color(0xFFCFE6FF).copy(alpha = 0.55f * glow),
                    0.35f to Color(0xFFBFDFFF).copy(alpha = 0.28f * glow),
                    1f to Color.Transparent,
                    center = Offset(cx, cy),
                    radius = band
                ),
                band,
                Offset(cx, cy)
            )
        }
        if (open <= 0f) drawRect(
            Brush.horizontalGradient(
                0f to Color(0x00F4F9FF),
                0.18f to Color(0xB3F4F9FF),
                0.5f to Color(0xFFF8FBFF),
                0.82f to Color(0xB3F4F9FF),
                1f to Color(0x00F4F9FF),
                startX = cx - halfW,
                endX = cx + halfW
            ),
            Offset(cx - halfW, cy - halfH),
            Size(halfW * 2f, halfH * 2f)
        )
    }
    if (open <= 0f) return
    val top = cy - halfH
    val tall = halfH * 2f
    // The picture's glare as it opens, settling as the set warms
    // (held to a little over half: round t2 found the opening band a washed-out white slab)
    val glare = ((1f - smooth(open)) * 0.5f + 0.16f * (1f - settle)).coerceIn(0f, 0.58f)
    if (glare > 0.005f) {
        val rr = minOf(halfH, h * 0.11f)
        drawRoundRect(Color(0xFFF2F7FF).copy(alpha = glare), Offset(0f, top), Size(w, tall), CornerRadius(rr * 1.5f, rr))
    }
    // The opening's own shape, its ends rounded as the tube's face is: the set's lines, its darker
    // edges and the two rails are drawn inside it only (round t4: the lines and the dark edges ran
    // as a box past the rounded ends, black slabs against the night either side)
    val rrOpen = minOf(halfH, h * 0.11f)
    val rxOpen = minOf(rrOpen * 1.5f, halfW)
    val opening = Path().apply { addRoundRect(RoundRect(cx - halfW, top, cx + halfW, top + tall, CornerRadius(rxOpen, rrOpen))) }
    // the opening's two bright edges while it moves
    // (only along the straight of the opening, fading out where its rounded corners begin: round
    // t3 read rails running edge to edge as a rectangle, round t4 their square ends standing a
    // little outside the band; now a fine line on the edge and a soft one inside it)
    if (open < 1f) {
        val edge = (1f - open) * 0.9f
        val from = cx - halfW + rxOpen
        val run = (halfW - rxOpen) * 2f
        if (run > 1f) {
            val fade = (minOf(24f * unit, run / 2f) / run).coerceIn(0.001f, 0.5f)
            val bright = Color(0xFFEAF4FF)
            val rail = Brush.horizontalGradient(
                0f to bright.copy(alpha = 0f), fade to bright, (1f - fade) to bright, 1f to bright.copy(alpha = 0f),
                startX = from, endX = from + run
            )
            val fine = 1.4f * unit
            val soft = 8f * unit
            clipPath(opening) {
                drawRect(rail, Offset(from, top), Size(run, fine), alpha = edge)
                drawRect(rail, Offset(from, top), Size(run, soft), alpha = edge * 0.28f)
                drawRect(rail, Offset(from, top + tall - fine), Size(run, fine), alpha = edge)
                drawRect(rail, Offset(from, top + tall - soft), Size(run, soft), alpha = edge * 0.28f)
            }
        }
    }
    // The set's lines, and its corners darker, both gone once it has warmed
    val lines = (1f - settle) * 0.3f
    if (lines > 0.01f) clipPath(opening) {
        val step = 3f * unit
        val dark = Color.Black.copy(alpha = lines)
        var y = top
        while (y < top + tall) {
            drawRect(dark, Offset(0f, y), Size(w, unit))
            y += step
        }
    }
    // dark towards the edges, and the tube's rounded corners black (round t1: the corners did not read)
    val corners = 1f - smooth(settle)
    if (corners > 0.01f) {
        clipPath(opening) { drawRect(
            Brush.radialGradient(
                0f to Color.Transparent,
                0.5f to Color.Transparent,
                0.82f to Color.Black.copy(alpha = 0.5f * corners),
                1f to Color.Black.copy(alpha = 0.9f * corners),
                center = Offset(cx, cy),
                radius = hypot(cx, cy)
            ),
            Offset(0f, top),
            Size(w, tall)
        ) }
    }
    // The set round the tube: solid to the curve with a hair of light on its inner edge, for as long
    // as the set speaks; then the curve opens out past the screen's corners and the picture is Home's
    // (critic t11: the corners thinned as the set warmed, the wallpaper showing outside its glass)
    val away = smooth(span(t, 0.7f, 0.84f))
    if (away < 1f) {
        val r = h * 0.11f * (1f - away)
        val tube = Path().apply {
            fillType = PathFillType.EvenOdd
            addRect(Rect(0f, top, w, top + tall))
            addRoundRect(RoundRect(0f, 0f, w, h, CornerRadius(r * 1.5f, r)))
        }
        clipRect(0f, top, w, top + tall) {
            drawPath(tube, Color(0xFF05070C))
            drawRoundRect(Color(0xFFBFD8FF).copy(alpha = 0.22f * open * (1f - away)), Offset(unit * 0.5f, unit * 0.5f), Size(w - unit, h - unit), CornerRadius(r * 1.5f, r), style = androidx.compose.ui.graphics.drawscope.Stroke(unit))
        }
    }
    // The greeting in the corner, as an old set says its channel: in as the picture opens, out at the end
    val said = span(t, 0.3f, 0.36f) * (1f - span(t, 0.7f, 0.8f))
    if (tag != null && paint != null && said > 0f) {
        // (it flickers once as it comes, as such letters did)
        val flicker = if (t in 0.33f..0.345f) 0.35f else 1f
        val a = said * flicker
        paint.textSize = h * osd
        // (a soft pool of the set's dark glass under the letters, so the green reads on a bright
        // picture too: round t7 measured about 2:1 over the light shaft, on the card and full size)
        run {
            val tw = paint.measureText(tag)
            val c = Offset(w * 0.075f + tw / 2f, h * 0.065f + h * osd * (if (second != null) 0.95f else 0.65f))
            val r = tw * 0.75f + h * osd
            val sy = (h * osd * (if (second != null) 2.6f else 1.9f)) / r
            withTransform({ scale(1f, sy, c) }) {
                drawCircle(Brush.radialGradient(0f to Color.Black.copy(alpha = 0.6f * a), 0.6f to Color.Black.copy(alpha = 0.34f * a), 1f to Color.Transparent, center = c, radius = r), r, c)
            }
        }
        paint.color = android.graphics.Color.argb((a * 240).toInt(), 156, 255, 176)
        paint.setShadowLayer(h * osd * 0.45f, 0f, 0f, android.graphics.Color.argb((a * 200).toInt(), 60, 255, 120))
        // (alone at the top left: Home's clock comes up there only once the letters have gone)
        // (larger and further in, round t2: the letters were 16 px of 720 and hugged the corner)
        drawContext.canvas.nativeCanvas.drawText(tag, w * 0.075f, h * 0.065f + h * osd, paint)
        // its second line, smaller, as a set's channel line has the programme under it
        if (second != null) {
            val big = paint.textSize
            paint.textSize = big * 0.62f
            paint.color = android.graphics.Color.argb((a * 200).toInt(), 156, 255, 176)
            drawContext.canvas.nativeCanvas.drawText(second, w * 0.075f, h * 0.065f + h * osd + big * 1.1f, paint)
            paint.textSize = big
        }
    }
}

/**
 * The old set's card in the theme picker drawn as a set: fine lines across its picture, the glass
 * darker towards its rounded edges, a soft sheen on the curved glass, a dark bezel round it (round
 * t5: the card read as any picture with green letters, not as a TV).
 */
/**
 * Under the old set's card's letters (drawn before them): its top a little darker, where the green
 * greeting stands (round t8 read it at about 2:1 on the bright film behind).
 */
internal fun DrawScope.crtCardShade() {
    drawRect(Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.46f), 0.38f to Color.Black.copy(alpha = 0.14f), 0.5f to Color.Transparent, endY = size.height))
}

internal fun DrawScope.crtCardGlass() {
    val w = size.width
    val h = size.height
    val step = maxOf(2f, h / 90f)
    var y = 0f
    while (y < h) {
        drawRect(Color.Black.copy(alpha = 0.16f), Offset(0f, y), Size(w, step * 0.45f))
        y += step
    }
    drawRect(
        Brush.radialGradient(
            0f to Color.Transparent, 0.62f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.6f),
            center = Offset(w / 2f, h / 2f), radius = hypot(w / 2f, h / 2f)
        )
    )
    drawOval(
        Brush.linearGradient(0f to Color.White.copy(alpha = 0.16f), 1f to Color.Transparent, start = Offset(w * 0.05f, 0f), end = Offset(w * 0.4f, h * 0.45f)),
        topLeft = Offset(-w * 0.08f, -h * 0.28f), size = Size(w * 0.78f, h * 0.72f)
    )
    val r = h * 0.15f
    val bezel = Path().apply {
        fillType = PathFillType.EvenOdd
        addRect(Rect(0f, 0f, w, h))
        addRoundRect(RoundRect(w * 0.035f, h * 0.055f, w * 0.965f, h * 0.945f, CornerRadius(r * 1.4f, r)))
    }
    drawPath(bezel, Color(0xFF0A0D13))
}
