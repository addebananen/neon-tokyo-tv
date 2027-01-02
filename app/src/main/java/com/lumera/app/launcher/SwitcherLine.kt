package com.lumera.app.launcher

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lumera.app.os.OsAccess
import java.util.Calendar
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToInt

/*
 * The evening's line, under the cards of the app switcher: a stretch of railway with a station for
 * every app, the one just left last, and the time it was left under its name board. The longer ago,
 * the longer the track between two of them. The train goes with the focus.
 */

/** A station: the app's [key], what its board says, its colour, and whether something plays in it. */
internal data class LineStop(val key: String, val at: Long?, val tone: Color, val playing: Boolean = false)

internal object LineRules {
    /** When an app was last open, in as few letters as a station's board has room for. */
    fun since(at: Long?, now: Long, zone: java.util.TimeZone = java.util.TimeZone.getDefault()): String {
        if (at == null || at <= 0L) return "Earlier"
        val gone = now - at
        if (gone < 2 * MIN) return "Now"
        if (gone < 60 * MIN) return "${gone / MIN} min"
        if (gone < 6 * 60 * MIN) return "${gone / (60 * MIN)} h"
        fun day(t: Long) = Math.floorDiv(t + zone.getOffset(t), 24 * 60 * MIN)
        return when (val days = day(now) - day(at)) {
            0L -> "Today"
            1L -> "Yesterday"
            in 2L..6L -> DAYS[Calendar.getInstance(zone).apply { timeInMillis = at }.get(Calendar.DAY_OF_WEEK) - 1]
            else -> if (days < 14) "Last week" else "Earlier"
        }
    }

    /**
     * Where the stations stand, from 0 to 1: the first and the last at the ends, and between them
     * track as long as the time between two apps (a day is not twenty-four times an hour: by its
     * three fifths), none shorter than [least] of an even share. One station alone stands at the start.
     */
    fun places(ats: List<Long?>, now: Long, least: Float = 0.34f): List<Float> {
        if (ats.size <= 1) return ats.map { 0f }
        // (one that nobody knows the hour of: a third further than the last that is known, not two weeks off)
        val known = ats.filterNotNull().filter { it > 0L }.maxOfOrNull { (now - it).coerceIn(0L, 7 * 24 * 60 * MIN) } ?: (60 * MIN)
        fun far(t: Long?) = (if (t == null || t <= 0L) known * 4 / 3 else (now - t).coerceIn(0L, 7 * 24 * 60 * MIN)).let { it / MIN.toFloat() }.pow(0.6f)
        val gaps = ats.zipWithNext { a, b -> (far(a) - far(b)).coerceAtLeast(0f) }
        val sum = gaps.sum()
        val even = 1f / gaps.size
        val shares = gaps.map { even * least + (1f - least) * (if (sum > 0f) it / sum else even) }
        return shares.runningFold(0f) { a, b -> a + b }.map { it.coerceAtMost(1f) }
    }

    private const val MIN = 60_000L
    private val DAYS = listOf("Sunday", "Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday")
}

