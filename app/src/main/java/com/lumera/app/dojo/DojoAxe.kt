package com.lumera.app.dojo

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.drawText
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lumera.app.jam.AxePlan
import com.lumera.app.jam.AxeRows
import com.lumera.app.jam.LiveAxe
import com.lumera.app.jam.MyAxe
import com.lumera.app.jam.accentOf
import com.lumera.app.jam.gives
import com.lumera.app.jam.ownerOf

/**
 * The player's bass, whole across the wall, and what it can wear. It hangs in its own light over
 * the Dojo's floor, and answers as it is played: the string plucked swings from the fret held.
 */
@Composable
internal fun AxeScreen() {
    val axe = MyAxe.bass
    Box(Modifier.fillMaxSize()) {
        DojoBackdrop(accentOf(false))
        Column(Modifier.fillMaxSize().padding(horizontal = SIDE, vertical = 26.dp)) {
            // (the words up in the corner the head leaves free, so the bass has the room under them)
            Box(Modifier.fillMaxWidth()) {
                Column {
                    Say(ownerOf(false), 28.sp, font = Display)
                    Spacer(Modifier.height(2.dp))
                    Say(MyAxe.wornMost(false) ?: "Left and right try one on · every page wears it", 13.sp, color = Soft)
                    MyAxe.setLine(false)?.let { Spacer(Modifier.height(3.dp)); Say(it, 13.sp, color = Soft) }
                    DojoProgress.beltMark()?.let { c -> Spacer(Modifier.height(4.dp)); Say("${DojoProgress.belt().name} at the 12th fret", 13.sp, color = c, font = Heavy) }
                }
                Column(Modifier.align(Alignment.TopEnd).padding(top = 10.dp), horizontalAlignment = Alignment.End) {
                    Row(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(9.dp)) { for (n in MyAxe.names(false)) NoteName(n, 15.sp, color = Soft, font = Heavy) }
                    MyAxe.story(false)?.let { Spacer(Modifier.height(5.dp)); Say(it, 13.sp, color = Soft) }
                }
                // (its head under the first letter of its name, the choices under its head: one line down the page)
                LiveAxe(false, Modifier.padding(top = 36.dp).offset(x = (-6).dp).width(752.dp).aspectRatio(AxePlan.WIDE / AxePlan.HIGH), DojoNav.axe.moved, tell = true, editor = DojoNav.axe)
            }
            Spacer(Modifier.weight(1f))
            Row(verticalAlignment = Alignment.Bottom) {
                AxeRows(DojoNav.axe, false, big = true, modifier = Modifier.weight(1f))
                DojoKeys("Hold OK" to if (MyAxe.changedSet) "Old strings" else "New strings", "OK" to "Done")
            }
        }
        // (its knock, over the keys: the one place beside the rows that nothing stands in)
        val seen by animateFloatAsState(if (DojoNav.axe.row == com.lumera.app.jam.AxeRow.Knock) 1f else 0f, androidx.compose.animation.core.tween(180), label = "DojoKnock")
        if (seen > 0f) KnockCard(Modifier.align(Alignment.BottomEnd).padding(end = SIDE, bottom = 62.dp).graphicsLayer { alpha = seen; translationY = (1f - seen) * 10.dp.toPx() })
    }
}

/**
 * The player's knock, drawn as it is played: its notes on one string, each as far from the last as it
 * comes after it. Being taught it fills as they play; known, a light runs through it.
 */
