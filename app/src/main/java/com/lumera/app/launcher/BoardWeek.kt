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
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.unit.dp
import com.lumera.app.os.OsAccess
import com.lumera.app.os.OsSounds
import java.text.SimpleDateFormat
import java.util.Locale

/*
 * The week as seven houses at night: a window is lit for every half hour somebody spent here, in
 * the light of what was on. A long Friday stands tall, a day away is a dark little house.
 */

private val WeekSky = Brush.verticalGradient(listOf(Color(0xFF080D26), Color(0xFF17224F), Color(0xFF3A3A78)))

/** The air between two houses, in shares of the street's width; the days' names keep it too. */
private const val WEEK_GAP = 0.022f

/** How many storeys the tallest of [days] has; a house is three windows wide. */
private fun storeys(day: WeekDay): Int = maxOf(1, (day.windows.size + 2) / 3) + 1

/** How tall one storey is where [days] stand [wide] by [tall] together. */
private fun storeyTall(days: List<WeekDay>, wide: Float, tall: Float): Float {
    val w = (wide - wide * WEEK_GAP * (days.size - 1)) / days.size
    return minOf(tall / (days.maxOf { storeys(it) }.coerceAtLeast(5) + 0.35f), w * 0.58f)
}

/**
 * [days] as houses on the ground of [area]: [lit] of every window is on (they come on one after
 * another), the house [at] stands in the light and the others step back from it (-1: all alike).
 */
internal fun DrawScope.houses(days: List<WeekDay>, area: Rect, lit: Float, at: Float = -1f, /** One house of them alone, or all but it ([without]). */ only: Int = -1, without: Int = -1, /** The windows of this alone shine ([alone] of the way). */ kind: WeekKind? = null, alone: Float = 0f) {
    if (days.isEmpty()) return
    val gap = area.width * WEEK_GAP
    val w = (area.width - gap * (days.size - 1)) / days.size
    val storey = storeyTall(days, area.width, area.height)
    days.forEachIndexed { d, day ->
        if (only >= 0 && d != only || d == without) return@forEachIndexed
        val near = if (at < 0f) 1f else (1f - kotlin.math.abs(d - at)).coerceIn(0f, 1f)
        val back = if (at < 0f) 1f else 0.5f + 0.5f * near
        val n = storeys(day)
        val tall = storey * (n + 0.35f) + (if (at < 0f) 0f else storey * 0.12f * near)
        val x = area.left + d * (w + gap)
        val y = area.bottom - tall
        // the house: night on its walls, a breath of sky along the roof
        drawRoundRect(
            Brush.verticalGradient(listOf(lerp(Color(0xFF1C2858), Color(0xFF2A3C80), near * (if (at < 0f) 0.4f else 1f)), Color(0xFF0D1434)), y, area.bottom),
            Offset(x, y), Size(w, tall + 2f), CornerRadius(w * 0.05f)
        )
        drawRect(Color.White.copy(alpha = 0.10f + 0.16f * (if (at < 0f) 0f else near)), Offset(x + w * 0.04f, y), Size(w * 0.92f, 1.dp.toPx()))
        // today's has its mast, with the red lamp every roof in Tokyo has
        if (d == days.lastIndex) {
            val mast = storey * 0.72f
            drawLine(Color(0xFF51609A), Offset(x + w * 0.5f, y), Offset(x + w * 0.5f, y - mast), 1.2.dp.toPx())
            drawCircle(Color(0xFFFF5A4A).copy(alpha = 0.28f), 4.2.dp.toPx(), Offset(x + w * 0.5f, y - mast))
            drawCircle(Color(0xFFFF6E5C), 1.6.dp.toPx(), Offset(x + w * 0.5f, y - mast))
        }
        val cols = 3
        val side = w * 0.13f
        val between = w * 0.10f
        val pw = (w - side * 2 - between * (cols - 1)) / cols
        val ph = storey * 0.56f
        val windows = day.windows
        for (row in 0 until n) for (col in 0 until cols) {
            val i = row * cols + col
            val what = windows.getOrNull(i)
            val o = Offset(x + side + col * (pw + between), area.bottom - (row + 1) * storey + storey * 0.18f)
            val on = if (what == null) 0f else ((lit * (windows.size + 3) - i) / 3f).coerceIn(0f, 1f) * (if (kind == null || what == kind) 1f else 1f - 0.72f * alone)
            drawRoundRect(Color(0xFF05091E).copy(alpha = 0.55f), o, Size(pw, ph), CornerRadius(pw * 0.1f))
            if (what != null && on > 0f) {
                drawRoundRect(what.light.copy(alpha = 0.2f * on * back), Offset(o.x - pw * 0.22f, o.y - ph * 0.22f), Size(pw * 1.44f, ph * 1.44f), CornerRadius(pw * 0.35f))
                drawRoundRect(Brush.verticalGradient(listOf(lerp(what.light, Color.White, 0.3f), what.light), o.y, o.y + ph), o, Size(pw, ph), CornerRadius(pw * 0.1f), alpha = on * back)
            }
        }
    }
    if (only < 0) drawLine(Color.White.copy(alpha = 0.16f), Offset(area.left, area.bottom), Offset(area.right, area.bottom), 1.dp.toPx())
}

