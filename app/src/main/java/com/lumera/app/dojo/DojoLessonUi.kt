package com.lumera.app.dojo

import com.lumera.app.jam.gives
import com.lumera.app.jam.rubbed
import com.lumera.app.jam.swing
import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.TextUnit
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/** Milliseconds since an event, ticking every frame (for pops and bursts drawn in the draw alone). */
@Composable
internal fun clockMs(): () -> Long {
    var now by remember { mutableLongStateOf(SystemClock.uptimeMillis()) }
    LaunchedEffect(Unit) { while (true) withFrameMillis { now = SystemClock.uptimeMillis() } }
    return { now }
}

/** How much is left of the beat [b] is in: 1 as it lands, 0 as the next one does. */
internal fun beatLeft(b: Float): Float = if (b < 0f) 0f else 1f - (b - b.toInt())

/** The floor's place at beat [b]: a whole line for each beat, taken quickly as it lands. */
private fun beatStep(b: Float): Float {
    if (b <= 0f) return 0f
    val n = b.toInt()
    val left = 1f - ((b - n) / 0.45f).coerceIn(0f, 1f)
    return n + minOf(1f - left * left * left, 0.999f)
}

/** The opening page's moment: a string that winds up, and swings if they pluck their own. */
@Composable
private fun ReadyString(l: NoteLesson, accent: Color, now: () -> Long) {
    now()
    com.lumera.app.jam.LiveString(accent, vertical = false, reach = 12.dp, modifier = Modifier.width(420.dp).height(28.dp), wound = l.readyAt(), rest = 0.7f)
}

// ==================================================================== the lesson's frame

/** The lesson's bottom line steps aside while the sound pill says the new sound in its place. */
@Composable
private fun Modifier.underPill(): Modifier {
    // (the sound's pill is at the top now, round 13: the bottom line no longer steps aside)
    return this
}

@Composable
internal fun LessonScreen(lesson: Lesson) {
    val accent = lesson.skill.color
    val groove = lesson as? GrooveLesson
    val steps = animateFloatAsState((lesson as? NoteLesson)?.hits?.toFloat() ?: 0f, spring(dampingRatio = 0.85f, stiffness = 120f), label = "DojoSteps")
    val heat = animateFloatAsState((lesson.combo / 12f).coerceIn(0f, 1f), tween(500), label = "DojoHeat")
    Box(Modifier.fillMaxSize()) {
        DojoBackdrop(
            accent,
            walk = {
                // (each beat's step is taken as it lands, quick, then it stands till the next)
                if (groove != null) beatStep(groove.beatNow)
                else steps.value
            },
            bars = groove != null, heat = { heat.value }
        )
        // (gone behind the result: its bright words were read through the veil, round 66)
        val away = animateFloatAsState(if (lesson.result != null) 0f else 1f, tween(240), label = "DojoAway")
        Column(Modifier.fillMaxSize().graphicsLayer { alpha = away.value }.padding(horizontal = 48.dp, vertical = 30.dp)) {
            LessonHeader(lesson)
            Spacer(Modifier.height(10.dp))
            Box(Modifier.fillMaxWidth().weight(1f)) {
                when (lesson) {
                    is NoteLesson -> NoteLessonUi(lesson)
                    is GrooveLesson -> GrooveLessonUi(lesson)
                }
            }
        }
        // the judgement word has its own place: the header's free middle, never over the
        // question or the scale's name under it
        // (a right note's word is said on the neck, at the note: the header keeps a wrong note's
        // and a miss's, which have no place there)
        val hitWord = lesson is NoteLesson && (lesson.judge == Judge.Perfect || lesson.judge == Judge.Nice || lesson.judge == Judge.Great)
        // (a wrong note is said by "That was E. Try again." under the question and on the neck:
        // the header's WRONG NOTE said it a third time, far from the eyes, round 13)
        val wrongSaid = lesson is NoteLesson && lesson.judge == Judge.Wrong
        if (lesson !is GrooveLesson && !hitWord && !wrongSaid) JudgePop(lesson, Modifier.align(Alignment.TopCenter).padding(top = 30.dp).height(44.dp))
        lesson.result?.let { ResultsCard(lesson, it) }
    }
}

@Composable
private fun LessonHeader(lesson: Lesson) {
    val accent = lesson.skill.color
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(44.dp).drawBehind {
            drawCircle(accent.copy(alpha = 0.14f))
            skillMark(lesson.skill.id, accent)
        })
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Say(lesson.skill.name.uppercase() + if (lesson.drill != null) " · PRACTICE" else "", 11.sp, color = accent, font = Heavy, spacing = 2.sp)
            Say(if (lesson.drill != null) lesson.name else "${lesson.index + 1} · ${lesson.level.name}", 22.sp, font = Heavy)
        }
        if (lesson.demo) {
            Box(Modifier.drawBehind { drawRoundRect(Amber.copy(alpha = 0.18f), cornerRadius = CornerRadius(size.height / 2)) }.padding(horizontal = 12.dp, vertical = 5.dp)) {
                Say("DEMO · it plays itself", 11.sp, color = Amber, font = Heavy)
            }
            Spacer(Modifier.width(16.dp))
        }
        // (practice is not a test: how far through it, and no score)
        val drilled = lesson.drill?.questions?.size ?: 0
        if (drilled > 0) {
            Column(horizontalAlignment = Alignment.End) {
                Say("ROUND", 10.sp, color = Faint, font = Heavy, spacing = 2.sp)
                Say("${((lesson as NoteLesson).q + 1).coerceAtMost(drilled)} of $drilled", 26.sp, font = Heavy)
            }
            return@Row
        }
        Combo(lesson)
        Spacer(Modifier.width(22.dp))
        // (a fixed width: the pill and the combo don't move when the score gains a digit)
        Column(horizontalAlignment = Alignment.End, modifier = Modifier.width(84.dp)) {
            Say("SCORE", 10.sp, color = Faint, font = Heavy, spacing = 2.sp)
            // (counts from half of what the note gave, in the same frame as its verdict: a count from
            // nought stood at 0 beside PERFECT, round 17)
            var from by remember { androidx.compose.runtime.mutableIntStateOf(lesson.points) }
            val count = remember(lesson.points) { Animatable(if (lesson.points > from) 0.5f else 1f) }
            LaunchedEffect(lesson.points) { count.animateTo(1f, tween(220)); from = lesson.points }
            Say("${(from + (lesson.points - from) * count.value).roundToInt()}", 26.sp, font = Heavy)
        }
    }
    Spacer(Modifier.height(10.dp))
    // how far into the lesson
    val progress = when (lesson) {
        // (a scale is one question of eight notes: each note moves the bar, not only the whole scale)
        is NoteLesson -> {
            val n = lesson.question?.targets?.size?.coerceAtLeast(1) ?: 1
            val inQ = if (lesson.phase == NoteLesson.Phase.Between) 1f else lesson.t.toFloat() / n
            (lesson.q + inQ) / lesson.questions.size.coerceAtLeast(1)
        }
        // (a groove's moves with its beat, every frame: read where it is drawn, never here)
        else -> 0f
    }
    val p by animateFloatAsState(progress, tween(500, easing = FastOutSlowInEasing), label = "DojoProgress")
    val groove = lesson as? GrooveLesson
    // (the moment the player goes by their best run's light: it rings once as they pass)
    val note = lesson as? NoteLesson
    val led by androidx.compose.runtime.rememberUpdatedState(progress)
    val behind by remember(lesson) { derivedStateOf { note != null && note.ghost > led + 0.002f && note.phase != NoteLesson.Phase.Ready } }
    val pass = remember(lesson) { Animatable(1f) }
    val was = remember(lesson) { booleanArrayOf(false) }
    LaunchedEffect(behind) {
        if (was[0] && !behind && !com.lumera.app.os.OsAccess.still) { pass.snapTo(0f); pass.animateTo(1f, tween(650, easing = FastOutSlowInEasing)) }
        was[0] = behind
    }
    Box(Modifier.fillMaxWidth().height(5.dp).drawBehind {
        val pieces = lesson.drill?.questions?.size ?: 0
        if (groove == null && pieces > 0) {
            // (practice: a piece for each time it is asked)
            val gap = 4.dp.toPx()
            val w = (size.width - gap * (pieces - 1)) / pieces
            for (i in 0 until pieces) {
                val at = Offset(i * (w + gap), 0f)
                val k = (p * pieces - i).coerceIn(0f, 1f)
                drawRoundRect(Color.White.copy(alpha = 0.12f), at, Size(w, size.height), CornerRadius(size.height / 2f))
                if (k > 0f) drawRoundRect(accent, at, Size(w * k, size.height), CornerRadius(size.height / 2f))
            }
        }
        else if (groove == null) {
            bar(p, accent)
            // the player's own best run: a pale light at its pace. Overtaken, it drops behind and dims
            val g = (lesson as? NoteLesson)?.ghost ?: -1f
            if (g >= 0f) {
                val ahead = g > p + 0.002f
                val c = Offset((size.width * g).coerceIn(4.dp.toPx(), size.width - 4.dp.toPx()), size.height / 2f)
                drawLine(Brush.horizontalGradient(listOf(Color.Transparent, Color.White.copy(alpha = if (ahead) 0.45f else 0.2f)), c.x - 46.dp.toPx(), c.x), Offset((c.x - 46.dp.toPx()).coerceAtLeast(0f), c.y), c, 2.5.dp.toPx(), StrokeCap.Round)
                drawCircle(Color.White.copy(alpha = if (ahead) 0.2f else 0.08f), 9.dp.toPx(), c)
                drawCircle(Color.White.copy(alpha = if (ahead) 0.95f else 0.45f), 4.5.dp.toPx(), c)
                val k = pass.value
                if (k < 1f) drawCircle(Mint.copy(alpha = 0.9f * (1f - k)), (6f + 20f * k).dp.toPx(), c, style = Stroke((3f - 2f * k).dp.toPx()))
            }
        }
        else {
            // (a piece for each bar of the groove: which one it is in is seen here, round 17)
            val gap = 4.dp.toPx()
            val w = (size.width - gap * (groove.bars - 1)) / groove.bars
            for (i in 0 until groove.bars) {
                val at = Offset(i * (w + gap), 0f)
                val k = ((groove.beatNow - 4f) / 4f - i).coerceIn(0f, 1f)
                drawRoundRect(Color.White.copy(alpha = 0.12f), at, Size(w, size.height), CornerRadius(size.height / 2f))
                if (k > 0f) drawRoundRect(accent, at, Size(w * k, size.height), CornerRadius(size.height / 2f))
            }
        }
    })
    // against the player's own best run, once there is one: how far ahead or behind, at each note
    // (gone with the run: behind the card it said its own thing beside the verdict)
    if (lesson.result == null) lesson.lead?.let { (ahead, words) ->
        Box(Modifier.fillMaxWidth().height(0.dp)) {
            // (a groove: each bar's own duel under its piece of the way, as it is won or lost. The time is
            // the click's, so there is no light to race: the points are what differs)
            if (groove != null && groove.bars <= 6) Row(Modifier.align(Alignment.TopStart).wrapContentHeight(Alignment.Top, unbounded = true).offset(y = 8.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                for (i in 0 until groove.bars) Box(Modifier.weight(1f), contentAlignment = Alignment.TopCenter) {
                    // (the last bar's place is the sum's)
                    val won = if (i < groove.bars - 1) groove.barWon(i) else null
                    if (won != null) Say(if (won > 0) "+$won" else if (won == 0) "level" else "−${-won}", 12.sp, color = if (won > 0) Mint else Soft, font = Heavy)
                }
            }
            // (the best run's own light before the words: what the pale lights over the notes are)
            Row(Modifier.align(Alignment.TopEnd).wrapContentHeight(Alignment.Top, unbounded = true).offset(y = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                BestBead()
                Spacer(Modifier.width(6.dp))
                Say(words, 12.sp, color = if (ahead) Mint else Soft, font = Heavy)
            }
        }
    }
}

/** The player's best run, as it is drawn on the way and over the notes: a small pale light. */
@Composable
private fun BestBead() = Box(Modifier.size(12.dp).drawBehind {
    drawCircle(Color.White.copy(alpha = 0.2f), 6.dp.toPx())
    drawCircle(Color.White.copy(alpha = 0.85f), 3.dp.toPx())
})

/** The run of right notes, growing and burning brighter the longer it goes. */
@Composable
private fun Combo(lesson: Lesson) {
    val c = lesson.combo
    val pulse = remember { Animatable(1f) }
    LaunchedEffect(c) {
        if (c > 0) { pulse.snapTo(1.35f); pulse.animateTo(1f, spring(dampingRatio = 0.45f, stiffness = 500f)) }
    }
    val hot = (c / 12f).coerceIn(0f, 1f)
    val color = lerp(Color.White, Gold, hot)
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(96.dp)) {
        Say("IN A ROW", 10.sp, color = Faint, font = Heavy, spacing = 2.sp)
        Box(Modifier.graphicsLayer { scaleX = pulse.value; scaleY = pulse.value }) {
            Say(if (c > 0) "$c" else "–", 26.sp, color = if (c > 0) color else Faint, font = Heavy, glow = if (c >= 5) Gold else null)
        }
    }
}

