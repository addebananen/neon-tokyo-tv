package com.lumera.app.jam

import android.os.SystemClock
import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import com.lumera.app.os.OsAccess
import kotlin.math.exp

/**
 * The string that rings on. A bass that is put down doesn't fall silent at once, and neither does
 * the box: the last note played dies away on Home, on a line at the foot of the Dojo's tile, as the
 * string does on the wall. And the first time the instrument is seen on another day it still has
 * that note in it: the same string swings once, from the same fret. Main thread only.
 */
internal object JamEcho {
    var midi by mutableIntStateOf(0)
        private set
    private var at by mutableLongStateOf(0L)
    private var guitar = false
    /** How long a string is heard dying away (its strength falls to a third in [FALL_MS]). */
    private const val FALL_MS = 1_500f
    const val LASTS_MS = 5_200L

    fun ring(guitar: Boolean, midi: Int) {
        if (midi < 0) return
        this.guitar = guitar
        this.midi = midi
        at = SystemClock.uptimeMillis()
    }

    /** For pictures: it swings on and on (the 4K emulator draws a frame in ten seconds, the note was gone). */
    var posed by mutableFloatStateOf(0f)

    /** Which pluck this is (0 none yet): what waits for the next one watches it. */
    val pluck: Long get() = at

    /** How strongly it rings now, 1 as it is plucked, 0 once it lies still. */
    fun level(guitar: Boolean? = null): Float {
        if (posed > 0f) return posed
        val since = SystemClock.uptimeMillis() - at
        if (at == 0L || since !in 0L..LASTS_MS || (guitar != null && guitar != this.guitar)) return 0f
        return exp(-since / FALL_MS)
    }
}

/**
 * That string as one line across the foot of a tile: it swings while the note dies away and then
 * lies still ([rest]: how much of it is seen then). Nothing is drawn again once it does.
 */
@Composable
internal fun EchoLine(color: Color, modifier: Modifier, rest: Float = 0f) {
    val still = OsAccess.still
    var level by remember { mutableFloatStateOf(0f) }
    var phase by remember { mutableFloatStateOf(0f) }
    val pluck = JamEcho.pluck
    LaunchedEffect(pluck) {
        while (JamEcho.level() > 0.03f) {
            withFrameMillis { phase = (it % 100_000L) / 1000f * 6.283f * 7f }
            level = JamEcho.level()
        }
        level = 0f
    }
    val body = remember { Path() }
    val core = remember { Path() }
    Spacer(modifier.graphicsLayer().drawBehind {
        val y = size.height / 2f
        val a = level
        val from = Offset(0f, y)
        val to = Offset(size.width, y)
        if (rest > 0f) drawLine(color.copy(alpha = rest), from, to, 1.2.dp.toPx(), StrokeCap.Round)
        if (a <= 0.03f) return@drawBehind
        // (its light goes with it)
        drawLine(color.copy(alpha = 0.30f * a), from, to, 7.dp.toPx() * a + 1.dp.toPx(), StrokeCap.Round)
        if (still) drawLine(color.copy(alpha = a), from, to, 2.dp.toPx(), StrokeCap.Round)
        else swing(from, to, size.height * 0.42f * a, phase, color, 1.5.dp.toPx(), (a * 4f).coerceAtMost(1f), body, core)
    })
}