/** What has a search of its own to go to: the films' and YouTube's. */
private val LookedUp = setOf(WeekKind.Films, WeekKind.Clips, WeekKind.Music)

/** "M", "T", "W" ... for [day]. */
private fun letter(day: Long): String = SimpleDateFormat("EEE", Locale.ENGLISH).apply { timeZone = Countdown.UTC }.format(day * 86_400_000L).take(1)

/** What the week comes to in a few words: "mostly films", or that it has just begun. */
internal fun weekWords(days: List<WeekDay>): String {
    val parts = days.flatMap { it.bits }.groupBy { it.kind }.mapValues { (_, b) -> b.sumOf { it.seconds } }
    val all = parts.values.sum()
    val top = parts.maxByOrNull { it.value } ?: return "Nothing yet"
    val name = when (top.key) { WeekKind.Films -> "films"; WeekKind.Clips -> "YouTube"; WeekKind.Music -> "music"; WeekKind.Games -> "games"; WeekKind.Bass -> "the bass" }
    return if (top.value * 2 > all) "Mostly $name" else "Most of all $name"
}

/** What lies on the widget's glass: the night, the houses, and the light going on as it is seen. */
@Composable
internal fun BoxScope.WeekView(days: List<WeekDay>, size: BoardSize) {
    val lit = remember { Animatable(if (OsAccess.still) 1f else 0f) }
    LaunchedEffect(Unit) { lit.animateTo(1f, tween(1100)) }
    Canvas(Modifier.fillMaxSize()) {
        drawRect(WeekSky)
        val side = 14.dp.toPx()
        val foot = this.size.height
        val area = when (size) {
            BoardSize.Small -> Rect(side, 30.dp.toPx(), this.size.width - side, foot)
            BoardSize.Wide -> Rect(this.size.width * 0.38f, 10.dp.toPx(), this.size.width - side, foot - 19.dp.toPx())
            BoardSize.Large -> Rect(side * 1.3f, 64.dp.toPx(), this.size.width - side * 1.3f, foot - 28.dp.toPx())
        }
        houses(days, area, lit.value)
    }
}

@Composable
internal fun BoxScope.WeekFace(days: List<WeekDay>, size: BoardSize) {
    val all = days.sumOf { it.seconds }
    val total = if (all < 1800) "\u2013" else "${Math.round(all / 3600f).coerceAtLeast(1)} h"
    @Composable
    fun letters(start: Float, end: Float, modifier: Modifier) = Row(modifier.padding(start = start.dp, end = end.dp), horizontalArrangement = Arrangement.spacedBy(((boardDims(size).first.value - start - end) * WEEK_GAP).dp)) {
            days.forEachIndexed { i, d -> Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { BoardWords(letter(d.day), 11f, alpha = if (i == days.lastIndex) 1f else 0.66f, bold = i == days.lastIndex) } }
    }
    val (w, _) = boardDims(size)
    // (a box that has just moved in: dark houses, and what they wait for)
    val words = if (all < 1800) "Lights up as you use it" else weekWords(days)
    when (size) {
        BoardSize.Small -> Row(Modifier.padding(start = 14.dp, top = 5.dp), verticalAlignment = Alignment.Bottom) {
            BoardWords(total, 21f, bold = true)
            BoardWords("this week", 12.5f, Modifier.padding(start = 6.dp, bottom = 3.dp), alpha = 0.82f)
        }
        BoardSize.Wide -> {
            Column(Modifier.padding(start = 16.dp, top = 9.dp).width(138.dp)) {
                BoardWords("This week", 13f, alpha = 0.8f)
                BoardWords(total, 27f, bold = true)
                BoardWords(words, 12.5f, alpha = 0.8f, lines = 2)
            }
            letters(w.value * 0.38f, 14f, Modifier.align(Alignment.BottomStart).padding(bottom = 3.dp))
        }
        BoardSize.Large -> {
            Row(Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp), verticalAlignment = Alignment.Bottom) {
                BoardWords(total, 32f, bold = true)
                BoardWords("this week", 15f, Modifier.padding(start = 8.dp, bottom = 5.dp), alpha = 0.82f)
                Box(Modifier.weight(1f))
                BoardWords(words, 14f, Modifier.padding(bottom = 5.dp), alpha = 0.82f)
            }
            letters(14f * 1.3f, 14f * 1.3f, Modifier.align(Alignment.BottomStart).padding(bottom = 7.dp))
        }
    }
}