/** The judgement word, popping in big and settling, then fading. */
@Composable
private fun JudgePop(lesson: Lesson, modifier: Modifier, sub: String? = null, size: TextUnit = 30.sp, subSize: TextUnit = 22.sp, hold: Float = 0.7f) {
    val j = lesson.judge ?: return
    val at = lesson.judgeAt
    val now = clockMs()
    Box(modifier.wrapContentHeight(unbounded = true).graphicsLayer {
        val t = (now() - at) / 1000f
        val inP = (t / 0.12f).coerceIn(0f, 1f)
        // (from full size up a touch and back: it started at 0.6, and a frame caught as it landed
        // showed the verdict smaller than the score, round 13)
        val s = if (t < 0.12f) 1f + 0.18f * inP else 1.18f - 0.18f * ((t - 0.12f) / 0.2f).coerceIn(0f, 1f)
        scaleX = s; scaleY = s
        alpha = if (t < hold) 1f else (1f - (t - hold) / 0.35f).coerceIn(0f, 1f)
        translationY = -12.dp.toPx() * (t / 1f).coerceIn(0f, 1f)
    }) {
        // (room at the sides inside the fading layer: it cut the last letter's lean, round 16)
        Column(Modifier.padding(horizontal = 18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Say(j.word, size, color = j.color, font = Display, glow = j.color, align = TextAlign.Center)
            if (sub != null && j != Judge.Miss && j != Judge.Wrong) Say(sub, subSize, color = Color.White, font = Heavy)
        }
    }
}

// ==================================================================== note lessons

@Composable
private fun NoteLessonUi(l: NoteLesson) {
    val q = l.question
    val accent = l.skill.color
    val now = clockMs()
    // (whether a wrong note is still being said: the clock itself is never read in the page's
    // body, which built it all again on every frame)
    val slip by remember(l) { derivedStateOf { l.wrong != null && now() - l.wrongAt < l.wrongMs } }
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        // (the question high, the neck and its fret numbers whole under it on a 540 dp screen)
        Spacer(Modifier.height(if (l.phase == NoteLesson.Phase.Ready) 24.dp else 14.dp))
        when (l.phase) {
            NoteLesson.Phase.Ready -> {
                Say(l.level.name, 44.sp, font = Display, glow = accent)
                Say(l.level.goal, 16.sp, color = Soft)
                l.level.tip?.let { Spacer(Modifier.height(10.dp)); Say(it, 13.sp, color = Faint, lines = 2, align = TextAlign.Center) }
                // (the wait is a string winding up; a pluck on their own starts the lesson)
                Spacer(Modifier.height(6.dp))
                ReadyString(l, accent, now)
            }
            else -> if (q != null) {
                // what to play: the note large, the scale's degrees under it
                val tg = l.target
                if (q.targets.size == 1 && tg != null) {
                    // read as a sentence: Play (G) on the A string
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Say("Play", 26.sp, color = Soft, font = Heavy)
                        Spacer(Modifier.width(14.dp))
                        NoteBig(tg.name, accent, if (l.judge == Judge.Perfect || l.judge == Judge.Nice || l.judge == Judge.Great || l.judge == Judge.Good) l.judgeAt else 0L, if (l.wrong != null) l.wrongAt else 0L, now)
                        val where = q.prompt.substringAfter(tg.name, "").trim()
                        if (where.isNotEmpty()) { Spacer(Modifier.width(14.dp)); Say(where, 22.sp, color = Soft, font = Heavy) }
                    }
                } else {
                    Say(q.title + (q.key?.let { if (q.title.contains(it)) "" else " · $it" } ?: ""), 30.sp, font = Display, glow = accent)
                    // (while it listens the line at the foot says so: said twice before, round 16)
                    Say(q.prompt, 15.sp, color = Soft)
                    // (tighter: the hint under the neck was cut to a row of dots, round 13)
                    Spacer(Modifier.height(8.dp))
                    NoteRow(l, q, accent)
                }
                Spacer(Modifier.height(8.dp))
                // a wrong note, said kindly
                val w = l.wrong
                Box(Modifier.height(24.dp)) {
                    if (slip && w != null) Say("That was ${Theory.pcName(w.midi)}. " + if (!l.showMap && answerPlace(l, q) != null) "Now play this one." else "Try again.", 15.sp, color = Color(0xFFFF8FA8), font = Heavy)
                    else if (q.seconds > 0f && l.phase == NoteLesson.Phase.Play) Box(Modifier.width(220.dp).height(6.dp).offset(y = 9.dp).drawBehind { bar(l.clock, if (l.clock > 0.35f) accent else Pink) })
                    else if (l.phase == NoteLesson.Phase.Play && q.play.isNotEmpty()) Say("▲ hear it again", 12.sp, color = Faint)
                }
            }
        }
        Spacer(Modifier.weight(1f))
        // (a row of notes above it: the neck a little lower, so the line under it stays whole)
        if (q != null) Fretboard(l, q, accent, now, Modifier.fillMaxWidth().height(if (q.targets.size > 1) 176.dp else 182.dp))
        Spacer(Modifier.height(8.dp))
        val deaf = !l.demo && (!com.lumera.app.jam.Jam.live || com.lumera.app.jam.Jam.problem != null)
        Say(
            when {
                // (the card isn't heard: say so where the hint goes, in amber)
                deaf -> com.lumera.app.jam.Jam.problem?.let { "${it.title} · ${it.detail}" } ?: "Bass isn’t on · start it in Control Center"
                l.phase == NoteLesson.Phase.Ready && !l.demo -> "Pluck a string or press OK to start now"
                l.phase == NoteLesson.Phase.Listen -> "Playing the phrase · listen"
                // (a level played from memory shows the note's places once it is hit: said as that, or
                // the line seemed to change the rules, round 16)
                l.phase == NoteLesson.Phase.Between && l.game is Game.Fret -> "Every ${l.target?.name ?: "place"} on the neck, lit"
                l.showMap && l.question?.map != null -> "The neck shows where · play it on your bass"
                // (the answer is on the neck for a moment after a wrong note: say it in words too)
                slip && q != null && answerPlace(l, q) != null ->
                    answerPlace(l, q)!!.let { (s, f) -> "Here it is · ${if (f == 0) "open" else Theory.ordinal(f) + " fret"}, ${Theory.stringOf(s)} string" }
                else -> "From memory · play it on your bass"
            },
            14.sp,
            color = if (deaf) Amber else if (slip && !l.showMap) Mint else Soft,
            font = if (deaf || l.wrong != null) Heavy else Text,
            modifier = Modifier.underPill()
        )
    }
}

/**
 * Where the asked note is shown after a wrong one, played from memory: its place nearest the
 * wrong note's (the lowest place of that pitch, as the neck marks it), on the strings asked.
 * The asked note's own place sat far off, at the 10th fret of the E string, with an open D
 * beside the wrong E, round 13. Null when nothing is in view.
 */
private fun answerPlace(l: NoteLesson, q: Theory.Question): Pair<Int, Int>? {
    val tg = l.target ?: return null
    val frets = q.frets
    val ok = { s: Int -> q.strings.size != 1 || s == q.strings[0] }
    val own = tg.spot?.let { it.s to it.f }?.takeIf { it.second in frets }
    val w = l.wrong ?: return own
    val from = Neck.all.filter { s -> (w.midi - Theory.openOf(s)) in frets && ok(s) }
        .minByOrNull { w.midi - Theory.openOf(it) }?.let { it to (w.midi - Theory.openOf(it)) } ?: return own
    val places = Neck.all.filter(ok).flatMap { s -> frets.filter { f -> Theory.pc(Theory.openOf(s) + f) == tg.pc }.map { s to it } }
    return places.minByOrNull { (s, f) -> abs(f - from.second) + 1.5f * abs(s - from.first) } ?: own
}

/** A place on the neck: a round note, or a [root]'s rounded square (a touch smaller, the same weight to the eye). */
private fun DrawScope.place(root: Boolean, color: Color, r: Float, c: Offset, style: androidx.compose.ui.graphics.drawscope.DrawStyle = androidx.compose.ui.graphics.drawscope.Fill) {
    if (!root) drawCircle(color, r, c, style = style)
    else { val h = r * 0.93f; drawRoundRect(color, Offset(c.x - h, c.y - h), Size(h * 2f, h * 2f), CornerRadius(h * 0.42f), style = style) }
}

/** The note to play, large, with a ring that bursts when it is hit. */
@Composable
private fun NoteBig(name: String, accent: Color, hitAt: Long, wrongAt: Long, now: () -> Long) {
    Box(contentAlignment = Alignment.Center, modifier = Modifier.size(132.dp).graphicsLayer {
        // (a wrong note: it shakes its head once, no burst: rays flew round a miss, round 18)
        val w = (now() - wrongAt) / 1000f
        if (wrongAt > 0L && w in 0f..0.42f) translationX = 7.dp.toPx() * sin(w * 38f) * (1f - w / 0.42f)
    }.drawBehind {
        val t = (now() - hitAt) / 1000f
        val w = (now() - wrongAt) / 1000f
        if (wrongAt > 0L && w in 0f..0.9f) {
            drawCircle(Pink.copy(alpha = 0.22f * (1f - w / 0.9f)), size.minDimension * 0.42f)
            drawCircle(Pink.copy(alpha = 1f - w / 0.9f), size.minDimension * 0.42f + 5.dp.toPx(), style = Stroke(3.dp.toPx()))
        }
        drawCircle(accent.copy(alpha = 0.1f), size.minDimension * 0.42f)
        drawCircle(accent.copy(alpha = 0.55f), size.minDimension * 0.42f, style = Stroke(2.dp.toPx()))
        // (kept close round it: its rays ran through "Play" and the line above, critic round 19)
        if (hitAt > 0L && t in 0f..0.6f) burst(center, size.minDimension * 0.42f, t / 0.6f, accent, reach = 0.34f)
    }) {
        Say(name, 64.sp, font = Display, glow = accent)
    }
}

/** A ring and sparks flying out: the hit. [p] 0..1 through it. */
internal fun DrawScope.burst(c: Offset, r: Float, p: Float, color: Color, reach: Float = 1f) {
    val e = 1f - (1f - p) * (1f - p)
    drawCircle(color.copy(alpha = 0.7f * (1f - p)), r * (1f + 0.6f * reach * e), c, style = Stroke((6f * (1f - p) + 1f) * density))
    drawCircle(Color.White.copy(alpha = 0.5f * (1f - p)), r * (1f + 0.25f * reach * e), c, style = Stroke(2f * density))
    for (i in 0 until 14) {
        val a = i * (2 * PI / 14) + 0.3
        val d0 = r * (1f + 0.15f * reach * e)
        val d1 = r * (1f + 0.1f * reach + 0.9f * reach * e)
        val dir = Offset(cos(a).toFloat(), sin(a).toFloat())
        drawLine(
            (if (i % 2 == 0) color else Color.White).copy(alpha = 1f - p), c + dir * d0, c + dir * d1,
            strokeWidth = 3f * density * (1f - p) + 0.5f, cap = StrokeCap.Round
        )
    }
}

/** A scale's or a phrase's notes in a row: done ones lit, the next one ringed, the rest waiting. */
@Composable
private fun NoteRow(l: NoteLesson, q: Theory.Question, accent: Color) {
    val hideNames = l.skill.id == "echo" || l.skill.id == "ear"
    // (the phrase as it plays: each circle pulses with its own note, so the ear knows which one
    // it is hearing; the play list and the circles go one to one)
    val listening = l.phase == NoteLesson.Phase.Listen && q.play.size == q.targets.size
    var sounding by androidx.compose.runtime.remember(q) { androidx.compose.runtime.mutableIntStateOf(-1) }
    if (listening) LaunchedEffect(q, l.phaseAt) {
        val beat = 60_000f / l.bpm
        while (true) {
            withFrameMillis { }
            val b = (SystemClock.uptimeMillis() - l.phaseAt - 60) / beat
            sounding = q.play.indexOfFirst { b >= it.t && b < it.t + maxOf(it.dur, 0.5f) }
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        q.targets.forEachIndexed { i, tg ->
            val ringing = listening && i == sounding
            val done = i < l.t || (i == l.t && l.phase == NoteLesson.Phase.Between)
            val next = i == l.t && l.phase == NoteLesson.Phase.Play
            val lastDone = done && (i == l.t - 1 && l.phase != NoteLesson.Phase.Between || i == l.t && l.phase == NoteLesson.Phase.Between)
            val lit by animateFloatAsState(if (done) 1f else 0f, spring(dampingRatio = 0.5f, stiffness = 600f), label = "DojoNoteLit")
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    Modifier.size(52.dp).graphicsLayer { val s = 1f + 0.12f * lit * (1f - lit) * 4f; scaleX = s; scaleY = s }.drawBehind {
                        val r = size.minDimension / 2f
                        // (the same signs as the neck under it, round 10: the last played full, the
                        // older ones dim, the next in a broken ring, the rest an outline)
                        if (done) {
                            drawCircle(accent.copy(alpha = if (lastDone) 0.9f else 0.4f), r)
                            drawCircle(accent.copy(alpha = if (lastDone) 1f else 0.5f), r, style = Stroke(2.5f * density))
                        } else if (ringing) {
                            drawCircle(accent.copy(alpha = 0.32f), r)
                            drawCircle(accent, r, style = Stroke(3f * density))
                        } else if (next) {
                            // (white is the remote's place: the note asked is its skill's colour, a broken
                            // ring round a dark one, round 22)
                            drawCircle(lerp(accent, Color.White, 0.35f), r + 3.8f * density, style = Stroke(2.6f * density, pathEffect = dashes(r + 3.8f * density)))
                            drawCircle(Ink, r)
                            drawCircle(accent.copy(alpha = 0.3f), r)
                            drawCircle(lerp(accent, Color.White, 0.35f), r, style = Stroke(2.5f * density))
                        } else {
                            // (to come: the neck's own ring in the skill's colour)
                            drawCircle(accent.copy(alpha = 0.16f), r)
                            drawCircle(accent.copy(alpha = 0.75f), r, style = Stroke(2f * density))
                        }
                    },
                    contentAlignment = Alignment.Center
                ) {
                    val text = when {
                        done || !hideNames -> tg.name
                        else -> "?"
                    }
                    Say(text, 20.sp, font = Heavy, color = if (lastDone) Ink else if (next) Color.White else if (done) Color.White.copy(alpha = 0.85f) else Color.White.copy(alpha = 0.85f))
                }
                Spacer(Modifier.height(4.dp))
                // (an ear drill's degrees would give the answer away: said once the note is played)
                Say(if (hideNames && !done) "" else tg.label ?: "", 11.sp, color = if (done) accent else Faint, font = Heavy)
            }
            // (larger: "whole"/"half" at 10 sp grey were hard to read from the sofa, round 15)
            if (q.gaps != null && i < q.gaps.size) Say(q.gaps[i], 12.sp, color = Soft, modifier = Modifier.padding(bottom = 18.dp))
        }
    }
}

