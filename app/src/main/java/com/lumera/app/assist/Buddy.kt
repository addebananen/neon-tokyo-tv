package com.lumera.app.assist

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.lerp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The one who answers: a drop of the same water the box is made of, with a pair of eyes and
 * nothing more. No mouth, no arms: what it feels is in how it is stretched, where it looks and how
 * the light moves in it, and when it does something for you it does it with its whole body.
 *
 * Everything is drawn here, by springs, so nothing it does ever begins or ends with a jump: an act
 * ([Act]) only says what it strives for at each moment, and the body follows in its own time.
 * Lengths are in its own radius; y goes down.
 */
internal enum class Act {
    Rest, Enter, Leave, Listen, Think, Talk, Nod,
    Timer, Alarm, Remind, Ring, Calendar,
    LightsOut, LightsOn, Louder, Quieter,
    Love, Like, NoLove, Lost, Undo,
    Sun, Rain, Snow, Cloud, Night, Coin, Dice, Me,
    /** On its way with something: how it moves is the journey's ([BuddyTrip]). */
    Carry
}

/** What tells the four apart beside their voices: colour, build and temper. */
internal class Kin(val light: Color, val deep: Color, val wide: Float, val tip: Float, val eye: Float, val set: Float, val tempo: Float, /** Its own height where it stands at ease. */ val high: Float = 1f)

internal fun AssistVoice.kin() = when (this) {
    AssistVoice.Mio -> Kin(Color(0xFF8FE9FF), Color(0xFF0E6FE0), 1f, 0.46f, 1.08f, 0f, 1.12f)
    AssistVoice.Hana -> Kin(Color(0xFFFFC4F0), Color(0xFF8A3FE0), 1.02f, 0f, 0.94f, 0.03f, 0.9f)
    AssistVoice.Ren -> Kin(Color(0xFFFFD68F), Color(0xFFE0521C), 1.15f, 0f, 0.84f, -0.02f, 0.84f, 0.90f)
    AssistVoice.Kai -> Kin(Color(0xFFB5FFDC), Color(0xFF0E9A86), 0.94f, 0.72f, 1f, 0.06f, 1f, 1.10f)
}

/** A value that follows what it is asked to be, as if on a spring. */
internal class Spr(var v: Float, private val k: Float, private val z: Float) {
    private var s = 0f
    fun to(target: Float, dt: Float, hard: Float = 1f) {
        // (in small steps, so a slow frame never throws it)
        var left = dt
        while (left > 0f) {
            val d = min(left, 0.008f); left -= d
            val kk = k * hard
            s += ((target - v) * kk - s * 2f * z * sqrt(kk)) * d
            v += s * d
        }
    }
    fun put(x: Float) { v = x; s = 0f }
    fun push(by: Float) { s += by }
}

/** What an act strives for right now. */
internal class Aim {
    var x = 0f; var y = 0f; var tall = 1f; var lean = 0f; var lookX = 0f; var lookY = 0f
    var open = 1f; var happy = 0f; var wide = 0f; var odd = 0f; var glow = 0.35f; var boxy = 0f
    var dim = 0f; var arm = 0f; var armAt = -PI.toFloat() / 2; var stir = 0f; var tip = 0f; var hard = 1f; var turn = 0f; var size = 1f
    fun rest() { x = 0f; y = 0f; tall = 1f; lean = 0f; lookX = 0f; lookY = 0f; open = 1f; happy = 0f; wide = 0f; odd = 0f; glow = 0.35f; boxy = 0f; dim = 0f; arm = 0f; armAt = -PI.toFloat() / 2; stir = 0f; tip = 0f; hard = 1f; turn = 0f; size = 1f }
}

/** How long an act lasts before it is itself again; the ones that go on while the answer stands: null. */
internal val Act.lasts: Float? get() = when (this) {
    Act.Enter -> 0.5f; Act.Nod -> 1.0f; Act.Timer, Act.Alarm -> 3.0f; Act.Remind -> 2.3f; Act.LightsOut -> 3.4f; Act.LightsOn -> 1.9f; Act.Louder, Act.Quieter -> 1.7f
    Act.Love -> 2.4f; Act.Like -> 1.7f; Act.NoLove -> 1.6f; Act.Lost -> 2.3f; Act.Undo -> 1.3f; Act.Dice -> 2.1f; Act.Me -> 1.8f; Act.Coin -> 3f; Act.Calendar -> 3.2f
    else -> null
}

/** When its answer may be seen: what it does first is half the answer. */
internal val Act.tells: Float get() = when (this) { Act.Timer, Act.Alarm -> 1.34f; Act.Coin -> 1.12f; Act.Dice -> 0.80f; Act.Remind -> 0.95f; Act.Calendar -> 0.35f; Act.LightsOut, Act.LightsOn -> 0.35f; Act.Undo -> 0.45f; else -> 0.06f }

internal fun smooth(a: Float, b: Float, x: Float): Float { val t = ((x - a) / (b - a)).coerceIn(0f, 1f); return t * t * (3 - 2 * t) }
internal fun bump(a: Float, b: Float, x: Float): Float = if (x <= a || x >= b) 0f else sin(PI.toFloat() * (x - a) / (b - a))
private const val TAU = 2 * PI.toFloat()

