package com.lumera.app.launcher

import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.res.ResourcesCompat
import com.lumera.app.R
import kotlin.math.hypot
import kotlin.math.max

/**
 * The tide's quieter line: the weather outside in Home's own words and form ("8° RAIN" as Today's
 * "8° Rain", round t1: "6° · CLOUDY" here beside the clock face's "6° Cloudy"), when Today has
 * heard it in the last few hours; else null.
 */
internal fun wakeWeatherLine(context: android.content.Context): String? =
    HomeWeather.last(context)
        ?.takeIf { System.currentTimeMillis() - it.at in 0..3 * 3_600_000L }
        ?.let { w ->
            val degrees = if (w.celsius < 0) "\u2212${-w.celsius}°" else "${w.celsius}°"
            "$degrees  ${HomeWeather.words(w.kind, w.day).uppercase()}"
        }

/**
 * Neon Tokyo OS, the calm way the TV wakes ("Rising tide" in the theme picker's Wake tab): the
 * night it went off on holds a moment with the greeting in small letters, then opens from the
 * middle as a ring of light spreading on water, Home coming up inside it (on Deep Blue the sea
 * itself rings out from the same point). About two seconds; a key brings it to an end at once.
 *
 * [night] is the colour the TV went dark on (the sleep cover's), so the first frame is no change.
 */
