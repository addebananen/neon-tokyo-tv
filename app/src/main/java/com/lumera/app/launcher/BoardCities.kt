package com.lumera.app.launcher

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import java.util.Random
import kotlin.math.cos
import kotlin.math.sin

/*
 * The city on Home's City widget, drawn from nothing but its sun: the sky it has this minute,
 * its houses against it, one thing one knows it by, and its windows lit as the dark comes. Drawn
 * once for each minute's light, so a widget at rest costs nothing.
 */

@Composable
internal fun BoxScope.CityView(c: CityNow, size: BoardSize, dim: Float = 0f, home: Boolean = false) {
    Box(Modifier.fillMaxSize().drawWithCache {
        val sky = skyColours(c.sun, c.rising)
        val dark = (1f - ((c.sun + 7) / 12).toFloat()).coerceIn(0f, 1f)
        val w = this.size.width
        val h = this.size.height
        val d = density
        // (one block's size: the same houses in every size of the widget, more of them in the larger)
        val u = if (size == BoardSize.Large) 1.75f * d else d
        val sea = c.city == BoardCity.Sydney || c.city == BoardCity.SanFrancisco
        val ground = h * if (sea) 0.86f else 1f
        val far = houses(c.city.ordinal * 31L + 7, w, ground, u, 0.55f, tall = 15f..34f)
        val near = houses(c.city.ordinal * 31L + 3, w, ground, u, 1f, tall = 8f..23f)
        val mark = landmark(c.city)
        val haze = lerp(sky[2], sky[1], 0.35f)
        val inkFar = lerp(haze, Color(0xFF0A1230), 0.34f + 0.26f * dark)
        val ink = lerp(lerp(haze, Color(0xFF101A3C), 0.72f), Color(0xFF060A1E), dark)
        val brush = Brush.verticalGradient(0f to sky[0], 0.58f to sky[1], 1f to sky[2])
        val rnd = Random(c.city.ordinal * 13L + 5)
        val stars = List(if (size == BoardSize.Small) 26 else 48) { Triple(rnd.nextFloat() * w, rnd.nextFloat() * h * 0.62f, 0.35f + rnd.nextFloat() * 0.65f) }
            // (none among the words: one on the y of "Tokyo" read as part of it, h16)
            .filter { (x, _, _) -> x > (if (size == BoardSize.Small) 122f else 236f) * d }
        val tall = when (size) { BoardSize.Small -> h * 0.84f; BoardSize.Wide -> h * 0.88f; BoardSize.Large -> h * 0.86f } * mark.height
        val mx = w * when (size) { BoardSize.Small -> 0.77f; BoardSize.Wide -> 0.76f; BoardSize.Large -> 0.75f }
        val glowAt = Offset(mx, ground - tall * 0.4f)
        val sunAt = Offset(w * (if (c.rising) 0.5f else 0.58f), ground - h * (0.08f + (c.sun / 60.0).toFloat().coerceIn(0f, 0.7f)))
        // (the window of whoever lives there: lit while they are up, dark once they sleep)
        val window = if (home && c.awake) near.windows.filter { it.left in w * 0.3f..w * 0.58f }.minByOrNull { it.top } else null
        onDrawBehind {
            // (Home's own light comes through its sky a little, as through the glass beside it: round 64)
            drawRect(brush, alpha = SKY)
            if (dark > 0.4f) stars.forEach { (x, y, a) -> drawCircle(Color.White.copy(alpha = a * (dark - 0.4f) * 1.3f), 0.75f * d, Offset(x, y)) }
            if (c.sun > -1) {
                val r = 9f * u
                drawCircle(Brush.radialGradient(listOf(Color(0xFFFFF1D0).copy(alpha = 0.7f), Color.Transparent), sunAt, r * 4.2f), r * 4.2f, sunAt)
                drawCircle(Color(0xFFFFF6E2), r * 0.72f, sunAt)
            }
            far.draw(this, inkFar, 0f, u)
            // (what the city is known by goes dark last, and is lit again first)
            val lamps = dark * OffGrid.last()
            if (lamps > 0f && mark.lamp != null) drawCircle(Brush.radialGradient(listOf(mark.lamp.copy(alpha = 0.42f * lamps), Color.Transparent), glowAt, tall * 0.75f), tall * 0.75f, glowAt)
            mark.draw(this, mx, ground, tall, ink, lamps, dark)
            near.draw(this, ink, dark, u)
            window?.let { r ->
                drawCircle(Brush.radialGradient(listOf(BoardWarm.copy(alpha = 0.36f + 0.44f * dark), Color.Transparent), r.center, 14f * u), 14f * u, r.center)
                // (larger than the town's other lights, which it was lost among: h15)
                drawRect(Color(0xFFFFE3B0), Offset(r.left - 1.4f * u, r.top - 1.4f * u), Size(r.width + 2.8f * u, r.height + 2.8f * u))
            }
            if (sea) {
                // The harbour: the sky lying on the water, and the lights in it
                drawRect(Brush.verticalGradient(listOf(lerp(sky[2], ink, 0.45f), lerp(sky[0], ink, 0.5f)), startY = ground, endY = h), Offset(0f, ground), Size(w, h - ground))
                drawLine(Color.White.copy(alpha = 0.22f), Offset(0f, ground), Offset(w, ground), 0.8f * d)
            }
            if (dim > 0f) drawRect(Color(0xFF040818).copy(alpha = dim))
        }
    })
}

