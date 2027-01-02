package com.lumera.app.launcher

import android.util.Log
import android.view.KeyEvent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lumera.app.launcher.glass.DeepBlueTide
import com.lumera.app.os.OsAccess
import com.lumera.app.os.OsSounds
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt

/** The walk through a day and a year that the sky's page is: where its hand can stand, and what is said there. */
internal class SkyWalk(val now: Long, private val zone: TimeZone = TimeZone.getDefault()) {
    /** [at] of today, [months] on. */
    fun time(at: Long, months: Int): Long =
        if (months == 0) at else Calendar.getInstance(zone).apply { timeInMillis = at; add(Calendar.MONTH, months) }.timeInMillis

    /** The half hour after ([way] 1) or before (-1) [at]; the hour it is now is a place of its own among them. */
    fun step(at: Long, way: Int): Long {
        val off = zone.getOffset(at)
        val on = at + off
        val to = (if (way > 0) Math.floorDiv(on, STEP) * STEP + STEP else Math.floorDiv(on - 1, STEP) * STEP) - off
        val past = if (way > 0) now in (at + 1) until to else now in (to + 1) until at
        return (if (past) now else to).coerceIn(now - DAY, now + 2 * DAY)
    }

    fun sun(t: Long): Pair<Double, Double> = Calendar.getInstance(zone).apply { timeInMillis = t }.let { DeepBlueTide.sunTimes(it.get(Calendar.DAY_OF_YEAR), zone.getOffset(t) / 3_600_000.0) }

    fun hour(t: Long): Double = Math.floorMod(t + zone.getOffset(t), DAY) / 3_600_000.0

    private fun dayOf(t: Long) = Math.floorDiv(t + zone.getOffset(t), DAY)

    /** Which day the hand is in. */
    fun day(t: Long): String = when (dayOf(t) - dayOf(now)) {
        -1L -> "Yesterday"
        0L -> if (abs(t - now) < 60_000L) "Now" else "Today"
        1L -> "Tomorrow"
        else -> SimpleDateFormat("EEEE d MMMM", Locale.ENGLISH).apply { timeZone = zone }.format(t)
    }

    /** What the sun does next, counted from where the hand is. */
    fun next(t: Long): String {
        val (rise, set) = sun(t)
        val h = hour(t)
        val up = h in rise..set
        val left = if (up) set - h else if (h < rise) rise - h else rise + 24 - h
        return (if (up) "Sunset in " else "Sunrise in ") + span((left * 60).roundToInt())
    }

    /** How the day's length stands against the day before, or against today's from another month. */
    fun against(t: Long): String {
        fun len(at: Long) = sun(at).let { ((it.second - it.first) * 60).roundToInt() }
        val far = abs(dayOf(t) - dayOf(now)) > 2
        val d = len(t) - len(if (far) now else t - DAY)
        val than = if (far) "than today" else "than the day before"
        return if (d == 0) (if (far) "As long as today" else "As long as the day before") else "${span(abs(d))} ${if (d > 0) "longer" else "shorter"} $than"
    }

    /** The moon at [t], and how long until it is full. */
    fun moon(t: Long): String {
        val lit = (DeepBlueTide.moonLit(t) * 100).roundToInt()
        var full = 0
        // (to the nearest day: the first whose neighbours are less lit)
        for (d in 0..30) { full = d; val m = DeepBlueTide.moonLit(t + d * DAY); if (m >= DeepBlueTide.moonLit(t + (d - 1) * DAY) && m >= DeepBlueTide.moonLit(t + (d + 1) * DAY)) break }
        return if (full == 0) "Full moon" else "Moon $lit% lit, full in $full ${if (full == 1) "day" else "days"}"
    }

    companion object {
        const val STEP = 30 * 60_000L
        const val DAY = 24 * 3_600_000L
        const val MONTHS = 11

        fun span(min: Int): String = when {
            min < 60 -> "$min min"
            min % 60 == 0 -> "${min / 60} h"
            else -> "${min / 60} h ${min % 60} min"
        }

        /** How high the sun stands at [hour] (0 as it rises and sets, 1 at the most there is, below 0 in the night). */
        fun high(hour: Float, rise: Float, set: Float): Float {
            val noon = (rise + set) / 2f
            val half = (set - rise) / 2f
            return cos((hour - noon) / 12f * PI.toFloat()) - cos(half / 12f * PI.toFloat())
        }
    }
}

