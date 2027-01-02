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
import androidx.compose.ui.graphics.drawscope.scale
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
    Timer, Alarm, Remind, Ring, Calendar, Clock,
    LightsOut, LightsOn, Louder, Quieter,
    Love, Like, NoLove, Lost, Undo, Done, Sorry, Save,
    Film, Game, Pc, Search, Read, Pause, Play, Skip, Back,
    Sun, Rain, Snow, Cloud, Wind, Storm, Hot, Cold, Night, Morning,
    Coin, Dice, Me, Hello, Bye, Thanks, Shy, Laugh, Party, Dance, Yawn,
    /** On its way with something: how it moves is the journey's ([BuddyTrip]). */
    Carry
}

/** What grows on its head: it tells them apart from across the room, and comes after when it moves. */
internal enum class Crown { Curl, Ears, Flame, Leaf }

/** What tells the four apart beside their voices: colour, build, what they have on their heads, and temper. */
internal class Kin(
    val light: Color, val deep: Color, val cheek: Color, val crown: Crown, val wide: Float, val eye: Float, val set: Float, val tempo: Float,
    /** Its own height where it stands at ease. */ val high: Float = 1f
)

internal fun AssistVoice.kin() = when (this) {
    AssistVoice.Bluey, AssistVoice.Bubbly -> Kin(Color(0xFF8FE9FF), Color(0xFF0E6FE0), Color(0xFFFFA3C8), Crown.Curl, 1.04f, 1.06f, 0.04f, 1.12f, 0.97f)
    AssistVoice.Hana -> Kin(Color(0xFFFFC4F0), Color(0xFF8A3FE0), Color(0xFFFF6FAE), Crown.Ears, 1.08f, 1.02f, 0.05f, 0.95f, 0.95f)
    AssistVoice.Ren -> Kin(Color(0xFFFFD68F), Color(0xFFE0521C), Color(0xFFFF5A4A), Crown.Flame, 1.14f, 0.96f, 0.04f, 0.88f, 0.90f)
    AssistVoice.Kai -> Kin(Color(0xFFB5FFDC), Color(0xFF0E9A86), Color(0xFFFF8FA0), Crown.Leaf, 1.00f, 1.00f, 0.08f, 1f, 1.04f)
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
    /** A whole turn done is where it began. */
    fun near(goal: Float) { v += 2 * PI.toFloat() * kotlin.math.round((goal - v) / (2 * PI.toFloat())) }
    fun push(by: Float) { s += by }
}

/** What an act strives for right now. */
internal class Aim {
    var x = 0f; var y = 0f; var tall = 1f; var lean = 0f; var lookX = 0f; var lookY = 0f
    var open = 1f; var happy = 0f; var wide = 0f; var odd = 0f; var glow = 0.35f; var boxy = 0f
    /** How open its mouth is; how glad (below 0: the other way); how warm its cheeks; stars in its eyes; heavy lids. */
    var mouth = 0f; var smile = 0.6f; var blush = 0.55f; var stars = 0f; var sleepy = 0f
    /** Its two small hands: how much of them is out, and where, in its own radius from its middle. */
    /** A hat is on (what it has on its head lies down under it); it blows; a fan, a large glass, a tongue; what hangs, hangs. */
    var hat = 0f; var wind = 0f; var fan = 0f; var glass = 0f; var tongue = 0f; var down = 0f
    /** A finger up (or a thumb) on its right hand; one eye shut, glad; one eye open though the other is not; its face gone down with a bow; its mouth to one side. */
    var finger = 0f; var wink = 0f; var peek = 0f; var bow = 0f; var aside = 0f; var hush = 0f
    /** What it stands on, lower where something is to have room over it; and not moving at all. */
    var floor = 0f; var frozen = false
    /** Its glasses pushed down. */
    var drop = 0f
    /** It turns round on the spot (its [turn] is a roll). */
    var spin = 0f
    var handL = 0f; var handR = 0f; var lx = -0.9f; var ly = 0.35f; var rx = 0.9f; var ry = 0.35f
    var dim = 0f; var arm = 0f; var armAt = -PI.toFloat() / 2; var stir = 0f; var tip = 0f; var hard = 1f; var turn = 0f; var size = 1f
    fun rest() { finger = 0f; wink = 0f; peek = 0f; bow = 0f; aside = 0f; hush = 0f; floor = 0f; frozen = false; drop = 0f; x = 0f; y = 0f; tall = 1f; lean = 0f; lookX = 0f; lookY = 0f; open = 1f; happy = 0f; wide = 0f; odd = 0f; glow = 0.35f; boxy = 0f; dim = 0f; arm = 0f; armAt = -PI.toFloat() / 2; stir = 0f; tip = 0f; hard = 1f; turn = 0f; size = 1f; mouth = 0f; smile = 0.6f; blush = 0.55f; stars = 0f; sleepy = 0f; hat = 0f; wind = 0f; fan = 0f; glass = 0f; tongue = 0f; down = 0f; spin = 0f; handL = 0f; handR = 0f; lx = -0.9f; ly = 0.35f; rx = 0.9f; ry = 0.35f }
}

