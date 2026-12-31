package com.lumera.app.launcher

import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import com.lumera.app.R
import com.lumera.app.data.model.ThemeEntity
import com.lumera.app.ui.components.lookBackdropFilter
import com.lumera.app.ui.components.secondTube
import com.lumera.app.ui.theme.DefaultThemes
import com.lumera.app.youtube.ui.YtLook
import com.lumera.app.youtube.ui.ytScene

/*
 * The theme picker's cards for the OS's own apps: YouTube and the film app drawn small in a look,
 * so a look reads at a glance without opening the app. Drawn on a 164 x 92 grid (the card's own
 * size in dp) and scaled to whatever the card is.
 */

/** Four made-up videos: a sunset, the sea, a city at night and a forest, each with the colour it lends the ambient look. */
private class MockVideo(val top: Color, val bottom: Color, val light: Color, val ambient: Color)

private val MockVideos = listOf(
    MockVideo(Color(0xFFFF9A62), Color(0xFF3B1D4E), Color(0xFFFFD58F), Color(0xFFFF8A4C)),
    MockVideo(Color(0xFF86D8EC), Color(0xFF0B3858), Color(0xFFE9FBFF), Color(0xFF3FB8E0)),
    MockVideo(Color(0xFF2C1A55), Color(0xFF0A0919), Color(0xFFFF5FC8), Color(0xFFB45CFF)),
    MockVideo(Color(0xFFB6E39A), Color(0xFF1C4A2E), Color(0xFFF4FFD8), Color(0xFF5CD68A))
)

private val YtRed = Color(0xFFFF0033)
private val YtText = Color(0xFFF1F1F1)

/** A video's picture, small: its sky, its light (sun, horizon or lit windows) and its ground. */
private fun DrawScope.scene(s: MockVideo, i: Int, at: Offset, box: Size, corner: Float) {
    val r = CornerRadius(corner)
    drawRoundRect(Brush.verticalGradient(listOf(s.top, s.bottom), startY = at.y, endY = at.y + box.height), at, box, r)
    clipRect(at.x, at.y, at.x + box.width, at.y + box.height) {
        when (i % 4) {
            0 -> drawCircle(s.light, box.height * 0.2f, Offset(at.x + box.width * 0.68f, at.y + box.height * 0.56f))
            1 -> drawRect(s.light.copy(alpha = 0.55f), Offset(at.x, at.y + box.height * 0.52f), Size(box.width, box.height * 0.05f))
            2 -> repeat(5) { k ->
                val x = at.x + box.width * (0.12f + k * 0.17f)
                val h = box.height * (0.35f + 0.1f * ((k * 7) % 3))
                drawRect(Color(0xFF15102C), Offset(x, at.y + box.height - h), Size(box.width * 0.13f, h))
                drawRect(if (k % 2 == 0) s.light else Color(0xFF5FE6FF), Offset(x + box.width * 0.04f, at.y + box.height - h + box.height * 0.08f), Size(box.width * 0.04f, box.height * 0.05f))
            }
            else -> drawCircle(s.light.copy(alpha = 0.35f), box.width * 0.4f, Offset(at.x + box.width * 0.2f, at.y))
        }
    }
}

/**
 * YouTube in a look: its night, the rail with YouTube's red logo, a row of videos and one in focus
 * lit in the look's light, the next row peeking in under it. The ambient look's night takes the
 * colour of the video in focus; while its card has the focus, the focus walks along the row and
 * the light follows it.
 */
