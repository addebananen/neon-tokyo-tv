package com.lumera.app.assist

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.lerp
import com.lumera.app.assist.BuddyMoves.hold
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.sin

/** Where it is just now, for what it holds and wears to sit right on it. */
internal class Pose(
    val c: Offset, val r: Float, val kin: Kin, val fade: Float,
    /** The top of its head, and how it is tilted there, in degrees. */
    val top: Offset, val tilt: Float,
    val left: Offset, val right: Offset, val eyeL: Offset, val eyeR: Offset,
    /** How much of its hat is on. */ val hat: Float,
    /** Where it stands, whatever it does to its height: what is beside it does not move with that. */ val still: Offset = c
)

/**
 * What it holds, wears and is surrounded by in the acts of [BuddyMoves]: small, round and made of
 * the same light as itself. Everything follows its hands and head, so nothing ever floats beside it.
 */
internal object BuddyThings {
    private const val TAU = 2 * PI.toFloat()
    private val Gold = Color(0xFFFFD27A); private val Rose = Color(0xFFFF7FA8); private val Cream = Color(0xFFFFF6E2); private val Night = Color(0xFF15204A); private val Sea = Color(0xFF7FE0FF); private val Mint = Color(0xFF8FF0C8); private val Lilac = Color(0xFFC3A4FF)
    private val Confetti = listOf(Gold, Rose, Sea, Mint, Lilac)
    private fun frac(x: Float) = x - floor(x)
    private fun up(c: Color, k: Float) = lerp(c, Color.White, k)
    private fun low(c: Color, k: Float) = lerp(c, Color(0xFF1A1440), k)
    private fun shaded(c: Color, top: Float, foot: Float) = Brush.verticalGradient(listOf(up(c, 0.35f), c, low(c, 0.22f)), top, foot)

    /** [draw] at [k] of its size, seen from [at]: a thing in its hands comes and goes by growing, never as a ghost of itself. */
    private inline fun grown(d: DrawScope, k: Float, at: Offset, crossinline draw: DrawScope.() -> Unit) { if (k > 0.99f) d.draw() else if (k > 0.02f) d.scale(k, k, at) { draw() } }

    /** Behind its body. */
    fun behind(d: DrawScope, a: Act, s: Float, t: Float, p: Pose) = with(d) {
        val r = p.r; val c = p.c; val f = p.fade
        when (a) {
            // drops shaken off as it stops
            Act.Enter -> for (i in 0 until 6) { val u = ((s - 0.21f) / 0.25f); if (u in 0f..1f) { val an = PI.toFloat() * (0.12f + 0.76f * i / 5f); val q = p.still + Offset(-cos(an) * r * (0.85f + 0.75f * u), r * (1.0f - (0.9f + 0.9f * sin(an)) * u * (1f - u) * 1.6f)); drawCircle(p.kin.light.copy(alpha = f), r * (0.10f - 0.02f * (i % 3)) * (1f - u * u), q) } }
            // (two eyes come up over the edge of the die, to see what it came to)
            Act.Dice -> { val k = hold(1.22f, 1.38f, 1.92f, 2.04f, s); if (k > 0.02f) for (e in intArrayOf(-1, 1)) { val q = r * 0.25f; val o = Offset(c.x + e * r * 0.34f, p.top.y + r * (0.20f - 0.30f * k)); val blink = if (s in 1.62f..1.70f) 0.15f else 1f
                drawCircle(Brush.verticalGradient(listOf(lerp(p.kin.deep, p.kin.light, 0.55f), p.kin.deep), o.y - q, o.y + q), q, o, alpha = f); drawCircle(up(p.kin.light, 0.5f).copy(alpha = 0.6f * f), q, o, style = Stroke(r * 0.022f)); val w = q * 0.52f; val h = q * 0.66f * blink; val m = o + Offset(0f, q * 0.16f); drawOval(Color(0xFF0A0A2A).copy(alpha = f), m - Offset(w, h), Size(2 * w, 2 * h)); if (blink > 0.5f) drawCircle(Color.White.copy(alpha = f), w * 0.40f, m + Offset(-w * 0.28f, -h * 0.34f)) } }
            Act.Save -> pop(this, c + Offset(0f, r * 0.1f), r * 1.55f, (s - 1.25f) / 0.55f, Rose, f, r * 0.8f)
            Act.Game -> pop(this, c, r * 1.75f, (s - 2.2f) / 0.65f, Gold, f, r * 0.8f)
            Act.Me -> pop(this, c + Offset(0f, -r * 0.1f), r * 1.6f, (s - 0.30f) / 0.5f, Gold, f, r * 0.7f)
            Act.Morning -> { val u = smooth(0.7f, 1.6f, s) * (1f - smooth(3.1f, 3.4f, s)); val o = c + Offset(0f, r * (0.75f - 0.55f * u)); val q = r * 1.42f
                if (u > 0.01f) { drawCircle(Brush.radialGradient(0f to Gold.copy(alpha = 0.60f * u * f), 0.5f to Color(0xFFFF9E6B).copy(alpha = 0.26f * u * f), 1f to Color(0xFFFF9E6B).copy(alpha = 0f), center = o, radius = r * 2.5f), r * 2.5f, o)
                    for (i in 0 until 9) { val an = -PI.toFloat() * (0.06f + 0.88f * i / 8f); val k = smooth(1.0f + 0.05f * i, 1.4f + 0.05f * i, s) * u; drawLine(Gold.copy(alpha = 0.85f * k * f), o + Offset(cos(an), sin(an)) * (q * 1.10f), o + Offset(cos(an), sin(an)) * (q * (1.16f + 0.14f * k + 0.03f * sin(t * 4f + i))), r * 0.075f, StrokeCap.Round) } } }
            Act.Night -> { val k = smooth(0.1f, 0.7f, s); BuddyProps.moon(this, c + Offset(-r * 1.15f, -r * (0.45f + 0.45f * k)), r * 0.30f * k, Color(0xFFFFE9B5).copy(alpha = f)); for (i in 0 until 3) { val q = c + Offset(r * (-0.75f - 0.42f * i), -r * (1.30f - 0.62f * (i % 2))); BuddyProps.star(this, q, r * (0.06f + 0.02f * sin(t * 2.6f + i * 2f)) * k, Cream.copy(alpha = 0.9f * f), 0f) } }
            Act.Wind -> for (i in 0 until 5) { val u = frac(s * (0.72f + 0.09f * i) + i * 0.37f); val y = c.y + r * (-0.95f + 0.44f * i); val x = c.x + r * (2.1f - 4.4f * u); val len = r * (0.9f + 0.3f * (i % 2)); val al = sin(PI.toFloat() * u) * 0.75f * f
                drawPath(Path().apply { moveTo(x + len, y); cubicTo(x + len * 0.6f, y - r * 0.10f, x + len * 0.3f, y + r * 0.08f, x, y - r * 0.02f); if (i % 2 == 0) cubicTo(x - r * 0.28f, y - r * 0.06f, x - r * 0.26f, y - r * 0.38f, x - r * 0.04f, y - r * 0.30f) }, Color(0xFFD6F2FF).copy(alpha = al), style = Stroke(r * 0.055f, cap = StrokeCap.Round)) }
            Act.Skip, Act.Back -> { val dir = if (a == Act.Skip) 1f else -1f; val run = hold(0.15f, 0.3f, 0.95f, 1.2f, s) * f; if (run > 0.01f) for (i in 0 until 4) { val u = frac(s * 3.4f + i * 0.29f); val y = c.y + r * (-0.45f + 0.34f * i); val x = c.x - dir * r * (0.95f + 0.75f * u); drawLine(p.kin.light.copy(alpha = 0.85f * (1f - u) * run), Offset(x, y), Offset(x - dir * r * (0.55f - 0.1f * (i % 2)), y), r * 0.07f, StrokeCap.Round) } }
            Act.Hot -> for (i in intArrayOf(0, 2)) { val x = c.x + r * (-0.7f + 0.7f * i); val u = frac(s * 0.55f + i * 0.33f); drawPath(Path().apply { val y = c.y - r * (1.0f + 0.45f * u); moveTo(x, y); cubicTo(x + r * 0.14f, y - r * 0.12f, x - r * 0.14f, y - r * 0.24f, x, y - r * 0.38f) }, Color(0xFFFFB48A).copy(alpha = 0.65f * sin(PI.toFloat() * u) * f), style = Stroke(r * 0.06f, cap = StrokeCap.Round)) }
            Act.Pc -> screen(this, s, t, p)
            Act.Dance, Act.Louder -> { val k = if (a == Act.Louder) hold(0.15f, 0.3f, 1.3f, 1.7f, s) else 1f; for (i in 0 until 4) { val u = frac(s * 0.62f + i * 0.25f); val side = if (i % 2 == 0) 1f else -1f; note(this, c + Offset(side * r * (1.05f + 0.35f * u + 0.10f * sin(s * 5f + i)), r * (0.35f - 1.55f * u)), r * 0.30f, Confetti[i % 5].copy(alpha = sin(PI.toFloat() * u) * k * f), side * 12f + 10f * sin(s * 6f + i), i % 2 == 0) } }
            else -> Unit
        }
    }