/**
 * The frets drawn: while the map shows a scale's or a chord's shape, just that shape with a fret of
 * room each side (nine frets for a shape four wide left half the neck empty, round 17).
 */
private fun viewOf(l: NoteLesson, q: Theory.Question): IntRange {
    val map = q.map?.filterNotNull() ?: return q.frets
    if (!l.showMap || q.targets.size < 2 || map.isEmpty()) return q.frets
    val lo = maxOf(q.frets.first, map.minOf { it.f } - 1)
    val hi = minOf(q.frets.last, map.maxOf { it.f } + 1)
    return if (hi - lo >= 5) lo..hi else lo..minOf(q.frets.last, lo + 5)
}

/**
 * The neck as a player sees it (the G string on top, the E string at the bottom): frets, the
 * inlays, where the notes are while learning, the next one asked ringed, what was played lit,
 * and a wrong note shown where it was.
 */
private val NUMBERS = 20.dp

/** The broken ring round what is asked for: ten pieces round a ring of radius [r]. */
private fun dashes(r: Float): androidx.compose.ui.graphics.PathEffect { val p = (2 * PI * r / 10).toFloat(); return androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(p * 0.62f, p * 0.38f)) }

@Composable
private fun Fretboard(l: NoteLesson, q: Theory.Question, accent: Color, now: () -> Long, modifier: Modifier) {
    val frets = viewOf(l, q)
    val still = com.lumera.app.os.OsAccess.still
    val body = remember { androidx.compose.ui.graphics.Path() }
    val core = remember { androidx.compose.ui.graphics.Path() }
    val words = androidx.compose.ui.text.rememberTextMeasurer()
    val laid = remember { HashMap<String, androidx.compose.ui.text.TextLayoutResult>() }
    val board = com.lumera.app.jam.MyAxe.bass.board
    // (under a note, so the string never runs through its letter)
    val under = lerp(board.foot, Color.Black, 0.25f)
    val inlay = board.inlay.copy(alpha = 0.34f)
    Box(modifier) {
    NeckWood(frets, Neck.all.toList(), 12.dp, Modifier.matchParentSize()) { s ->
        // (the same measures as the notes' below)
        val top = 22.dp.toPx()
        val foot = s.height - NUMBERS.toPx() - 20.dp.toPx()
        WoodPlace(Rect(42.dp.toPx(), 0f, s.width - 8.dp.toPx(), foot + 20.dp.toPx()), (foot - top) / (Neck.count - 1f)) { foot - (it - Neck.low) * (foot - top) / (Neck.count - 1f) }
    }
    Canvas(Modifier.matchParentSize()) {
        val n = frets.last - frets.first + 1
        val left = 42.dp.toPx()
        val right = size.width - 8.dp.toPx()
        // (equal margins above the G string and under the E string: the E sat on the wood's edge
        // and its markers hung over it, round 12)
        val top = 22.dp.toPx()
        val bottom = size.height - NUMBERS.toPx() - 20.dp.toPx()
        val fw = (right - left) / n
        // (fewer frets drawn: larger notes on them)
        val nr = (if (Neck.low < 0) 13.dp else if (n <= 7) 16.dp else 14.dp).toPx()
        fun x(f: Int) = left + (f - frets.first + 0.5f) * fw
        val rows = Neck.count
        val low = Neck.low
        fun y(s: Int) = bottom - (s - low) * (bottom - top) / (rows - 1f)
        // inlays (not under a wrong note's rings or the answer: the rings ran into the dots, round 13)
        val w0 = l.wrong
        // (only a dot a ring really touches: the middle dots sit between the D and A strings, the
        // 12th's between G and D and between A and E; a whole fret's dot went for a ring on the E
        // string far from it, round 14)
        val busy: Set<Pair<Int, Int>> = (if (w0 != null && now() - l.wrongAt < l.wrongMs) {
            (Neck.all.map { it to (w0.midi - Theory.openOf(it)) } + listOfNotNull(if (!l.showMap) answerPlace(l, q) else null)).toSet()
        } else emptySet()) +
            // (and under a pattern's map, whose rings are see-through: slivers of the dots showed
            // between a scale's notes, round 15)
            (if (l.showMap) q.map?.filterNotNull()?.map { it.s to it.f }.orEmpty() else emptyList()) +
            // (and a note already played there)
            l.played.flatMap { m -> Neck.all.map { it to (m - Theory.openOf(it)) } }
        fun touched(f: Int, strings: List<Int>) = strings.any { (it to f) in busy }
        for (f in frets) if (f in setOf(3, 5, 7, 9) && !touched(f, if (rows == 5) listOf(1) else listOf(1, 2))) drawCircle(inlay, 6.dp.toPx(), Offset(x(f), (top + bottom) / 2))
        // (the 12th's two dots between the strings, as on a bass: between G and D, between A and E)
        if (12 in frets) {
            if (!touched(12, listOf(2, 3))) drawCircle(inlay, 6.dp.toPx(), Offset(x(12), top + (bottom - top) / (2f * (rows - 1))))
            if (!touched(12, listOf(low, low + 1))) drawCircle(inlay, 6.dp.toPx(), Offset(x(12), bottom - (bottom - top) / (2f * (rows - 1))))
        }
        // frets (the nut thicker)
        for (f in frets.first..frets.last + 1) {
            val fx = left + (f - frets.first) * fw
            val nut = f == 1 && frets.first == 0
            if (f == 0 || (f == frets.first && f > 0) || f > frets.first) drawLine(Color.White.copy(alpha = if (nut) 0.5f else 0.18f), Offset(fx, top - 8.dp.toPx()), Offset(fx, bottom + 8.dp.toPx()), if (nut) 4.dp.toPx() else 1.5.dp.toPx())
        }
        // strings, thicker to the low E; the strings asked about brighter
        for (s in Neck.all) {
            val on = s in q.strings || q.strings.size > 3
            // (the player's own string: plucked, it swings from the fret they hold to the bridge, as
            // wide as they played it; a wrong one buzzes red and dies at once. The phrase the Dojo
            // plays trembles in all four: heard, never shown where)
            val thick = (3.2f - s * 0.55f).dp.toPx()
            val sw = l.swing?.takeIf { it.string == s }
            val since = if (sw != null) (now() - sw.at) / 1000f else 99f
            val col = if (sw?.right == false) Color(0xFFFF4D6A) else accent
            val loud = if (sw != null) ((sw.db + 42f) / 30f).coerceIn(0.45f, 1f) else 0f
            var wide = if (sw != null && since >= 0f) 13.dp.toPx() * loud * kotlin.math.exp(-since * if (sw.right) 1.8f else 6f) else 0f
            val phrase = l.phase == NoteLesson.Phase.Listen
            // (a new question: the last note's string goes dark at once, lit it was a hint at the next)
            if (sw != null && sw.at < l.phaseAt && l.phase == NoteLesson.Phase.Play) wide *= kotlin.math.exp(-(now() - l.phaseAt).coerceAtLeast(0L) / 35f)
            if (phrase && wide < 1f) wide = 2.2.dp.toPx() * (0.75f + 0.25f * sin(now() / 330.0 + s).toFloat())
            val from = if (phrase || sw == null || sw.fret < frets.first) left else (left + (sw.fret - frets.first + 1) * fw).coerceAtMost(right - fw)
            if (wide > 0.6f && !still) {
                // (a light round it as it rings: from the sofa the thin wave alone was faint, round 17)
                if (!phrase) drawLine(col.copy(alpha = (0.30f * wide / 13.dp.toPx()).coerceAtMost(0.30f)), Offset(from, y(s)), Offset(right, y(s)), wide * 1.5f, StrokeCap.Round)
                drawLine(Color.White.copy(alpha = if (on) 0.55f else 0.2f), Offset(left - 4.dp.toPx(), y(s)), Offset(from, y(s)), thick)
                swing(Offset(from, y(s)), Offset(right, y(s)), wide, (now() % 100_000L) / 1000f * 6.283f * (9f + s * 1.5f), col, thick, if (phrase) 0.55f else 1f, body, core)
            } else {
                if (wide > 0.6f) drawLine(col.copy(alpha = 0.5f), Offset(from, y(s)), Offset(right, y(s)), thick * 3f)
                drawLine(Color.White.copy(alpha = if (on) 0.55f else 0.2f), Offset(left - 4.dp.toPx(), y(s)), Offset(right, y(s)), thick)
            }
            // its name at the head, as on the corner card: which line is the E
            val nm = Theory.letterOf(s)
            val tl = laid.getOrPut("s$nm$on") { words.measure(nm, TextStyle(color = if (on) Color.White else Faint, fontSize = 14.sp, fontFamily = Heavy)) }
            drawText(tl, topLeft = Offset(left - 14.dp.toPx() - tl.size.width, y(s) - tl.size.height / 2f))
        }
        // fret numbers
        // (drawn by the column under it)
        // the map while learning
        // the map: each place with its note's name, the root's places filled
        val map = q.map
        val rootPc = q.targets.firstOrNull()?.pc
        if (l.showMap && map != null) for ((i, sp) in map.withIndex()) {
            if (sp == null || sp.f !in frets) continue
            val c = Offset(x(sp.f), y(sp.s))
            // (each place its own state, by its step in the pattern, never by its note: played (the
            // last one full, the older ones dim), to come (an outline), the root's places a thicker
            // ring; a root still to come is not filled, or it read as played, round 9)
            val doneHere = q.targets.size > 1 && i < l.t
            val lastDone = doneHere && i == l.t - 1
            val root = q.targets.size > 1 && Theory.pc(sp.midi) == rootPc
            // (the wood first: the string ran through the letter as a strike, round 16)
            // (the root its own shape, as chord charts have it: a thicker ring was hardly seen, round 63)
            place(root, under, nr, c)
            place(root, accent.copy(alpha = if (doneHere) (if (lastDone) 0.9f else 0.4f) else if (root) 0.34f else 0.16f), nr, c)
            // (one note alone is what is asked for: a broken ring, as the root under a record has)
            place(root, accent.copy(alpha = if (doneHere && !lastDone) 0.5f else 1f), nr, c, if (q.targets.size == 1) Stroke(2.2.dp.toPx(), pathEffect = dashes(nr)) else Stroke((if (root) 2.6f else 2f).dp.toPx()))
            val name = q.targets.getOrNull(i)?.name ?: sp.name
            val tl = laid.getOrPut(name) { words.measure(name, TextStyle(color = Color.White, fontSize = 13.sp, fontFamily = Heavy)) }
            drawText(tl, topLeft = Offset(c.x - tl.size.width / 2f, c.y - tl.size.height / 2f), color = if (lastDone) Ink else Color.White, alpha = if (doneHere && !lastDone) 0.6f else 1f)
        }
        // the next note, ringed and breathing, when its place is known and shown
        val tg = l.target
        val sp = tg?.spot
        val breathe = 0.5f + 0.5f * sin(now() / 260.0).toFloat()
        if (l.showMap && sp != null && sp.f in frets && l.phase == NoteLesson.Phase.Play) {
            val c = Offset(x(sp.f), y(sp.s))
            val root = map != null && q.targets.size > 1 && tg.pc == rootPc
            val out = nr + (4f + 2.5f * breathe).dp.toPx()
            place(root, lerp(accent, Color.White, 0.35f).copy(alpha = 0.6f + 0.4f * breathe), out, c, Stroke(3.dp.toPx(), pathEffect = dashes(out)))
            // (the note asked now in a broken ring that breathes, as the row above marks it; a played
            // note is filled with the colour, the earlier ones dim; white is the remote's, round 22)
            if (map != null && q.targets.size > 1) {
                place(root, Ink, nr, c)
                place(root, accent.copy(alpha = 0.3f), nr, c)
                place(root, lerp(accent, Color.White, 0.35f), nr, c, Stroke(2.5.dp.toPx()))
                val nm = tg?.name.orEmpty()
                val tl = laid.getOrPut("t$nm") { words.measure(nm, TextStyle(color = Color.White, fontSize = 13.sp, fontFamily = Heavy)) }
                drawText(tl, topLeft = Offset(c.x - tl.size.width / 2f, c.y - tl.size.height / 2f))
            }
        }
        // the player's own best run, a pale dot over the note it had come to by now
        if (l.showMap && map != null && q.targets.size > 1 && l.phase == NoteLesson.Phase.Play) {
            val g = l.ghostNote
            val at = if (g > l.t) map.getOrNull(g) else null
            if (at != null && at.f in frets) {
                val c = Offset(x(at.f), y(at.s) - nr - 5.dp.toPx())
                drawCircle(Color.White.copy(alpha = 0.22f), 7.dp.toPx(), c)
                drawCircle(Color.White.copy(alpha = 0.85f), 3.6.dp.toPx(), c)
            }
        }
        // what was played right: lit where that exact note sits in view, bursting as it lands
        val t = (now() - l.judgeAt) / 1000f
        var hitAt: Offset? = null
        for ((i, m) in l.played.withIndex()) {
            // (where the map has that very note, only there: a second place for it read as a slip)
            val mapped = map?.filterNotNull()?.filter { it.midi == m && it.f in frets }.orEmpty()
            val places = Neck.all.mapNotNull { s ->
                val f = m - Theory.openOf(s)
                if (f !in frets || (q.strings.size == 1 && s != q.strings[0])) null
                else if (mapped.isNotEmpty() && mapped.none { it.s == s && it.f == f }) null
                else s to f
            }
            if (places.isEmpty()) continue
            // (over a pattern's map the map's places say what was played; only its burst and the word here)
            val overMap = l.showMap && map != null && q.targets.size > 1
            // (the pitch says the note, not the string: one place lit, where it was asked or else
            // the lowest on the neck; the same note's other places a faint ring, there too)
            val one = places.firstOrNull { (s, f) -> sp != null && sp.s == s && sp.f == f } ?: places.minBy { it.second }
            val last = i == l.played.lastIndex
            val a = if (last) 1f else 0.4f
            for ((s, f) in places) {
                val c = Offset(x(f), y(s))
                if (overMap) {
                    if (last && (s to f) == one) { if (t in 0f..0.55f) burst(c, 15.dp.toPx(), t / 0.55f, accent); hitAt = c }
                    continue
                }
                if ((s to f) != one) {
                    if (last) drawCircle(accent.copy(alpha = 0.45f), nr, c, style = Stroke(1.5.dp.toPx()))
                    continue
                }
                // (lit, and still named: a played scale's notes kept their letters)
                // (the wood first, and a white letter on an older one: dark on brown, the string
                // through it, it could not be read, round 18)
                drawCircle(under, nr, c)
                drawCircle(accent.copy(alpha = a), nr, c)
                drawCircle(accent.copy(alpha = if (last) 1f else 0.6f), nr, c, style = Stroke(2.dp.toPx()))
                val nm = q.targets.firstOrNull { it.midi == m }?.name ?: Theory.pcName(m)
                val tl = laid.getOrPut("p$nm$last") { words.measure(nm, TextStyle(color = if (last) Ink else Color.White.copy(alpha = 0.92f), fontSize = 13.sp, fontFamily = Heavy)) }
                drawText(tl, topLeft = Offset(c.x - tl.size.width / 2f, c.y - tl.size.height / 2f))
                if (last && t in 0f..0.55f) burst(c, 15.dp.toPx(), t / 0.55f, accent)
                if (last) hitAt = c
            }
        }
        // the right note's word, over the note just played: where the eyes are
        val j = l.judge
        val hc = hitAt
        if (hc != null && (j == Judge.Perfect || j == Judge.Nice || j == Judge.Great) && t in 0f..1.05f) {
            val tl = laid.getOrPut("j${j.name}") { words.measure(j.word, TextStyle(color = j.color, fontSize = 18.sp, fontFamily = Display, shadow = androidx.compose.ui.graphics.Shadow(j.color.copy(alpha = 0.8f), Offset.Zero, 18f))) }
            val pop = if (t < 0.12f) 0.85f + 1.25f * t else 1f
            val a = if (t < 0.7f) 1f else (1f - (t - 0.7f) / 0.35f).coerceIn(0f, 1f)
            val x = (hc.x - tl.size.width / 2f).coerceIn(0f, size.width - tl.size.width)
            // (right over the note it scores, on a dark pill of its own so the string under it never
            // runs through the word; it rises a little as it fades)
            // (above the neck at the note's fret, a fine line down to the note: between the strings
            // it covered the notes there, round 9; far above with nothing tying it, round 7)
            // (its foot just clear of the G string's notes, a small point down at the fret: room
            // for it under the row of notes above the neck)
            val y = top - 15.dp.toPx() - tl.size.height - 2.dp.toPx() * t
            withTransform({ scale(pop, pop, Offset(hc.x, y + tl.size.height / 2f)) }) {
                val tip = androidx.compose.ui.graphics.Path().apply {
                    moveTo(hc.x - 5.dp.toPx(), y + tl.size.height - 0.5f); lineTo(hc.x + 5.dp.toPx(), y + tl.size.height - 0.5f)
                    lineTo(hc.x, y + tl.size.height + 5.dp.toPx()); close()
                }
                drawPath(tip, j.color.copy(alpha = 0.8f * a))
                val padX = 10.dp.toPx()
                val pill = Size(tl.size.width + 2 * padX, tl.size.height.toFloat())
                drawRoundRect(Color.Black.copy(alpha = 0.78f * a), Offset(x - padX, y), pill, CornerRadius(pill.height / 2f))
                drawRoundRect(j.color.copy(alpha = 0.55f * a), Offset(x - padX, y), pill, CornerRadius(pill.height / 2f), style = Stroke(1.5.dp.toPx()))
                drawText(tl, topLeft = Offset(x, y), alpha = a)
            }
        }
        // a wrong note: a red ring where it was, fading
        val w = l.wrong
        val wt = (now() - l.wrongAt) / 1000f
        val wd = l.wrongMs / 1000f
        if (w != null && wt < wd) {
            // (the pitch says the note, not the string: one place marked, the lowest on the neck,
            // its other places faint rings)
            val wPlaces = Neck.all.filter { s -> (w.midi - Theory.openOf(s)) in frets && (q.strings.size != 1 || s == q.strings[0]) }
            val wOne = wPlaces.minByOrNull { w.midi - Theory.openOf(it) }
            for (s in Neck.all) {
                val f = w.midi - Theory.openOf(s)
                if (f !in frets) continue
                if (q.strings.size == 1 && s != q.strings[0]) continue
                if (s != wOne) { drawCircle(Color(0xFFFF4D6A).copy(alpha = 0.6f * (1f - wt / wd)), 15.dp.toPx(), Offset(x(f), y(s)), style = Stroke(2.5.dp.toPx())); continue }
                // (solid, larger: read from the sofa; full until the last third of its time, then fading)
                val hold = ((1f - wt / wd) / 0.35f).coerceIn(0f, 1f)
                drawCircle(Color(0xFFE5243B).copy(alpha = hold), 17.dp.toPx(), Offset(x(f), y(s)))
                // (the note that was played, named in its ring: "that was E" said on the neck too)
                val wn = Theory.pcName(w.midi)
                val wl = laid.getOrPut("w$wn") { words.measure(wn, TextStyle(color = Color.White, fontSize = 14.sp, fontFamily = Heavy)) }
                drawText(wl, topLeft = Offset(x(f) - wl.size.width / 2f, y(s) - wl.size.height / 2f), alpha = hold)
            }
            // (played from memory: where the asked note is, nearest the slip, shown for that moment)
            val at = if (!l.showMap) answerPlace(l, q) else null
            if (at != null) {
                val c = Offset(x(at.second), y(at.first))
                // (solid as the wrong note's disc is, then fading in the last third: it faded all
                // the way and read as a see-through disc with a grey letter, round 13)
                val ah = ((1f - wt / wd) / 0.35f).coerceIn(0f, 1f)
                drawCircle(Mint.copy(alpha = 0.3f * ah), 21.dp.toPx(), c)
                // (a deep green under a white letter: a dark letter on mint read poorly, round 12)
                drawCircle(Color(0xFF188A4C).copy(alpha = ah), 17.dp.toPx(), c)
                drawCircle(Mint.copy(alpha = ah), 17.dp.toPx(), c, style = Stroke(2.dp.toPx()))
                // (and its name in it, so the moment teaches the place)
                val nm = l.target?.name.orEmpty()
                if (nm.isNotEmpty()) {
                    val tl = laid.getOrPut("m$nm") { words.measure(nm, TextStyle(color = Color.White, fontSize = 15.sp, fontFamily = Heavy)) }
                    drawText(tl, topLeft = Offset(c.x - tl.size.width / 2f, c.y - tl.size.height / 2f), alpha = ah)
                }
            }
        }
    }
    // (on a strip of their own under the wood: at its top edge the notes lay over them, round 66)
    Row(Modifier.align(Alignment.BottomStart).height(NUMBERS).fillMaxWidth().padding(start = 42.dp, end = 8.dp), verticalAlignment = Alignment.Bottom) {
        for (f in frets) Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
            Say("$f", 12.sp, color = if (f in setOf(3, 5, 7, 9, 12)) Soft else Faint, font = Heavy)
        }
    }
    }
}

