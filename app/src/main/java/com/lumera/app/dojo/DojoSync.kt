package com.lumera.app.dojo

import android.os.SystemClock
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.runtime.remember
import androidx.compose.ui.text.drawText
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lumera.app.jam.Jam
import com.lumera.app.jam.OutKind
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Play in sync: four clicks to count in, then eight to pluck the open E on. Where the plucks land
 * after the clicks (as the sound system reports its own delay, already taken out) is the delay it
 * doesn't report: a TV's picture and sound processing, a soundbar's. Its median is kept for that
 * output and every groove expects the beat that much later.
 */
internal class DojoSync(val demo: Boolean) {
    val beats = 8
    val bpm = 80f
    var beatNow by mutableFloatStateOf(-1f)
        private set
    /** Each beat's pluck, ms after its click (null: none yet). */
    val errs = mutableStateListOf<Float?>().apply { repeat(8) { add(null) } }
    var resultMs by mutableStateOf<Int?>(null)
        private set
    var uneven by mutableStateOf(false)
    /** How far the plucks lay from their middle one (ms, the median distance): how steady. */
    var spreadMs by mutableStateOf(0)
        private set
    /** The plucks came this much before the clicks: rushing, not a delay (ms), or null. */
    var earlyMs by mutableStateOf<Int?>(null)
        private set
    var doneAt by mutableLongStateOf(0L)
        private set
    var waiting by mutableStateOf(false)
        private set
    private val leak = ClickLeak()
    var leaking by mutableStateOf(false)
        private set
    /** The output it measures (its kind's name) and what it is called. */
    val kind = kindNow()
    val label = outLabel()
    private var startAt = 0L
    private var lastKick = 0L
    private var queued = false

    fun start() {
        startAt = SystemClock.uptimeMillis()
        DojoClick.shiftFrames = 0L
        DojoClick.start(bpm, -6f)
    }

    /** Left part way ([Lesson.stopped]: its page fades out with its loop still going). */
    @Volatile var stopped = false
        private set

    fun tick(onsets: List<Onset>) {
        if (doneAt > 0L || stopped) return
        val b = DojoClick.beatNow()
        if (b == null) {
            val now = SystemClock.uptimeMillis()
            if (now - startAt > 2_500) waiting = true
            if (Jam.live && now - startAt > 1_500 && now - lastKick > 2_000) { lastKick = now; DojoClick.start(bpm, -6f) }
            return
        }
        waiting = false
        beatNow = b
        if (demo && !queued) queueDemo()
        val sr = Jam.sampleRate()
        for (o in onsets) {
            // the click leaking back through a headset adapter: found in the count-in, left out
            val period = (DojoClick.periodFrames() ?: 0.0).toFloat().coerceAtLeast(1f)
            val oBeat = b - (Jam.frame() - o.frame) / period
            if (!demo && oBeat < 3.7f) { if (leak.countIn(o, sr.toFloat())) leaking = leak.leaking; continue }
            if (!demo && leak.isClick(o, sr.toFloat())) continue
            var best = -1
            var bestMs = Float.MAX_VALUE
            for (i in 0 until beats) {
                val f = DojoClick.frameOf(4f + i) ?: continue
                val ms = (o.frame - f) * 1000f / sr
                if (abs(ms) < abs(bestMs)) { bestMs = ms; best = i }
            }
            // (a pluck more than 300 ms off any click, or a second one on a beat, is left out)
            if (best < 0 || abs(bestMs) > 300f || errs[best] != null) continue
            errs[best] = bestMs
        }
        if (b > 4f + beats + 0.6f) finish()
    }

    private fun finish() {
        DojoClick.stop()
        doneAt = SystemClock.uptimeMillis()
        val got = errs.filterNotNull().sorted()
        if (got.size < 5) { uneven = true; return }
        val med = if (got.size % 2 == 1) got[got.size / 2] else (got[got.size / 2 - 1] + got[got.size / 2]) / 2f
        // too spread to trust (half the plucks more than 45 ms from the middle one)
        val spread = got.map { abs(it - med) }.sorted()[got.size / 2]
        spreadMs = spread.roundToInt()
        if (spread > 45f) { uneven = true; return }
        // early is the player rushing (no output plays early): said, never kept, or every
        // groove would count rushing as right on
        if (med < -20f) { earlyMs = (-med).roundToInt(); return }
        val ms = med.roundToInt().coerceIn(0, 400)
        resultMs = ms
        if (!demo) DojoProgress.setSync(kind, ms)
        DojoSound.play(DojoSound.Fx.Complete)
    }

