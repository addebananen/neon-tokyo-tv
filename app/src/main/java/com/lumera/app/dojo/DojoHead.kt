package com.lumera.app.dojo

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.inset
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
import com.lumera.app.jam.axe
import kotlin.math.PI
import kotlin.math.sin

/** Where the head lies: how large it is drawn, and its corner. */
private class HeadPlace(p: AxePlan, w: Float, h: Float, dp: Float) {
    private val up = p.posts.filter { it.third < 0 }.minOfOrNull { it.second }?.let { it - 40f } ?: (AxePlan.MID - 34f)
    private val down = p.posts.filter { it.third > 0 }.maxOf { it.second } + 44f
    val k = minOf(2.5f * dp, h / (down - up))
    // (the head and its stretch of neck stand in the middle of the wall)
    val x = (w - (p.nut * k + 250f * dp)) / 2f
    val y = -up * k + (h - (down - up) * k) / 2f
    val nut = x + p.nut * k
    val end = nut + 250f * dp
    fun at(px: Float, py: Float) = Offset(x + px * k, y + py * k)
}

/**
 * The strings to tune, on the player's own head as it stands in their hands: each peg named, the one
 * to turn lit from its post over the nut, and in mint for good once it is in tune. Beside each
 * string, along the neck, its pitch.
 */
