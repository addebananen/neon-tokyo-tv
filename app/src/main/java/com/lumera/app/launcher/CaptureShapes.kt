package com.lumera.app.launcher

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.lumera.app.overlay.GameCapture
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.ln
import kotlin.math.roundToInt

/** Where the game's own picture stands in a capture, as parts of it, and that picture's shape (width over height). */
internal data class CaptureShape(val x: Float, val y: Float, val w: Float, val h: Float, val aspect: Float)

/**
 * The shape of each screen kept: an old console's picture stands with black at its sides on a wide
 * screen, and hangs without it. Worked out once from its small copy, kept after that.
 */
internal object CaptureShapes {
    val Whole = CaptureShape(0f, 0f, 1f, 1f, 16f / 9f)
    private const val PREFS = "neon_capture_shapes"
    private val known = ConcurrentHashMap<String, CaptureShape>()
    /** One of each game's, for the next one of it, before that has been looked at. */
    private val ofGame = ConcurrentHashMap<String, CaptureShape>()
    @Volatile private var read = false

    /** Bumped once new ones have been looked at. */
    var changed by mutableIntStateOf(0)
        private set
    private val main by lazy { android.os.Handler(android.os.Looper.getMainLooper()) }

    /** [c]'s shape as far as it is known: its own, else its game's, else its console's. */
    fun of(c: GameCapture.Capture): CaptureShape {
        if (c.clip) return Whole
        known[c.uri.toString()]?.let { return it }
        ofGame[GameCapture.key(c.game)]?.let { return it }
        val g = gameNamed(c.game)?.classic ?: return Whole
        return if (consoleGlyph(g.console) == Glyph.Handheld) Whole else FourThree
    }

    /** Where the game's own picture is in a clip of it: as in the screens kept from it. */
    fun ofClip(c: GameCapture.Capture): CaptureShape {
        ofGame[GameCapture.key(c.game)]?.let { return it }
        val g = gameNamed(c.game)?.classic ?: return Whole
        return if (consoleGlyph(g.console) == Glyph.Handheld) Whole else FourThree
    }
    private val FourThree = CaptureShape(0.125f, 0f, 0.75f, 1f, 4f / 3f)

    /** Those of [captures] not looked at yet, looked at. Not for the main thread. */
    fun learn(context: Context, captures: List<GameCapture.Capture>) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        var came = false
        if (!read) {
            for ((k, v) in prefs.all) parse(v as? String)?.let { known[k] = it }
            for (c in captures) known[c.uri.toString()]?.let { ofGame.putIfAbsent(GameCapture.key(c.game), it) }
            read = true
            came = known.isNotEmpty()
        }
        val fresh = captures.filter { !it.clip && !known.containsKey(it.uri.toString()) }
        if (fresh.isNotEmpty()) {
            val put = prefs.edit()
            for (c in fresh) {
                val small = (CaptureThumbs.small[c.uri] ?: smallCopy(context, c))?.asAndroidBitmap() ?: continue
                val b = if (small.config == Bitmap.Config.HARDWARE) small.copy(Bitmap.Config.ARGB_8888, false) else small
                val found = shapeIn(b.width, b.height, b::getPixel)
                // (a dark moment says nothing of the edges: then it is as the game's others are)
                val s = found ?: of(c)
                known[c.uri.toString()] = s
                if (found != null) ofGame.putIfAbsent(GameCapture.key(c.game), s)
                put.putString(c.uri.toString(), "${s.x},${s.y},${s.w},${s.h},${s.aspect}")
            }
            put.apply()
            came = true
            Log.i("HomeCaptures", "shapes of ${fresh.size}")
        }
        // (and those deleted since, now and then)
        if (known.size > captures.size + 60) {
            val here = captures.mapTo(HashSet()) { it.uri.toString() }
            val gone = known.keys.filter { it !in here }
            prefs.edit().apply { gone.forEach { remove(it) } }.apply()
            gone.forEach { known.remove(it) }
        }
        if (came) main.post { changed++ }
    }

    private fun parse(v: String?): CaptureShape? {
        val p = v?.split(',')?.mapNotNull { it.toFloatOrNull() } ?: return null
        return if (p.size == 5 && p[2] > 0f && p[3] > 0f && p[4] > 0f) CaptureShape(p[0], p[1], p[2], p[3], p[4]) else null
    }

    /**
     * The picture's place in a [w] x [h] capture: null where what is lit is no screen's shape (a
     * title alone in the dark), so nothing is ever cut off a game's own black.
     */
    internal fun shapeIn(w: Int, h: Int, at: (Int, Int) -> Int): CaptureShape? {
        val b = CaptureUse.lit(w, h, at)
        if (b[2] == w && b[3] == h) {
            // (dark right out to its edges says nothing; lit there, it is the whole screen)
            val edge = (0 until 24).count { i -> lit(at(1, (h - 1) * i / 23)) || lit(at(w - 2, (h - 1) * i / 23)) || lit(at((w - 1) * i / 23, 1)) || lit(at((w - 1) * i / 23, h - 2)) }
            return if (edge >= 3) CaptureShape(0f, 0f, 1f, 1f, w / h.toFloat()) else null
        }
        val aspect = b[2] / b[3].toFloat()
        val sides = b[2] < w
        val ends = b[3] < h
        val screen = when {
            // an old console's, or a handheld's, whole in whole pixels
            sides -> aspect in 1.05f..1.62f && b[3] >= h * 0.55f
            // a film's black over and under
            ends -> aspect in 1.8f..2.45f
            else -> false
        }
        if (!screen) return null
        // (a hair inside, so no line of the black is left at its edge)
        val ix = if (sides) 1 else 0
        val iy = if (ends) 1 else 0
        val pw = b[2] - 2 * ix
        val ph = b[3] - 2 * iy
        return CaptureShape((b[0] + ix) / w.toFloat(), (b[1] + iy) / h.toFloat(), pw / w.toFloat(), ph / h.toFloat(), pw / ph.toFloat())
    }

    private fun lit(c: Int) = ((c shr 16) and 255) + ((c shr 8) and 255) + (c and 255) > 18
}

