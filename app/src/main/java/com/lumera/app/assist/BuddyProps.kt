package com.lumera.app.assist

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/** What it takes hold of as it does things: each made of the same glass and light as itself. */
internal object BuddyProps {
    private const val TAU = 2 * PI.toFloat()
    private val Paper = Color(0xFFF3F7FF)
    private val Gold = Color(0xFFFFD27A)

    fun behind(d: DrawScope, a: Act, s: Float, t: Float, c: Offset, r: Float, kin: Kin, fade: Float) = with(d) {
        when (a) {
            Act.Sun -> {
                val up = smooth(0.05f, 0.8f, s); val p = c + Offset(r * 0.85f, r * (0.4f - 1.25f * up)); val q = up * fade
                drawCircle(Brush.radialGradient(listOf(Gold.copy(alpha = 0.55f * q), Color.Transparent), p, r * 1.5f), r * 1.5f, p)
                rotate(s * 24f, p) { for (i in 0 until 8) { val an = TAU * i / 8; drawLine(Gold.copy(alpha = 0.85f * q), p + Offset(cos(an), sin(an)) * (r * 0.58f), p + Offset(cos(an), sin(an)) * (r * (0.74f + 0.05f * sin(t * 4 + i))), r * 0.07f, StrokeCap.Round) } }
                drawCircle(Brush.verticalGradient(listOf(Color(0xFFFFEDB0), Color(0xFFFFB347)), p.y - r * 0.42f, p.y + r * 0.42f), r * 0.42f, p, alpha = q)
            }
            // rings of sound beside it
            Act.Louder, Act.Quieter -> {
                val n = if (a == Act.Louder) 3 else 1
                for (i in 0 until n) {
                    val k = smooth(0.1f + i * 0.13f, 0.35f + i * 0.13f, s) * (1f - smooth(1.3f, 1.7f, s)); val q = r * (1.35f + 0.34f * i + 0.05f * sin(t * 9f - i))
                    for (side in intArrayOf(0, 180)) drawArc(kin.light.copy(alpha = (0.85f - 0.2f * i) * k * fade), -32f + side, 64f, false, c - Offset(q, q), Size(2 * q, 2 * q), style = Stroke(r * 0.085f, cap = StrokeCap.Round))
                }
            }
            Act.Ring -> for (i in 0 until 2) { val p = ((s * 0.9f + i * 0.5f) % 1f); drawCircle(kin.light.copy(alpha = 0.5f * (1 - p) * fade), r * (1.1f + 1.5f * p), c, style = Stroke(r * 0.07f * (1 - p) + 1f)) }
            else -> Unit
        }
    }

