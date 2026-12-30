package com.lumera.app.control

import android.graphics.Bitmap
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp
import com.lumera.app.launcher.Track

/**
 * Neon Tokyo OS: Up next as a night line of the Tokyo metro. Every song is a station down the left
 * of the list, the one playing the first; the train stands as far on towards the next as the song
 * has come, so it pulls in as the next one starts. The station in focus lights as the remote
 * passes it, and OK rides there.
 */
internal object NightLineRules {
    /** How long the ride to a picked song takes, whatever the way: the press is answered, not waited for. */
    const val RIDE_MS = 260L

    /** Where the train stands, in stations from the song that plays: never quite into the next while it plays. */
    fun place(position: Long, duration: Long): Float =
        if (duration <= 0L || position < 0L) 0f else (position.toFloat() / duration).coerceIn(0f, 1f) * LAST

    /** The middle of station [at] (a fraction is a place on the way), from the middles of those in sight; null with none. */
    fun y(at: Float, seen: List<Pair<Int, Float>>): Float? {
        if (seen.isEmpty()) return null
        val i = kotlin.math.floor(at).toInt()
        val a = middle(i, seen)
        val b = middle(i + 1, seen)
        return a + (b - a) * (at - i)
    }

    /** Station [i]'s middle, worked out from the pitch of the others where it is scrolled away. */
    private fun middle(i: Int, seen: List<Pair<Int, Float>>): Float {
        seen.firstOrNull { it.first == i }?.let { return it.second }
        val first = seen.first()
        val last = seen.last()
        val pitch = if (last.first > first.first) (last.second - first.second) / (last.first - first.first) else 0f
        return if (i < first.first) first.second - (first.first - i) * pitch else last.second + (i - last.first) * pitch
    }

    /** The train waits short of the next station: it is there when the song is. */
    private const val LAST = 0.86f
}

/** What the line needs to be drawn, read in the draw alone, so a tick of the song recomposes nothing. */
internal class NightLine(
    val colour: Color,
    val train: () -> Float,
    val focus: () -> Float,
    val lights: () -> Float,
    val moving: () -> Float
)

@Composable
internal fun rememberNightLine(model: CcModel, track: Track): NightLine {
    val pos = rememberPosition(track)
    val focus = animateFloatAsState(model.row.toFloat(), spring(dampingRatio = 0.85f, stiffness = 520f), label = "NightFocus")
    val lights = animateFloatAsState(if (track.playing) 1f else 0.35f, tween(220), label = "NightLights")
    val ride = remember { Animatable(-1f) }
    val going = model.ride
    LaunchedEffect(going) {
        if (going < 0) { ride.snapTo(-1f); return@LaunchedEffect }
        ride.snapTo(NightLineRules.place(track.positionNow(), track.duration))
        ride.animateTo(going.toFloat(), tween(NightLineRules.RIDE_MS.toInt(), easing = androidx.compose.animation.core.FastOutSlowInEasing))
    }
    val colour = remember(track.art, track.packageName, track.tag) { nightColour(track.art, track.lineColour()) }
    return remember(track, colour) {
        NightLine(
            colour,
            train = { if (ride.value >= 0f) ride.value else NightLineRules.place(pos.longValue, track.duration) },
            focus = { focus.value },
            lights = { lights.value },
            moving = { if (ride.isRunning) 1f else 0f }
        )
    }
}

/** The line's colour: YouTube's red, else the cover's own light, else the OS's cyan. */
private fun nightColour(art: Bitmap?, line: Color): Color {
    if (line != Color.White) return line
    val own = art?.let { vividOf(it) } ?: return Color(0xFF39C4FF)
    // (a line of light on a dark sheet: never darker than the sheet's own words)
    val most = maxOf(own.red, own.green, own.blue).coerceAtLeast(0.01f)
    val lifted = Color((own.red / most).coerceIn(0f, 1f), (own.green / most).coerceIn(0f, 1f), (own.blue / most).coerceIn(0f, 1f))
    return lerp(lifted, Color.White, 0.12f)
}

