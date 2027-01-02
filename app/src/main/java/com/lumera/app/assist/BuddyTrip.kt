package com.lumera.app.assist

import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.graphics.StrokeCap
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.sin

/** How it brings the next screen: a film is drawn down like a cinema's screen, a game is hauled in from the side, an app it dives into. */
internal enum class TripKind(
    /** When the picture covers all there was, in seconds; the new screen opens just before, never so it is seen coming. */
    val covers: Float, val opens: Float
) { Film(0.78f, 0.70f), Game(1.16f, 0.98f), App(0.72f, 0.64f) }

/**
 * The one who answers brings in what was asked for, whole screen, with the next thing's own
 * picture as the cloth it pulls. All of it is a function of the time [s] since it set off, so a
 * slow frame never leaves it behind.
 */
internal class BuddyTrip(val kind: TripKind, val buddy: Buddy, private val first: Color) {
    var s = 0f
        private set
    private var cloth: Cloth? = null
    private var artAt = 0f
    /** Its picture has been found. */
    fun wears(c: Cloth) { if (cloth == null) artAt = s; cloth = c }
    /** Seconds since the new screen stood ready under it; negative: not yet. */
    var left = -1f
    private var at = Offset.Zero

    init { buddy.carry = ::bends; buddy.begin(Act.Carry) }

    /** Counted up for every frame, for whatever draws it. */
    val frame = mutableIntStateOf(0)

    fun step(dt: Float) { s += dt; if (left >= 0f) left += dt; buddy.step(dt) }

    private fun bends(g: Aim) {
        val done = s > kind.covers
        when (kind) {
            TripKind.Film -> {
                g.lookY = if (s < 0.14f) 0.7f else if (!done) 0.9f else -0.05f; g.tall = if (s < 0.12f) 0.80f else if (s < 0.55f) 1.42f else if (s < 0.70f) 1.06f else 1f
                g.happy = if (s > kind.covers + 0.02f) 1f else 0f; g.wide = 0.5f; g.smile = 1f; g.mouth = if (!done) 0.25f else 0.5f * bump(kind.covers, kind.covers + 0.5f, s)
                // (both hands in the cloth over its head; then up in the air: there it is!)
                val up = if (!done) -1.02f else -0.45f; g.handL = 1f; g.handR = 1f; g.lx = -0.60f; g.rx = 0.60f; val high = if (done) up else up * buddy.height; g.ly = high; g.ry = high; if (done) { g.lx = -1f; g.rx = 1f }
            }
            TripKind.Game -> {
                val pulls = s in 0.24f..0.46f || s in 0.56f..0.96f
                g.lookX = if (s < 0.22f) 0.9f else if (!done) -0.8f else 0f; g.lean = if (pulls) -1.15f else if (s in 0.46f..0.56f) -0.3f else 0f
                g.tall = if (pulls) 0.90f else 1f; g.open = if (pulls) 0.16f else 1f; g.stir = if (pulls) 0.5f else 0f; g.happy = if (s > kind.covers) 1f else 0f
                // (it holds the cloth behind it, teeth clenched; and wipes its brow when the game is in)
                g.smile = if (done) 1f else if (pulls) -0.5f else 0.3f; g.blush = if (pulls) 1f else 0.7f; g.handL = if (s > 0.2f && !done) 1f else 0f; g.handR = if (s > 0.2f) 1f else 0f; g.lx = 0.72f; g.ly = 0.34f; g.rx = if (done) 0.62f else 1.02f; g.ry = if (done) -0.58f else -0.08f; g.mouth = if (done) 0.35f else 0f
            }
            TripKind.App -> { g.lookY = if (s < 0.12f) 0.6f else 0.2f; g.tall = if (s < 0.10f) 0.78f else if (s < 0.17f) 1.25f else 0.86f; g.size = 1f; g.wide = 0.6f; g.smile = 1f; g.mouth = 0.7f * smooth(0.10f, 0.3f, s); g.wink = smooth(0.32f, 0.37f, s); g.handL = 1f; g.handR = 1f; g.lx = -0.98f; g.rx = 0.98f; g.ly = -0.4f; g.ry = -0.4f }
        }
    }

    /** Draws all of it; [from]: where it stood on the island, [r] its size there. */
    fun draw(d: DrawScope, from: Offset, r0: Float) = with(d) {
        val r = r0 * near()
        val fade = if (left < 0f) 1f else 1f - smooth(0f, GONE, left)
        if (fade <= 0f) return@with
        when (kind) {
            TripKind.Film -> film(this, from, r, fade)
            TripKind.Game -> game(this, from, r, fade)
            TripKind.App -> app(this, from, r, fade)
        }
    }