    fun before(d: DrawScope, a: Act, s: Float, t: Float, c: Offset, r: Float, kin: Kin, fade: Float, turns: Float) = with(d) {
        when (a) {
            Act.Timer, Act.Alarm -> clock(this, s, c, r, kin, fade, a == Act.Alarm)
            Act.Remind, Act.Calendar -> slip(this, s, c, r, kin, fade, a == Act.Calendar)
            // threads of light from the room, drawn in
            Act.LightsOut -> for (i in 0 until 7) {
                val g = (i * 0.618f) % 1f; val p = ((s - 0.04f - g * 0.34f) / 0.55f); if (p <= 0f || p >= 1f) continue
                val an = TAU * i / 7f + 0.55f; val q = p * p
                val far = r * (3.6f - 0.6f * g); val from = c + Offset(cos(an) * 1.5f, sin(an) * 0.62f) * far * (1f - q); val to = c + Offset(cos(an) * 1.5f, sin(an) * 0.62f) * far * (1f - min(1f, q + 0.10f + 0.14f * p))
                drawLine(Brush.linearGradient(listOf(Gold.copy(alpha = 0f), Color(0xFFFFEFC4).copy(alpha = 0.95f * sin(PI.toFloat() * p) * fade)), from, to), from, to, r * 0.14f, StrokeCap.Round)
            }
            Act.LightsOn -> { val p = smooth(0.3f, 1.25f, s); if (p > 0f && p < 1f) { drawCircle(Brush.radialGradient(0.6f to Color.Transparent, 0.9f to Color(0xFFFFE9B5).copy(alpha = 0.55f * (1 - p) * fade), 1f to Color.Transparent, center = c, radius = r * (1f + 5.5f * p)), r * (1f + 5.5f * p), c) } }
            Act.Love -> { val p = smooth(0.35f, 1.0f, s); val o = 1f - smooth(1.7f, 2.1f, s); if (p > 0f) for (i in 0 until 5) { val an = -PI.toFloat() * (0.08f + 0.84f * i / 4f); val q = c + Offset(cos(an), sin(an) * 0.92f) * (r * (0.9f + 0.95f * p)) + Offset(0f, r * 0.10f * sin(t * 3f + i)); star(this, q, r * (if (i == 2) 0.30f else 0.17f + 0.03f * (i % 2)) * p * o, Gold.copy(alpha = fade), t * 40f + i * 20f) } }
            Act.Like -> { val p = smooth(0.15f, 0.5f, s); val o = (1f - smooth(1.2f, 1.6f, s)) * fade; if (p > 0f) star(this, c + Offset(r * 1.05f, -r * (0.35f + 0.75f * p)), r * 0.26f * p * o, Gold.copy(alpha = fade), s * 60f) }
            // what was not for you is flicked out of the picture
            Act.NoLove -> { val q = smooth(1.0f, 1.5f, s); val i = smooth(0f, 0.2f, s) * (1f - q); if (i > 0.01f) rotate(-200f * q, c + Offset(-r * (1.5f + 2.2f * q), r * 0.1f)) { val p = c + Offset(-r * (1.5f + 2.2f * q), r * 0.1f - r * 1.2f * q); drawRoundRect(Paper.copy(alpha = 0.9f * i * fade), p - Offset(r * 0.28f, r * 0.38f), Size(r * 0.56f, r * 0.76f), CornerRadius(r * 0.1f)); drawRoundRect(kin.deep.copy(alpha = 0.5f * i * fade), p - Offset(r * 0.19f, r * 0.28f), Size(r * 0.38f, r * 0.36f), CornerRadius(r * 0.06f)) } }
            Act.Rain, Act.Snow, Act.Cloud -> {
                val k = smooth(0f, 0.35f, s) * fade; val p = c + Offset(r * (0.05f + if (a == Act.Cloud) -0.9f + 1.0f * smooth(0f, 2.4f, s) else 0.06f * sin(t)), -r * (if (a == Act.Snow) 1.62f else 1.5f))
                // (snow falls slowly and in few, large flakes, and stops where it lands)
                val many = if (a == Act.Rain) 7 else 5; val foot = -r * 1.0f * 0.9f - p.y + c.y
                if (a != Act.Cloud) for (i in 0 until many) {
                    val f = ((s * (if (a == Act.Rain) 1.9f else 0.55f) + i * 0.37f) % 1f); val sway = if (a == Act.Snow) 0.10f * sin(t * 2f + i) else 0f
                    val at = (i - (many - 1) / 2f) / ((many - 1) / 2f); val q = p + Offset(r * (0.62f * at + sway), if (a == Act.Rain) r * (0.25f + 1.05f * f) else r * 0.22f + (foot + r * 0.34f * at * at - r * 0.16f).coerceAtLeast(0f) * f); val al = k * sin(PI.toFloat() * f).coerceAtLeast(0f)
                    if (a == Act.Rain) drawLine(Color(0xFFBFE6FF).copy(alpha = al), q, q + Offset(-r * 0.03f, r * 0.2f), r * 0.055f, StrokeCap.Round) else drawCircle(Color.White.copy(alpha = al), r * 0.095f, q)
                }
                cloud(this, p, r * 0.62f, k)
            }
            Act.Night -> { val k = smooth(0.1f, 0.7f, s); moon(this, c + Offset(r * 1.05f, -r * (0.5f + 0.5f * k)), r * 0.34f, Color(0xFFFFE9B5).copy(alpha = k * fade)); for (i in 0 until 2) { val f = ((s * 0.4f + i * 0.5f) % 1f); drawCircle(Color.White.copy(alpha = 0.5f * sin(PI.toFloat() * f) * smooth(1.2f, 1.6f, s) * fade), r * (0.05f + 0.05f * f), c + Offset(r * (0.55f + 0.5f * f), -r * (0.55f + 0.8f * f))) } }
            Act.Coin -> {
                val u = ((s - 0.16f) / 0.9f).coerceIn(0f, 1f); val h = 4 * u * (1 - u); val land = smooth(1.06f, 1.2f, s); val p = c + Offset(0f, -r * (1.05f + 0.50f * h) + r * 0.0f)
                val q = smooth(0.05f, 0.18f, s) * (1f - smooth(2.2f, 2.5f, s)) * fade; val w = if (land > 0f) 1f else abs(cos(u * 5.5f * TAU / 2)).coerceAtLeast(0.10f); val rr = r * 0.40f
                drawOval(Brush.verticalGradient(listOf(Color(0xFFFFE9AE), Color(0xFFE79A2E)), p.y - rr, p.y + rr), p - Offset(rr * w, rr), Size(2 * rr * w, 2 * rr), alpha = q)
                drawOval(Color(0xFF9A5A10).copy(alpha = 0.5f * q), p - Offset(rr * w * 0.76f, rr * 0.76f), Size(2 * rr * w * 0.76f, 2 * rr * 0.76f), style = Stroke(r * 0.045f))
                if (w > 0.5f) star(this, p, rr * 0.5f * w, Color(0xFF9A5A10).copy(alpha = 0.65f * q), 0f)
            }
            Act.Dice -> { val k = smooth(0.62f, 0.78f, s) * (1f - smooth(1.7f, 1.85f, s)) * fade; pips(turns.toInt()).forEach { o -> drawCircle(Color.White.copy(alpha = 0.97f * k), r * 0.125f, c + o * (r * 0.42f)) } }
            else -> Unit
        }
    }