/** What the light at [t] is called; over a wallpaper that isn't the sea only the sky's own. */
private fun lookAt(t: Long, sea: Boolean): String = DeepBlueTide.turn(t, "").let { if (it.f < 0.5) it.from else it.to }.let {
    if (sea) it else when (it) { "winter", "sakura" -> "day"; "holiday", "newyear", "aurora", "moon" -> "night"; else -> it }
}

/**
 * The sky's own page: nothing but the sea (or one's own photo), which takes the light of the hour the
 * hand is walked to, and of the month. The sun stays in the middle of the screen and the day goes by
 * under it; it climbs out of the horizon and sinks back as it does outside. Nothing is changed by it:
 * the sea goes home to now as one leaves.
 */
@Composable
internal fun SkyPage(sea: Boolean, onClose: () -> Unit) {
    val context = LocalContext.current
    val walk = remember { SkyWalk(System.currentTimeMillis()) }
    var at by remember { mutableLongStateOf(walk.now) }
    var months by remember { mutableIntStateOf(0) }
    val hand = remember { Animatable(0f) }
    val month by rememberUpdatedState(months)
    /** Where the hand is on its way. */
    fun here(): Long = walk.time(walk.now + (hand.value * 3_600_000f).toLong(), month)
    LaunchedEffect(at) { ((at - walk.now) / 3_600_000f).let { if (OsAccess.still) hand.snapTo(it) else hand.animateTo(it, spring(dampingRatio = 0.94f, stiffness = 190f)) } }
    DisposableEffect(Unit) {
        Log.i("HomeBoard", "sky, the day is walked")
        onDispose { DeepBlueTide.pass(0L); trimDayStills() }
    }
    LaunchedEffect(months) { warmDayStills(context, walk.time(walk.now, months)) }
    LaunchedEffect(Unit) {
        // (1: still now, and the sea follows the sun even where another light is held on Home)
        snapshotFlow { here() - walk.now }.collect { DeepBlueTide.pass(if (abs(it) < 60_000L) 1L else it) }
    }
    val target = walk.time(at, months)
    val look = remember(target, sea) { lookAt(target, sea) }
    val (rise0, set0) = remember(target) { walk.sun(target) }
    val rise by animateFloatAsState(rise0.toFloat(), tween(if (OsAccess.still) 0 else 620), label = "Rise")
    val set by animateFloatAsState(set0.toFloat(), tween(if (OsAccess.still) 0 else 620), label = "Set")
    // The day's lights, hour by hour, for the colour of its line
    val lights = remember(months, sea) {
        val start = walk.time(walk.now, months).let { it - (walk.hour(it) * 3_600_000.0).toLong() }
        (0..47).map { OsSky.colour(lookAt(start + it * SkyWalk.STEP + 60_000L, sea)) }
    }
    val tone by androidx.compose.animation.animateColorAsState(OsSky.colour(look), tween(260), label = "SkyTone")
    fun nextLight() {
        var t = at
        val from = look
        do t += 600_000L while (t - at < SkyWalk.DAY && lookAt(walk.time(t, months), sea) == from)
        // (well into it, not at the moment it is only half there)
        t += 1_200_000L
        at = if (t > walk.now + 2 * SkyWalk.DAY) walk.now else t
        Log.i("HomeBoard", "sky, on to ${lookAt(walk.time(at, months), sea)}")
    }
    val moved = remember { longArrayOf(0L) }
    BoardPage(if (sea) "The sea through the day" else "The sky through the day", onClose, clear = true, onKey = { e, down ->
        when (e.keyCode) {
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT -> {
                // (held, an hour of it goes by in about a seventh of a second however fast the remote repeats)
                if (down && (e.repeatCount == 0 || e.eventTime - moved[0] >= 70L)) {
                    moved[0] = e.eventTime
                    val to = walk.step(at, if (e.keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) 1 else -1)
                    if (e.repeatCount == 0) OsSounds.play(if (to == at) OsSounds.Kind.Edge else OsSounds.Kind.Move)
                    at = to
                }
                true
            }
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN -> {
                if (down && (e.repeatCount == 0 || e.eventTime - moved[0] >= 260L)) {
                    moved[0] = e.eventTime
                    val to = (months + if (e.keyCode == KeyEvent.KEYCODE_DPAD_UP) 1 else -1).coerceIn(0, SkyWalk.MONTHS)
                    if (e.repeatCount == 0) OsSounds.play(if (to == months) OsSounds.Kind.Edge else OsSounds.Kind.Move)
                    months = to
                }
                true
            }
            in GalleryOk -> { if (down && e.repeatCount == 0) { OsSounds.play(OsSounds.Kind.Select); nextLight() }; true }
            else -> false
        }
    }) {
        val type = LocalHomeLook.current
        val measure = rememberTextMeasurer()
        val hours = remember(type.font) { (0 until 24 step 3).map { measure.measure("%02d".format(Locale.ROOT, it), TextStyle(fontFamily = type.font, fontWeight = type.weight, fontSize = 13.sp, color = Color.White)) } }
        Canvas(Modifier.fillMaxSize()) {
            // (night where the words stand, and none of it over the middle of the sea)
            nightLeft(0.56f, 0.44f)
            nightRight(0.56f, 0.40f)
            drawRect(Brush.verticalGradient(0.62f to Color.Transparent, 0.80f to Color(0xFF040914).copy(alpha = 0.46f), 1f to Color(0xFF040914).copy(alpha = 0.86f)))
            dayLine(walk.hour(here()).toFloat(), rise, set, lights, tone)
            val y = size.height * HORIZON + 11.dp.toPx()
            val h = walk.hour(here()).toFloat()
            hours.forEachIndexed { i, t ->
                val x = size.width / 2 + wrap(i * 3 - h) * size.width / 24f
                // (and none under the sun as it goes down through them)
                val sun = (abs(x - size.width / 2) / 30.dp.toPx() - 0.4f + maxOf(0f, SkyWalk.high(h, rise, set) * 6f)).coerceIn(0f, 1f)
                val k = (1f - (abs(x - size.width / 2) / (size.width * 0.5f)).let { it * it * it }) * sun
                if (k > 0.02f) drawText(t, color = Color.White, topLeft = Offset(x - t.size.width / 2f, y), alpha = 0.72f * k.coerceIn(0f, 1f))
            }
        }
        // The hour, what its light is called, and what the sun does next
        Column(Modifier.align(Alignment.TopStart).padding(start = 55.dp, top = 34.dp)) {
            // (ten minutes at a time on the way, the very minute where it stops)
            val clock by remember { derivedStateOf { here().let { t -> if (hand.isRunning) t / 600_000L * 600_000L else t }.let { boardClock(it) } } }
            BoardWords(walk.day(target), 16f, alpha = 0.86f, shade = true)
            BoardWords(clock, 62f, bold = true, shade = true)
            AnimatedContent(look, transitionSpec = { fadeIn(tween(170, delayMillis = 30)) togetherWith fadeOut(tween(80)) using null }, label = "SkyLook") {
                BoardWords(OsSky.name(it), 25f, bold = true, color = lerp(OsSky.colour(it), Color.White, 0.35f), shade = true)
            }
            BoardWords(walk.next(target), 16f, Modifier.padding(top = 3.dp), alpha = 0.86f, shade = true)
        }
        Column(Modifier.align(Alignment.TopEnd).padding(end = 55.dp, top = 34.dp), horizontalAlignment = Alignment.End) {
            val long = ((set0 - rise0) * 60).roundToInt()
            BoardWords(SkyWalk.span(long), 25f, bold = true, shade = true)
            BoardWords("of daylight", 16f, alpha = 0.86f, shade = true)
            BoardWords(walk.against(target), 14.5f, Modifier.padding(top = 2.dp), alpha = 0.78f, shade = true)
            Spacer(Modifier.height(13.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                listOf("Sunrise" to rise0, "Sunset" to set0).forEach { (w, h) ->
                    Column(horizontalAlignment = Alignment.End) {
                        BoardWords(OsSky.clock(h), 20f, bold = true, shade = true)
                        BoardWords(w, 14f, alpha = 0.78f, shade = true)
                    }
                }
            }
            Spacer(Modifier.height(13.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Canvas(Modifier.size(22.dp)) { moon(center, 10.dp.toPx(), DeepBlueTide.moonLit(target).toFloat()) }
                Spacer(Modifier.width(9.dp))
                BoardWords(remember(target) { walk.moon(target) }, 14.5f, alpha = 0.84f, shade = true)
            }
        }
        Row(Modifier.align(Alignment.BottomCenter).padding(bottom = 22.dp), horizontalArrangement = Arrangement.spacedBy(26.dp)) {
            SheetHint("\u25C0 \u25B6", "Walk the day")
            SheetHint("\u25B2 \u25BC", "Month")
            SheetHint("OK", "Next light")
            SheetHint("Back", "Close")
        }
    }
}

/** Where the horizon lies, of the screen's height. */
private const val HORIZON = 0.765f

/** [h] hours away, the nearer way round the clock. */
private fun wrap(h: Float): Float = ((h + 12f) % 24f).let { if (it < 0) it + 24f else it } - 12f

/** The day from twelve hours back to twelve on, by how high the sun stands, and the sun itself in the middle. */
private fun DrawScope.dayLine(hour: Float, rise: Float, set: Float, lights: List<Color>, tone: Color) {
    val w = size.width
    val cx = w / 2
    val ground = size.height * HORIZON
    // (soft at both ends: a midsummer's noon stays under the words, a midwinter's night over the hints)
    fun y(e: Float): Float = ground - (if (e >= 0f) 96f * kotlin.math.tanh(e * 62f / 96f) else 64f * kotlin.math.tanh(e * 62f / 64f)).dp.toPx()
    val n = 96
    val line = Path()
    val sky = Path()
    val colours = ArrayList<Color>(49)
    for (i in 0..n) {
        val h = hour - 12f + 24f * i / n
        val x = w * i / n
        val at = y(SkyWalk.high(h, rise, set))
        if (i == 0) { line.moveTo(x, at); sky.moveTo(x, ground); sky.lineTo(x, minOf(at, ground)) } else { line.lineTo(x, at); sky.lineTo(x, minOf(at, ground)) }
        if (i % 2 == 0) {
            val p = ((h + 48f) % 24f) * 2f
            val a = lights[p.toInt() % 48]
            val b = lights[(p.toInt() + 1) % 48]
            val edge = 1f - abs(i / n.toFloat() * 2f - 1f).let { it * it * it * it }
            colours += lerp(a, b, p - p.toInt()).copy(alpha = edge.coerceIn(0f, 1f))
        }
    }
    sky.lineTo(w, ground); sky.close()
    drawPath(sky, Brush.horizontalGradient(colours.map { it.copy(alpha = it.alpha * 0.2f) }))
    drawLine(Brush.horizontalGradient(listOf(Color.Transparent, Color.White.copy(alpha = 0.42f), Color.White.copy(alpha = 0.42f), Color.Transparent)), Offset(0f, ground), Offset(w, ground), 1.dp.toPx())
    drawPath(line, Brush.horizontalGradient(colours), style = Stroke(2.4.dp.toPx(), cap = StrokeCap.Round))
    // The sun, on its way up out of the water or down into it
    val e = SkyWalk.high(hour, rise, set)
    val sun = Offset(cx, y(e))
    val up = (e * 9f + 0.5f).coerceIn(0f, 1f)
    val disc = lerp(tone, Color.White, 0.25f + 0.5f * up)
    val r = 11.dp.toPx()
    val halo = (34f + 30f * up).dp.toPx()
    drawCircle(Brush.radialGradient(listOf(tone.copy(alpha = 0.2f + 0.45f * up), tone.copy(alpha = 0.1f * up), Color.Transparent), sun, halo), halo, sun)
    // (its light on the water under it)
    if (up > 0.02f) drawRect(
        Brush.verticalGradient(listOf(disc.copy(alpha = 0.5f * up), Color.Transparent), ground, ground + 40.dp.toPx()),
        Offset(cx - 1.2.dp.toPx(), ground), Size(2.4.dp.toPx(), 40.dp.toPx())
    )
    drawCircle(Color(0xFF0A1534), r, sun, alpha = 1f - up)
    drawCircle(disc, r, sun, alpha = 0.16f + 0.84f * up)
    drawCircle(lerp(tone, Color.White, 0.6f), r, sun, alpha = 1f, style = Stroke(1.6.dp.toPx()))
}