internal class Buddy(var kin: Kin) {
    private val x = Spr(0f, 190f, 0.62f); private val y = Spr(-3.6f, 170f, 0.55f); private val tall = Spr(1.25f, 300f, 0.34f)
    private val lean = Spr(0f, 170f, 0.5f); private val lookX = Spr(0f, 420f, 0.9f); private val lookY = Spr(0f, 420f, 0.9f)
    private val open = Spr(0f, 900f, 0.95f); private val happy = Spr(0f, 380f, 0.9f); private val wide = Spr(0f, 260f, 0.7f); private val odd = Spr(0f, 200f, 0.7f)
    private val glow = Spr(0.2f, 120f, 1f); private val boxy = Spr(0f, 240f, 0.7f); private val arm = Spr(0f, 260f, 0.55f); private val stir = Spr(0f, 200f, 1f)
    private val tip = Spr(0f, 150f, 0.5f); private val big = Spr(1f, 200f, 0.5f); private val turn = Spr(0f, 160f, 0.75f)
    private val dim = Spr(0f, 90f, 1f)
    private val aim = Aim()
    private var t = 0f
    private var blinkAt = 1.7f
    private var glance = 0f; private var glanceY = 0f; private var glanceAt = 1.2f
    private val rnd = java.util.Random(7)
    var act = Act.Enter
        private set
    /** Seconds into the act. */
    var s = 0f
        private set
    var level = 0f
    /** It is saying something: whatever else it does moves with the words. */
    var speaks = false
    private var said = 0f
    val at get() = Offset(x.v, y.v)
    /** Nearly still: nothing to draw until it blinks. */
    fun begin(a: Act) { if (a == act && a != Act.Timer) return; act = a; s = 0f; if (a == Act.Enter) { y.put(-3.6f); x.put(0f); open.put(0f); tall.put(1.3f); big.put(0.9f); turn.put(0f) } }

    /** What the journey asks of its body while it carries something ([Act.Carry]). */
    var carry: ((Aim) -> Unit)? = null

    fun step(dt0: Float, looksAt: Offset? = null) {
        val dt = dt0.coerceIn(0f, 0.05f)
        t += dt; s += dt * kin.tempo
        val g = aim; g.rest()
        moves(act, s, level, g)
        if (speaks) { said += dt * kin.tempo; if (act != Act.Talk && act != Act.Listen) { val w = talk(said); g.tall += 0.08f * w; g.glow += 0.45f * w; g.stir += 0.12f * w } }
        // alive even when nothing is asked: it breathes, blinks, and its eyes wander a little and come back
        val calm = act == Act.Rest || act == Act.Talk || act == Act.Listen
        g.tall += sin(t * 1.9f) * 0.014f
        if (t > glanceAt) { val far = act == Act.Rest && rnd.nextFloat() < 0.4f; glance = (rnd.nextFloat() - 0.5f) * if (far) 1.1f else 0.16f; glanceY = (rnd.nextFloat() - 0.5f) * if (far) 0.5f else 0.1f; glanceAt = t + if (far) 0.5f + rnd.nextFloat() * 0.5f else 0.9f + rnd.nextFloat() * 1.8f }
        if (calm) { g.lookX += glance; g.lookY += glanceY }
        if (looksAt != null) { g.lookX = looksAt.x; g.lookY = looksAt.y }
        if (t > blinkAt) { if (g.open > 0.5f) { g.open = 0f; if (t > blinkAt + 0.09f) blinkAt = t + if (rnd.nextFloat() < 0.18f) 0.16f else 2.2f + rnd.nextFloat() * 3.2f } else blinkAt = t + 1f }
        val h = g.hard
        // (a body that is thrown stretches the way it goes)
        val y0 = y.v; val x0 = x.v
        x.to(g.x, dt, h); y.to(g.y, dt, h)
        val vy = (y.v - y0) / max(dt, 0.001f); val vx = (x.v - x0) / max(dt, 0.001f)
        tall.to(g.tall * kin.high + (abs(vy) * 0.035f - abs(vx) * 0.02f).coerceIn(-0.22f, 0.42f), dt)
        lean.to(g.lean + (vx * 0.045f).coerceIn(-0.5f, 0.5f), dt)
        lookX.to(g.lookX, dt); lookY.to(g.lookY, dt); open.to(g.open, dt); happy.to(g.happy, dt); wide.to(g.wide, dt); odd.to(g.odd, dt)
        glow.to(g.glow, dt); boxy.to(g.boxy, dt); arm.to(g.arm, dt); stir.to(g.stir, dt); tip.to(g.tip + kin.tip, dt); big.to(g.size, dt); turn.to(g.turn, dt); dim.to(g.dim, dt)
    }

