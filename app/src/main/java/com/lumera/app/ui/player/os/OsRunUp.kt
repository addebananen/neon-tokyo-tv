package com.lumera.app.ui.player.os

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lumera.app.os.OsKeyHint
import com.lumera.app.ui.theme.GlassFamily

/**
 * Neon Tokyo OS: a film left some days ago takes a run-up (whole-OS critic, round 71). Its last
 * seconds before the place it was left play small and low in the dark, with the day they were seen
 * under them, and where it was left the picture grows to the whole screen and the sound comes up:
 * one is back in the scene before the new part of it begins. OK goes straight on.
 */
data class OsRunUp(
    /** Where it was left: the picture is whole from here. */
    val upTo: Long,
    /** When that was. */
    val leftAt: Long
) {
    companion object {
        /** Away this long and the scene is forgotten; before it ten seconds back is enough. */
        const val AFTER_MS = 3L * 24 * 60 * 60_000L
        /** Some three of them pass under the neon start, which tears open over a film already playing. */
        const val LONG_MS = 18_000L
        /** A film hardly begun has nothing to remind of. */
        private const val SEEN_MS = 4 * 60_000L

        fun of(position: Long, leftAt: Long, now: Long): OsRunUp? =
            if (leftAt > 0L && position >= SEEN_MS && now - leftAt > AFTER_MS) OsRunUp(position, leftAt) else null

        /** "Last Monday", "Last time, 12 December", "Last time, in December 2025". */
        fun said(leftAt: Long, now: Long, zone: java.time.ZoneId = java.time.ZoneId.systemDefault()): String {
            // (a night's film belongs to the evening it began)
            fun day(t: Long) = java.time.Instant.ofEpochMilli(t - 5L * 60 * 60_000L).atZone(zone).toLocalDate()
            val then = day(leftAt); val today = day(now)
            val ago = java.time.temporal.ChronoUnit.DAYS.between(then, today)
            val en = java.util.Locale.ENGLISH
            return when {
                ago < 7 -> "Last " + then.format(java.time.format.DateTimeFormatter.ofPattern("EEEE", en))
                ago < 330 -> "Last time, " + then.format(java.time.format.DateTimeFormatter.ofPattern("d MMMM", en))
                else -> "Last time, in " + then.format(java.time.format.DateTimeFormatter.ofPattern("MMMM yyyy", en))
            }
        }
    }
}

/** How large the picture stands while it runs up, and how high its middle. */
private const val SMALL = 0.62f
private const val HIGH = 0.445f

/** 1 while the run-up is [on], 0 with the picture whole. */
@Composable
internal fun rememberRunUp(on: Boolean): androidx.compose.runtime.State<Float> = animateFloatAsState(
    if (on) 1f else 0f,
    tween(if (on || com.lumera.app.os.OsAccess.reduceMotion) 0 else 1_150, easing = CubicBezierEasing(0.5f, 0f, 0.08f, 1f)),
    label = "runUp"
)

internal fun runUpScale(up: Float): Float = 1f - (1f - SMALL) * up
/** How far up the picture's middle stands, as a share of the screen's height. */
internal fun runUpRise(up: Float): Float = (HIGH - 0.5f) * up

/** The dark round the small picture, its soft corners, and under it the day it was left. */
@Composable
internal fun OsRunUpFrame(up: () -> Float, on: Boolean, runUp: OsRunUp, positionMs: () -> Long, episode: String?, light: () -> Color?) {
    val at = positionMs()
    val part by animateFloatAsState(
        (1f - (runUp.upTo - at).toFloat() / OsRunUp.LONG_MS).coerceIn(0f, 1f), tween(600, easing = LinearEasing), label = "runUpPart"
    )
    val said = androidx.compose.runtime.remember(runUp) { OsRunUp.said(runUp.leftAt, System.currentTimeMillis()) }
    val words = animateFloatAsState(if (on) 1f else 0f, tween(if (on) 420 else 200), label = "runUpWords")
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth * SMALL
        val left = (maxWidth - wide) / 2
        val foot = maxHeight * (HIGH + SMALL / 2f)
        Spacer(
            Modifier.fillMaxSize().drawBehind {
                val u = up()
                if (u <= 0.001f) return@drawBehind
                val k = runUpScale(u)
                val w = size.width * k; val h = size.height * k
                val x = (size.width - w) / 2f
                val y = (size.height - h) / 2f + runUpRise(u) * size.height
                val frame = RoundRect(Rect(Offset(x, y), Size(w, h)), CornerRadius(18.dp.toPx() * u))
                val outside = Path().apply {
                    fillType = PathFillType.EvenOdd
                    addRect(Rect(Offset.Zero, size))
                    addRoundRect(frame)
                }
                drawPath(outside, Color(0xFF03060D))
                // (the picture's own light on the dark behind it)
                light()?.let { c ->
                    drawPath(outside, Brush.radialGradient(listOf(c.copy(alpha = 0.34f * u), c.copy(alpha = 0.1f * u), Color.Transparent), center = Offset(size.width / 2f, y + h / 2f), radius = size.width * 0.62f))
                }
                // (remembered, not seen: a touch darker than the film itself)
                drawRoundRect(Color(0xFF03060D), Offset(x, y), Size(w, h), CornerRadius(18.dp.toPx() * u), alpha = 0.22f * u)
                drawRoundRect(Color.White, Offset(x, y), Size(w, h), CornerRadius(18.dp.toPx() * u), alpha = 0.14f * u, style = Stroke(1.5.dp.toPx()))
                // how near it is, along the foot of the picture
                val line = 3.dp.toPx()
                val ly = y + h + 14.dp.toPx()
                val a = words.value
                drawRoundRect(Color.White, Offset(x, ly), Size(w, line), CornerRadius(line), alpha = 0.16f * a)
                drawRoundRect(Color.White, Offset(x, ly), Size(w * part, line), CornerRadius(line), alpha = 0.88f * a)
            }
        )
        Row(
            Modifier.offset(x = left, y = foot + 30.dp).width(wide).graphicsLayer { alpha = words.value },
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                said, color = Color.White.copy(alpha = 0.94f), fontFamily = GlassFamily, fontSize = 20.sp, lineHeight = 26.sp,
                fontWeight = FontWeight.SemiBold, maxLines = 1
            )
            if (!episode.isNullOrBlank()) {
                Text(
                    "  \u00B7  $episode", color = Color.White.copy(alpha = 0.62f), fontFamily = GlassFamily, fontSize = 15.sp, lineHeight = 26.sp,
                    fontWeight = FontWeight.Medium, maxLines = 1
                )
            }
            Box(Modifier.weight(1f))
            OsKeyHint("OK", "Straight on")
        }
    }
}
