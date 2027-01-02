package com.lumera.app.dojo

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import kotlin.math.roundToInt
import com.lumera.app.os.OsAccess
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.Alignment
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.remember
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.width
import com.lumera.app.R
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

// (the OS's own upright face: the leaning arcade letters were the least grown-up thing in it, round 63)
internal val Display = FontFamily(Font(R.font.outfit_semibold, FontWeight.SemiBold))
internal val Heavy = FontFamily(Font(R.font.outfit_semibold, FontWeight.SemiBold))
internal val Text = FontFamily(Font(R.font.outfit_medium, FontWeight.Medium))

internal val Night = Color(0xFF050B18)
internal val Deep = Color(0xFF0B1A33)
internal val Ink = Color(0xFF07101F)
internal val Cyan = Color(0xFF39C4FF)
internal val Pink = Color(0xFFFF5FA2)
internal val Gold = Color(0xFFFFD43B)
internal val Mint = Color(0xFF4CD07D)
internal val Amber = Color(0xFFFFB340)
internal val Soft = Color.White.copy(alpha = 0.72f)
internal val Faint = Color.White.copy(alpha = 0.42f)

/** How a hit was judged, its word and colour. */
internal enum class Judge(val word: String, val color: Color, val points: Int) {
    Perfect("Spot on", Color(0xFF7DF9FF), 100),
    Great("Tight", Color(0xFF63E6BE), 80),
    Good("Close", Color(0xFFFFD43B), 50),
    Nice("Right", Color(0xFF63E6BE), 80),
    Miss("Missed", Color(0xFFFF6B8B), 0),
    Wrong("Wrong note", Color(0xFFFF6B8B), 25),
}

@Composable
internal fun Say(
    text: String,
    size: TextUnit,
    modifier: Modifier = Modifier,
    color: Color = Color.White,
    font: FontFamily = Text,
    align: TextAlign = TextAlign.Start,
    glow: Color? = null,
    lines: Int = 1,
    spacing: TextUnit = TextUnit.Unspecified,
) {
    // (dark words, on a white plate in focus, carry no shadow: it would smear them)
    val dark = glow == null && (color.red + color.green + color.blue) / 3f < 0.45f && color.alpha > 0.5f
    BasicText(
        text, modifier, maxLines = lines,
        // (the display words glow past their own measure: clipped to it, a big C ended in a
        // straight cut, round 16)
        overflow = if (font === Display) TextOverflow.Visible else TextOverflow.Ellipsis,
        style = TextStyle(
            color = color, fontSize = size, fontFamily = font, textAlign = align, letterSpacing = spacing,
            lineHeight = if (lines > 1) size * 1.3f else TextUnit.Unspecified,
            shadow = when {
                glow != null -> Shadow(glow.copy(alpha = 0.8f), Offset.Zero, 22f)
                dark -> null
                else -> Shadow(Color.Black.copy(alpha = 0.5f), Offset(0f, 2f), 8f)
            }
        )
    )
}

/**
 * The Dojo's night: deep blue, two slow lights drifting in the skill's colour, and a neon floor
 * of lines running to the horizon (drawn, never a picture, so it is sharp at 4K).
 * At 4K every full-screen redraw costs the GPU a lot, so the sky (the gradient and its lights)
 * redraws only when its lights have moved a step of about two pixels, some ten times a second,
 * and the running floor is its own layer over the bottom third. Reduce motion stills both.
 *
 * In a lesson the floor is the player's own way: [walk] is how many lines they have come, a step
 * for each beat of a groove (its [bars]' first beats brighter) or each right note, and [heat]
 * (0..1, the run of right notes) turns it from the skill's colour to gold.
 */
@Composable
internal fun DojoBackdrop(accent: Color, modifier: Modifier = Modifier, walk: (() -> Float)? = null, bars: Boolean = false, heat: () -> Float = { 0f }, place: () -> Float? = { null }) {
    val still = OsAccess.still
    val t = rememberInfiniteTransition(label = "DojoSky")
    val drift = t.animateFloat(0f, 1f, infiniteRepeatable(tween(24_000, easing = LinearEasing), RepeatMode.Reverse), label = "DojoDrift")
    val run = t.animateFloat(0f, 1f, infiniteRepeatable(tween(6_000, easing = LinearEasing)), label = "DojoFloor")
    val step = remember { derivedStateOf { (drift.value * 240f).roundToInt() } }
    Box(modifier.fillMaxSize()) {
        Spacer(Modifier.fillMaxSize().drawWithCache {
            val w = size.width
            val h = size.height
            val sky = Brush.verticalGradient(listOf(Night, Deep, Color(0xFF0E1230)))
            val fade = Brush.verticalGradient(listOf(Color.Transparent, Night.copy(alpha = 0.7f)), startY = h * 0.65f, endY = h)
            onDrawBehind {
                val d = if (still) 0.5f else step.value / 240f
                drawRect(sky)
                val a = Offset(w * (0.15f + 0.1f * d), h * 0.25f)
                drawCircle(Brush.radialGradient(listOf(accent.copy(alpha = 0.22f), Color.Transparent), a, w * 0.45f), w * 0.45f, a)
                val b = Offset(w * (0.85f - 0.12f * d), h * 0.7f)
                drawCircle(Brush.radialGradient(listOf(Pink.copy(alpha = 0.13f), Color.Transparent), b, w * 0.4f), w * 0.4f, b)
                drawRect(fade)
            }
        })
        // the floor (from the horizon at 70 % of the height down): each note played sends a wave over it
        DojoFloor(accent, Modifier.fillMaxWidth().fillMaxHeight(0.3f).align(Alignment.BottomCenter), { run.value }, walk, bars, heat, place)
    }
}