@Composable
internal fun YtLookSample(look: YtLook, playing: Boolean) {
    val walk: State<Float>? = if (look.ambient && playing) {
        rememberInfiniteTransition(label = "ytLookWalk").animateFloat(0f, 3f, infiniteRepeatable(tween(7200, easing = LinearEasing)), label = "walk")
    } else null
    Canvas(Modifier.fillMaxSize()) {
        val u = size.width / 164f
        drawRect(Brush.verticalGradient(listOf(look.top, look.night, look.deep)))
        // Where the focus is: the first video, or (ambient, playing) walking along the row
        val t = walk?.value ?: 0f
        val at = t.toInt().coerceIn(0, 2)
        val f = t - at
        // The focus moves on over the last fifth of each step
        val move = ((f - 0.8f) / 0.2f).coerceIn(0f, 1f)
        val focus = at + move * move * (3f - 2f * move)
        if (look.ambient) {
            val from = MockVideos[at].ambient
            val to = MockVideos[(at + 1).coerceAtMost(3)].ambient
            val c = lerp(from, to, move)
            drawRect(Brush.radialGradient(listOf(c.copy(alpha = 0.42f), c.copy(alpha = 0.12f), Color.Transparent), Offset(size.width * 0.74f, size.height * 0.08f), size.width * 0.7f))
            drawRect(Brush.radialGradient(listOf(c.copy(alpha = 0.18f), Color.Transparent), Offset(size.width * 0.3f, size.height * 1.05f), size.width * 0.6f))
        } else {
            drawRect(Brush.radialGradient(listOf(look.glowDeep.copy(alpha = 0.16f), Color.Transparent), Offset(0f, 0f), size.width * 0.5f))
            // The look's own night: a cinema's light from above, a grid to the horizon, lanterns below
            ytScene(look.scene)
        }
        // The rail: YouTube's logo up top, four quiet marks under it
        drawRect(look.panel.copy(alpha = 0.92f), Offset.Zero, Size(15f * u, size.height))
        drawRect(Color.White.copy(alpha = 0.06f), Offset(15f * u, 0f), Size(0.6f * u, size.height))
        drawRoundRect(YtRed, Offset(3.6f * u, 6f * u), Size(8f * u, 5.6f * u), CornerRadius(1.7f * u))
        drawPath(
            Path().apply {
                moveTo(6.7f * u, 7.4f * u); lineTo(9.4f * u, 8.8f * u); lineTo(6.7f * u, 10.2f * u); close()
            },
            Color.White
        )
        for (i in 0 until 4) {
            drawCircle(if (i == 0) YtText.copy(alpha = 0.9f) else look.muted.copy(alpha = 0.5f), 1.4f * u, Offset(7.6f * u, (23f + i * 9f) * u))
        }
        // The row's heading
        drawRoundRect(YtText.copy(alpha = 0.92f), Offset(22f * u, 9f * u), Size(30f * u, 3.4f * u), CornerRadius(1.7f * u))
        drawRoundRect(look.muted.copy(alpha = 0.55f), Offset(55f * u, 9.5f * u), Size(14f * u, 2.4f * u), CornerRadius(1.2f * u))
        // A row of videos, and the next one under it
        val cw = 38f * u
        val ch = cw * 9f / 16f
        val gap = 5f * u
        val rowY = 18f * u
        for (i in 0 until 4) {
            val x = 22f * u + i * (cw + gap)
            val lit = (1f - kotlin.math.abs(focus - i)).coerceIn(0f, 1f)
            val s = 1f + 0.08f * lit
            val w = cw * s
            val h = ch * s
            val p = Offset(x - (w - cw) / 2f, rowY - (h - ch) / 2f)
            scene(MockVideos[i], i, p, Size(w, h), 2.6f * u * s)
            if (i == 1) {
                // Watched part way: YouTube's red line along its foot
                drawRect(Color.White.copy(alpha = 0.35f), Offset(p.x, p.y + h - 1.2f * u), Size(w, 1.2f * u))
                drawRect(YtRed, Offset(p.x, p.y + h - 1.2f * u), Size(w * 0.6f, 1.2f * u))
            }
            // Out of focus, sunk into the night in the looks that do (OLED, Theatre)
            if (look.rest < 1f && lit < 0.99f) {
                drawRoundRect(Color.Black.copy(alpha = (1f - look.rest) * (1f - lit)), p, Size(w, h), CornerRadius(2.6f * u * s))
            }
            if (lit > 0.01f) {
                val g = 1.6f * u
                val ringAt = Offset(p.x - g, p.y - g)
                val ringBox = Size(w + 2 * g, h + 2 * g)
                val rr = CornerRadius(2.6f * u * s + g)
                // The look's own focus: a flat thick ring, a hairline, or a tube with its light round it
                if (look.halo > 0f) {
                    drawRoundRect(look.glow.copy(alpha = (0.16f * look.halo * lit).coerceAtMost(1f)), ringAt, ringBox, rr, style = Stroke(3.6f * u))
                    drawRoundRect(look.glow.copy(alpha = (0.4f * look.halo * lit).coerceAtMost(1f)), ringAt, ringBox, rr, style = Stroke(1.8f * u))
                }
                drawRoundRect(look.glowCore.copy(alpha = lit), ringAt, ringBox, rr, style = Stroke(0.9f * u * look.rim / 2.5f))
            }
            // Its title and its channel under it
            val ty = rowY + ch + 4f * u + 1.2f * u * lit
            drawRoundRect(YtText.copy(alpha = 0.7f + 0.3f * lit), Offset(x, ty), Size(cw * 0.86f, 2.6f * u), CornerRadius(1.3f * u))
            drawRoundRect(look.muted.copy(alpha = 0.7f), Offset(x, ty + 4.6f * u), Size(cw * 0.58f, 2.1f * u), CornerRadius(1f * u))
        }
        val nextY = rowY + ch + 20f * u
        drawRoundRect(YtText.copy(alpha = 0.7f), Offset(22f * u, nextY), Size(24f * u, 2.8f * u), CornerRadius(1.4f * u))
        for (i in 0 until 4) {
            val x = 22f * u + i * (cw + gap)
            scene(MockVideos[(i + 2) % 4], i + 2, Offset(x, nextY + 6f * u), Size(cw, ch), 2.6f * u)
            if (look.rest < 1f) drawRoundRect(Color.Black.copy(alpha = 1f - look.rest), Offset(x, nextY + 6f * u), Size(cw, ch), CornerRadius(2.6f * u))
        }
    }
}