    /** It comes nearer as it takes hold: what it does here is done for the whole room. */
    private fun near() = if (kind == TripKind.App) 1f else 1f + 0.52f * smooth(0.04f, 0.34f, s)

    /** Only the one who brought it, for the picture that is kept over a game. */
    fun rider(d: DrawScope, r0: Float) = buddy.draw(d, at, r0 * near(), fade = if (kind == TripKind.App || away() >= 1f) 0f else 1f)

    /** And away, once it stands there: a small crouch and down behind the edge, its light with it. 0..1 */
    private fun away() = ((s - kind.covers - 0.50f) / 0.25f).coerceIn(0f, 1f).let { it * it * (1.35f - 0.35f * it) - 0.10f * sin(PI.toFloat() * it) * (1f - it) }

    private fun film(d: DrawScope, from: Offset, r: Float, fade: Float) = with(d) {
        val h = size.height; val w = size.width
        val down = ease(((s - 0.12f) / 0.50f).coerceIn(0f, 1f))
        val rest = h * 0.86f
        val y = from.y + (rest - from.y) * down - r * 0.55f * bump(0.62f, 0.88f, s)
        val x = from.x + sin(down * PI.toFloat()) * w * 0.035f
        at = Offset(x, y + (h + r * 3.2f - y) * away())
        // the cloth's sides come after its middle, and run over the foot of the screen before they settle
        val side = ease(((s - 0.24f) / 0.50f).coerceIn(0f, 1f)) * (h * 1.10f) - 4f
        val mid = max(side, (y + r * 0.35f) * smooth(0.08f, 0.16f, s) + if (s > 0.60f) h * 0.3f * smooth(0.60f, 0.74f, s) else 0f)
        val edge = Path().apply {
            // (it begins outside the screen: no line along the screen's own edges)
            moveTo(-r, -r); lineTo(-r, side)
            val n = 48
            for (i in 0..n) { val u = w * i / n; val k = (u - x) / (w * (0.10f + 0.12f * down)); val bell = exp(-k * k * 0.55f); lineTo(u, side + (mid - side) * bell + sin(u / w * 18f + s * 16f) * r * 0.10f * (1f - smooth(0.6f, 0.78f, s)) * smooth(0.1f, 0.3f, s)) }
            lineTo(w + r, side); lineTo(w + r, -r); close()
        }
        grip = Offset(x, y - r * 0.4f); far = 0
        cloth(this, edge, fade, Offset(0f, -(1f - smooth(0f, 0.78f, s)) * h * 0.16f), at, r)
        if (away() < 1f) buddy.draw(this, at, r, ceiling = if (s < 0.1f) 0f else null, fade = fade)
    }

    private fun game(d: DrawScope, from: Offset, r: Float, fade: Float) = with(d) {
        val h = size.height; val w = size.width
        // over to the side in one leap, then two heaves: a game weighs more than a film
        val go = ease((s / 0.24f).coerceIn(0f, 1f))
        val p = 0.17f * ease(((s - 0.24f) / 0.20f).coerceIn(0f, 1f)) - 0.025f * bump(0.44f, 0.60f, s) + 0.83f * ease(((s - 0.56f) / 0.50f).coerceIn(0f, 1f))
        val y = from.y + (h * 0.56f - from.y) * go - h * 0.10f * sin(PI.toFloat() * go)
        val stop = w * 0.10f
        val x = (from.x + (w - r * 1.55f - from.x) * go) * (1 - p) + stop * p
        at = Offset(x - (x + r * 3.2f) * away(), y)
        val lag = 0.17f * ease(((s - 0.30f) / 0.22f).coerceIn(0f, 1f)) - 0.015f * bump(0.46f, 0.62f, s) + 0.90f * ease(((s - 0.66f) / 0.50f).coerceIn(0f, 1f))
        val side = w * (1f - lag) + 4f; val mid = minOf(side, if (p < 0.01f) w + 4f else x + r * 0.3f - w * 0.16f * smooth(0.98f, 1.14f, s))
        val edge = Path().apply {
            moveTo(w + r, -r); lineTo(side, -r)
            val n = 40
            for (i in 0..n) { val v = h * i / n; val k = (v - y) / (h * 0.20f); val bell = exp(-k * k * 0.6f); lineTo(side + (mid - side) * bell + sin(v / h * 13f - s * 17f) * r * 0.10f * smooth(0.2f, 0.4f, s) * (1f - smooth(0.95f, 1.16f, s)), v) }
            lineTo(side, h + r); lineTo(w + r, h + r); close()
        }
        grip = at; far = 1
        if (s > 0.2f) cloth(this, edge, fade, Offset((1f - smooth(0.2f, 1.16f, s)) * w * 0.14f, 0f), at, r)
        if (away() < 1f) buddy.draw(this, at, r, fade = fade)
    }

