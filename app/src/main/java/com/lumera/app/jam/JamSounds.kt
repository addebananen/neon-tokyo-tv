package com.lumera.app.jam

import android.util.Log
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lumera.app.dojo.NeckWood
import com.lumera.app.dojo.Neck
import com.lumera.app.dojo.WoodPlace
import com.lumera.app.os.OsAccess
import com.lumera.app.os.OsSwitch
import kotlin.math.floor

// The panel's two lines that are played on: the sounds, lying on the player's own neck as frets, and
// the drummer who waits for four notes.

private val TALL = 100.dp
/** The nut and a breath after it: the first fret begins here, so all of them are as wide. */
private val NUT = 7.dp

/** The strings' heights on the neck ([n] of them, the lowest at the bottom), as parts of it. */
private fun stringAt(s: Int, n: Int) = 1f - (s + 0.5f) / n

/** The two rows of names: each between the two outer strings of its side. */
private fun rowAt(row: Int, n: Int) = if (row == 0) 1f / n else 1f - 1f / n

/**
 * The sounds on the first frets of the player's own neck: the remote's digits are the frets, the one
 * that plays is pressed down in the instrument's colour and its two strings are lit to the bridge.
 */
@Composable
internal fun SoundNeck(accent: Color) {
    val guitar = Jam.guitar
    val modes = Jam.modes
    val cols = if (guitar) 5 else 4
    val n = MyAxe.open(guitar).size
    val board = MyAxe.of(guitar).board
    val low = if (guitar) 0 else Neck.low
    Box(Modifier.fillMaxWidth().height(TALL)) {
        NeckWood(1..cols, (low until low + n).toList(), 12.dp, Modifier.fillMaxSize(), light = 1.7f, guitar = guitar) { s ->
            WoodPlace(Rect(0f, 0f, s.width, s.height), s.height / n) { s.height * stringAt(it - low, n) }
        }
        val at = Jam.mode.coerceIn(0, (modes.size - 1).coerceAtLeast(0))
        val live = Jam.live
        Spacer(Modifier.fillMaxSize().graphicsLayer().drawBehind {
            val nut = NUT.toPx()
            val cell = (size.width - nut) / cols
            val line = 1.dp.toPx()
            // (the nut, the frets, and the one dot a real neck has here)
            drawRoundRect(Color.White.copy(alpha = 0.7f), Offset.Zero, Size(3.dp.toPx(), size.height), CornerRadius(1.5.dp.toPx()))
            for (i in 1 until cols) {
                drawRect(Color.Black.copy(alpha = 0.35f), Offset(nut + i * cell + line, 0f), Size(1.5f * line, size.height))
                drawRect(Color.White.copy(alpha = 0.30f), Offset(nut + i * cell - line / 2f, 0f), Size(1.5f * line, size.height))
            }
            for (f in intArrayOf(2, 4)) if (f < cols) drawCircle(board.inlay.copy(alpha = 0.34f), 3.5.dp.toPx(), Offset(nut + (f + 0.5f) * cell, size.height / 2f))
            for (s in 0 until n) {
                val y = size.height * stringAt(s, n)
                val t = ((if (guitar) 1.7f else 2.4f) - s * (if (guitar) 0.18f else 0.35f)).coerceAtLeast(0.8f).dp.toPx()
                drawRect(Color.Black.copy(alpha = 0.30f), Offset(0f, y + t / 2f), Size(size.width, t))
                drawRect(Color.White.copy(alpha = 0.26f), Offset(0f, y - t / 2f), Size(size.width, t))
                // (lit from the fret that is held on to the bridge)
                val row = at / cols
                if ((if (row == 0) s >= n - 2 else s < 2)) {
                    val x = nut + (at % cols + 0.5f) * cell
                    drawRect(lerp(accent, Color.White, 0.25f).copy(alpha = if (live) 0.95f else 0.45f), Offset(x, y - t / 2f), Size(size.width - x, t))
                }
            }
        })
        Column(Modifier.fillMaxSize().padding(start = NUT)) {
            modes.chunked(cols).forEachIndexed { r, line ->
                Row(Modifier.fillMaxWidth().height(TALL / 2)) {
                    line.forEach { m ->
                        // (between its own two strings, not in the middle of its half)
                        Box(Modifier.weight(1f).height(TALL / 2).graphicsLayer { translationY = TALL.toPx() * (rowAt(r, n) - (0.25f + 0.5f * r)) }, contentAlignment = Alignment.Center) {
                            Sound(m, Jam.mode == m.index, JamPanel.page == JamPage.Main && JamPanel.row == JamRow.Modes && JamPanel.col == m.index, accent, if (n == 6) 28 else 34)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Sound(m: JamMode, chosen: Boolean, focused: Boolean, accent: Color, tall: Int) {
    val lit by animateFloatAsState(if (focused) 1f else 0f, spring(dampingRatio = 1f, stiffness = 700f), label = "JamTile")
    val on by animateFloatAsState(if (chosen) 1f else 0f, tween(160), label = "JamTileOn")
    // (says once the chosen mode in focus has turned into the plate: the CI shoots it then)
    val told = remember(focused, chosen) { booleanArrayOf(!(focused && chosen)) }
    val held = lit
    val down = on
    Box(
        Modifier.fillMaxWidth().padding(horizontal = if (Jam.guitar) 3.dp else 5.dp).height(tall.dp).gives(JamPanel.give, focused)
            .graphicsLayer { val s = 1f + 0.05f * held; scaleX = s; scaleY = s }
            .drawBehind {
                if (!told[0] && held > 0.98f && down > 0.98f) { told[0] = true; Log.i("JamPanel", "drawn mode ${m.name}") }
                val r = CornerRadius(size.height / 2f)
                if (down > 0f && held < 1f) {
                    drawRoundRect(Color.Black.copy(alpha = 0.35f * down), Offset(0f, 1.5.dp.toPx()), size, r)
                    drawRoundRect(accent.copy(alpha = down), cornerRadius = r)
                }
                if (held > 0f) drawRoundRect(Color.White.copy(alpha = held), cornerRadius = r)
                // (the one that plays, under the white plate: its colour's dot where its number was)
            },
        contentAlignment = Alignment.Center
    ) {
        val dark = held > 0.5f || down > 0.5f
        val ink = if (dark) Ink else Color.White
        Row(verticalAlignment = Alignment.CenterVertically) {
            // its key: the remote's digits pick the sound from anywhere
            if (chosen && held > 0.5f) Spacer(Modifier.size(7.dp).drawBehind { drawCircle(lerp(accent, Ink, 0.15f)) })
            else PanelWords(if (m.index == 9) "0" else "${m.index + 1}", 10.5.sp, ink.copy(alpha = if (dark) 0.6f else 0.62f), shade = !dark)
            Spacer(Modifier.width(if (Jam.guitar) 3.dp else 5.dp))
            PanelWords(m.name, if (Jam.guitar) 11.5.sp else 13.sp, ink, shade = !dark)
        }
    }
}

/**
 * The drummer's line, in the song's place while nothing else plays. Waiting: four broken rings, one
 * filled for each note heard. Playing: the tempo he took from the player, and his bar going by.
 */
@Composable
internal fun DrumLine(accent: Color, focused: Boolean) {
    val lit by animateFloatAsState(if (focused) 1f else 0f, spring(dampingRatio = 1f, stiffness = 700f), label = "JamDrumLine")
    val plate = lit > 0.5f
    val ink = if (plate) Ink else Color.White
    val own = if (plate) lerp(accent, Ink, 0.25f) else accent
    val on = Drummer.on
    val l = Drummer.look
    val told = remember(focused, on, l.mood) { booleanArrayOf(false) }
    Row(
        Modifier.fillMaxWidth().height(50.dp).gives(JamPanel.give, focused).plate(14.dp) { lit }
            .drawBehind {
                if (!told[0] && (lit - (if (focused) 1f else 0f)).let { it * it } < 0.01f) {
                    told[0] = true
                    Log.i("JamPanel", "drawn drummer ${if (focused) "focused" else "rest"} ${l.mood}")
                }
            }
            .padding(start = 12.dp, end = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        PanelWords("Drummer", 12.5.sp, ink, Modifier.width(LABEL), shade = !plate)
        when {
            Drummer.barred -> PanelWords("Rests while Bass Dojo is open", 12.5.sp, ink.copy(alpha = 0.6f), Modifier.weight(1f), shade = !plate)
            !on -> PanelWords("Off", 12.5.sp, ink.copy(alpha = 0.6f), Modifier.weight(1f), shade = !plate)
            l.mood <= DrumMood.Hearing -> {
                Row(Modifier.padding(end = 12.dp)) {
                    for (i in 0 until 4) {
                        val got by animateFloatAsState(if (i < l.heard) 1f else 0f, spring(dampingRatio = 0.5f, stiffness = 900f), label = "JamFour")
                        Spacer(Modifier.padding(end = 7.dp).size(13.dp).drawBehind {
                            val r = size.minDimension / 2f
                            val w = 1.6.dp.toPx()
                            val p = (2 * Math.PI * (r - w / 2f) / 8).toFloat()
                            if (got < 1f) drawCircle(ink.copy(alpha = 0.75f * (1f - got).coerceIn(0f, 1f)), r - w / 2f, style = Stroke(w, pathEffect = PathEffect.dashPathEffect(floatArrayOf(p * 0.6f, p * 0.4f))))
                            if (got > 0f) drawCircle(own.copy(alpha = got.coerceIn(0f, 1f)), r * got)
                        })
                    }
                }
                PanelWords(if (focused) "" else if (Jam.live) Drummer.words(l) else "Ready when you play", 12.5.sp, ink.copy(alpha = 0.8f), Modifier.weight(1f), shade = !plate)
            }
            else -> {
                PanelWords("${l.bpm(Jam.sampleRate())}", 26.sp, if (l.mood == DrumMood.Playing) ink else ink.copy(alpha = 0.55f), shade = !plate)
                Spacer(Modifier.width(4.dp))
                PanelWords("BPM", 10.5.sp, ink.copy(alpha = 0.6f), Modifier.padding(top = 8.dp), shade = !plate)
                Spacer(Modifier.width(12.dp))
                Bar(l, own, ink, Modifier.width(88.dp).height(22.dp))
                Spacer(Modifier.width(10.dp))
                // (the switch takes the words' place in focus: the line under the neck says them there)
                if (!focused) PanelWords(when (l.mood) { DrumMood.Playing -> if (l.counting) "Counts in" else "With you"; DrumMood.Holding -> "Stopping"; else -> "Waits" }, 12.sp, ink.copy(alpha = 0.7f), Modifier.weight(1f), shade = !plate)
                else Spacer(Modifier.weight(1f))
            }
        }
        if (focused && !Drummer.barred) {
            Spacer(Modifier.width(8.dp))
            OsSwitch(on, { lit })
        }
    }
}

/** His bar: eight places, tall on the beats, filled where his kick is, outlined where his snare is, and the one sounding now lit. Counting in, the beats go by alone. */
@Composable
private fun Bar(l: DrumLook, own: Color, ink: Color, modifier: Modifier) {
    val going = l.mood == DrumMood.Playing || l.mood == DrumMood.Holding
    var frame by remember { mutableLongStateOf(Jam.frame()) }
    LaunchedEffect(going) { while (going) withFrameNanos { frame = Jam.frame() } }
    val still = OsAccess.still
    Spacer(modifier.graphicsLayer().drawBehind {
        // (read here and nowhere above: the bar is drawn sixty times a second, never composed)
        val beat = l.beat(frame)
        val counting = l.countIn(frame) > 0
        val step = size.width / 8f
        val w = 5.dp.toPx()
        val here = if (going) Math.floorMod(floor(beat * 2.0).toLong(), 8L).toInt() else -1
        // (struck, and dying away until the next)
        val since = ((beat * 2.0) - floor(beat * 2.0)).toFloat()
        for (i in 0 until 8) {
            val onBeat = i % 2 == 0
            val kick = !counting && l.kicks shr i and 1 == 1
            val a = if (i == here && (!counting || onBeat)) (if (still) 1f else 1f - 0.7f * since) else 0f
            val h = size.height * ((if (onBeat) 0.62f else 0.34f) + 0.38f * a)
            val c = if (kick) own else ink.copy(alpha = if (onBeat) 0.42f else 0.26f)
            val to = lerp(c, if (ink == Ink) Ink else Color.White, 0.65f * a)
            val o = Offset(i * step + (step - w) / 2f, (size.height - h) / 2f)
            val snare = !counting && !kick && (i == 2 || i == 6)
            val line = 1.5.dp.toPx()
            if (snare && a < 0.35f) drawRoundRect(own, o + Offset(line / 2f, line / 2f), Size(w - line, h - line), CornerRadius(w / 2f), style = Stroke(line))
            else drawRoundRect(if (snare) lerp(own, if (ink == Ink) Ink else Color.White, 0.65f * a) else to, o, Size(w, h), CornerRadius(w / 2f))
        }
    })
}