/** How long an act lasts before it is itself again; the ones that go on while the answer stands: null. */
internal val Act.lasts: Float? get() = when (this) {
    Act.Enter -> 0.5f; Act.Nod -> 1.3f; Act.Timer, Act.Alarm -> 2.8f; Act.Remind -> 2.7f; Act.Calendar -> 3.2f; Act.Clock -> 2.6f
    Act.LightsOut -> 3.4f; Act.LightsOn -> 1.9f; Act.Louder, Act.Quieter -> 1.9f
    Act.Love -> 2.7f; Act.Like -> 1.7f; Act.NoLove -> 2.1f; Act.Lost -> 2.4f; Act.Undo -> 1.5f; Act.Done -> 2.0f; Act.Sorry -> 2.6f; Act.Save -> 2.6f
    Act.Film -> 3.4f; Act.Game -> 3.1f; Act.Pc -> 2.9f; Act.Search -> 3.2f; Act.Read -> 2.8f; Act.Pause, Act.Play -> 1.8f; Act.Skip -> 1.5f; Act.Back -> 1.65f
    Act.Morning -> 3.4f; Act.Coin -> 2.9f; Act.Dice -> 2.6f; Act.Me, Act.Hello, Act.Bye -> 2.2f; Act.Thanks -> 2.3f; Act.Shy -> 2.7f; Act.Laugh -> 2.4f; Act.Party -> 3.6f; Act.Dance -> 7.68f; Act.Yawn -> 2.5f
    else -> null
}

/** When its answer may be seen: what it does first is half the answer. */
internal val Act.tells: Float get() = when (this) { Act.Timer, Act.Alarm -> 1.34f; Act.Coin -> 1.12f; Act.Dice -> 0.80f; Act.Remind -> 0.95f; Act.Calendar, Act.LightsOut, Act.LightsOn -> 0.35f; Act.Undo -> 0.45f; else -> 0.06f }

internal fun smooth(a: Float, b: Float, x: Float): Float { val t = ((x - a) / (b - a)).coerceIn(0f, 1f); return t * t * (3 - 2 * t) }
internal fun bump(a: Float, b: Float, x: Float): Float = if (x <= a || x >= b) 0f else sin(PI.toFloat() * (x - a) / (b - a))
private const val TAU = 2 * PI.toFloat()

internal class Buddy(val kin: Kin) {
    private val x = Spr(0f, 190f, 0.62f); private val y = Spr(-3.6f, 170f, 0.55f); private val tall = Spr(1.25f, 300f, 0.34f)
    private val lean = Spr(0f, 170f, 0.5f); private val face = BuddyFace(kin)
    private val handL = Spr(0f, 300f, 0.62f); private val handR = Spr(0f, 300f, 0.62f); private val hlx = Spr(-0.9f, 260f, 0.55f); private val hly = Spr(0.35f, 260f, 0.55f); private val hrx = Spr(0.9f, 260f, 0.55f); private val hry = Spr(0.35f, 260f, 0.55f)
    /** What it has on its head comes after the rest of it, and swings on when that has stopped. */
    private val tuft = Spr(0f, 130f, 0.22f); private val perk = Spr(0f, 200f, 0.3f)
    private val glow = Spr(0.2f, 120f, 1f); private val boxy = Spr(0f, 240f, 0.7f); private val arm = Spr(0f, 260f, 0.55f); private val stir = Spr(0f, 200f, 1f)
    private val tip = Spr(0f, 150f, 0.5f); private val big = Spr(1f, 200f, 0.5f); private val turn = Spr(0f, 160f, 0.75f)
    private val spin = Spr(0f, 200f, 0.8f); private val dim = Spr(0f, 90f, 1f); private val hat = Spr(0f, 260f, 0.55f); private val finger = Spr(0f, 300f, 0.7f); private val floor = Spr(0f, 170f, 0.9f)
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
    /** How its mouth stands in what is heard just now; null while nothing is. */
    var lips: MouthShape? = null
    private var loud = 0f
    val at get() = Offset(x.v, y.v)
    /** How tall it stands just now; 1: as ever. */
    val height get() = tall.v / kin.high
    /** Nearly still: nothing to draw until it blinks. */
    fun begin(a: Act) { if (a == act && a != Act.Timer) return; act = a; s = 0f; if (a != Act.Rest && a != Act.Talk && a != Act.Listen) blinkAt = max(blinkAt, t + 1.2f + 0.8f * rnd.nextFloat()); if (a == Act.Enter) { y.put(-3.6f); x.put(0f); face.shut(); tall.put(1.3f); big.put(0.9f); turn.put(0f) } }

    /** What the journey asks of its body while it carries something ([Act.Carry]). */
    var carry: ((Aim) -> Unit)? = null