// ==================================================================== grooves

@Composable
private fun GrooveLessonUi(l: GrooveLesson) {
    val accent = l.skill.color
    // (the beat as a whole number here, its fraction read where it is drawn: sixty rebuilds of the
    // page a second for as long as a groove played)
    val beat by remember(l) { derivedStateOf { if (l.beatNow < 0f) -1 else l.beatNow.toInt() } }
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        // (tighter above, so the beat row sits higher and the verdict has its own line under it:
        // "PERFECT" beside "BEAT 1 2 3 4" read as one phrase, round 14)
        // (root grooves a little higher still: the neck stands between the beat and the lane)
        Spacer(Modifier.height(if (l.chart != null) 6.dp else 20.dp))
        // the count-in, then the bar and beat
        val counting = beat < 4
        val beatInBar = if (beat >= 0) beat % 4 + 1 else 0
        Box(Modifier.height(96.dp), contentAlignment = Alignment.Center) {
            if (l.waiting && (!l.started || l.lost)) Column(horizontalAlignment = Alignment.CenterHorizontally) {
                // the engine isn't playing: what is wrong, and what to do
                val p = com.lumera.app.jam.Jam.problem
                Say(p?.title ?: "Waiting for the bass…", 30.sp, font = Display, color = Amber)
                Spacer(Modifier.height(6.dp))
                Say(p?.detail ?: "Plug the sound card in, or start Bass in Control Center", 15.sp, color = Soft)
            }
            else if (!l.started) Say("Ready…", 40.sp, font = Display, color = Soft)
            else if (counting) {
                Box(Modifier.graphicsLayer { val pulse = beatLeft(l.beatNow); val s = 1f + 0.35f * pulse * pulse; scaleX = s; scaleY = s }) {
                    // (counting up, with the beat dots under it: 1 2 3 4, the first dot with the 1)
                    Say("${beat.coerceAtLeast(0) + 1}", 76.sp, font = Display, glow = accent)
                }
            } else {
                val bar = (beat - 4) / 4 + 1
                val chord = l.chart?.getOrNull(bar - 1)
                if (chord != null) {
                    Row(verticalAlignment = Alignment.Bottom) {
                        Say(chord.name, 64.sp, font = Display, glow = accent)
                        l.chart?.getOrNull(bar)?.let { Say("   then ${it.name}", 18.sp, color = Faint, font = Heavy, modifier = Modifier.padding(bottom = 14.dp)) }
                    }
                // (the beat itself, landing with the click: the bar is in the line above, round 17)
                } else Box(Modifier.graphicsLayer { val k = beatLeft(l.beatNow); val z = 1f + 0.18f * k * k * k; scaleX = z; scaleY = z; alpha = 0.4f + 0.6f * k * k; compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.ModulateAlpha }) {
                    Say("$beatInBar", 72.sp, font = Display, color = if (beatInBar == 1) lerp(accent, Color.White, 0.35f) else Color.White, glow = if (beatInBar == 1) accent else null)
                }
            }
        }
        // the four beats of the bar, lighting with the click
        // (named BEAT: "Bar 4 of 4" over a lit 3 read as a mistake, round 13; the same word, unseen,
        // on the other side keeps the dots in the middle)
        // (under a chord only: where the large number is the beat, and under the count-in, they said it twice)
        if (counting || l.chart == null) Box(Modifier.height(24.dp), contentAlignment = Alignment.Center) {
            if (counting && l.started) Say("COUNT IN", 11.sp, color = Soft, font = Heavy, spacing = 3.sp)
        } else Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Say("BEAT", 10.sp, color = Faint, font = Heavy, spacing = 2.sp)
            for (i in 1..4) {
                val on = beatInBar == i
                // (each beat numbered: unnumbered dots under "Bar 2 of 4" read as the bars)
                Box(Modifier.size(24.dp).drawBehind {
                    // (the beat now plainly lit all through it, not only as it lands)
                    // (lit in the skill's own colour all through the beat, brighter as it lands)
                    val frac = if (on) beatLeft(l.beatNow) else 0f
                    drawCircle(if (on) lerp(accent, Color.White, 0.35f * frac) else Color.White.copy(alpha = 0.12f), size.minDimension / 2 * (1f + 0.2f * frac))
                }, contentAlignment = Alignment.Center) {
                    Say("$i", 12.sp, font = Heavy, color = if (on) Ink else Faint)
                }
            }
            // (hidden as a layer: a transparent colour still drew the text's shadow, run 818)
            Say("BEAT", 10.sp, color = Faint, font = Heavy, spacing = 2.sp, modifier = Modifier.graphicsLayer { alpha = 0f })
        }
        Spacer(Modifier.weight(1f))
        // (the lane larger: the notes coming are what the eyes follow)
        Highway(l, accent, Modifier.fillMaxWidth().height(184.dp))
        Spacer(Modifier.height(26.dp))
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.underPill()) {
            Say("${l.bpm.roundToInt()} BPM", 13.sp, color = Soft, font = Heavy)
            Spacer(Modifier.width(18.dp))
            val m = l.meanMs
            val judged = l.hits.count { it.judge != null && it.judge != Judge.Miss }
            Say(
                // (said as the average: the word at the playhead says the last hit, round 10)
                if (judged < 3) (if (l.chart != null) "Play on the click · under each root: string · fret" else "Play on the click") else if (abs(m) < 6f) "On average right in the pocket" else if (m > 0) "Average ${m.roundToInt()} ms late" else "Average ${(-m).roundToInt()} ms early",
                13.sp, color = if (judged >= 3 && abs(m) < 12f) Mint else Soft, font = Heavy
            )
            if (l.leaking) {
                Spacer(Modifier.width(18.dp))
                Say("The adapter lets the click back in: it is left out", 12.sp, color = Amber)
            }
        }
    }
}

/**
 * The timeline: the hits coming from the right to the line where the click is now, judged as
 * they pass (each one bursting in its judgement's colour), the bar lines and the beats.
 */