/**
 * The film app in a look: its backdrop in the look's light, the hero's name and a Play button,
 * a row of posters with the one in focus lifted and glowing in the look's colour from under it.
 */
@Composable
internal fun FilmLookSample(theme: ThemeEntity) {
    val night = Color(theme.backgroundColor.toInt())
    val surface = Color(theme.surfaceColor.toInt())
    val light = Color(theme.primaryColor.toInt())
    val text = Color(theme.textColor.toInt())
    val muted = Color(theme.textMutedColor.toInt())
    val filter = remember(theme.id) { if (theme.id == DefaultThemes.DEEP_BLUE.id) null else lookBackdropFilter(night, surface, light, com.lumera.app.ui.components.lookLight(theme.id)) }
    Box(Modifier.fillMaxSize()) {
        Image(
            painter = painterResource(R.drawable.theme_deepblue_backdrop),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            colorFilter = filter,
            modifier = Modifier.fillMaxSize().then(
                if (theme.id == DefaultThemes.NEON_NIGHT.id) Modifier.secondTube() else Modifier
            )
        )
        Canvas(Modifier.fillMaxSize()) {
            val u = size.width / 164f
            // Night along the left, under the hero's words
            drawRect(Brush.horizontalGradient(listOf(night.copy(alpha = 0.72f), night.copy(alpha = 0.2f), Color.Transparent), endX = size.width * 0.7f))
            // Each look's own light in the sky at the right, so the cards differ by more than their
            // tint (round t5: "the Films cards differ only by tint")
            filmLookMotif(theme.id, light, u)
            // The menu's capsules up top, the open one in white glass
            listOf(13f, 11f, 15f, 10f).foldIndexed(10f) { i, x, w ->
                val c = if (i == 0) Color.White.copy(alpha = 0.88f) else text.copy(alpha = 0.18f)
                drawRoundRect(c, Offset(x * u, 6f * u), Size(w * u, 4.2f * u), CornerRadius(2.1f * u))
                x + w + 3f
            }
            // The hero: its name, a line about it and Play
            drawRoundRect(text.copy(alpha = 0.95f), Offset(10f * u, 18f * u), Size(44f * u, 5f * u), CornerRadius(1.6f * u))
            drawRoundRect(muted.copy(alpha = 0.8f), Offset(10f * u, 26.5f * u), Size(58f * u, 2.2f * u), CornerRadius(1.1f * u))
            drawRoundRect(muted.copy(alpha = 0.6f), Offset(10f * u, 30.5f * u), Size(46f * u, 2.2f * u), CornerRadius(1.1f * u))
            drawRoundRect(Color.White.copy(alpha = 0.92f), Offset(10f * u, 36.5f * u), Size(20f * u, 6f * u), CornerRadius(3f * u))
            drawPath(
                Path().apply { moveTo(14f * u, 38f * u); lineTo(17.2f * u, 39.5f * u); lineTo(14f * u, 41f * u); close() },
                night
            )
            drawRoundRect(text.copy(alpha = 0.16f), Offset(33f * u, 36.5f * u), Size(15f * u, 6f * u), CornerRadius(3f * u))
            // A row of posters, the first in focus
            val pw = 17f * u
            val ph = pw * 1.5f
            val y = 53f * u
            for (i in 0 until 8) {
                val x = 10f * u + i * (pw + 4.2f * u)
                val focus = i == 0
                val s = if (focus) 1.12f else 1f
                val w = pw * s
                val h = ph * s
                val p = Offset(x - (w - pw) / 2f, y - (h - ph) / 2f - (if (focus) 1.2f * u else 0f))
                if (focus) {
                    // Its light from under it, in the look's colour
                    // (a circle pressed flat, so its light is gone before its edge: critic t13 saw the edge)
                    val c = Offset(p.x + w / 2f, p.y + h * 0.88f)
                    scale(1f, 0.62f * h / w, c) { drawCircle(Brush.radialGradient(listOf(light.copy(alpha = 0.55f), light.copy(alpha = 0.2f), light.copy(alpha = 0f)), c, w * 1.15f), w * 1.15f, c) }
                }
                val a = lerp(surface, light, 0.18f + 0.1f * (i % 3))
                val b = lerp(night, surface, 0.5f)
                drawRoundRect(Brush.verticalGradient(listOf(a, b), startY = p.y, endY = p.y + h), p, Size(w, h), CornerRadius(2.4f * u))
                // A poster's own: a light, a title along its foot
                drawCircle(lerp(light, Color.White, 0.4f).copy(alpha = 0.35f), w * 0.22f, Offset(p.x + w * (0.3f + 0.15f * (i % 3)), p.y + h * 0.34f))
                drawRoundRect(text.copy(alpha = 0.55f), Offset(p.x + w * 0.15f, p.y + h * 0.78f), Size(w * 0.7f, 1.6f * u), CornerRadius(0.8f * u))
                if (focus) {
                    drawRoundRect(Color.White.copy(alpha = 0.18f), p, Size(w, h * 0.4f), CornerRadius(2.4f * u))
                    drawRoundRect(Color.White.copy(alpha = 0.5f), p, Size(w, h), CornerRadius(2.4f * u), style = Stroke(0.7f * u))
                }
            }
        }
    }
}