/** How much of a city's sky is its own; the rest is Home's glass behind it. */
private const val SKY = 0.84f

private class Houses(val shape: Path, val windows: List<Rect>) {
    fun draw(s: DrawScope, ink: Color, dark: Float, u: Float) = with(s) {
        drawPath(shape, ink)
        // (without the network the town goes dark too, all but the window one knows: h19)
        val out = OffGrid.out
        if (dark > 0.05f) windows.forEachIndexed { i, r -> drawRect((if (i % 5 == 0) Color(0xFFBFE0FF) else Color(0xFFFFD79A)).copy(alpha = (0.45f + 0.12f * (i % 4)) * dark * OffGrid.lit(i, out)), r.topLeft, r.size) }
    }
}

/** A row of houses along the foot, the same every time for one [seed]. */
private fun houses(seed: Long, w: Float, ground: Float, u: Float, dense: Float, tall: ClosedFloatingPointRange<Float>): Houses {
    val r = Random(seed)
    val path = Path()
    val windows = ArrayList<Rect>()
    var x = -4f * u
    while (x < w) {
        val wide = (7f + r.nextFloat() * 10f) * u
        // (lower to the left, where the words stand)
        val lean = 0.62f + 0.38f * (x / w).coerceIn(0f, 1f)
        val high = (tall.start + r.nextFloat() * r.nextFloat() * (tall.endInclusive - tall.start)) * u * lean
        path.addRect(Rect(x, ground - high, x + wide, ground + u))
        if (r.nextInt(4) == 0) path.addRect(Rect(x + wide * 0.44f, ground - high - 4f * u, x + wide * 0.44f + 0.9f * u, ground - high))
        if (dense >= 1f) {
            var wy = ground - high + 2.4f * u
            while (wy < ground - 2f * u) {
                var wx = x + 1.8f * u
                while (wx < x + wide - 2.4f * u) {
                    if (r.nextInt(100) < 38) windows.add(Rect(wx, wy, wx + 1.15f * u, wy + 1.35f * u))
                    wx += 2.7f * u
                }
                wy += 3.3f * u
            }
        }
        x += wide + (if (r.nextInt(3) == 0) 1.2f * u else 0f)
    }
    return Houses(path, windows)
}

