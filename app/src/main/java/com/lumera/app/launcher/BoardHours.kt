package com.lumera.app.launcher

import android.content.Context
import android.util.Log
import android.view.KeyEvent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import com.lumera.app.launcher.glass.DeepBlueTide
import com.lumera.app.os.OsAccess
import com.lumera.app.os.OsSounds
import com.lumera.app.os.prefsOf
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.Random
import java.util.TimeZone

/*
 * An hour for both: the day ahead here and in another city as two skies, one over the other, with a
 * hand through both. Where the two are awake at once light stands between them: an hour to ring.
 * Left and Right turn the hour, OK has the box say when it comes.
 */

/** The day from [now] on, here and in [city], in steps of half an hour. */
internal class TwoDays(val now: Long, val city: BoardCity, val here: TimeZone = TimeZone.getDefault(), val lat: Double = 59.33, val lon: Double = 18.07) {
    // (the first step is this minute, the ones after it stand on the half hours)
    private val first = Math.floorDiv(now, STEP) * STEP + STEP

    fun at(step: Int): Long = if (step <= 0) now else first + (step - 1) * STEP

    fun share(at: Long): Float = ((at - now).toFloat() / SPAN).coerceIn(0f, 1f)

    private fun hour(at: Long, zone: TimeZone): Int = Calendar.getInstance(zone).run { timeInMillis = at; get(Calendar.HOUR_OF_DAY) }

    /** The clock is the same there: one sky over both, not the same one drawn twice. */
    val same: Boolean = here.getOffset(now) == city.timeZone.getOffset(now)

    /** Nobody is woken and nobody is on their way to bed. */
    fun good(at: Long): Boolean = hour(at, city.timeZone) in 9..20 && hour(at, here) in 8..21

    /** Where the hand stands first: now when now will do, else the next hour that does. */
    val best: Int by lazy { (0..LAST).firstOrNull { good(at(it)) } ?: 0 }

    /** From when to when it will do, as shares of the line. */
    val stretches: List<ClosedFloatingPointRange<Float>> by lazy {
        val out = ArrayList<ClosedFloatingPointRange<Float>>()
        var from = -1
        for (i in 0..LAST + 1) {
            val on = i <= LAST && good(at(i))
            if (on && from < 0) from = i
            if (!on && from >= 0) { out.add(share(at(from))..share(at(i))); from = -1 }
        }
        out
    }

    /** What the hour is good for, [who] being the one in [city] when there is a name. */
    fun words(at: Long, who: String?): String {
        val there = hour(at, city.timeZone)
        val mine = hour(at, here)
        val name = who ?: city.title
        return when {
            good(at) -> if (who != null) "A good time for both of you" else "A good time to call"
            there in 0..5 || there == 23 -> if (same) "You would both be asleep" else "$name sleeps"
            same -> if (there < 12) "Early for both of you" else "Late for both of you"
            mine in 0..5 || mine == 23 -> "You would be asleep"
            there in 6..8 -> "Early for $name"
            there in 21..22 -> "Late for $name"
            mine in 6..7 -> "Early for you"
            else -> "Late for you"
        }
    }

    /** "Tomorrow morning here, evening in Sydney". */
    fun days(at: Long): String {
        // (an afternoon ends with its sun: "afternoon in Tokyo" stood under a strip of night, round 71)
        fun part(h: Int, la: Double, lo: Double) = when (h) { in 0..5 -> "night"; in 6..11 -> "morning"; in 12..17 -> if (h >= 15 && sunHeight(at, la, lo) < -1.0) "evening" else "afternoon"; else -> "evening" }
        val mine = part(hour(at, here), lat, lon)
        val far = dayOf(at, here) - dayOf(now, here)
        val when0 = if (at - now < STEP / 2) "Now" else if (far > 0) "Tomorrow $mine" else if (mine == "evening") "This evening" else if (mine == "night") "Tonight" else "This $mine"
        if (same) return "$when0, here and in ${city.title}"
        // (which day it is there, where it is another than here)
        val there = part(hour(at, city.timeZone), city.lat, city.lon)
        val day = if (dayOf(at, city.timeZone) != dayOf(at, here)) SimpleDateFormat("EEEE ", Locale.ENGLISH).apply { timeZone = city.timeZone }.format(at) else ""
        return "$when0 here, $day$there in ${city.title}"
    }

