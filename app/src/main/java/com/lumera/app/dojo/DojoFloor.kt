package com.lumera.app.dojo

import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import com.lumera.app.jam.Jam
import com.lumera.app.os.OsAccess
import kotlinx.coroutines.flow.first
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * The Dojo's floor hears the bass: each pluck lands on it as a stone in still water, where on the
 * neck it was played (the nut to the left, the twelfth fret to the right), as high as it was loud.
 * Up to [MOST] waves at a time; the floor asks for no frame while the bass rests.
 */
internal class FloorWaves {
    private class Wave(var at: Float, val loud: Float, var age: Float = 0f)

    private val waves = ArrayList<Wave>()
    var tick by mutableIntStateOf(0)
        private set
    val moving: Boolean get() = waves.isNotEmpty()
    /** Where a page has its own place for the note now (-1..1 across), or null: by the fret. */
    var place: () -> Float? = { null }

    suspend fun listen() {
        fun level() = if (Jam.live) ((Jam.meters.outRmsDb + 44f) / 36f).coerceIn(0f, 1f) else 0f
        // (what the sound has settled to: a pluck stands up out of it)
        var bed = 0f
        var since = 1f
        while (true) {
            snapshotFlow { level() > 0.06f }.first { it }
            var last = withFrameNanos { it }
            while (true) {
                val now = withFrameNanos { it }
                val dt = ((now - last) / 1e9f).coerceIn(0f, 0.1f)
                last = now
                since += dt
                val l = level()
                if (l > bed + 0.10f && since > 0.11f) {
                    waves.add(Wave(placeOf(), l))
                    if (waves.size > MOST) waves.removeAt(0)
                    since = 0f
                    bed = l
                } else bed += (l - bed) * (1f - exp(-dt * if (l > bed) 30f else 6f))
                // (the ear needs a moment to name the note: the newest wave finds its place)
                waves.lastOrNull()?.let { if (it.age < 0.14f) it.at = placeOf() }
                for (w in waves) w.age += dt
                waves.removeAll { it.age > LIFE }
                tick++
                if (waves.isEmpty() && l < 0.05f) break
            }
            bed = 0f
        }
    }

    /** Across the floor, -1 to 1: the lowest fret the note can be played at. */
    private fun placeOf(): Float {
        place()?.let { return it }
        val m = Jam.note?.midi?.roundToInt() ?: return waves.lastOrNull()?.at ?: 0f
        val s = Theory.STRING_MIDI.indexOfLast { it <= m }
        val fret = if (s < 0) 0 else (m - Theory.STRING_MIDI[s]).coerceIn(0, 12)
        // (the open strings spread a little by themselves: four plucks in one spot said nothing)
        return if (fret == 0) -0.85f + 0.12f * s.coerceAtLeast(0) else -0.8f + 1.6f * fret / 12f
    }

    /** How high the floor stands at [x] (-1..1 across) and [z] (0 the horizon, 1 the foot), about -1..1. */
    fun lift(x: Float, z: Float): Float {
        var sum = 0f
        for (w in waves) {
            val dx = (x - w.at) * 1.15f
            val dz = (z - 0.62f) * 1.25f
            val d = sqrt(dx * dx + dz * dz)
            val r = w.age * SPEED
            val off = d - r
            if (abs(off) > 0.42f) continue
            sum += w.loud * exp(-w.age * 1.7f) * exp(-(off / 0.17f) * (off / 0.17f)) * cos(off * 15f)
        }
        return sum.coerceIn(-1.2f, 1.2f)
    }

    companion object {
        const val MOST = 4
        private const val LIFE = 1.9f
        private const val SPEED = 1.05f
    }
}

/**
 * The floor: a grid in perspective, lines running towards the viewer. [run] is how far the next
 * line has come (0..1), [way] the line they are on or null outside a lesson.
 */
