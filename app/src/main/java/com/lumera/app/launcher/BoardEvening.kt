package com.lumera.app.launcher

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
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.lumera.app.os.OsAccess
import com.lumera.app.os.OsSounds
import kotlinx.coroutines.delay

/*
 * What there is time for tonight: the evening as one line from now to bed, and everything one is in
 * the middle of hung over the minute it would end. Left and Right go along it, Up and Down turn the
 * hour one wants to be in bed, OK starts what is under the hand. At the moon OK has the box turn
 * itself off then.
 */

/** One thing over the line: something to watch, or the moon at bedtime ([pick] null). */
internal data class EveningStop(val pick: EveningPick?, val at: Long)

/** Everything the page shows, worked out from the evening and the hour one goes to bed. */
internal class EveningPlan(val evening: Evening, val bed: Long?, /** How far the line went a moment ago: kept while everything still stands well on it. */ held: Long? = null) {
    val stops: List<EveningStop> =
        (evening.picks.map { EveningStop(it, evening.end(it)) } + listOfNotNull(bed?.let { EveningStop(null, it) })).sortedBy { it.at }

    /** How far the line goes: a little past the last thing on it, three hours at the least. */
    val span: Long = ((stops.maxOfOrNull { it.at } ?: evening.now) - evening.now).let { far ->
        // (the bedtime turned: the moon goes along the line and the films stay where they are, h16)
        held?.takeIf { far in it / 2..it * 24 / 25 } ?: (far + maxOf(far / 14, 12 * 60_000L)).coerceAtLeast(3 * 3_600_000L)
    }

    fun share(at: Long): Float = ((at - evening.now).toFloat() / span).coerceIn(0f, 1f)

    /** The whole hours along it, each with its place; every other one when they are many. */
    val hours: List<Pair<String, Float>> by lazy {
        val zone = java.util.TimeZone.getDefault().getOffset(evening.now)
        val h = 3_600_000L
        val first = Math.floorDiv(evening.now + zone, h) * h + h - zone
        val step = if (span > 7 * h) 2 else 1
        generateSequence(first) { it + h }.takeWhile { it < evening.now + span }.toList().filterIndexed { i, _ -> i % step == 0 }.map { boardClock(it).take(2) to share(it) }
    }

    /** The line under a title: how long is left of it and what that means for the night; for a series, how many there is time for. (When it ends stands under its card.) */
    fun words(pick: EveningPick): String {
        val n = if (pick.sure) pick.minutes else (pick.minutes + 2) / 5 * 5
        val long = (if (pick.saved) "On your watchlist. " else "") + (if (pick.sure) "" else "About ") + (if (n < 60) "$n min" else if (n % 60 == 0) "${n / 60} h" else "${n / 60} h ${n % 60} min") + (if (pick.sure && pick.progress > 0.01f) " left" else "")
        val bed = bed ?: return long
        val many = if (pick.series) evening.before(pick, bed) else 0
        return if (many >= 2) "$long. Time for ${COUNT[many]} before bed, the last one done ${boardClock(evening.end(pick, many))}"
        else "$long, done ${Bedtime.words(evening.end(pick), bed)}"
    }

    /** What the episodes after the one begun are called ("E8"), each with its place; none past bedtime. */
    fun after(pick: EveningPick): List<Pair<String, Float>> {
        val first = pick.part?.substringAfterLast('E', "")?.toIntOrNull()
        val most = if (pick.series && bed != null) evening.before(pick, bed) else 1
        return (2..most).map { n -> (first?.let { "E${it + n - 1}" } ?: "") to share(evening.end(pick, n)) }
    }

    companion object {
        private val COUNT = listOf("none", "one", "two", "three", "four", "five", "six")

        /**
         * Where things [wide] stand along a line from 0 to [length] when each wants its middle over
         * [at] (in order) and there must be [gap] between them: pushed along to the right, and then
         * back from the end, so none leaves the line and none lies over another.
         */
        fun spread(at: List<Float>, wide: List<Float>, gap: Float, length: Float): List<Float> {
            val x = at.toFloatArray()
            for (i in x.indices) x[i] = maxOf(x[i], if (i == 0) wide[0] / 2 else x[i - 1] + (wide[i - 1] + wide[i]) / 2 + gap)
            for (i in x.indices.reversed()) x[i] = minOf(x[i], if (i == x.lastIndex) length - wide[i] / 2 else x[i + 1] - (wide[i + 1] + wide[i]) / 2 - gap)
            return x.toList()
        }
    }
}