    /** The hours written along a sky in [zone]: every third one of its own clock. */
    fun hours(zone: TimeZone): List<Pair<String, Float>> {
        val off = zone.getOffset(now)
        val h = 3_600_000L
        return generateSequence(Math.floorDiv(now + off, h) * h + h - off) { it + h }.takeWhile { it < now + SPAN }
            .filter { hour(it, zone) % 3 == 0 }.map { "%02d".format(Locale.ROOT, hour(it, zone)) to share(it) }
            // (none against the round ends)
            .filter { it.second in 0.012f..0.982f }.toList()
    }

    companion object {
        const val STEP = 30 * 60_000L
        const val SPAN = 24 * 3_600_000L
        const val LAST = 47
    }
}

/**
 * The calls somebody asked to be reminded of: one for each city's widget, kept until its hour has
 * come. The overlay service says it over whatever is on (and it stays among the notices).
 */
internal object HomeCalls {
    private const val PREFS = "neon_home_calls"
    /** One found this late (the box slept through it) is only kept among the notices. */
    const val LATE_MS = 45 * 60_000L

    /** [city] is where it rings; [every]: the same hour every week, until it is taken away. */
    data class Call(val key: String, val at: Long, val title: String, val words: String, val every: Boolean = false, val city: String = "", /** How long before the thing itself it rings (a game: ten minutes). */ val ahead: Long = 0L) {
        /** The hour of what it is about. */
        val starts: Long get() = at + ahead
    }

    private const val DAY = 24 * 3_600_000L

    /** What a game's key begins with (it is told of as the calls are). */
    const val HOCKEY = "hockey:"

    /** What it is about, drawn. */
    fun glyph(c: Call): Glyph = c.key.substringAfter('|').let { if (it.startsWith(HOCKEY)) Glyph.Hockey else Glyph.Phone }

    /** The call as it stands at [at]: its own hour, or any day's same hour when it comes every week. */
    fun stands(c: Call?, at: Long): Boolean = c != null && (c.at == at || c.every && boardClock(c.at) == boardClock(at))

    /** When it rings, as short as a tile has room for: the hour, and the day when that is not today or tonight, or it comes back every week. */
    fun short(c: Call, now: Long): String = if (!c.every && c.at - now < DAY) boardClock(c.at) else "${SimpleDateFormat("EEE", Locale.ENGLISH).format(c.at)} ${boardClock(c.at)}"

    /** As the widget says it: every week's in so many words, with the sign of a thing that comes round. */
    fun said(c: Call, now: Long): String = if (c.every) "every ${short(c, now)}" else short(c, now)

    /** What OK does to the hour the hand is on: once, every week, not at all. */
    fun turn(c: Call?, at: Long, made: () -> Call): Call? = when {
        !stands(c, at) -> made()
        !c!!.every -> c.copy(every = true)
        else -> null
    }

    /** The next week's, by the calendar: an hour stays that hour when the clocks change. */
    internal fun after(c: Call, now: Long, zone: TimeZone = TimeZone.getDefault()): Call {
        val to = Calendar.getInstance(zone).apply { timeInMillis = c.at; do add(Calendar.DAY_OF_YEAR, 7) while (timeInMillis <= now) }.timeInMillis
        val city = BoardCity.of(c.city)
        return c.copy(at = to, words = if (c.city.isEmpty()) c.words else there(city, to))
    }

    /** A weekly one [step] days on or back, at the same hour: the next such day there is. */
    internal fun day(c: Call, step: Int, now: Long, zone: TimeZone = TimeZone.getDefault()): Call {
        val to = Calendar.getInstance(zone).apply {
            timeInMillis = c.at
            add(Calendar.DAY_OF_YEAR, step)
            while (timeInMillis <= now) add(Calendar.DAY_OF_YEAR, 7)
            while (timeInMillis > now + 7 * DAY) add(Calendar.DAY_OF_YEAR, -7)
        }.timeInMillis
        return c.copy(at = to, words = if (c.city.isEmpty()) c.words else there(BoardCity.of(c.city), to))
    }