@Composable
internal fun TideWake(
    tag: String,
    skip: Boolean,
    night: Color,
    onRing: (x: Float, y: Float) -> Unit,
    onDone: () -> Unit,
    held: Float? = null,
    /** A quieter line under the greeting (the weather outside, "8°  ·  DRIZZLE"), or null. */
    line: String? = null
) {
    val context = LocalContext.current
    val clock = remember { Animatable(0f) }
    val faces = remember {
        runCatching { ResourcesCompat.getFont(context, R.font.outfit_medium) }.getOrNull() to
            runCatching { ResourcesCompat.getFont(context, R.font.neon_jp) }.getOrNull()
    }
    // Where it opens from, once the screen is measured; the words as outlines, once (see greetingPath)
    val at = remember { floatArrayOf(Float.NaN, Float.NaN) }
    val words = remember { arrayOfNulls<android.graphics.Path>(2) }
    val wordPaint = remember { android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG) }
    // Home's own things wait under the night and come up on the water once the ring has passed
    // them by, rather than being cut across by its edge (see TideVeil)
    LaunchedEffect(Unit) {
        snapshotFlow { clock.value }.collect { t ->
            val k = ((ringOf(t) - VEIL_FROM) / (VEIL_TO - VEIL_FROM)).coerceIn(0f, 1f)
            TideVeil.amount.floatValue = 1f - k * k * (3f - 2f * k)
        }
    }
    DisposableEffect(Unit) { onDispose { TideVeil.amount.floatValue = 0f } }
    LaunchedEffect(Unit) {
        // The CI's picture: one moment held for a few seconds (the emulator draws too few frames to catch one)
        if (held != null) {
            clock.snapTo(held * END)
            kotlinx.coroutines.delay(12000)
            onDone()
            return@LaunchedEffect
        }
        // the hold, then the ring
        clock.animateTo(HOLD, tween((HOLD * 1000).toInt(), easing = LinearEasing))
        com.lumera.app.os.OsSounds.play(com.lumera.app.os.OsSounds.Kind.Open)
        if (!at[0].isNaN()) onRing(at[0], at[1])
        clock.animateTo(END, tween(((END - HOLD) * 1000).toInt(), easing = LinearEasing))
        onDone()
    }
    // A key: what is left runs in a quarter of a second
    LaunchedEffect(skip) {
        if (!skip || clock.value >= END) return@LaunchedEffect
        clock.animateTo(END, tween(260, easing = LinearEasing))
        onDone()
    }
    Canvas(Modifier.fillMaxSize()) {
        val t = clock.value
        // (on the girl herself, a little right of the middle: critic t10 read her as misplaced in the ring)
        val c = Offset(size.width * 0.525f, size.height * 0.45f)
        at[0] = c.x; at[1] = c.y
        val far = farthest(c)
        // a narrow edge, nearly night right to the ring, so Home doesn't show through outside it
        val feather = size.height * 0.09f
        // the opening: slow to start, quick through the middle, easing out at the corners
        val u = ringOf(t)
        val open = u * u * (3f - 2f * u)
        val r = open * (far + feather)
        if (open < 1f) {
            val inner = ((r - feather) / (far + feather)).coerceIn(0f, 1f)
            val outer = (r / (far + feather)).coerceIn(inner + 0.0001f, 1f)
            drawRect(
                Brush.radialGradient(
                    0f to Color.Transparent,
                    inner to Color.Transparent,
                    (inner + outer) / 2f to night.copy(alpha = 0.9f),
                    outer to night,
                    1f to night,
                    center = c,
                    radius = far + feather
                )
            )
        }
        // the ring of light at the water's edge: one fine line in its own soft glow
        if (u > 0f && u < 1f) {
            val fade = (1f - u) * kotlin.math.min(1f, u * 8f)
            val edge = (r - feather * 0.5f).coerceAtLeast(1f)
            // (a soft band that fades both ways from the line: round 20 read a flat-edged wide
            // stroke as a grey watch bezel)
            // (round 50: the line alone still read as a scope's rim: a wider band of light carries
            // the edge, the line in it only a glint)
            val w = size.height * 0.055f
            val R = edge + w
            drawCircle(
                Brush.radialGradient(
                    0f to Color.Transparent,
                    ((edge - w) / R).coerceAtLeast(0f) to Color.Transparent,
                    // (brighter since round 45: at 0.2 the glow was lost and the line alone read as a
                    // grey hairline round a porthole)
                    ((edge - w * 0.5f) / R).coerceAtLeast(0f) to Color(0xFF6FE3FF).copy(alpha = 0.1f * fade),
                    ((edge - w * 0.15f) / R).coerceAtLeast(0f) to Color(0xFF8FEBFF).copy(alpha = 0.3f * fade),
                    (edge / R) to Color(0xFFBFF3FF).copy(alpha = 0.4f * fade),
                    ((edge + w * 0.2f) / R) to Color(0xFF6FE3FF).copy(alpha = 0.16f * fade),
                    ((edge + w * 0.6f) / R) to Color(0xFF6FE3FF).copy(alpha = 0.04f * fade),
                    1f to Color.Transparent,
                    center = c,
                    radius = R
                ),
                R,
                c
            )
            // (round 51: the fine line in it still read as a marble's outline: the band alone
            // carries the edge now, brightest at the water's edge)
        }
        // a point of light where it will open, gathering during the hold
        val glint = (t / HOLD).coerceIn(0f, 1f) * (1f - u).let { it * it }
        if (glint > 0f) {
            drawCircle(
                Brush.radialGradient(
                    0f to Color(0xFFEAFBFF).copy(alpha = 0.9f * glint),
                    0.18f to Color(0xFF8FE9FF).copy(alpha = 0.35f * glint),
                    1f to Color.Transparent,
                    center = c,
                    radius = size.height * 0.09f
                ),
                size.height * 0.09f,
                c
            )
            // and its light lying along the water, a long low shimmer through it, so it reads as
            // light on the sea and not a point on the glass (round t5: "a stuck pixel")
            scale(scaleX = 5.5f, scaleY = 0.3f, pivot = c) {
                drawCircle(
                    Brush.radialGradient(
                        0f to Color(0xFFBFF3FF).copy(alpha = 0.34f * glint),
                        0.45f to Color(0xFF6FE3FF).copy(alpha = 0.12f * glint),
                        1f to Color.Transparent,
                        center = c,
                        radius = size.height * 0.07f
                    ),
                    size.height * 0.07f,
                    c
                )
            }
        }
        // the greeting under the light: in with the hold, out as the ring passes it
        val shown = ((t - 0.08f) / 0.4f).coerceIn(0f, 1f) * (1f - ((t - HOLD - 0.15f) / 0.45f).coerceIn(0f, 1f))
        if (shown > 0f) {
            val path = words[0] ?: greetingPath(tag, size.width / 2f, c.y + size.height * 0.12f, size.height * GREETING_PX, faces.first, faces.second).also { words[0] = it }
            wordPaint.color = android.graphics.Color.argb((shown * 235).toInt(), 236, 248, 255)
            wordPaint.setShadowLayer(size.height * 0.017f, 0f, 0f, android.graphics.Color.argb((shown * 160).toInt(), 60, 200, 255))
            drawContext.canvas.nativeCanvas.drawPath(path, wordPaint)
            if (line != null) {
                val under = words[1] ?: linePath(line, size.width / 2f, c.y + size.height * 0.188f, size.height * LINE_PX, faces.first).also { words[1] = it }
                wordPaint.color = android.graphics.Color.argb((shown * 175).toInt(), 236, 248, 255)
                wordPaint.setShadowLayer(size.height * 0.012f, 0f, 0f, android.graphics.Color.argb((shown * 90).toInt(), 60, 200, 255))
                drawContext.canvas.nativeCanvas.drawPath(under, wordPaint)
            }
        }
    }
}