private val EveningSide = 56.dp
private val EveningLineWide = 848.dp
private val LineAt = 312.dp
private val CardTop = 88.dp
private val CardWide = 164.dp
private val CardTall = 92.dp
private val MoonSize = 64.dp

@Composable
internal fun EveningPage(room: BoardRoom, onClose: () -> Unit) {
    val context = LocalContext.current
    val had = rememberEvening(room)
    val evening = remember(had) { had.withAny() }
    var bedAt by remember { mutableIntStateOf(HomeBoard.bed(context, room.profile.id) ?: Bedtime.FIRST) }
    val held = remember { longArrayOf(0L) }
    val plan = remember(evening, bedAt) { EveningPlan(evening, Bedtime.next(bedAt, evening.now), held[0].takeIf { it > 0 }).also { held[0] = it.span } }
    // (which one by what it is, not where: turning the bedtime moves the moon past the films)
    var on by remember { mutableStateOf(evening.picks.first().key) }
    val at = plan.stops.indexOfFirst { (it.pick?.key ?: BED) == on }.let { if (it >= 0) it else 0 }
    val stop = plan.stops[at]
    var off by remember { mutableStateOf(plan.bed?.let { SleepAt.isAt(it) } == true) }
    var going by remember { mutableStateOf(false) }
    val armed = remember { booleanArrayOf(false) }
    LaunchedEffect(Unit) { Log.i(TAG, "evening, ${plan.stops.joinToString { "${it.pick?.title ?: BED} ${boardClock(it.at)}" }}") }
    LaunchedEffect(going) {
        if (!going) return@LaunchedEffect
        // (the page stays till what it started covers it: Home lit up for a moment in between)
        delay(700)
        onClose()
    }
    fun turn(step: Int) {
        if (plan.bed == null) { OsSounds.play(OsSounds.Kind.Edge); return }
        val to = Bedtime.turned(bedAt, step)
        val next = Bedtime.next(to, evening.now)
        if (to == bedAt || next == null) { OsSounds.play(OsSounds.Kind.Edge); return }
        bedAt = to
        HomeBoard.setBed(context, room.profile.id, to)
        if (off) off = SleepAt.set(next)
        OsSounds.play(OsSounds.Kind.Move)
    }
    fun press() {
        val pick = stop.pick
        when {
            pick == null -> {
                val want = !off
                off = SleepAt.set(if (want) plan.bed else null) && want
                Log.i(TAG, "bed ${boardClock(stop.at)}, turns off: $off")
                OsSounds.play(if (want && !off) OsSounds.Kind.Edge else OsSounds.Kind.Select)
            }
            else -> {
                OsSounds.play(OsSounds.Kind.Select)
                Log.i(TAG, "evening starts ${pick.title}")
                going = true
                val id = room.watching?.profileId
                if (HomeBoard.demo) Unit
                else if (pick.entry != null && id != null) {
                    // (one not begun opens on its page: what it is, and who from)
                    if (pick.saved) HomeWatchingSource.open(context, id, pick.entry) else HomeWatchingSource.play(context, id, pick.entry)
                }
                else HomeApps.open(context, HomeCatalog.NeonTokyo)
            }
        }
    }
    BoardPage("What is there time for?", onClose, onKey = { e, down ->
        val code = e.keyCode
        when {
            going -> true
            code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_DPAD_RIGHT -> {
                if (down) {
                    val to = plan.stops.getOrNull(at + if (code == KeyEvent.KEYCODE_DPAD_RIGHT) 1 else -1)
                    if (to != null) { on = to.pick?.key ?: BED; OsSounds.play(OsSounds.Kind.Move) } else OsSounds.play(OsSounds.Kind.Edge)
                }
                true
            }
            code == KeyEvent.KEYCODE_DPAD_UP || code == KeyEvent.KEYCODE_DPAD_DOWN -> { if (down) turn(if (code == KeyEvent.KEYCODE_DPAD_UP) 1 else -1); true }
            code in GalleryOk -> {
                if (down && e.repeatCount == 0) armed[0] = true
                else if (!down && armed[0]) { armed[0] = false; press() }
                true
            }
            else -> false
        }
    }) { EveningView(plan, at, off, going) { pick, m -> EveningArt(pick, m) } }
}