    private fun there(city: BoardCity, at: Long) = "${boardClock(at, city.timeZone)} in ${city.title}"

    private val _version = MutableStateFlow(0)
    val version: StateFlow<Int> = _version.asStateFlow()

    fun keyOf(profileId: String, widget: String) = "$profileId|$widget"

    fun of(context: Context, key: String): Call? = context.prefsOf(PREFS).getString(key, null)?.let { read(key, it) }

    fun all(context: Context): List<Call> = context.prefsOf(PREFS).all.mapNotNull { (k, v) -> (v as? String)?.let { read(k, it) } }.sortedBy { it.at }

    fun set(context: Context, call: Call) = change(context) { putString(call.key, write(call)) }

    fun drop(context: Context, key: String) = change(context) { remove(key) }

    internal fun write(c: Call): String = JSONObject().put("at", c.at).put("title", c.title).put("words", c.words).put("every", c.every).put("city", c.city).put("ahead", c.ahead).toString()

    internal fun read(key: String, text: String): Call? = runCatching { JSONObject(text).let { Call(key, it.getLong("at"), it.optString("title"), it.optString("words"), it.optBoolean("every"), it.optString("city"), it.optLong("ahead")) } }.getOrNull()

    /** The hours waited for have changed (the overlay service sets its clock by it). */
    @Volatile var onChange: (() -> Unit)? = null

    /** Those whose hour has come by [now]: each is told once, and a weekly one waits for its next week. */
    fun due(context: Context, now: Long): List<Call> = all(context).filter { it.at <= now }.onEach { if (it.every) set(context, after(it, now)) else drop(context, it.key) }

    private fun change(context: Context, how: android.content.SharedPreferences.Editor.() -> Unit) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().apply(how).apply()
        _version.value += 1
        onChange?.invoke()
    }

    /** What the box says when the hour comes. */
    fun made(profileId: String, widget: String, city: BoardCity, who: String?, at: Long): Call {
        return Call(keyOf(profileId, widget), at, if (who != null) "Time to call $who" else "Time to call ${city.title}", there(city, at), city = city.key)
    }
}

private const val TAG = "HomeBoard"