/**
 * The week on a page of its own: Left and Right walk from house to house and say what the day
 * held; OK goes up to one and names it, show by show; Down to make Home from it, or to have it forgotten.
 */
@Composable
internal fun WeekPage(days: List<WeekDay>, names: List<WeekName>, own: Boolean, onMake: (() -> Unit)?, onForget: () -> Unit, onClose: () -> Unit, /** A film, a channel or a singer of a day, looked up again. */ onLook: (WeekName) -> Unit = {}) {
    var at by remember { mutableIntStateOf(days.indexOfLast { it.seconds >= 900 }.coerceAtLeast(0)) }
    // (-1: among the houses; then the buttons)
    var foot by remember { mutableIntStateOf(-1) }
    var sure by remember { mutableStateOf(false) }
    // (one day, seen from its own street)
    var near by remember { mutableStateOf(false) }
    // (which of that day's names is come to: the windows it lit shine alone, h18)
    var pick by remember { mutableIntStateOf(0) }
    fun held() = WeekRules.held(names, days[at])
    val armed = remember { booleanArrayOf(false) }
    val buttons = remember(onMake != null, sure) { listOfNotNull(if (onMake != null) (if (own) "Put Home in this order" else "Make Home from it") else null, if (sure) "Forget it all?" else "Forget this") }
    LaunchedEffect(Unit) { Log.i("HomeBoard", "week, ${days.sumOf { it.windows.size }} windows") }
    BoardPage("This week", onClose, back = { near.also { near = false } }, onKey = { e, down ->
        val code = e.keyCode
        when {
            code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_DPAD_RIGHT -> {
                if (down) {
                    val step = if (code == KeyEvent.KEYCODE_DPAD_RIGHT) 1 else -1
                    val ok = if (foot < 0) (at + step in days.indices).also { if (it) { at += step; pick = 0 } } else (foot + step in buttons.indices).also { if (it) { foot += step; sure = false } }
                    OsSounds.play(if (ok) OsSounds.Kind.Move else OsSounds.Kind.Edge)
                }
                true
            }
            code == KeyEvent.KEYCODE_DPAD_DOWN || code == KeyEvent.KEYCODE_DPAD_UP -> {
                if (down && near) {
                    val to = pick + if (code == KeyEvent.KEYCODE_DPAD_DOWN) 1 else -1
                    val ok = to in held().indices
                    if (ok) pick = to
                    OsSounds.play(if (ok) OsSounds.Kind.Move else OsSounds.Kind.Edge)
                }
                else if (down) {
                    val to = if (code == KeyEvent.KEYCODE_DPAD_DOWN) 0 else -1
                    if ((foot < 0) != (to < 0)) { foot = to; sure = false; OsSounds.play(OsSounds.Kind.Move) } else OsSounds.play(OsSounds.Kind.Edge)
                }
                true
            }
            code in GalleryOk -> {
                if (down && e.repeatCount == 0) armed[0] = true
                else if (!down && armed[0]) {
                    armed[0] = false
                    val again = if (near) held().getOrNull(pick)?.takeIf { it.kind in LookedUp } else null
                    val none = foot < 0 && (if (near) again == null else days[at].parts.isEmpty())
                    OsSounds.play(if (none) OsSounds.Kind.Edge else OsSounds.Kind.Select)
                    when {
                        none -> Unit
                        // (a game has no page of its own to look up)
                        again != null -> { Log.i("HomeBoard", "week, looks up a name"); onLook(again) }
                        foot < 0 -> {
                            near = true
                            pick = 0
                            Log.i("HomeBoard", "week, day ${at + 1} held ${names.count { it.day == days[at].day }} names")
                        }
                        onMake != null && foot == 0 -> onMake()
                        // (two weeks of it are gone for good: asked once more on the same button)
                        !sure -> sure = true
                        else -> onForget()
                    }
                }
                true
            }
            else -> false
        }
    }) { WeekPageView(days, at, foot, buttons, sure, near, names, pick) }
}