@Composable
private fun Highway(l: GrooveLesson, accent: Color, modifier: Modifier) {
    val now = clockMs()
    // (root grooves: each note says what to play on it, the root's name)
    val words = androidx.compose.ui.text.rememberTextMeasurer()
    val laid = remember { HashMap<String, androidx.compose.ui.text.TextLayoutResult>() }
    Box(modifier) {
    // the judgement, right over the line the hits land on (where the eyes are)
    Box(Modifier.fillMaxWidth(if (l.chart != null) 0.34f else 0.44f).align(Alignment.TopStart)) {
        // (lifted clear of the playhead's top)
        // (and how far off it landed, under the word: where the eyes are, not the footer)
        val lastHit = l.hits.filter { it.judge == Judge.Perfect || it.judge == Judge.Great || it.judge == Judge.Good }.maxByOrNull { it.beat }
        val off = lastHit?.errMs?.roundToInt()
        // (the reward the largest thing on the screen at the moment it lands, round 12)
        JudgePop(l, Modifier.align(Alignment.TopCenter).offset(y = (-27).dp).height(36.dp), size = if (l.chart != null) 34.sp else 46.sp, subSize = if (l.chart != null) 15.sp else 18.sp,
            // (gone before the next note comes: it stood over one still to play, round 17)
            hold = 0.42f, sub = off?.let { if (abs(it) < 6) null else if (it > 0) "$it ms late" else "${-it} ms early" })
    }
    if (l.chart != null) RootNeck(l, accent, now, Modifier.width(326.dp).height(76.dp).align(Alignment.TopCenter).offset(x = (-13).dp, y = (-36).dp))
    Canvas(Modifier.matchParentSize()) {
        now()
        val b = l.beatNow
        val lineX = size.width * 0.22f
        // (wide enough that two eighths never touch: a note's disc is under half a beat)
        val perBeat = size.width * 0.16f
        val cy = size.height / 2f
        // (a lane of its own, dark enough that the floor's grid never runs through the notes)
        drawRoundRect(Night.copy(alpha = 0.93f), Offset(0f, cy - 44.dp.toPx()), Size(size.width, 88.dp.toPx()), CornerRadius(44.dp.toPx()))
        drawRoundRect(Color.White.copy(alpha = 0.06f), Offset(0f, cy - 44.dp.toPx()), Size(size.width, 88.dp.toPx()), CornerRadius(44.dp.toPx()))
        // everything on the lane fades out towards its round ends, and nothing is drawn past them
        val fadeW = 48.dp.toPx()
        fun edge(x: Float) = ((x - 12.dp.toPx()) / fadeW).coerceIn(0f, 1f) * ((size.width - 30.dp.toPx() - x) / (fadeW * 2f)).coerceIn(0f, 1f)
        clipRect(0f, -size.height, size.width, size.height * 2f) {
        // beats and bars
        val first = (b - lineX / perBeat).toInt() - 1
        val last = (b + (size.width - lineX) / perBeat).toInt() + 1
        for (k in first..last) {
            if (k < 0 || k > l.lastBeat) continue
            val x = lineX + (k - b) * perBeat
            val e = edge(x)
            if (e <= 0f) continue
            val barLine = k % 4 == 0
            drawLine(Color.White.copy(alpha = (if (barLine) 0.3f else 0.1f) * e), Offset(x, cy - (if (barLine) 50 else 34).dp.toPx()), Offset(x, cy + (if (barLine) 50 else 34).dp.toPx()), (if (barLine) 2f else 1f).dp.toPx())
        }
        // the line the hits land on
        // (from the lane's own top edge: it ran through the verdict's "on the beat" over it,
        // rounds 15 and 16)
        drawLine(accent.copy(alpha = 0.3f), Offset(lineX, cy - (if (l.chart != null) 34 else 39).dp.toPx()), Offset(lineX, cy + 64.dp.toPx()), 10.dp.toPx(), StrokeCap.Round)
        drawLine(Color.White, Offset(lineX, cy - (if (l.chart != null) 37 else 42).dp.toPx()), Offset(lineX, cy + 60.dp.toPx()), 3.dp.toPx(), StrokeCap.Round)
        // the hits
        for ((i, h) in l.hits.withIndex()) {
            val x = lineX + (h.beat - b) * perBeat
            val e = edge(x)
            if (e <= 0f) continue
            val j = h.judge
            val c = Offset(x, cy)
            // where the player's best run landed on this very note: a pale bead over it. Land closer
            // to the beat and it goes out
            val was = l.bestErr(i)
            if (was != null && (j == null || j == Judge.Miss || abs(h.errMs) > abs(was))) {
                val at = Offset(x + (was / (60_000f / l.bpm) * perBeat).coerceIn(-16.dp.toPx(), 16.dp.toPx()), cy - 33.dp.toPx())
                drawCircle(Color.White.copy(alpha = 0.18f * e), 6.dp.toPx(), at)
                drawCircle(Color.White.copy(alpha = 0.8f * e), 3.dp.toPx(), at)
                // (said once, over the first note while it counts in)
                if (i == 0 && b < h.beat - 0.4f) {
                    val tl = laid.getOrPut("best") { words.measure("your best", TextStyle(color = Color.White.copy(alpha = 0.8f), fontSize = 12.sp, fontFamily = Heavy)) }
                    drawText(tl, topLeft = Offset(at.x + 11.dp.toPx(), at.y - tl.size.height / 2f), alpha = e)
                }
            }
            when {
                j == null -> {
                    // (a groove's note carries its count, "1", "2", "&": the rhythm read, not guessed
                    // from the gaps; the notes between the beats a size smaller, round 16)
                    val count = if (l.chart == null) Theory.countOf(h.beat) else null
                    val onBeat = count == null || count[0].isDigit()
                    val nr = (if (onBeat) 22 else 18).dp.toPx()
                    // (the beat's line never through the letter in it)
                    drawCircle(Night.copy(alpha = e), nr, c)
                    drawCircle(accent.copy(alpha = (if (onBeat) 0.3f else 0.16f) * e), nr, c)
                    drawCircle(accent.copy(alpha = e), nr, c, style = Stroke((if (onBeat) 3f else 2.5f).dp.toPx()))
                    if (count != null) {
                        val t = laid.getOrPut("n$count") { words.measure(count, TextStyle(color = Color.White, fontSize = (if (onBeat) 18 else 15).sp, fontFamily = Heavy)) }
                        drawText(t, topLeft = Offset(c.x - t.size.width / 2f, c.y - t.size.height / 2f), alpha = e)
                    }
                    val name = h.label?.takeIf { l.chart != null && it.isNotEmpty() }
                    if (name != null) {
                        val t = laid.getOrPut(name) { words.measure(name, TextStyle(color = Color.White, fontSize = 18.sp, fontFamily = Heavy)) }
                        drawText(t, topLeft = Offset(c.x - t.size.width / 2f, c.y - t.size.height / 2f), alpha = e)
                        // (and where to play it, under the note: its lowest place on the E or A
                        // string, "E · 3", as a chart tab says it, round 12)
                        val pc = h.pc
                        val sp = if (pc != null) Theory.spotsOf(pc, 0..7, listOf(0, 1)).minByOrNull { it.f } else null
                        if (sp != null) {
                            val tag = "${Theory.letterOf(sp.s)} · ${sp.f}"
                            // (larger and white: grey at 12 sp it was hard to read, round 13; the
                            // footer says once what it means)
                            val tt = laid.getOrPut("tag$tag") { words.measure(tag, TextStyle(color = Color.White.copy(alpha = 0.92f), fontSize = 15.sp, fontFamily = Heavy)) }
                            // (on a dark backing of its own, a little higher: the beat line ran
                            // through it, round 14)
                            val tagTop = c.y + 24.dp.toPx()
                            drawRoundRect(Night.copy(alpha = 0.92f * e), Offset(c.x - tt.size.width / 2f - 5.dp.toPx(), tagTop - 1.dp.toPx()), Size(tt.size.width + 10.dp.toPx(), tt.size.height + 2.dp.toPx()), CornerRadius(4.dp.toPx()))
                            drawText(tt, topLeft = Offset(c.x - tt.size.width / 2f, tagTop), alpha = e)
                        }
                    }
                }
                j == Judge.Miss -> drawCircle(Color.White.copy(alpha = 0.15f * e), 15.dp.toPx(), c, style = Stroke(2.dp.toPx()))
                else -> {
                    // where it was really played (the dot), against where it should have been (the
                    // faint ring with its tick): early lands left of the ring, late right
                    val off = h.errMs / (60_000f / l.bpm) * perBeat
                    val at = Offset(x + off, cy)
                    val sinceBeats = b - h.beat
                    // (over before the next eighth comes: its ring read as another note to play, round 16)
                    val p = (sinceBeats / 0.6f).coerceIn(0f, 1f)
                    // (the note scored: filled in its verdict's colour, plain against the ones to come)
                    drawCircle(j.color.copy(alpha = 0.3f * e), 22.dp.toPx(), c)
                    drawCircle(j.color.copy(alpha = 0.55f * e), 22.dp.toPx(), c, style = Stroke(2.dp.toPx()))
                    drawLine(Color.White.copy(alpha = 0.35f * e), Offset(x, cy - 30.dp.toPx()), Offset(x, cy - 24.dp.toPx()), 1.5f.dp.toPx(), StrokeCap.Round)
                    // (the burst stays where it landed, on the hit line: riding off with the note it
                    // went 180 px left of the verdict over the line, round 15)
                    if (p < 1f) burst(Offset(lineX + off, cy), 19.dp.toPx(), p, j.color.copy(alpha = e))
                    drawCircle(j.color.copy(alpha = e), 11.dp.toPx(), at)
                }
            }
        }
        }
    }
    }
    // (root grooves: no "Next" line under the lane: each coming note carries its name, and the
    // header says the chord after this one)
}

/** Where a lesson's neck lies in its picture: the board, how far apart its strings are, each one's height. */
private class WoodPlace(val board: Rect, val apart: Float, val y: (Int) -> Float)

/**
 * The wood under a lesson: the player's own neck, in shade, with the wear their hands have left on it
 * showing through. (Flat and the same whatever they owned, the page they spend their time on was
 * nobody's: round 21.) A picture of its own, drawn once.
 */
@Composable
private fun NeckWood(frets: IntRange, strings: List<Int>, corner: Dp, modifier: Modifier, place: androidx.compose.ui.unit.Density.(Size) -> WoodPlace) {
    val mine = com.lumera.app.jam.MyAxe
    val board = mine.bass.board
    val worn = mine.worn
    Spacer(modifier.graphicsLayer(compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen).drawWithCache {
        val at = place(size)
        val fw = at.board.width / (frets.last - frets.first + 1)
        val k = at.apart / 19f
        // (maple is pale: less of it, or the white notes on it lose their edge)
        val own = if (board == com.lumera.app.jam.AxeBoard.Maple) 0.16f else 0.30f
        val round = CornerRadius(corner.toPx())
        onDrawBehind {
            drawRoundRect(Brush.verticalGradient(listOf(lerp(board.top, board.real, own), lerp(board.foot, board.real, own * 0.7f)), at.board.top, at.board.bottom), at.board.topLeft, at.board.size, round)
            if (worn >= 0) clipRect(at.board.left, at.board.top, at.board.right, at.board.bottom) {
                for (s in strings) for (f in frets) {
                    val a = if (f == 0) 0f else mine.wornAt(false, s - Neck.low, f)
                    val x0 = at.board.left + (f - frets.first) * fw
                    if (a > 0f) rubbed(s * 7919L + f * 104729L + 17L, x0 / k, (x0 + fw) / k, a, board.worn, board.rub, k, 0.5f) { at.y(s) / k }
                }
            }
            // (its grain, along the neck: a flat colour was a panel, not a board)
            for (i in 0 until 9) {
                val y = at.board.top + at.board.height * (i + 0.6f) / 9.4f
                drawLine(Color.White.copy(alpha = if (i % 3 == 0) 0.030f else 0.018f), Offset(at.board.left + 10.dp.toPx() + (i * 37 % 60).dp.toPx(), y), Offset(at.board.right - 10.dp.toPx() - (i * 53 % 80).dp.toPx(), y + (i % 3 - 1).dp.toPx()), 1.dp.toPx())
            }
        }
    })
}

/**
 * Root grooves: where the hand goes next, and when. The two low strings of the neck; the next root
 * ringed, and a light running along to it from the last one played, there exactly on its beat. The
 * one just played keeps its verdict's colour.
 */