@Composable
internal fun HoursPage(item: BoardItem, room: BoardRoom, onClose: () -> Unit) {
    val context = LocalContext.current
    val minute = rememberMinute()
    val city = BoardCity.of(item.opts["city"])
    val who = item.opts["who"]?.takeIf { it.isNotBlank() }
    val plan = remember(minute, city) { TwoDays(minute, city, lat = DeepBlueTide.latitude, lon = DeepBlueTide.longitude) }
    // (the hour itself is kept, not its place in the row: the row moves on with the clock)
    var hour by remember { mutableLongStateOf(plan.at(plan.best)) }
    val at = (0..TwoDays.LAST).firstOrNull { plan.at(it) >= hour } ?: 0
    val key = HomeCalls.keyOf(room.profile.id, item.id)
    val told by HomeCalls.version.collectAsState()
    val call = remember(told, key) { HomeCalls.of(context, key) }
    // (on the hour it is set to: OK there makes it every week's, and then takes it away)
    val set = at > 0 && HomeCalls.stands(call, plan.at(at))
    val armed = remember { booleanArrayOf(false) }
    LaunchedEffect(Unit) { Log.i(TAG, "hours, ${city.title} best ${boardClock(plan.at(plan.best))}, ${plan.stretches.size} good") }
    // (the light the hand stands in is on Home's sea when one comes back to it)
    val look = CityNow.of(city, plan.at(at)).look
    val last = remember { arrayOf(look) }
    last[0] = look
    DisposableEffect(Unit) { onDispose { if (room.sea) DeepBlueTide.visit(last[0]) } }
    BoardPage(if (who != null) "When to call $who" else "When to call ${city.title}", onClose, onKey = { e, down ->
        val code = e.keyCode
        when {
            code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_DPAD_RIGHT -> {
                if (down) {
                    val to = at + if (code == KeyEvent.KEYCODE_DPAD_RIGHT) 1 else -1
                    if (to in 0..TwoDays.LAST) { hour = plan.at(to); OsSounds.play(OsSounds.Kind.Move) } else if (e.repeatCount == 0) OsSounds.play(OsSounds.Kind.Edge)
                }
                true
            }
            // (every week: which day)
            code == KeyEvent.KEYCODE_DPAD_UP || code == KeyEvent.KEYCODE_DPAD_DOWN -> {
                if (down) {
                    if (set && call?.every == true) {
                        val next = HomeCalls.day(call, if (code == KeyEvent.KEYCODE_DPAD_UP) 1 else -1, System.currentTimeMillis())
                        HomeCalls.set(context, next)
                        Log.i(TAG, "call ${city.title} every ${weekday(next.at)} ${boardClock(next.at)}")
                        OsSounds.play(OsSounds.Kind.Move)
                    } else if (e.repeatCount == 0) OsSounds.play(OsSounds.Kind.Edge)
                }
                true
            }
            code in GalleryOk -> {
                if (down && e.repeatCount == 0) armed[0] = true
                else if (!down && armed[0]) {
                    armed[0] = false
                    if (at == 0) onClose()
                    else {
                        val next = HomeCalls.turn(call, plan.at(at)) { HomeCalls.made(room.profile.id, item.id, city, who, plan.at(at)) }
                        if (next == null) HomeCalls.drop(context, key) else HomeCalls.set(context, next)
                        Log.i(TAG, "call ${city.title} ${if (next == null) "off" else if (next.every) "every week ${boardClock(next.at)}" else boardClock(next.at)}")
                    }
                    OsSounds.play(OsSounds.Kind.Select)
                }
                true
            }
            else -> false
        }
    }) { HoursView(plan, who, at, call, set) }
}

private val HoursSide = 56.dp
private val HoursWide = 848.dp
private val SkyTall = 88.dp
private val SkyAlone = 168.dp
private val SkyOne = 112.dp
private val SkyTwo = 250.dp
/** A stretch of good hours this wide has room for its words. */
private const val GoodWide = 0.15f

private fun weekday(at: Long): String = SimpleDateFormat("EEEE", Locale.ENGLISH).format(at)