/**
 * What the remote's keys do here, at the foot of the Dojo's pages, in the OS's own keycaps (each page said it its own way, in a sentence, or not at all: round 65).
 */
@Composable
internal fun DojoKeys(vararg keys: Pair<String, String>, modifier: Modifier = Modifier) {
    androidx.compose.material3.ProvideTextStyle(TextStyle(fontFamily = Text)) {
        androidx.compose.foundation.layout.Row(modifier, verticalAlignment = Alignment.CenterVertically) {
            keys.forEachIndexed { i, (key, what) ->
                if (i > 0) Spacer(Modifier.width(18.dp))
                com.lumera.app.os.OsKeyHint(key, what, small = true)
            }
        }
    }
}

/** A flat in the OS's own hand, its foot at [at]: as heavy as the letter beside it. */
internal fun DrawScope.flatSign(at: Offset, h: Float, color: Color) {
    val p = androidx.compose.ui.graphics.Path().apply {
        moveTo(at.x, at.y - h); lineTo(at.x, at.y)
        cubicTo(at.x + 0.30f * h, at.y - 0.14f * h, at.x + 0.50f * h, at.y - 0.34f * h, at.x + 0.36f * h, at.y - 0.47f * h)
        cubicTo(at.x + 0.26f * h, at.y - 0.55f * h, at.x + 0.10f * h, at.y - 0.46f * h, at.x, at.y - 0.34f * h)
    }
    drawPath(p, color, style = Stroke(0.145f * h, cap = androidx.compose.ui.graphics.StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round))
}

/** A note by its name, large or small: "low D" with its word small before it, a flat drawn as heavy as the letter. */
@Composable
internal fun NoteName(name: String, size: TextUnit, color: Color = Color.White, glow: Color? = null, font: FontFamily = Display) {
    val low = name.startsWith("low ")
    val n = name.removePrefix("low ")
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (low) Say("low ", size * 0.38f, color = color, font = font)
        Say(n.replace("♭", ""), size, font = font, color = color, glow = glow)
        if ("♭" in n) Spacer(Modifier.padding(start = with(androidx.compose.ui.platform.LocalDensity.current) { (size * 0.08f).toDp() }).size(with(androidx.compose.ui.platform.LocalDensity.current) { (size * 0.40f).toDp() }, with(androidx.compose.ui.platform.LocalDensity.current) { (size * 1.2f).toDp() }).drawBehind {
            val h = size.toPx() * 0.72f
            flatSign(Offset(h * 0.07f, this.size.height / 2f + size.toPx() * 0.34f), h, color)
        })
    }
}

/**
 * The OS's focus round a card: a white line on its edge, over a soft shadow. (A line in each skill's
 * colour made the focus blue on one card and pink on the next, round 65; a band of it outside the
 * white was a second frame, round 21.)
 */
internal fun DrawScope.focusRim(lit: Float, corner: Float) {
    if (lit <= 0f) return
    // (within the gap to what stands beside it: wider, its shade lay over the next one)
    for (i in 1..5) {
        val out = i * 1.8.dp.toPx()
        val round = corner + out
        drawRoundRect(Color.Black.copy(alpha = 0.10f * lit), Offset(-out, -out + 2.dp.toPx()), Size(size.width + 2 * out, size.height + 2 * out), CornerRadius(round), style = Stroke(4.dp.toPx()))
    }
    drawRoundRect(Color.White.copy(alpha = lit), Offset(-1.5.dp.toPx(), -1.5.dp.toPx()), Size(size.width + 3.dp.toPx(), size.height + 3.dp.toPx()), CornerRadius(corner + 1.5.dp.toPx()), style = Stroke(3.dp.toPx()))
}

/** Mother-of-pearl: what a level gives, one to three. */
internal val PearlTone = Color(0xFFF0E6F4)