/** What a city is known by: its [body] on a unit square (x -0.5..0.5, y 0 at the ground to 1 at the top), how tall it stands, and the light it wears at night. */
private class Landmark(val height: Float, val lamp: Color?, val body: Path, val lines: Path? = null, val lit: Path? = null, val pale: Boolean = false) {
    fun draw(s: DrawScope, x: Float, ground: Float, tall: Float, ink: Color, dark: Float, night: Float) = with(s) {
        val m = androidx.compose.ui.graphics.Matrix().apply { translate(x, ground); scale(tall, -tall) }
        fun placed(p: Path) = Path().apply { addPath(p); transform(m) }
        val day = if (pale) lerp(Color(0xFFF3F6FF), ink, 0.12f + 0.55f * night) else ink
        val b = placed(body)
        drawPath(b, if (lamp != null && dark > 0f) Brush.verticalGradient(listOf(lerp(day, lamp, 0.62f * dark), lerp(day, lamp, 0.95f * dark)), startY = ground - tall, endY = ground) else androidx.compose.ui.graphics.SolidColor(day))
        lines?.let { drawPath(placed(it), if (lamp != null) lerp(day, lamp, 0.8f * dark) else day, style = Stroke(1.1f * density, cap = StrokeCap.Round)) }
        lit?.let { drawPath(placed(it), lerp(lerp(day, Color.White, 0.3f * (1f - (night - dark).coerceIn(0f, 1f))), Color(0xFFFFF0C4), dark)) }
    }
}

private fun Path.poly(vararg p: Float) {
    moveTo(p[0], p[1])
    for (i in 2 until p.size step 2) lineTo(p[i], p[i + 1])
    close()
}

/** Both sides of a tower at once: [half] gives its half width at each height. */
private fun tower(steps: Int, half: (Float) -> Float): Path = Path().apply {
    for (i in 0..steps) { val y = i / steps.toFloat(); if (i == 0) moveTo(-half(y), y) else lineTo(-half(y), y) }
    for (i in steps downTo 0) { val y = i / steps.toFloat(); lineTo(half(y), y) }
    close()
}