@Composable
private fun RootNeck(l: GrooveLesson, accent: Color, now: () -> Long, modifier: Modifier) {
    val words = androidx.compose.ui.text.rememberTextMeasurer()
    val laid = remember { HashMap<String, androidx.compose.ui.text.TextLayoutResult>() }
    val still = com.lumera.app.os.OsAccess.still
    val board = com.lumera.app.jam.MyAxe.bass.board
    val spots = remember(l) { l.hits.map { h -> h.pc?.let { pc -> Theory.spotsOf(pc, 0..7, listOf(0, 1)).minByOrNull { it.f } } } }
    Box(modifier) {
    NeckWood(0..7, listOf(0, 1), 10.dp, Modifier.matchParentSize()) { s -> WoodPlace(Rect(26.dp.toPx(), 0f, s.width, 58.dp.toPx()), 26.dp.toPx()) { if (it == 1) 16.dp.toPx() else 42.dp.toPx() } }
    Canvas(Modifier.matchParentSize()) {
        now()
        val b = l.beatNow
        val left = 26.dp.toPx()
        val fw = (size.width - left) / 8f
        val yA = 16.dp.toPx()
        val yE = 42.dp.toPx()
        fun at(i: Int): Offset? = spots.getOrNull(i)?.let { Offset(left + (it.f + 0.5f) * fw, if (it.s == 1) yA else yE) }
        fun word(t: String, sp: Int, c: Color, x: Float, y: Float) {
            val tl = laid.getOrPut("$t$sp${c.value}") { words.measure(t, TextStyle(color = c, fontSize = sp.sp, fontFamily = Heavy)) }
            drawText(tl, topLeft = Offset(x - tl.size.width / 2f, y - tl.size.height / 2f))
        }
        for (f in intArrayOf(3, 5, 7)) drawCircle(board.inlay.copy(alpha = 0.30f), 4.5.dp.toPx(), Offset(left + (f + 0.5f) * fw, (yA + yE) / 2f))
        for (f in 1..7) drawLine(Color.White.copy(alpha = if (f == 1) 0.5f else 0.16f), Offset(left + f * fw, 3.dp.toPx()), Offset(left + f * fw, yE + 13.dp.toPx()), (if (f == 1) 3f else 1.2f).dp.toPx())
        drawLine(Color.White.copy(alpha = 0.45f), Offset(left, yA), Offset(size.width, yA), 2.2.dp.toPx())
        drawLine(Color.White.copy(alpha = 0.45f), Offset(left, yE), Offset(size.width, yE), 2.8.dp.toPx())
        word("A", 13, Color.White, left - 13.dp.toPx(), yA)
        word(Theory.letterOf(0), 13, Color.White, left - 13.dp.toPx(), yE)
        for (f in intArrayOf(0, 3, 5, 7)) word("$f", 11, Soft, left + (f + 0.5f) * fw, yE + 25.dp.toPx())
        val next = l.hits.indexOfFirst { it.judge == null && it.beat > b - 0.25f }
        val done = if (next < 0) l.hits.lastIndex else next - 1
        val r = 11.dp.toPx()
        val from = if (done >= 0) at(done) else null
        val to = if (next >= 0) at(next) else null
        fun last() {
            // the one just played, in its verdict's colour
            if (from != null) {
                val j = l.hits[done].judge
                val c = if (j == null || j == Judge.Miss || j == Judge.Wrong) Color.White.copy(alpha = 0.3f) else j.color
                val age = (b - l.hits[done].beat).coerceAtLeast(0f)
                if (from != to) {
                    drawCircle(Color(0xFF101829), r, from)
                    drawCircle(c.copy(alpha = c.alpha * 0.35f), r, from)
                    drawCircle(c, r, from, style = Stroke(2.dp.toPx()))
                    l.hits[done].label?.takeIf { it.isNotEmpty() }?.let { word(it, 13, Color.White.copy(alpha = 0.8f), from.x, from.y) }
                }
                if (j != null && j != Judge.Miss && j != Judge.Wrong && age < 0.8f) burst(from, r, age / 0.8f, j.color)
            }
        }
        if (to == null) last()
        if (to != null) {
            val h = l.hits[next]
            val start = if (done >= 0) l.hits[done].beat else h.beat - 2f
            val u = ((b - start) / (h.beat - start).coerceAtLeast(0.25f)).coerceIn(0f, 1f)
            // (its light first, under the two notes: over them it hid the very letter to play)
            // the light on its way there (the same root again: it swings out along the string and home)
            if (!still && u < 1f) {
                val a = from ?: Offset(left, to.y)
                fun light(k: Float): Offset {
                    val e = k * k * (3f - 2f * k)
                    return if (a == to) Offset(to.x + fw * 1.6f * sin(PI.toFloat() * k), to.y)
                    else Offset(a.x + (to.x - a.x) * e, a.y + (to.y - a.y) * ((e - 0.2f) / 0.6f).coerceIn(0f, 1f))
                }
                for (i in 7 downTo 0) {
                    val k = u - i * 0.022f
                    if (k < 0f) continue
                    drawCircle(lerp(accent, Color.White, 1f - i / 8f).copy(alpha = 0.75f * (1f - i / 8f)), (6f - i * 0.5f).dp.toPx(), light(k))
                }
                drawCircle(accent.copy(alpha = 0.3f), 12.dp.toPx(), light(u))
            }
            last()
            // the ring closes on the place as the beat comes
            drawCircle(Color(0xFF101829), r, to)
            drawCircle(accent.copy(alpha = 0.22f + 0.4f * u), r, to)
            // (asked for: a broken ring, here as everywhere)
            drawCircle(accent, r, to, style = Stroke(2.5.dp.toPx(), pathEffect = dashes(r)))
            drawCircle(accent.copy(alpha = 0.6f * u), r + 12.dp.toPx() * (1f - u), to, style = Stroke(1.5.dp.toPx()))
            h.label?.takeIf { it.isNotEmpty() }?.let { word(it, 13, Color.White, to.x, to.y) }
        }
    }
    }
}

// ==================================================================== results

@Composable
private fun ResultsCard(lesson: Lesson, r: DojoProgress.Result) {
    val choices = DojoNav.resultChoices(lesson, r)
    LetRingLoop(r, choices.size, { DojoNav.resultFocus = it }) { i -> choices.getOrNull(i)?.second?.invoke() }
    val accent = lesson.skill.color
    val enter = remember { Animatable(0f) }
    LaunchedEffect(r) {
        enter.animateTo(1f, spring(dampingRatio = 0.75f, stiffness = Spring.StiffnessLow))
    }
    // the stars land one by one, each with its own ping
    val shown = remember { Animatable(0f) }
    LaunchedEffect(r) {
        kotlinx.coroutines.delay(500)
        for (i in 0 until r.stars) {
            shown.animateTo(i + 1f, tween(420, easing = LinearEasing))
            DojoSound.play(listOf(DojoSound.Fx.Star0, DojoSound.Fx.Star1, DojoSound.Fx.Star2)[i])
        }
        kotlinx.coroutines.delay(250)
        if (r.stars > 0) DojoSound.play(DojoSound.Fx.Complete)
        // (the CI shoots the card once they have all landed)
        android.util.Log.i("BassDojo", "stars landed ${r.stars}")
    }
    // in turn: the stars, then the XP counting up, then (its own moment) a new belt
    val xpShown = remember { Animatable(0f) }
    val beltIn = remember { Animatable(0f) }
    LaunchedEffect(r) {
        kotlinx.coroutines.delay(500L + 420L * r.stars + 150L)
        xpShown.animateTo(r.xp.toFloat(), tween(1_000, easing = FastOutSlowInEasing))
        if (r.beltUp) {
            kotlinx.coroutines.delay(200)
            DojoSound.play(DojoSound.Fx.BeltUp)
            beltIn.animateTo(1f, spring(dampingRatio = 0.55f, stiffness = 260f))
        }
    }
    val now = clockMs()
    Box(Modifier.fillMaxSize().drawBehind { drawRect(Night.copy(alpha = 0.975f * enter.value)) }, contentAlignment = Alignment.Center) {
        // (the player's own bass behind the card, whole across the wall: the run was played on it.
        // The light runs over it as each star lands)
        val landed by remember { derivedStateOf { shown.value.toInt() } }
        com.lumera.app.jam.LiveAxe(
            false,
            Modifier.width(930.dp).aspectRatio(com.lumera.app.jam.AxePlan.WIDE / com.lumera.app.jam.AxePlan.HIGH).graphicsLayer {
                val e = enter.value.coerceIn(0f, 1f)
                alpha = 0.92f * e; compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen; rotationZ = -5f; translationX = 26.dp.toPx() * (1f - e) + 6.dp.toPx(); translationY = 4.dp.toPx()
            },
            // (no light of its own round it: its layer's edge showed as a square)
            landed, glow = 0f
        )
        Column(
            Modifier
                .graphicsLayer { alpha = enter.value.coerceIn(0f, 1f); val s = 0.85f + 0.15f * enter.value; scaleX = s; scaleY = s }
                .width(600.dp)
                .drawBehind {
                    drawRoundRect(Brush.verticalGradient(listOf(Deep, Night)), cornerRadius = CornerRadius(28.dp.toPx()))
                    // (three stars: the card's rim turns gold, its own moment, not the same card as one star)
                    if (r.stars == 3) {
                        drawRoundRect(Gold.copy(alpha = 0.16f), cornerRadius = CornerRadius(28.dp.toPx()), style = Stroke(10.dp.toPx()))
                        drawRoundRect(Gold, cornerRadius = CornerRadius(28.dp.toPx()), style = Stroke(2.5.dp.toPx()))
                    } else drawRoundRect(accent.copy(alpha = 0.6f), cornerRadius = CornerRadius(28.dp.toPx()), style = Stroke(2.dp.toPx()))
                }
                .padding(horizontal = 30.dp, vertical = if (r.beltUp) 18.dp else 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Say(
                // (said as a bassist would, and what happened: "GREAT JOB" was the least grown-up
                // thing in the whole system, round 63)
                remember(r) {
                    val m = lesson.marks
                    val right = m.count { it.judge != Judge.Miss && it.judge != Judge.Wrong }
                    val own = lesson.drill?.subject
                    when {
                        own != null && right == m.size && m.isNotEmpty() -> if (" and " in own) "$own are yours now" else "$own is yours now"
                        lesson is GrooveLesson && r.stars == 3 -> "In the pocket"
                        m.isNotEmpty() && right == m.size -> if (lesson is GrooveLesson) "Every note played" else "Every note right"
                        else -> "$right of ${m.size} ${if (lesson is GrooveLesson) "played" else "right"}"
                    }
                },
                30.sp, font = Display, glow = if (r.stars > 0) Gold else accent
            )
            Say(if (lesson.drill != null) "${lesson.name} · ${lesson.level.name}" else lesson.name, 15.sp, color = Soft)
            Spacer(Modifier.height(12.dp))
            // three big stars (the card kept inside the TV's safe area, a new belt and all)
            // (practice has none: they are the level's)
            if (lesson.drill == null) Box(Modifier.width(260.dp).height(if (r.beltUp) 58.dp else if (lesson is GrooveLesson) 68.dp else 74.dp).drawBehind {
                val rr = size.height * 0.42f
                for (i in 0 until 3) {
                    val c = Offset(size.width / 2f + (i - 1) * size.width * 0.33f, size.height / 2f + if (i == 1) -6.dp.toPx() else 4.dp.toPx())
                    val p = (shown.value - i).coerceIn(0f, 1f)
                    star(c, rr * (if (i == 1) 1.1f else 0.9f), null, Color.White.copy(alpha = 0.22f), 2.dp.toPx())
                    if (p > 0f) {
                        val s = if (p < 0.6f) p / 0.6f * 1.3f else 1.3f - 0.3f * ((p - 0.6f) / 0.4f)
                        // a soft light behind it, fading to nothing (no discs over the next star)
                        drawCircle(
                            Brush.radialGradient(listOf(Gold.copy(alpha = 0.3f * p), Gold.copy(alpha = 0.1f * p), Color.Transparent), c, rr * 1.35f * s),
                            rr * 1.35f * s, c
                        )
                        star(c, rr * (if (i == 1) 1.1f else 0.9f) * s, Gold, Color.White.copy(alpha = 0.7f), 1.5.dp.toPx())
                        if (p in 0.55f..1f) burst(c, rr * 0.9f, ((p - 0.55f) / 0.45f), Gold)
                    }
                }
            })
            Spacer(Modifier.height(12.dp))
            // (what the stars were given for, and little else: the score is on the lesson's own page, the
            // XP stands by the belt it fills. Nine rows of figures were one card, critic round 19)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Stat("ACCURACY", "${(lesson.accuracy * 100).roundToInt()}%", sub = (lesson as? NoteLesson)?.misses?.takeIf { it > 0 }?.let { if (it == 1) "1 slip" else "$it slips" })
                Stat("IN A ROW", "${lesson.bestCombo}")
                // (said in words: late or early, not a sign to decode)
                if (lesson is GrooveLesson) {
                    // (within 10 ms is on time: no one hears that, and "late by 3 ms" read as a fault)
                    val ms = abs(lesson.meanMs).roundToInt()
                    // (and how steady: the notes' spread round that, as the engine hears it)
                    val sd = lesson.spreadMs.roundToInt()
                    Stat(if (ms < 10) "TIMING" else if (lesson.meanMs > 0) "LATE BY" else "EARLY BY", if (ms < 10) "On time" else "$ms ms", sub = if (sd > 0) "±$sd ms spread" else null)
                }
            }
            // the run note by note, drawn from the left as the XP counts up: where it went well
            val marks = remember(r) { lesson.marks }
            if (marks.size > 1) {
                Spacer(Modifier.height(14.dp))
                RunStrip(marks, (lesson as? GrooveLesson)?.let { marks.size / it.bars } ?: 0, r, (lesson as? GrooveLesson)?.let { g -> g.hits.map { (it.beat - 4f) / (4f * g.bars) } })
            }
            // (a new belt's moment is a little taller than the bar's row it takes over)
            // (shorter than it was: with a tip under it the card ran past the TV's safe area, round 13)
            Spacer(Modifier.height(if (r.beltUp) 24.dp else 12.dp))
            // the belt, its bar filling
            val belt = DojoProgress.belt()
            val next = DojoProgress.nextBelt()
            // the belt with its bar; a new belt takes this place for its own moment once the XP has
            // counted up: the bar gives way to the belt itself, large, its knot and its name
            val b = if (r.beltUp) beltIn.value else 0f
            Box(contentAlignment = Alignment.Center) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.graphicsLayer { alpha = (1f - b * 1.6f).coerceIn(0f, 1f) }) {
                    BeltKnot(belt.color, Modifier.size(width = 46.dp, height = 22.dp))
                    Spacer(Modifier.width(10.dp))
                    Say(belt.name, 14.sp, font = Heavy)
                    Spacer(Modifier.width(12.dp))
                    Say("+${xpShown.value.roundToInt()} XP", 16.sp, color = Gold, font = Heavy, modifier = Modifier.width(66.dp))
                    // (from the XP before the run to after it, in step with the XP counting up; a
                    // demo keeps nothing, so its bar shows where the run would have taken it)
                    val xpTo = r.xpFrom + r.xp
                    fun frac(x: Int) = if (next == null) 1f else ((x - belt.from).toFloat() / (next.from - belt.from)).coerceIn(0f, 1f)
                    val k = if (r.xp > 0) (xpShown.value / r.xp).coerceIn(0f, 1f) else 1f
                    val p = frac(r.xpFrom) + (frac(xpTo) - frac(r.xpFrom)) * k
                    Box(Modifier.width(150.dp).height(8.dp).drawBehind { bar(p, belt.color.takeIf { it.luminanceOk() } ?: Cyan) })
                    next?.let { Spacer(Modifier.width(10.dp)); Say("${(it.from - xpTo).coerceAtLeast(0)} to ${it.name.substringBefore(" ")}", 13.sp, color = Soft, font = Heavy) }
                }
                if (b > 0f) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.wrapContentHeight(unbounded = true).graphicsLayer {
                            alpha = b.coerceIn(0f, 1f)
                            val t = now() / 1000f
                            val s = (0.6f + 0.4f * b) * (1f + 0.025f * sin(t * 4f) * b.coerceIn(0f, 1f))
                            scaleX = s; scaleY = s
                        }
                    ) {
                        // (the belt the hero of its moment: large, its name glowing, and under it the
                        // new way on, a bar that starts to fill, round 10)
                        BeltKnot(belt.color, Modifier.size(width = 84.dp, height = 40.dp))
                        Spacer(Modifier.width(14.dp))
                        Column {
                            Say("NEW BELT", 11.sp, color = Gold, font = Heavy, spacing = 2.sp)
                            Say(belt.name, 30.sp, font = Display, color = belt.color.takeIf { it.luminanceOk() } ?: Color.White, glow = belt.color)
                            next?.let { nx ->
                                val xpTo = r.xpFrom + r.xp
                                val f = ((xpTo - belt.from).toFloat() / (nx.from - belt.from)).coerceIn(0f, 1f) * b.coerceIn(0f, 1f)
                                Spacer(Modifier.height(4.dp))
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(Modifier.width(150.dp).height(6.dp).drawBehind { bar(f, belt.color.takeIf { it.luminanceOk() } ?: Cyan) })
                                    Spacer(Modifier.width(10.dp))
                                    Say("${(nx.from - xpTo).coerceAtLeast(0)} XP to ${nx.name.substringBefore(" ")}", 13.sp, color = Soft, font = Heavy)
                                }
                            }
                        }
                    }
                }
            }
            // two lines at most, the one that matters first: the best run beaten (or standing), or a
            // first clear; then what to work on, or what the next star takes. (Up to five lines stood
            // here, critic round 19: the days in a row and today's goal are on the Dojo's home.)
            val run = r.run
            val goal = r.today == DojoProgress.DAILY_GOAL
            val first = when {
                lesson.drill != null -> if (r.stars >= 2) "It sits · take it back to the level" else "Once more, slowly"
                run != null -> run.second
                r.newBest && r.stars > 0 -> if (r.was == 0) "First clear" else "New best · was ${"★".repeat(r.was)}"
                else -> null
            }
            val good = if (lesson.drill != null) r.stars >= 2 else run?.first ?: true
            Spacer(Modifier.height(if (r.beltUp) 18.dp else 10.dp))
            Box(Modifier.height(20.dp), contentAlignment = Alignment.Center) {
                if (first != null) Row(verticalAlignment = Alignment.CenterVertically) {
                    // (its light before it, as in the lesson; a groove's strip has no such light)
                    if (run != null && lesson !is GrooveLesson) { BestBead(); Spacer(Modifier.width(7.dp)) }
                    Say(first, 14.sp, color = if (good) Mint else Color.White.copy(alpha = 0.75f), font = Heavy)
                    if (goal) Say("  ·  today’s goal done", 14.sp, color = Mint, font = Heavy)
                } else if (goal) Say("Today’s goal done", 14.sp, color = Mint, font = Heavy)
                else if (r.today > 0) Say("Today ${r.today.coerceAtMost(DojoProgress.DAILY_GOAL)} of ${DojoProgress.DAILY_GOAL}", 14.sp, color = Color.White.copy(alpha = 0.7f), font = Heavy)
            }
            // (the notes missed are a button now; a groove's tip says which bar, and how far off)
            val practise = remember(r) { if (lesson is GrooveLesson) lesson.practise else null }
            val nextAt = if (r.stars < 3 && !r.beltUp && lesson.drill == null) (0..100).firstOrNull { lesson.starsFor(it / 100f) > r.stars } else null
            val second = practise ?: nextAt?.let { "${listOf("First", "Second", "Third").getOrElse(r.stars) { "Next" }} star at $it% accuracy" }
            if (second != null) {
                Spacer(Modifier.height(4.dp))
                Say(second, 13.sp, color = Color.White, font = Heavy)
            }
            Spacer(Modifier.height(18.dp))
            ResultButtons(lesson, r)
            // (said in the card, under what it is about; a new belt needs the room itself)
            if (LetRing.on && !r.beltUp) { Spacer(Modifier.height(10.dp)); Say("Let a string ring, or press OK", 12.sp, color = Soft) }
        }
    }
}