private const val TAG = "HomeBoard"
private const val BED = "bed"

/** The page as it is drawn, from what stands on it and which of it is under the hand. */
@Composable
internal fun BoxScope.EveningView(plan: EveningPlan, at: Int, off: Boolean, going: Boolean, art: @Composable (EveningPick, Modifier) -> Unit) {
    // The line draws itself from now on, and each thing comes up as it is reached
    val drawn = remember { Animatable(if (OsAccess.still) 1f else 0f) }
    LaunchedEffect(Unit) { drawn.animateTo(1f, tween(620, delayMillis = 60, easing = FastOutSlowInEasing)) }
    fun reached(share: Float) = ((drawn.value * 1.2f - share) / 0.2f).coerceIn(0f, 1f)
    val stop = plan.stops[at]
    val to by animateFloatAsState(plan.share(stop.at), if (OsAccess.still) tween(1) else spring(dampingRatio = 0.9f, stiffness = 420f), label = "EveningTo")
    val bedAt by animateFloatAsState(plan.bed?.let { plan.share(it) } ?: 2f, if (OsAccess.still) tween(1) else spring(dampingRatio = 0.9f, stiffness = 420f), label = "EveningBed")
    val wides = plan.stops.map { if (it.pick != null) CardWide.value else MoonSize.value }
    val middles = remember(plan) { EveningPlan.spread(plan.stops.map { plan.share(it.at) * EveningLineWide.value }, wides, 14f, EveningLineWide.value) }
    // (its place and its card's, moving as one: the cords and the lights on the line had jumped to
    // where the cards were still on their way, critic h15)
    val shares = plan.stops.map { s -> key(s.pick?.key ?: BED) { animateFloatAsState(plan.share(s.at), if (OsAccess.still) tween(1) else spring(dampingRatio = 0.9f, stiffness = 420f), label = "EveningAt") } }
    val xs = plan.stops.mapIndexed { i, s -> key(s.pick?.key ?: BED) { animateFloatAsState(middles[i], if (OsAccess.still) tween(1) else spring(dampingRatio = 0.9f, stiffness = 420f), label = "EveningX") } }

    BoardWords("What is there time for?", 15f, Modifier.align(Alignment.TopCenter).padding(top = 34.dp), alpha = 0.7f)
    Canvas(Modifier.fillMaxSize()) {
        val left = EveningSide.toPx()
        val wide = EveningLineWide.toPx()
        val y = LineAt.toPx()
        horizon(left, wide, y, drawn.value, to, bedAt, plan)
        plan.stops.forEachIndexed { i, s ->
            val k = reached(plan.share(s.at))
            if (k <= 0f) return@forEachIndexed
            val mine = i == at
            val x = left + wide * shares[i].value
            val top = (CardTop + CardTall + 32.dp).toPx()
            val from = left + xs[i].value.dp.toPx()
            val late = plan.bed != null && s.at > plan.bed + 5 * 60_000L
            val ink = if (s.pick == null) MOON else if (late) BoardLate else BoardWarm
            // (its cord: down from the card, over to its own minute)
            val cord = Path().apply { moveTo(from, top); cubicTo(from, top + (y - top) * 0.45f, x, y - (y - top) * 0.45f, x, y) }
            drawPath(cord, lerp(Color.White.copy(alpha = 0.26f), ink.copy(alpha = 0.95f), if (mine) 1f else 0f), alpha = k, style = Stroke((if (mine) 2f else 1.2f).dp.toPx(), cap = StrokeCap.Round))
            val r = (if (mine) 5.5f else 3.6f).dp.toPx()
            drawCircle(Brush.radialGradient(listOf(ink.copy(alpha = (if (mine) 0.6f else 0.3f) * k), Color.Transparent), Offset(x, y), r * 4.4f), r * 4.4f, Offset(x, y))
            drawCircle(if (mine) Color.White else ink, r, Offset(x, y), alpha = k)
            // (and its light on the water under it)
            drawRect(Brush.verticalGradient(listOf(ink.copy(alpha = (if (mine) 0.34f else 0.14f) * k), Color.Transparent), startY = y + r, endY = y + 34.dp.toPx()), Offset(x - 1.4.dp.toPx(), y + r), Size(2.8.dp.toPx(), 34.dp.toPx() - r))
        }
        // The episodes after the one begun, as far as the night goes
        stop.pick?.takeIf { it.series }?.let { p ->
            val most = plan.bed?.let { plan.evening.before(p, it) } ?: 1
            for (n in 2..most) {
                val x = left + wide * plan.share(plan.evening.end(p, n))
                drawLine(BoardWarm.copy(alpha = 0.7f), Offset(left + wide * plan.share(plan.evening.end(p, n - 1)) + 8.dp.toPx(), y), Offset(x - 7.dp.toPx(), y), 2.4.dp.toPx(), StrokeCap.Round)
                drawCircle(BoardWarm, 4.4.dp.toPx(), Offset(x, y), style = Stroke(2.dp.toPx()))
            }
        }
    }
    // The hours under it, and a match one follows
    Box(Modifier.padding(start = EveningSide, top = LineAt + 13.dp).width(EveningLineWide)) {
        Along(listOf(0f) + plan.hours.map { it.second }, Modifier.fillMaxWidth()) {
            BoardWords("Now", 13f, alpha = 0.78f)
            plan.hours.forEach { BoardWords(it.first, 13f, alpha = 0.7f) }
        }
        plan.evening.match?.let { (start, who) ->
            val s = plan.share(start)
            if (s < 0.98f) Along(listOf(s), Modifier.fillMaxWidth().padding(top = 19.dp)) { BoardWords("$who ${boardClock(start)}", 13f, color = MATCH) }
        }
    }
    stop.pick?.let { p ->
        val more = plan.after(p).filter { it.first.isNotEmpty() }
        if (more.isNotEmpty()) Box(Modifier.padding(start = EveningSide, top = LineAt - 25.dp).width(EveningLineWide)) {
            Along(more.map { it.second }, Modifier.fillMaxWidth()) { more.forEach { BoardWords(it.first, 12.5f, color = BoardWarm, bold = true) } }
        }
    }
    plan.stops.forEachIndexed { i, s ->
        key(s.pick?.key ?: BED) {
            val mine = i == at
            val up by animateFloatAsState(if (mine) 1f else 0f, tween(120), label = "EveningOn")
            val grow by animateFloatAsState(if (mine) (if (going) 1.05f else 1.12f) else 1f, spring(dampingRatio = 0.72f, stiffness = 380f), label = "EveningGrow")
            val x by xs[i]
            val w = if (s.pick != null) CardWide else MoonSize
            Column(
                Modifier
                    .offset { androidx.compose.ui.unit.IntOffset((EveningSide + (x - w.value / 2).dp).roundToPx(), CardTop.roundToPx()) }
                    .width(w)
                    .graphicsLayer {
                        val k = reached(plan.share(s.at))
                        alpha = k * (if (going && !mine) 0.3f else 1f)
                        translationY = (1f - k) * 14.dp.toPx()
                        scaleX = grow
                        scaleY = grow
                        // (grown from its foot, so its cord stays with it)
                        transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 1f)
                    },
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                if (s.pick != null) EveningCard(s.pick, up, Modifier.size(w, CardTall), art) else Box(Modifier.height(CardTall), Alignment.Center) { Moon(off, up, Modifier.size(w)) }
                BoardWords(if (s.pick != null) plan.evening.endWords(s.pick).removePrefix("about ") else boardClock(s.at), 15f, Modifier.padding(top = 5.dp), alpha = 0.78f + 0.22f * up, bold = true)
            }
        }
    }
    // What is under the hand, in words
    AnimatedContent(
        stop.pick?.key ?: BED, transitionSpec = { fadeIn(tween(150, delayMillis = 30)) togetherWith fadeOut(tween(80)) using null },
        contentAlignment = Alignment.TopCenter, label = "EveningWords", modifier = Modifier.align(Alignment.TopCenter).padding(top = 374.dp)
    ) { name ->
        val pick = plan.stops.firstOrNull { it.pick?.key == name }?.pick
        Column(Modifier.widthIn(max = 720.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(verticalAlignment = Alignment.Bottom) {
                BoardWords(pick?.title ?: "Bedtime ${plan.bed?.let { boardClock(it) }.orEmpty()}", 27f, bold = true)
                pick?.part?.let { BoardWords(it, 16f, Modifier.padding(start = 11.dp, bottom = 3.5.dp), alpha = 0.74f) }
            }
            Spacer(Modifier.height(3.dp))
            BoardWords(
                if (going) (if (pick?.saved == true) "Opening" else "Starting") else if (pick != null) plan.words(pick) else if (off) "The TV turns itself off then" else "The TV stays on",
                16f, alpha = 0.84f, color = if (pick != null && plan.bed != null && plan.evening.end(pick) > plan.bed + 5 * 60_000L) lerp(BoardLate, Color.White, 0.25f) else null
            )
        }
    }
    Row(Modifier.align(Alignment.BottomCenter).padding(bottom = 32.dp), horizontalArrangement = Arrangement.spacedBy(26.dp)) {
        SheetHint("\u25C0 \u25B6", "Choose")
        if (plan.bed != null) SheetHint("\u25B2 \u25BC", "Bedtime")
        SheetHint("OK", if (stop.pick?.saved == true) "Open" else if (stop.pick != null) "Start" else if (off) "Leave it on" else "Turn off then")
        SheetHint("Back", "Close")
    }
}

