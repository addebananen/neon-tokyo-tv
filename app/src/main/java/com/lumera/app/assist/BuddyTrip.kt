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
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

/** How it brings the next screen: a film is drawn down like a cinema's screen, a game is hauled in from the side, an app it dives into. */
internal enum class TripKind(
    /** When the picture covers all there was, in seconds; the new screen may open a little before. */
    val covers: Float, val opens: Float
) { Film(0.78f, 0.36f), Game(1.16f, 0.62f), App(0.72f, 0.34f) }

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
                g.lookY = if (s < 0.14f) 0.7f else if (!done) 0.9f else -0.05f; g.tall = if (s < 0.12f) 0.80f else if (s < 0.55f) 1.42f else if (s < 0.70f) 0.76f else 1f
                g.happy = if (s > kind.covers + 0.02f) 1f else 0f; g.wide = 0.5f
            }
            TripKind.Game -> {
                val pulls = s in 0.24f..0.46f || s in 0.56f..0.96f
                g.lookX = if (s < 0.22f) 0.9f else if (!done) -0.8f else 0f; g.lean = if (pulls) -1.15f else if (s in 0.46f..0.56f) -0.3f else 0f
                g.tall = if (pulls) 0.90f else 1f; g.open = if (pulls) 0.16f else 1f; g.stir = if (pulls) 0.5f else 0f; g.happy = if (s > kind.covers) 1f else 0f
            }
            TripKind.App -> { g.lookY = if (s < 0.12f) 0.6f else 0.2f; g.tall = if (s < 0.10f) 0.78f else if (s < 0.30f) 1.25f else 0.8f; g.size = 1f; g.wide = 0.6f }
        }
    }

    /** Draws all of it; [from]: where it stood on the island, [r] its size there. */
    fun draw(d: DrawScope, from: Offset, r: Float) = with(d) {
        val fade = if (left < 0f) 1f else 1f - smooth(0f, GONE, left)
        if (fade <= 0f) return@with
        when (kind) {
            TripKind.Film -> film(this, from, r, fade)
            TripKind.Game -> game(this, from, r, fade)
            TripKind.App -> app(this, from, r, fade)
        }
    }

    /** Only the one who brought it, for the picture that is kept over a game. */
    fun rider(d: DrawScope, r: Float) = buddy.draw(d, at, r, fade = if (kind == TripKind.App) 0f else 1f - smooth(kind.covers + 0.55f, kind.covers + 0.80f, s))

    private fun film(d: DrawScope, from: Offset, r: Float, fade: Float) = with(d) {
        val h = size.height; val w = size.width
        val down = ease(((s - 0.12f) / 0.50f).coerceIn(0f, 1f))
        val rest = h * 0.86f
        val y = from.y + (rest - from.y) * down - r * 0.55f * bump(0.62f, 0.88f, s)
        val x = from.x + sin(down * PI.toFloat()) * w * 0.035f
        at = Offset(x, y)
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
        cloth(this, edge, fade, Offset(0f, -(1f - smooth(0f, 0.78f, s)) * h * 0.16f), Offset(x, y), r)
        buddy.draw(this, at, r, ceiling = if (s < 0.1f) 0f else null, fade = fade * (1f - smooth(kind.covers + 0.55f, kind.covers + 0.80f, s)))
    }

    private fun game(d: DrawScope, from: Offset, r: Float, fade: Float) = with(d) {
        val h = size.height; val w = size.width
        // over to the side in one leap, then two heaves: a game weighs more than a film
        val go = ease((s / 0.24f).coerceIn(0f, 1f))
        val p = 0.17f * ease(((s - 0.24f) / 0.20f).coerceIn(0f, 1f)) - 0.025f * bump(0.44f, 0.60f, s) + 0.83f * ease(((s - 0.56f) / 0.50f).coerceIn(0f, 1f))
        val y = from.y + (h * 0.56f - from.y) * go - h * 0.10f * sin(PI.toFloat() * go)
        val stop = w * 0.10f
        val x = (from.x + (w * 0.985f - from.x) * go) * (1 - p) + stop * p
        at = Offset(x, y)
        val lag = 0.17f * ease(((s - 0.30f) / 0.22f).coerceIn(0f, 1f)) - 0.015f * bump(0.46f, 0.62f, s) + 0.90f * ease(((s - 0.66f) / 0.50f).coerceIn(0f, 1f))
        val side = w * (1f - lag) + 4f; val mid = minOf(side, if (p < 0.01f) w + 4f else x + r * 0.3f - w * 0.16f * smooth(0.98f, 1.14f, s))
        val edge = Path().apply {
            moveTo(w + r, -r); lineTo(side, -r)
            val n = 40
            for (i in 0..n) { val v = h * i / n; val k = (v - y) / (h * 0.20f); val bell = exp(-k * k * 0.6f); lineTo(side + (mid - side) * bell + sin(v / h * 13f - s * 17f) * r * 0.10f * smooth(0.2f, 0.4f, s) * (1f - smooth(0.95f, 1.16f, s)), v) }
            lineTo(side, h + r); lineTo(w + r, h + r); close()
        }
        if (s > 0.2f) cloth(this, edge, fade, Offset((1f - smooth(0.2f, 1.16f, s)) * w * 0.14f, 0f), at, r)
        buddy.draw(this, at, r, fade = fade * (1f - smooth(kind.covers + 0.55f, kind.covers + 0.80f, s)))
    }

    private fun app(d: DrawScope, from: Offset, r: Float, fade: Float) = with(d) {
        val h = size.height; val w = size.width; val c = Offset(w / 2, h / 2)
        val go = ease((s / 0.30f).coerceIn(0f, 1f)); val grow = ((s - 0.28f) / 0.44f).coerceIn(0f, 1f); val g = grow * grow * (3 - 2 * grow)
        at = Offset(from.x + (c.x - from.x) * go, from.y + (c.y - from.y) * go * go)
        if (g > 0f) {
            val big = r * 0.9f + (sqrt(w * w + h * h) * 0.54f - r * 0.9f) * g
            val edge = Path().apply { val n = 64; for (i in 0..n) { val a = 2 * PI.toFloat() * i / n; val q = big * (1f + (1 - g) * (0.05f * sin(3 * a + s * 12f) + 0.03f * sin(5 * a - s * 17f))); val o = c + Offset(cos(a), sin(a)) * q; if (i == 0) moveTo(o.x, o.y) else lineTo(o.x, o.y) }; close() }
            cloth(this, edge, fade, Offset.Zero, c, r)
        }
        if (g < 0.5f) buddy.draw(this, at, r, fade = fade * (1f - smooth(0.05f, 0.4f, g)))
    }

    /** The next thing's picture inside [edge], with the light the one who pulls it throws on it. */
    private fun cloth(d: DrawScope, edge: Path, fade: Float, shift: Offset, by: Offset, r: Float) = with(d) {
        val light = buddy.kin.light
        for (i in 3 downTo 1) drawPath(edge, Color.Black.copy(alpha = 0.10f * fade), style = Stroke(r * 0.34f * i))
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
            val near = 1f - smooth(kind.covers - 0.1f, kind.covers + 0.5f, s) * 0.6f
            drawCircle(Brush.radialGradient(listOf(light.copy(alpha = 0.42f * near * fade), Color.Transparent), by, r * 5f), r * 5f, by)
        }
        drawPath(edge, light.copy(alpha = 0.22f * fade), style = Stroke(r * 0.22f))
        drawPath(edge, lerp(light, Color.White, 0.5f).copy(alpha = 0.85f * fade), style = Stroke(r * 0.05f))
    }

    private fun ease(t: Float) = if (t < 0.5f) 4 * t * t * t else 1f - (-2 * t + 2).let { it * it * it } / 2

    companion object {
        /** A little over the glass's edges, so the picture can drift as it comes. */
        const val LARGER = 1.04f
        const val GONE = 0.30f
    }
}
