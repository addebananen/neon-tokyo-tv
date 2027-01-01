package com.lumera.app.dojo

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Box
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lumera.app.jam.AxePlan
import com.lumera.app.jam.MyAxe
import com.lumera.app.jam.StillAxe
import com.lumera.app.jam.axeLight
import com.lumera.app.jam.axeOutline
import com.lumera.app.jam.finger
import com.lumera.app.jam.sounding
import com.lumera.app.jam.twoHeads
import com.lumera.app.jam.accentOf
import com.lumera.app.jam.gives
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.roundToInt

/** The one who is not here: their light, pale beside the player's own. */
private val Pale = Color(0xFFC3D3F2)

/**
 * The other player's page: two basses side by side. To the left the one these eight bars were played
 * on, as it looked that day, played by nobody; to the right the player's own. Whoever's turn it is
 * stands in the light, and it goes over from the one to the other where they left room. Under them
 * the eight bars as they pass, those gaps lit in the player's own line.
 */
@Composable
internal fun DuetScreen(d: Duet) {
    val own = accentOf(false)
    val other = d.other
    val still = com.lumera.app.os.OsAccess.still
    val kept = d.phase == Duet.Phase.Kept
    // (kept: the player's bass goes over to the other's place. Tomorrow that is who plays)
    val over by animateFloatAsState(if (kept) 1f else 0f, tween(if (still) 0 else 1_100, easing = FastOutSlowInEasing), label = "DuetOver")
    val theirs = remember(other) { other?.notes.orEmpty() }
    val theirHand = remember(other) { Duet.hand(theirs) }
    val mine = d.mine.toList()
    val myHand = remember(mine.size) { Duet.hand(mine) }
    val bass = MyAxe.bass
    val myPlan = remember(bass) { AxePlan(false, bass) }
    val worn = MyAxe.worn
    val myWear = remember(worn, bass) { { s: Int, f: Int -> MyAxe.wornAt(false, s, f) } }
    val belt = DojoProgress.beltMark()
    val was = remember(other, bass) { MyAxe.bassOf(other?.axe) }
    val theirPlan = remember(was) { AxePlan(false, was) }
    val theirWear = remember(other, was, myWear) { if (other?.axe == null) myWear else MyAxe.wornThen(other.wear, was) }
    val light = theirLight(was.finish.glow)
    // (kept: from tomorrow the player's own light is the pale one)
    val mineThen = theirLight(own)
    // (whose turn it is, asked where it is drawn: nothing here is composed again for a beat)
    fun turn(): Float? = if (d.phase == Duet.Phase.Play && d.kind == Duet.Kind.Answer && !d.beat.isNaN()) d.turn(d.beat) else null
    // (an open string chooses too; "Start over" and "Once more", which let the eight bars go, are the remote's alone)
    LetRingLoop(d.phase to d.kind, if (d.phase == Duet.Phase.Play || kept) 0 else if (d.phase == Duet.Phase.Ready) d.choices().size.coerceAtMost(2) else if (d.mine.isEmpty()) 1 else 2, { d.focus = it }) { i -> d.choices().getOrNull(i)?.second?.invoke() }
    Box(Modifier.fillMaxSize()) {
        DojoBackdrop(own)
        Column(Modifier.fillMaxSize().padding(start = 48.dp, end = 48.dp, top = 26.dp, bottom = 30.dp)) {
            DuetHead(d)
            Spacer(Modifier.height(14.dp))
            Box(Modifier.fillMaxWidth().height(164.dp)) {
                // the other's place
                val leaves = Modifier.width(WIDE).graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.ModulateAlpha; alpha = (1f - 1.6f * over).coerceIn(0f, 1f) }
                if (other != null) DuetBass(
                    OtherPlayer.dayOf(other), theirPlan, theirWear, null, light, theirs, theirHand, d, first = true, modifier = leaves,
                    bright = { turn()?.let { 0.98f - 0.5f * it } ?: if (d.phase == Duet.Phase.Play) 0.95f else 0.72f }
                ) else EmptyPlace("Tomorrow", "You, as you play today", myPlan, leaves)
                // (and the place they left is free for the answer)
                if (over > 0f) EmptyPlace("Tomorrow", "Your answer", myPlan, Modifier.offset(x = AWAY).width(WIDE).graphicsLayer { alpha = ((over - 0.55f) / 0.45f).coerceIn(0f, 1f) })
                // the player
                DuetBass(
                    if (kept) "You, from today" else "You", myPlan, myWear, belt, lerp(own, mineThen, over), mine, myHand, d, first = false,
                    modifier = Modifier.offset { androidx.compose.ui.unit.IntOffset((AWAY.toPx() * (1f - over)).roundToInt(), 0) }.width(WIDE),
                    bright = { turn()?.let { 0.5f + 0.5f * it } ?: (1f - 0.2f * over) }
                )
                // the turn itself, going over: from their body to the head of the player's, and back
                if (other != null && !still) Spacer(Modifier.fillMaxSize().drawBehind {
                    val t = turn() ?: return@drawBehind
                    if (t <= 0.02f || t >= 0.98f) return@drawBehind
                    val k = WIDE.toPx() / AxePlan.WIDE
                    val y = size.height - AxePlan.MID * k
                    val from = Offset(780f * k, y)
                    val to = Offset(AWAY.toPx() + myPlan.nut * k, y)
                    for (i in TAIL downTo 0) {
                        val u = d.turn(d.beat - i * 0.022f)
                        val at = Offset(from.x + (to.x - from.x) * u, y - 26.dp.toPx() * kotlin.math.sin(PI.toFloat() * u))
                        val c = lerp(light, own, u)
                        val a = 1f - i / (TAIL + 1f)
                        drawCircle(Brush.radialGradient(listOf(c.copy(alpha = 0.5f * a), Color.Transparent), at, 20.dp.toPx() * a), 20.dp.toPx() * a, at)
                        drawCircle(lerp(c, Color.White, 0.75f * a).copy(alpha = a), 4.5.dp.toPx() * a, at)
                    }
                })
            }
            Spacer(Modifier.height(16.dp))
            val bars = Modifier.fillMaxWidth().height(150.dp)
            if (kept) remember { Take(java.time.LocalDate.now(), d.bpm, mine.sortedBy { it.beat }, 1) }.let { EightBars(d, mine, emptyList(), own, mineThen, bars, it, it.gaps) }
            else EightBars(d, theirs, mine, own, light, bars)
            Spacer(Modifier.weight(1f))
            Row(Modifier.height(44.dp), verticalAlignment = Alignment.CenterVertically) {
                DojoButtons(d.choices().map { it.first }, d.focus, strings = 2)
                Spacer(Modifier.weight(1f))
                if (d.phase == Duet.Phase.Ready || d.phase == Duet.Phase.Done) RingHint(of = if (d.focus > 1) -1 else d.focus, or = false)
                when {
                    kept -> DojoKeys("OK" to "Skills")
                    d.phase == Duet.Phase.Play -> DojoKeys("Back" to "Stop")
                    d.phase == Duet.Phase.Ready && other == null -> DojoKeys("▲ ▼" to "Tempo", "Back" to "Skills")
                    else -> DojoKeys("Back" to "Skills")
                }
            }
        }
    }
}