@Composable
internal fun DojoFloor(accent: Color, modifier: Modifier, run: () -> Float, walk: (() -> Float)?, bars: Boolean, heat: () -> Float, place: () -> Float? = { null }) {
    val still = OsAccess.still
    val waves = remember { FloorWaves() }
    waves.place = place
    LaunchedEffect(still) { if (!still) waves.listen() }
    val line = remember { Path() }
    Spacer(modifier.drawBehind {
        val w = size.width
        val h = size.height
        val gold = heat().coerceIn(0f, 1f)
        val lit = lerp(accent, Gold, gold)
        val floorColor = lit.copy(alpha = 0.16f + 0.16f * gold)
        val stroke = 1.2f * density
        val alive = waves.tick >= 0 && waves.moving
        val way = walk?.invoke()?.coerceAtLeast(0f)
        // (a step at a time, with Reduce motion too: the line is where they are, it just doesn't glide)
        val r = if (way != null) (if (still) 0f else way - floor(way)) else if (still) 0.5f else run()
        // (a place on the floor to the screen: the lines meet beyond the horizon)
        fun sx(x: Float, y: Float) = w / 2f + x * w * (0.2f + 1.4f * y / h)
        if (!alive) for (i in -10..10) drawLine(floorColor, Offset(w / 2f + i * w * 0.02f, 0f), Offset(w / 2f + i * w * 0.16f, h), strokeWidth = stroke)
        else for (i in -10..10) {
            val x = i / 10f
            wave(line, 30, floorColor, lit, stroke) { u ->
                val y = h * u * u
                val up = waves.lift(sx(x, y).let { (it / w) * 2f - 1f }, u)
                Triple(sx(x, y), y - up * h * RISE * (0.25f + 0.75f * u), up)
            }
        }
        for (k in 0 until 9) {
            val p = (k + r) / 9f
            val first = bars && way != null && Math.floorMod(way.toInt() - k, 4) == 0
            val c = floorColor.copy(alpha = floorColor.alpha * p * if (first) 3f else if (way != null) 1.5f else 1f)
            val s = stroke * if (first) 1.8f else 1f
            if (!alive) drawLine(c, Offset(0f, h * p * p), Offset(w, h * p * p), strokeWidth = s)
            else wave(line, 96, c, lit, s) { u ->
                val y = h * p * p
                val up = waves.lift(u * 2f - 1f, p)
                Triple(w * u, y - up * h * RISE * (0.25f + 0.75f * p), up)
            }
        }
        // (it dips into the dark under the line of words at the foot: a gold line ran through them, round 17)
        drawRect(Brush.verticalGradient(0.56f to Color.Transparent, 0.68f to Night.copy(alpha = 0.8f), 0.84f to Night.copy(alpha = 0.8f), 0.97f to Color.Transparent))
    })
}

private const val RISE = 0.17f

/** One line of the floor over the waves: the line, and where a crest lifts it, its light. */
private inline fun DrawScope.wave(path: Path, pieces: Int, base: Color, crest: Color, stroke: Float, at: (Float) -> Triple<Float, Float, Float>) {
    path.rewind()
    var px = 0f
    var py = 0f
    var pu = 0f
    for (i in 0..pieces) {
        val (x, y, up) = at(i / pieces.toFloat())
        if (i == 0) path.moveTo(x, y) else {
            path.lineTo(x, y)
            // (its light rises and dies along the line: cut off where it passed a threshold it read
            // as broken pieces of line, round 18)
            val k = ((up + pu) / 2f).coerceIn(0f, 1f)
            val hi = k * k * (3f - 2f * k)
            if (hi > 0.012f) drawLine(lerp(crest, Color.White, 0.35f * hi).copy(alpha = (1.05f * hi).coerceAtMost(0.9f)), Offset(px, py), Offset(x, y), stroke * (1f + 1.4f * hi))
        }
        px = x; py = y; pu = up
    }
    drawPath(path, base, style = Stroke(stroke))
}