@Composable
internal fun TunerHead(t: Tuner, ask: Int, now: () -> Long, modifier: Modifier) {
    val mine = MyAxe.bass
    val plan = remember(mine) { AxePlan(false, mine) }
    val words = rememberTextMeasurer()
    val laid = remember { HashMap<String, TextLayoutResult>() }
    val line = remember { Path() }
    Box(modifier) {
        // (the head itself, still, its neck running out into the dark)
        Spacer(Modifier.fillMaxSize().graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen).drawWithCache {
            val g = HeadPlace(plan, size.width, size.height, density)
            onDrawBehind {
                clipRect(right = g.end) { inset(g.x, g.y, size.width - g.x - AxePlan.WIDE * g.k, size.height - g.y - AxePlan.HIGH * g.k) { axe(plan, 0f) } }
                drawRect(Brush.horizontalGradient(listOf(Color.Black, Color.Transparent), g.nut + 60.dp.toPx(), g.end), Offset(g.nut + 60.dp.toPx(), 0f), Size(size.width, size.height), blendMode = BlendMode.DstIn)
            }
        })
        val glow = mine.finish.glow
        val won = t.tuned.map { done -> animateFloatAsState(if (done) 1f else 0f, spring(dampingRatio = 0.45f, stiffness = 380f), label = "DojoPeg").value }
        val on = if (t.heard) t.string else -1
        val hold = t.hold
        val inTune = t.inTune
        Canvas(Modifier.fillMaxSize()) {
            val g = HeadPlace(plan, size.width, size.height, density)
            val time = now()
            val gap = (0 until plan.n - 1).minOf { i -> val a = plan.posts[i]; val b = plan.posts[i + 1]; kotlin.math.hypot(a.first - b.first, a.second - b.second) } * g.k
            val r = minOf(21.dp.toPx(), gap / 2f - 1.5.dp.toPx())
            fun say(text: String, sp: Float, c: Color, heavy: Boolean = true) = laid.getOrPut("$text$sp${c.value}") { words.measure(text, TextStyle(color = c, fontSize = sp.sp, fontFamily = if (heavy) Heavy else Digits)) }
            // the strings that have something to say, from post to nut and along the neck
            for (i in 0 until plan.n) {
                val p = plan.posts[i]
                val c = if (won[i] > 0.02f || (i == on && inTune)) Mint else if (i == on) Color.White else if (i == ask) glow else continue
                val a = if (i == on) 1f else if (i == ask) 0.55f + 0.35f * sin(time / 420.0).toFloat() else 0.85f * won[i].coerceIn(0f, 1f)
                val post = g.at(p.first, p.second)
                val nut = g.at(plan.nut, plan.stringY(i, plan.nut))
                val far = Offset(g.end - 8.dp.toPx(), g.y + plan.stringY(i, plan.nut + (g.end - g.nut) / g.k) * g.k)
                val wide = (if (i == on) 3.4f else 2.6f).dp.toPx()
                val swing = if (i == on) 2.6.dp.toPx() * sin(time * 0.09f) else 0f
                // (one line, bowed as it rings: drawn in two halves its middle showed as a bead)
                line.rewind()
                line.moveTo(post.x, post.y); line.lineTo(nut.x, nut.y)
                line.quadraticBezierTo((nut.x + far.x) / 2f, (nut.y + far.y) / 2f + swing * 2f, far.x, far.y)
                val al = a.coerceIn(0f, 1f)
                for ((w, k) in STRANDS) drawPath(line, Brush.horizontalGradient(0f to c.copy(alpha = al * k), 0.45f to c.copy(alpha = al * k), 1f to c.copy(alpha = 0.12f * al * k), startX = post.x, endX = far.x), style = Stroke(wide * w, cap = StrokeCap.Round))
            }
            // the pegs, each with its string's name
            for (i in 0 until plan.n) {
                val p = plan.posts[i]
                val c = g.at(p.first, p.second)
                val done = won[i]
                val here = i == on
                val rr = r * (1f + 0.08f * done + if (here) 0.06f else 0f)
                drawCircle(Color.Black.copy(alpha = 0.35f), rr + 1.5.dp.toPx(), c + Offset(0f, 1.5.dp.toPx()))
                drawCircle(lerp(Color(0xFF0C1427), Mint, done.coerceIn(0f, 1f)), rr, c)
                if (i == ask) {
                    val b = 0.5f + 0.5f * sin(time / 420.0).toFloat()
                    drawCircle(glow.copy(alpha = 0.18f + 0.18f * b), rr + 5.dp.toPx() * b, c, style = Stroke(4.dp.toPx()))
                    drawCircle(lerp(glow, Color.White, 0.35f), rr, c, style = Stroke(2.5.dp.toPx()))
                } else drawCircle(if (here) Color.White else lerp(Color.White.copy(alpha = 0.45f), Mint, done.coerceIn(0f, 1f)), rr, c, style = Stroke((if (here) 2.6f else 1.6f).dp.toPx()))
                if (here && hold > 0f && done < 0.5f) drawArc(Mint, -90f, 360f * hold, false, c - Offset(rr, rr), Size(rr * 2f, rr * 2f), style = Stroke(3.5.dp.toPx(), cap = StrokeCap.Round))
                val tl = say(t.name(i), if (r < 17.dp.toPx()) 16f else 20f, if (done > 0.5f) Ink else Color.White)
                drawText(tl, topLeft = Offset(c.x - tl.size.width / 2f, c.y - tl.size.height / 2f))
            }
            // and past the neck, its pitch (in the strings' own order, the low one at the foot)
            val tall = 24.dp.toPx()
            for (i in 0 until plan.n) {
                val y = g.y + AxePlan.MID * g.k + ((plan.n - 1) / 2f - i) * tall
                val c = if (t.tuned[i]) Mint else if (i == on || i == ask) Color.White else Soft
                val nm = say(t.name(i), 15f, c)
                val hz = say("%.1f Hz".format(java.util.Locale.US, Theory.hz(t.strings[i].toFloat())), 15f, c, heavy = false)
                val x = g.end + 18.dp.toPx()
                drawText(nm, topLeft = Offset(x, y - nm.size.height / 2f))
                drawText(hz, topLeft = Offset(x + 24.dp.toPx(), y - hz.size.height / 2f))
                if (t.tuned[i]) tick(Offset(x + 96.dp.toPx(), y), 5.dp.toPx(), Mint)
            }
        }
    }
}

/** A lit string: its light, then itself. */
private val STRANDS = listOf(4f to 0.22f, 1f to 1f)

private fun DrawScope.tick(c: Offset, r: Float, color: Color) {
    drawLine(color, c + Offset(-r, 0f), c + Offset(-r * 0.25f, r * 0.75f), 2.2.dp.toPx(), StrokeCap.Round)
    drawLine(color, c + Offset(-r * 0.25f, r * 0.75f), c + Offset(r, -r * 0.8f), 2.2.dp.toPx(), StrokeCap.Round)
}