@Composable
internal fun BoxScope.WeekPageView(days: List<WeekDay>, at: Int, foot: Int, buttons: List<String>, sure: Boolean, up: Boolean = false, names: List<WeekName> = emptyList(), pick: Int = -1) {
    // (how far one has walked up to the day's own house: read only where it is drawn)
    val walk = animateFloatAsState(if (up) 1f else 0f, if (OsAccess.still) tween(160) else spring(dampingRatio = 0.92f, stiffness = 260f), label = "WeekWalk")
    fun street() = (1f - walk.value * 1.8f).coerceIn(0f, 1f)
    Box(Modifier.fillMaxSize().graphicsLayer { alpha = street() }) { BoardTitle("This week") }
    val lit = remember { Animatable(if (OsAccess.still) 1f else 0f) }
    LaunchedEffect(Unit) { lit.animateTo(1f, tween(900, delayMillis = 120)) }
    val near by animateFloatAsState(at.toFloat(), if (OsAccess.still) tween(1) else spring(dampingRatio = 0.9f, stiffness = 420f), label = "WeekAt")
    Canvas(Modifier.align(Alignment.TopCenter).padding(top = 76.dp).size(700.dp, 226.dp)) {
        if (street() > 0f) houses(days, Rect(0f, 14.dp.toPx(), size.width, size.height), lit.value, near, without = if (walk.value > 0.001f) at else -1)
    }
    if (up || walk.value > 0.001f) androidx.compose.animation.Crossfade(at, Modifier.align(Alignment.TopCenter).padding(top = 76.dp).size(700.dp, 226.dp), tween(200), label = "WeekHouse") { i ->
        val kind = if (pick < 0) null else WeekRules.held(names, days[i]).getOrNull(if (i == at) pick else 0)?.kind
        val alone = animateFloatAsState(if (up && kind != null) 1f else 0f, tween(220), label = "WeekAlone")
        Canvas(Modifier.fillMaxSize().graphicsLayer {
            val f = walk.value
            val w = (size.width - size.width * WEEK_GAP * (days.size - 1)) / days.size
            val mid = (w + size.width * WEEK_GAP) * i + w / 2
            val tall = storeyTall(days, size.width, size.height - 14.dp.toPx()) * (storeys(days[i]) + if (i == days.lastIndex) 1.3f else 0.5f)
            val k = minOf(2.3f, 320.dp.toPx() / tall)
            transformOrigin = TransformOrigin(mid / size.width, 1f)
            scaleX = 1f + (k - 1f) * f
            scaleY = scaleX
            translationX = (108.dp.toPx() - mid) * f
            translationY = 140.dp.toPx() * f
        }) { houses(days, Rect(0f, 14.dp.toPx(), size.width, size.height), lit.value, i.toFloat(), only = i, kind = kind, alone = alone.value) }
    }
    if (up || walk.value > 0.001f) AnimatedContent(
        at, Modifier.padding(start = 400.dp, top = 92.dp).width(470.dp).graphicsLayer {
            alpha = ((walk.value - 0.62f) / 0.38f).coerceIn(0f, 1f)
            if (!OsAccess.still) translationX = (1f - walk.value) * 26.dp.toPx()
        }, transitionSpec = { fadeIn(tween(170, delayMillis = 50)) togetherWith fadeOut(tween(80)) using null }, label = "WeekHeld"
    ) { i -> DayHeld(days[i], names, i == days.lastIndex, if (i == at) pick else -1) }
    Row(Modifier.align(Alignment.TopCenter).padding(top = 308.dp).width(700.dp).graphicsLayer { alpha = street() }, horizontalArrangement = Arrangement.spacedBy((700 * WEEK_GAP).dp)) {
        days.forEachIndexed { i, d ->
            val on by animateFloatAsState(if (i == at) 1f else 0f, tween(140), label = "WeekDay")
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { BoardWords(SimpleDateFormat("EEE", Locale.ENGLISH).apply { timeZone = Countdown.UTC }.format(d.day * 86_400_000L), 14.5f, alpha = 0.6f + 0.4f * on, bold = i == at) }
        }
    }
    // what the day held, each thing beside the light its windows have
    AnimatedContent(at, Modifier.align(Alignment.TopCenter).padding(top = 342.dp).graphicsLayer { alpha = street() }, transitionSpec = { fadeIn(tween(150, delayMillis = 40)) togetherWith fadeOut(tween(70)) using null }, contentAlignment = Alignment.Center, label = "WeekSaid") { i ->
        val day = days[i]
        Row(Modifier.height(30.dp), horizontalArrangement = Arrangement.spacedBy(22.dp), verticalAlignment = Alignment.CenterVertically) {
            if (day.parts.isEmpty()) BoardWords(if (i == days.lastIndex) "Nothing yet today" else "The box rested", 17f, alpha = 0.82f)
            day.parts.take(4).forEach { (kind, s) ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Canvas(Modifier.size(11.dp, 13.dp)) { drawRoundRect(kind.light, cornerRadius = CornerRadius(2.dp.toPx())) }
                    BoardWords(kind.title, 17f, Modifier.padding(start = 9.dp), alpha = 0.86f)
                    BoardWords(WeekRules.long(s), 17f, Modifier.padding(start = 7.dp), bold = true)
                }
            }
        }
    }
    Row(Modifier.align(Alignment.TopCenter).padding(top = 384.dp).graphicsLayer { alpha = street() }, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        buttons.forEachIndexed { i, b -> PageDial(null, b, foot == i, tight = true) }
    }
    val line = when {
        foot < 0 -> "A window for every half hour here, in the light of what was on"
        buttons.size > 1 && foot == 0 -> if (buttons[0].startsWith("Put")) "Your own widgets, what you use most first. You can undo it afterwards" else "A Home out of what you use here. You can undo it afterwards"
        sure -> "OK once more, and the last two weeks are gone"
        else -> "It is kept on this box only"
    }
    BoardWords(line, 15f, Modifier.align(Alignment.TopCenter).padding(top = 446.dp).graphicsLayer { alpha = street() }, alpha = 0.78f)
    Row(Modifier.align(Alignment.BottomCenter).padding(bottom = 32.dp), horizontalArrangement = Arrangement.spacedBy(26.dp)) {
        if (foot < 0) SheetHint("\u25C0 \u25B6", "Day") else if (buttons.size > 1) SheetHint("\u25C0 \u25B6", "Choose")
        if (up) {
            val held = WeekRules.held(names, days[at])
            if (held.size > 1) SheetHint("\u25B2 \u25BC", "What was on")
            if (held.getOrNull(pick)?.kind in LookedUp) SheetHint("OK", "Look it up")
        }
        else if (foot < 0) { if (days[at].parts.isNotEmpty()) SheetHint("OK", "Look in"); SheetHint("\u25BC", "Use it") } else SheetHint("OK", if (sure || buttons.size == 1 || foot == 1) "Forget" else "Do it")
        SheetHint("Back", if (up) "The week" else "Close")
    }
}