private val WIDE = 424.dp
private val AWAY = 440.dp
private const val TAIL = 9

/** The other's light: that day's bass's own, gone pale. */
private fun theirLight(glow: Color) = lerp(glow, Pale, 0.45f)

@Composable
private fun DuetHead(d: Duet) {
    val other = d.other
    Row(verticalAlignment = Alignment.CenterVertically) {
        DuetMark(Modifier.size(width = 50.dp, height = 54.dp))
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Say(
                when (d.phase) {
                    Duet.Phase.Kept -> "Kept"
                    Duet.Phase.Done -> if (d.mine.isEmpty()) "Nothing was heard" else if (d.kind == Duet.Kind.Listen) "That was you" + if (other != null) ", twice" else "" else if (other != null) OtherPlayer.pair(other) else "Eight bars of yours"
                    Duet.Phase.Play -> when (d.kind) { Duet.Kind.First -> "Eight bars, anything you like"; Duet.Kind.Answer -> "They play, you answer"; Duet.Kind.Listen -> "Listen" }
                    Duet.Phase.Ready -> if (other == null) "The other player" else OtherPlayer.who(other).let { if (it.startsWith("You")) "$it, is waiting" else "$it is waiting" }
                }, 28.sp, font = Display
            )
            Spacer(Modifier.height(1.dp))
            val why = d.broke
            Say(
                why ?: when (d.phase) {
                    Duet.Phase.Kept -> "Come back tomorrow and answer it · +15 XP"
                    Duet.Phase.Done -> when {
                        d.mine.isEmpty() -> "Play after the four clicks"
                        d.kind == Duet.Kind.Listen -> "As it was played, nothing changed"
                        d.demo && !DojoProgress.demoSaves -> "${d.said()} · a demo, so it is not kept"
                        else -> "${d.said()} · keep it and tomorrow you play with this"
                    }
                    Duet.Phase.Play -> if (d.kind == Duet.Kind.Answer) "The gaps are yours · the letters in them fit" else if (d.kind == Duet.Kind.First) "Leave gaps: tomorrow you fill them" else "As it was played, nothing changed"
                    Duet.Phase.Ready -> if (other == null) "Eight bars of yours now. Tomorrow they play them back, and you answer."
                        else "Eight bars from you, kept as you played them. Your answer is what waits next time."
                }, 14.sp, color = if (why != null) Amber else Soft
            )
        }
        if (d.demo) {
            Box(Modifier.drawBehind { drawRoundRect(Amber.copy(alpha = 0.18f), cornerRadius = CornerRadius(size.height / 2)) }.padding(horizontal = 12.dp, vertical = 5.dp)) {
                Say("DEMO · it plays itself", 11.sp, color = Amber, font = Heavy)
            }
            Spacer(Modifier.width(18.dp))
        }
        Column(horizontalAlignment = Alignment.End) {
            Say("BPM", 10.sp, color = Faint, font = Heavy, spacing = 2.sp)
            Say("${d.bpm.roundToInt()}", 26.sp, font = Heavy)
        }
    }
}