/** The page as it is drawn: the two skies, the light between them, and the hand at step [at]. */
@Composable
internal fun BoxScope.HoursView(plan: TwoDays, who: String?, at: Int, call: HomeCalls.Call?, set: Boolean) {
    val moment = plan.at(at)
    // (read only where it is drawn or placed: the page was made again at every frame of its way, speed critic round 30)
    val hand = animateFloatAsState(plan.share(moment), if (OsAccess.still) tween(1) else spring(dampingRatio = 0.9f, stiffness = 520f), label = "Hand")
    val good = plan.good(moment)
    val lit = animateFloatAsState(if (good) 1f else 0f, tween(180), label = "GoodHour")
    val drawn = remember { Animatable(if (OsAccess.still) 1f else 0f) }
    LaunchedEffect(Unit) { drawn.animateTo(1f, tween(560, delayMillis = 60, easing = FastOutSlowInEasing)) }
    val mine = remember(plan) { DaySky.of(plan, plan.here, plan.lat, plan.lon, 11L) }
    val theirs = remember(plan) { DaySky.of(plan, plan.city.timeZone, plan.city.lat, plan.city.lon, 29L) }
    BoardTitle(if (who != null) "When to call $who" else "When to call ${plan.city.title}")
    // (the same clock there: one sky, as tall as the page has room for, and the light lies along its foot)
    val one = plan.same
    val tallest = if (one) SkyAlone else SkyTall
    val lowest = if (one) SkyOne + 24.dp else SkyTwo
    val highest = if (one) SkyOne + 24.dp else SkyOne
    // (the good hours' words: once on each stretch that has the room, and out of the hand's way)
    val wideOnes = remember(plan) { plan.stretches.filter { it.endInclusive - it.start >= GoodWide }.map { (it.start + it.endInclusive) / 2 } }
    val rung = call?.at?.takeIf { it > plan.now && it <= plan.now + TwoDays.SPAN }
    val said = wideOnes.map { c ->
        androidx.compose.runtime.key(c) {
            val off = kotlin.math.abs(plan.share(moment) - c) > 0.062f && (rung == null || kotlin.math.abs(plan.share(rung) - c) > 0.062f)
            animateFloatAsState(if (off) 1f else 0f, tween(140), label = "GoodWords")
        }
    }
    // (on their own, so the hand on its way draws nothing of them again)
    Canvas(Modifier.fillMaxSize().graphicsLayer { }) {
        mine.draw(this, HoursSide.toPx(), highest.toPx(), HoursWide.toPx(), tallest.toPx(), drawn.value)
        if (!one) theirs.draw(this, HoursSide.toPx(), SkyTwo.toPx(), HoursWide.toPx(), SkyTall.toPx(), drawn.value)
        // Where both are up: one clean bracket in the gap, reaching for both skies (it was light between
        // them, and read as smears along their edges, round 68)
        val left = HoursSide.toPx()
        val wide = HoursWide.toPx()
        val under = (highest + tallest).toPx()
        val mid = if (one) under + 15.dp.toPx() else (under + SkyTwo.toPx()) / 2
        val reach = 7.dp.toPx()
        val bend = 7.dp.toPx()
        plan.stretches.forEach { s ->
            val a = left + wide * s.start
            val b = left + wide * minOf(s.endInclusive, drawn.value)
            if (b - a < bend * 2) return@forEach
            // (one that goes on past the line's own end has no foot there)
            val feet = listOf(a to (s.start > 0.001f), b to (s.endInclusive < 0.999f && drawn.value >= s.endInclusive))
            val line = Path()
            fun arm(x: Float, out: Float, to: Float) {
                line.moveTo(x, to)
                line.lineTo(x, mid + if (to < mid) -bend else bend)
                line.quadraticTo(x, mid, x + out * bend, mid)
            }
            feet.forEachIndexed { n, (x, foot) ->
                val out = if (n == 0) 1f else -1f
                if (foot) { arm(x, out, under + reach); if (!one) arm(x, out, SkyTwo.toPx() - reach) }
            }
            val from = a + if (feet[0].second) bend else 0f
            val to = b - if (feet[1].second) bend else 0f
            val words = (a + left + wide * s.endInclusive) / 2
            val half = 50.dp.toPx()
            if (s.endInclusive - s.start >= GoodWide) {
                line.moveTo(from, mid); line.lineTo(minOf(words - half, to), mid)
                if (to > words + half) { line.moveTo(words + half, mid); line.lineTo(to, mid) }
                // (and whole while its words step aside for the hand)
                val a0 = maxOf(words - half, from)
                val b0 = minOf(words + half, to)
                val quiet = 1f - (said.getOrNull(wideOnes.indexOf((s.start + s.endInclusive) / 2))?.value ?: 1f)
                if (quiet > 0.01f && b0 > a0) drawLine(BoardWarm, Offset(a0, mid), Offset(b0, mid), 2.dp.toPx(), StrokeCap.Round, alpha = quiet)
            } else { line.moveTo(from, mid); line.lineTo(to, mid) }
            drawPath(line, BoardWarm, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round))
        }
    }
    wideOnes.forEachIndexed { n, c ->
        Box(Modifier.padding(start = HoursSide, top = if (one) highest + tallest + 5.dp else highest + tallest + 15.dp).width(HoursWide).graphicsLayer { alpha = said[n].value * drawn.value }) {
            Along({ c }, Modifier.fillMaxWidth()) { BoardWords("Good to call", 13.5f, color = BoardWarm, bold = true) }
        }
    }
    Canvas(Modifier.fillMaxSize()) {
        val left = HoursSide.toPx()
        val wide = HoursWide.toPx()
        val tall = tallest.toPx()
        val head = highest.toPx()
        val two = lowest.toPx()
        // The hand, through both days
        val lit = lit.value
        val x = left + wide * hand.value
        val ink = lerp(Color.White, BoardWarm, lit)
        val top = head - 5.dp.toPx()
        val foot = two + tall + 5.dp.toPx()
        drawRect(Brush.horizontalGradient(listOf(Color.Transparent, ink.copy(alpha = 0.26f + 0.2f * lit), Color.Transparent), startX = x - 16.dp.toPx(), endX = x + 16.dp.toPx()), Offset(x - 16.dp.toPx(), top), Size(32.dp.toPx(), foot - top))
        drawLine(Color.White, Offset(x, top), Offset(x, foot), 2.6.dp.toPx(), StrokeCap.Round)
        // (the hour the box will say it at)
        val rings = call?.at?.takeIf { it > plan.now && it <= plan.now + TwoDays.SPAN }
        if (rings != null) {
            val c = Offset(left + wide * plan.share(rings), if (one) head + tall + 15.dp.toPx() else (head + tall + two) / 2)
            drawCircle(Brush.radialGradient(listOf(BoardWarm.copy(alpha = 0.8f), Color.Transparent), c, 15.dp.toPx()), 15.dp.toPx(), c)
            drawCircle(Color.White, 5.dp.toPx(), c)
            drawCircle(BoardWarm, 3.dp.toPx(), c)
        }
    }
    @Composable
    fun sky(top: androidx.compose.ui.unit.Dp, name: String, zone: TimeZone) = Box(Modifier.padding(start = HoursSide, top = top).width(HoursWide)) {
        // (the name steps over to the other end while the hand stands where it is written: it was struck through, h17)
        val aside by animateFloatAsState(if (plan.share(moment) < 0.22f) 1f else 0f, tween(160), label = "HourName")
        BoardWords(name, 15f, Modifier.padding(start = 14.dp, top = 8.dp).graphicsLayer { alpha = 1f - aside }, bold = true, shade = true)
        BoardWords(name, 15f, Modifier.align(Alignment.TopEnd).padding(end = 14.dp, top = 8.dp).graphicsLayer { alpha = aside }.clearAndSetSemantics { }, bold = true, shade = true)
        val hours = remember(plan, zone) { plan.hours(zone) }
        Along(hours.map { it.second }, Modifier.fillMaxWidth().padding(top = tallest - 23.dp)) { 
            // (none under the hand: it struck the hour through, h16)
            hours.forEach { BoardWords(if (kotlin.math.abs(it.second - plan.share(moment)) < 0.016f) " " else it.first, 13f, alpha = 0.9f, shade = true) }
        }
    }
    sky(highest, if (one) "Here and in ${plan.city.title}" else "Here", plan.here)
    if (!one) sky(SkyTwo, if (who != null) "$who \u00B7 ${plan.city.title}" else plan.city.title, plan.city.timeZone)
    // What the clocks say where the hand stands
    fun clock(zone: TimeZone) = boardClock(moment, zone)
    Box(Modifier.padding(start = HoursSide, top = highest - 35.dp).width(HoursWide)) {
        Along({ hand.value }, Modifier.fillMaxWidth()) { BoardWords(clock(plan.here), 22f, bold = true) }
    }
    if (!one) Box(Modifier.padding(start = HoursSide, top = SkyTwo + SkyTall + 7.dp).width(HoursWide)) {
        Along({ hand.value }, Modifier.fillMaxWidth()) { BoardWords(clock(plan.city.timeZone), 22f, bold = true) }
    }
    Column(Modifier.align(Alignment.TopCenter).padding(top = 390.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        AnimatedContent(
            remember(plan, moment, who) { plan.words(moment, who) }, transitionSpec = { fadeIn(tween(140, delayMillis = 30)) togetherWith fadeOut(tween(70)) using null }, contentAlignment = Alignment.Center, label = "HourWords"
        ) { BoardWords(it, 27f, bold = true) }
        // (the two answers a press gives, each in its own words)
        val weekly = set && call?.every == true
        BoardWords(if (weekly) "The TV tells you every ${weekday(call!!.at)} at ${clock(plan.here)}" else if (set) "The TV tells you when it is ${clock(plan.here)}" else remember(plan, moment) { plan.days(moment) }, 16f, Modifier.padding(top = 3.dp), alpha = 0.84f, color = if (set) BoardWarm else null)
    }
    Row(Modifier.align(Alignment.BottomCenter).padding(bottom = 32.dp), horizontalArrangement = Arrangement.spacedBy(26.dp)) {
        SheetHint("\u25C0 \u25B6", "Hour")
        if (set && call?.every == true) SheetHint("\u25B2 \u25BC", "Day")
        if (at > 0) SheetHint("OK", if (!set) "Remind me" else if (call?.every == true) "Don\u2019t remind me" else "Every ${weekday(call!!.at)}")
        SheetHint("Back", "Close")
    }
}

