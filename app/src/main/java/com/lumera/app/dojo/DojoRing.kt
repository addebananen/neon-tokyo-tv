package com.lumera.app.dojo

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lumera.app.jam.Jam
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Let it ring: with a bass in, the hands stay on it. Wherever the Dojo asks what next, each choice
 * has an open string, the first the low E, then A, then D. Plucked and left to ring, the string
 * fills its choice; once full it is chosen. A hand laid on the string takes it back. Nobody has to
 * put the bass down to reach for the remote between two lessons.
 */
internal object LetRing {
    /** How long a string rings before it has chosen. */
    const val HOLD_MS = 1_150L
    /** The strings of the choices, by their number on the neck (in Drop D the third is the G: one D is enough to tell apart). */
    private fun of(i: Int) = if (i == 2 && Theory.drop > 0) 3 else i

    /** The choice whose string rings now, -1 none, and how far it has come. */
    var at by mutableIntStateOf(-1)
        internal set
    var fill by mutableFloatStateOf(0f)
        internal set
    /** The choices show their strings to a real bass (and in the CI's pictures). */
    var shown by mutableStateOf(false)

    val on: Boolean get() = Jam.live && (!Jam.simulated || shown)

    /** The string of choice [i], or null where it has none. */
    fun string(i: Int): String? = if (on && i in 0..2) Theory.letterOf(of(i)) else null

    /** The choice [midi] rings for, among [n]; -1 for any other note. */
    fun choice(midi: Int, n: Int): Int = (0 until n.coerceAtMost(3)).firstOrNull { midi == Theory.openOf(of(it)) } ?: -1

    /** (the choice let go runs back where it stood, not under the next one's name) */
    private var was = -1
    fun fillOf(i: Int): Float { if (at >= 0) was = at; return if (i >= 0 && was == i) fill else 0f }

    /** For the CI's pictures alone: choice [i]'s string held at [f] of its way (-1: let go). */
    internal var posed = false
        private set
    fun pose(i: Int, f: Float) { shown = true; posed = i >= 0; at = i; fill = f }
}

/** The silence before a pluck that chooses. */
private const val QUIET_MS = 700L

/**
 * Listens while a page with [n] choices waits: [focus] as a choice's string is plucked (the remote's
 * place goes there with it), [pick] once it has rung its time. [key]: what the page is now.
 */
@Composable
internal fun LetRingLoop(key: Any?, n: Int, focus: (Int) -> Unit, pick: (Int) -> Unit) {
    val focusing by rememberUpdatedState(focus)
    val picking by rememberUpdatedState(pick)
    val on = LetRing.on
    LaunchedEffect(key, n, on) {
        if (!on || n <= 0) return@LaunchedEffect
        // (plucks alone: a string still ringing as this page came, read as a new pitch, would choose)
        val ear = DojoEar(slides = false)
        val onsets = ArrayList<Onset>()
        val notes = ArrayList<Heard>()
        try {
            ear.reset()
            // one note by itself chooses, a riff never: the string is plucked after a silence, and
            // any pluck while it rings lets go until the next silence
            val quiet = (QUIET_MS * Jam.sampleRate() / 1000f).toLong()
            var pluck = Jam.frame()
            var alone = false
            var midi = -1
            var from = 0L
            var gone = 0L
            var last = 0L
            while (true) {
                val t = withFrameMillis { it }
                if (LetRing.posed) continue
                val dt = if (last == 0L) 0L else t - last
                last = t
                onsets.clear(); notes.clear()
                ear.poll(onsets, notes)
                for (o in onsets) { alone = o.frame - pluck > quiet; pluck = o.frame; LetRing.at = -1 }
                for (h in notes) {
                    if (!alone || h.frame != pluck || abs(h.cents) > 45f) continue
                    // (somebody at the remote a moment ago: the place it put the focus stays)
                    val c = if (android.os.SystemClock.uptimeMillis() - DojoNav.keyAt < 1_200L) -1 else LetRing.choice(h.midi, n)
                    if (c < 0) continue
                    LetRing.fill = 0f; midi = h.midi; from = t - 130L; gone = 0L
                    focusing(c)
                    LetRing.at = c
                }
                if (LetRing.at >= 0) {
                    // (a fading low string is read an octave up at times: still it)
                    val now = Jam.note
                    val sounds = now != null && Math.floorMod(Theory.written(now.midi.roundToInt()) - midi, 12) == 0
                    // (a hand on the string: it stands where it came to, and a moment later runs back)
                    if (sounds) gone = 0L else { gone += dt.coerceAtMost(60L); from += dt }
                    if (gone > 90L) LetRing.at = -1
                    else if (sounds) {
                        LetRing.fill = ((t - from) / LetRing.HOLD_MS.toFloat()).coerceIn(0f, 1f)
                        if (LetRing.fill >= 1f) {
                            val c = LetRing.at
                            android.util.Log.i("BassDojo", "let ring: ${LetRing.string(c)}")
                            DojoNav.give.press(); DojoNav.give.release()
                            picking(c)
                            return@LaunchedEffect
                        }
                    }
                } else if (LetRing.fill > 0f) LetRing.fill = (LetRing.fill - dt.coerceAtMost(100L) / 180f).coerceAtLeast(0f)
            }
        } finally {
            ear.close()
            LetRing.at = -1
            LetRing.fill = 0f
        }
    }
}