    fun step(dt0: Float, looksAt: Offset? = null) {
        val dt = dt0.coerceIn(0f, 0.05f)
        t += dt; s += dt * kin.tempo
        val g = aim; g.rest()
        if (act == Act.Carry) { g.glow = 0.7f; carry?.invoke(g); g.arm = g.arm.coerceAtLeast(0f) } else BuddyMoves.moves(act, s, level, g)
        // (the words move all of it, not only the mouth: it rises with what is said loudest, and comes after)
        loud += ((lips?.open ?: 0f) - loud) * (dt * 14f).coerceAtMost(1f)
        if (speaks) { g.tall += 0.085f * loud; g.glow += 0.40f * loud; g.stir += 0.10f * loud; g.lookY -= 0.10f * loud; g.lx -= 0.03f * loud; g.rx += 0.03f * loud }
        face.says(lips, dt)
        // alive even when nothing is asked: it breathes, blinks, and its eyes wander a little and come back
        val calm = act == Act.Rest || act == Act.Talk || act == Act.Listen
        if (!g.frozen) g.tall += sin(t * 1.9f) * 0.014f else blinkAt = max(blinkAt, t + 0.4f)
        if (t > glanceAt) { val far = act == Act.Rest && rnd.nextFloat() < 0.4f; glance = (rnd.nextFloat() - 0.5f) * if (far) 1.1f else 0.16f; glanceY = (rnd.nextFloat() - 0.5f) * if (far) 0.5f else 0.1f; glanceAt = t + if (far) 0.5f + rnd.nextFloat() * 0.5f else 0.9f + rnd.nextFloat() * 1.8f }
        if (calm) { g.lookX += glance; g.lookY += glanceY }
        if (looksAt != null) { g.lookX = looksAt.x; g.lookY = looksAt.y }
        // (never in the middle of being glad)
        if (g.happy > 0.3f || g.wink > 0.3f || g.stars > 0.3f) blinkAt = max(blinkAt, t + 0.25f)
        if (t > blinkAt) { if (g.open > 0.5f) { g.open = 0f; if (t > blinkAt + 0.09f) blinkAt = t + if (rnd.nextFloat() < 0.18f) 0.16f else 2.2f + rnd.nextFloat() * 3.2f } else blinkAt = t + 1f }
        val h = g.hard
        // (a body that is thrown stretches the way it goes)
        val y0 = y.v; val x0 = x.v
        x.to(g.x, dt, h); y.to(g.y + g.floor, dt, h); floor.to(g.floor, dt); finger.to(g.finger, dt)
        val vy = (y.v - y0) / max(dt, 0.001f); val vx = (x.v - x0) / max(dt, 0.001f)
        tall.to(g.tall * kin.high + (abs(vy) * 0.035f - abs(vx) * 0.02f).coerceIn(-0.22f, 0.42f), dt)
        lean.to(g.lean + (vx * 0.045f).coerceIn(-0.5f, 0.5f), dt)
        face.step(g, dt)
        handL.to(g.handL, dt); handR.to(g.handR, dt); hlx.to(g.lx, dt); hly.to(g.ly, dt); hrx.to(g.rx, dt); hry.to(g.ry, dt)
        tuft.to((-vx * 0.10f - g.lean * 0.5f + 0.10f * sin(t * 1.6f) - g.wind * (2.25f + 0.20f * sin(t * 19f)) + 0.55f * g.down).coerceIn(-2.4f, 1.3f), dt); perk.to((-vy * 0.06f + g.wide * 0.35f - g.sleepy * 0.5f - g.down * 1.3f + 0.25f * (tall.v - kin.high)).coerceIn(-1.4f, 0.9f), dt)
        glow.to(g.glow, dt); boxy.to(g.boxy, dt); arm.to(g.arm, dt); stir.to(g.stir, dt); tip.to(g.tip, dt); big.to(g.size, dt); turn.near(g.turn); turn.to(g.turn, dt); spin.near(g.spin); spin.to(g.spin, dt); dim.to(g.dim, dt); hat.to(g.hat, dt)
    }

    /** A light that lies on its wall from angle [a0] to [a1]: widest in its middle, bright at its upper end, gone at the lower. */
    private fun shine(d: DrawScope, c: Offset, r: Float, a0: Float, a1: Float, wide: Float, al: Float, bright: Float = 0f) = with(d) {
        outline(c, r, -0.13f * r, bare = true)
        val m = 26
        fun on(t: Float): Offset { val f = (a0 + (a1 - a0) * t) / TAU * N; val i = floor(f).toInt(); val k = f - i; val p = Offset(px[i % N], py[i % N]); val q = Offset(px[(i + 1) % N], py[(i + 1) % N]); return p + (q - p) * k }
        val form = Path().apply {
            for (i in 0..2 * m) {
                val out = i <= m; val t = (1f - cos(PI.toFloat() * (if (out) i else 2 * m - i) / m)) / 2f; val p = on(t); val to = c - p; val l = to.getDistance().coerceAtLeast(1f)
                // (an ellipse laid along the wall: round at its ends, whatever its length)
                val w = wide * sqrt(max(0f, 1f - (2 * t - 1).pow(2))); val deep = r * (wide / 2 + (if (out) -w / 2 else w / 2))
                val q = p + to / l * deep; if (i == 0) moveTo(q.x, q.y) else lineTo(q.x, q.y)
            }
            close()
        }
        val ends = listOf(Color.White.copy(alpha = al), Color.White.copy(alpha = al * (0.12f + 0.88f * bright))); val b = Brush.linearGradient(ends, on(1f), on(0f))
        for (k in 6 downTo 1) drawPath(form, b, alpha = 0.075f, style = Stroke(r * 0.009f * k, join = StrokeJoin.Round))
        drawPath(form, b)
    }