    /** In front of its body, under its hands. */
    fun under(d: DrawScope, a: Act, s: Float, t: Float, p: Pose, turns: Float) = with(d) {
        val r = p.r; val c = p.c; val f = p.fade
        if (p.hat > 0.02f) when (a) { Act.Night -> nightcap(this, p, t); Act.Party -> partyHat(this, p); else -> Unit }
        when (a) {
            Act.Film -> bucket(this, s, p)
            Act.Game -> pad(this, s, p)
            Act.Read -> { val k = hold(0.1f, 0.35f, 2.4f, 2.7f, s); glasses(this, p, smooth(0f, 1f, k), dark = false); page(this, p, k, s) }
            Act.Save -> book(this, s, p)
            Act.Cold -> scarf(this, s, p)
            Act.Remind -> { val u = smooth(1.14f, 1.46f, s); val on = smooth(1.42f, 1.56f, s) * (1f - smooth(2.42f, 2.64f, s)); val o = c + Offset(0f, r * (0.46f + 0.22f * u))
                if (s in 1.13f..1.5f) drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.9f * f * (1f - on)), Color.White.copy(alpha = 0f)), o, r * 0.18f), r * 0.18f, o)
                if (on > 0.02f) { drawCircle(Brush.radialGradient(listOf(Gold.copy(alpha = 0.75f * on * f), Gold.copy(alpha = 0f)), o, r * 0.52f), r * 0.52f, o); bell(this, c + Offset(0f, r * 0.71f), r * 0.20f * on * (1f + 0.10f * bump(1.44f, 1.66f, s)), 16f * sin(s * 15f) * (1f - smooth(1.5f, 2.4f, s)), f) } }
            Act.Clock -> { val k = hold(0.1f, 0.3f, 2.1f, 2.4f, s); if (k > 0.02f) watch(this, p.left + Offset(-r * 0.56f, -r * 0.06f) * k, r * k, 0.62f + 0.38f * smooth(0.95f, 1.10f, s) + 0.10f * bump(1.04f, 1.26f, s), p, s) }
            Act.Sun -> glasses(this, p, smooth(0.62f, 1.25f, s), dark = true, drop = if (s < 3.4f) 0f else hold(0.3f, 0.5f, 1.5f, 1.7f, (s - 3.4f) % 5.4f))
            Act.Rain -> umbrella(this, s, t, p)
            Act.Hot -> { val m = p.right; val k = smooth(0.5f, 0.7f, s); if (k > 0.02f) rotate(34f - 26f * sin(s * 4.4f), m) { fan(this, m, r * k, f) }
                val u = frac((s - 0.9f) / 2.0f); if (s > 0.9f) drop(this, p.eyeL + Offset(-r * 0.20f - r * 0.10f * u, -r * 0.42f + r * 0.62f * u * u), r * 0.085f * smooth(0f, 0.25f, u) * (1f - smooth(0.85f, 1f, u)), Color(0xFFE2F7FF), f) }
            else -> Unit
        }
    }

    /** In front of everything. */
    fun before(d: DrawScope, a: Act, s: Float, t: Float, p: Pose, level: Float) = with(d) {
        val r = p.r; val c = p.c; val f = p.fade
        when (a) {
            Act.Nod -> pop(this, p.right + Offset(r * 0.16f, -r * 0.30f), r * 0.34f, (s - 0.34f) / 0.45f, Gold, f)
            Act.Hello -> { val k = hold(0.2f, 0.3f, 1.6f, 1.9f, s) * f; for (i in intArrayOf(-1, 1)) { val w = frac(s * 2.2f); drawArc(p.kin.light.copy(alpha = 0.9f * (1f - w) * k), if (i > 0) -28f else 152f, 56f, false, p.right - Offset(r * (0.28f + 0.14f * w), r * (0.28f + 0.14f * w)), Size(2 * r * (0.28f + 0.14f * w), 2 * r * (0.28f + 0.14f * w)), style = Stroke(r * 0.045f, cap = StrokeCap.Round)) } }
            // what is heard comes in to its hand
            Act.Listen -> { val k = smooth(0.1f, 0.3f, s) * f; for (i in 0 until 3) { val u = 1f - frac(s * 1.1f + i / 3f); val q = r * (0.30f + 0.55f * u); drawArc(p.kin.light.copy(alpha = (0.25f + 0.75f * level) * sin(PI.toFloat() * u) * k), -36f, 72f, false, p.right - Offset(q, q), Size(2 * q, 2 * q), style = Stroke(r * (0.045f + 0.04f * level), cap = StrokeCap.Round)) } }
            Act.Think -> for (i in 0 until 3) { val b = abs(sin(s * 3.4f - i * 0.75f)); val k = smooth(0.15f + 0.1f * i, 0.35f + 0.1f * i, s) * f; val q = p.still + Offset(r * (0.94f + 0.38f * i), r * (-0.84f - 0.20f * i - 0.16f * b)); drawCircle(Brush.verticalGradient(listOf(up(p.kin.light, 0.6f), p.kin.light), q.y - r * 0.15f, q.y + r * 0.15f), r * (0.115f + 0.036f * i) * k, q) }
            Act.Lost -> { val k = hold(0.15f, 0.32f, 1.9f, 2.2f, s); question(this, c + Offset(r * (0.98f + 0.27f * smooth(1.04f, 1.22f, s)), -r * (0.80f + 0.18f * k) + r * 0.05f * sin(s * 4f)), r * 0.42f * k, Gold.copy(alpha = f), 10f + 8f * sin(s * 4f)) }
            Act.Sorry -> { val u = frac((s - 0.3f) / 0.95f); if (s in 0.3f..2.2f) drop(this, c + Offset(r * 0.74f, r * (-0.55f + 0.55f * u)), r * 0.13f * smooth(0f, 0.25f, u) * (1f - smooth(0.8f, 1f, u)), Color(0xFFD8F4FF), f) }
            Act.Laugh -> { val k = hold(0.2f, 0.35f, 1.8f, 2.1f, s); for (side in intArrayOf(-1, 1)) for (i in 0 until 2) { val u = frac(s * 1.5f + i * 0.5f + side * 0.13f); val e = if (side < 0) p.eyeL else p.eyeR; drop(this, e + Offset(side * r * (0.22f + 0.50f * u), r * (-0.05f - 0.42f * u + 0.85f * u * u)), r * 0.085f * k * (1f - 0.5f * u), Color(0xFFE2F7FF), f) } }
            Act.Love -> { val k = smooth(0.62f, 1.25f, s); val o = 1f - smooth(2.1f, 2.5f, s); if (k > 0f) for (i in 0 until 7) { val an = -PI.toFloat() * (0.02f + 0.96f * i / 6f); val q = c + Offset(cos(an), sin(an) * 0.96f) * (r * (0.85f + 0.95f * k + (if (i == 3) 0.18f * k else 0f))) + Offset(0f, r * 0.09f * sin(t * 3f + i)); val big = (if (i == 3) 0.30f else 0.15f + 0.04f * (i % 2)) * r * k * o; if (i % 2 == 1) heart(this, q, big * 1.1f, Rose.copy(alpha = f), 10f * sin(t * 2f + i)) else BuddyProps.star(this, q, big, Gold.copy(alpha = f), t * 40f + i * 20f) } }
            Act.Thanks -> { val u = ((s - 0.9f) / 1.1f).coerceIn(0f, 1f); if (u > 0f && u < 1f) heart(this, c + Offset(r * (1.05f + 0.16f * sin(u * 7f)), -r * (0.35f + 1.0f * u)), r * 0.24f * smooth(0f, 0.2f, u) * (1f - smooth(0.75f, 1f, u)), Rose.copy(alpha = f), 14f * sin(u * 8f)) }
            Act.Shy -> for (i in 0 until 2) { val u = frac(s * 0.55f + i * 0.5f); heart(this, c + Offset(r * (if (i == 0) 0.95f else -0.92f), -r * (0.25f + 0.85f * u)), r * 0.15f * sin(PI.toFloat() * u) * hold(0.2f, 0.4f, 2.1f, 2.5f, s), Rose.copy(alpha = f), 12f * sin(s * 4f + i)) }
            Act.Done -> { val k = smooth(0.20f, 0.42f, s) * (1f - smooth(1.6f, 1.9f, s)); val o = p.still + Offset(r * 1.05f, -r * 0.95f); val q = r * 0.34f * k * (1f + 0.18f * bump(0.38f, 0.6f, s))
                if (k > 0.02f) { drawCircle(shaded(Color(0xFF3FD69B), o.y - q, o.y + q), q, o, alpha = f); val u = smooth(0.36f, 0.56f, s); val a1 = o + Offset(-q * 0.42f, q * 0.04f); val b1 = o + Offset(-q * 0.10f, q * 0.36f); val e1 = o + Offset(q * 0.46f, -q * 0.34f); drawPath(Path().apply { moveTo(a1.x, a1.y); val m = a1 + (b1 - a1) * (u * 2.4f).coerceAtMost(1f); lineTo(m.x, m.y); if (u > 0.42f) { val n = b1 + (e1 - b1) * ((u - 0.42f) / 0.58f); lineTo(n.x, n.y) } }, Color.White.copy(alpha = f), style = Stroke(q * 0.24f, cap = StrokeCap.Round, join = StrokeJoin.Round)) }
                pop(this, o, r * 0.75f, (s - 0.40f) / 0.5f, Mint, f, from = 0.62f) }
            Act.Pause -> { val k = smooth(0.0f, 0.10f, s) * (1f - smooth(1.36f, 1.55f, s)); val slap = bump(0.14f, 0.34f, s); val o = p.still + Offset(r * (1.68f + 0.06f * slap), r * (0f - 0.5f * (1f - smooth(0f, 0.14f, s)))); val h = r * 0.34f * (1f - 0.18f * slap) * k; val w = r * 0.095f * (1f + 0.25f * slap) * k
                if (k > 0.02f) for (e in intArrayOf(-1, 1)) drawRoundRect(Color.White.copy(alpha = f), o + Offset(e * r * 0.17f * k - w, -h), Size(2 * w, 2 * h), CornerRadius(w * 0.7f)); pop(this, o, r * 0.62f, (s - 0.16f) / 0.34f, Color.White, f, from = 0.74f, free = 4) }
            Act.Play -> { val u = ((s - 0.22f) / 0.9f).coerceIn(0f, 1f); val k = smooth(0.18f, 0.32f, s) * (1f - smooth(0.9f, 1.25f, s)); val o = p.still + Offset(r * (1.25f + 0.55f * u * (2 - u)), -r * 0.05f); val q = r * 0.30f * k
                triangle(this, o, q, Color.White.copy(alpha = f)) }
            Act.Skip, Act.Back -> { val dir = if (a == Act.Skip) 1f else -1f; val k = hold(0.2f, 0.35f, 0.95f, 1.25f, s); for (i in 0 until 2) { val u = frac(s * 2.6f - i * 0.28f); val o = c + Offset(dir * r * (1.38f + 0.34f * i + 0.10f * u), 0f); val q = r * 0.19f * k; drawPath(Path().apply { moveTo(o.x - dir * q * 0.6f, o.y - q); lineTo(o.x + dir * q * 0.5f, o.y); lineTo(o.x - dir * q * 0.6f, o.y + q) }, Color.White.copy(alpha = (0.45f + 0.55f * (1f - u)) * k * f), style = Stroke(r * 0.09f, cap = StrokeCap.Round, join = StrokeJoin.Round)) } }
            Act.Search -> lens(this, s, p)
            Act.Night -> { val br = sin((s - 1.7f) * 1.9f); val k = smooth(1.9f, 2.4f, s) * f
                if (k > 0.01f) { val m = Offset((p.eyeL.x + p.eyeR.x) / 2 + r * 0.16f, (p.eyeL.y + p.eyeR.y) / 2 + r * 0.24f); val q = r * (0.20f + 0.11f * br); val o = m + Offset(q * 0.7f, q * 0.25f); drawCircle(Brush.radialGradient(0.4f to Color.White.copy(alpha = 0.12f * k), 1f to Color(0xFFD6F2FF).copy(alpha = 0.60f * k), center = o, radius = q), q, o); drawCircle(Color.White.copy(alpha = 0.75f * k), q, o, style = Stroke(r * 0.025f)); drawCircle(Color.White.copy(alpha = 0.95f * k), q * 0.16f, o + Offset(-q * 0.38f, -q * 0.40f)) }
                for (i in 0 until 3) { val u = frac(s * 0.30f + i / 3f); zed(this, c + Offset(r * (1.28f + 0.62f * u), -r * (0.20f + 1.45f * u)), r * (0.09f + 0.10f * u), Cream.copy(alpha = sin(PI.toFloat() * u) * smooth(2.0f, 2.6f, s) * f)) } }
            Act.Cold -> { val u = frac(s * 0.8f); for (i in 0 until 2) drawCircle(Color.White.copy(alpha = 0.42f * (1f - u) * smooth(0.4f, 0.8f, s) * f), r * (0.08f + 0.16f * u) * (1f - 0.25f * i), Offset((p.eyeL.x + p.eyeR.x) / 2 + r * (0.22f + 0.62f * u + 0.10f * i), (p.eyeL.y + p.eyeR.y) / 2 + r * (0.28f - 0.16f * u + 0.10f * i))) }
            Act.Storm -> { val k = s % BuddyMoves.STORM; val fl = maxOf(hold(1.22f, 1.24f, 1.36f, 1.42f, k), 0.8f * bump(1.48f, 1.62f, k)); val o = p.still + Offset(r * (0.10f + 0.04f * sin(t)), -r * 1.82f); val on = smooth(0f, 0.3f, s) * f
                if (fl > 0.01f) { drawCircle(Brush.radialGradient(listOf(Color(0xFFFFF7D6).copy(alpha = 0.55f * fl * f), Color(0xFFFFF7D6).copy(alpha = 0f)), o, r * 3.4f), r * 3.4f, o); val b = o + Offset(r * 0.52f, r * 0.20f); val z = r * 1.6f; val b2 = b + Offset(r * 0.42f, 0f); val zig = Path().apply { moveTo(b2.x + z * 0.10f, b2.y); lineTo(b2.x - z * 0.16f, b2.y + z * 0.44f); lineTo(b2.x + z * 0.02f, b2.y + z * 0.42f); lineTo(b2.x - z * 0.10f, b2.y + z * 0.90f); lineTo(b2.x + z * 0.28f, b2.y + z * 0.30f); lineTo(b2.x + z * 0.09f, b2.y + z * 0.32f); lineTo(b2.x + z * 0.26f, b2.y); close() }; if (fl > 0.4f) { drawPath(zig, Color(0xFFFFF7D6).copy(alpha = 0.55f * fl * f), style = Stroke(r * 0.14f, join = StrokeJoin.Round)); drawPath(zig, Color(0xFFFFE27A).copy(alpha = f)) } }
                BuddyProps.cloud(this, o, r * 0.60f, on, Color(0xFF8D9CC4), Color(0xFF55628C)) }
            Act.Party -> { for (i in 0 until 22) { val g = frac(i * 0.618f); val h1 = frac(sin(i * 12.99f + 4.1f) * 43758.5f); val u = frac((s - 0.12f) * (0.40f + 0.22f * h1) + h1); if (s < 0.12f) continue; val x = c.x + r * ((if (g < 0.5f) -1f else 1f) * (0.78f + 3.0f * abs(g - 0.5f)) + 0.16f * sin(s * 4f + i)); val y = c.y + r * (-2.0f + 3.3f * u); rotate(s * 260f * (if (i % 2 == 0) 1 else -1) + i * 40f, Offset(x, y)) { val h = r * 0.06f * (0.3f + 0.7f * abs(cos(s * 7f + i))); drawRoundRect(Confetti[i % 5].copy(alpha = sin(PI.toFloat() * u).coerceIn(0f, 1f) * (1f - smooth(3.2f, 3.6f, s)) * f), Offset(x - r * 0.07f, y - h), Size(r * 0.14f, 2 * h), CornerRadius(r * 0.02f)) } } }
            Act.Quieter -> { val k = hold(0.3f, 0.45f, 1.2f, 1.5f, s); for (i in 0 until 3) { val an = (-0.5f + 0.5f * i) * 0.9f; val o = c + Offset(r * 0.72f, r * 0.10f); val u = frac(s * 1.6f); drawLine(Color.White.copy(alpha = (1f - u) * k * f), o + Offset(cos(an), sin(an)) * (r * (0.42f + 0.16f * u)), o + Offset(cos(an), sin(an)) * (r * (0.58f + 0.22f * u)), r * 0.055f, StrokeCap.Round) } }
            else -> Unit
        }
    }

    // ---- what they are made of ----

    /** Small rays and dots from [o], once: [u] 0..1. */
    private fun pop(d: DrawScope, o: Offset, q: Float, u: Float, col: Color, f: Float, limit: Float = q, from: Float = 0.35f, free: Int = -1) = with(d) {
        if (u <= 0f || u >= 1f) return@with
        // (they grow thin as they go, not pale: pale gold on a dark room is mud)
        val e = 1f - (1f - u) * (1f - u); val k = 1f - smooth(0.75f, 1f, u); val w = (if (q > limit) limit * 0.13f else q * 0.12f) * (1f - 0.75f * u)
        for (i in 0 until 8) { if (i == free) continue; val an = TAU * i / 8 + 0.2f; val v = Offset(cos(an), sin(an)); if (i % 2 == 0) drawLine(up(col, 0.25f).copy(alpha = k * f), o + v * (q * (from + (0.90f - from) * e)), o + v * (q * (from + (0.90f - from) * e + (0.10f + 0.20f * e) * (1f - u))), w, StrokeCap.Round) else drawCircle(up(col, 0.45f).copy(alpha = k * f), w * 0.72f, o + v * (q * (from + 0.05f + (1.05f - from) * e))) }
    }

    fun heart(d: DrawScope, o: Offset, q: Float, col: Color, turn: Float) = with(d) {
        if (q < 0.5f) return@with
        rotate(turn, o) { val h = Path().apply { moveTo(o.x, o.y + q * 0.88f); cubicTo(o.x - q * 1.5f, o.y - q * 0.05f, o.x - q * 0.85f, o.y - q * 1.15f, o.x, o.y - q * 0.38f); cubicTo(o.x + q * 0.85f, o.y - q * 1.15f, o.x + q * 1.5f, o.y - q * 0.05f, o.x, o.y + q * 0.88f); close() }
            drawPath(h, Brush.verticalGradient(listOf(up(col, 0.30f).copy(alpha = col.alpha), col), o.y - q, o.y + q)); drawCircle(Color.White.copy(alpha = 0.75f * col.alpha), q * 0.15f, o + Offset(-q * 0.42f, -q * 0.38f)) }
    }

    private fun drop(d: DrawScope, o: Offset, q: Float, col: Color, f: Float) = with(d) {
        if (q < 0.5f) return@with
        drawPath(Path().apply { moveTo(o.x, o.y - q * 1.7f); cubicTo(o.x + q * 0.25f, o.y - q * 0.9f, o.x + q, o.y - q * 0.4f, o.x + q, o.y + q * 0.1f); cubicTo(o.x + q, o.y + q * 1.2f, o.x - q, o.y + q * 1.2f, o.x - q, o.y + q * 0.1f); cubicTo(o.x - q, o.y - q * 0.4f, o.x - q * 0.25f, o.y - q * 0.9f, o.x, o.y - q * 1.7f); close() }, Brush.verticalGradient(listOf(Color.White, col, lerp(col, Color(0xFF4AA8F0), 0.45f)), o.y - q * 1.6f, o.y + q), alpha = f)
        drawCircle(Color.White.copy(alpha = 0.9f * f), q * 0.24f, o + Offset(-q * 0.32f, 0f))
    }

    private fun triangle(d: DrawScope, o: Offset, q: Float, col: Color) = with(d) { if (q > 0.5f) { val p = Path().apply { moveTo(o.x - q * 0.55f, o.y - q * 0.8f); lineTo(o.x + q * 0.8f, o.y); lineTo(o.x - q * 0.55f, o.y + q * 0.8f); close() }; drawPath(p, col); drawPath(p, col, style = Stroke(q * 0.35f, join = StrokeJoin.Round)) } }

    private fun note(d: DrawScope, o: Offset, q: Float, col: Color, turn: Float, two: Boolean) = with(d) {
        rotate(turn, o) { val w = q * 0.30f
            fun head(x: Float, y: Float) = rotate(-20f, Offset(x, y)) { drawOval(col, Offset(x - w, y - w * 0.74f), Size(2 * w, 1.48f * w)) }
            if (two) { head(o.x - q * 0.45f, o.y + q * 0.5f); head(o.x + q * 0.42f, o.y + q * 0.36f); drawLine(col, Offset(o.x - q * 0.20f, o.y + q * 0.45f), Offset(o.x - q * 0.20f, o.y - q * 0.55f), q * 0.13f, StrokeCap.Round); drawLine(col, Offset(o.x + q * 0.67f, o.y + q * 0.32f), Offset(o.x + q * 0.67f, o.y - q * 0.70f), q * 0.13f, StrokeCap.Round); drawLine(col, Offset(o.x - q * 0.20f, o.y - q * 0.52f), Offset(o.x + q * 0.67f, o.y - q * 0.67f), q * 0.26f, StrokeCap.Round) }
            else { head(o.x - q * 0.1f, o.y + q * 0.5f); drawLine(col, Offset(o.x + q * 0.15f, o.y + q * 0.45f), Offset(o.x + q * 0.15f, o.y - q * 0.65f), q * 0.13f, StrokeCap.Round); drawPath(Path().apply { moveTo(o.x + q * 0.15f, o.y - q * 0.65f); quadraticBezierTo(o.x + q * 0.25f, o.y - q * 0.25f, o.x + q * 0.60f, o.y - q * 0.12f) }, col, style = Stroke(q * 0.17f, cap = StrokeCap.Round)) } }
    }

    private fun zed(d: DrawScope, o: Offset, q: Float, col: Color) = with(d) { drawPath(Path().apply { moveTo(o.x - q, o.y - q); lineTo(o.x + q, o.y - q); lineTo(o.x - q, o.y + q); lineTo(o.x + q, o.y + q) }, col, style = Stroke(q * 0.46f, cap = StrokeCap.Round, join = StrokeJoin.Round)) }

    private fun question(d: DrawScope, o: Offset, q: Float, col: Color, turn: Float) = with(d) {
        if (q < 1f) return@with
        rotate(turn, o) { drawPath(Path().apply { moveTo(o.x - q * 0.46f, o.y - q * 0.50f); cubicTo(o.x - q * 0.42f, o.y - q * 1.15f, o.x + q * 0.56f, o.y - q * 1.10f, o.x + q * 0.46f, o.y - q * 0.42f); cubicTo(o.x + q * 0.40f, o.y - q * 0.08f, o.x, o.y - q * 0.06f, o.x, o.y + q * 0.30f) }, col, style = Stroke(q * 0.30f, cap = StrokeCap.Round, join = StrokeJoin.Round)); drawCircle(col, q * 0.18f, o + Offset(0f, q * 0.80f)) }
    }

    private fun bucket(d: DrawScope, s: Float, p: Pose) = grown(d, hold(0.10f, 0.35f, 2.9f, 3.2f, s), p.left + Offset(p.r * 0.26f, p.r * 0.07f)) {
        val k = hold(0.10f, 0.35f, 2.9f, 3.2f, s); if (k < 0.02f) return@grown
        val r = p.r; val o = p.left + Offset(r * 0.26f, r * 0.07f + r * 0.5f * (1 - k)); val w = r * 0.32f; val h = r * 0.30f; val f = p.fade
        val cup = Path().apply { moveTo(o.x - w, o.y - h * 0.7f); lineTo(o.x + w, o.y - h * 0.7f); lineTo(o.x + w * 0.74f, o.y + h); quadraticBezierTo(o.x, o.y + h * 1.14f, o.x - w * 0.74f, o.y + h); close() }
        // the corn, heaped
        for (i in 0 until 9) { val x = o.x + w * (-0.84f + 0.21f * i); val y = o.y - h * (0.80f + 0.34f * sin(PI.toFloat() * i / 8f) + 0.10f * (i % 2)); corn(this, Offset(x, y), r * 0.095f, f, i) }
        drawPath(cup, Brush.verticalGradient(listOf(Color.White, Color(0xFFFFE7E0)), o.y - h, o.y + h), alpha = f)
        clipPath(cup) { for (i in 0 until 4) { val x = o.x + w * (-0.86f + 0.56f * i); drawPath(Path().apply { moveTo(x, o.y - h); lineTo(x + w * 0.28f, o.y - h); lineTo(x + w * 0.28f + (o.x - x) * 0.20f, o.y + h * 1.2f); lineTo(x + (o.x - x) * 0.26f, o.y + h * 1.2f); close() }, Color(0xFFFF5F6D).copy(alpha = f)) }; drawRect(Brush.horizontalGradient(listOf(Color(0xFF3A1030).copy(alpha = 0f), Color(0xFF3A1030).copy(alpha = 0.22f * f)), o.x, o.x + w), Offset(o.x, o.y - h), Size(w, 2.3f * h)) }
        drawLine(Color.White.copy(alpha = 0.9f * f), Offset(o.x - w, o.y - h * 0.7f), Offset(o.x + w, o.y - h * 0.7f), r * 0.05f, StrokeCap.Round)
        // one in its fingers, up in the air, and down where it should; and one that takes the way over its head
        val m = Offset((p.eyeL.x + p.eyeR.x) / 2, (p.eyeL.y + p.eyeR.y) / 2 + r * 0.30f); val q = r * 0.135f
        fun fly(a: Offset, b: Offset, high: Float, u: Float) = a + (b - a) * u - Offset(0f, 4f * high * u * (1f - u))
        val hand = p.c + Offset(r * 0.80f, r * 0.0f)
        when { s in 0.40f..0.60f || s in 1.66f..1.86f -> corn(this, p.right + Offset(0f, -r * 0.20f), q, p.fade, 3)
            s in 0.60f..1.13f -> corn(this, fly(hand, m, r * 1.15f, (s - 0.60f) / 0.53f), q, p.fade, (s * 9).toInt())
            s in 1.86f..2.28f -> corn(this, fly(hand, p.top + Offset(r * 0.16f, -r * 0.10f), r * 0.75f, (s - 1.86f) / 0.42f), q, p.fade, (s * 9).toInt())
            s in 2.28f..2.60f -> corn(this, fly(p.top + Offset(r * 0.16f, -r * 0.10f), m, r * 0.42f, (s - 2.28f) / 0.32f), q, p.fade, (s * 9).toInt()) }
    }

    private fun corn(d: DrawScope, o: Offset, q: Float, f: Float, i: Int) = with(d) { val a = Color(0xFFFFE9A8); for (n in 0 until 3) { val an = TAU * n / 3 + i; drawCircle(up(a, 0.55f - 0.12f * n).copy(alpha = f), q * 0.68f, o + Offset(cos(an), sin(an)) * (q * 0.46f)) }; drawCircle(Color(0xFFF2B84B).copy(alpha = 0.55f * f), q * 0.22f, o) }

    private fun pad(d: DrawScope, s: Float, p: Pose) = grown(d, hold(0.12f, 0.35f, 2.96f, 3.1f, s), (p.left + p.right) / 2f) {
        val r = p.r; val o = (p.left + p.right) / 2f; val f = p.fade; val tilt = kotlin.math.atan2(p.right.y - p.left.y, p.right.x - p.left.x) * 57.3f
        rotate(tilt, o) { val w = r * 0.46f; val h = r * 0.20f
            val b = Path().apply { moveTo(o.x - w * 0.62f, o.y - h); lineTo(o.x + w * 0.62f, o.y - h); cubicTo(o.x + w * 1.05f, o.y - h, o.x + w * 1.20f, o.y + h * 1.5f, o.x + w * 0.90f, o.y + h * 1.5f); cubicTo(o.x + w * 0.66f, o.y + h * 1.5f, o.x + w * 0.6f, o.y + h * 0.62f, o.x + w * 0.36f, o.y + h * 0.62f); lineTo(o.x - w * 0.36f, o.y + h * 0.62f); cubicTo(o.x - w * 0.6f, o.y + h * 0.62f, o.x - w * 0.66f, o.y + h * 1.5f, o.x - w * 0.90f, o.y + h * 1.5f); cubicTo(o.x - w * 1.20f, o.y + h * 1.5f, o.x - w * 1.05f, o.y - h, o.x - w * 0.62f, o.y - h); close() }
            drawPath(b, Brush.verticalGradient(listOf(Color(0xFFF1F4FF), Color(0xFFA9B4E6)), o.y - h, o.y + h * 1.5f), alpha = f); drawPath(b, Color(0xFF26305F).copy(alpha = 0.75f * f), style = Stroke(r * 0.035f))
            val q = r * 0.038f; val x = o.x - w * 0.52f; val y = o.y - h * 0.16f; drawLine(Color(0xFF2B3566).copy(alpha = f), Offset(x - q * 2, y), Offset(x + q * 2, y), q * 1.5f, StrokeCap.Round); drawLine(Color(0xFF2B3566).copy(alpha = f), Offset(x, y - q * 2), Offset(x, y + q * 2), q * 1.5f, StrokeCap.Round)
            val cs = listOf(Color(0xFF2FB98A), Color(0xFFF0507C), Color(0xFF2E9CF0), Color(0xFFF0A020)); for (i in 0 until 4) { val an = TAU * i / 4; val lit = (floor(s * 9f).toInt() % 4) == i; drawCircle(cs[i].copy(alpha = f), q * if (lit) 1.5f else 1.05f, Offset(o.x + w * 0.52f, y) + Offset(cos(an), sin(an)) * (q * 2.2f)) } }
    }

    private fun screen(d: DrawScope, s: Float, t: Float, p: Pose) = grown(d, hold(0.05f, 0.3f, 2.5f, 2.85f, s), p.still + Offset(p.r * 1.90f, p.r * 0.5f)) {
        val k = hold(0.05f, 0.3f, 2.5f, 2.85f, s); if (k < 0.02f) return@grown
        val r = p.r; val kn = if (s in 0.55f..1.25f) abs(sin((s - 0.55f) / 0.7f * 3 * PI.toFloat())) else 0f; val on = smooth(1.28f, 1.42f, s)
        val o = p.still + Offset(r * (1.90f + 0.03f * kn), r * (0.06f + 0.5f * (1 - k))); val w = r * 0.60f; val h = r * 0.42f; val f = p.fade
        if (on > 0.01f) drawCircle(Brush.radialGradient(listOf(Sea.copy(alpha = 0.50f * on * f), Sea.copy(alpha = 0f)), o, r * 1.3f), r * 1.3f, o)
        rotate(-3f * kn, o + Offset(0f, h * 1.6f)) {
            drawRoundRect(Color(0xFF3B4472).copy(alpha = f), o + Offset(-r * 0.07f, h * 0.9f), Size(r * 0.14f, r * 0.24f), CornerRadius(r * 0.03f)); drawRoundRect(Color(0xFF4B5588).copy(alpha = f), o + Offset(-r * 0.27f, h * 0.9f + r * 0.20f), Size(r * 0.54f, r * 0.08f), CornerRadius(r * 0.04f))
            drawRoundRect(Brush.verticalGradient(listOf(Color(0xFF59649A), Color(0xFF2B3360)), o.y - h, o.y + h), o - Offset(w, h), Size(2 * w, 2 * h), CornerRadius(r * 0.12f), alpha = f)
            val i = r * 0.07f; val glass = Path().apply { addRoundRect(RoundRect(Rect(o.x - w + i, o.y - h + i, o.x + w - i, o.y + h - i), CornerRadius(r * 0.07f))) }
            drawPath(glass, Brush.verticalGradient(listOf(lerp(Color(0xFF0B1026), Color(0xFF8FE6FF), on), lerp(Color(0xFF141B38), Color(0xFF3D8BF2), on)), o.y - h, o.y + h), alpha = f)
            // (somebody is home: it has a face, and is glad too)
            val e = on * f; val blink = if (frac(t * 0.5f) < 0.06f) 0.2f else 1f
            if (e > 0.02f) { for (side in intArrayOf(-1, 1)) drawPath(Path().apply { val x = o.x + side * r * 0.20f; val y = o.y - r * 0.02f; moveTo(x - r * 0.08f, y + r * 0.03f); quadraticBezierTo(x, y - r * 0.11f * blink, x + r * 0.08f, y + r * 0.03f) }, Night.copy(alpha = e), style = Stroke(r * 0.045f, cap = StrokeCap.Round)); drawPath(Path().apply { moveTo(o.x - r * 0.06f, o.y + r * 0.10f); quadraticBezierTo(o.x, o.y + r * 0.17f, o.x + r * 0.06f, o.y + r * 0.10f) }, Night.copy(alpha = e), style = Stroke(r * 0.035f, cap = StrokeCap.Round)) }
            drawLine(Color.White.copy(alpha = 0.20f * f), o + Offset(-w * 0.72f, -h * 0.2f), o + Offset(-w * 0.45f, -h * 0.68f), r * 0.06f, StrokeCap.Round)
        }
        if (kn > 0.75f) for (i in -1..1) drawLine(Color.White.copy(alpha = 0.9f * f), o + Offset(-w - r * 0.05f, r * 0.16f * i), o + Offset(-w - r * (0.15f - 0.02f * abs(i)), r * 0.24f * i), r * 0.04f, StrokeCap.Round)
    }

    private fun lens(d: DrawScope, s: Float, p: Pose) = with(d) {
        val k = hold(0.1f, 0.35f, 2.8f, 3.1f, s); if (k < 0.02f) return@with
        val r = p.r; val hand = p.right; val o = hand + (p.eyeR + Offset(-r * 0.01f, r * 0.02f) - hand) * k; val q = r * 0.40f * k; val f = p.fade
        val dir = (hand - o).let { it / it.getDistance().coerceAtLeast(1f) }
        drawLine(Brush.linearGradient(listOf(Color(0xFFB98A5A), Color(0xFF7A4F34)), o + dir * q, hand), o + dir * (q * 1.02f), hand + dir * (r * 0.14f), r * 0.11f, StrokeCap.Round, alpha = f)
        val glass = Path().apply { addOval(Rect(o, q)) }
        clipPath(glass) {
            drawCircle(lerp(p.kin.deep, p.kin.light, 0.66f).copy(alpha = f * if (k > 0.9f) 1f else 0.25f), q, o)
            // its eye in there, as large as a saucer
            val w = r * 0.255f; val h = r * 0.33f; val look = Offset(r * 0.05f * sin(s * 2.5f), 0f); val e = o + look; val ink = lerp(p.kin.deep, Color(0xFF0A0A2A), 0.80f)
            if (k > 0.9f) { drawOval(ink.copy(alpha = f), e - Offset(w, h), Size(2 * w, 2 * h)); drawCircle(Brush.radialGradient(listOf(p.kin.light.copy(alpha = 0.95f * f), p.kin.light.copy(alpha = 0f)), e + Offset(0f, h), w * 1.2f), w * 1.0f, e + Offset(0f, h * 0.60f)); drawCircle(Color.White.copy(alpha = f), w * 0.42f, e + Offset(-w * 0.3f, -h * 0.38f)); drawCircle(Color.White.copy(alpha = 0.9f * f), w * 0.18f, e + Offset(w * 0.38f, h * 0.28f)) }
            drawCircle(Brush.linearGradient(listOf(Color.White.copy(alpha = 0.34f * f), Color.White.copy(alpha = 0f), Color.White.copy(alpha = 0.10f * f)), o - Offset(q, q), o + Offset(q, q)), q, o)
        }
        drawCircle(Brush.verticalGradient(listOf(Color(0xFFFFE9B8), Color(0xFFD79A4A)), o.y - q, o.y + q), q, o, alpha = f, style = Stroke(r * 0.075f))
    }

    private fun glasses(d: DrawScope, p: Pose, k: Float, dark: Boolean, drop: Float = 0f) = with(d) {
        if (k < 0.02f) return@with
        val r = p.r; val lift = Offset(0f, -r * (if (dark) 0.95f else 0.30f) * (1f - k) + r * 0.36f * drop); val f = p.fade * smooth(0f, 0.12f, k); val a = p.eyeL + lift; val b = p.eyeR + lift; val w = r * 0.29f; val h = r * if (dark) 0.235f else 0.27f
        val tilt = kotlin.math.atan2(b.y - a.y, b.x - a.x) * 57.3f
        rotate(tilt, (a + b) / 2f) { val m = (a + b) / 2f; val half = (b - a).getDistance() / 2
            val rim = if (dark) Color(0xFF1B1B3A) else Color(0xFF3B2A5A)
            drawPath(Path().apply { moveTo(m.x - half + w * 0.9f, m.y - h * 0.25f); quadraticBezierTo(m.x, m.y - h * 0.62f, m.x + half - w * 0.9f, m.y - h * 0.25f) }, rim.copy(alpha = f), style = Stroke(r * 0.06f, cap = StrokeCap.Round))
            for (side in intArrayOf(-1, 1)) { val o = Offset(m.x + side * half, m.y); drawLine(rim.copy(alpha = f), o + Offset(side * w * 0.95f, -h * 0.35f), o + Offset(side * (w + r * 0.13f), -h * 0.48f), r * 0.055f, StrokeCap.Round)
                val g = Path().apply { addRoundRect(if (dark) RoundRect(Rect(o.x - w, o.y - h, o.x + w, o.y + h), CornerRadius(w * 0.45f, h * 0.45f), CornerRadius(w * 0.45f, h * 0.45f), CornerRadius(w * 0.95f, h * 1.1f), CornerRadius(w * 0.95f, h * 1.1f)) else RoundRect(Rect(o.x - w, o.y - h, o.x + w, o.y + h), CornerRadius(w, h))) }
                if (dark) { drawPath(g, Brush.verticalGradient(listOf(Color(0xFF191A3C), Color(0xFF4A3B8C), Color(0xFFFF8F7A)), o.y - h, o.y + h * 1.5f), alpha = f); clipPath(g) { drawLine(Color.White.copy(alpha = 0.50f * f), o + Offset(-w * 0.55f, h * 0.35f), o + Offset(w * 0.05f, -h * 0.9f), r * 0.075f, StrokeCap.Round); drawLine(Color.White.copy(alpha = 0.32f * f), o + Offset(-w * 0.18f, h * 0.50f), o + Offset(w * 0.38f, -h * 0.7f), r * 0.035f, StrokeCap.Round) } }
                else drawPath(g, Color.White.copy(alpha = 0.16f * f))
                drawPath(g, rim.copy(alpha = f), style = Stroke(r * 0.055f)) } }
        // a glint as they sit
        if (dark && k > 0.98f) Unit
    }

    private fun page(d: DrawScope, p: Pose, k: Float, s: Float) = grown(d, k, (p.left + p.right) / 2f) {
        if (k < 0.02f) return@grown
        val r = p.r; val o = (p.left + p.right) / 2f + Offset(0f, r * 0.02f); val w = r * 0.40f; val h = r * 0.24f; val f = p.fade
        for (side in intArrayOf(-1, 1)) { val leaf = Path().apply { moveTo(o.x, o.y - h * 0.82f); quadraticBezierTo(o.x + side * w * 0.5f, o.y - h * 1.20f, o.x + side * w, o.y - h * 0.88f); lineTo(o.x + side * w, o.y + h * 0.88f); quadraticBezierTo(o.x + side * w * 0.5f, o.y + h * 0.60f, o.x, o.y + h); close() }
            drawPath(leaf, Brush.horizontalGradient(listOf(Color(0xFFD9DEEF), Cream), o.x, o.x + side * w), alpha = f); for (i in 0 until 3) drawLine(Color(0xFF6A78A8).copy(alpha = 0.6f * f), Offset(o.x + side * w * 0.18f, o.y - h * (0.48f - 0.38f * i)), Offset(o.x + side * w * 0.80f, o.y - h * (0.56f - 0.38f * i)), r * 0.03f, StrokeCap.Round) }
        drawPath(Path().apply { moveTo(o.x - w * 1.05f, o.y + h * 0.92f); quadraticBezierTo(o.x - w * 0.5f, o.y + h * 0.66f, o.x, o.y + h * 1.06f); quadraticBezierTo(o.x + w * 0.5f, o.y + h * 0.66f, o.x + w * 1.05f, o.y + h * 0.92f) }, Color(0xFF7A5CE0).copy(alpha = f), style = Stroke(r * 0.055f, cap = StrokeCap.Round))
    }

    private fun book(d: DrawScope, s: Float, p: Pose) = grown(d, 1f, p.c) {
        val k = hold(0.08f, 0.3f, 2.1f, 2.45f, s); if (k < 0.02f) return@grown
        // open to begin with; something small goes in; it is shut, with a heart on its cover
        val r = p.r; val shut = smooth(1.02f, 1.22f, s); val f = p.fade; val o = (p.left + p.right) / 2f
        if (shut < 0.5f) { scale((1f - 2f * shut).coerceAtLeast(0.02f), 1f, o) { page(this, p, k, s) }; val u = ((s - 0.35f) / 0.65f).coerceIn(0f, 1f); if (u > 0f) BuddyProps.star(this, o + Offset(r * 1.05f * (1 - u * u * u), -r * (1.5f * (1 - u) * (1 - u * 0.2f))), r * 0.20f * (1f - 0.45f * u) * (1f - 2f * shut), Gold.copy(alpha = p.fade), s * 200f) }
        if (shut >= 0.5f) translate(0f, r * 0.14f) { scale((2f * shut - 1f).coerceAtLeast(0.02f) * k, k, o) { val w = r * 0.30f; val h = r * 0.34f; val b = Rect(o.x - w, o.y - h, o.x + w, o.y + h); drawRoundRect(Cream.copy(alpha = f), b.topLeft + Offset(r * 0.05f, r * 0.05f), b.size, CornerRadius(r * 0.05f)); drawRoundRect(shaded(Color(0xFF8A6BF0), b.top, b.bottom), b.topLeft, b.size, CornerRadius(r * 0.07f), alpha = f); drawLine(Color.White.copy(alpha = 0.30f * f), b.topLeft + Offset(r * 0.07f, r * 0.05f), b.bottomLeft + Offset(r * 0.07f, -r * 0.05f), r * 0.025f); heart(this, o + Offset(r * 0.03f, 0f), r * 0.13f * (1f + 0.3f * bump(1.2f, 1.45f, s)), Rose.copy(alpha = f), 0f) } }
    }

    private fun scarf(d: DrawScope, s: Float, p: Pose) = with(d) {
        val k = smooth(0.05f, 0.35f, s) * p.fade; val r = p.r; val red = Color(0xFFFF6B7D); val w = r * p.kin.wide * 0.93f; val c = p.c + Offset(0f, r * 0.50f)
        val band = Path().apply { moveTo(c.x - w * 0.93f, c.y - r * 0.06f); quadraticBezierTo(c.x, c.y + r * 0.27f, c.x + w * 0.93f, c.y - r * 0.06f); quadraticBezierTo(c.x + w * 0.96f, c.y + r * 0.10f, c.x + w * 0.78f, c.y + r * 0.21f); quadraticBezierTo(c.x, c.y + r * 0.56f, c.x - w * 0.78f, c.y + r * 0.21f); quadraticBezierTo(c.x - w * 0.96f, c.y + r * 0.10f, c.x - w * 0.93f, c.y - r * 0.06f); close() }
        drawPath(band, shaded(red, c.y - r * 0.1f, c.y + r * 0.45f), alpha = k); drawPath(band, red.copy(alpha = k), style = Stroke(r * 0.05f, join = StrokeJoin.Round))
        clipPath(band) { for (i in 0 until 6) { val x = c.x + w * (-0.86f + 0.34f * i); drawLine(Cream.copy(alpha = 0.85f * k), Offset(x, c.y - r * 0.2f), Offset(x + r * 0.06f, c.y + r * 0.6f), r * 0.075f) } }
        val o = c + Offset(w * 0.46f, r * 0.20f); rotate(-10f + 5f * sin(s * 3f), o) { drawRoundRect(shaded(red, o.y, o.y + r * 0.5f), o - Offset(r * 0.11f, 0f), Size(r * 0.22f, r * 0.42f), CornerRadius(r * 0.06f), alpha = k); drawLine(Cream.copy(alpha = 0.9f * k), o + Offset(-r * 0.10f, r * 0.27f), o + Offset(r * 0.10f, r * 0.27f), r * 0.06f); for (i in -1..1) drawLine(red.copy(alpha = k), o + Offset(r * 0.07f * i, r * 0.40f), o + Offset(r * 0.07f * i, r * 0.49f), r * 0.04f, StrokeCap.Round) }
        drawCircle(shaded(red, o.y - r * 0.1f, o.y + r * 0.1f), r * 0.12f, o, alpha = k)
    }

    private fun umbrella(d: DrawScope, s: Float, t: Float, p: Pose) = with(d) {
        val k = smooth(0.12f, 0.45f, s); val r = p.r; val f = p.fade; val grip = p.right; val lean = -7f + 3f * sin(s * 1.5f); val o = Offset(p.c.x + r * 0.10f, p.c.y - r * 1.60f)
        // it rains on it, and runs off its edges
        for (i in 0 until 11) { val g = frac(i * 0.618f); val u = frac(s * (1.25f + 0.3f * g) + g); val x = p.c.x + r * (-2.0f + 4.0f * i / 10f); val under = abs(x - o.x) < r * 1.18f; val from = p.c.y - r * 2.4f; val to = if (under) o.y - r * (0.44f - 0.34f * ((x - o.x) / (r * 1.18f)).let { it * it }) else p.c.y + r * 1.0f; val y = from + (to - from) * u
            drawLine(Color(0xFFBFE6FF).copy(alpha = 0.85f * smooth(0f, 0.3f, s) * sin(PI.toFloat() * min(1f, u * 1.02f)).coerceAtLeast(0f) * f), Offset(x, y - r * 0.20f), Offset(x - r * 0.02f, y), r * 0.048f, StrokeCap.Round); if (u > 0.9f) drawCircle(Color(0xFFD8F2FF).copy(alpha = (1f - u) * 8f * f), r * 0.05f, Offset(x + r * 0.07f, to - r * 0.05f)) }
        if (k < 0.02f) return@with
        rotate(lean, grip) {
            drawLine(Color(0xFFE9EEFF).copy(alpha = f), grip + Offset(0f, r * 0.16f), Offset(grip.x - r * 0.62f, o.y - r * 0.40f), r * 0.055f, StrokeCap.Round)
            val w = r * 1.20f * k; val y = o.y + r * 0.02f; val m = grip.x - r * 0.60f
            val dome = Path().apply { moveTo(m - w, y); cubicTo(m - w * 0.95f, y - r * 0.72f, m + w * 0.95f, y - r * 0.72f, m + w, y); val n = 4; for (i in 0 until n) { val a = m + w - 2 * w * i / n; val b = m + w - 2 * w * (i + 1) / n; quadraticBezierTo((a + b) / 2, y - r * 0.15f, b, y) }; close() }
            drawPath(dome, Brush.verticalGradient(listOf(Color(0xFFFFC46B), Color(0xFFFF8A5C)), y - r * 0.55f, y), alpha = f)
            clipPath(dome) { for (i in intArrayOf(-1, 1)) { val b = Path().apply { moveTo(m, y - r * 0.56f); quadraticBezierTo(m + i * w * 0.32f, y - r * 0.40f, m + i * w * 0.5f, y + r * 0.1f); lineTo(m + i * w * 1.1f, y + r * 0.1f); lineTo(m + i * w * 1.1f, y - r * 0.2f); quadraticBezierTo(m + i * w * 0.72f, y - r * 0.50f, m, y - r * 0.56f); close() }; if (i < 0) drawPath(b, Cream.copy(alpha = 0.55f * f)) else drawPath(b, Color(0xFFE8603F).copy(alpha = 0.22f * f)) } }
            drawPath(dome, Color.White.copy(alpha = 0.5f * f), style = Stroke(r * 0.02f)); drawCircle(Cream.copy(alpha = f), r * 0.055f, Offset(m, y - r * 0.57f))
        }
    }

    private fun fan(d: DrawScope, o: Offset, r: Float, k: Float) = with(d) {
        if (k < 0.02f) return@with
        // (folds of paper, opened out from its hand)
        val n = 9; val long = r * 0.72f; val from = -PI.toFloat() * 0.92f; val all = PI.toFloat() * 0.84f * k
        fun at(i: Float, q: Float) = o + Offset(cos(from + all * i / n), sin(from + all * i / n)) * q
        for (i in 0 until n) { val fold = Path().apply { val a = at(i.toFloat(), long * 0.30f); val b = at(i.toFloat(), long * 0.97f); val e = at(i + 0.5f, long * 1.04f); val g = at(i + 1f, long * 0.97f); val h = at(i + 1f, long * 0.30f); moveTo(a.x, a.y); lineTo(b.x, b.y); lineTo(e.x, e.y); lineTo(g.x, g.y); lineTo(h.x, h.y); close() }
            drawPath(fold, if (i % 2 == 0) Color(0xFFFFF3EC) else Color(0xFFFFC2CC), alpha = k); val a = at(i + 0.5f, long * 0.66f); if (i in 1 until n - 1 && i % 2 == 0) drawCircle(Color(0xFFFF6B7D).copy(alpha = 0.9f * k), r * 0.045f, a) }
        for (i in 0..n step 3) drawLine(Color(0xFFB07A4A).copy(alpha = k), o, at(i.toFloat(), long * 0.96f), r * 0.030f, StrokeCap.Round); drawCircle(Color(0xFFB07A4A).copy(alpha = k), r * 0.06f, o)
    }

    /** A small golden bell, [q] half its height, swung [turn] degrees from its top. */
    private fun bell(d: DrawScope, o: Offset, q: Float, turn: Float, f: Float) = with(d) {
        if (q < 1f) return@with
        rotate(turn, o - Offset(0f, q)) { drawCircle(Color(0xFF9A5A10).copy(alpha = f), q * 0.20f, o + Offset(0f, q * 0.86f)); val b = Path().apply { moveTo(o.x - q * 0.92f, o.y + q * 0.72f); cubicTo(o.x - q * 0.50f, o.y + q * 0.40f, o.x - q * 0.72f, o.y - q * 0.80f, o.x, o.y - q * 0.84f); cubicTo(o.x + q * 0.72f, o.y - q * 0.80f, o.x + q * 0.50f, o.y + q * 0.40f, o.x + q * 0.92f, o.y + q * 0.72f); close() }
            drawPath(b, Brush.verticalGradient(listOf(Color(0xFFFFF0B8), Color(0xFFFFB833)), o.y - q, o.y + q), alpha = f); drawPath(b, Color(0xFF8A5410).copy(alpha = 0.55f * f), style = Stroke(q * 0.11f, join = StrokeJoin.Round)); drawCircle(Color(0xFFFFB833).copy(alpha = f), q * 0.15f, o - Offset(0f, q * 0.92f)) }
    }

    /** The watch on its wrist, showing what it is; [open]: how far it is turned to the room. */
    private fun watch(d: DrawScope, o: Offset, r: Float, open: Float, p: Pose, s: Float) = with(d) {
        val q = r * 0.42f; val f = p.fade; val now = java.util.Calendar.getInstance(); val min = now.get(java.util.Calendar.MINUTE) / 60f; val hour = (now.get(java.util.Calendar.HOUR) + min) / 12f
        drawRoundRect(low(Rose, 0.1f).copy(alpha = f), o - Offset(r * 0.15f * open, r * 0.58f), Size(r * 0.30f * open, r * 1.16f), CornerRadius(r * 0.10f)); val w = q * open.coerceAtMost(1.08f)
        drawOval(Brush.verticalGradient(listOf(Color(0xFFFFE9B8), Color(0xFFD79A4A)), o.y - q, o.y + q), o - Offset(w * 1.10f, q * 1.10f), Size(2.2f * w, 2.2f * q), alpha = f); drawOval(Brush.verticalGradient(listOf(Color.White, Color(0xFFDCE6F8)), o.y - q, o.y + q), o - Offset(w * 0.92f, q * 0.92f), Size(1.84f * w, 1.84f * q), alpha = f)
        fun on(u: Float, k: Float) = o + Offset(sin(TAU * u) * w * k, -cos(TAU * u) * q * k)
        for (i in 0 until 12) drawLine(Night.copy(alpha = (if (i % 3 == 0) 0.9f else 0.4f) * f), on(i / 12f, 0.72f), on(i / 12f, 0.82f), q * 0.06f, StrokeCap.Round)
        drawLine(Night.copy(alpha = f), o, on(hour, 0.42f), q * 0.15f, StrokeCap.Round); drawLine(Night.copy(alpha = f), o, on(min, 0.66f), q * 0.11f, StrokeCap.Round); drawLine(Color(0xFFF0507C).copy(alpha = f), o, on(floor(s * 4f) / 4f * 0.1f, 0.70f), q * 0.05f, StrokeCap.Round); drawCircle(Night.copy(alpha = f), q * 0.10f, o)
    }

    private fun nightcap(d: DrawScope, p: Pose, t: Float) = with(d) {
        val k = p.hat; val r = p.r * (0.4f + 0.6f * k.coerceIn(0f, 1f)); val f = p.fade * smooth(0f, 0.12f, k); val o = p.top + Offset(0f, -r * 0.7f * (1f - k))
        rotate(p.tilt, p.top) { val w = r * 0.62f; val y = o.y + r * 0.20f; val sway = r * 0.05f * sin(t * 1.9f); val end = Offset(o.x + r * 0.98f + sway, o.y + r * 0.04f)
            val cap = Path().apply { moveTo(o.x - w, y); cubicTo(o.x - w * 0.9f, o.y - r * 0.42f, o.x - r * 0.02f, o.y - r * 0.80f, o.x + r * 0.46f, o.y - r * 0.58f); cubicTo(o.x + r * 0.84f, o.y - r * 0.42f, end.x + r * 0.02f, end.y - r * 0.26f, end.x, end.y); cubicTo(end.x - r * 0.20f, end.y - r * 0.20f, o.x + r * 0.62f, o.y - r * 0.26f, o.x + r * 0.46f, o.y - r * 0.22f); quadraticBezierTo(o.x + w * 0.98f, o.y - r * 0.02f, o.x + w, y); close() }
            drawPath(cap, Brush.verticalGradient(listOf(Color(0xFF8E9BFF), Color(0xFF5B62D6)), o.y - r * 0.7f, y), alpha = f)
            clipPath(cap) { for (i in 0 until 5) BuddyProps.star(this, o + Offset(r * (-0.36f + 0.27f * i), r * (-0.10f - 0.30f * sin(0.5f + i * 0.9f).coerceAtLeast(0f))), r * 0.065f, Cream.copy(alpha = 0.95f * f), i * 40f) }
            drawRoundRect(Brush.verticalGradient(listOf(Color.White, Color(0xFFDCE3FF)), y - r * 0.12f, y + r * 0.12f), Offset(o.x - w * 1.10f, y - r * 0.11f), Size(2.2f * w, r * 0.22f), CornerRadius(r * 0.11f), alpha = f)
            drawCircle(Brush.radialGradient(listOf(Color.White, Color(0xFFDCE3FF)), end + Offset(-r * 0.04f, r * 0.02f), r * 0.17f), r * 0.15f, end + Offset(0f, r * 0.06f), alpha = f) }
    }

    private fun partyHat(d: DrawScope, p: Pose) = with(d) {
        val r = p.r; val k = p.hat; val f = p.fade * smooth(0f, 0.3f, k); val o = p.top + Offset(0f, -r * 0.8f * (1f - k))
        rotate(p.tilt + 10f, p.top) { val w = r * 0.40f; val y = o.y + r * 0.14f; val tip = Offset(o.x, o.y - r * 0.72f); val hat = Path().apply { moveTo(tip.x, tip.y); lineTo(o.x + w, y - r * 0.02f); quadraticBezierTo(o.x, y + r * 0.13f, o.x - w, y - r * 0.02f); close() }
            drawPath(hat, Brush.horizontalGradient(listOf(Color(0xFFFF8FB4), Color(0xFFE85590)), o.x - w, o.x + w), alpha = f); clipPath(hat) { for (i in 0 until 3) drawLine(Gold.copy(alpha = f), Offset(o.x - w * 1.2f, y - r * (0.02f + 0.27f * i)), Offset(o.x + w * 1.2f, y - r * (0.16f + 0.27f * i)), r * 0.07f) }
            for (i in 0 until 7) { val an = TAU * i / 7; drawLine(Confetti[i % 5].copy(alpha = f), tip, tip + Offset(cos(an), sin(an)) * (r * 0.14f), r * 0.055f, StrokeCap.Round) } }
    }
}
