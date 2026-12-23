package com.lumera.app.launcher

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import kotlin.math.cos
import kotlin.math.sin

/**
 * Neon Tokyo OS: the weather as a small filled picture in its own colours (a white cloud, a warm
 * sun, blue rain), the way the flagship boxes draw it, instead of the thin outline glyph: on the
 * Today card the outline read as a grey sketch beside full-colour crests (round 16).
 * Drawn on a 100 by 100 grid.
 */
@Composable
internal fun OsWeatherIcon(kind: WeatherKind, day: Boolean, modifier: Modifier) {
    Canvas(modifier) {
        val k = size.minDimension / 100f
        val dx = (size.width - 100f * k) / 2f
        val dy = (size.height - 100f * k) / 2f
        translate(dx, dy) { weather(kind, day, k) }
    }
}

private val CloudTop = Color(0xFFFFFFFF)
private val CloudFoot = Color(0xFFC7D3EA)
private val StormTop = Color(0xFFC3CBDB)
private val StormFoot = Color(0xFF7F8BA3)
private val SunCore = Color(0xFFFFE58A)
private val SunRim = Color(0xFFFFB730)
private val Rays = Color(0xFFFFC857)
private val Drop = Color(0xFF5EC8FF)
private val MoonLight = Color(0xFFE6EAFF)
private val MoonShade = Color(0xFFA9B4FF)
private val Bolt = Color(0xFFFFD24A)

private fun DrawScope.weather(kind: WeatherKind, day: Boolean, k: Float) {
    when (kind) {
        WeatherKind.Clear -> if (day) sun(50f, 50f, 1f, k) else moon(50f, 50f, 1f, k)
        WeatherKind.Clouds -> {
            // A little of the sun (or moon) behind, so a cloudy morning isn't a grey blot
            if (day) sun(34f, 36f, 0.66f, k) else moon(34f, 36f, 0.62f, k)
            cloud(6f, 8f, k, CloudTop, CloudFoot)
        }
        WeatherKind.Fog -> {
            cloud(0f, -6f, k, CloudTop.copy(alpha = 0.9f), CloudFoot.copy(alpha = 0.9f))
            val bar = Stroke(5f * k, cap = StrokeCap.Round)
            drawLine(CloudFoot, Offset(22f * k, 82f * k), Offset(70f * k, 82f * k), strokeWidth = bar.width, cap = StrokeCap.Round)
            drawLine(CloudFoot.copy(alpha = 0.7f), Offset(32f * k, 92f * k), Offset(80f * k, 92f * k), strokeWidth = bar.width, cap = StrokeCap.Round)
        }
        WeatherKind.Drizzle, WeatherKind.Rain -> {
            cloud(0f, -8f, k, CloudTop, CloudFoot)
            val n = if (kind == WeatherKind.Rain) 3 else 2
            for (i in 0 until n) {
                val x = (if (n == 3) 34f + 16f * i else 42f + 16f * i)
                drawLine(Drop, Offset(x * k, 78f * k), Offset((x - 5f) * k, 92f * k), strokeWidth = 5f * k, cap = StrokeCap.Round)
            }
        }
        WeatherKind.Snow -> {
            cloud(0f, -8f, k, CloudTop, CloudFoot)
            listOf(36f to 82f, 52f to 90f, 68f to 82f).forEach { (x, y) -> flake(x, y, k) }
        }
        WeatherKind.Storm -> {
            cloud(0f, -10f, k, StormTop, StormFoot)
            val bolt = Path().apply {
                moveTo(54f * k, 66f * k); lineTo(42f * k, 84f * k); lineTo(51f * k, 84f * k)
                lineTo(45f * k, 98f * k); lineTo(62f * k, 78f * k); lineTo(53f * k, 78f * k); lineTo(58f * k, 66f * k); close()
            }
            drawPath(bolt, Bolt)
        }
    }
}

/** A cloud of four rounds on a flat foot, lit from above, with a faint shadow under it. */
private fun DrawScope.cloud(ox: Float, oy: Float, k: Float, top: Color, foot: Color) {
    fun shape(sx: Float, sy: Float) = Path().apply {
        fun round(cx: Float, cy: Float, r: Float) = addOval(androidx.compose.ui.geometry.Rect(Offset((cx + sx) * k, (cy + sy) * k), r * k))
        round(34f, 58f, 15f)
        round(54f, 48f, 20f)
        round(72f, 60f, 13f)
        addRoundRect(RoundRect(left = (18f + sx) * k, top = (56f + sy) * k, right = (86f + sx) * k, bottom = (74f + sy) * k, cornerRadius = CornerRadius(9f * k)))
    }
    drawPath(shape(ox, oy + 3f), Color.Black.copy(alpha = 0.22f))
    drawPath(shape(ox, oy), Brush.verticalGradient(listOf(top, foot), startY = (28f + oy) * k, endY = (74f + oy) * k))
}

/** The sun: a warm disc and eight short rays, [s] its size against the full icon. */
private fun DrawScope.sun(cx: Float, cy: Float, s: Float, k: Float) {
    val c = Offset(cx * k, cy * k)
    for (i in 0 until 8) {
        val a = Math.PI * i / 4.0
        val inner = 27f * s
        val outer = 37f * s
        drawLine(
            Rays,
            Offset((cx + inner * cos(a).toFloat()) * k, (cy + inner * sin(a).toFloat()) * k),
            Offset((cx + outer * cos(a).toFloat()) * k, (cy + outer * sin(a).toFloat()) * k),
            strokeWidth = 5.5f * s * k, cap = StrokeCap.Round
        )
    }
    drawCircle(Brush.radialGradient(listOf(SunCore, SunRim), center = Offset(c.x - 5f * s * k, c.y - 5f * s * k), radius = 24f * s * k), radius = 19f * s * k, center = c)
}

/** A crescent moon in cold light. */
private fun DrawScope.moon(cx: Float, cy: Float, s: Float, k: Float) {
    val disc = Path().apply { addOval(androidx.compose.ui.geometry.Rect(Offset(cx * k, cy * k), 26f * s * k)) }
    val bite = Path().apply { addOval(androidx.compose.ui.geometry.Rect(Offset((cx + 15f * s) * k, (cy - 11f * s) * k), 22f * s * k)) }
    val crescent = Path().apply { op(disc, bite, androidx.compose.ui.graphics.PathOperation.Difference) }
    drawPath(crescent, Brush.linearGradient(listOf(MoonLight, MoonShade), start = Offset((cx - 26f * s) * k, (cy - 26f * s) * k), end = Offset((cx + 10f * s) * k, (cy + 26f * s) * k)))
}

/** A snowflake of three crossed strokes. */
private fun DrawScope.flake(cx: Float, cy: Float, k: Float) {
    val r = 6f
    for (i in 0 until 3) {
        val a = Math.PI * i / 3.0
        drawLine(
            Color.White,
            Offset((cx - r * cos(a).toFloat()) * k, (cy - r * sin(a).toFloat()) * k),
            Offset((cx + r * cos(a).toFloat()) * k, (cy + r * sin(a).toFloat()) * k),
            strokeWidth = 3f * k, cap = StrokeCap.Round
        )
    }
}