    /** The demo bass plucks each click as a TV would let it be heard: about 90 ms late. */
    private fun queueDemo() {
        queued = true
        val sr = Jam.sampleRate()
        for (i in 0 until beats) {
            val f = DojoClick.frameOf(4f + i) ?: continue
            val late = 90f + listOf(4f, -7f, 11f, -3f, 6f, -9f, 2f, 8f)[i]
            Jam.testNote(28f, f + (late * sr / 1000f).toLong())
        }
    }

    /** Measured, and steady enough to keep: finishing is the way on, measuring again the second choice. */
    val sure: Boolean get() = doneAt > 0L && resultMs != null && spreadMs <= 15

    fun stop() {
        stopped = true
        DojoClick.stop()
    }

    companion object {
        private fun outNow(): OutKind = Jam.route?.outKind ?: Jam.outPick ?: OutKind.Card
        fun kindNow(): String = outNow().name
        fun outLabel(): String = outNow().label

        /** What groove lessons shift every beat by, for the output playing now. */
        fun shiftFrames(): Long {
            val ms = DojoProgress.syncMs(kindNow()) ?: return 0L
            return (ms * Jam.sampleRate() / 1000f).toLong()
        }

        fun msText(ms: Int) = when {
            ms > 0 -> "+$ms ms"
            ms < 0 -> "−${-ms} ms"
            else -> "0 ms"
        }
    }
}

// ==================================================================== the screen