// The greeting and the line under it, as shares of the screen's height: still small and quiet,
// but read from the sofa (round 29: at 1.9 % the greeting was about 11 px caps on a 720p frame)
// (round 52: at 2.6 % the greeting's capitals stood about 12 px tall on a 720p frame; round 66: at 3.1 % still very small)
private const val GREETING_PX = 0.043f
private const val LINE_PX = 0.03f

private const val HOLD = 0.7f
private const val END = 2.6f
// Home's rows come up as the ring goes from a little over half way to most of the way out
private const val VEIL_FROM = 0.62f
private const val VEIL_TO = 0.92f

/** How far the ring has gone out at [t] seconds (0 through the hold, 1 a moment before the end). */
private fun ringOf(t: Float): Float = ((t - HOLD) / (END - HOLD - 0.12f)).coerceIn(0f, 1f)

/**
 * While the rising tide wake plays, how much of Home's own things (rows, clock, buttons and their
 * glass) are held back under it: all of them through the hold, so the ring opens on the sea alone,
 * then none as it reaches the corners. Home reads it into its entrance (NeonHomeScreen shown()).
 */
internal object TideVeil {
    val amount = mutableFloatStateOf(0f)
}

private fun DrawScope.farthest(c: Offset): Float =
    max(max(hypot(c.x, c.y), hypot(size.width - c.x, c.y)), max(hypot(c.x, size.height - c.y), hypot(size.width - c.x, size.height - c.y)))

/**
 * "ネオン東京 · GOOD MORNING" as one outline, the Japanese close and the Latin tracked wide, centred
 * on [cx] by its ink (outlines, not text: some GPUs' text drawing lands a line off its measure).
 */
private fun greetingPath(tag: String, cx: Float, y: Float, px: Float, latin: android.graphics.Typeface?, jp: android.graphics.Typeface?): android.graphics.Path {
    val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { textSize = px }
    val out = android.graphics.Path()
    val one = android.graphics.Path()
    var x = 0f
    for ((s, face, em) in listOf(Triple("ネオン東京", jp, 0.12f), Triple("  ·  ", latin, 0.12f), Triple(tag, latin, 0.34f))) {
        p.typeface = face ?: latin
        for (ch in s) {
            val str = ch.toString()
            p.getTextPath(str, 0, str.length, x, y, one)
            out.addPath(one)
            x += p.measureText(str) + px * em
        }
    }
    val box = android.graphics.RectF()
    @Suppress("DEPRECATION") out.computeBounds(box, true)
    out.offset(cx - box.centerX(), 0f)
    return out
}

/** One line of Latin capitals tracked wide, as an outline centred on [cx] by its ink. */
private fun linePath(text: String, cx: Float, y: Float, px: Float, face: android.graphics.Typeface?): android.graphics.Path {
    val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { textSize = px; typeface = face }
    val out = android.graphics.Path()
    val one = android.graphics.Path()
    var x = 0f
    for ((i, ch) in text.withIndex()) {
        val str = ch.toString()
        p.getTextPath(str, 0, str.length, x, y, one)
        out.addPath(one)
        // (the capitals tracked wide; a number kept with its degree sign and its own figures, and
        // a space only a little wider: round 35 read "8 °  ·  DRIZZLE" spread apart)
        val next = text.getOrNull(i + 1)
        val track = when {
            ch == ' ' -> px * 0.1f
            next == '\u00B0' || (ch.isDigit() && next?.isDigit() == true) -> px * 0.04f
            else -> px * 0.3f
        }
        x += p.measureText(str) + track
    }
    val box = android.graphics.RectF()
    @Suppress("DEPRECATION") out.computeBounds(box, true)
    out.offset(cx - box.centerX(), 0f)
    return out
}