/** Where somebody stands from tomorrow: only the outline of a bass, dashed. */
@Composable
private fun EmptyPlace(who: String, words: String, plan: AxePlan, modifier: Modifier) {
    Column(modifier) {
        Row(Modifier.height(28.dp)) {
            Say(who, 14.sp, color = Pale.copy(alpha = 0.85f), font = Heavy)
            Spacer(Modifier.width(9.dp))
            Say(words, 14.sp, color = Soft)
        }
        Spacer(Modifier.fillMaxWidth().aspectRatio(AxePlan.WIDE / AxePlan.HIGH).drawBehind { axeOutline(plan, Pale.copy(alpha = 0.5f)) })
    }
}

/**
 * One player's bass, whole: what sounds on it now swings from the finger to the bridge, its name in a
 * disc over the finger (the neck is too narrow for a letter, and there the air is free).
 */
@Composable
private fun DuetBass(
    who: String, plan: AxePlan, worn: (Int, Int) -> Float, belt: Color?, light: Color, notes: List<TakeNote>, hand: List<Pair<Int, Int>>,
    d: Duet, first: Boolean, modifier: Modifier, bright: () -> Float
) {
    val still = com.lumera.app.os.OsAccess.still
    val words = rememberTextMeasurer()
    val laid = remember { HashMap<String, TextLayoutResult>() }
    val body = remember { Path() }
    val core = remember { Path() }
    val counting by remember(d) { derivedStateOf { if (d.phase == Duet.Phase.Play && !d.beat.isNaN() && d.beat < 0f) kotlin.math.floor(d.beat + 4f).toInt() + 1 else 0 } }
    val count = counting > 0 && !first
    Column(modifier) {
        Say(who, 14.sp, color = if (first) Pale else Color.White, font = Heavy, modifier = Modifier.height(28.dp))
        Box(Modifier.fillMaxWidth().aspectRatio(AxePlan.WIDE / AxePlan.HIGH)) {
            // (dimmed in its own colour, not as a layer: a layer that is see-through is cut at its edges,
            // and the light stood in a box)
            Spacer(Modifier.fillMaxSize().drawBehind { axeLight(plan, 0.8f * bright()) })
            StillAxe(plan, worn, belt, Modifier.fillMaxSize(), if (first) OtherPlayer.take?.shine ?: 0.5f else MyAxe.shine(false)) { bright() * if (count) 0.32f else 1f }
            Spacer(Modifier.fillMaxSize().graphicsLayer().drawBehind {
                val b = if (d.phase == Duet.Phase.Play && !d.beat.isNaN()) d.beat else return@drawBehind
                // what sounds now (their note is known to the beat; the player's as it was heard)
                val i = notes.indexOfLast { it.beat <= b }
                val age = if (i < 0) 9f else b - notes[i].beat
                val at = hand.getOrNull(i) ?: return@drawBehind
                if (age > 1.6f || (first && d.kind == Duet.Kind.First)) return@drawBehind
                val s = (at.first + if (plan.n == 5) 1 else 0).coerceIn(0, plan.n - 1)
                val a = exp(-age * 1.5f)
                sounding(plan, s, at.second, a, b * 2f * PI.toFloat() * 5.3f, light, still, body, core)
                val o = finger(plan, s, at.second)
                val r = 13.dp.toPx() * (1f + 0.16f * exp(-age * 9f))
                val c = Offset(o.x, (AxePlan.MID - plan.boardHalf(plan.nut)) * size.width / AxePlan.WIDE - 24.dp.toPx())
                val shows = ((1.6f - age) / 0.5f).coerceIn(0f, 1f)
                drawLine(light.copy(alpha = 0.55f * shows), Offset(c.x, c.y + r), o, 1.4.dp.toPx())
                drawCircle(Brush.radialGradient(listOf(light.copy(alpha = 0.55f * a), Color.Transparent), c, 32.dp.toPx()), 32.dp.toPx(), c)
                drawCircle(light.copy(alpha = shows), r, c)
                val name = Theory.pcName(notes[i].midi)
                val t = laid.getOrPut(name) { words.measure(name, TextStyle(color = Ink, fontSize = 15.sp, fontFamily = Heavy)) }
                drawText(t, topLeft = Offset(c.x - t.size.width / 2f, c.y - t.size.height / 2f), alpha = shows)
            })
            // (the four clicks over the player's own bass: it is their turn that is counted in)
            if (count) Box(Modifier.align(Alignment.Center).graphicsLayer { val k = beatLeft(d.beat + 4f); val z = 1f + 0.3f * k * k; scaleX = z; scaleY = z }) {
                Say("$counting", 76.sp, font = Display, glow = light)
            }
        }
    }
}

