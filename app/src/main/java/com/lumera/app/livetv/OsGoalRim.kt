package com.lumera.app.livetv

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp
import com.lumera.app.launcher.HomeHockey
import com.lumera.app.launcher.HockeyTeam
import com.lumera.app.launcher.teamColour
import com.lumera.app.os.OsAccess

/**
 * Neon Tokyo OS: a goal runs once round the screen's edge as a neon line in the scoring side's own
 * colour, as the goal light turns over an arena, and lets the whole rim glow a moment before it
 * goes (whole-OS critic round 62). It never comes over the picture's middle, and never with the
 * scores hidden: [by] is only set for a goal the banner may tell.
 */
@Composable
internal fun OsGoalRim(by: String?, modifier: Modifier = Modifier) {
    val run = remember { Animatable(0f) }
    val glow = remember { Animatable(0f) }
    // (kept while it fades: the name is gone before the rim)
    var colour by remember { mutableStateOf<Color?>(null) }
    LaunchedEffect(by) {
        if (by == null) { colour = null; return@LaunchedEffect }
        colour = goalColour(by)
        run.snapTo(if (OsAccess.reduceMotion) 1f else 0f)
        glow.snapTo(1f)
        // (once the match's deck has gone down: two things moving at once, the light lost its start,
        // whole-OS critic round 63)
        if (!OsAccess.reduceMotion) kotlinx.coroutines.delay(260)
        // (the light sets off fast and comes round to where it began)
        if (!OsAccess.reduceMotion) run.animateTo(1f, tween(RUN_MS, easing = LinearEasing))
        glow.animateTo(0f, tween(FADE_MS, delayMillis = 260))
        colour = null
    }
    val c = colour ?: return
    val hot = lerp(c, Color.White, 0.62f)
    Box(
        modifier.fillMaxSize().drawWithCache {
            val inset = 3.dp.toPx()
            val r = CornerRadius(18.dp.toPx())
            // (from the foot's left, where the match's line and its score stand, and up)
            val rim = Path().apply {
                val b = RoundRect(inset, inset, size.width - inset, size.height - inset, r)
                moveTo(b.left + r.x, b.bottom)
                arcTo(androidx.compose.ui.geometry.Rect(b.left, b.bottom - 2 * r.y, b.left + 2 * r.x, b.bottom), 90f, 90f, false)
                lineTo(b.left, b.top + r.y)
                arcTo(androidx.compose.ui.geometry.Rect(b.left, b.top, b.left + 2 * r.x, b.top + 2 * r.y), 180f, 90f, false)
                lineTo(b.right - r.x, b.top)
                arcTo(androidx.compose.ui.geometry.Rect(b.right - 2 * r.x, b.top, b.right, b.top + 2 * r.y), 270f, 90f, false)
                lineTo(b.right, b.bottom - r.y)
                arcTo(androidx.compose.ui.geometry.Rect(b.right - 2 * r.x, b.bottom - 2 * r.y, b.right, b.bottom), 0f, 90f, false)
                close()
            }
            val measure = PathMeasure().apply { setPath(rim, false) }
            val long = measure.length
            val been = Path()
            val part = Path()
            // (how much of the light has gathered so far behind its head: brightest there)
            fun near(at: Offset, reach: Float, c: Color, most: Float) = Brush.radialGradient(
                *FALL.map { (s, k) -> s to c.copy(alpha = most * k) }.toTypedArray(), center = at, radius = reach
            )
            // (one soft fall-off ring by ring, round at its head, as the focus's own light: two wide
            // steps read as a red bar with a cut end, critic film round 67)
            val rings = List(RINGS) { Stroke((5 + 27 * (RINGS - it) / RINGS.toFloat()).dp.toPx(), cap = StrokeCap.Round) }
            val core = Stroke(3.6.dp.toPx(), cap = StrokeCap.Round)
            // (a dark bed under the light: on a warm, bright picture the tube alone was a thin line)
            val bed = Stroke(15.dp.toPx(), cap = StrokeCap.Round)
            onDrawBehind {
                val p = run.value
                val lit = glow.value
                if (lit <= 0f) return@onDrawBehind
                // where the light has been the tube stays on, dim; all of it once it is round
                val head = long * p
                been.rewind()
                if (p >= 1f) been.addPath(rim) else measure.getSegment(0f, head, been, true)
                val whole = if (p >= 1f) 1f else 0.42f
                drawPath(been, Color.Black, alpha = 0.34f * lit, style = bed)
                for (ring in rings) drawPath(been, c, alpha = 0.085f * whole * lit, style = ring)
                drawPath(been, hot, alpha = 0.9f * whole * lit, style = core)
                if (p >= 1f) return@onDrawBehind
                // the light itself, brightest at its head
                // (one length with the fall-off in its colour: seven laid over each other, six rings
                // each, were forty-nine wide strokes in every 4K frame; the speed critic, round 27)
                val reach = long * 0.2f
                val at = measure.getPosition(head)
                if (!at.isSpecified) return@onDrawBehind
                part.rewind()
                measure.getSegment((head - reach).coerceAtLeast(0f), head, part, true)
                val soft = near(at, reach, c, 0.145f)
                for (ring in rings) drawPath(part, soft, style = ring)
                drawPath(part, near(at, reach, lerp(hot, Color.White, 0.6f), 0.92f), style = core)
            }
        }
    )
}

private const val RUN_MS = 900
private const val FADE_MS = 620
/** From the head back: what is left of the light there. */
private val FALL = listOf(0f to 1f, 0.25f to 0.88f, 0.5f to 0.72f, 0.75f to 0.5f, 0.92f to 0.28f, 1f to 0f)
private const val RINGS = 6

/**
 * Whether a goal by [by] in the match [title] turns the light: one's own side's, where one follows a
 * side of the two; anyone's, where one follows neither. The other side's is said by the chip alone.
 */
internal fun goalLights(title: String, by: String, mine: (String) -> Boolean = OsTeams::follows): Boolean {
    val own = OsTeams.teamsOf(title).filter(mine)
    return own.isEmpty() || own.any { it.equals(by, ignoreCase = true) }
}

/**
 * The scoring side's own colour, lit up enough to read as a neon tube over a bright rink (a club's
 * navy would be a dark line there); the film app's cyan for a side with none known.
 */
internal fun goalColour(side: String): Color {
    val code = HomeHockey.teams.firstOrNull { (code, long) ->
        OsLiveScore.named(HockeyTeam(code, long.substringBefore(' '), long, null), side)
    }?.first ?: return com.lumera.app.ui.components.NeonPalette.Cyan
    val c = teamColour(code)
    val most = maxOf(c.red, c.green, c.blue).coerceAtLeast(0.01f)
    return lerp(Color(c.red / most, c.green / most, c.blue / most), Color.White, 0.08f)
}