@Composable
internal fun SyncScreen(t: DojoSync) {
    val accent = DojoData.SYNC.color
    val now = clockMs()
    Box(Modifier.fillMaxSize()) {
        DojoBackdrop(accent, place = { 0f })
        Column(Modifier.fillMaxSize().padding(horizontal = 48.dp, vertical = 30.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Box(Modifier.size(44.dp).drawBehind { drawCircle(accent.copy(alpha = 0.14f)); skillMark("sync", accent) })
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Say("PLAY IN SYNC", 11.sp, color = accent, font = Heavy, spacing = 2.sp)
                    // (the heading follows: it still asked for plucks over the finished figure, round 16)
                    Say(if (t.doneAt == 0L) "Pluck the open ${Theory.stringOf(0)} on every click" else if (t.resultMs != null) "Delay measured" else "Not measured", 22.sp, font = Heavy)
                }
                if (t.demo) Box(Modifier.drawBehind { drawRoundRect(Amber.copy(alpha = 0.18f), cornerRadius = CornerRadius(size.height / 2)) }.padding(horizontal = 12.dp, vertical = 5.dp)) {
                    Say("DEMO · it plays itself", 11.sp, color = Amber, font = Heavy)
                }
            }
            Spacer(Modifier.height(18.dp))
            // (the beat as whole numbers here, its fraction read where it is drawn: the page was
            // built again sixty times a second for as long as the test ran)
            val beat by remember(t) { derivedStateOf { if (t.beatNow < 0f) -1 else t.beatNow.toInt() } }
            // the middle: the count-in, the beat ringing, then what was measured
            Box(Modifier.fillMaxWidth().height(190.dp), contentAlignment = Alignment.Center) {
                when {
                    t.doneAt > 0L -> SyncResult(t, accent, now)
                    t.waiting && beat < 0 -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        val p = Jam.problem
                        Say(p?.title ?: "Waiting for the bass…", 30.sp, font = Display, color = Amber)
                        Spacer(Modifier.height(6.dp))
                        Say(p?.detail ?: "Plug the sound card in, or start Bass in Control Center", 15.sp, color = Soft)
                    }
                    beat < 0 -> Say("Ready…", 40.sp, font = Display, color = Soft)
                    beat < 4 -> {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(Modifier.graphicsLayer { val pulse = beatLeft(t.beatNow); val s = 1f + 0.35f * pulse * pulse; scaleX = s; scaleY = s }) {
                                Say("${4 - beat}", 76.sp, font = Display, glow = accent)
                            }
                            Say("Listen to the click", 15.sp, color = Soft, font = Heavy)
                        }
                    }
                    else -> {
                        // a ring flashing with each click, the beat's number in it
                        Box(
                            Modifier.size(150.dp).drawBehind {
                                val frac = beatLeft(t.beatNow)
                                val r = size.minDimension * 0.42f
                                drawCircle(accent.copy(alpha = 0.08f + 0.22f * frac * frac), r * (1f + 0.12f * frac))
                                drawCircle(lerpTo(accent, frac), r, style = Stroke((2f + 4f * frac).dp.toPx()))
                            },
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Say("${(beat - 4).coerceIn(0, t.beats - 1) + 1}", 56.sp, font = Display, glow = accent)
                                Say("of ${t.beats}", 13.sp, color = Soft, font = Heavy)
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            // the eight clicks, each lit by its pluck with how late it came
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                for (i in 0 until t.beats) {
                    val e = t.errs[i]
                    val on = t.doneAt == 0L && beat - 4 == i
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(Modifier.size(40.dp).drawBehind {
                            val r = size.minDimension / 2f
                            if (e != null) {
                                drawCircle(accent.copy(alpha = 0.35f), r)
                                drawCircle(accent, r, style = Stroke(2.5.dp.toPx()))
                                drawCircle(Color.White, 4.dp.toPx())
                            } else if (on) {
                                drawCircle(Color.White.copy(alpha = 0.1f), r)
                                drawCircle(Color.White, r, style = Stroke(2.5.dp.toPx()))
                            } else drawCircle(Color.White.copy(alpha = 0.22f), r, style = Stroke(1.5.dp.toPx()))
                        })
                        Spacer(Modifier.height(4.dp))
                        Say(e?.let { DojoSync.msText(it.roundToInt()) } ?: "", 13.sp, color = if (e != null) accent else Faint, font = Heavy)
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
            // where the plucks fell around the click: a tight cluster is a delay that can be trusted
            Spread(t, accent, Modifier.width(560.dp).height(54.dp))
            Spacer(Modifier.weight(1f))
            // (measured: what the keys do now, as keys, as the tuner's finish says it; a grey hint
            // line was no action, round 12)
            // (steady: OK finishes, Left measures again; only an uneven run offers another go first, round 16)
            if (t.doneAt > 0L && !t.leaking && t.sure) Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.drawBehind { drawRoundRect(Color.White, cornerRadius = CornerRadius(6.dp.toPx())) }.padding(horizontal = 8.dp, vertical = 3.dp)) { Say("OK", 12.sp, color = Ink, font = Heavy) }
                Spacer(Modifier.width(10.dp))
                Say(if (t.demo) "Done" else "Keep ${DojoSync.msText(t.resultMs ?: 0)} for ${t.label}", 15.sp, font = Heavy)
                Spacer(Modifier.width(28.dp))
                Box(Modifier.drawBehind { drawRoundRect(Color.White.copy(alpha = 0.18f), cornerRadius = CornerRadius(6.dp.toPx())) }.padding(horizontal = 8.dp, vertical = 3.dp)) { Say("Left", 12.sp, font = Heavy) }
                Spacer(Modifier.width(10.dp))
                Say("Measure again", 15.sp, color = Soft, font = Heavy)
            }
            else if (t.doneAt > 0L && !t.leaking) Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.drawBehind { drawRoundRect(Color.White, cornerRadius = CornerRadius(6.dp.toPx())) }.padding(horizontal = 8.dp, vertical = 3.dp)) { Say("OK", 12.sp, color = Ink, font = Heavy) }
                Spacer(Modifier.width(10.dp))
                Say("Measure again", 15.sp, font = Heavy)
                Spacer(Modifier.width(28.dp))
                Box(Modifier.drawBehind { drawRoundRect(Color.White.copy(alpha = 0.18f), cornerRadius = CornerRadius(6.dp.toPx())) }.padding(horizontal = 8.dp, vertical = 3.dp)) { Say("Back", 12.sp, font = Heavy) }
                Spacer(Modifier.width(10.dp))
                Say(if (t.demo || t.resultMs == null) "Done" else "Done · keep ${t.label}’s ${DojoSync.msText(t.resultMs ?: 0)}", 15.sp, color = Soft, font = Heavy)
            }
            else Say(
                when {
                    t.leaking -> "The adapter lets the click back in: it is left out"
                    else -> "Back to stop"
                },
                12.sp, color = if (t.leaking) Amber else Faint
            )
        }
    }
}

private fun lerpTo(c: Color, f: Float) = androidx.compose.ui.graphics.lerp(Color.White.copy(alpha = 0.35f), c, f.coerceIn(0f, 1f))