/**
 * A level's reward: a dot of mother-of-pearl, as they are set into a bass's own neck. Won, it sits
 * in the wood with its shifting light; before that there is the hole drilled for it. They were five-
 * pointed stars, which could stand in any learning app; these belong to the instrument.
 * [onPlate] 1 on a white plate, where it needs a darker edge.
 */
internal fun DrawScope.pearl(c: Offset, r: Float, won: Boolean, onPlate: Float = 0f, alpha: Float = 1f) {
    val top = c.y - r; val foot = c.y + r
    // (both lie in the wood: the hole's edge throws its shadow in from above and catches the light below)
    fun edge(dark: Float, light: Float) = drawCircle(
        Brush.verticalGradient(0f to Color.Black.copy(alpha = dark), 0.5f to Color.Black.copy(alpha = dark * 0.35f), 0.72f to Color.White.copy(alpha = light * 0.3f), 1f to Color.White.copy(alpha = light), startY = top, endY = foot),
        r * 0.94f, c, alpha = alpha, style = Stroke((r * 0.13f).coerceAtLeast(1f))
    )
    if (!won) {
        drawCircle(lerp(Color.Black.copy(alpha = 0.5f), Color.Black.copy(alpha = 0.14f), onPlate), r, c, alpha = alpha)
        edge(0.55f * (1f - 0.5f * onPlate), 0.42f)
        if (onPlate < 1f) drawCircle(Color.White.copy(alpha = 0.26f * (1f - onPlate)), r, c, alpha = alpha, style = Stroke((r * 0.07f).coerceAtLeast(1f)))
        if (onPlate > 0f) drawCircle(Color(0xFF0B0D12).copy(alpha = 0.3f * onPlate), r, c, alpha = alpha, style = Stroke((r * 0.07f).coerceAtLeast(1f)))
        return
    }
    // (flat, and never one colour: uneven patches of cream, rose, green and violet, each its own way)
    drawCircle(Color(0xFFF4ECE2), r, c, alpha = alpha)
    val p = Path().apply { addOval(androidx.compose.ui.geometry.Rect(c, r)) }
    clipPath(p) {
        for ((x, y, w, k) in PATCHES) {
            val at = c + Offset(x * r, y * r)
            drawCircle(Brush.radialGradient(listOf(SHELL[k], SHELL[k].copy(alpha = 0f)), at, w * r), w * r, at, alpha = alpha)
        }
    }
    edge(0.42f, 0.7f)
    if (onPlate > 0f) drawCircle(Color(0xFF4C4258).copy(alpha = 0.7f * onPlate), r, c, alpha = alpha, style = Stroke((r * 0.08f).coerceAtLeast(1f)))
}
private class Patch(val x: Float, val y: Float, val wide: Float, val colour: Int) { operator fun component1() = x; operator fun component2() = y; operator fun component3() = wide; operator fun component4() = colour }
private val PATCHES = listOf(Patch(-0.62f, -0.28f, 0.95f, 0), Patch(0.58f, 0.05f, 0.8f, 1), Patch(-0.15f, 0.72f, 0.75f, 2), Patch(0.28f, -0.62f, 0.55f, 3), Patch(0.05f, 0.1f, 0.4f, 3))
private val SHELL = listOf(Color(0xCCF2B9CC), Color(0xCC9ED9CC), Color(0xB3BFB2EA), Color(0xD9FFFEF8))

/** A level's pearls, [lit] of [of]. */
@Composable
internal fun Pearls(lit: Int, modifier: Modifier, of: Int = 3, onPlate: Float = 0f) {
    Box(modifier.drawBehind {
        val r = size.height / 2f
        val gap = (size.width - of * 2 * r) / (of - 1).coerceAtLeast(1)
        for (i in 0 until of) {
            val c = Offset(r + i * (2 * r + gap), r)
            pearl(c, r * 0.92f, i < lit, onPlate)
        }
    })
}

/**
 * The skills' marks, drawn as neon lines on a 100 by 100 grid in the style of the OS's icons:
 * a tuner's needle, a target on the neck, a drum, a wave coming back, the neck, chord blocks,
 * stairs, stacked dots, an ear.
 */