    private fun pips(n: Int): List<Offset> = when (n) {
        1 -> listOf(Offset.Zero); 2 -> listOf(Offset(-1f, -1f), Offset(1f, 1f)); 3 -> listOf(Offset(-1f, -1f), Offset.Zero, Offset(1f, 1f)); 4 -> listOf(Offset(-1f, -1f), Offset(1f, 1f), Offset(-1f, 1f), Offset(1f, -1f))
        5 -> listOf(Offset(-1f, -1f), Offset(1f, 1f), Offset(-1f, 1f), Offset(1f, -1f), Offset.Zero); else -> listOf(-1f, 0f, 1f).flatMap { listOf(Offset(-0.85f, it), Offset(0.85f, it)) }
    }

    fun star(d: DrawScope, p: Offset, q: Float, col: Color, turn: Float) = with(d) {
        if (q < 0.5f) return@with
        rotate(turn * 0.3f, p) { drawPath(Path().apply { for (i in 0 until 10) { val a = -PI.toFloat() / 2 + PI.toFloat() * i / 5; val w = if (i % 2 == 0) q else q * 0.5f; val o = p + Offset(cos(a), sin(a)) * w; if (i == 0) moveTo(o.x, o.y) else lineTo(o.x, o.y) }; close() }, col); drawPath(Path().apply { for (i in 0 until 10) { val a = -PI.toFloat() / 2 + PI.toFloat() * i / 5; val w = if (i % 2 == 0) q else q * 0.5f; val o = p + Offset(cos(a), sin(a)) * w; if (i == 0) moveTo(o.x, o.y) else lineTo(o.x, o.y) }; close() }, col, style = Stroke(q * 0.3f, join = StrokeJoin.Round)) }
    }

