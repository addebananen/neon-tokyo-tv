package com.lumera.app.launcher

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import com.lumera.app.launcher.glass.DeepBlueTide
import java.util.Calendar
import kotlin.math.PI
import kotlin.math.sin

/** One beat of the day: the hour it comes (local, may pass 24) and the light it brings. */
internal class SkyBeat(val at: Double, val look: String)

/**
 * Neon Tokyo OS: the day's sky as Deep Blue reads it: sunrise and sunset, the look the sea is in
 * now, the beats to come, and how much of the moon is lit.
 */
internal class SkyDay(
    val rise: Double,
    val set: Double,
    val hour: Double,
    val look: String,
    val beats: List<SkyBeat>,
    val moon: Double,
    /** Deep Blue is on Home and follows the sun, so the looks named are the sea's own. */
    val sea: Boolean,
    /** The moon is past full: lit from the left. */
    val wanes: Boolean = false
) {
    val up get() = hour in rise..set
    /** The next beat that changes the light, today's or (after the evening) tomorrow's dawn. */
    val next: SkyBeat
        get() = beats.firstOrNull { it.at > hour && it.look != look } ?: SkyBeat(beats.first { it.look == "dawn" }.at + 24, "dawn")
    val daylightMinutes get() = ((set - rise) * 60).toInt()
}

internal object OsSky {
    fun today(millis: Long, sea: Boolean): SkyDay {
        val cal = Calendar.getInstance().apply { timeInMillis = millis }
        val tz = cal.timeZone.getOffset(millis) / 3_600_000.0
        val (rise, set) = DeepBlueTide.sunTimes(cal.get(Calendar.DAY_OF_YEAR), tz)
        val hour = cal.get(Calendar.HOUR_OF_DAY) + cal.get(Calendar.MINUTE) / 60.0
        // (the TV app's OS look plays Deep Blue as filmed: its sky is told as the sky's, not the sea's)
        val following = sea && !com.lumera.app.os.NeonOs.lite && DeepBlueTide.hold.isEmpty()
        val turn = DeepBlueTide.turn(millis)
        val dayLook = if (following) turn.dayLook else "day"
        // The night the sea will have after this evening (holiday lights, northern lights, the full moon)
        val evening = if (following) DeepBlueTide.turn(millis + ((set + 2.5 - hour) * 3_600_000).toLong()).let { if (it.f < 0.5) it.from else it.to } else "night"
        val beats = listOf(
            // (dawn named at sunrise itself: "Dawn 07:46" after "Sunrise 07:40" read wrong, round 18)
            SkyBeat(rise - 0.75, "predawn"), SkyBeat(rise, "dawn"), SkyBeat(rise + 1.2, dayLook),
            SkyBeat(set - 0.6, "golden"), SkyBeat(set + 0.35, "dusk"), SkyBeat(set + 1.4, evening)
        )
        val look = if (following) {
            if (turn.f < 0.5) turn.from else turn.to
        } else {
            (beats.lastOrNull { it.at <= hour } ?: SkyBeat(0.0, "night")).look.let { if (hour < beats.first().at) "night" else it }
        }
        return SkyDay(rise, set, hour, look, beats, DeepBlueTide.moonLit(millis), following, DeepBlueTide.moonWanes(millis))
    }

    fun name(look: String): String = when (look) {
        "night" -> "Night"
        "holiday" -> "Holiday lights"
        // (after midnight the Eve is over, and the widget beside it says so, h17)
        "newyear" -> if (java.util.Calendar.getInstance().get(java.util.Calendar.MONTH) == java.util.Calendar.JANUARY) "New Year's night" else "New Year's Eve"
        "aurora" -> "Northern lights"
        "moon" -> "Full moon"
        "predawn" -> "Before dawn"
        "dawn" -> "Dawn"
        "winter" -> "Winter light"
        "sakura" -> "Sakura light"
        "golden" -> "Golden hour"
        "dusk" -> "Dusk"
        else -> "Daylight"
    }