private fun landmark(city: BoardCity): Landmark = when (city) {
    // The mast, the legs bowing out, the arch between them and the two decks
    BoardCity.Tokyo -> {
        val half = { y: Float -> if (y > 0.86f) 0.006f else 0.014f + 0.17f * Math.pow((1.0 - y / 0.86).coerceIn(0.0, 1.0), 2.1).toFloat() }
        val legs = Path().apply {
            for (side in floatArrayOf(-1f, 1f)) {
                for (i in 0..24) { val y = i / 24f; val x = side * half(y); if (i == 0) moveTo(x, y) else lineTo(x, y) }
                for (i in 24 downTo 0) { val y = i / 24f; lineTo(side * (half(y) - (0.012f + 0.03f * (1f - y))).coerceAtLeast(0f), y) }
                close()
            }
            poly(-0.075f, 0.36f, 0.075f, 0.36f, 0.066f, 0.415f, -0.066f, 0.415f)
            poly(-0.034f, 0.665f, 0.034f, 0.665f, 0.03f, 0.7f, -0.03f, 0.7f)
        }
        val braces = Path().apply {
            var y = 0.13f
            while (y < 0.64f) {
                val up = y + 0.035f + 0.075f * (1f - y)
                moveTo(-half(y), y); lineTo(half(up), up); moveTo(half(y), y); lineTo(-half(up), up)
                y = up
            }
            moveTo(-half(0.1f), 0.1f); quadraticBezierTo(0f, 0.19f, half(0.1f), 0.1f)
        }
        Landmark(1f, Color(0xFFFF7A3C), legs, braces, Path().apply { poly(-0.07f, 0.375f, 0.07f, 0.375f, 0.066f, 0.395f, -0.066f, 0.395f) })
    }
    BoardCity.Paris -> {
        val half = { y: Float -> if (y > 0.94f) 0.005f else 0.012f + 0.205f * Math.pow((1.0 - y / 0.94).coerceIn(0.0, 1.0), 2.7).toFloat() }
        val legs = Path().apply {
            for (side in floatArrayOf(-1f, 1f)) {
                for (i in 0..24) { val y = i / 24f; val x = side * half(y); if (i == 0) moveTo(x, y) else lineTo(x, y) }
                for (i in 24 downTo 0) { val y = i / 24f; lineTo(side * (half(y) - (0.014f + 0.055f * (1f - y) * (1f - y))).coerceAtLeast(0f), y) }
                close()
            }
            poly(-0.155f, 0.195f, 0.155f, 0.195f, 0.145f, 0.225f, -0.145f, 0.225f)
            poly(-0.078f, 0.4f, 0.078f, 0.4f, 0.072f, 0.425f, -0.072f, 0.425f)
        }
        val braces = Path().apply {
            var y = 0.23f
            while (y < 0.84f) {
                val up = y + 0.03f + 0.065f * (1f - y)
                moveTo(-half(y), y); lineTo(half(up), up); moveTo(half(y), y); lineTo(-half(up), up)
                y = up
            }
            moveTo(-0.13f, 0.02f); quadraticBezierTo(0f, 0.31f, 0.13f, 0.02f)
        }
        Landmark(1f, Color(0xFFFFC36B), legs, braces)
    }
    BoardCity.NewYork -> Landmark(1f, null, Path().apply {
        poly(-0.115f, 0f, 0.115f, 0f, 0.115f, 0.17f, 0.085f, 0.17f, 0.085f, 0.62f, 0.062f, 0.62f, 0.062f, 0.7f, 0.036f, 0.7f, 0.03f, 0.79f, 0.007f, 0.82f, 0.003f, 1f, -0.003f, 1f, -0.007f, 0.82f, -0.03f, 0.79f, -0.036f, 0.7f, -0.062f, 0.7f, -0.062f, 0.62f, -0.085f, 0.62f, -0.085f, 0.17f, -0.115f, 0.17f)
        poly(0.24f, 0f, 0.4f, 0f, 0.37f, 0.58f, 0.32f, 0.62f, 0.27f, 0.58f)
    }, lit = Path().apply {
        poly(-0.062f, 0.625f, 0.062f, 0.625f, 0.062f, 0.695f, -0.062f, 0.695f); poly(-0.03f, 0.71f, 0.03f, 0.71f, 0.026f, 0.785f, -0.026f, 0.785f)
        for (row in 0..9) for (col in 0..3) if ((row * 7 + col * 3) % 5 != 0) { val x = -0.066f + col * 0.037f; val y = 0.2f + row * 0.04f; poly(x, y, x + 0.016f, y, x + 0.016f, y + 0.018f, x, y + 0.018f) }
    })
    BoardCity.London -> Landmark(0.94f, null, Path().apply {
        poly(-0.07f, 0f, 0.07f, 0f, 0.07f, 0.62f, 0.084f, 0.64f, 0.084f, 0.78f, 0.07f, 0.8f, 0.045f, 0.87f, 0.045f, 0.9f, 0f, 1f, -0.045f, 0.9f, -0.045f, 0.87f, -0.07f, 0.8f, -0.084f, 0.78f, -0.084f, 0.64f, -0.07f, 0.62f)
        poly(-0.62f, 0f, -0.07f, 0f, -0.07f, 0.2f, -0.12f, 0.2f, -0.12f, 0.25f, -0.15f, 0.25f, -0.15f, 0.2f, -0.3f, 0.2f, -0.3f, 0.27f, -0.33f, 0.27f, -0.33f, 0.2f, -0.62f, 0.2f)
    }, lit = Path().apply { addOval(Rect(-0.056f, 0.654f, 0.056f, 0.766f)); for (i in 0..5) { val y = 0.08f + i * 0.085f; poly(-0.03f, y, -0.012f, y, -0.012f, y + 0.045f, -0.03f, y + 0.045f); poly(0.012f, y, 0.03f, y, 0.03f, y + 0.045f, 0.012f, y + 0.045f) } })
    // The shells one behind the other, on the point
    BoardCity.Sydney -> Landmark(0.56f, null, Path().apply {
        fun shell(x: Float, high: Float, way: Float) {
            moveTo(x, 0.12f); cubicTo(x + way * high * 0.12f, high * 0.72f, x + way * high * 0.5f, high * 0.98f, x + way * high * 0.86f, high)
            cubicTo(x + way * high * 0.74f, high * 0.7f, x + way * high * 0.8f, 0.3f, x + way * high * 0.86f, 0.12f); close()
        }
        shell(-0.52f, 0.62f, 1f); shell(-0.24f, 1f, 1f); shell(0.12f, 0.8f, 1f); shell(1.0f, 0.5f, -1f)
        poly(-0.72f, 0f, 1.12f, 0f, 1.06f, 0.12f, -0.66f, 0.12f)
    }, pale = true)
    // The church on the hill: its wings stepping up to the tower like the basalt they were drawn from
    BoardCity.Reykjavik -> Landmark(0.9f, null, Path().apply {
        moveTo(-0.44f, 0f)
        for (i in 0..10) { val f = i / 10f; val x = -0.44f + 0.36f * f; val y = 0.1f + 0.56f * f * f; lineTo(x, y); lineTo(x + 0.02f, y) }
        lineTo(-0.07f, 0.86f); lineTo(-0.035f, 0.9f); lineTo(0f, 1f); lineTo(0.035f, 0.9f); lineTo(0.07f, 0.86f)
        for (i in 10 downTo 0) { val f = i / 10f; val x = 0.44f - 0.36f * f; val y = 0.1f + 0.56f * f * f; lineTo(x - 0.02f, y); lineTo(x, y) }
        lineTo(0.44f, 0f); close()
    }, lit = Path().apply { for (x in floatArrayOf(-0.034f, 0f, 0.034f)) poly(x - 0.008f, 0.4f, x + 0.008f, 0.4f, x + 0.008f, 0.78f, x - 0.008f, 0.78f); addOval(Rect(-0.03f, 0.8f, 0.03f, 0.86f)) }, pale = true)
    BoardCity.Dubai -> Landmark(1f, null, tower(40) { y -> 0.004f + 0.108f * (1f - kotlin.math.floor(y * 9f) / 9f) * (if (y > 0.9f) 0.4f else 1f) }, lit = Path().apply {
        for (i in 0..15) { val y = 0.05f + i * 0.052f; val x = 0.62f * (0.108f * (1f - kotlin.math.floor(y * 9f) / 9f)); poly(-x, y, -x + 0.008f, y, -x + 0.008f, y + 0.03f, -x, y + 0.03f); poly(x - 0.008f, y + 0.02f, x, y + 0.02f, x, y + 0.05f, x - 0.008f, y + 0.05f) }
    })
    BoardCity.SanFrancisco -> {
        val a = -0.62f; val b = 0.42f; val deck = 0.3f; val top = 0.98f
        fun sag(x: Float): Float { val m = (a + b) / 2; val k = (x - m) / ((b - a) / 2); return deck + 0.06f + (top - deck - 0.06f) * k * k }
        Landmark(0.78f, Color(0xFFFF6A45), Path().apply {
            for (x in floatArrayOf(a, b)) { poly(x - 0.045f, 0f, x - 0.022f, 0f, x - 0.02f, top, x - 0.04f, top); poly(x + 0.022f, 0f, x + 0.045f, 0f, x + 0.04f, top, x + 0.02f, top); for (y in floatArrayOf(0.44f, 0.62f, 0.79f, 0.94f)) poly(x - 0.034f, y, x + 0.034f, y, x + 0.034f, y + 0.03f, x - 0.034f, y + 0.03f) }
            poly(-1.9f, deck, 1.2f, deck, 1.2f, deck + 0.032f, -1.9f, deck + 0.032f)
        }, Path().apply {
            for (i in 0..24) { val x = a + (b - a) * i / 24f; if (i == 0) moveTo(x, sag(x)) else lineTo(x, sag(x)) }
            for (i in 1..23) { val x = a + (b - a) * i / 24f; moveTo(x, sag(x)); lineTo(x, deck) }
            moveTo(a, top); quadraticBezierTo(a - 0.32f, 0.46f, a - 0.72f, deck); moveTo(b, top); quadraticBezierTo(b + 0.3f, 0.46f, b + 0.7f, deck)
        })
    }
}
