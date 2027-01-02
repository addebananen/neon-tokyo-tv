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
import androidx.compose.ui.graphics.drawscope.scale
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
                val up = smooth(0.05f, 0.8f, s); val p = c + Offset(r * 0.85f, r * (0.4f - 1.25f * up)); val q = fade; if (up < 0.02f) return@with
                // (small behind it to begin with, and grown by the time it is up)
                val r = r * (0.35f + 0.65f * up)
                drawCircle(Brush.radialGradient(listOf(Gold.copy(alpha = 0.55f * q * up), Color.Transparent), p, r * 1.5f), r * 1.5f, p)
                rotate(s * 24f, p) { for (i in 0 until 8) { val an = TAU * i / 8; drawLine(Gold.copy(alpha = 0.85f * q), p + Offset(cos(an), sin(an)) * (r * 0.58f), p + Offset(cos(an), sin(an)) * (r * (0.74f + 0.05f * sin(t * 4 + i))), r * 0.07f, StrokeCap.Round) } }
                drawCircle(Brush.verticalGradient(listOf(Color(0xFFFFEDB0), Color(0xFFFFB347)), p.y - r * 0.42f, p.y + r * 0.42f), r * 0.42f, p, alpha = q)
            }
            Act.Ring -> for (i in 0 until 2) { val p = ((s * 0.9f + i * 0.5f) % 1f); drawCircle(kin.light.copy(alpha = 0.5f * (1 - p) * fade), r * (1.1f + 1.5f * p), c, style = Stroke(r * 0.07f * (1 - p) + 1f)) }
            else -> Unit
        }
    }

    fun before(d: DrawScope, a: Act, s: Float, t: Float, c: Offset, r: Float, kin: Kin, fade: Float, turns: Float, turn: Float = 0f, high: Float = 1f) = with(d) {
        when (a) {
            Act.Timer, Act.Alarm -> clock(this, s, c, r, kin, fade, a == Act.Alarm)
            Act.Remind -> note(this, s, c, r, fade)
            Act.Calendar -> leaf(this, s, c, r, kin, fade, if (turns.toInt() in 1..31) turns.toInt() else java.util.Calendar.getInstance().get(java.util.Calendar.DAY_OF_MONTH))
            // threads of light from the room, drawn in
            Act.LightsOut -> for (i in 0 until 7) {
                val g = (i * 0.618f) % 1f; val p = ((s - 0.04f - g * 0.34f) / 0.55f); if (p <= 0f || p >= 1f) continue
                val an = TAU * i / 7f + 0.55f; val q = p * p
                val far = r * (3.6f - 0.6f * g); val m = c + Offset(0f, r * 0.32f * q); val from = m + Offset(cos(an) * 1.5f, sin(an) * 0.62f) * far * (1f - q); val to = m + Offset(cos(an) * 1.5f, sin(an) * 0.62f) * far * (1f - min(1f, q + 0.10f + 0.14f * p))
                drawLine(Brush.linearGradient(listOf(Gold.copy(alpha = 0f), Color(0xFFFFEFC4).copy(alpha = 0.95f * sin(PI.toFloat() * p) * fade)), from, to), from, to, r * 0.14f, StrokeCap.Round)
            }
            Act.LightsOn -> { val p = smooth(0.3f, 1.25f, s); if (p > 0f && p < 1f) { drawCircle(Brush.radialGradient(0.6f to Color.Transparent, 0.9f to Color(0xFFFFE9B5).copy(alpha = 0.55f * (1 - p) * fade), 1f to Color.Transparent, center = c, radius = r * (1f + 5.5f * p)), r * (1f + 5.5f * p), c) } }
            Act.Like -> { val p = smooth(0.15f, 0.5f, s); val o = (1f - smooth(1.2f, 1.6f, s)) * fade; if (p > 0f) star(this, c + Offset(r * 1.05f, -r * (0.35f + 0.75f * p)), r * 0.26f * p * o, Gold.copy(alpha = fade), s * 60f) }
            // what was not for you is flicked out of the picture
            // (what was not for it: close enough to taste, then slapped out of the picture)
            Act.NoLove -> { val q = smooth(1.06f, 1.46f, s); val size = smooth(0f, 0.16f, s) * (1f - smooth(1.30f, 1.46f, s)); val i = if (size > 0.02f) 1f else 0f; val jolt = bump(0.84f, 1.02f, s)
                val hit = (s - 1.06f) / 0.22f; if (hit in 0f..1f) for (k in 0 until 5) { val an = PI.toFloat() * (0.70f + 0.15f * k); val o = c + Offset(-r * 1.33f, r * 0.10f); val v = Offset(cos(an), -sin(an)) ; drawLine(Color.White.copy(alpha = fade), o + v * (r * (0.30f + 0.26f * hit)), o + v * (r * (0.44f + 0.36f * hit)), r * 0.05f * (1f - hit), StrokeCap.Round) }
                if (i > 0.01f) { val p = c + Offset(-r * (1.42f - 0.10f * smooth(0.14f, 0.36f, s) * (1f - smooth(0.40f, 0.52f, s)) + 2.4f * q), r * (0.10f - 1.5f * q + 1.1f * q * q) - r * 1.2f * (1f - smooth(0f, 0.22f, s))); rotate(-7f + 5f * jolt - 320f * q, p) { val w = r * 0.38f * size; val h = r * 0.52f * size
                    drawRoundRect(Color.Black.copy(alpha = 0.22f * i * fade), p - Offset(w, h - r * 0.05f), Size(2 * w, 2 * h), CornerRadius(r * 0.11f)); drawRoundRect(Brush.verticalGradient(listOf(Color.White, Color(0xFFD5E1F5)), p.y - h, p.y + h), p - Offset(w, h), Size(2 * w, 2 * h), CornerRadius(r * 0.11f), alpha = i * fade)
                    drawRoundRect(Brush.verticalGradient(listOf(Color(0xFF8C7BE8), Color(0xFF4D63C9)), p.y - h, p.y), p - Offset(w * 0.78f, h * 0.84f), Size(w * 1.56f, h * 1.08f), CornerRadius(r * 0.06f), alpha = i * fade)
                    drawPath(Path().apply { moveTo(p.x - w * 0.22f, p.y - h * 0.56f); lineTo(p.x + w * 0.34f, p.y - h * 0.30f); lineTo(p.x - w * 0.22f, p.y - h * 0.04f); close() }, Color.White.copy(alpha = 0.9f * i * fade)); for (k in 0..1) drawLine(Color(0xFF6A7AA6).copy(alpha = 0.7f * i * fade), Offset(p.x - w * 0.70f, p.y + h * (0.46f + 0.24f * k)), Offset(p.x + w * (0.62f - 0.5f * k), p.y + h * (0.46f + 0.24f * k)), r * 0.06f, StrokeCap.Round) } } }
            // (snow falls slowly and in few, large flakes, and stops where it lands)
            Act.Snow -> { val k = smooth(0f, 0.35f, s) * fade; val foot = r * 0.30f
                for (i in 0 until 8) { val f = ((s * 0.42f + i * 0.37f) % 1f); val at = (i - 3.5f) / 3.5f; val land = if (abs(at) < 0.72f) -r * (1.02f - 0.30f * at * at) else foot; val q = c + Offset(r * (1.45f * at + 0.10f * sin(t * 2f + i)), -r * 2.2f + (land + r * 2.2f) * f); flake(this, q, r * (0.085f + 0.03f * (i % 3)), k * sin(PI.toFloat() * f).coerceAtLeast(0f), t * 30f + i * 20f) } }
            Act.Cloud -> { val k = s % BuddyMoves.CLOUD; val come = smooth(0f, 1.35f, k); val sit = smooth(1.32f, 1.62f, k); val off = smooth(2.56f, 3.5f, k); val there = smooth(0f, 0.3f, k) * (1f - smooth(2.9f, 3.4f, k)); val al = if (there > 0.02f) fade else 0f
                // (it stands over its head, comes down on it, and is hair until it is blown away)
                val high = c.y - r * (high * 1.02f - 1f); val p = Offset(c.x + r * (-1.7f * (1f - come) + 0.03f * sin(t * 2f) * (1 - sit) + 2.3f * off), high - r * (1.62f - 0.56f * sit + 0.9f * off + 0.05f * sin(t * 1.6f) * (1f - sit)))
                cloud(this, c + Offset(r * (1.55f - 0.10f * (s % 9f) * 0.5f), -r * 0.86f), r * 0.24f * smooth(0f, 0.5f, s) * (1f - smooth(2.7f, 3.0f, k) * (1f - smooth(4.6f, 5.2f, k))), 0.80f * fade)
                if (al > 0.01f) { rotate(14f * off, p) { cloud(this, p, r * (0.52f + 0.16f * sit * (1f - off)) * there, al, locks = sit * (1f - smooth(0f, 0.12f, off))) } }
                val b = (k - 2.52f) / 0.5f; if (b in 0f..1f) for (e in 0 until 3) { val o = c + Offset(r * (0.02f + 0.02f * e + 0.10f * b), r * (-0.02f - 0.20f * e - 0.45f * b)); drawCircle(Color.White.copy(alpha = 0.9f * fade), r * 0.075f * smooth(0f, 0.15f, b) * (1f - b), o) } }
            Act.Coin -> {
                val u = ((s - 0.16f) / 0.9f).coerceIn(0f, 1f); val h = 4 * u * (1 - u); val land = smooth(1.06f, 1.2f, s); val off = smooth(2.18f, 2.50f, s); val p = c + Offset(r * (1.06f * (1f - u) + 1.15f * off), r * (0.14f * (1f - u) - 1.05f * u - 1.34f * h - 0.5f * off * (1f - off) * 2f + 1.3f * off * off))
                val q = smooth(0.0f, 0.06f, s) * fade; val z = 1f - smooth(2.34f, 2.52f, s); if (z < 0.02f) return@with; val w = if (land > 0f) 1f else abs(cos(u * 5.5f * TAU / 2)).coerceAtLeast(0.10f); val rr = r * 0.40f * z
                drawOval(Brush.verticalGradient(listOf(Color(0xFFFFE9AE), Color(0xFFE79A2E)), p.y - rr, p.y + rr), p - Offset(rr * w, rr), Size(2 * rr * w, 2 * rr), alpha = q)
                drawOval(Color(0xFF9A5A10).copy(alpha = 0.5f * q), p - Offset(rr * w * 0.76f, rr * 0.76f), Size(2 * rr * w * 0.76f, 2 * rr * 0.76f), style = Stroke(r * 0.045f * z))
                if (w > 0.5f) star(this, p, rr * 0.5f * w, Color(0xFF9A5A10).copy(alpha = 0.65f * q), 0f)
            }
            Act.Dice -> { val k = smooth(0.14f, 0.22f, s) * (1f - smooth(2.03f, 2.12f, s)) * fade; rotate(turn * 57.3f, c) { scaled(high, c) { pips(turns.toInt()).forEach { o -> drawCircle(Color.White.copy(alpha = 0.97f * k), r * 0.125f, c + o * (r * 0.42f)) } } } }
            else -> Unit
        }
    }

    private inline fun DrawScope.scaled(high: Float, at: Offset, crossinline draw: DrawScope.() -> Unit) { val k = high.coerceIn(0.6f, 1.5f); scale(1f / kotlin.math.sqrt(k), k, at) { draw() } }

    private fun pips(n: Int): List<Offset> = when (n) {
        1 -> listOf(Offset.Zero); 2 -> listOf(Offset(-1f, -1f), Offset(1f, 1f)); 3 -> listOf(Offset(-1f, -1f), Offset.Zero, Offset(1f, 1f)); 4 -> listOf(Offset(-1f, -1f), Offset(1f, 1f), Offset(-1f, 1f), Offset(1f, -1f))
        5 -> listOf(Offset(-1f, -1f), Offset(1f, 1f), Offset(-1f, 1f), Offset(1f, -1f), Offset.Zero); else -> listOf(-1f, 0f, 1f).flatMap { listOf(Offset(-0.85f, it), Offset(0.85f, it)) }
    }

    fun star(d: DrawScope, p: Offset, q: Float, col: Color, turn: Float) = with(d) {
        if (q < 0.5f) return@with
        rotate(turn * 0.3f, p) { drawPath(Path().apply { for (i in 0 until 10) { val a = -PI.toFloat() / 2 + PI.toFloat() * i / 5; val w = if (i % 2 == 0) q else q * 0.5f; val o = p + Offset(cos(a), sin(a)) * w; if (i == 0) moveTo(o.x, o.y) else lineTo(o.x, o.y) }; close() }, col); drawPath(Path().apply { for (i in 0 until 10) { val a = -PI.toFloat() / 2 + PI.toFloat() * i / 5; val w = if (i % 2 == 0) q else q * 0.5f; val o = p + Offset(cos(a), sin(a)) * w; if (i == 0) moveTo(o.x, o.y) else lineTo(o.x, o.y) }; close() }, col, style = Stroke(q * 0.3f, join = StrokeJoin.Round)) }
    }

    private fun flake(d: DrawScope, p: Offset, q: Float, al: Float, turn: Float) = with(d) { rotate(turn, p) { for (i in 0 until 3) { val a = PI.toFloat() * i / 3; val v = Offset(cos(a), sin(a)) * q; drawLine(Color.White.copy(alpha = al), p - v, p + v, q * 0.28f, StrokeCap.Round) }; drawCircle(Color.White.copy(alpha = al), q * 0.30f, p) } }

    fun cloud(d: DrawScope, p: Offset, q: Float, al: Float, top: Color = Color.White, foot: Color = Color(0xFFB9CBE8), locks: Float = 0f) = with(d) {
        val b = Brush.verticalGradient(listOf(top.copy(alpha = 0.98f * al), foot.copy(alpha = 0.98f * al)), p.y - q * 0.7f, p.y + q * (0.45f + 0.12f * locks))
        drawPath(Path().apply {
            addRoundRect(androidx.compose.ui.geometry.RoundRect(p.x - q, p.y - q * 0.12f, p.x + q, p.y + q * 0.45f, CornerRadius(q * 0.3f)))
            addOval(androidx.compose.ui.geometry.Rect(p + Offset(-q * 0.28f, -q * 0.18f), q * 0.46f)); addOval(androidx.compose.ui.geometry.Rect(p + Offset(q * 0.36f, -q * 0.04f), q * 0.34f))
            // (as hair it hangs down a little at both ears)
            if (locks > 0.05f) for (e in intArrayOf(-1, 1)) addOval(androidx.compose.ui.geometry.Rect(p + Offset(e * q * 0.84f, q * (0.22f + 0.14f * locks)), q * 0.25f))
        }, b)
    }

    fun moon(d: DrawScope, p: Offset, q: Float, col: Color) = with(d) {
        val whole = Path().apply { addOval(androidx.compose.ui.geometry.Rect(p, q)) }; val bite = Path().apply { addOval(androidx.compose.ui.geometry.Rect(p + Offset(q * 0.48f, -q * 0.22f), q * 0.80f)) }
        drawPath(Path.combine(androidx.compose.ui.graphics.PathOperation.Difference, whole, bite), col)
    }

    /** The clock it takes down: on a thread from the edge, wound up, then tucked in where it stays ([CLOCK_AT], in the island's own glass). */
    private fun clock(d: DrawScope, s: Float, c: Offset, r: Float, kin: Kin, fade: Float, bells: Boolean) = with(d) {
        val down = smooth(0.26f, 0.62f, s); if (down <= 0f) return@with
        val over = bump(0.58f, 0.80f, s) * 0.10f
        val tuck = if (bells) smooth(1.76f, 2.00f, s) else smooth(1.38f, 1.70f, s); val rings = if (bells) BuddyMoves.hold(1.34f, 1.38f, 1.62f, 1.70f, s) else 0f
        val p = c + Offset(r * (1.92f + (CLOCK_AT - 1.92f) * tuck), r * (-3.4f * (1 - down) + over * 2f)); val q = r * (0.74f + (CLOCK_R - 0.74f) * tuck)
        // (from here on the island draws it itself)
        val al = fade * if (s > KEPT) 0f else 1f
        if (al <= 0f) return@with
        val swing = 9f * sin((s - 0.3f) * 9f) * (1f - smooth(0.5f, 1.25f, s)) * down + 13f * sin(s * 95f) * rings
        // (the thread, until it is let go of)
        val th = 1f - smooth(0.72f, 0.84f, s); if (th > 0f) drawLine(kin.light.copy(alpha = 0.7f * th * al), Offset(p.x, p.y - q), Offset(p.x - r * 0.1f, p.y - q - r * 4f), r * 0.05f)
        rotate(swing, p - Offset(0f, q)) {
            if (rings > 0.1f) for (side in intArrayOf(-1, 1)) for (i in 0 until 3) { val an = -PI.toFloat() / 2 + side * (0.14f + 0.22f * i); val v = Offset(cos(an), sin(an)); drawLine(Gold.copy(alpha = 0.95f * rings * al), p + v * (q * 1.34f), p + v * (q * (1.56f + 0.10f * sin(s * 60f + i))), q * 0.10f, StrokeCap.Round) }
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
    fun room(a: Act, s: Float): Float = when (a) {
        Act.Calendar -> if (s in 0.05f..2.8f) 1.32f else 0f; Act.Pc -> if (s in 0.02f..2.6f) 1.30f else 0f; Act.Play -> if (s in 0.1f..1.1f) 0.75f else 0f; Act.Pause -> if (s in 0.02f..1.5f) 0.90f else 0f; Act.Skip -> if (s in 0.1f..1.1f) 0.62f else 0f
        Act.Louder, Act.Love, Act.Party, Act.Dance, Act.Wind, Act.Ring -> 0.45f; Act.Rain, Act.Night -> 0.55f; Act.Hot -> 1.02f; Act.Done, Act.Think, Act.Lost, Act.Listen, Act.Nod, Act.Hello, Act.Me, Act.Bye, Act.Storm, Act.Search -> 0.32f; Act.Like, Act.Sun -> 0.35f; Act.Snow, Act.Cloud -> 0.30f; else -> 0.10f
    }

    /** Where the clock ends up beside it, and its size there, in its own radius. */
    const val CLOCK_AT = 2.0f
    const val CLOCK_R = 0.44f
    const val KEPT = 2.05f

    /** A slip of paper that comes down into its hands, is read, folded, and goes into it. */
    private fun note(d: DrawScope, s: Float, c: Offset, r: Float, fade: Float) = with(d) {
        val down = smooth(0.06f, 0.46f, s); val fold = smooth(0.86f, 1.00f, s); val into = smooth(0.96f, 1.12f, s); val al = smooth(0.04f, 0.07f, s) * (1f - smooth(1.08f, 1.14f, s)) * fade; if (al <= 0.01f) return@with
        val sway = sin(s * 9f) * (1f - down); val p = c + Offset(r * (1.6f * (1f - smooth(0.45f, 1f, down)) + 0.14f * sway), r * (-3.0f * (1f - smooth(0f, 0.78f, down)) + 0.76f - 0.40f * into)); val k = (1f - 0.72f * into) * smooth(0.02f, 0.16f, s)
        val w = r * 0.46f * k; val h = r * 0.36f * k * (1f - 0.5f * fold)
        rotate(24f * sway - 4f, p) {
            drawRoundRect(Color(0xFF0A1434).copy(alpha = 0.28f * al), p - Offset(w, h - r * 0.05f), Size(2 * w, 2 * h), CornerRadius(r * 0.07f)); drawRoundRect(Brush.verticalGradient(listOf(Color.White, Color(0xFFD5E1F5)), p.y - h, p.y + h), p - Offset(w, h), Size(2 * w, 2 * h), CornerRadius(r * 0.07f), alpha = al)
            for (i in 0 until 3) if (fold < 0.5f) { val y = p.y + h * (-0.50f + 0.48f * i); val u = smooth(0.50f + 0.12f * i, 0.64f + 0.12f * i, s); drawLine(Color(0xFF9DAACB).copy(alpha = 0.8f * al), Offset(p.x - w * 0.70f, y), Offset(p.x + w * (if (i == 2) 0.1f else 0.70f), y), r * 0.055f, StrokeCap.Round); if (u > 0.02f) drawLine(Color(0xFF3567D6).copy(alpha = al), Offset(p.x - w * 0.70f, y), Offset(p.x - w * 0.70f + (w * (if (i == 2) 0.8f else 1.4f)) * u, y), r * 0.055f, StrokeCap.Round) }
        }
    }

    /** The day's own leaf, held up beside it: its number large enough to be read from the sofa. */
    private fun leaf(d: DrawScope, s: Float, c: Offset, r: Float, kin: Kin, fade: Float, day: Int) = with(d) {
        val down = smooth(0.08f, 0.52f, s); val gone = smooth(2.7f, 3.05f, s); val al = smooth(0.05f, 0.12f, s) * fade; if (al <= 0.01f || gone > 0.97f) return@with
        val tap = maxOf(bump(0.98f, 1.14f, s), bump(1.20f, 1.38f, s)); val sway = sin(s * 6f) * (1f - down) * 0.5f
        val p = c + Offset(r * (1.72f + sway + 0.05f * tap), r * (-2.9f * (1 - down) - 0.10f - 0.4f * gone)); val w = r * 0.58f * (1f + 0.07f * tap) * (1f - gone); val h = r * 0.66f * (1f + 0.07f * tap) * (1f - gone)
        rotate(sway * 34f + 4f + 7f * tap, p) {
            drawRoundRect(Color.Black.copy(alpha = 0.25f * al), p - Offset(w, h - r * 0.06f), Size(2 * w, 2 * h), CornerRadius(r * 0.15f)); drawRoundRect(Brush.verticalGradient(listOf(Color.White, Color(0xFFDCE6F8)), p.y - h, p.y + h), p - Offset(w, h), Size(2 * w, 2 * h), CornerRadius(r * 0.15f), alpha = al)
            drawPath(Path().apply { addRoundRect(androidx.compose.ui.geometry.RoundRect(p.x - w, p.y - h, p.x + w, p.y - h * 0.50f, CornerRadius(r * 0.15f), CornerRadius(r * 0.15f), CornerRadius.Zero, CornerRadius.Zero)) }, Brush.verticalGradient(listOf(Color(0xFFFF8597), Color(0xFFF0506E)), p.y - h, p.y - h * 0.5f), alpha = al)
            for (e in intArrayOf(-1, 1)) drawLine(Color.White.copy(alpha = al), p + Offset(e * w * 0.5f, -h * 1.12f), p + Offset(e * w * 0.5f, -h * 0.80f), r * 0.07f, StrokeCap.Round)
            val n = day.toString(); val q = h * 0.42f; val step = q * 1.16f; val o = p + Offset(0f, h * 0.24f); for ((i, ch) in n.withIndex()) digit(this, o + Offset((i - (n.length - 1) / 2f) * step, 0f), q * (1f + 0.10f * tap), ch - '0', Color(0xFF22376B).copy(alpha = al))
        }
    }

    /** One figure, drawn with a round pen; [q]: half its height. */
    fun digit(d: DrawScope, o: Offset, q: Float, n: Int, col: Color) = with(d) {
        val w = q * 0.50f
        fun Path.to(x: Float, y: Float) = lineTo(o.x + w * x, o.y + q * y)
        fun Path.at(x: Float, y: Float) = moveTo(o.x + w * x, o.y + q * y)
        fun Path.by(a: Float, b: Float, e: Float, f: Float, x: Float, y: Float) = cubicTo(o.x + w * a, o.y + q * b, o.x + w * e, o.y + q * f, o.x + w * x, o.y + q * y)
        val p = Path().apply { when (n) {
            0 -> { at(0f, -0.9f); by(1.3f, -0.9f, 1.3f, 0.9f, 0f, 0.9f); by(-1.3f, 0.9f, -1.3f, -0.9f, 0f, -0.9f) }
            1 -> { at(-0.6f, -0.5f); to(0.15f, -0.9f); to(0.15f, 0.9f) }
            2 -> { at(-0.9f, -0.45f); by(-0.8f, -1.1f, 0.9f, -1.1f, 0.9f, -0.38f); by(0.9f, 0.1f, -0.4f, 0.4f, -0.9f, 0.9f); to(0.95f, 0.9f) }
            3 -> { at(-0.85f, -0.62f); by(-0.5f, -1.1f, 0.85f, -1.0f, 0.80f, -0.45f); by(0.78f, -0.1f, 0.2f, -0.06f, -0.15f, -0.06f); by(0.4f, -0.06f, 0.95f, 0.05f, 0.95f, 0.42f); by(0.95f, 1.08f, -0.6f, 1.05f, -0.95f, 0.55f) }
            4 -> { at(0.45f, 0.9f); to(0.45f, -0.9f); to(-1.0f, 0.38f); to(1.05f, 0.38f) }
            5 -> { at(0.80f, -0.9f); to(-0.70f, -0.9f); to(-0.82f, -0.12f); by(-0.3f, -0.42f, 0.95f, -0.38f, 0.95f, 0.30f); by(0.95f, 1.08f, -0.6f, 1.05f, -0.95f, 0.58f) }
            6 -> { at(0.65f, -0.85f); by(-0.5f, -0.7f, -0.95f, -0.1f, -0.95f, 0.30f); by(-0.95f, 1.1f, 0.95f, 1.1f, 0.95f, 0.30f); by(0.95f, -0.35f, -0.75f, -0.35f, -0.95f, 0.25f) }
            7 -> { at(-0.95f, -0.9f); to(0.95f, -0.9f); by(0.3f, -0.2f, -0.15f, 0.3f, -0.25f, 0.9f) }
            8 -> { at(0f, -0.06f); by(-1.1f, -0.15f, -1.0f, -0.9f, 0f, -0.9f); by(1.0f, -0.9f, 1.1f, -0.15f, 0f, -0.06f); by(-1.35f, 0.05f, -1.2f, 0.9f, 0f, 0.9f); by(1.2f, 0.9f, 1.35f, 0.05f, 0f, -0.06f) }
            else -> { at(-0.65f, 0.85f); by(0.5f, 0.7f, 0.95f, 0.1f, 0.95f, -0.30f); by(0.95f, -1.1f, -0.95f, -1.1f, -0.95f, -0.30f); by(-0.95f, 0.35f, 0.75f, 0.35f, 0.95f, -0.25f) }
        } }
        drawPath(p, col, style = Stroke(q * 0.30f, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}