    /** The colour each light is known by, on its card and in the panel's timeline. */
    fun colour(look: String): Color = when (look) {
        "golden" -> Color(0xFFFFB04A)
        "dusk" -> Color(0xFFB48CFF)
        "dawn", "sakura" -> Color(0xFFFFB0C8)
        "predawn" -> Color(0xFF8C9CFF)
        "holiday" -> Color(0xFFFF7A6B)
        "newyear" -> Color(0xFFFFD36B)
        "aurora" -> Color(0xFF5CF2B0)
        "moon" -> Color(0xFFDDE8FF)
        "night" -> Color(0xFF6E8CFF)
        "winter" -> Color(0xFFBFE2FF)
        else -> Color(0xFF9CC8EE)
    }

    fun clock(hour: Double): String {
        val h = ((hour % 24) + 24) % 24
        val m = (h * 60).toInt()
        return "%02d:%02d".format(m / 60, m % 60)
    }
}

/**
 * The sun's path over the day as a low arc on the horizon: the part already travelled drawn
 * through, the rest dotted, golden toward sunset, and the sun where it is now; after dark the arc
 * sinks back and the moon hangs over it, lit as much as it is tonight.
 */
@Composable
internal fun SkyArc(sky: SkyDay, modifier: Modifier, marks: Boolean = false) {
    // Drawn out wide, the day's lights sit on the horizon as dots in their colours, the one now ringed
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val horizon = h * if (marks) 0.78f else 0.8f
        val x0 = w * if (marks) 0.14f else 0.05f
        val x1 = w * if (marks) 0.86f else 0.95f
        val peak = h * if (marks) 0.56f else 0.6f
        val span = (sky.set - sky.rise).coerceAtLeast(1.0)
        fun at(p: Float) = Offset(x0 + (x1 - x0) * p, horizon - sin(PI.toFloat() * p) * peak)
        val p = ((sky.hour - sky.rise) / span).toFloat().coerceIn(0f, 1f)
        val golden = ((sky.set - 1.6 - sky.rise) / span).toFloat().coerceIn(0.05f, 0.9f)
        val line = 1.6f * density
        val dayBrush = Brush.horizontalGradient(
            0f to Color(0xFFFFB0C8), 0.22f to Color.White, golden to Color.White, 1f to Color(0xFFFFB04A),
            startX = x0, endX = x1
        )
        fun arc(from: Float, to: Float): Path = Path().apply {
            val n = 48
            for (i in 0..n) {
                val o = at(from + (to - from) * i / n)
                if (i == 0) moveTo(o.x, o.y) else lineTo(o.x, o.y)
            }
        }
        // The horizon, fading out at both ends, and a breath of light under it
        drawLine(
            Brush.horizontalGradient(0f to Color.Transparent, 0.2f to Color.White.copy(alpha = 0.3f), 0.8f to Color.White.copy(alpha = 0.3f), 1f to Color.Transparent),
            Offset(0f, horizon), Offset(w, horizon), strokeWidth = 1f * density
        )
        if (marks) {
            val span0 = (sky.set - sky.rise).coerceAtLeast(1.0)
            fun xOf(t: Double) = (x0 + (x1 - x0) * ((t - sky.rise) / span0).toFloat()).coerceIn(w * 0.02f, w * 0.98f)
            // (one light at a time: after dark the night is named twice in a day, and both were ringed, h19)
            val present = sky.beats.lastOrNull { it.at <= sky.hour } ?: sky.beats.last()
            sky.beats.forEach { b ->
                val c = OsSky.colour(b.look)
                val now = b === present
                val o = Offset(xOf(b.at), horizon)
                if (now) drawCircle(c, radius = 4.6f * density, center = o, style = Stroke(1.2f * density))
                drawCircle(c.copy(alpha = if (now) 1f else 0.75f), radius = 2.2f * density, center = o)
            }
        }
        if (sky.up) {
            drawPath(arc(0f, p), dayBrush, alpha = 0.85f, style = Stroke(line, cap = StrokeCap.Round))
            drawPath(arc(p, 1f), dayBrush, alpha = 0.4f, style = Stroke(line, cap = StrokeCap.Round, pathEffect = PathEffect.dashPathEffect(floatArrayOf(2.5f * density, 3.5f * density))))
            val sun = at(p)
            val tint = if (p > golden) Color(0xFFFFC46A) else if (p < 0.12f) Color(0xFFFFC2D2) else Color(0xFFFFF4DC)
            drawCircle(Brush.radialGradient(listOf(tint.copy(alpha = 0.55f), Color.Transparent), center = sun, radius = 16f * density), radius = 16f * density, center = sun)
            drawCircle(tint, radius = 4.2f * density, center = sun)
            drawCircle(Color.White, radius = 2.4f * density, center = sun)
            // Where it stands over the horizon: a faint dotted drop to the line (round 18: a stem
            // under the line hung there like a stake)
            drawLine(
                tint.copy(alpha = 0.45f), Offset(sun.x, sun.y + 6f * density), Offset(sun.x, horizon),
                strokeWidth = 1f * density, pathEffect = PathEffect.dashPathEffect(floatArrayOf(2f * density, 3f * density))
            )
        } else {
            // Night: the day's arc as a faint thread that fades where it meets the ground, a few stars, and the
            // moon (dotted, it was the only thing on the card that caught the eye, and it says nothing now: t15)
            drawPath(
                arc(0f, 1f), Brush.horizontalGradient(0f to Color.Transparent, 0.3f to Color.White, 0.7f to Color.White, 1f to Color.Transparent, startX = x0, endX = x1),
                alpha = 0.15f, style = Stroke(1f * density, cap = StrokeCap.Round)
            )
            val stars = listOf(0.12f to 0.22f, 0.3f to 0.1f, 0.48f to 0.3f, 0.64f to 0.08f, 0.9f to 0.36f, 0.22f to 0.5f)
            stars.forEachIndexed { i, (sx, sy) ->
                drawCircle(Color.White.copy(alpha = 0.35f + 0.1f * (i % 3)), radius = (0.8f + 0.3f * (i % 2)) * density, center = Offset(w * sx, h * sy))
            }
            // (high in the corner, clear of the day's arc, and cool: h7 took a full moon sat on the
            // arc's line for the sun still up after sunset)
            val r = 7f * density
            // (h8: still only ~5 px clear of the arc's shoulder on the card: further up and out)
            val c = Offset(w * if (marks) 0.84f else 0.88f, h * if (marks) 0.17f else 0.15f)
            moon(c, r, sky.moon.toFloat(), sky.wanes)
        }
    }
}