@Composable
private fun SyncResult(t: DojoSync, accent: Color, now: () -> Long) {
    val p = ((now() - t.doneAt) / 500f).coerceIn(0f, 1f)
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.graphicsLayer { alpha = p; val s = 0.85f + 0.15f * p; scaleX = s; scaleY = s }
    ) {
        val ms = t.resultMs
        val early = t.earlyMs
        if (early != null) {
            Say("You play $early ms early", 34.sp, font = Display, color = Amber)
            Spacer(Modifier.height(6.dp))
            Say("Nothing taken out · wait for each click · OK to try again", 15.sp, color = Soft)
        } else if (t.uneven || ms == null) {
            Say("Too uneven to tell", 34.sp, font = Display, color = Amber)
            Spacer(Modifier.height(6.dp))
            Say("Pluck right on each click · OK to try again", 15.sp, color = Soft)
        } else {
            // (said as a result, over the figure: the finish read as the measuring itself, round 14)
            Say("MEASURED", 12.sp, color = Mint, font = Heavy, spacing = 2.sp)
            Say(DojoSync.msText(ms), 64.sp, font = Display, glow = accent)
            Say(
                when {
                    ms < 12 -> "You hear yourself right on time: nothing to take out"
                    // ("the middle of the eight": the figure is their median, not their average)
                    // (a demo keeps nothing: said as what would be done)
                    else -> "You hear yourself $ms ms late (${t.label}) · ${if (t.demo) "would be " else ""}taken out of every groove"
                },
                15.sp, color = Soft, font = Heavy
            )
            // (how steady the eight were, so the figure can be trusted at a glance)
            Spacer(Modifier.height(4.dp))
            Say("±${t.spreadMs} ms spread", 14.sp, color = if (t.spreadMs <= 15) Mint else Soft, font = Heavy)
            if (t.demo) { Spacer(Modifier.height(4.dp)); Say("A demo: not kept", 13.sp, color = Soft) }
            else { Spacer(Modifier.height(10.dp)); Say("In sync · let’s play", 20.sp, font = Display, color = Mint, glow = Mint) }
        }
    }
}

@Composable
private fun Spread(t: DojoSync, accent: Color, modifier: Modifier) {
    // the scale's numbers, under it: the click in the middle, 100 and 200 ms either way
    val words = androidx.compose.ui.text.rememberTextMeasurer()
    val marks = remember {
        listOf(-200, -100, 0, 100, 200).map { m ->
            m to words.measure(
                if (m == 0) "click" else "${if (m > 0) "+" else "−"}${kotlin.math.abs(m)} ms",
                androidx.compose.ui.text.TextStyle(color = if (m == 0) Color.White.copy(alpha = 0.7f) else Faint, fontSize = 11.sp, fontFamily = Heavy)
            )
        }
    }
    Box(modifier.drawBehind {
        val mid = size.width / 2f
        val y = size.height / 2f
        // (ms either side: closer in while all of them fit, the dots merged on the wide scale, round 17)
        val span = if (t.errs.all { it == null || kotlin.math.abs(it) < 138f }) 150f else 250f
        fun x(ms: Float) = mid + (ms / span).coerceIn(-1f, 1f) * (size.width / 2f - 8.dp.toPx())
        drawRoundRect(Color.White.copy(alpha = 0.05f), cornerRadius = CornerRadius(size.height / 2))
        // 50 ms marks, the click itself in the middle
        for (m in -200..200 step 50) {
            if (kotlin.math.abs(m) >= span) continue
            val big = m == 0
            drawLine(
                if (big) Color.White.copy(alpha = 0.6f) else Color.White.copy(alpha = 0.14f),
                Offset(x(m.toFloat()), if (big) 4.dp.toPx() else y - 8.dp.toPx()),
                Offset(x(m.toFloat()), if (big) size.height - 4.dp.toPx() else y + 8.dp.toPx()),
                (if (big) 2f else 1f).dp.toPx(), StrokeCap.Round
            )
        }
        // the measured delay: a band from the click to it
        t.resultMs?.let { ms ->
            drawLine(accent.copy(alpha = 0.3f), Offset(x(0f), y), Offset(x(ms.toFloat()), y), 10.dp.toPx(), StrokeCap.Round)
            drawLine(accent, Offset(x(ms.toFloat()), 6.dp.toPx()), Offset(x(ms.toFloat()), size.height - 6.dp.toPx()), 3.dp.toPx(), StrokeCap.Round)
        }
        val spots = ArrayList<Pair<Float, Int>>()
        t.errs.forEachIndexed { _, e ->
            if (e == null) return@forEachIndexed
            // (stacked where they would touch, as coins on the scale: the nearest free place out from
            // the middle, by those before it)
            val r = 4.6.dp.toPx()
            var place = 0
            for (k in 0..6) {
                place = if (k % 2 == 0) k / 2 else -(k + 1) / 2
                if (spots.none { (px, pp) -> pp == place && kotlin.math.abs(px - x(e)) < r * 2.4f }) break
            }
            spots += x(e) to place
            val c = Offset(x(e), y + place * r * 2.3f)
            drawCircle(accent.copy(alpha = 0.25f), r * 1.45f, c)
            drawCircle(accent, r, c)
        }
        for ((m, l) in marks) if (kotlin.math.abs(m) < span) drawText(l, topLeft = Offset(x(m.toFloat()) - l.size.width / 2f, size.height + 6.dp.toPx()))
    }) {
        Say("early", 12.sp, color = Faint, modifier = Modifier.align(Alignment.CenterStart).padding(start = 14.dp))
        Say("late", 12.sp, color = Faint, modifier = Modifier.align(Alignment.CenterEnd).padding(end = 14.dp))
    }
}