private val MOON = Color(0xFFCFE0FF)
private val MATCH = Color(0xFF8FD0FF)

/** The line itself: the last of the day's light along it, the hours, the way to what is under the hand, and the night after bedtime. */
private fun DrawScope.horizon(left: Float, wide: Float, y: Float, drawn: Float, to: Float, bed: Float, plan: EveningPlan) {
    val d = density
    val end = left + wide * drawn
    // (the last of the day's light over it, highest where the evening is young, gone by bedtime)
    clipTo(0f, 0f, end, y) {
        // (let out toward the screen's edge, where no line hides that it ends at the horizon: h16)
        val all = androidx.compose.ui.geometry.Rect(0f, (y - 130f * d).coerceAtLeast(0f), end.coerceAtLeast(1f), y)
        drawContext.canvas.saveLayer(all, androidx.compose.ui.graphics.Paint())
        val far = wide * bed.coerceAtMost(1f) * 0.62f
        val c = Offset(left + far * 0.6f, y)
        withTransform({ scale(1f, 0.24f, pivot = c) }) {
            drawCircle(Brush.radialGradient(0f to BoardWarm.copy(alpha = 0.26f), 0.5f to BoardWarm.copy(alpha = 0.1f), 1f to Color.Transparent, center = c, radius = far), far, c)
        }
        drawRect(Brush.horizontalGradient(0f to Color.Transparent, 1f to Color.Black, startX = 0f, endX = left + 26f * d), all.topLeft, all.size, blendMode = androidx.compose.ui.graphics.BlendMode.DstIn)
        drawContext.canvas.restore()
    }
    val warm = Brush.horizontalGradient(0f to Color.White.copy(alpha = 0.5f), 1f to Color.White.copy(alpha = 0.22f), startX = left, endX = left + wide)
    drawLine(warm, Offset(left, y), Offset(end, y), 1.8f * d, StrokeCap.Round)
    plan.hours.forEach { (_, s) -> if (s <= drawn) drawLine(Color.White.copy(alpha = 0.4f), Offset(left + wide * s, y - 4.5f * d), Offset(left + wide * s, y + 4.5f * d), 1.4f * d, StrokeCap.Round) }
    plan.evening.match?.let { (start, _) ->
        val a = plan.share(start)
        val b = plan.share(start + 140 * 60_000L)
        if (a < drawn && b > a) drawLine(MATCH.copy(alpha = 0.75f), Offset(left + wide * a, y + 4f * d), Offset(left + wide * minOf(b, drawn), y + 4f * d), 2.4f * d, StrokeCap.Round)
    }
    // What is chosen: warm to bedtime, and past it the colour of what comes late
    val thick = 5f * d
    val x = left + wide * minOf(to, drawn)
    val night = left + wide * bed
    val lit = minOf(x, night)
    if (lit > left) drawRoundRect(Brush.horizontalGradient(listOf(Color.White, BoardWarm), startX = left, endX = lit.coerceAtLeast(left + 1f)), Offset(left, y - thick / 2), Size(lit - left, thick), CornerRadius(thick / 2))
    if (x > night) drawRoundRect(BoardLate, Offset(night, y - thick / 2), Size(x - night, thick), CornerRadius(thick / 2))
}

