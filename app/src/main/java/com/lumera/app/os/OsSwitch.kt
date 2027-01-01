package com.lumera.app.os

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/** What is on or chosen, everywhere in the OS: the blue of its neon, dark enough under white. */
object OsOn {
    val from = Color(0xFF2B6BFF)
    val to = Color(0xFF14A9F2)
    /** The same as one colour, for a mark on a white plate. */
    val ink = Color(0xFF1668E8)
    /** The same as a light, for a line, a small mark or a word on the night: how far something has run, what is chosen. */
    val light = Color(0xFF5FB7FF)
    /** [light] in this OS, the TV app's cyan in the TV app: for the pages the two share. */
    val lit: Color get() = if (NeonOs.active) light else Color(0xFF3EF0FF)
}

/**
 * Neon Tokyo OS: the one switch, wherever something is on or off (Settings, the Control Center).
 * It fills with the OS's neon blue as it goes on, its knob stretching on the way over like a drop
 * of water. [lit]: how far its row is a white plate (0 on the night, 1 on white). Increase contrast
 * writes the bar and the ring in it, so its side is never told by colour alone.
 */
@Composable
fun OsSwitch(on: Boolean, lit: () -> Float, modifier: Modifier = Modifier) {
    // (the knob leads and its tail follows: apart on the way, one round knob at each end)
    val lead by animateFloatAsState(if (on) 1f else 0f, if (OsAccess.still) snap() else spring(dampingRatio = 0.82f, stiffness = 900f), label = "OsSwitchLead")
    val tail by animateFloatAsState(if (on) 1f else 0f, if (OsAccess.still) snap() else spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessMediumLow * 1.1f), label = "OsSwitchTail")
    val marks = OsAccess.contrast
    Canvas(modifier.size(width = 42.dp, height = 25.dp).semantics { contentDescription = if (on) "On" else "Off" }) {
        val l = lit()
        val r = CornerRadius(size.height / 2f)
        val full = tail.coerceIn(0f, 1f)
        val off = lerp(Color.White.copy(alpha = if (marks) 0.3f else 0.2f), Color(0xFF0A1222).copy(alpha = if (marks) 0.5f else 0.34f), l)
        if (full < 1f) drawRoundRect(off, cornerRadius = r, alpha = 1f - full)
        if (full > 0f) {
            drawRoundRect(Brush.horizontalGradient(listOf(OsOn.from, OsOn.to)), cornerRadius = r, alpha = full)
            // (a thin light along the tube's top, as glass has)
            drawRoundRect(Color.White.copy(alpha = 0.22f * full), topLeft = Offset(0.5.dp.toPx(), 0.5.dp.toPx()), size = Size(size.width - 1.dp.toPx(), size.height - 1.dp.toPx()), cornerRadius = r, style = Stroke(1.dp.toPx()))
        }
        val pad = 2.5.dp.toPx()
        val d = size.height - 2 * pad
        val way = size.width - 2 * pad - d
        if (marks) {
            val w = 1.8.dp.toPx()
            if (full > 0.5f) drawLine(Color.White, Offset(pad + d * 0.42f, size.height * 0.34f), Offset(pad + d * 0.42f, size.height * 0.66f), w)
            else drawCircle(Color.White, size.height * 0.15f, Offset(size.width - pad - d * 0.42f, size.height / 2f), style = Stroke(w))
        }
        val a = pad + way * minOf(lead, tail)
        val b = pad + way * maxOf(lead, tail) + d
        drawRoundRect(Color(0xFF040A20).copy(alpha = 0.26f), topLeft = Offset(a, pad + 1.dp.toPx()), size = Size(b - a, d), cornerRadius = CornerRadius(d / 2f))
        drawRoundRect(Color.White, topLeft = Offset(a, pad), size = Size(b - a, d), cornerRadius = CornerRadius(d / 2f))
    }
}

/**
 * A switch that turns at the press: [shown] is what the row draws, [press] turns it round and has
 * the row's own work done after the frame that shows it. Pressed again meanwhile, the last wish
 * counts; should the setting not take, the switch goes back by itself in a moment.
 */
class OsTurn internal constructor() {
    internal var wish by mutableStateOf<Boolean?>(null)
    internal var truth = false
    val shown: Boolean get() = wish ?: truth
    fun press() { wish = !shown }
}

/** [on]: the setting as it is; [act] turns it round. */
@Composable
fun rememberOsTurn(key: Any?, on: Boolean, act: () -> Unit): OsTurn {
    val turn = remember(key) { OsTurn() }
    turn.truth = on
    val now by rememberUpdatedState(on)
    val work by rememberUpdatedState(act)
    LaunchedEffect(turn, turn.wish) {
        val w = turn.wish ?: return@LaunchedEffect
        withFrameNanos { }
        if (now != w) work()
        withTimeoutOrNull(1_500) { snapshotFlow { now }.first { it == w } }
        turn.wish = null
    }
    return turn
}