/**
 * A look that follows the day: the app as it looks now, with the sun's path drawn faintly in the
 * corner; in focus the card walks through a day (dawn, day, golden hour, dusk, night), one look
 * fading into the next as the sun moves along its path.
 */
@Composable
internal fun DayLookSample(playing: Boolean, look: @Composable (phase: String) -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val now = remember { com.lumera.app.os.OsAppLooks.dayPhase(context) }
    // The beats of a day it walks through in focus (the day itself as the season has it)
    val beats = remember {
        val day = runCatching { com.lumera.app.launcher.glass.DeepBlueTide.turn().dayLook }.getOrDefault("day")
        listOf("dawn", day, "golden", "dusk", "night")
    }
    var beat by remember { androidx.compose.runtime.mutableIntStateOf(-1) }
    androidx.compose.runtime.LaunchedEffect(playing) {
        if (!playing) { beat = -1; return@LaunchedEffect }
        var k = 0
        while (true) {
            beat = k % beats.size
            kotlinx.coroutines.delay(1800)
            k++
        }
    }
    val phase = if (beat < 0) now else beats[beat]
    Box(Modifier.fillMaxSize()) {
        androidx.compose.animation.Crossfade(targetState = phase, animationSpec = tween(700), label = "dayLook") { p ->
            Box(Modifier.fillMaxSize()) { look(p) }
        }
        Canvas(Modifier.fillMaxSize()) {
            val u = size.width / 164f
            val c = Offset(size.width - 17f * u, 15f * u)
            val r = 8.5f * u
            drawArc(Color.White.copy(alpha = 0.32f), 180f, 180f, false, Offset(c.x - r, c.y - r), Size(2 * r, 2 * r), style = Stroke(0.8f * u))
            drawLine(Color.White.copy(alpha = 0.22f), Offset(c.x - r - 2f * u, c.y), Offset(c.x + r + 2f * u, c.y), 0.8f * u)
            val (deg, dot) = when (phase) {
                "dawn", "predawn" -> 192f to Color(0xFFFFB3D1)
                "golden" -> 318f to Color(0xFFFFC46B)
                "dusk" -> 346f to Color(0xFFC9A2FF)
                "day", "winter", "sakura" -> 262f to Color(0xFFFFF6D8)
                else -> -1f to Color(0xFFDCE8FF)
            }
            if (deg >= 0f) {
                val a = Math.toRadians(deg.toDouble())
                val p = Offset(c.x + r * kotlin.math.cos(a).toFloat(), c.y + r * kotlin.math.sin(a).toFloat())
                drawCircle(dot.copy(alpha = 0.35f), 3.2f * u, p)
                drawCircle(dot, 1.7f * u, p)
            } else {
                // Night: the moon, a small crescent under the sun's path
                val m = Offset(c.x, c.y + 5f * u)
                drawCircle(dot, 2.4f * u, m)
                drawCircle(Color(0xFF0B1424), 2.1f * u, Offset(m.x + 1.2f * u, m.y - 0.6f * u))
            }
        }
    }
}

