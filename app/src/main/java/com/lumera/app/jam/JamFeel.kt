package com.lumera.app.jam

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.lumera.app.os.OsAccess
import com.lumera.app.os.OsAnswer
import kotlinx.coroutines.flow.first
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * OK held down, for the surfaces that take the remote themselves (the bass panel in its own window,
 * Bass Dojo): the same give under the thumb as the OS's other buttons have from OsPress, which hears
 * Compose's keys only. What has the focus gives in the very next frame and springs back as OK comes up.
 */
internal class JamPress {
    var down by mutableStateOf(false)
        private set
    private var at = 0L
    private val main = Handler(Looper.getMainLooper())
    private val up = Runnable { down = false }

    fun press() {
        main.removeCallbacks(up)
        at = SystemClock.uptimeMillis()
        down = true
        OsAnswer.gives()
    }

    /** (a quick tap still shows as one) */
    fun release() {
        if (!down) return
        main.removeCallbacks(up)
        main.postDelayed(up, (LEAST_MS - (SystemClock.uptimeMillis() - at)).coerceAtLeast(0L))
    }

    /** The press opened something else: that is its answer, and what has the focus there was not pressed. */
    fun drop() {
        main.removeCallbacks(up)
        down = false
    }

    private companion object {
        const val LEAST_MS = 80L
    }
}

/** The button gives while [on] and [press] is down: a wide row a few points each side, a chip a little more. */
@Composable
internal fun Modifier.gives(press: JamPress, on: Boolean): Modifier {
    val down = on && press.down
    val give = remember { Animatable(0f) }
    LaunchedEffect(down) {
        if (down) {
            give.snapTo(maxOf(give.value, FIRST))
            give.animateTo(1f, spring(dampingRatio = 1f, stiffness = 1_600f))
        } else if (give.value > 0f) give.animateTo(0f, spring(dampingRatio = 0.6f, stiffness = 520f))
    }
    return graphicsLayer {
        // (some way in the first frame already: a press is seen, not faded in)
        val g = if (down) maxOf(give.value, FIRST) else give.value
        val k = 1f - minOf(0.06f, 12.dp.toPx() / size.width.coerceAtLeast(1f)) * g
        scaleX = k
        scaleY = k
    }
}

private const val FIRST = 0.5f
private val BASS_STRINGS = intArrayOf(28, 33, 38, 43)
private val GUITAR_STRINGS = intArrayOf(40, 45, 50, 55, 59, 64)

/**
 * The bass mode's own mark: one string that is the player's. It lies still and thin until they
 * play, then swings as wide as they play loud, as thick as the string they are on, and only from
 * the fret they hold to the bridge, as on the neck: a bead sits where the finger is. It costs
 * nothing at rest (no frame is asked for), and with Reduce motion it glows instead of swinging.
 *
 * [wound]: how much of it is strung, 0..1 (it winds up while the sound card opens). [plucked]: the
 * string is plucked by the OS itself when this changes (a mode picked, the card open). [held]: the
 * feedback guard's hand is on it, it hardly moves.
 */
@Composable
internal fun LiveString(
    accent: Color,
    vertical: Boolean,
    reach: Dp,
    modifier: Modifier = Modifier,
    wound: Float = 1f,
    rest: Float = 0.5f,
    plucked: Any? = Unit,
    held: Boolean = false,
) {
    val still = OsAccess.still
    var swing by remember { mutableFloatStateOf(0f) }
    var phase by remember { mutableFloatStateOf(0f) }
    var midi by remember { mutableIntStateOf(0) }
    val kick = remember { floatArrayOf(0f) }
    val kicks = remember { mutableIntStateOf(0) }
    val first = remember { booleanArrayOf(true) }
    LaunchedEffect(plucked) {
        if (first[0]) { first[0] = false; return@LaunchedEffect }
        kick[0] = 0.8f
        kicks.intValue++
    }
    LaunchedEffect(Unit) {
        // (the level from about where a card's own noise ends: a bass only plugged in lies still)
        fun played() = if (Jam.live) ((Jam.meters.outRmsDb + 44f) / 34f).coerceIn(0f, 1f) else 0f
        while (true) {
            snapshotFlow { kicks.intValue to (played() > 0.04f) }.first { it.second || kick[0] > 0f }
            var last = withFrameNanos { it }
            while (true) {
                val now = withFrameNanos { it }
                val dt = ((now - last) / 1e9f).coerceIn(0f, 0.05f)
                last = now
                Jam.note?.let { midi = it.midi.roundToInt() }
                kick[0] = if (kick[0] < 0.01f) 0f else kick[0] * exp(-dt * 3.2f)
                val want = maxOf(played(), kick[0])
                swing += (want - swing) * (1f - exp(-dt * if (want > swing) 45f else 7f))
                // (the thinner string swings a little faster, as it looks on a real one)
                phase = (phase + dt * (2f * PI.toFloat()) * (8f + (midi - 28).coerceIn(0, 36) * 0.12f)) % (2f * PI.toFloat())
                if (swing < 0.01f && want < 0.04f) break
            }
            swing = 0f
        }
    }
    val strings = if (Jam.guitar) GUITAR_STRINGS else BASS_STRINGS
    val on = strings.indexOfLast { it <= midi }
    val fret = if (on >= 0) (midi - strings[on]).coerceIn(0, 24) else 0
    // (read here, in the composition: draw-only reads in the panel's window did not always reach the screen)
    val s = swing
    val ph = phase
    val w by rememberUpdatedState(wound.coerceIn(0f, 1f))
    val body = remember { Path() }
    val core = remember { Path() }
    // (a layer of its own: its frames draw it alone, never the glass sheet beside it again)
    Spacer(modifier.graphicsLayer().drawBehind { string(accent, vertical, reach.toPx(), w, rest, if (still) 0f else if (held) s * 0.15f else s, s, ph, if (on < 0) 0 else on, strings.size, if (s > 0.02f) fret else 0, body, core) })
}