@Composable
internal fun SwitcherLine(stops: List<LineStop>, focus: Int, modifier: Modifier = Modifier, now: Long = System.currentTimeMillis(), /** What the line comes to after the last of them, tonight: the hour for bed. */ last: String? = null, /** The hand stands there; and the box is set to turn off then. */ toLast: Boolean = false, lastSet: Boolean = false, /** The app's own sign, in its station. */ sign: @Composable (Int) -> Unit = {}) {
    if (stops.isEmpty()) return
    val look = LocalHomeLook.current
    val places = remember(stops.map { it.key to it.at }) { LineRules.places(stops.map { it.at }, now) }
    val still = OsAccess.still
    val lineWide = remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
    // (a station taken away lets the track close up behind it)
    val xs = stops.mapIndexed { i, s -> key(s.key) { animateFloatAsState(places[i], if (still) tween(1) else spring(dampingRatio = 0.92f, stiffness = 380f), label = "LineAt") } }
    val at = focus.coerceIn(stops.indices)
    val train = animateFloatAsState(places[at], if (still) tween(1) else spring(dampingRatio = 0.86f, stiffness = 300f), label = "LineTrain")
    val tone by androidx.compose.animation.animateColorAsState(if (toLast) LastLight else stops[at].tone, tween(if (still) 1 else 220), label = "LineTone")
    // (past the last of them, when the hand goes on to the hour for bed)
    val beyond = animateFloatAsState(if (toLast) 1f else 0f, if (still) tween(1) else spring(dampingRatio = 0.86f, stiffness = 260f), label = "LineBeyond")
    val laid by animateFloatAsState(if (lastSet) 1f else 0f, tween(if (still) 1 else 320), label = "LineLaid")
    Box(modifier.height(41.dp)) {
        Canvas(Modifier.fillMaxWidth().height(RING * 2).padding(horizontal = INSET)) {
            val y = size.height / 2
            val w = size.width
            val t = w * train.value + LAST.toPx() * beyond.value
            if (lineWide.floatValue != w) lineWide.floatValue = w
            // the track, and the sleepers only hinted at by a second, fainter rail
            drawLine(Color.White.copy(alpha = 0.34f), Offset(0f, y), Offset(w, y), 2.dp.toPx(), StrokeCap.Round)
            // (where the evening's last train goes: a track not yet run on, and its own small station)
            if (last != null) {
                val end = w + LAST.toPx()
                drawLine(
                    Brush.horizontalGradient(listOf(Color.White.copy(alpha = 0.34f), LastLight.copy(alpha = 0.7f)), startX = w, endX = end), Offset(w + 4.dp.toPx(), y), Offset(end - RING.toPx(), y), 2.dp.toPx(), StrokeCap.Round,
                    androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(0.1f, 6.dp.toPx()))
                )
                // (the dots become track once the box is set to stop there)
                if (laid > 0f) drawLine(LastLight.copy(alpha = 0.75f), Offset(w, y), Offset(w + (end - RING.toPx() - w) * laid, y), 2.dp.toPx(), StrokeCap.Round)
                drawCircle(Color(0xFF071026), RING.toPx() - 1.dp.toPx(), Offset(end, y))
                if (laid > 0f) drawCircle(LastLight.copy(alpha = 0.34f * laid), RING.toPx() - 1.dp.toPx(), Offset(end, y))
                drawCircle(LastLight, RING.toPx() - 1.dp.toPx(), Offset(end, y), style = Stroke(1.5.dp.toPx()))
            }
            // the lamp's light ahead of and behind the train
            val reach = 90.dp.toPx()
            val lamp = lerp(tone, Color.White, 0.35f)
            drawLine(
                Brush.horizontalGradient(listOf(Color.Transparent, lamp, Color.Transparent), startX = t - reach, endX = t + reach),
                Offset((t - reach).coerceAtLeast(0f), y), Offset((t + reach).coerceAtMost(w + LAST.toPx() * beyond.value), y), 2.4.dp.toPx(), StrokeCap.Round
            )
            stops.forEachIndexed { i, s ->
                val x = w * xs[i].value
                val r = RING.toPx() - 1.dp.toPx()
                // (the train in the station covers it)
                if (abs(x - t) < 16.dp.toPx()) return@forEachIndexed
                drawCircle(Color(0xFF071026), r, Offset(x, y))
                drawCircle(lerp(s.tone, Color.White, 0.45f), r, Offset(x, y), style = Stroke(1.5.dp.toPx()))
            }
            // the train: one lit carriage in the app's colour
            val long = 15.dp.toPx()
            val tall = 4.6.dp.toPx()
            drawRoundRect(tone.copy(alpha = 0.3f), Offset(t - long - 3.dp.toPx(), y - tall - 3.dp.toPx()), Size(2 * long + 6.dp.toPx(), 2 * tall + 6.dp.toPx()), CornerRadius(tall + 3.dp.toPx()))
            drawRoundRect(lerp(tone, Color.White, 0.82f), Offset(t - long, y - tall), Size(2 * long, 2 * tall), CornerRadius(tall))
            for (k in 0..3) drawRoundRect(
                lerp(tone, Color(0xFF071026), 0.45f), Offset(t - long + (5f + k * 5.6f).dp.toPx(), y - 1.7.dp.toPx()), Size(3.4.dp.toPx(), 3.4.dp.toPx()), CornerRadius(0.8.dp.toPx())
            )
        }
        // (which app each station is: its own sign in the ring, a colour alone said it to nobody, h19)
        stops.forEachIndexed { i, s ->
            key(s.key) {
                Box(
                    Modifier
                        .graphicsLayer {
                            compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.ModulateAlpha
                            alpha = ((abs((xs[i].value - train.value) * lineWide.floatValue - LAST.toPx() * beyond.value) - 12.dp.toPx()) / 8.dp.toPx()).coerceIn(0f, 1f)
                        }
                        .layout { m, c ->
                            val p = m.measure(androidx.compose.ui.unit.Constraints())
                            layout(0, 0) {
                                p.place((INSET.toPx() + (c.maxWidth - 2 * INSET.toPx()) * xs[i].value - p.width / 2f).roundToInt(), (RING.toPx() - p.height / 2f).roundToInt())
                            }
                        }
                ) { sign(i) }
            }
        }
        if (last != null) {
            NeonGlyph(Glyph.Moon, LastLight, Modifier.offsetFrom(LAST, RING).graphicsLayer { alpha = 1f - (beyond.value * 1.6f).coerceAtMost(1f) }.size(14.dp), plain = true)
            BasicText(
                last, maxLines = 1, softWrap = false, style = TextStyle(fontFamily = look.font, fontWeight = FontWeight.Medium, fontSize = 13.sp, color = if (toLast) Color.White else LastLight.copy(alpha = 0.86f)),
                modifier = Modifier.padding(top = RING * 2 + 1.dp).offsetFrom(LAST, null)
            )
        }
        stops.forEachIndexed { i, s ->
            key(s.key) {
                val mine by animateFloatAsState(if (i == at && !toLast) 1f else 0f, tween(if (still) 1 else 120), label = "LineOn")
                BasicText(
                    if (s.playing) "Playing" else LineRules.since(s.at, now),
                    maxLines = 1, softWrap = false,
                    style = TextStyle(fontFamily = look.font, fontWeight = FontWeight.Medium, fontSize = 13.sp, color = Color.White),
                    modifier = Modifier.padding(top = RING * 2 + 1.dp).fillMaxWidth()
                        // (two stations close together: the further from the train gives way)
                        .graphicsLayer {
                            val near = stops.indices.any { j -> j != i && abs(j - at) < abs(i - at) && abs(xs[j].value - xs[i].value) * size.width < 74.dp.toPx() }
                            alpha = if (near) 0f else 0.66f + 0.34f * mine
                        }
                        // (its middle under its station, and never out past the line's own ends)
                        .layout { m, c ->
                            val p = m.measure(c.copy(minWidth = 0))
                            layout(c.maxWidth, p.height) {
                                val inset = INSET.toPx()
                                val x = inset + (c.maxWidth - 2 * inset) * xs[i].value - p.width / 2f
                                p.place(x.coerceIn(0f, (c.maxWidth - p.width).toFloat().coerceAtLeast(0f)).toInt(), 0)
                            }
                        }
                )
            }
        }
    }
}

/** From the line's own edge to its first station: half a carriage, so the train stands whole there. */
private val INSET = 15.dp

/** How far past the last app the evening's last station lies. */
private val LAST = 96.dp
private val LastLight = Color(0xFFC6D8FF)

/** With its middle [by] past the line's last station, and [down] from its top (null: where it is). */
private fun Modifier.offsetFrom(by: androidx.compose.ui.unit.Dp, down: androidx.compose.ui.unit.Dp?): Modifier = layout { m, c ->
    val p = m.measure(androidx.compose.ui.unit.Constraints())
    layout(0, 0) { p.place((c.maxWidth - INSET.toPx() + by.toPx() - p.width / 2f).roundToInt(), down?.let { (it.toPx() - p.height / 2f).roundToInt() } ?: 0) }
}

/** A station's ring, from its middle out. */
private val RING = 11.dp

/** The side of the sign in it. */
internal val StationSign = 14.dp