/** The moon at [c], lit as much as [share] of it is. */
internal fun androidx.compose.ui.graphics.drawscope.DrawScope.moon(c: Offset, r: Float, share: Float, /** On its way to new: lit from the left, as it stands over the north. */ wanes: Boolean = false) {
    drawCircle(Brush.radialGradient(listOf(Color(0xFFC9D8FF).copy(alpha = 0.3f), Color.Transparent), center = c, radius = r * 2.6f), radius = r * 2.6f, center = c)
    // The dark of the moon, faint, then the lit part: the disc less a disc moved aside by how much is lit
    drawCircle(Color.White.copy(alpha = 0.1f), radius = r, center = c)
    val lit = share.coerceIn(0f, 1f)
    if (lit > 0.03f) {
        val disc = Path().apply { addOval(androidx.compose.ui.geometry.Rect(c, r)) }
        val shade = Path().apply { addOval(androidx.compose.ui.geometry.Rect(Offset(c.x - 2f * r * lit * (if (wanes) -1f else 1f), c.y - r * 0.04f), r * 1.02f)) }
        val face = Path.combine(PathOperation.Difference, disc, shade)
        drawPath(face, Color(0xFFE4ECFF))
        // Its seas, faint grey-blue patches, so even a full moon reads as the moon
        clipPath(face) {
            val sea = Color(0xFF8E9CC0).copy(alpha = 0.42f)
            drawCircle(sea, radius = r * 0.34f, center = Offset(c.x - r * 0.28f, c.y - r * 0.22f))
            drawCircle(sea, radius = r * 0.24f, center = Offset(c.x + r * 0.2f, c.y - r * 0.32f))
            drawCircle(sea, radius = r * 0.28f, center = Offset(c.x + r * 0.06f, c.y + r * 0.34f))
        }
    }
}