    private fun app(d: DrawScope, from: Offset, r: Float, fade: Float) = with(d) {
        val h = size.height; val w = size.width; val c = Offset(w / 2, h / 2)
        val go = ease((s / 0.30f).coerceIn(0f, 1f)); val grow = ((s - 0.28f) / 0.44f).coerceIn(0f, 1f); val g = grow * grow * (3 - 2 * grow)
        at = Offset(from.x + (c.x - from.x) * go, from.y + (c.y - from.y) * go * go)
        if (g > 0f) {
            // it is the way in itself: its own body opens, from a drop to the whole of the glass
            val rx = r * buddy.kin.wide + (w * 0.60f - r) * g; val ry = r * buddy.kin.high + (h * 0.60f - r) * g; val pw = 2f + 7f * g * g; val soft = 1f - g
            fun on(a: Float, k: Float = 1f): Offset { val ca = cos(a); val sa = sin(a); val q = (abs(ca).pow(pw) + abs(sa).pow(pw)).pow(-1f / pw) * (1f + soft * (0.15f * max(0f, -sa).pow(5) + 0.03f * sin(2 * a + s * 13f) + 0.02f * sin(3 * a - s * 17f))); return c + Offset(rx * q * ca * k, ry * q * sa * k) }
            val edge = Path().apply { val n = 360; for (i in 0..n) { val o = on(2 * PI.toFloat() * i / n); if (i == 0) moveTo(o.x, o.y) else lineTo(o.x, o.y) }; close() }
            far = -1
            cloth(this, edge, fade, Offset.Zero, c, r)
            // (its colour clears as it opens, the room's light stays on its shoulder, and its face, glad, comes up close and is gone as one goes through)
            val own = 1f - smooth(0.20f, 0.62f, g); val deep = buddy.kin.deep; val light = buddy.kin.light
            clipPath(edge) { drawRect(Brush.verticalGradient(listOf(lerp(deep, light, 0.04f), lerp(deep, light, 0.34f), lerp(light, Color.White, 0.10f)), c.y - ry, c.y + ry), alpha = own * fade)
                drawCircle(Brush.radialGradient(listOf(lerp(light, Color.White, 0.3f).copy(alpha = 0.7f * own * fade), Color.Transparent), c + Offset(rx * 0.3f, ry * 0.6f), ry * 1.3f), ry * 1.3f, c + Offset(rx * 0.3f, ry * 0.6f)) }
            val shine = (1f - smooth(0.25f, 0.8f, g)) * fade
            if (shine > 0.01f) { val p = Path().apply { for (i in 0..16) { val o = on(3.42f + 0.92f * i / 16f, 0.90f); if (i == 0) moveTo(o.x, o.y) else lineTo(o.x, o.y) } }; val thick = r * (0.18f + 0.5f * g); drawPath(p, Color.White.copy(alpha = 0.10f * shine), style = Stroke(thick * 1.9f, cap = StrokeCap.Round)); drawPath(p, Color.White.copy(alpha = 0.60f * shine), style = Stroke(thick, cap = StrokeCap.Round)) }
            val look = (1f - smooth(0.42f, 0.54f, s)) * fade
            if (look > 0.01f) buddy.faceAlone(this, c, r * (1f + 6.5f * g), look)
        } else buddy.draw(this, at, r, fade = fade)
    }

    /** The next thing's picture inside [edge], with the light the one who pulls it throws on it. */
    private var grip = Offset.Zero
    /** Where the cloth hangs from: 0 the upper edge, 1 the right one, -1: it is none. */
    private var far = -1