/** The game's own picture in [pic], a copy of a capture of [shape], filling where it is put. */
@Composable
internal fun HungPicture(pic: ImageBitmap, shape: CaptureShape, modifier: Modifier, said: String? = null, filter: ColorFilter? = null, alignment: androidx.compose.ui.Alignment = androidx.compose.ui.Alignment.Center) {
    val part = remember(pic, shape) {
        val x = (shape.x * pic.width).roundToInt().coerceIn(0, pic.width - 1)
        val y = (shape.y * pic.height).roundToInt().coerceIn(0, pic.height - 1)
        BitmapPainter(pic, IntOffset(x, y), IntSize((shape.w * pic.width).roundToInt().coerceIn(1, pic.width - x), (shape.h * pic.height).roundToInt().coerceIn(1, pic.height - y)))
    }
    Image(part, said, contentScale = ContentScale.Crop, alignment = alignment, colorFilter = filter, modifier = modifier)
}

// ---------------------------------------------------------------------------------------------
// How the wall is hung

/** One row of the wall: [count] pictures from [from] in the list, all [high] tall, each as wide as its own shape asks. */
internal data class WallRow(val from: Int, val count: Int, val high: Float)

/** The tallest a picture hangs: one alone in its game is no taller than this, in the middle of its row. */
internal const val WALL_MOST = 300f

/** What the rows are hung towards, by turns, so the wall is never a table: the newest of a game large. */
private val WallTurns = floatArrayOf(224f, 138f, 176f)

/**
 * How a game's pictures hang, [aspects] their shapes, the first at [from]: rows as wide as the wall
 * ([wide], [gap] between), nothing cut and nothing left empty, broken where the heights come
 * nearest to what they are hung towards.
 */
internal fun wallRows(aspects: List<Float>, wide: Float, gap: Float, from: Int = 0): List<WallRow> {
    val n = aspects.size
    if (n == 0) return emptyList()
    val turns = WallTurns.size
    // (best[i][t]: the pictures from i on, the next row being the t:th turn)
    val best = Array(n + 1) { FloatArray(turns) { Float.MAX_VALUE } }
    val take = Array(n + 1) { IntArray(turns) }
    for (t in 0 until turns) best[n][t] = 0f
    for (i in n - 1 downTo 0) for (t in 0 until turns) {
        var sum = 0f
        for (k in 1..minOf(6, n - i)) {
            sum += aspects[i + k - 1]
            val high = (wide - gap * (k - 1)) / sum
            val off = ln(high / WallTurns[t])
            // (one that would hang taller than the most leaves the row's ends empty: only where there is no other way)
            val cost = off * off + (if (high > WALL_MOST) 4f else 0f) + best[i + k][(t + 1) % turns]
            if (cost < best[i][t]) { best[i][t] = cost; take[i][t] = k }
        }
    }
    val out = ArrayList<WallRow>()
    var i = 0
    var t = 0
    while (i < n) {
        val k = take[i][t].coerceAtLeast(1)
        var sum = 0f
        for (j in i until i + k) sum += aspects[j]
        out += WallRow(from + i, k, minOf(WALL_MOST, (wide - gap * (k - 1)) / sum))
        i += k
        t = (t + 1) % turns
    }
    return out
}

/**
 * How many pictures hang in one run each, [each] being how many every game has, in the wall's order:
 * games with only one share a run with the next such, or where there is none, with the game after it.
 */
internal fun wallRuns(each: List<Int>): List<Int> {
    val out = ArrayList<Int>()
    var i = 0
    while (i < each.size) {
        var n = each[i++]
        if (n == 1) {
            while (i < each.size && each[i] == 1) { n++; i++ }
            if (n == 1) {
                if (i < each.size) n += each[i++]
                else if (out.isNotEmpty()) { n += out.removeAt(out.size - 1) }
            }
        }
        out += n
    }
    return out
}

/** The first few of [aspects] in two rows across a card [wide] and [tall]: of the ways they can hang, the one that covers it with least to spare. */
internal fun smallRows(aspects: List<Float>, wide: Float, tall: Float, gap: Float): List<WallRow> {
    fun high(from: Int, n: Int) = (wide - gap * (n - 1)) / aspects.subList(from, from + n).sum()
    var best: List<WallRow> = if (aspects.isEmpty()) emptyList() else listOf(WallRow(0, 1, high(0, 1)))
    var least = Float.MAX_VALUE
    for (a in 1..3) for (b in 0..3) {
        if (a + b > aspects.size || a + b < 2) continue
        val rows = listOfNotNull(WallRow(0, a, high(0, a)), if (b > 0) WallRow(a, b, high(a, b)) else null)
        val over = rows.sumOf { it.high.toDouble() }.toFloat() + gap * (rows.size - 1) - tall
        // (short of its foot is worse than a little under it; one picture right across is no wall)
        val cost = (if (over < 0f) -3f * over else over) + (if (a == 1 || b == 1) tall * 0.3f else 0f)
        if (cost < least) { least = cost; best = rows }
    }
    return best
}