/**
 * A film look's mark in the sky of its card: Midnight's stars, Ice's frost, Aurora's two bands,
 * Ember's lamplight and sparks, Sakura's petals, Ultraviolet's rain lit violet. Deep Blue and Neon
 * Night carry their own (the sea's light, the second tube).
 */
private fun DrawScope.filmLookMotif(id: String, light: Color, u: Float) {
    when (id) {
        // (round t7: four or five dots and one small flake didn't read at card size; now a night
        // sky with one bright star, and frost growing in from the corner)
        "glass_midnight" -> {
            // (round t8: still read as empty: a faint navy over the sky's corner, a crescent moon)
            drawCircle(Brush.radialGradient(listOf(Color(0xFF2A3A6A).copy(alpha = 0.45f), Color.Transparent), Offset(150f * u, 12f * u), 44f * u), 44f * u, Offset(150f * u, 12f * u))
            val moon = androidx.compose.ui.graphics.Path().apply {
                op(
                    androidx.compose.ui.graphics.Path().apply { addOval(androidx.compose.ui.geometry.Rect(Offset(158f * u, 16f * u), 7f * u)) },
                    androidx.compose.ui.graphics.Path().apply { addOval(androidx.compose.ui.geometry.Rect(Offset(161.5f * u, 13.5f * u), 6.2f * u)) },
                    androidx.compose.ui.graphics.PathOperation.Difference
                )
            }
            drawCircle(Brush.radialGradient(listOf(Color(0xFFEAF0FF).copy(alpha = 0.3f), Color.Transparent), Offset(158f * u, 16f * u), 14f * u), 14f * u, Offset(158f * u, 16f * u))
            drawPath(moon, Color(0xFFF2F5FF).copy(alpha = 0.95f))
            listOf(
                Triple(112f, 8f, 0.7f), Triple(121f, 18f, 0.45f), Triple(129f, 5f, 0.8f), Triple(136f, 14f, 0.5f),
                Triple(143f, 24f, 0.4f), Triple(149f, 7f, 0.75f), Triple(157f, 17f, 0.55f), Triple(164f, 4f, 0.6f),
                Triple(104f, 22f, 0.4f), Triple(117f, 30f, 0.35f), Triple(132f, 34f, 0.3f), Triple(160f, 30f, 0.4f),
                Triple(168f, 13f, 0.5f), Triple(108f, 13f, 0.55f), Triple(152f, 36f, 0.3f), Triple(125f, 25f, 0.45f)
            ).forEachIndexed { i, (x, y, a) -> drawCircle(Color.White.copy(alpha = a), (if (i % 4 == 0) 0.95f else 0.65f) * u, Offset(x * u, y * u)) }
            val star = Offset(140f * u, 11f * u)
            drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.5f), Color.Transparent), star, 7f * u), 7f * u, star)
            drawLine(Color.White.copy(alpha = 0.8f), Offset(star.x - 4.5f * u, star.y), Offset(star.x + 4.5f * u, star.y), 0.5f * u)
            drawLine(Color.White.copy(alpha = 0.8f), Offset(star.x, star.y - 4.5f * u), Offset(star.x, star.y + 4.5f * u), 0.5f * u)
            drawCircle(Color.White, 1.2f * u, star)
        }
        "glass_ice" -> {
            val corner = Offset(172f * u, 0f)
            drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.34f), Color.White.copy(alpha = 0.1f), Color.Transparent), corner, 46f * u), 46f * u, corner)
            listOf(Triple(150f, 12f, 8f), Triple(163f, 30f, 5.5f), Triple(132f, 7f, 4.5f)).forEach { (x, y, r) ->
                val c = Offset(x * u, y * u)
                for (k in 0 until 3) rotate(k * 60f, c) {
                    drawLine(Color.White.copy(alpha = 0.85f), Offset(c.x, c.y - r * u), Offset(c.x, c.y + r * u), 0.8f * u)
                    // (a flake's little branches near each tip)
                    for (sgn in listOf(-1f, 1f)) {
                        val t = Offset(c.x, c.y + sgn * r * 0.55f * u)
                        drawLine(Color.White.copy(alpha = 0.7f), t, Offset(t.x - r * 0.3f * u, t.y + sgn * r * 0.28f * u), 0.6f * u)
                        drawLine(Color.White.copy(alpha = 0.7f), t, Offset(t.x + r * 0.3f * u, t.y + sgn * r * 0.28f * u), 0.6f * u)
                    }
                }
            }
        }
        "glass_aurora" -> listOf(Color(0xFF5CFFB0), Color(0xFF39D4E0)).forEachIndexed { i, band ->
            val dy = i * 7f
            val path = Path().apply { moveTo(64f * u, (22f + dy) * u); cubicTo(92f * u, (8f + dy) * u, 122f * u, (30f + dy) * u, 170f * u, (10f + dy) * u) }
            // (it comes out of the dark and goes off past the card's edge: a round end read as a drawn stroke)
            fun along(k: Float) = Brush.horizontalGradient(0f to band.copy(alpha = 0f), 0.35f to band.copy(alpha = k), 1f to band.copy(alpha = k), startX = 64f * u, endX = 170f * u)
            drawPath(path, along(0.26f), style = Stroke(7f * u))
            drawPath(path, along(0.55f), style = Stroke(1.2f * u))
        }
        "glass_ember" -> {
            val c = Offset(150f * u, 44f * u)
            drawCircle(Brush.radialGradient(listOf(light.copy(alpha = 0.4f), Color.Transparent), c, 32f * u), 32f * u, c)
            listOf(Offset(128f, 38f), Offset(137f, 28f), Offset(146f, 34f), Offset(121f, 22f), Offset(154f, 24f), Offset(132f, 14f))
                .forEachIndexed { i, o -> drawCircle(Color(0xFFFFC27A).copy(alpha = 0.85f - i * 0.1f), (0.8f - i * 0.07f) * u, Offset(o.x * u, o.y * u)) }
        }
        "glass_sakura" -> listOf(
            Triple(116f, 12f, 20f), Triple(130f, 25f, -30f), Triple(145f, 9f, 50f), Triple(153f, 31f, 10f), Triple(123f, 37f, -60f), Triple(139f, 19f, 75f)
        ).forEach { (x, y, a) ->
            rotate(a, Offset(x * u, y * u)) { drawOval(Color(0xFFFFB7D5).copy(alpha = 0.85f), Offset((x - 1.7f) * u, (y - 0.9f) * u), Size(3.4f * u, 1.8f * u)) }
        }
        "glass_ultraviolet" -> for (k in 0 until 11) {
            val x = (104f + k * 6.4f) * u
            val top = (2f + (k % 3) * 5f) * u
            val bottom = (28f + (k % 2) * 10f) * u
            drawLine(
                Brush.verticalGradient(listOf(Color.Transparent, light.copy(alpha = 0.7f), Color.Transparent), startY = top, endY = bottom),
                Offset(x, top), Offset(x - 2.6f * u, bottom), 1.5f * u, cap = androidx.compose.ui.graphics.StrokeCap.Round
            )
        }
    }
}