    /** A light that lies on its wall from angle [a0] to [a1]: widest in its middle, bright at its upper end, gone at the lower. */
    private fun shine(d: DrawScope, c: Offset, r: Float, a0: Float, a1: Float, wide: Float, al: Float, bright: Float = 0f) = with(d) {
        outline(c, r, -0.115f * r)
        val m = 26
        fun on(t: Float): Offset { val f = (a0 + (a1 - a0) * t) / TAU * N; val i = floor(f).toInt(); val k = f - i; val p = Offset(px[i % N], py[i % N]); val q = Offset(px[(i + 1) % N], py[(i + 1) % N]); return p + (q - p) * k }
        fun shape(grow: Float) = Path().apply {
            for (i in 0..2 * m) {
                val out = i <= m; val t = (if (out) i else 2 * m - i) / m.toFloat(); val p = on(t); val to = c - p; val l = to.getDistance().coerceAtLeast(1f)
                // (an ellipse laid along the wall: round at its ends, whatever its length)
                val w = wide * sqrt(max(0f, 1f - (2 * t - 1).pow(2))); val deep = r * (wide / 2 + (if (out) -w / 2 - grow else w / 2 + grow))
                val q = p + to / l * deep; if (i == 0) moveTo(q.x, q.y) else lineTo(q.x, q.y)
            }
            close()
        }
        val ends = listOf(Color.White.copy(alpha = al), Color.White.copy(alpha = al * (0.12f + 0.88f * bright))); val b = Brush.linearGradient(ends, on(1f), on(0f))
        for (k in 3 downTo 1) drawPath(shape(0.010f * k), b, alpha = 0.16f)
        drawPath(shape(0f), b)
    }

    /** A line on [p] that fades out to both sides, [w] wide in all. */
    private fun soft(d: DrawScope, p: Path, b: Brush, w: Float, al: Float, n: Int = 12) { for (k in 1..n) d.drawPath(p, b, alpha = (al * 2f * (n + 1 - k) / (n * (n + 1f))).coerceIn(0f, 1f), style = Stroke(w * k / n, cap = StrokeCap.Round, join = StrokeJoin.Round)) }

    private val px = FloatArray(N); private val py = FloatArray(N)

    /** Its outline at [c], radius [r]. */
    private fun outline(c: Offset, r: Float, grow: Float = 0f): Path {
        val n = N
        val k = tall.v.coerceIn(0.55f, 1.9f); val sy = k; val sx = kin.wide / sqrt(k)
        val b = boxy.v.coerceIn(0f, 1f); val st = stir.v.coerceIn(0f, 1.4f)
        for (i in 0 until n) {
            val a = TAU * i / n; val ca = cos(a); val sa = sin(a)
            var q = 1f
            if (b > 0.01f) { val p = 2f + b * 3.2f; q = (abs(ca).pow(p) + abs(sa).pow(p)).pow(-1f / p) * (1f - 0.06f * b) }
            // (heavier below than above, as water hangs)
            q += 0.035f * sa * (1f - b) + tip.v * 0.34f * max(0f, -sa).pow(5) * (1f - b)
            q += st * (0.030f * sin(2 * a + t * 5.3f) + 0.019f * sin(4 * a - t * 8.1f) + 0.016f * sin(6 * a + t * 11f) + 0.010f * sin(9 * a - t * 15f))
            q += 0.008f * sin(2 * a + t * 1.3f) + 0.006f * sin(3 * a - t * 1.7f)
            if (abs(arm.v) > 0.01f) { var d = a - (aim.armAt + TAU) % TAU; if (d > PI) d -= TAU; if (d < -PI) d += TAU; q += arm.v * exp(-(d / 0.30f).pow(2)) }
            val rx = (r * big.v + grow) * q * sx * ca; val ry = (r * big.v + grow) * q * sy * sa
            val w = lean.v; val cw = cos(w * 0.35f + turn.v); val sw = sin(w * 0.35f + turn.v)
            // (it leans from its foot, its top going furthest)
            val hx = rx + w * 0.34f * -(ry - r * 0.9f) * 0.5f
            px[i] = c.x + hx * cw - ry * sw; py[i] = c.y + hx * sw + ry * cw
        }
        return Path().apply {
            moveTo((px[n - 1] + px[0]) / 2, (py[n - 1] + py[0]) / 2)
            for (i in 0 until n) { val j = (i + 1) % n; quadraticBezierTo(px[i], py[i], (px[i] + px[j]) / 2, (py[i] + py[j]) / 2) }
            close()
        }
    }

    /**
     * Draws it with its resting place at [home], radius [r]. [ceiling]: where the edge it hangs
     * from is, for the thread it comes down on. [fade] 0..1.
     */
    fun draw(d: DrawScope, home: Offset, r: Float, ceiling: Float? = null, fade: Float = 1f, props: Boolean = true, face: Boolean = true) {
        // (a brush with no room to be made for paints solid black, and its seat on the glass has no
        // width while it comes and goes: it is always drawn in a room of its own)
        if (d.size.isEmpty()) d.inset(0f, 0f, -r, -r) { body(this, home, r, ceiling, fade, props, face) } else body(d, home, r, ceiling, fade, props, face)
    }