internal fun DrawScope.skillMark(id: String, color: Color, glow: Boolean = true) {
    val k = size.minDimension / 100f
    val ox = (size.width - 100 * k) / 2f
    val oy = (size.height - 100 * k) / 2f
    fun o(x: Float, y: Float) = Offset(ox + x * k, oy + y * k)
    val strokes = ArrayList<(Float, Color) -> Unit>()
    fun line(x0: Float, y0: Float, x1: Float, y1: Float) = strokes.add { w, c -> drawLine(c, o(x0, y0), o(x1, y1), w, StrokeCap.Round) }
    fun circle(x: Float, y: Float, r: Float) = strokes.add { w, c -> drawCircle(c, r * k, o(x, y), style = Stroke(w)) }
    fun dot(x: Float, y: Float, r: Float) = strokes.add { _, c -> drawCircle(c, r * k, o(x, y)) }
    fun arc(x: Float, y: Float, r: Float, from: Float, sweep: Float) = strokes.add { w, c ->
        drawArc(c, from, sweep, false, o(x - r, y - r), Size(2 * r * k, 2 * r * k), style = Stroke(w, cap = StrokeCap.Round))
    }
    when (id) {
        "tune" -> { arc(50f, 62f, 34f, 200f, 140f); line(50f, 62f, 66f, 34f); dot(50f, 62f, 5f); line(22f, 78f, 78f, 78f) }
        // two pulses, the click's and the pluck's, lined up on one beat
        "sync" -> {
            line(12f, 38f, 40f, 38f); line(40f, 38f, 50f, 18f); line(50f, 18f, 60f, 38f); line(60f, 38f, 88f, 38f)
            line(12f, 70f, 40f, 70f); line(40f, 70f, 50f, 50f); line(50f, 50f, 60f, 70f); line(60f, 70f, 88f, 70f)
            dot(50f, 86f, 4f)
        }
        "notes" -> { for (s in 0 until 4) line(14f, 30f + s * 13f, 86f, 30f + s * 13f); line(40f, 24f, 40f, 75f); line(62f, 24f, 62f, 75f); circle(51f, 49.5f, 11f); dot(51f, 49.5f, 4f) }
        "groove" -> { arc(50f, 50f, 30f, 0f, 360f); line(50f, 50f, 50f, 26f); line(50f, 50f, 68f, 58f); dot(50f, 50f, 4f); line(50f, 12f, 50f, 18f) }
        "echo" -> { arc(30f, 50f, 12f, -60f, 120f); arc(30f, 50f, 24f, -55f, 110f); arc(30f, 50f, 36f, -50f, 100f); dot(24f, 50f, 5f) }
        "neck" -> { line(10f, 36f, 90f, 36f); line(10f, 46f, 90f, 46f); line(10f, 56f, 90f, 56f); line(10f, 66f, 90f, 66f); for (f in 0 until 5) line(18f + f * 17f, 30f, 18f + f * 17f, 72f); dot(52f, 51f, 3.5f); dot(86f, 41f, 3f); dot(86f, 61f, 3f) }
        "roots" -> { for (i in 0 until 4) { line(16f + i * 20f, 30f, 16f + i * 20f, 70f) }; dot(26f, 62f, 5f); dot(46f, 48f, 5f); dot(66f, 56f, 5f); line(12f, 78f, 88f, 78f) }
        "scales" -> { line(16f, 80f, 32f, 80f); line(32f, 80f, 32f, 66f); line(32f, 66f, 48f, 66f); line(48f, 66f, 48f, 52f); line(48f, 52f, 64f, 52f); line(64f, 52f, 64f, 38f); line(64f, 38f, 80f, 38f); line(80f, 38f, 80f, 22f); dot(86f, 18f, 4f) }
        "arps" -> { circle(30f, 72f, 9f); circle(50f, 50f, 9f); circle(70f, 28f, 9f); line(36f, 66f, 44f, 56f); line(56f, 44f, 64f, 34f) }
        "ear" -> { arc(52f, 44f, 22f, 160f, 250f); line(60f, 62f, 50f, 80f); arc(46f, 80f, 6f, 0f, 180f); arc(52f, 44f, 10f, 180f, 200f) }
        else -> circle(50f, 50f, 30f)
    }
    if (glow) for (s in strokes) s(10f * k, color.copy(alpha = 0.22f))
    for (s in strokes) s(4.5f * k, color)
}

/** A round progress line, 0..1 from the top, clockwise. */
internal fun DrawScope.ring(center: Offset, r: Float, w: Float, value: Float, color: Color) {
    drawCircle(Color.White.copy(alpha = 0.1f), r, center, style = Stroke(w))
    if (value > 0f) drawArc(color, -90f, 360f * value.coerceIn(0f, 1f), false, Offset(center.x - r, center.y - r), Size(2 * r, 2 * r), style = Stroke(w, cap = StrokeCap.Round))
}

/** A rounded bar filled to [value]. */
internal fun DrawScope.bar(value: Float, color: Color, back: Color = Color.White.copy(alpha = 0.12f)) {
    val r = CornerRadius(size.height / 2f)
    drawRoundRect(back, cornerRadius = r)
    if (value > 0f) drawRoundRect(Brush.horizontalGradient(listOf(color.copy(alpha = 0.7f), color)), size = Size(size.width * value.coerceIn(0f, 1f), size.height), cornerRadius = r)
}