@Composable
private fun KnockCard(modifier: Modifier) {
    val own = accentOf(false)
    val k = com.lumera.app.jam.JamKnock
    val learning = k.learning
    // (asked for once more: its first take as the broken places it is to be played on)
    val asked = if (learning != null) k.take?.notes else null
    val notes = learning ?: k.knock?.notes
    val rests = learning == null && k.does == com.lumera.app.jam.KnockFor.Off
    val lit = androidx.compose.runtime.remember { androidx.compose.animation.core.Animatable(0f) }
    androidx.compose.runtime.LaunchedEffect(k.knownAt) { if (k.knownAt > 0L && android.os.SystemClock.uptimeMillis() - k.knownAt < 1_500L) { lit.snapTo(1f); lit.animateTo(0f, androidx.compose.animation.core.tween(1_100)) } }
    val words = androidx.compose.ui.text.rememberTextMeasurer()
    val n = learning?.size ?: 0
    val said = k.said
    val (head, under) = when {
        learning != null && !com.lumera.app.jam.Jam.live -> "Plug the bass in to teach it" to "Then play three to five notes"
        said != null && n == 0 -> said.head to said.under
        learning != null && n == 0 && asked != null -> "Once more, the same" to "Twice alike, and it is yours"
        learning != null && n == 0 -> "Play three to five notes" to "In a rhythm of your own"
        learning != null && n < com.lumera.app.jam.Knock.LEAST -> (if (n == 1) "Two more at least" else "One more at least") to "Five at most"
        learning != null -> "Now let it be quiet" to if (asked != null) "Twice alike, and it is yours" else "Then you play it once more"
        notes != null && rests -> "Your knock rests" to "Left and right pick what it does"
        notes != null -> "Your knock" to "From anywhere, it ${k.does.does}"
        else -> "A knock of your own" to "A few notes, from any screen: pick what they do"
    }
    // (one height whatever it says: it jumped in the moment they played, critic 24)
    Column(
        modifier.size(262.dp, 138.dp).drawBehind {
            val r = CornerRadius(20.dp.toPx())
            drawRoundRect(Color(0xFF0A1226).copy(alpha = 0.86f), cornerRadius = r)
            drawRoundRect(androidx.compose.ui.graphics.lerp(Color.White.copy(alpha = 0.14f), own, lit.value), cornerRadius = r, style = Stroke((1f + 1.5f * lit.value).dp.toPx()))
        }.padding(start = 16.dp, end = 16.dp, top = 13.dp, bottom = 12.dp)
    ) {
        Say(head, 16.sp, font = Heavy)
        Spacer(Modifier.height(3.dp))
        Say(under, 12.sp, color = Soft, lines = 2)
        Spacer(Modifier.weight(1f))
        Spacer(Modifier.fillMaxWidth().height(40.dp).drawBehind {
            val y = size.height / 2f; val r = 13.dp.toPx()
            val from = r + 2.dp.toPx(); val to = size.width - from
            drawLine(androidx.compose.ui.graphics.lerp(own, Color.White, 0.72f).copy(alpha = 0.5f), Offset(0f, y), Offset(size.width, y), 2.2.dp.toPx(), androidx.compose.ui.graphics.StrokeCap.Round)
            val dash = Stroke(2.dp.toPx(), pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(4.5.dp.toPx(), 3.5.dp.toPx())))
            fun place(x: Float, a: Float) { drawCircle(Color(0xFF0A1226), r, Offset(x, y)); drawCircle(own.copy(alpha = a), r, Offset(x, y), style = dash) }
            // (its own time, and never one note on top of another)
            val long = maxOf((asked ?: notes)?.lastOrNull()?.at ?: 0f, notes?.lastOrNull()?.at ?: 0f, if (learning != null && asked == null) 2.4f else 0.01f)
            fun spots(l: List<com.lumera.app.jam.Knock.Note>): List<Float> { var last = -9999f; return l.map { val x = (from + (to - from) * it.at / long).coerceAtLeast(last + 2.2f * r).coerceAtMost(to); last = x; x } }
            if (asked != null) for (x in spots(asked)) place(x, 1f)
            // (the places of three: asked for, as everywhere here)
            else if (notes.isNullOrEmpty()) for (f in floatArrayOf(0.1f, 0.45f, 0.65f)) place(from + (to - from) * f, if (learning != null) 1f else 0.45f)
            val a = if (rests) 0.5f else 1f
            if (notes != null) for ((i, x) in spots(notes).withIndex()) {
                val c = Offset(x, y)
                drawCircle(Color(0xFF0A1226), r, c)
                drawCircle(own.copy(alpha = (0.25f + 0.3f * lit.value) * a), r * (1.3f + 0.4f * lit.value), c)
                drawCircle(own.copy(alpha = a), r, c)
                // (the flat in the OS's own hand, as on every other ring)
                val name = Theory.pcName(notes[i].midi)
                val l = words.measure(name.take(1), androidx.compose.ui.text.TextStyle(color = Ink, fontSize = 14.sp, fontFamily = Heavy))
                val flat = if (name.length > 1) 14.sp.toPx() * 0.36f else 0f
                drawText(l, topLeft = Offset(x - (l.size.width + flat) / 2f, y - l.size.height / 2f))
                if (flat > 0f) flatSign(Offset(x + (l.size.width - flat) / 2f + 1.dp.toPx(), y + 14.sp.toPx() * 0.34f), 14.sp.toPx() * 0.72f, Ink)
            }
        })
    }
}

/** The bass at the head of the Dojo's home: the player's own, and with OK the page where it is made. */
@Composable
internal fun OwnBass(focused: Boolean, modifier: Modifier = Modifier) {
    val lit by animateFloatAsState(if (focused) 1f else 0f, spring(dampingRatio = 0.8f, stiffness = 500f), label = "DojoOwn")
    val glow = accentOf(false)
    Box(
        modifier.gives(DojoNav.give, focused).graphicsLayer { val s = 1f + 0.05f * lit; scaleX = s; scaleY = s }.drawBehind {
            if (lit < 0.01f) return@drawBehind
            drawRoundRect(glow.copy(alpha = 0.12f * lit), cornerRadius = CornerRadius(18.dp.toPx()))
            focusRim(lit, 18.dp.toPx())
        }.padding(horizontal = 8.dp, vertical = 3.dp)
    ) { LiveAxe(false, Modifier.width(150.dp).aspectRatio(AxePlan.WIDE / AxePlan.HIGH), glow = 0.5f) }
}

/** Under the skills while the bass is in focus. */
@Composable
internal fun OwnBassLine() {
    val a = MyAxe.bass
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(4.dp).height(34.dp).drawBehind { drawRoundRect(accentOf(false), cornerRadius = CornerRadius(2.dp.toPx())) })
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Say(ownerOf(false), 16.sp, font = Heavy)
            Say(MyAxe.story(false) ?: "${a.finish.label} · ${MyAxe.shapes(false)[a.shape].lowercase()} body · ${a.board.label.lowercase()} neck · ${a.strings} strings", 13.sp, color = Soft)
        }
        DojoKeys("OK" to "Change it", soundKeys())
    }
}