    /** A line on [p] that fades out to both sides, [w] wide in all. */
    private fun soft(d: DrawScope, p: Path, b: Brush, w: Float, al: Float, n: Int = 12) { for (k in 1..n) d.drawPath(p, b, alpha = (al * 2f * (n + 1 - k) / (n * (n + 1f))).coerceIn(0f, 1f), style = Stroke(w * k / n, cap = StrokeCap.Round, join = StrokeJoin.Round)) }

    private val px = FloatArray(N); private val py = FloatArray(N)

    /** Its outline at [c], radius [r]. */
    private fun outline(c: Offset, r: Float, grow: Float = 0f, bare: Boolean = false): Path {
        val n = N
        val k = tall.v.coerceIn(0.55f, 1.9f); val sy = k; val sx = kin.wide / sqrt(k)
        val b = boxy.v.coerceIn(0f, 1f); val st = stir.v.coerceIn(0f, 1.4f)
        for (i in 0 until n) {
            val a = TAU * i / n; val ca = cos(a); val sa = sin(a)
            var q = 1f
            if (b > 0.01f) { val p = 2f + b * 3.2f; q = (abs(ca).pow(p) + abs(sa).pow(p)).pow(-1f / p) * (1f - 0.06f * b) }
            // (heavier below than above, as water hangs)
            q += (0.045f * sa + 0.048f * max(0f, sa).pow(2) * abs(ca)) * (1f - b) + tip.v * 0.34f * max(0f, -sa).pow(5) * (1f - b)
            // what it has on its head is the same water as the rest of it
            var over = 0f
            if (b < 0.98f && sa < -0.3f) { val up = a - 1.5f * PI.toFloat(); val rise = 1f + 0.45f * perk.v
                over = when (kin.crown) {
                    Crown.Curl -> 0.060f * exp(-(up / 0.55f).pow(2)) + 0.13f * exp(-(up / 0.27f).pow(2))
                    Crown.Leaf -> 0f
                    Crown.Ears -> 0.36f * rise * (exp(-((up - 0.56f) / 0.19f).pow(2)) + exp(-((up + 0.56f) / 0.19f).pow(2)))
                    Crown.Flame -> 0.46f * rise * exp(-((up - 0.03f) / 0.125f).pow(2)) + 0.25f * rise * (exp(-((up - 0.34f) / 0.13f).pow(2)) + 0.85f * exp(-((up + 0.30f) / 0.13f).pow(2)))
                } * (1f - b) * (1f - hat.v.coerceIn(0f, 1f)) * (if (bare) 0f else 1f); q += over }
            q += st * (0.030f * sin(2 * a + t * 5.3f) + 0.019f * sin(4 * a - t * 8.1f) + 0.016f * sin(6 * a + t * 11f) + 0.010f * sin(9 * a - t * 15f))
            q += 0.008f * sin(2 * a + t * 1.3f) + 0.006f * sin(3 * a - t * 1.7f)
            if (abs(arm.v) > 0.01f) { var d = a - (aim.armAt + TAU) % TAU; if (d > PI) d -= TAU; if (d < -PI) d += TAU; q += arm.v * exp(-(d / 0.30f).pow(2)) }
            val rx = (r * big.v + grow) * q * sx * ca; val ry = (r * big.v + grow) * q * sy * sa
            val w = lean.v; val cw = cos(w * 0.35f + turn.v); val sw = sin(w * 0.35f + turn.v)
            // (it leans from its foot, its top going furthest)
            val hx = rx + w * 0.34f * -(ry - r * 0.9f) * 0.5f
            // (and bends, the more the further out)
            val bend = over * over * ((if (kin.crown == Crown.Flame) 0.7f else 0f) + tuft.v * 2.2f) * r
            px[i] = c.x + (hx + bend) * cw - ry * sw; py[i] = c.y + (hx + bend) * sw + ry * cw
        }
        return Path().apply {
            moveTo((px[n - 1] + px[0]) / 2, (py[n - 1] + py[0]) / 2)
            for (i in 0 until n) { val j = (i + 1) % n; quadraticBezierTo(px[i], py[i], (px[i] + px[j]) / 2, (py[i] + py[j]) / 2) }
            close()
        }
    }