/** The choice filling as its string rings: from the left, its edge the string itself, swinging. */
internal fun DrawScope.ringFill(fill: Float, color: Color, corner: Float) {
    if (fill <= 0f) return
    val round = Path().apply { addRoundRect(androidx.compose.ui.geometry.RoundRect(0f, 0f, size.width, size.height, CornerRadius(corner))) }
    clipPath(round) {
        val x = size.width * fill
        // (the string's swing dies as it goes)
        val wide = 5.dp.toPx() * (1f - 0.6f * fill)
        val edge = Path().apply {
            moveTo(0f, 0f); lineTo(x, 0f)
            val sway = kotlin.math.cos(fill * 60f) * wide
            quadraticTo(x + 2f * sway, size.height / 2f, x, size.height)
            lineTo(0f, size.height); close()
        }
        drawPath(edge, color)
        drawPath(edge, Color.White.copy(alpha = 0.35f), style = Stroke(1.5.dp.toPx()))
    }
}

/** A string by its letter in a small ring, as on the neck's own head; filled as it rings. */
@Composable
internal fun StringTag(name: String, ringing: Float = 0f, ink: Color = Color.White, size: Int = 20) {
    val own = com.lumera.app.jam.accentOf(false)
    Box(Modifier.size(size.dp).drawBehind {
        val r = this.size.minDimension / 2f
        if (ringing > 0f) { drawCircle(own, r); drawCircle(Color.White.copy(alpha = 0.9f), r, style = Stroke(1.5.dp.toPx())) }
        else drawCircle(ink.copy(alpha = 0.55f), r - 0.75.dp.toPx(), style = Stroke(1.5.dp.toPx()))
        // (the string through it, either side of the letter)
        val y = this.size.height / 2f
        for (k in intArrayOf(-1, 1)) drawLine(if (ringing > 0f) own else ink.copy(alpha = 0.55f), Offset(center.x + k * r, y), Offset(center.x + k * (r + 4.dp.toPx()), y), 1.5.dp.toPx())
    }, contentAlignment = Alignment.Center) { Say(name, (size * 0.6f).sp, color = if (ringing > 0f) Ink else ink, font = Heavy) }
}

/** What the strings do here, before the remote's own key for the same: one sentence, "E let it ring, or OK Play". */
@Composable
internal fun RingHint(modifier: Modifier = Modifier, of: Int = 0, or: Boolean = true) {
    // (the string of the choice in focus)
    val s = LetRing.string(of) ?: return
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Spacer(Modifier.width(4.dp))
        StringTag(s, LetRing.fillOf(of))
        Spacer(Modifier.width(12.dp))
        Say(if (or) "let it ring, or" else "let it ring", 13.sp, color = Soft)
        Spacer(Modifier.width(if (or) 9.dp else 18.dp))
    }
}