private inline fun DrawScope.clipTo(l: Float, t: Float, r: Float, b: Float, what: DrawScope.() -> Unit) {
    drawContext.canvas.save()
    drawContext.canvas.clipRect(l, t, r, b)
    what()
    drawContext.canvas.restore()
}

/** Something to watch, over the line: its own picture, its name at the foot, how far in it is. */
@Composable
private fun EveningCard(pick: EveningPick, up: Float, modifier: Modifier, art: @Composable (EveningPick, Modifier) -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    Box(
        modifier.clip(shape).background(Brush.verticalGradient(listOf(Color(0xE04A6AA6), Color(0xE02A4378))))
            .border((0.8f + 1.4f * up).dp, Color.White.copy(alpha = 0.24f + 0.7f * up), shape)
    ) {
        art(pick, Modifier.fillMaxSize().graphicsLayer { alpha = 0.78f + 0.22f * up })
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.42f to Color.Transparent, 1f to Color(0xD9050A1E))))
        BoardWords(pick.title, 13.5f, Modifier.align(Alignment.BottomStart).padding(start = 10.dp, end = 10.dp, bottom = 8.dp), alpha = 1f - up, bold = true, shade = true)
        if (pick.progress > 0.01f) Box(Modifier.align(Alignment.BottomStart).padding(start = 10.dp, end = 10.dp, bottom = 4.dp).fillMaxWidth().height(2.dp).background(Color.White.copy(alpha = 0.26f), CircleShape)) {
            Box(Modifier.fillMaxWidth(pick.progress.coerceIn(0f, 1f)).height(2.dp).background(Color.White.copy(alpha = 0.92f), CircleShape))
        }
    }
}