/** One day on its own: its name large, and under each light what it shone on, the longest first. */
@Composable
private fun DayHeld(day: WeekDay, names: List<WeekName>, today: Boolean, pick: Int) {
    fun say(how: String) = SimpleDateFormat(how, Locale.ENGLISH).apply { timeZone = Countdown.UTC }.format(day.day * 86_400_000L)
    Column {
        BoardWords(if (today) "Today" else say("EEEE"), 36f, bold = true)
        BoardWords("${say("d MMMM")} \u00B7 ${WeekRules.long(day.seconds)}", 16f, Modifier.padding(top = 1.dp, bottom = 16.dp), alpha = 0.82f)
        val parts = day.parts.take(5)
        val held = remember(day, names) { WeekRules.held(names, day) }
        parts.forEach { (kind, s) ->
            Row(Modifier.width(430.dp).padding(bottom = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                Canvas(Modifier.size(12.dp, 15.dp)) {
                    drawRoundRect(kind.light.copy(alpha = 0.3f), Offset(-4.dp.toPx(), -4.dp.toPx()), Size(size.width + 8.dp.toPx(), size.height + 8.dp.toPx()), CornerRadius(5.dp.toPx()))
                    drawRoundRect(kind.light, cornerRadius = CornerRadius(2.dp.toPx()))
                }
                BoardWords(kind.title, 18f, Modifier.padding(start = 14.dp).weight(1f), bold = true)
                BoardWords(WeekRules.long(s), 17f, bold = true)
            }
            held.forEachIndexed { i, n ->
                if (n.kind != kind) return@forEachIndexed
                val on by animateFloatAsState(if (i == pick) 1f else 0f, tween(120), label = "WeekName")
                val ink = lerp(Color.White, Color(0xFF0A1530), on)
                Row(
                    Modifier.padding(start = 14.dp, bottom = 1.dp).width(428.dp).drawBehind { if (on > 0f) drawRoundRect(Color.White, cornerRadius = CornerRadius(size.height / 2), alpha = 0.94f * on) }.padding(horizontal = 12.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    BoardWords(n.name, 16f, Modifier.weight(1f).padding(end = 12.dp), color = ink, alpha = 0.86f + 0.14f * on)
                    BoardWords(WeekRules.long(n.seconds), 15f, color = ink, alpha = 0.7f)
                }
            }
            androidx.compose.foundation.layout.Spacer(Modifier.height(10.dp))
        }
    }
}