    /** The lock on its head: water drawn up, curling over, with a round end that is still about to fall. */
    private val spine = ArrayList<Offset>(); private var lock = 0f
    private fun curl(c: Offset, r: Float): Path {
        spine.clear()
        val k = tall.v.coerceIn(0.55f, 1.9f); val sx = kin.wide / sqrt(k); val flat = 1f - 0.92f * hat.v.coerceIn(0f, 1f); val up = (1f + 0.38f * perk.v) * flat; val w = tuft.v.coerceIn(-1.5f, 1.2f); val ang = lean.v * 0.35f + turn.v; val cw = cos(ang); val sw = sin(ang)
        fun put(x: Float, y: Float): Offset { val rx = x * r * big.v * sx; val ry = y * r * big.v * k; val hx = rx + lean.v * 0.34f * -(ry - r * 0.9f) * 0.5f; return Offset(c.x + hx * cw - ry * sw, c.y + hx * sw + ry * cw) }
        // (its middle line, from inside the head over to the end that hangs)
        val a = Offset(0.00f, -0.74f); val b = Offset(-0.02f + 0.12f * w, -0.78f - 0.36f * flat - 0.16f * up); val e = Offset(0.14f + 0.40f * w, -0.80f - 0.54f * flat - 0.23f * up); val f = Offset(0.40f + 0.56f * w - 0.10f * smooth(1.1f, 1.4f, -w), -0.78f - 0.30f * flat - 0.20f * up + 0.16f * (-perk.v - 0.3f).coerceAtLeast(0f) - 0.45f * flat * smooth(0f, 1f, if (w > -0.7f) -w / 0.7f else (1.5f + w) / 0.8f))
        val n = 30; val left = ArrayList<Offset>(n + 1); val right = ArrayList<Offset>(n + 1); var end = Offset.Zero; var way = 0f; var tipW = 0f
        for (i in 0..n) {
            val u = i / n.toFloat(); val v = 1f - u
            val m = a * (v * v * v) + b * (3 * v * v * u) + e * (3 * v * u * u) + f * (u * u * u)
            val g = (b - a) * (3 * v * v) + (e - b) * (6 * v * u) + (f - e) * (3 * u * u); val l = g.getDistance().coerceAtLeast(0.001f); val stiff = smooth(0.04f, 0.42f, u); val nrm = Offset(1f + (-g.y / l - 1f) * stiff, g.x / l * stiff)
            val half = 0.070f + 0.120f * v.pow(1.2f) + 0.37f * exp(-u * 6.4f)
            left += put(m.x + nrm.x * half, m.y + nrm.y * half); right += put(m.x - nrm.x * half, m.y - nrm.y * half)
            spine += put(m.x + nrm.x * half * (if (b.x < f.x) -0.42f else 0.42f), m.y + nrm.y * half * (if (b.x < f.x) -0.42f else 0.42f)); lock = r * big.v
            if (i == n) { end = put(m.x, m.y); tipW = half * r * big.v; way = kotlin.math.atan2(g.y, g.x) + ang }
        }
        return Path().apply {
            moveTo(left[0].x, left[0].y); for (o in left) lineTo(o.x, o.y)
            // (and round at its end)
            for (i in 1 until 10) { val an = way + PI.toFloat() / 2 - PI.toFloat() * i / 10; lineTo(end.x + cos(an) * tipW * 1.06f, end.y + sin(an) * tipW * 1.06f) }
            for (o in right.asReversed()) lineTo(o.x, o.y); close()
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
        // (it stands on its foot: whatever it does to its height, it does over that)
        val foot = (kin.high - tall.v * big.v) * 1.03f * cos(turn.v).coerceAtLeast(0f) * (1f - smooth(0.9f, 2f, floor.v - y.v))
        val still = Offset(home.x + x.v * r, home.y + y.v * r); val c = still + Offset(0f, foot * r)
        val lit = glow.v.coerceIn(0f, 1.4f)
        val light = kin.light; val deep = kin.deep
        // the light it gives off, and its shade
        val glows: DrawScope.() -> Unit = { drawCircle(Brush.radialGradient(0f to lerp(light, deep, 0.35f).copy(alpha = 0.42f * lit * fade), 0.45f to deep.copy(alpha = 0.20f * lit * fade), 1f to Color.Transparent, center = c, radius = r * (2.3f + 0.7f * lit)), r * (2.3f + 0.7f * lit), c) }
        if (act == Act.Ring) besideWords(this, home, glows) else glows()
        // (both lie where it stands, and grow small under it when it jumps)
        val air = (floor.v - y.v).coerceAtLeast(0f); val near = (1f - 0.55f * smooth(0f, 0.75f, air)); val down = fade * (1f - smooth(0.8f, 2.2f, air)); val base = Offset(c.x, home.y + max(floor.v, y.v) * r)
        if (down > 0.01f) { val q = r * near * big.v
            drawOval(Brush.radialGradient(listOf(Color.Black.copy(alpha = 0.34f * down), Color.Transparent), base + Offset(0f, r * 1.02f), q * 1.15f), base + Offset(-q * 1.15f, r * 1.05f - q * 0.5f), Size(q * 2.3f, q * 1.0f))
            val o = base + Offset(r * 0.06f, r * 1.05f); scale(1f, 0.30f, o) { drawCircle(Brush.radialGradient(listOf(light.copy(alpha = (0.30f + 0.14f * lit) * down), light.copy(alpha = 0.10f * down), light.copy(alpha = 0f)), o, q * 0.72f), q * 0.72f, o) } }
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
        if (props) { if (act == Act.Ring || act == Act.LightsOut) besideWords(this, home) { behind(this, c, still, r, fade) } else behind(this, c, still, r, fade) }
        if (kin.crown == Crown.Leaf && boxy.v < 0.6f && hat.v < 0.5f) leaf(this, c, r, fade * (1f - smooth(0.2f, 0.6f, boxy.v)))
        // (what its hands do is seen: in front of the clock it winds and the leaf it taps; and what it swings up over its head goes up behind it)
        val over = (act == Act.Timer || act == Act.Alarm) && s in 0.45f..2.25f || act == Act.Calendar && s in 0.80f..1.42f; val under = act == Act.Game && (s in 2.13f..2.36f || s > 2.80f)
        if (under && props) { BuddyThings.under(this, act, s, t, pose(c, still, r, fade), turns); hands(this, c, r, fade) }
        val alone = outline(c, r)
        val union = androidx.compose.ui.graphics.PathOperation.Union
        val whole = if (kin.crown == Crown.Curl && boxy.v < 0.5f && hat.v < 0.9f) Path.combine(union, alone, curl(c, r)) else alone
        val body = thread?.let { Path.combine(union, it, whole) } ?: whole
        val rr = r * big.v * max(1f, tall.v)
        // (its light swallowed, it is a dark drop with the room's shine on it)
        val night = dim.v.coerceIn(0f, 1f); val awake = 1f - night
        fun low(x: Color) = if (night < 0.01f) x else lerp(x, Color(0xFF060A18), 0.72f * night)
        drawPath(body, Brush.verticalGradient(listOf(low(lerp(deep, Color.Black, 0.30f)), low(lerp(deep, Color.Black, 0.06f)), low(lerp(deep, light, 0.45f))), c.y - rr, c.y + rr), alpha = fade)
        clipPath(body) {
            // light goes in at its upper left and gathers low on the other side, as in any drop of water
            val warm = c + Offset(r * (0.30f - lean.v * 0.3f), r * 0.62f * tall.v)
            drawCircle(Brush.radialGradient(0f to lerp(light, Color.White, 0.35f).copy(alpha = (0.78f + 0.22f * lit).coerceAtMost(1f) * fade * (1f - 0.90f * night)), 0.45f to light.copy(alpha = 0.50f * fade * (1f - 0.90f * night)), 1f to light.copy(alpha = 0f), center = warm, radius = r * 1.25f), r * 1.25f, warm)
            if (lit > 0.4f) drawCircle(Brush.radialGradient(listOf(light.copy(alpha = ((lit - 0.4f) * 0.75f).coerceIn(0f, 0.8f) * fade), light.copy(alpha = 0f)), c, r * 1.15f), r * 1.15f, c)
            // the darker inside of its wall
            for (k in 1..12) drawPath(body, Brush.verticalGradient(0f to lerp(deep, Color.Black, 0.66f), 0.50f to lerp(deep, Color.Black, 0.48f).copy(alpha = 0.86f), 0.72f to lerp(deep, Color.Black, 0.3f).copy(alpha = 0.30f), 0.90f + 0.016f * (k - 6) to deep.copy(alpha = 0f), startY = c.y - rr, endY = c.y + rr), alpha = (0.78f * fade * 2f * (13 - k) / (12 * 13f)).coerceIn(0f, 1f), style = Stroke(r * 0.62f * k / 12, cap = StrokeCap.Round, join = StrokeJoin.Round))
            // the light that went through it comes together along its foot
            val pale = lerp(light, Color.White, 0.55f)
            // (each layer begins at a height of its own: together they would begin with a step)
            for (k in 1..12) { val o = 0.016f * (k - 6); drawPath(body, Brush.verticalGradient(0.34f + o to pale.copy(alpha = 0f), 0.50f + o * 0.8f to pale.copy(alpha = 0.045f), 0.62f to pale.copy(alpha = 0.17f), 0.74f to pale.copy(alpha = 0.40f), 1f to pale, startY = c.y - rr, endY = c.y + rr), alpha = (1.25f * fade * (0.18f + 0.82f * awake) * 2f * (13 - k) / (12 * 13f)).coerceIn(0f, 1f), style = Stroke(r * 0.34f * k / 12, cap = StrokeCap.Round, join = StrokeJoin.Round)) }
            // (its lock is thin enough for the light to come all the way through: it gathers in the end that hangs, and runs along its back)
            if (whole !== alone && spine.size > 20) {
                val o = spine.last(); val q = lock * 0.34f; drawCircle(Brush.radialGradient(0f to light.copy(alpha = 0.85f * fade * awake), 0.45f to light.copy(alpha = 0.38f * fade * awake), 1f to light.copy(alpha = 0f), center = o, radius = q), q, o)
                val m = spine[spine.size / 2]; val q2 = lock * 0.46f; drawCircle(Brush.radialGradient(0f to lerp(deep, light, 0.45f).copy(alpha = 0.60f * fade * awake), 1f to deep.copy(alpha = 0f), center = m, radius = q2), q2, m)
                val run = Path().apply { for (i in 9..spine.size - 4) { val e = spine[i]; if (i == 9) moveTo(e.x, e.y) else lineTo(e.x, e.y) } }
                for (k in 4 downTo 1) drawPath(run, Color.White.copy(alpha = 0.13f * fade), style = Stroke(lock * 0.018f * k, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
            // small air on its way up
            for (i in (if (keeps) 1 else 0) until 3) { val p = ((t * (0.16f + 0.05f * i) + i * 0.37f) % 1f); val bx = c.x + r * (0.55f - 0.5f * i) + sin(t * 1.3f + i) * r * 0.05f; val by = c.y + r * (0.85f - 1.5f * p); drawCircle(Color.White.copy(alpha = 0.26f * sin(PI.toFloat() * p) * fade), r * (0.045f + 0.012f * i), Offset(bx, by)) }
            // (something loved this evening: it carries a small star about in itself)
            if (keeps) { val q = c + Offset(r * (0.50f + 0.06f * sin(t * 0.7f)), r * (0.46f + 0.07f * sin(t * 0.9f + 1f))); BuddyProps.star(this, q, r * (0.105f + 0.012f * sin(t * 2.3f)), Color(0xFFFFE3A0).copy(alpha = 0.95f * fade), t * 14f) }
            // snow that has landed on it, until it shakes itself
            if (act == Act.Snow) {
                val k = s % BuddyMoves.SNOW; val cap = r * 0.46f * smooth(0.7f, 3.4f, k) * (1f - smooth(BuddyMoves.SNOW - 0.45f, BuddyMoves.SNOW - 0.2f, k))
                if (cap > 1f) { val y = c.y - r * big.v * tall.v - r * 0.10f; drawPath(Path().apply { moveTo(c.x - r * 1.3f, y - r); lineTo(c.x + r * 1.3f, y - r); val m = 18; for (i in m downTo 0) { val u = -1f + 2f * i / m; lineTo(c.x + u * r * 1.3f, y + cap * (1.15f - 0.55f * u * u) + sin(u * 9f) * r * 0.025f) }; close() }, Color(0xFFF4F9FF).copy(alpha = 0.97f * fade)) }
            }
        }
        // the room's light on its shoulder, following its wall wherever that goes
        shine(this, c, r, 3.38f, 4.28f, 0.20f, 0.80f * fade); shine(this, c, r, 4.50f, 4.66f, 0.090f, 0.66f * fade, 1f); shine(this, c, r, 0.45f, 1.15f, 0.07f, 0.42f * fade, 0.6f)
        drawPath(body, Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.50f * fade), Color.White.copy(alpha = 0.10f * fade), Color.White.copy(alpha = 0.30f * fade)), c.y - rr, c.y + rr), style = Stroke(r * 0.024f))
        if (face && boxy.v < 0.85f) rotate(turn.v * 57.3f, c) { this@Buddy.face.draw(this, c, r * big.v, spin.v, lean.v, tall.v, night, fade * (1f - smooth(0.4f, 0.8f, boxy.v))) }
        if (props && !under) BuddyThings.under(this, act, s, t, pose(c, still, r, fade), turns)
        if (!over && !under) hands(this, c, r, fade)
        if (props) { if (act == Act.LightsOut) besideWords(this, home) { before(this, c, still, r, fade) } else before(this, c, still, r, fade) }
        if (over) hands(this, c, r, fade)
    }

    /** Half the height of the glass its words stand on, to its right; 0: none. What it throws about it stays off them. */
    var words = 0f
    /** Something was loved this evening. */
    var keeps = false
    private inline fun besideWords(d: DrawScope, home: Offset, crossinline draw: DrawScope.() -> Unit) = with(d) { if (words <= 0f) draw() else clipRect(home.x, home.y - words, home.x + 4000f, home.y + words, androidx.compose.ui.graphics.ClipOp.Difference) { draw() } }

    /** Two small leaves on a stalk. */
    private fun leaf(d: DrawScope, c: Offset, r: Float, fade: Float) = with(d) {
        val top = c + Offset(lean.v * r * 0.42f, -r * big.v * tall.v * 0.94f); val w = tuft.v; val up = 1f + 0.35f * perk.v
        val head = top + Offset(r * 0.34f * w, -r * 0.34f * up)
        val green = lerp(kin.light, kin.deep, 0.30f)
        rotate(turn.v * 57.3f * 0f, top) {
            drawPath(Path().apply { moveTo(top.x, top.y + r * 0.1f); quadraticBezierTo(top.x, top.y - r * 0.2f, head.x, head.y) }, lerp(kin.deep, Color.Black, 0.10f), alpha = fade, style = Stroke(r * 0.085f, cap = StrokeCap.Round))
            for (side in intArrayOf(-1, 1)) rotate(side * (-16f - 22f * perk.v) + w * 34f, head) {
                val l = r * if (side > 0) 0.56f else 0.44f; val b = Path().apply { moveTo(head.x, head.y); cubicTo(head.x + side * l * 0.18f, head.y - l * 0.62f, head.x + side * l * 0.84f, head.y - l * 0.52f, head.x + side * l, head.y - l * 0.06f); cubicTo(head.x + side * l * 0.66f, head.y + l * 0.26f, head.x + side * l * 0.2f, head.y + l * 0.20f, head.x, head.y); close() }
                drawPath(b, Brush.verticalGradient(listOf(lerp(green, Color.White, 0.30f), green, lerp(green, kin.deep, 0.5f)), head.y - l * 0.5f, head.y + l * 0.2f), alpha = fade)
                drawPath(b, Color.White.copy(alpha = 0.45f * fade), style = Stroke(r * 0.022f))
            }
        }
    }

    /** Two small round hands, of the same water. */
    private fun hands(d: DrawScope, c: Offset, r: Float, fade: Float) = with(d) {
        for (side in intArrayOf(-1, 1)) {
            val k = (if (side < 0) handL.v else handR.v).coerceIn(0f, 1.15f); if (k < 0.03f) continue
            val night = 0.62f * dim.v.coerceIn(0f, 1f); val p = hand(side, c, r); val q = r * 0.20f * k; val fade = fade * smooth(0.02f, 0.12f, k)
            val out = if (side < 0) -1f else 1f; val tilt = kotlin.math.atan2(p.y - c.y, p.x - c.x) * 57.3f
            // (each with its own small shadow on the body)
            drawCircle(Brush.radialGradient(listOf(lerp(kin.deep, Color.Black, 0.25f).copy(alpha = 0.34f * fade), kin.deep.copy(alpha = 0f)), p + Offset(0f, q * 0.35f), q * 1.5f), q * 1.5f, p + Offset(0f, q * 0.35f))
            rotate(tilt, p) { val w = q * 1.16f; val h = q * 0.94f
                drawOval(Brush.radialGradient(listOf(lerp(kin.light, Color.White, 0.25f), lerp(kin.deep, kin.light, 0.62f), lerp(kin.deep, kin.light, 0.14f)).map { lerp(it, Color(0xFF060A18), night) }, p + Offset(q * 0.35f, 0f), q * 1.7f), p - Offset(w, h), Size(2 * w, 2 * h), alpha = fade)
                drawOval(lerp(kin.light, Color.White, 0.35f).copy(alpha = 0.60f * fade), p - Offset(w, h), Size(2 * w, 2 * h), style = Stroke(r * 0.020f)) }
            val up = if (side > 0) finger.v.coerceIn(0f, 1.1f) else 0f
            if (up > 0.05f) { val w = q * if (act == Act.Quieter) 0.34f else 0.46f; val top = p.y - q * (0.7f + 1.35f * up); val b = Path().apply { addRoundRect(androidx.compose.ui.geometry.RoundRect(p.x - w, top, p.x + w, p.y + q * 0.1f, CornerRadius(w))) }
                drawPath(b, lerp(kin.deep, kin.light, 0.12f).copy(alpha = 0.70f * fade), style = Stroke(r * 0.045f)); drawPath(b, Brush.verticalGradient(listOf(lerp(kin.light, Color.White, 0.62f), lerp(kin.light, Color.White, 0.12f)), top, p.y), alpha = fade) }
            drawCircle(Color.White.copy(alpha = 0.85f * fade), q * 0.20f, p + Offset(-q * 0.32f * out.coerceAtLeast(0.6f), -q * 0.42f))
        }
    }

    /** Only its face, as large as [r] makes it: for the one who opens like a door. */
    fun faceAlone(d: DrawScope, c: Offset, r: Float, fade: Float) = face.draw(d, c, r, 0f, 0f, 1f, 0f, fade)

    private fun lerpF(a: Float, b: Float, k: Float) = a + (b - a) * k
    private fun hand(side: Int, c: Offset, r: Float): Offset { val a = turn.v; val x = (if (side < 0) hlx.v else hrx.v) * r * kin.wide; val y = (if (side < 0) hly.v else hry.v) * r; return c + Offset(x * cos(a) - y * sin(a), x * sin(a) + y * cos(a)) }
    private fun pose(c: Offset, still: Offset, r: Float, fade: Float): Pose {
        val ang = lean.v * 0.35f + turn.v; val ry = -r * big.v * tall.v * 0.96f; val hx = lean.v * 0.34f * -(ry - r * 0.9f) * 0.5f
        return Pose(c, r, kin, fade, Offset(c.x + hx * cos(ang) - ry * sin(ang), c.y + hx * sin(ang) + ry * cos(ang)), (ang + lean.v * 0.30f) * 57.3f, hand(-1, c, r), hand(1, c, r), this.face.left, this.face.right, hat.v.coerceIn(0f, 1.1f), still)
    }
    private fun behind(d: DrawScope, c: Offset, still: Offset, r: Float, fade: Float) { BuddyProps.behind(d, act, s, t, still, r, kin, fade); BuddyThings.behind(d, act, s, t, pose(c, still, r, fade)) }
    private fun before(d: DrawScope, c: Offset, still: Offset, r: Float, fade: Float) { BuddyProps.before(d, act, s, t, if (act == Act.Dice || act == Act.Snow || act == Act.Coin) c else still, r, kin, fade, turns, turn.v, big.v * tall.v); BuddyThings.before(d, act, s, t, pose(c, still, r, fade), level) }
    /** What its props are to show: minutes on a clock, a number on a die. */
    var turns = 0f

    companion object {
        private const val N = 120
        fun frac(x: Float) = x - floor(x)
        val round = CornerRadius.Zero
    }
}