/** Bedtime: a thin moon, full of light once the box turns itself off then. */
@Composable
private fun Moon(off: Boolean, up: Float, modifier: Modifier) {
    val lit by animateFloatAsState(if (off) 1f else 0f, tween(220), label = "Moon")
    Canvas(modifier) {
        val d = density
        val c = Offset(size.width / 2, size.height / 2)
        val r = size.width / 2
        drawCircle(Brush.radialGradient(listOf(MOON.copy(alpha = 0.12f + 0.26f * lit + 0.1f * up), Color.Transparent), c, r * 1.35f), r * 1.35f, c)
        drawCircle(Brush.verticalGradient(listOf(Color(0xE0304A80), Color(0xE0182B55))), r, c)
        drawCircle(Color.White.copy(alpha = 0.24f + 0.7f * up), r - 0.5f * d, c, style = Stroke((0.8f + 1.4f * up) * d))
        val m = r * 0.52f
        val moon = Path().apply { addOval(androidx.compose.ui.geometry.Rect(c.x - m, c.y - m, c.x + m, c.y + m)) }
        val shade = Path().apply { val s = Offset(c.x + m * 0.52f, c.y - m * 0.34f); addOval(androidx.compose.ui.geometry.Rect(s.x - m * 0.88f, s.y - m * 0.88f, s.x + m * 0.88f, s.y + m * 0.88f)) }
        val thin = Path().apply { op(moon, shade, PathOperation.Difference) }
        drawPath(thin, lerp(MOON.copy(alpha = 0.75f), Color(0xFFFFE9B8), lit))
        if (lit > 0f) drawPath(thin, Color(0xFFFFE9B8).copy(alpha = 0.35f * lit), style = Stroke(4f * d))
    }
}