private fun Color.luminanceOk() = (red + green + blue) / 3f > 0.25f

@Composable
private fun Stat(label: String, value: String, color: Color = Color.White, sub: String? = null) {
    // (one width for every column, so the gaps between them are equal, round 12)
    Column(Modifier.width(96.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Say(label, 11.sp, color = Soft, font = Heavy, spacing = 1.sp)
        Say(value, 24.sp, color = color, font = Heavy)
        if (sub != null) Say(sub, 12.sp, color = Soft, font = Heavy)
    }
}

/**
 * The run note by note, left to right. A groove: a tick for each hit, up from the line when it
 * came early and down when late, a dot right on it, a hollow ring where none came, its bars
 * numbered ([perBar] hits each). A note lesson: a dot for each note, the slips named under it.
 */
@Composable
private fun RunStrip(marks: List<Lesson.Mark>, perBar: Int, r: DojoProgress.Result, at: List<Float>? = null) {
    val words = androidx.compose.ui.text.rememberTextMeasurer()
    val laid = remember { HashMap<String, androidx.compose.ui.text.TextLayoutResult>() }
    val drawn = remember { Animatable(0f) }
    LaunchedEffect(r) {
        kotlinx.coroutines.delay(500L)
        drawn.animateTo(1f, tween(1_400, easing = LinearEasing))
    }
    val tall = perBar > 0
    // (of the bars with every hit in them, the one nearest the beat; none where only one is whole)
    val tightest = remember(marks, perBar) {
        if (perBar <= 0) -1 else (0 until marks.size / perBar).mapNotNull { b ->
            val hits = marks.subList(b * perBar, (b + 1) * perBar)
            if (hits.any { it.errMs == null || it.judge == Judge.Miss || it.judge == Judge.Wrong }) null else b to hits.map { abs(it.errMs!!) }.average()
        }.takeIf { it.size > 1 }?.minByOrNull { it.second }?.first ?: -1
    }
    Canvas(Modifier.fillMaxWidth().height(if (tall) 50.dp else 38.dp)) {
        fun word(text: String, sp: Int, color: Color, x: Float, y: Float) {
            val tl = laid.getOrPut("$text$sp${color.value}") { words.measure(text, TextStyle(color = color, fontSize = sp.sp, fontFamily = Heavy)) }
            drawText(tl, topLeft = Offset(x - tl.size.width / 2f, y - tl.size.height / 2f))
        }
        val groove = perBar > 0
        val left = (if (groove) 34 else 0).dp.toPx()
        // (a short run keeps its dots together in the middle)
        val step = minOf((size.width - left) / marks.size, (if (groove) 40 else 34).dp.toPx())
        val from = left + (size.width - left - step * marks.size) / 2f
        // (a groove's early and late twice as far apart as they were: 12 px could not be read)
        val cy = (if (groove) 17 else 12).dp.toPx()
        val foot = (if (groove) 43 else 31).dp.toPx()
        val half = 16.dp.toPx()
        // (a groove's hits where they stand in the bar: evenly spaced, "1 & 3 4" lost its rhythm, round 18)
        fun x(i: Int) = at?.getOrNull(i)?.let { from + 7.dp.toPx() + it * step * marks.size } ?: (from + (i + 0.5f) * step)
        if (groove) {
            word("early", 12, Soft, from - 21.dp.toPx(), cy - 9.dp.toPx())
            word("late", 12, Soft, from - 21.dp.toPx(), cy + 9.dp.toPx())
            drawLine(Color.White.copy(alpha = 0.22f), Offset(from, cy), Offset(from + step * marks.size, cy), 1.dp.toPx())
            for (b in 0 until marks.size / perBar) {
                val x0 = from + b * perBar * step
                if (b > 0) drawLine(Color.White.copy(alpha = 0.22f), Offset(x0, 0f), Offset(x0, cy * 2f), 1.dp.toPx())
                // (the one that sat best, said once the strip has come to it: "+12" and "−7" under every
                // bar were a sum to work out, round 21)
                val star = b == tightest && drawn.value * marks.size >= (b + 1) * perBar
                word(if (star) "bar ${b + 1}, your tightest" else "bar ${b + 1}", 13, if (star) Mint else Soft, x0 + perBar * step / 2f, foot)
            }
        }
        val n = drawn.value * marks.size
        marks.forEachIndexed { i, m ->
            val p = (n - i).coerceIn(0f, 1f)
            if (p <= 0f) return@forEachIndexed
            val c = Offset(x(i), cy)
            val missed = m.judge == Judge.Miss || m.judge == Judge.Wrong
            if (groove && m.errMs != null) {
                // (60 ms and more fill the half; the last few ms are a dot on the line)
                val dy = (m.errMs / 60f).coerceIn(-1f, 1f) * half * p
                drawLine(m.judge.color, c, Offset(c.x, cy + dy), 4.dp.toPx(), StrokeCap.Round)
                drawCircle(m.judge.color, 3.6.dp.toPx(), Offset(c.x, cy + dy))
            } else if (missed) {
                drawCircle(m.judge.color.copy(alpha = p), 5.dp.toPx(), c, style = Stroke(2.dp.toPx()))
                if (!groove && m.name != null) word(m.name, 12, m.judge.color, c.x, foot)
            } else {
                drawCircle(m.judge.color.copy(alpha = p), 5.dp.toPx() * (0.6f + 0.4f * p), c)
                if (!groove && m.name != null && marks.size <= 14) word(m.name, 12, Soft, c.x, foot)
            }
        }
        // (what the colours say, beside a run short enough to leave room, round 17)
        if (!groove && x(marks.size - 1) + 96.dp.toPx() < size.width) {
            val kx = size.width - 62.dp.toPx()
            listOf("fast" to Judge.Perfect, "right" to Judge.Nice, "missed" to Judge.Miss).filter { (_, j) -> marks.any { m -> m.judge == j || (j == Judge.Miss && m.judge == Judge.Wrong) } }.forEachIndexed { i, (say, j) ->
                val at = Offset(kx, (6 + i * 14).dp.toPx())
                if (j == Judge.Miss) drawCircle(j.color, 3.dp.toPx(), at, style = Stroke(1.5.dp.toPx())) else drawCircle(j.color, 3.5.dp.toPx(), at)
                val tl = laid.getOrPut("k$say") { words.measure(say, TextStyle(color = Soft, fontSize = 12.sp, fontFamily = Heavy)) }
                drawText(tl, topLeft = Offset(at.x + 9.dp.toPx(), at.y - tl.size.height / 2f))
            }
        }
    }
}

/** The result's three choices, the one in focus on a white plate. */
@Composable
private fun ResultButtons(lesson: Lesson, r: DojoProgress.Result) = DojoButtons(DojoNav.resultChoices(lesson, r).map { it.first }, DojoNav.resultFocus, strings = 3)

/** A row of what OK can do, the one in focus white. */
@Composable
internal fun DojoButtons(labels: List<String>, focus: Int, strings: Int = 0) {
    val own = com.lumera.app.jam.accentOf(false)
    // (the gaps wide enough that the one in focus, a touch larger, leaves the same air as the rest)
    Row(horizontalArrangement = Arrangement.spacedBy(if (labels.size > 3) 11.dp else 18.dp)) {
        labels.forEachIndexed { i, label ->
            val focused = focus == i
            val tag = if (i < strings) LetRing.string(i) else null
            val side = if (labels.size > 3) (if (strings > 0 && LetRing.on) 13.dp else 17.dp) else 22.dp
            val lit by animateFloatAsState(if (focused) 1f else 0f, spring(dampingRatio = 1f, stiffness = 700f), label = "DojoBtn")
            Box(
                Modifier
                    .gives(DojoNav.give, focused)
                    .graphicsLayer { val s = 1f + 0.04f * lit; scaleX = s; scaleY = s }
                    .drawBehind {
                        drawRoundRect(lerp(Color.White.copy(alpha = 0.1f), Color.White, lit), cornerRadius = CornerRadius(size.height / 2))
                        if (i < strings) ringFill(LetRing.fillOf(i), own, size.height / 2)
                    }
                    .padding(start = if (tag != null) 11.dp else side, end = side, top = 10.dp, bottom = 10.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                // (its open string, with a bass in: let it ring and it is chosen)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (tag != null) { Spacer(Modifier.width(2.dp)); StringTag(tag, 0f, lerp(Color.White, Ink, lit), 19); Spacer(Modifier.width(9.dp)) }
                    Say(label, 15.sp, color = lerp(Color.White, Ink, lit), font = Heavy)
                }
            }
        }
    }
}

/** A belt's knot: the band across, the square knot on it, its two ends hanging apart. */
@Composable
internal fun BeltKnot(color: Color, modifier: Modifier) {
    Canvas(modifier) {
        val c = if (color.luminanceOk()) color else Color(0xFF3A3F4F)
        val shade = lerp(c, Color.Black, 0.28f)
        val h = size.height
        val w = size.width
        // the band, with its stitching
        drawRoundRect(c, Offset(0f, h * 0.26f), Size(w, h * 0.3f), CornerRadius(h * 0.08f))
        drawLine(shade, Offset(w * 0.04f, h * 0.41f), Offset(w * 0.96f, h * 0.41f), 0.8.dp.toPx(), pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 2.dp.toPx())))
        // the two ends, splayed, a shade darker behind the knot
        fun end(dir: Float) = androidx.compose.ui.graphics.Path().apply {
            moveTo(w * (0.5f + dir * 0.02f), h * 0.5f)
            lineTo(w * (0.5f + dir * 0.13f), h * 0.5f)
            lineTo(w * (0.5f + dir * 0.27f), h * 0.98f)
            lineTo(w * (0.5f + dir * 0.14f), h * 0.98f)
            close()
        }
        drawPath(end(-1f), shade)
        drawPath(end(1f), shade)
        drawPath(end(-1f), c.copy(alpha = 0.75f))
        drawPath(end(1f), c.copy(alpha = 0.75f))
        // the knot
        drawRoundRect(c, Offset(w * 0.39f, h * 0.14f), Size(w * 0.22f, h * 0.52f), CornerRadius(h * 0.1f))
        drawRoundRect(shade, Offset(w * 0.39f, h * 0.14f), Size(w * 0.22f, h * 0.52f), CornerRadius(h * 0.1f), style = Stroke(1.dp.toPx()))
    }
}