/** One day's sky from end to end: its light hour by hour, its stars, and its sun where it stands highest. */
private class DaySky(val top: List<Color>, val low: List<Color>, val dark: List<Float>, val noon: Float?, val stars: List<Triple<Float, Float, Float>>) {
    fun draw(s: DrawScope, left: Float, y: Float, wide: Float, tall: Float, drawn: Float) = with(s) {
        val r = CornerRadius(18.dp.toPx())
        val whole = Path().apply { addRoundRect(RoundRect(Rect(left, y, left + wide * drawn.coerceAtLeast(0.001f), y + tall), r)) }
        clipPath(whole) {
            drawRect(Brush.horizontalGradient(top, left, left + wide), Offset(left, y), Size(wide, tall))
            // (the horizon's own colour comes up from the foot, hour by hour with the rest)
            val all = Rect(left, y, left + wide, y + tall)
            drawContext.canvas.saveLayer(all, Paint())
            drawRect(Brush.horizontalGradient(low, left, left + wide), all.topLeft, all.size)
            drawRect(Brush.verticalGradient(0.3f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.9f), startY = y, endY = y + tall), all.topLeft, all.size, blendMode = BlendMode.DstIn)
            drawContext.canvas.restore()
            stars.forEach { (sx, sy, a) ->
                val d = dark[(sx * (dark.size - 1)).toInt()]
                if (d > 0.35f) drawCircle(Color.White.copy(alpha = a * (d - 0.35f) * 1.4f), 0.9.dp.toPx(), Offset(left + wide * sx, y + tall * sy))
            }
            noon?.let { n ->
                val c = Offset(left + wide * n, y + tall * 0.36f)
                drawCircle(Brush.radialGradient(listOf(Color(0xFFFFF1D0).copy(alpha = 0.75f), Color.Transparent), c, tall * 0.62f), tall * 0.62f, c)
                drawCircle(Color(0xFFFFF8E8), 8.dp.toPx(), c)
            }
            // (the hours at the foot are read on it)
            drawRect(Brush.verticalGradient(0.5f to Color.Transparent, 1f to Color(0x8C050A1E), startY = y, endY = y + tall), Offset(left, y), Size(wide, tall))
        }
        drawPath(whole, Color.White.copy(alpha = 0.24f), style = Stroke(1.dp.toPx()))
    }

    companion object {
        private const val N = 96

        fun of(plan: TwoDays, zone: TimeZone, lat: Double, lon: Double, seed: Long): DaySky {
            val at = (0..N).map { plan.now + TwoDays.SPAN * it / N }
            val suns = at.map { sunHeight(it, lat, lon) }
            val skies = suns.mapIndexed { i, s -> skyColours(s, if (i < N) suns[i + 1] >= s else s >= suns[i - 1]) }
            val high = suns.indices.maxByOrNull { suns[it] }!!
            val r = Random(seed)
            return DaySky(
                skies.map { lerp(it[0], it[1], 0.35f) }, skies.map { it[2] },
                suns.map { (1f - ((it + 7) / 12).toFloat()).coerceIn(0f, 1f) },
                (high.toFloat() / N).takeIf { suns[high] > 0 && it in 0.02f..0.98f },
                List(96) { Triple(r.nextFloat(), 0.08f + r.nextFloat() * 0.6f, 0.35f + r.nextFloat() * 0.65f) }
                    // (none in the name at its start)
                    .filter { (x, y, _) -> x > 0.24f || y > 0.4f }
            )
        }
    }
}
