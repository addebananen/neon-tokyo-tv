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
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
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
    private class Wave(var at: Float, val loud: Float, var age: Float = 0f) {
        /** What is left of it and how far out it is, worked out once a frame. */
        var tall = loud
        var out = 0f
    }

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
                for (w in waves) { w.age += dt; w.tall = w.loud * exp(-w.age * 1.7f); w.out = w.age * SPEED }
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
        val m = Jam.note?.midi?.roundToInt()?.let { Theory.written(it) } ?: return waves.lastOrNull()?.at ?: 0f
        val s = Neck.all.lastOrNull { Theory.openOf(it) <= m } ?: -2
        val fret = if (s < -1) 0 else (m - Theory.openOf(s)).coerceIn(0, 12)
        // (the open strings spread a little by themselves: four plucks in one spot said nothing)
        return if (fret == 0) -0.85f + 0.12f * s.coerceAtLeast(0) else -0.8f + 1.6f * fret / 12f
    }

    /** How high the floor stands at [x] (-1..1 across) and [z] (0 the horizon, 1 the foot), about -1..1. */
    fun lift(x: Float, z: Float): Float {
        var sum = 0f
        for (i in waves.indices) {
            val w = waves[i]
            val dx = (x - w.at) * 1.15f
            val dz = (z - 0.62f) * 1.25f
            val d = sqrt(dx * dx + dz * dz)
            val off = d - w.out
            if (abs(off) > 0.42f) continue
            sum += w.tall * exp(-(off / 0.17f) * (off / 0.17f)) * cos(off * 15f)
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
    val crests = remember { Crests() }
    Spacer(modifier.drawBehind {
        val w = size.width
        val h = size.height
        val gold = heat().coerceIn(0f, 1f)
        val lit = lerp(accent, Gold, gold)
        // (in the dark until it is played: a neon grid that always shows was the one thing here seen a
        // thousand times before, round 65. In a lesson it is the player's own way, and stays lit)
        val floorColor = lit.copy(alpha = if (walk != null) 0.07f + 0.03f * gold else 0.045f)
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
            wave(line, crests, 24, floorColor, stroke) { u, p ->
                val y = h * u * u
                val across = sx(x, y)
                val up = waves.lift((across / w) * 2f - 1f, u)
                p[0] = across; p[1] = y - up * h * RISE * (0.25f + 0.75f * u); p[2] = up
            }
        }
        for (k in 0 until 9) {
            val p = (k + r) / 9f
            val first = bars && way != null && Math.floorMod(way.toInt() - k, 4) == 0
            val c = floorColor.copy(alpha = floorColor.alpha * p * if (first) 2.4f else if (way != null) 1.5f else 1f)
            val s = stroke * if (first) 1.8f else 1f
            if (!alive) drawLine(c, Offset(0f, h * p * p), Offset(w, h * p * p), strokeWidth = s)
            else wave(line, crests, 64, c, s) { u, q ->
                val up = waves.lift(u * 2f - 1f, p)
                q[0] = w * u; q[1] = h * p * p - up * h * RISE * (0.25f + 0.75f * p); q[2] = up
            }
        }
        // (in a lesson its waves stay under the lane: their crests outshone the notes to play, round 21)
        if (alive) crests.draw(this, lit, stroke, if (walk != null) 0.36f else 1f)
        // (it dips into the dark under the line of words at the foot: a gold line ran through them, round 17)
        // (only as deep as the lines there are bright: over a resting floor it was a dark band of its own)
        val dip = if (walk != null) 0.8f else if (alive) 0.35f else 0f
        if (dip > 0f) drawRect(Brush.verticalGradient(0.56f to Color.Transparent, 0.68f to Night.copy(alpha = dip), 0.84f to Night.copy(alpha = dip), 0.97f to Color.Transparent))
    })
}

private const val RISE = 0.2f

/** One line of the floor over the waves; where a crest lifts it, its light goes to [crests]. */
private inline fun DrawScope.wave(path: Path, crests: Crests, pieces: Int, base: Color, stroke: Float, at: (Float, FloatArray) -> Unit) {
    path.rewind()
    val p = crests.point
    var px = 0f
    var py = 0f
    var pu = 0f
    for (i in 0..pieces) {
        at(i / pieces.toFloat(), p)
        if (i == 0) path.moveTo(p[0], p[1]) else {
            path.lineTo(p[0], p[1])
            // (its light rises and dies along the line: cut off where it passed a threshold it read
            // as broken pieces of line, round 18)
            val k = ((p[2] + pu) / 2f).coerceIn(0f, 1f)
            crests.add(k * k * (3f - 2f * k), px, py, p[0], p[1])
        }
        px = p[0]; py = p[1]; pu = p[2]
    }
    drawPath(path, base, style = Stroke(stroke))
}

/**
 * The light on the floor's crests, gathered in [STEPS] strengths and drawn in as many calls: each
 * short piece was a call and four objects of its own, fifteen hundred of them a frame while the
 * bass rang (the speed critic, round 27).
 */
private class Crests {
    val point = FloatArray(3)
    private val lines = Array(STEPS) { FloatArray(4 * 256) }
    private val filled = IntArray(STEPS)
    private val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { style = android.graphics.Paint.Style.STROKE }

    fun add(light: Float, x0: Float, y0: Float, x1: Float, y1: Float) {
        if (light <= 0.012f) return
        val s = (light * STEPS).toInt().coerceIn(0, STEPS - 1)
        var a = lines[s]
        val n = filled[s]
        if (n + 4 > a.size) { a = a.copyOf(a.size * 2); lines[s] = a }
        a[n] = x0; a[n + 1] = y0; a[n + 2] = x1; a[n + 3] = y1
        filled[s] = n + 4
    }

    fun draw(on: DrawScope, crest: Color, stroke: Float, most: Float) {
        for (s in 0 until STEPS) {
            if (filled[s] == 0) continue
            val hi = (s + 0.5f) / STEPS
            paint.color = lerp(crest, Color.White, 0.5f * hi).copy(alpha = (1.35f * hi).coerceAtMost(0.98f) * most).toArgb()
            paint.strokeWidth = stroke * (1.2f + 2.4f * hi)
            on.drawContext.canvas.nativeCanvas.drawLines(lines[s], 0, filled[s], paint)
            filled[s] = 0
        }
    }

    private companion object { const val STEPS = 16 }
}