    private fun cloth(d: DrawScope, edge: Path, fade: Float, shift: Offset, by: Offset, r: Float) = with(d) {
        val light = buddy.kin.light
        // (its shade on what it covers: soft, without a step in it)
        for (i in 9 downTo 1) drawPath(edge, Color.Black.copy(alpha = 0.050f * (1f - i / 11f) * fade), style = Stroke(r * 0.17f * i))
        clipPath(edge) {
            val seen = if (cloth == null) 0f else smooth(0f, 0.16f, s - artAt + 0.02f); val tint = lerp(first, cloth?.tint ?: first, seen)
            drawRect(Brush.linearGradient(listOf(lerp(tint, Color.Black, 0.30f), lerp(tint, Color.Black, 0.78f)), Offset.Zero, Offset(size.width, size.height)), alpha = fade)
            cloth?.mark?.let { a ->
                // (a box or an icon stands in the middle, lit from behind by its own colour, and comes up to its size)
                val q = 0.86f + 0.14f * smooth(0.2f, kind.covers, s); val k = minOf(size.height * (if (a.height > a.width) 0.56f else 0.30f) / a.height, size.width * 0.34f / a.width) * q
                val dw = (a.width * k).toInt(); val dh = (a.height * k).toInt(); val m = Offset(size.width / 2, size.height / 2) + shift * 0.6f
                drawCircle(Brush.radialGradient(listOf(lerp(tint, Color.White, 0.25f).copy(alpha = 0.5f * fade * seen), Color.Transparent), m, size.height * 0.62f), size.height * 0.62f, m)
                drawImage(a, IntOffset.Zero, IntSize(a.width, a.height), IntOffset((m.x - dw / 2).toInt(), (m.y - dh / 2).toInt()), IntSize(dw, dh), alpha = fade * seen, filterQuality = androidx.compose.ui.graphics.FilterQuality.Medium)
            }
            cloth?.picture?.let { a ->
                val k = max(size.width / a.width, size.height / a.height) * LARGER
                val dw = (a.width * k).toInt(); val dh = (a.height * k).toInt()
                drawImage(a, IntOffset.Zero, IntSize(a.width, a.height), IntOffset(((size.width - dw) / 2 + shift.x).toInt(), ((size.height - dh) / 2 + shift.y).toInt()), IntSize(dw, dh), alpha = fade * seen, filterQuality = androidx.compose.ui.graphics.FilterQuality.Medium)
            }
            drawRect(Brush.verticalGradient(0f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.34f * fade)))
            // the folds the pull makes in it: from the hand that holds it out to where it hangs, and gone as it comes to rest
            val pull = if (far < 0) 0f else (1f - smooth(kind.covers * 0.72f, kind.covers + 0.06f, s)) * smooth(0.1f, 0.3f, s) * fade
            if (pull > 0.01f) rotate(if (far == 0) 90f else 180f, grip) {
                // (they fan out from its grip: dark in the valley, lit on the ridge beside it)
                val wide = if (far == 0) 0.40f else 0.34f; val ends = ArrayList<Pair<Float, Color>>(FOLDS * 4 + 2); ends += 0f to Color.Transparent
                for (i in 0 until FOLDS) {
                    val a = 0.5f - wide / 2 + wide * (i + 0.10f + 0.10f * sin(i * 2.4f)) / FOLDS; val b = wide * (0.66f + 0.14f * sin(i * 1.7f + 1f)) / FOLDS; val k = pull * (0.75f + 0.25f * sin(i * 3.1f))
                    ends += a to Color.Black.copy(alpha = 0f); ends += a + b * 0.42f to Color.Black.copy(alpha = 0.30f * k); ends += a + b * 0.66f to Color.White.copy(alpha = 0.075f * k); ends += a + b to Color.White.copy(alpha = 0f)
                }
                ends += 1f to Color.Transparent
                val big = size.width * 1.3f
                drawRect(Brush.sweepGradient(*ends.toTypedArray(), center = grip), grip - Offset(big, big), androidx.compose.ui.geometry.Size(2 * big, 2 * big))
            }
            // (and its hem, a little heavier than the rest)
            if (far >= 0) for (i in 5 downTo 1) drawPath(edge, Color.Black.copy(alpha = 0.055f * fade), style = Stroke(r * 0.26f * i))
            val near = if (kind == TripKind.App) 1f - smooth(0.34f, kind.covers, s) else 1f - smooth(kind.covers - 0.1f, kind.covers + 0.5f, s) * 0.6f
            drawCircle(Brush.radialGradient(listOf(light.copy(alpha = 0.42f * near * fade), Color.Transparent), by, r * 5f), r * 5f, by)
        }
        drawPath(edge, light.copy(alpha = 0.22f * fade), style = Stroke(r * 0.22f))
        drawPath(edge, lerp(light, Color.White, 0.5f).copy(alpha = 0.85f * fade), style = Stroke(r * 0.05f))
    }

    private fun ease(t: Float) = if (t < 0.5f) 4 * t * t * t else 1f - (-2 * t + 2).let { it * it * it } / 2

    companion object {
        /** A little over the glass's edges, so the picture can drift as it comes. */
        const val LARGER = 1.04f
        private const val FOLDS = 6
        const val GONE = 0.30f
    }
}