    private fun cloud(d: DrawScope, p: Offset, q: Float, al: Float) = with(d) {
        val b = Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.98f * al), Color(0xFFB9CBE8).copy(alpha = 0.98f * al)), p.y - q * 0.7f, p.y + q * 0.45f)
        drawPath(Path().apply {
            addRoundRect(androidx.compose.ui.geometry.RoundRect(p.x - q, p.y - q * 0.12f, p.x + q, p.y + q * 0.45f, CornerRadius(q * 0.3f)))
            addOval(androidx.compose.ui.geometry.Rect(p + Offset(-q * 0.28f, -q * 0.18f), q * 0.46f)); addOval(androidx.compose.ui.geometry.Rect(p + Offset(q * 0.36f, -q * 0.04f), q * 0.34f))
        }, b)
    }

    private fun moon(d: DrawScope, p: Offset, q: Float, col: Color) = with(d) {
        val whole = Path().apply { addOval(androidx.compose.ui.geometry.Rect(p, q)) }; val bite = Path().apply { addOval(androidx.compose.ui.geometry.Rect(p + Offset(q * 0.48f, -q * 0.22f), q * 0.80f)) }
        drawPath(Path.combine(androidx.compose.ui.graphics.PathOperation.Difference, whole, bite), col)
    }

    /** The clock it takes down: on a thread from the edge, wound up, then tucked in where it stays ([CLOCK_AT], in the island's own glass). */
    private fun clock(d: DrawScope, s: Float, c: Offset, r: Float, kin: Kin, fade: Float, bells: Boolean) = with(d) {
        val down = smooth(0.26f, 0.62f, s); if (down <= 0f) return@with
        val over = bump(0.58f, 0.80f, s) * 0.10f
        val tuck = smooth(1.38f, 1.70f, s)
        val p = c + Offset(r * (1.92f + (CLOCK_AT - 1.92f) * tuck), r * (-3.4f * (1 - down) + over * 2f)); val q = r * (0.74f + (CLOCK_R - 0.74f) * tuck)
        // (from here on the island draws it itself)
        val al = fade * if (s > KEPT) 0f else 1f
        if (al <= 0f) return@with
        val swing = 9f * sin((s - 0.3f) * 9f) * (1f - smooth(0.5f, 1.25f, s)) * down
        // (the thread, until it is let go of)
        val th = 1f - smooth(0.72f, 0.84f, s); if (th > 0f) drawLine(kin.light.copy(alpha = 0.7f * th * al), Offset(p.x, p.y - q), Offset(p.x - r * 0.1f, p.y - q - r * 4f), r * 0.05f)
        rotate(swing, p - Offset(0f, q)) {
            if (bells) for (side in intArrayOf(-1, 1)) drawCircle(Brush.verticalGradient(listOf(Gold, Color(0xFFD98A2B)), p.y - q * 1.2f, p.y - q * 0.5f), q * 0.30f * (1 - tuck), p + Offset(side * q * 0.62f, -q * 0.84f), alpha = al)
            drawCircle(Color.Black.copy(alpha = 0.28f * al * (1 - tuck)), q * 1.04f, p + Offset(0f, r * 0.07f))
            face(this, p, q, smooth(0.72f, 1.32f, s), kin.light, kin.deep, al, 1f - tuck)
        }
    }

    /** A small round clock with [share] of its time left in it; [marks]: how much of its hours are drawn. */
    fun face(d: DrawScope, p: Offset, q: Float, share: Float, light: Color, deep: Color, al: Float = 1f, marks: Float = 0f) = with(d) {
        drawCircle(Brush.verticalGradient(listOf(Color(0xFF2B3C5E), Color(0xFF0E1830)), p.y - q, p.y + q), q, p, alpha = al)
        val x = share.coerceIn(0f, 1f); val a = -PI.toFloat() / 2 + TAU * x
        drawArc(Brush.verticalGradient(listOf(light, lerp(light, deep, 0.7f)), p.y - q, p.y + q), -90f, 360f * x, true, p - Offset(q * 0.80f, q * 0.80f), Size(q * 1.6f, q * 1.6f), alpha = 0.88f * al)
        if (marks > 0.02f) for (i in 0 until 12) { val h = TAU * i / 12; drawLine(Color.White.copy(alpha = (if (i % 3 == 0) 0.9f else 0.42f) * al * marks), p + Offset(cos(h), sin(h)) * (q * 0.78f), p + Offset(cos(h), sin(h)) * (q * 0.88f), q * 0.06f, StrokeCap.Round) }
        drawLine(Color.White.copy(alpha = al), p, p + Offset(cos(a), sin(a)) * (q * 0.60f), q * 0.13f, StrokeCap.Round); drawCircle(Color.White.copy(alpha = al), q * 0.11f, p)
        drawCircle(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.70f), Color.White.copy(alpha = 0.14f)), p.y - q, p.y + q), q, p, alpha = al, style = Stroke(q * 0.08f))
    }

    /** How far to the side an act's things reach over what it says, in its own radius; 0 where they stay off it. */
    fun room(a: Act, s: Float): Float = when (a) { Act.Calendar -> if (s in 0.05f..2.75f) 1.15f else 0f; Act.Louder -> if (s < 1.55f) 0.62f else 0f; Act.Quieter -> if (s < 1.55f) 0.15f else 0f; Act.Love -> if (s in 0.2f..1.9f) 0.62f else 0f; Act.Like -> if (s in 0.1f..1.4f) 0.25f else 0f; Act.Sun -> if (s > 0.05f) 0.35f else 0f; Act.Night -> 0.25f; else -> 0f }

    /** Where the clock ends up beside it, and its size there, in its own radius. */
    const val CLOCK_AT = 2.0f
    const val CLOCK_R = 0.44f
    const val KEPT = 2.05f

    /** A slip of paper that comes down and goes into it; from the calendar it is that day's leaf, held up beside it. */
    private fun slip(d: DrawScope, s: Float, c: Offset, r: Float, kin: Kin, fade: Float, leaf: Boolean) = with(d) {
        val down = smooth(0.08f, 0.62f, s); val into = if (leaf) 0f else smooth(0.8f, 1.2f, s); val gone = if (leaf) smooth(2.6f, 3f, s) else smooth(1.1f, 1.24f, s)
        val al = smooth(0.05f, 0.2f, s) * (1f - gone) * fade; if (al <= 0.01f) return@with
        val sway = sin(s * 6f) * (1f - down) * 0.5f
        val side = if (leaf) 1.62f else 1.25f
        val p = c + Offset(r * ((side + sway) * (1f - into)), r * (-2.9f * (1 - down) - 0.15f * (1f - into) - 0.55f * sin(PI.toFloat() * into)))
        val w = r * 0.50f * (1f - 0.55f * into); val h = r * 0.62f * (1f - 0.55f * into)
        rotate(sway * 34f + 7f * (1 - into) - 14f * into, p) {
            drawRoundRect(Color.Black.copy(alpha = 0.25f * al), p - Offset(w, h - r * 0.06f), Size(2 * w, 2 * h), CornerRadius(r * 0.14f))
            drawRoundRect(Brush.verticalGradient(listOf(Color.White, Color(0xFFD5E1F5)), p.y - h, p.y + h), p - Offset(w, h), Size(2 * w, 2 * h), CornerRadius(r * 0.14f), alpha = al)
            if (leaf) drawPath(Path().apply { addRoundRect(androidx.compose.ui.geometry.RoundRect(p.x - w, p.y - h, p.x + w, p.y - h * 0.48f, CornerRadius(r * 0.14f), CornerRadius(r * 0.14f), CornerRadius.Zero, CornerRadius.Zero)) }, kin.deep.copy(alpha = al))
            val n = if (leaf) 2 else 3
            for (i in 0 until n) { val k = smooth(0.5f + 0.12f * i, 0.72f + 0.12f * i, s); val y = p.y + h * (if (leaf) -0.08f + 0.5f * i else -0.42f + 0.42f * i); drawLine(Color(0xFF3B5078).copy(alpha = 0.7f * al), Offset(p.x - w * 0.62f, y), Offset(p.x - w * 0.62f + w * (if (i == n - 1) 0.8f else 1.24f) * k, y), r * 0.075f, StrokeCap.Round) }
        }
    }
}