/**
 * A string swinging between [a] (the fret held, or the nut) and [b] (the bridge), [wide] px each
 * way: the blur of all it passes over, then the string where it is now ([phase], radians).
 */
internal fun DrawScope.swing(a: Offset, b: Offset, wide: Float, phase: Float, color: Color, thick: Float, alpha: Float, body: Path, core: Path) {
    val d = b - a
    val len = d.getDistance()
    if (len < 1f) return
    val side = Offset(-d.y / len, d.x / len)
    fun shape(u: Float) = sin(PI.toFloat() * u) + 0.18f * sin(3f * PI.toFloat() * u) * cos(phase * 0.37f)
    val n = 32
    body.rewind()
    core.rewind()
    for (i in 0..n) {
        val u = i / n.toFloat()
        val on = a + d * u
        val p = on + side * (wide * shape(u))
        val q = on + side * (wide * shape(u) * cos(phase))
        if (i == 0) { body.moveTo(p.x, p.y); core.moveTo(q.x, q.y) } else { body.lineTo(p.x, p.y); core.lineTo(q.x, q.y) }
    }
    for (i in n downTo 0) {
        val u = i / n.toFloat()
        val p = a + d * u - side * (wide * shape(u))
        body.lineTo(p.x, p.y)
    }
    body.close()
    drawPath(body, color.copy(alpha = 0.14f * alpha))
    drawPath(body, color.copy(alpha = 0.4f * alpha), style = Stroke(0.8f * density))
    drawPath(core, lerp(color, Color.White, 0.55f).copy(alpha = alpha), style = Stroke(thick, cap = StrokeCap.Round))
}

private fun DrawScope.string(
    accent: Color, vertical: Boolean, reach: Float, wound: Float, rest: Float,
    swing: Float, glow: Float, phase: Float, which: Int, of: Int, fret: Int, body: Path, core: Path,
) {
    if (wound <= 0f) return
    val long = if (vertical) size.height else size.width
    val mid = (if (vertical) size.width else size.height) / 2f
    fun at(along: Float, off: Float) = if (vertical) Offset(mid + off, along * long) else Offset(along * long, mid + off)
    // (its ends melt into what holds it)
    fun lit(a: Float, c: Color) = Brush.linearGradient(
        0f to c.copy(alpha = 0f), 0.05f to c.copy(alpha = a), 0.95f to c.copy(alpha = a), 1f to c.copy(alpha = 0f),
        start = at(0f, 0f), end = at(1f, 0f)
    )
    val thick = (2.6f - 1.3f * which / (of - 1f)) * density
    val from = 1f - 2f.pow(-fret / 12f)
    val a = reach * swing
    if (a > 0.3f && wound >= 1f) {
        drawLine(lit(1f, lerp(accent, Color.White, 0.3f)), at(0f, 0f), at(from, 0f), thick, StrokeCap.Round)
        swing(at(from, 0f), at(1f, 0f), a, phase, accent, thick, 1f, body, core)
    } else if (wound < 1f) {
        // it winds up: its way faint, what is strung bright, its end a light
        drawLine(lit(0.2f, Color.White), at(0f, 0f), at(1f, 0f), 1.5f * density, StrokeCap.Round)
        drawLine(accent.copy(alpha = 0.3f), at(0.02f, 0f), at(wound, 0f), 9f * density, StrokeCap.Round)
        drawLine(lerp(accent, Color.White, 0.35f), at(0.02f, 0f), at(wound, 0f), 3f * density, StrokeCap.Round)
        drawCircle(accent.copy(alpha = 0.35f), 9f * density, at(wound, 0f))
        drawCircle(Color.White, 4f * density, at(wound, 0f))
    } else {
        val c = lerp(accent, Color.White, 0.5f * glow)
        if (glow > 0.02f) drawLine(lit(0.35f * glow, accent), at(0f, 0f), at(wound, 0f), thick * 4f, StrokeCap.Round)
        drawLine(lit(rest + (1f - rest) * glow, c), at(0f, 0f), at(wound, 0f), thick, StrokeCap.Round)
    }
    // (what it is strung between: a small nut and bridge)
    if (vertical) for (e in floatArrayOf(0.03f, 0.97f)) {
        val p = at(e, 0f)
        drawLine(lerp(accent, Color.White, 0.4f).copy(alpha = maxOf(rest, glow)), p + Offset(-3.5f * density, 0f), p + Offset(3.5f * density, 0f), 2.5f * density, StrokeCap.Round)
    }
    // the finger on the neck
    if (fret > 0 && glow > 0.05f) {
        drawCircle(accent.copy(alpha = 0.35f), 5f * density, at(from, 0f))
        drawCircle(Color.White, 2.6f * density, at(from, 0f))
    }
}