// ==================================================================== the tuner

@Composable
internal fun TunerScreen(t: Tuner) {
    val accent = DojoData.TUNE.color
    val now = clockMs()
    LetRingLoop(t.allAt > 0L, if (t.allAt > 0L) 1 else 0, {}) { DojoProgress.continueAt()?.let { DojoActivity.current?.play(it.first, it.second) } }
    Box(Modifier.fillMaxSize()) {
        // (the wave rises under the string plucked, where its circle stands)
        DojoBackdrop(accent, place = { (t.string.coerceIn(0, t.strings.lastIndex) - t.strings.lastIndex / 2f) * 104f / 480f })
        Column(Modifier.fillMaxSize().padding(start = 48.dp, end = 48.dp, top = 30.dp, bottom = 22.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Box(Modifier.size(44.dp).drawBehind { drawCircle(accent.copy(alpha = 0.14f)); skillMark("tune", accent) })
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Say("TUNE UP" + com.lumera.app.jam.MyAxe.bass.tune.let { if (it == com.lumera.app.jam.AxeTune.Standard) "" else " · ${it.label.uppercase()}" }, 11.sp, color = accent, font = Heavy, spacing = 2.sp)
                    // (the heading follows: it still asked for the strings once they were all in tune, round 16)
                    Say(if (t.allAt > 0) "Ready to play" else "Play each open string", 22.sp, font = Heavy)
                }
                if (t.demo) Box(Modifier.drawBehind { drawRoundRect(Amber.copy(alpha = 0.18f), cornerRadius = CornerRadius(size.height / 2)) }.padding(horizontal = 12.dp, vertical = 5.dp)) {
                    Say("DEMO · it plays itself", 11.sp, color = Amber, font = Heavy)
                }
            }
            Spacer(Modifier.height(8.dp))
            // the string's note, cents either way
            val n = com.lumera.app.jam.Jam.note
            // (the string last played, while it rings; once it has faded, nothing to read)
            val s = if (t.heard) t.string else -1
            val last = t.string
            // (faded, the needle dims where it stood)
            val cents = if (last >= 0) t.cents else 0f
            val needle by animateFloatAsState((cents / 50f).coerceIn(-1f, 1f), spring(stiffness = 300f, dampingRatio = 0.8f), label = "DojoNeedle")
            // (the bead, its colour and the words all say this one figure: the bead stood in the green
            // while the words still said 22 cents sharp, critic round 62)
            val shown = if (s >= 0) needle * 50f else 0f
            // (within four cents it is in tune from the first reading: "+1 cents, loosen it" stood over a
            // needle in the green, round 22)
            val inTune = s >= 0 && (t.inTune && abs(shown) <= 6.5f || abs(shown) <= 4f)
            val first = t.tuned.indexOfFirst { !it }
            val all = t.allAt > 0 && s < 0
            // one instrument: the note, and under it its string, flat at the one end and sharp at the
            // other, with the needle on it (a small scale at the top, a letter and a string under it
            // were three things to read with a bass in hand, round 18)
            Box(Modifier.width(800.dp).height(240.dp)) {
                TunerString(t, needle, shown, s >= 0, inTune, Modifier.align(Alignment.BottomCenter).padding(bottom = 40.dp).fillMaxWidth().height(120.dp))
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxSize()) {
                    // (a note that is no open string: said quietly, it is nothing to tune to)
                    // (a string tuned and since faded keeps its name, in mint, quietly)
                    // (a string just heard and fading: its stray partial, a 7th harmonic read as a C,
                    // is no new note: the string stays named until the sound has quite gone)
                    val fading = s < 0 && last >= 0 && (n == null || t.recent)
                    val restTuned = fading && t.tuned[last]
                    // (nothing heard yet: the string to pluck, faint; a lone dash looked like a fault, round 17)
                    if (all) Box(Modifier.height(92.dp), contentAlignment = Alignment.Center) { Say("All in tune", 46.sp, font = Display, color = Mint, glow = Mint) }
                    else NoteName(
                        if (s >= 0) t.said(s) else if (fading) t.said(last) else (n?.name ?: t.said(first.coerceAtLeast(0))), 72.sp,
                        color = if (inTune) Mint else if (restTuned) Mint.copy(alpha = 0.55f) else if (s < 0) Faint else Color.White,
                        glow = if (inTune) Mint else null
                    )
                    Spacer(Modifier.weight(1f))
                    // what OK does once they are all in tune: the lesson Continue would play
                    val go = if (t.allAt > 0) remember { DojoProgress.continueAt() } else null
                    if (all && go != null) Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.graphicsLayer { alpha = ((now() - t.allAt) / 900f).coerceIn(0f, 1f) }) {
                        if (LetRing.on) { StringTag(t.name(-t.low), LetRing.fillOf(0)); Spacer(Modifier.width(16.dp)) }
                        DojoKeys("OK" to "")
                        // (the skill named with it: "Play All four strings" right after tuning them asked for a strum, round 18)
                        Say("Continue · ${go.first.name}, level ${go.second + 1}", 16.sp, font = Heavy)
                    } else Say(
                        when {
                            // (the string still to tune by name: "now the next string" pointed nowhere, round 15)
                            restTuned || all -> if (t.tuned.all { it }) "" else "In tune · now the ${t.said(t.tuned.indexOfFirst { !it })} string"
                            // (what was heard, said as heard: a big grey "E" over "Not an open string"
                            // read as a contradiction, round 11; an E an octave off is said so)
                            s < 0 -> if (n == null || fading) {
                                // (the string to pluck, by name: the one just heard, or the first still to tune, round 16)
                                val to = if (fading) last else t.tuned.indexOfFirst { !it }
                                if (to >= 0) "Pluck the open ${t.said(to)}" else "Pluck a string"
                            } else {
                                val m = n.midi.roundToInt()
                                val near = t.strings.indexOfFirst { (m - it) % 12 == 0 }
                                // (the pitch said with its Hz and which way: "Heard E1 · an octave off" beside
                                // the open E's own 41.2 Hz read as a contradiction, round 15)
                                val hz = (440.0 * Math.pow(2.0, (m - 69) / 12.0)).roundToInt()
                                val way = if (near >= 0 && m > t.strings[near]) "above" else "below"
                                if (near >= 0) "Heard ${n.name}${m / 12 - 1} · $hz Hz · an octave $way the open ${t.name(near)}"
                                else "Heard ${n.name} · not an open string"
                            }
                            inTune || shown.roundToInt() == 0 -> {
                                // (the cents said even in tune: a tuner that reads to the cent shows it)
                                val c = shown.roundToInt()
                                val by = if (c == 0) "" else " · ${if (c > 0) "+" else "−"}${abs(c)} ¢"
                                if (t.tuned[s]) "In tune$by" else "In tune$by · let it ring"
                            }
                            shown > 0 -> "+${shown.roundToInt()} cents · sharp, loosen it"
                            else -> "−${(-shown).roundToInt()} cents · flat, tighten it"
                        },
                        20.sp, color = if (inTune || restTuned) Mint else if (s >= 0) Color.White else Soft, font = Heavy
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            TunerHead(t, if (s < 0) first else -1, now, Modifier.fillMaxWidth().weight(1f))
        }
        if (t.allAt == 0L) DojoKeys("Back" to "Skills", modifier = Modifier.align(Alignment.BottomEnd).padding(end = 48.dp, bottom = 42.dp))
    }
}

/**
 * The string being tuned, from flat to sharp, and the needle on it where it stands. It is a strobe
 * too: a wave stands on it and drifts, to the right while it is sharp and to the left while it is
 * flat, as fast as it is off. Turn the peg until the needle is in the green and the wave stands
 * still: read from across the room, finer than a needle alone.
 */
@Composable
private fun TunerString(t: Tuner, at: Float, cents: Float, on: Boolean, inTune: Boolean, modifier: Modifier) {
    val off by androidx.compose.runtime.rememberUpdatedState(cents)
    val stands by androidx.compose.runtime.rememberUpdatedState(inTune)
    val still = com.lumera.app.os.OsAccess.still
    var drift by remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
    var wide by remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
    LaunchedEffect(t) {
        var last = 0L
        while (true) withFrameMillis { now ->
            val dt = if (last == 0L) 0f else ((now - last) / 1000f).coerceAtMost(0.05f)
            last = now
            wide += ((if (t.heard) 1f else 0f) - wide) * (1f - kotlin.math.exp(-dt * if (t.heard) 14f else 3f))
            // (a whole wave a second for each 12 cents, three at most: faster is only a blur)
            if (t.heard && !stands) drift = (drift + dt * (off / 12f).coerceIn(-3f, 3f) * 2f * PI.toFloat()) % (2f * PI.toFloat())
        }
    }
    val wave = remember { androidx.compose.ui.graphics.Path() }
    val words = androidx.compose.ui.text.rememberTextMeasurer()
    val laid = remember { HashMap<String, androidx.compose.ui.text.TextLayoutResult>() }
    val color by androidx.compose.animation.animateColorAsState(
        if (inTune) Mint else if (!t.heard) Color.White.copy(alpha = 0.4f) else if (abs(cents) < 15f) Gold else Pink, tween(160), label = "DojoStrobe"
    )
    val won by animateFloatAsState(if (inTune) 1f else 0f, spring(dampingRatio = 0.6f, stiffness = 500f), label = "DojoInTune")
    val seen by animateFloatAsState(if (on) 1f else 0f, tween(if (on) 60 else 260), label = "DojoNeedleOn")
    Canvas(modifier.graphicsLayer()) {
        val cy = size.height * 0.46f
        val a = 15.dp.toPx() * wide
        val from = 64.dp.toPx()
        val to = size.width - from
        fun x(k: Float) = from + (to - from) * (k + 1f) / 2f
        fun word(s: String, sp: Int, c: Color, px: Float, py: Float) {
            val tl = laid.getOrPut(s) { words.measure(s, TextStyle(color = c, fontSize = sp.sp, fontFamily = Heavy)) }
            drawText(tl, topLeft = Offset(px - tl.size.width / 2f, py - tl.size.height / 2f))
        }
        word("flat", 16, Soft, from - 34.dp.toPx(), cy)
        word("sharp", 16, Soft, to + 36.dp.toPx(), cy)
        // in tune: the gate in the middle, lit once the needle stands in it
        val gate = (to - from) * 0.045f * (1f + 0.12f * won)
        val gh = 40.dp.toPx() * (1f + 0.06f * won)
        drawRoundRect(Mint.copy(alpha = 0.10f + 0.16f * won.coerceIn(0f, 1f)), Offset(x(0f) - gate, cy - gh), Size(gate * 2f, gh * 2f), CornerRadius(12.dp.toPx()))
        drawRoundRect(Mint.copy(alpha = 0.4f + 0.6f * won.coerceIn(0f, 1f)), Offset(x(0f) - gate, cy - gh), Size(gate * 2f, gh * 2f), CornerRadius(12.dp.toPx()), style = Stroke(2.dp.toPx()))
        // the scale, under the string
        for (i in -10..10) {
            if (i == 0) continue
            val big = i % 5 == 0
            val y0 = cy + 26.dp.toPx()
            drawLine(Color.White.copy(alpha = if (big) 0.55f else 0.25f), Offset(x(i / 10f), y0), Offset(x(i / 10f), y0 + (if (big) 12 else 7).dp.toPx()), (if (big) 2.5f else 1.5f).dp.toPx(), StrokeCap.Round)
        }
        for ((s, k) in listOf("−25" to -0.5f, "+25" to 0.5f)) word(s, 13, Soft, x(k), cy + 50.dp.toPx())
        // the string
        for (px in floatArrayOf(from, to)) drawLine(Color.White.copy(alpha = 0.6f), Offset(px, cy - 12.dp.toPx()), Offset(px, cy + 12.dp.toPx()), 4.dp.toPx(), StrokeCap.Round)
        val thick = (4.8f - (t.string + t.low).coerceIn(-1, 3) * 0.7f).dp.toPx()
        if (a < 0.5f) drawLine(color, Offset(from, cy), Offset(to, cy), thick, StrokeCap.Round)
        else {
            val ph = if (still) 0f else drift
            for (pass in 0..1) {
                wave.rewind()
                for (i in 0..120) {
                    val u = i / 120f
                    val y = cy + (if (pass == 0) -1f else 1f) * a * sin(PI.toFloat() * u) * cos(2f * PI.toFloat() * 4f * (u - 0.5f) - ph)
                    if (i == 0) wave.moveTo(from, y) else wave.lineTo(from + (to - from) * u, y)
                }
                if (pass == 0) drawPath(wave, color.copy(alpha = 0.3f), style = Stroke(thick * 0.6f, cap = StrokeCap.Round))
                else {
                    drawPath(wave, color.copy(alpha = 0.22f), style = Stroke(thick * 3.2f, cap = StrokeCap.Round))
                    drawPath(wave, lerp(color, Color.White, 0.25f), style = Stroke(thick, cap = StrokeCap.Round))
                }
            }
        }
        // the needle, across the string
        if (seen > 0.01f) {
            val nx = x(at)
            val nh = 34.dp.toPx()
            drawLine(color.copy(alpha = 0.28f * seen), Offset(nx, cy - nh), Offset(nx, cy + nh), 16.dp.toPx(), StrokeCap.Round)
            drawLine(lerp(color, Color.White, 0.75f).copy(alpha = seen), Offset(nx, cy - nh), Offset(nx, cy + nh), 6.dp.toPx(), StrokeCap.Round)
        }
    }
}