/**
 * The eight bars: a line for each player over the same beats, as high as it was played, and the line
 * where the click is now. Where the other left room, the player's own line is lit.
 */
@Composable
private fun EightBars(d: Duet, theirs: List<TakeNote>, mine: List<TakeNote>, own: Color, pale: Color, modifier: Modifier, who: Take? = d.other, room: List<ClosedFloatingPointRange<Float>>? = null) {
    val all = theirs + mine
    val low = minOf(28, all.minOfOrNull { it.midi } ?: 28)
    val high = maxOf(48, all.maxOfOrNull { it.midi } ?: 48)
    val words = rememberTextMeasurer()
    val laid = remember { HashMap<String, TextLayoutResult>() }
    val gaps = room ?: d.other?.gaps.orEmpty()
    Spacer(modifier.graphicsLayer().drawBehind {
        val r = CornerRadius(16.dp.toPx())
        drawRoundRect(Night.copy(alpha = 0.72f), cornerRadius = r)
        drawRoundRect(Color.White.copy(alpha = 0.05f), cornerRadius = r)
        val left = 18.dp.toPx()
        val beatW = (size.width - 2 * left) / OtherPlayer.BEATS
        val played = d.phase != Duet.Phase.Play && mine.isNotEmpty()
        fun x(b: Float) = left + b * beatW
        val two = theirs.isNotEmpty()
        val head = 22.dp.toPx()
        val lane = (size.height - head - 10.dp.toPx()) / if (two) 2f else 1f
        for (bar in 0 until OtherPlayer.BARS) {
            // (only a mark by its number while nothing is written: a line ran through the words)
            if (bar > 0) drawLine(Color.White.copy(alpha = 0.12f), Offset(x(bar * 4f), 8.dp.toPx()), Offset(x(bar * 4f), if (all.isEmpty()) 24.dp.toPx() else size.height - 8.dp.toPx()), 1.dp.toPx())
            val t = laid.getOrPut("$bar") { words.measure("${bar + 1}", TextStyle(color = Color.White.copy(alpha = 0.5f), fontSize = 11.sp, fontFamily = Heavy)) }
            drawText(t, topLeft = Offset(x(bar * 4f) + 6.dp.toPx(), 6.dp.toPx()))
        }
        val b = if (d.phase == Duet.Phase.Play && !d.beat.isNaN()) d.beat else null
        if (two) for (g in gaps) {
            // (the room they left: a place to play in, seen from the sofa; the next one lights a beat
            // before it opens, and what has gone by steps back)
            val gone = b != null && g.endInclusive < b
            val near = if (b == null || gone) 0f else (1f - (g.start - b)).coerceIn(0f, 1f)
            val o = Offset(x(g.start) + 2.dp.toPx(), head + lane + 3.dp.toPx())
            val s = Size((g.endInclusive - g.start) * beatW - 4.dp.toPx(), lane - 4.dp.toPx())
            drawRoundRect(own.copy(alpha = if (gone) 0.12f else 0.34f + 0.24f * near), o, s, CornerRadius(8.dp.toPx()))
            drawRoundRect(lerp(own, Color.White, 0.5f * near).copy(alpha = if (gone) 0.25f else 0.8f), o, s, CornerRadius(8.dp.toPx()), style = Stroke((1f + near).dp.toPx()))
            // (what fits there: the notes they have just played, by name, as high as they lie, until the
            // player's own first note there: gone as the gap opened, they went when they were needed)
            val first = mine.firstOrNull { it.beat > g.start - 0.2f && it.beat < g.endInclusive }
            val fits = if (first == null) 1f else if (b == null) 0f else (1f - (b - first.beat) / 0.3f).coerceIn(0f, 1f)
            if (fits > 0f && (b != null || !played || room != null)) {
                val names = who?.fits(g).orEmpty().asReversed()
                val pitch = minOf(16.dp.toPx(), s.height / names.size.coerceAtLeast(1))
                for ((i, n) in names.withIndex()) {
                    val t = laid.getOrPut("f$n") { words.measure(n, TextStyle(color = Color.White, fontSize = 13.sp, fontFamily = Heavy)) }
                    drawText(t, topLeft = Offset(o.x + (s.width - t.size.width) / 2f, o.y + s.height / 2f + (i - (names.size - 1) / 2f) * pitch - t.size.height / 2f), alpha = fits * if (gone) 0.35f else 0.9f)
                }
            }
        }
        fun line(notes: List<TakeNote>, y0: Float, color: Color, known: Boolean) {
            val h = 7.dp.toPx()
            for ((i, n) in notes.withIndex()) {
                val next = notes.getOrNull(i + 1)?.beat ?: OtherPlayer.BEATS.toFloat()
                val w = (minOf(next - n.beat, 0.9f) * beatW - 2.dp.toPx()).coerceAtLeast(5.dp.toPx())
                val y = y0 + 5.dp.toPx() + (lane - 10.dp.toPx() - h) * (1f - (n.midi - low) / (high - low).toFloat())
                val age = if (b == null) 9f else b - n.beat
                val hit = if (age in 0f..1.2f) exp(-age * 3f) else 0f
                val a = if (b == null || !known || age >= 0f) 0.9f else 0.5f
                if (hit > 0.02f) drawRoundRect(color.copy(alpha = 0.45f * hit), Offset(x(n.beat) - 5.dp.toPx(), y - 5.dp.toPx()), Size(w + 10.dp.toPx(), h + 10.dp.toPx()), CornerRadius(h))
                drawRoundRect(lerp(color, Color.White, 0.6f * hit).copy(alpha = a), Offset(x(n.beat), y), Size(w, h), CornerRadius(h / 2f))
            }
        }
        if (two) line(theirs, head, pale, known = true)
        // (light on the lit gaps, or a note of the player's was blue on blue)
        line(mine, if (two) head + lane else head, lerp(own, Color.White, if (two) 0.72f else 0.2f), known = false)
        if (b != null) {
            val px = x(b.coerceIn(0f, OtherPlayer.BEATS.toFloat()))
            drawLine(own.copy(alpha = 0.3f), Offset(px, 6.dp.toPx()), Offset(px, size.height - 6.dp.toPx()), 8.dp.toPx(), StrokeCap.Round)
            drawLine(Color.White, Offset(px, 5.dp.toPx()), Offset(px, size.height - 5.dp.toPx()), 2.5.dp.toPx(), StrokeCap.Round)
        } else if (mine.isEmpty() && !two) {
            val t = laid.getOrPut("words") { words.measure("Your eight bars", TextStyle(color = Color.White.copy(alpha = 0.45f), fontSize = 14.sp, fontFamily = Heavy)) }
            drawText(t, topLeft = Offset((size.width - t.size.width) / 2f, head + (lane - t.size.height) / 2f))
        }
    })
}