/** Draws [line] down the list's left side, its stations at the middles of [list]'s rows. */
internal fun Modifier.nightLine(list: LazyListState, line: NightLine?): Modifier = if (line == null) this else drawWithContent {
    drawContent()
    val info = list.layoutInfo
    val seen = info.visibleItemsInfo.map { it.index to it.offset + it.size / 2f }
    if (seen.isEmpty()) return@drawWithContent
    val x = LINE_X.dp.toPx()
    val last = info.totalItemsCount - 1
    val top = NightLineRules.y(0f, seen) ?: return@drawWithContent
    val foot = NightLineRules.y(last.toFloat(), seen) ?: return@drawWithContent
    val train = NightLineRules.y(line.train(), seen) ?: return@drawWithContent
    val wide = 3.dp.toPx()
    // The way ahead, and the way gone lit behind the train
    drawLine(line.colour.copy(alpha = 0.34f), Offset(x, top), Offset(x, foot), wide, StrokeCap.Round)
    drawLine(line.colour.copy(alpha = 0.28f), Offset(x, top), Offset(x, train), wide * 3.2f, StrokeCap.Round)
    drawLine(line.colour, Offset(x, top), Offset(x, train), wide, StrokeCap.Round)
    val at = line.focus()
    seen.forEach { (i, y) -> station(line.colour, Offset(x, y), (1f - kotlin.math.abs(i - at)).coerceIn(0f, 1f), passed = i <= line.train()) }
    train(line, Offset(x, train))
}

/** A station: a ring on the line, filled with light while the focus is on its song. */
private fun DrawScope.station(colour: Color, c: Offset, lit: Float, passed: Boolean) {
    val r = (4.2f + 1.6f * lit).dp.toPx()
    if (lit > 0.01f) {
        val g = 15.dp.toPx()
        drawCircle(Brush.radialGradient(listOf(colour.copy(alpha = 0.55f * lit), Color.Transparent), center = c, radius = g), g, c)
    }
    drawCircle(lerp(Color(0xFF13233F), Color.White, lit), r, c)
    drawCircle(if (passed) colour else lerp(colour.copy(alpha = 0.75f), colour, lit), r, c, style = Stroke(2.dp.toPx()))
}

/** The train from above: a white car with its two windows, its lamps' light on the line ahead. */
private fun DrawScope.train(line: NightLine, c: Offset) {
    val on = line.lights()
    val w = 9.dp.toPx()
    val h = 17.dp.toPx()
    val beam = (20f + 14f * line.moving()).dp.toPx()
    drawRoundRect(
        Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.5f * on), Color.Transparent), startY = c.y + h / 2f, endY = c.y + h / 2f + beam),
        Offset(c.x - w * 0.36f, c.y + h / 2f - 2f), Size(w * 0.72f, beam), CornerRadius(w * 0.36f)
    )
    val halo = 17.dp.toPx()
    drawCircle(Brush.radialGradient(listOf(line.colour.copy(alpha = 0.5f * on), Color.Transparent), center = c, radius = halo), halo, c)
    drawRoundRect(Color(0xFF0B1A33), Offset(c.x - w / 2f - 1.5.dp.toPx(), c.y - h / 2f - 1.5.dp.toPx()), Size(w + 3.dp.toPx(), h + 3.dp.toPx()), CornerRadius(w * 0.62f))
    drawRoundRect(lerp(Color(0xFFB9C4D6), Color.White, on), Offset(c.x - w / 2f, c.y - h / 2f), Size(w, h), CornerRadius(w * 0.5f))
    val pane = Size(w * 0.56f, h * 0.2f)
    val glass = lerp(Color(0xFF4A5A74), line.colour, on)
    drawRoundRect(glass, Offset(c.x - pane.width / 2f, c.y + h * 0.16f), pane, CornerRadius(1.5.dp.toPx()))
    drawRoundRect(glass, Offset(c.x - pane.width / 2f, c.y - h * 0.32f), pane, CornerRadius(1.5.dp.toPx()))
}

/** The line's own strip at the list's left, and where in it the line runs, in dp. */
internal const val NIGHT_STRIP = 26
private const val LINE_X = 17f