    private fun body(d: DrawScope, home: Offset, r: Float, ceiling: Float?, fade: Float, props: Boolean, face: Boolean) = with(d) {
        if (fade <= 0.01f) return@with
        val c = Offset(home.x + x.v * r, home.y + y.v * r)
        val lit = glow.v.coerceIn(0f, 1.4f)
        val light = kin.light; val deep = kin.deep
        // the light it gives off, and its shade
        val glows: DrawScope.() -> Unit = { drawCircle(Brush.radialGradient(0f to lerp(light, deep, 0.35f).copy(alpha = 0.42f * lit * fade), 0.45f to deep.copy(alpha = 0.20f * lit * fade), 1f to Color.Transparent, center = c, radius = r * (2.3f + 0.7f * lit)), r * (2.3f + 0.7f * lit), c) }
        if (act == Act.Ring) besideWords(this, home, glows) else glows()
        drawOval(Brush.radialGradient(listOf(Color.Black.copy(alpha = 0.34f * fade), Color.Transparent), c + Offset(0f, r * 1.02f), r * 1.15f), c + Offset(-r * 1.15f, r * 0.55f), Size(r * 2.3f, r * 1.0f))
        // the thread it hangs by while it comes and goes: one body of water with it until it lets go
        var thread: Path? = null
        if (ceiling != null) {
            val far = c.y - r - ceiling; val hold = (act == Act.Enter && s < 0.42f) || act == Act.Leave
            val thin = if (hold) 1f else if (act == Act.Enter) 1f - smooth(0.42f, 0.56f, s) else 0f
            if (thin > 0.02f && far > -r) {
                val w0 = r * 0.62f * thin; val mid = (ceiling + c.y - r * 0.4f) / 2; val m = r * (0.07f + 0.25f * exp(-max(0f, far) / (r * 1.2f))) * thin
                // (it widens into the shoulders, so nothing tells where the thread ends and the body begins)
                val top = c.y - r * big.v * tall.v; val high = c.y - top; val w2 = r * big.v * kin.wide / sqrt(tall.v.coerceIn(0.55f, 1.9f)) * sqrt(max(0f, 1f - (1f - r * 0.26f / max(high, r * 0.3f)).pow(2))) * 0.88f; val from = max(ceiling, min(mid, top - r * 0.35f)); val edge = w0 * (0.35f + 0.65f * smooth(0f, r, top - ceiling))
                thread = Path().apply { moveTo(c.x - edge, ceiling - 3f); cubicTo(c.x - m, ceiling + r * 0.10f, c.x - m, from - r * 0.1f, c.x - m, from); cubicTo(c.x - m, top - r * 0.04f, c.x - (m + w2) * 0.46f, top + r * 0.04f, c.x - w2, top + r * 0.26f); lineTo(c.x + w2, top + r * 0.26f)
                    cubicTo(c.x + (m + w2) * 0.46f, top + r * 0.04f, c.x + m, top - r * 0.04f, c.x + m, from); cubicTo(c.x + m, from - r * 0.1f, c.x + m, ceiling + r * 0.10f, c.x + edge, ceiling - 3f); close() }
            } else if (act == Act.Enter && s > 0.4f || act != Act.Enter && act != Act.Leave && s < 0.5f && t < 1.4f) {
                // what is left of it draws back up, and the edge it came out of is a moment settling
                val q = t - 0.42f; val h = r * 0.42f * exp(-5.5f * q) * cos(q * 15f)
                if (h > 0.6f) { val w = r * 1.5f; drawPath(Path().apply { moveTo(c.x - w, ceiling - 2f); cubicTo(c.x - w * 0.4f, ceiling, c.x - w * 0.34f, ceiling + h, c.x, ceiling + h); cubicTo(c.x + w * 0.34f, ceiling + h, c.x + w * 0.4f, ceiling, c.x + w, ceiling - 2f); close() }, Brush.verticalGradient(listOf(lerp(deep, Color.Black, 0.3f).copy(alpha = fade), lerp(deep, light, 0.4f).copy(alpha = fade)), ceiling, ceiling + h)) }
            }
        }
        if (props) { if (act == Act.Ring || act == Act.LightsOut) besideWords(this, home) { behind(this, c, r, fade) } else behind(this, c, r, fade) }
        val alone = outline(c, r)
        val body = thread?.let { Path.combine(androidx.compose.ui.graphics.PathOperation.Union, it, alone) } ?: alone
        val rr = r * big.v * max(1f, tall.v)
        // (its light swallowed, it is a dark drop with the room's shine on it)
        val night = dim.v.coerceIn(0f, 1f); val awake = 1f - night
        fun low(x: Color) = if (night < 0.01f) x else lerp(x, Color(0xFF060A18), 0.72f * night)
        drawPath(body, Brush.verticalGradient(listOf(low(lerp(deep, Color.Black, 0.34f)), low(lerp(deep, Color.Black, 0.08f)), low(lerp(deep, light, 0.45f))), c.y - rr, c.y + rr), alpha = fade)
        clipPath(body) {
            // light goes in at its upper left and gathers low on the other side, as in any drop of water
            val warm = c + Offset(r * (0.30f - lean.v * 0.3f), r * 0.62f * tall.v)
            drawCircle(Brush.radialGradient(0f to lerp(light, Color.White, 0.35f).copy(alpha = (0.78f + 0.22f * lit).coerceAtMost(1f) * fade * (1f - 0.90f * night)), 0.45f to light.copy(alpha = 0.50f * fade * (1f - 0.90f * night)), 1f to Color.Transparent, center = warm, radius = r * 1.25f), r * 1.25f, warm)
            if (lit > 0.4f) drawCircle(Brush.radialGradient(listOf(light.copy(alpha = ((lit - 0.4f) * 0.75f).coerceIn(0f, 0.8f) * fade), Color.Transparent), c, r * 1.15f), r * 1.15f, c)
            // the darker inside of its wall
            soft(this, body, Brush.verticalGradient(0f to lerp(deep, Color.Black, 0.70f), 0.50f to lerp(deep, Color.Black, 0.48f).copy(alpha = 0.86f), 0.72f to lerp(deep, Color.Black, 0.3f).copy(alpha = 0.30f), 0.92f to deep.copy(alpha = 0f), startY = c.y - rr, endY = c.y + rr), r * 0.62f, 0.80f * fade)
            // the light that went through it comes together along its foot
            soft(this, body, Brush.verticalGradient(0.28f to lerp(light, Color.White, 0.55f).copy(alpha = 0f), 0.52f to lerp(light, Color.White, 0.55f).copy(alpha = 0.06f), 0.74f to lerp(light, Color.White, 0.55f).copy(alpha = 0.40f), 1f to lerp(light, Color.White, 0.55f), startY = c.y - rr, endY = c.y + rr), r * 0.34f, 1.25f * fade * (0.18f + 0.82f * awake))
            // small air on its way up
            for (i in (if (keeps) 1 else 0) until 3) { val p = ((t * (0.16f + 0.05f * i) + i * 0.37f) % 1f); val bx = c.x + r * (0.55f - 0.5f * i) + sin(t * 1.3f + i) * r * 0.05f; val by = c.y + r * (0.85f - 1.5f * p); drawCircle(Color.White.copy(alpha = 0.26f * sin(PI.toFloat() * p) * fade), r * (0.045f + 0.012f * i), Offset(bx, by)) }
            // (something loved this evening: it carries a small star about in itself)
            if (keeps) { val q = c + Offset(r * (0.50f + 0.06f * sin(t * 0.7f)), r * (0.46f + 0.07f * sin(t * 0.9f + 1f))); BuddyProps.star(this, q, r * (0.105f + 0.012f * sin(t * 2.3f)), Color(0xFFFFE3A0).copy(alpha = 0.95f * fade), t * 14f) }
            // snow that has landed on it, until it shakes itself
            if (act == Act.Snow) {
                val k = s % SNOW; val cap = r * 0.46f * smooth(0.7f, 3.4f, k) * (1f - smooth(SNOW - 0.45f, SNOW - 0.2f, k))
                if (cap > 1f) { val y = c.y - r * big.v * tall.v - r * 0.10f; drawPath(Path().apply { moveTo(c.x - r * 1.3f, y - r); lineTo(c.x + r * 1.3f, y - r); val m = 18; for (i in m downTo 0) { val u = -1f + 2f * i / m; lineTo(c.x + u * r * 1.3f, y + cap * (1.15f - 0.55f * u * u) + sin(u * 9f) * r * 0.025f) }; close() }, Color(0xFFF4F9FF).copy(alpha = 0.97f * fade)) }
            }
        }
        // the room's light on its shoulder, following its wall wherever that goes
        shine(this, c, r, 3.38f, 4.42f, 0.20f, 0.80f * fade); shine(this, c, r, 4.55f, 4.74f, 0.095f, 0.66f * fade, 1f); shine(this, c, r, 0.45f, 1.15f, 0.07f, 0.42f * fade, 0.6f)
        drawPath(body, Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.50f * fade), Color.White.copy(alpha = 0.04f * fade), Color.White.copy(alpha = 0.30f * fade)), c.y - rr, c.y + rr), style = Stroke(r * 0.024f))
        if (face) eyes(this, c, r * big.v, fade)
        if (props) { if (act == Act.LightsOut) besideWords(this, home) { before(this, c, r, fade) } else before(this, c, r, fade) }
    }

    /** Half the height of the glass its words stand on, to its right; 0: none. What it throws about it stays off them. */
    var words = 0f
    /** Something was loved this evening. */
    var keeps = false
    private inline fun besideWords(d: DrawScope, home: Offset, crossinline draw: DrawScope.() -> Unit) = with(d) { if (words <= 0f) draw() else clipRect(home.x, home.y - words, home.x + 4000f, home.y + words, androidx.compose.ui.graphics.ClipOp.Difference) { draw() } }

    private fun eyes(d: DrawScope, c: Offset, r: Float, fade: Float) = with(d) {
        val lx = lookX.v.coerceIn(-1.2f, 1.2f); val ly = lookY.v.coerceIn(-1.2f, 1.2f)
        val spin = turn.v
        // (a whole turn carries them round its back)
        val face = cos(spin).coerceIn(-1f, 1f)
        if (face < 0.05f && boxy.v < 0.5f && abs(spin) > 0.3f) return@with
        val b = boxy.v.coerceIn(0f, 1f); if (b > 0.85f) return@with
        for (side in intArrayOf(-1, 1)) {
            val turnAway = (1f - 0.28f * abs(lx) * if (side * lx > 0) 1f else 0.25f)
            val ex = c.x + r * (side * 0.30f * turnAway + lx * 0.34f + lean.v * 0.14f); val ey = c.y + r * (0.02f + kin.set + (if (side > 0) 0.028f else 0f) + ly * 0.30f - (tall.v - 1f) * 0.12f)
            val o = open.v.coerceIn(0f, 1.15f); val hp = happy.v.coerceIn(0f, 1f); val one = 1f + odd.v * side * 0.34f + wide.v * 0.22f
            val hh = r * 0.165f * kin.eye * one * o
            val p = Path(); val m = 10
            // open: a standing pill; shut: a line lying down; glad: an arch. From the one to the others it goes
            // by way of a dot, so an eye never tips over on its side
            val shut = 1f - smooth(0.02f, 0.42f, o); val lies = max(shut, hp); val stands = 1f - smooth(0f, 0.5f, lies); val spread = smooth(0.5f, 1f, lies); val glad = if (shut + hp > 0.01f) hp / (shut + hp) else 0f
            for (i in 0..m) {
                val u = -1f + 2f * i / m
                val qx = if (lies < 0.5f) 0f else u * lerpF(0.125f, 0.165f, glad) * spread
                val qy = if (lies < 0.5f) u * hh / r * stands else lerpF(0.035f * (1 - u * u), 0.065f - 0.115f * cos(u * PI.toFloat() / 2), glad) * spread
                val fx = ex + qx * r * turnAway; val fy = ey + qy * r
                if (i == 0) p.moveTo(fx, fy) else p.lineTo(fx, fy)
            }
            val w = r * lerpF(0.215f * turnAway * (1f + 0.12f * wide.v), lerpF(0.088f, 0.115f, glad), smooth(0.25f, 1f, lies))
            soft(this, p, SolidColor(Color.White), w * 2.9f, 0.42f * fade)
            drawPath(p, Brush.verticalGradient(listOf(Color.White, lerp(Color.White, kin.light, 0.30f)), ey - hh - w / 2, ey + hh + w / 2), alpha = fade, style = Stroke(w, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }

    private fun lerpF(a: Float, b: Float, k: Float) = a + (b - a) * k
    private fun behind(d: DrawScope, c: Offset, r: Float, fade: Float) = BuddyProps.behind(d, act, s, t, c, r, kin, fade)
    private fun before(d: DrawScope, c: Offset, r: Float, fade: Float) = BuddyProps.before(d, act, s, t, c, r, kin, fade, turns)
    /** What its props are to show: minutes on a clock, a number on a die. */
    var turns = 0f

    /** How it moves in act [a], [s] seconds in. */
    private fun moves(a: Act, s: Float, level: Float, g: Aim) {
        when (a) {
            Act.Rest -> Unit
            // it lets go of the edge, stops with a bounce, opens its eyes and looks at you
            Act.Enter -> { g.open = if (s < 0.30f) 0f else 1f; g.wide = bump(0.3f, 0.8f, s) * 0.8f; g.tall = 1f + 0.35f * bump(0f, 0.22f, s); g.glow = 0.35f + 0.5f * bump(0.25f, 0.8f, s); g.lookY = 0.25f * bump(0.2f, 0.6f, s) }
            Act.Leave -> { g.happy = if (s < 0.22f) 1f else 0f; g.open = if (s < 0.22f) 1f else 0f; g.tall = if (s < 0.14f) 0.84f else 1.3f; if (s > 0.14f) { g.y = -4.2f; g.hard = 1.5f } }
            Act.Listen -> { g.wide = 0.55f + level * 0.5f; g.stir = 0.07f + level * 0.72f; g.tall = 1.02f + level * 0.09f; g.glow = 0.55f + level * 0.7f; g.size = 1.03f + level * 0.05f; g.lookY = 0.10f; g.lean = 0.07f * sin(s * 0.9f) }
            Act.Think -> { g.lookX = 0.62f * cos(s * 2.6f); g.lookY = -0.62f + 0.16f * sin(s * 5.2f); g.stir = 0.22f; g.lean = 0.10f * cos(s * 2.6f); g.glow = 0.5f + 0.2f * sin(s * 5f) }
            Act.Talk -> { val w = talk(s); g.tall = 1f + 0.10f * w; g.glow = 0.45f + 0.7f * w; g.stir = 0.05f + 0.16f * w; g.lookY = 0.05f - 0.10f * w; g.lean = 0.10f * sin(s * 1.7f); g.happy = if ((s * 0.45f) % 1f > 0.82f) 1f else 0f }
            Act.Nod -> { g.y = 0.20f * bump(0.05f, 0.30f, s) - 0.05f * bump(0.3f, 0.5f, s); g.tall = 1f - 0.16f * bump(0.05f, 0.30f, s); g.happy = if (s in 0.12f..0.95f) 1f else 0f }
            // it reaches over the edge, pulls a clock down, follows its hand round and tucks it in beside itself
            Act.Timer, Act.Alarm -> {
                g.arm = 0.62f * bump(0.05f, 0.50f, s); g.armAt = -PI.toFloat() / 2 + 0.55f
                g.tall = 1f + 0.24f * bump(0.02f, 0.42f, s) - 0.20f * bump(0.42f, 0.66f, s)
                g.lookX = if (s < 0.45f) 0.45f else if (s < 0.72f) 0.8f else if (s < 1.35f) 0.72f + 0.26f * sin((s - 0.72f) / 0.63f * TAU) else if (s < 1.85f) 0.9f else 0f
                g.lookY = if (s < 0.45f) -0.9f else if (s < 0.72f) 0f else if (s < 1.35f) -0.24f * cos((s - 0.72f) / 0.63f * TAU) else 0f
                g.x = 0.30f * bump(1.30f, 1.70f, s); g.lean = 0.5f * bump(1.30f, 1.62f, s)
                g.happy = if (s in 1.82f..2.9f) 1f else 0f; g.y = 0.16f * bump(1.82f, 2.05f, s)
            }
            // a slip of paper is folded into it, to be kept
            Act.Remind, Act.Calendar -> { g.lookX = 0.55f - 0.35f * smooth(0.7f, 1.2f, s); g.lookY = -0.75f + 0.95f * smooth(0.25f, 1.1f, s); g.tall = 1f + 0.12f * bump(0f, 0.3f, s) - 0.20f * bump(1.12f, 1.36f, s); g.glow = 0.4f + 0.7f * bump(1.1f, 1.8f, s); g.happy = if (a == Act.Remind && s in 1.3f..2.2f) 1f else 0f }
            // it swings like a bell
            Act.Ring -> { val b = 0.5f + 0.5f * cos((s % 1.6f) / 1.6f * TAU); g.lean = 0.9f * sin(s * 11f) * b; g.x = 0.22f * sin(s * 11f) * b; g.y = -0.34f * abs(sin(s * 5.5f)) * b; g.stir = 0.3f * b; g.wide = 0.9f; g.glow = 0.7f + 0.5f * b; g.hard = 2f }
            // the room's light is breathed in and kept; let out again, it fills the room
            Act.LightsOut -> { val i = smooth(0f, 0.85f, s); g.size = 1f + 0.24f * i * (1f - smooth(0.9f, 1.15f, s)); g.tall = 1f + 0.06f * i - 0.22f * bump(0.9f, 1.2f, s); g.glow = 0.35f + 0.8f * i - 1.13f * smooth(0.98f, 1.25f, s); g.dim = if (s > 0.95f) 1f else 0f; g.open = if (s in 0.15f..0.95f || s in 2.25f..2.55f) 0f else if (s > 1f) 0.8f else 1f; g.lookY = if (s > 1f) 0.1f else -0.2f; g.stir = 0.25f * i * (1f - smooth(0.9f, 1.1f, s)) }
            Act.LightsOn -> { g.dim = if (s < 0.33f) 1f else 0f; g.size = 1f - 0.16f * bump(0f, 0.35f, s) + 0.16f * bump(0.35f, 0.75f, s); g.glow = 0.3f + 1.1f * smooth(0.3f, 0.5f, s) - 0.7f * smooth(0.8f, 1.9f, s); g.open = if (s in 0.05f..0.34f) 0f else 1f; g.wide = 0.8f * bump(0.34f, 1.2f, s); g.tall = 1f - 0.12f * bump(0.05f, 0.3f, s) + 0.16f * bump(0.33f, 0.6f, s) }
            Act.Louder -> { g.size = 1f + 0.16f * smooth(0f, 0.5f, s) * (1f - smooth(1.2f, 1.7f, s)); g.stir = 0.55f * bump(0f, 1.5f, s); g.wide = 0.5f; g.lookX = 0.35f }
            Act.Quieter -> { g.size = 1f - 0.15f * smooth(0f, 0.5f, s) * (1f - smooth(1.2f, 1.7f, s)); g.open = 0.55f; g.lookX = 0.35f; g.lookY = 0.2f }
            Act.Love -> { val j = bump(0.16f, 0.72f, s); g.y = ROOMY - 0.85f * j + 0.14f * bump(0.72f, 0.95f, s); g.tall = 1f - 0.24f * bump(0f, 0.18f, s) + 0.10f * j - 0.18f * bump(0.72f, 0.92f, s); g.turn = TAU * smooth(0.18f, 0.72f, s) * if (s < 0.9f) 1f else 1f; g.happy = if (s in 0.1f..2.4f) 1f else 0f; g.glow = 0.5f + 0.7f * bump(0.2f, 1.6f, s) }
            Act.Like -> { g.y = -0.30f * bump(0.10f, 0.42f, s) + 0.10f * bump(0.42f, 0.6f, s); g.tall = 1f - 0.16f * bump(0f, 0.14f, s); g.happy = if (s in 0.1f..1.6f) 1f else 0f; g.glow = 0.4f + 0.4f * bump(0.1f, 1f, s) }
            Act.NoLove -> { g.lookX = 0.75f * sin(s * 11f) * (1f - smooth(0.75f, 0.95f, s)); g.lean = 0.25f * sin(s * 11f) * (1f - smooth(0.75f, 0.95f, s)); g.open = 0.55f; g.glow = 0.22f; if (s in 0.95f..1.3f) { g.lean = -0.5f; g.lookX = -0.8f } }
            // one eye larger, its head on one side: say that again?
            Act.Lost -> { val k = smooth(0f, 0.25f, s) * (1f - smooth(1.9f, 2.2f, s)); g.lean = -0.55f * k; g.odd = 0.9f * k; g.lookY = -0.12f * k; g.y = 0.06f * k }
            Act.Undo -> { g.turn = -TAU * smooth(0.08f, 0.62f, s); g.tall = 1f - 0.16f * bump(0f, 0.16f, s) - 0.12f * bump(0.62f, 0.85f, s); g.happy = if (s in 0.62f..1.3f) 1f else 0f }
            Act.Sun -> { g.lookY = -0.55f + 0.5f * smooth(0.7f, 1.1f, s); g.happy = if (s > 0.8f) 1f else 0f; g.glow = 0.35f + 0.6f * smooth(0.2f, 1f, s) }
            Act.Rain -> { g.y = ROOMY; g.lookY = -0.7f; g.lookX = 0.2f * sin(s * 2f); val hit = abs(sin(s * 8f)).pow(8); g.tall = 1f - 0.05f * hit; g.stir = 0.12f; g.open = if (s % 1.1f < 0.12f) 0f else 0.85f }
            Act.Snow -> { val k = s % SNOW; val shake = bump(SNOW - 0.75f, SNOW, k); g.y = ROOMY; g.lookY = if (k < 2.2f) -0.6f + 0.35f * ((k * 0.6f) % 1f) else -0.75f; g.lookX = 0.35f * sin(k * 1.7f) * (1f - shake); g.lean = 0.9f * sin(k * 34f) * shake; g.stir = 0.5f * shake; g.open = if (shake > 0.15f) 0f else 1f; g.size = 0.97f; g.hard = 1f + shake }
            Act.Cloud -> { g.y = ROOMY; g.lookY = -0.6f; g.lookX = -0.5f + 1.0f * smooth(0f, 2.2f, s) }
            Act.Night -> { g.open = if (s < 0.5f) 0.7f else if (s < 1.3f) 0f else if (s < 1.9f) 0.4f else 0f; g.tall = 1f + 0.16f * bump(0.3f, 1.3f, s) - 0.05f; g.y = 0.10f * smooth(1.3f, 2f, s); g.glow = 0.4f - 0.25f * smooth(1f, 2.6f, s); g.lean = 0.14f * smooth(1.5f, 2.3f, s) }
            Act.Coin -> { g.y = ROOMY; g.tall = 1f - 0.22f * bump(0f, 0.2f, s) + 0.14f * bump(0.18f, 0.4f, s) - 0.14f * bump(1.02f, 1.24f, s); g.lookY = -1f * bump(0.12f, 1.15f, s); g.lookX = 0f; g.wide = 0.6f * bump(0.2f, 1.1f, s) }
            // it is the die itself
            Act.Dice -> { g.boxy = smooth(0f, 0.2f, s) * (1f - smooth(1.7f, 2f, s)); g.turn = TAU * 1.5f / 1.5f * smooth(0.1f, 0.75f, s); g.y = -0.55f * bump(0.1f, 0.55f, s) - 0.16f * bump(0.55f, 0.8f, s) }
            Act.Me -> { g.turn = TAU * smooth(0.05f, 0.6f, s); g.happy = if (s in 0.6f..1.7f) 1f else 0f; g.y = -0.2f * bump(0.05f, 0.5f, s); g.glow = 0.4f + 0.8f * bump(0.2f, 1f, s) }
            Act.Carry -> { g.glow = 0.7f; carry?.invoke(g) }
        }
        g.arm = g.arm.coerceAtLeast(0f)
    }

    companion object {
        private const val N = 72
        /** Lower down, where something is to have room over it. */
        private const val ROOMY = 0.35f
        /** Seconds from one shake of the snow to the next. */
        const val SNOW = 5.4f
        /** Speech has a beat even where its sound can't be measured: words, and the breaths between them. */
        fun talk(s: Float): Float { val w = max(0f, sin(s * 13.1f)) * (0.6f + 0.4f * sin(s * 5.3f + 1f)); return (w * if (sin(s * 1.9f) > -0.8f) 1f else 0.1f).coerceIn(0f, 1f) }
        fun frac(x: Float) = x - floor(x)
        val round = CornerRadius.Zero
    }
}