/** The other player's sign: the player's own headstock, and it again behind, not there. */
@Composable
internal fun DuetMark(modifier: Modifier) {
    val bass = MyAxe.bass
    val plan = remember(bass) { AxePlan(false, bass) }
    Spacer(modifier.drawBehind { twoHeads(plan, Pale, Night) })
}

/** The other player in the Dojo's home, beside the lesson to go on with. */
@Composable
internal fun OtherCard(focused: Boolean, modifier: Modifier = Modifier) {
    val own = accentOf(false)
    val lit by animateFloatAsState(if (focused) 1f else 0f, spring(dampingRatio = 0.8f, stiffness = 500f), label = "DojoOther")
    val t = OtherPlayer.take
    val waits = OtherPlayer.waits()
    Row(
        modifier.height(58.dp).gives(DojoNav.give, focused)
            .graphicsLayer { val k = 1f + 0.03f * lit; scaleX = k; scaleY = k }
            .drawBehind {
                val r = CornerRadius(20.dp.toPx())
                drawRoundRect(Brush.horizontalGradient(listOf(lerp(Color(0xFF16223D), own, 0.08f + 0.34f * lit), Color(0xFF0A1226))), cornerRadius = r)
                ringFill(LetRing.fillOf(DojoNav.OTHER_STRING), own.copy(alpha = 0.55f), r.x)
                drawRoundRect(Color.White.copy(alpha = 0.16f * (1f - lit)), cornerRadius = r, style = Stroke(1.dp.toPx()))
                focusRim(lit, r.x)
            }
            .padding(start = 12.dp, end = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        DuetMark(Modifier.size(width = 38.dp, height = 44.dp))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Say(if (t == null) "The other player" else OtherPlayer.who(t), 16.sp, font = Heavy)
            Say(if (t == null) "Record eight bars" else if (waits) "is waiting for an answer" else "waits until tomorrow", 12.sp, color = if (waits) Pale else Soft)
        }
        LetRing.string(DojoNav.OTHER_STRING)?.let { StringTag(it, LetRing.fillOf(DojoNav.OTHER_STRING)); Spacer(Modifier.width(4.dp)) }
    }
}

/** Under the skills while the other player is in focus. */
@Composable
internal fun OtherLine() {
    val t = OtherPlayer.take
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(4.dp).height(34.dp).drawBehind { drawRoundRect(accentOf(false), cornerRadius = CornerRadius(2.dp.toPx())) })
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Say(if (t == null) "Play with yourself from yesterday" else "Eight bars at ${t.bpm.roundToInt()} BPM, ${t.notes.size} notes", 16.sp, font = Heavy)
            Say(
                if (t == null) "Record eight bars. Tomorrow they play them back, and you answer."
                else if (t.number > 1) "You have answered yourself ${t.number - 1} ${if (t.number == 2) "time" else "times"} so far" else "Your answer is what waits the next time",
                13.sp, color = Soft
            )
        }
        RingHint(of = DojoNav.OTHER_STRING)
        DojoKeys("OK" to if (t == null) "Record" else "Play", soundKeys())
    }
}
