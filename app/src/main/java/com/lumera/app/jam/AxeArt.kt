package com.lumera.app.jam

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.platform.LocalContext
import com.lumera.app.os.OsAccess
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * The player's instrument drawn whole, lying as the Dojo's necks do: the head to the left, the low
 * string nearest the floor. Drawn here from its own outlines (no maker's), on a grid 1000 wide and
 * 320 high, so it is as sharp across a wall as in a corner.
 */
internal class AxePlan(val guitar: Boolean, val axe: Axe) {
    val nut = if (guitar) 168f else 132f
    val bridge = if (guitar) 868f else 902f
    val frets = if (guitar) 22 else 20
    val n = axe.strings
    /** Half the strings' spread at the nut and over the bridge. */
    private val atNut = if (guitar) 15f else if (n == 5) 17f else 13.5f
    private val atBridge = if (guitar) 25f else if (n == 5) 33f else 27f
    fun fretX(f: Float) = nut + (bridge - nut) * (1f - 2f.pow(-f / 12f))
    val boardEnd = fretX(frets + 0.55f)
    private fun half(x: Float) = atNut + (atBridge - atNut) * (x - nut) / (bridge - nut)
    fun stringY(s: Int, x: Float) = MID + half(x) * (1f - 2f * s / (n - 1f))
    fun boardHalf(x: Float) = half(x) + 5.5f

    val body: Path = shape((if (guitar) GUITARS else BASSES)[axe.shape])
    val guard: Path? = (if (guitar) GUITAR_GUARDS else BASS_GUARDS)[axe.shape]?.let(::shape)
    val head: Path = shape(headLine())
    /** The tuners: where each post stands, and which way its ear points (-1 up, 1 down). */
    val posts: List<Triple<Float, Float, Int>> = run {
        // (in a row on the low side, or three and three; a bass's fifth on its own above)
        val out = ArrayList<Triple<Float, Float, Int>>()
        val inline = if (guitar) axe.shape == 0 else axe.shape < 2
        if (inline) {
            val low = if (!guitar && n == 5) 4 else n
            val from = 34f
            val step = (nut - 28f - from) / (low - 1f)
            for (i in 0 until low) out += Triple(from + step * (low - 1 - i), MID + 12f - (if (guitar) 0f else 2f) - i * (if (guitar) 1.6f else 2.4f), 1)
            if (low < n) out += Triple(nut - 44f, MID - 15f, -1)
        } else {
            val low = (n + 1) / 2
            val step = (nut - 40f - 40f) / (maxOf(low, 2) - 1f)
            for (i in 0 until low) out += Triple(nut - 34f - i * step, MID + 14f + i * 1.5f, 1)
            for (i in 0 until n - low) out += Triple(nut - 34f - (n - low - 1 - i) * step, MID - 14f - (n - low - 1 - i) * 1.5f, -1)
        }
        out
    }

    private fun headLine(): String {
        val n0 = nut + 1f
        val h = atNut + 5.5f
        val t = MID - h
        val b = MID + h
        return when {
            // six or four in a row: the edge the ears stand on straight, the other one waisted
            (if (guitar) axe.shape == 0 else axe.shape == 0) ->
                "M $n0 $t C ${nut - 14} ${t + 1} ${nut - 20} ${t - 6} ${nut - 34} ${t - 7} C ${nut - 60} ${t - 9} 60 ${t - 2} 40 ${t - 6} C 22 ${t - 10} 8 ${t + 2} 12 ${t + 18} C 14 ${t + 27} 24 ${b - 8} 22 ${b + 2} C 21 ${b + 8} 26 ${b + 9} 34 ${b + 9} L ${nut - 18} ${b + 7} C ${nut - 8} ${b + 6} ${nut - 6} $b $n0 $b Z"
            !guitar && axe.shape == 1 ->
                "M $n0 $t L ${nut - 22} ${t - 2} C 80 ${t - 6} 44 ${t + 4} 8 ${t + 6} C 2 ${t + 10} 6 ${b - 6} 16 ${b + 7} C 20 ${b + 12} 30 ${b + 10} 40 ${b + 10} L ${nut - 16} ${b + 6} C ${nut - 8} ${b + 5} ${nut - 6} $b $n0 $b Z"
            // the pointed one
            guitar && axe.shape == 2 ->
                "M $n0 $t L ${nut - 18} ${t - 10} L 44 ${t - 14} L 6 $MID L 44 ${b + 14} L ${nut - 18} ${b + 10} L $n0 $b Z"
            // three and three: an open book's top
            else ->
                "M $n0 $t C ${nut - 10} $t ${nut - 14} ${t - 11} ${nut - 26} ${t - 12} L 36 ${t - 16} C 20 ${t - 17} 10 ${t - 12} 12 ${t - 2} C 13 ${MID - 12} 20 ${MID - 6} 20 $MID C 20 ${MID + 6} 13 ${MID + 12} 12 ${b + 2} C 10 ${b + 12} 20 ${b + 17} 36 ${b + 16} L ${nut - 26} ${b + 12} C ${nut - 14} ${b + 11} ${nut - 10} $b $n0 $b Z"
        }
    }

    companion object {
        const val WIDE = 1000f
        const val HIGH = 320f
        const val MID = 160f

        private fun shape(line: String): Path = PathParser().parsePathString(line).toPath()

        private val BASSES = listOf(
            // two horns, the low one long, the body slanting back
            "M 664 134 C 652 118 640 112 622 102 C 598 88 586 62 600 47 C 616 31 652 38 682 56 C 716 77 752 86 790 74 C 838 58 884 20 934 32 C 980 44 997 98 991 152 C 984 216 950 288 884 298 C 836 305 806 274 764 268 C 716 262 672 301 616 299 C 570 297 526 270 531 246 C 536 226 580 227 620 212 C 646 202 662 198 664 186 Z",
            // slim, both horns long and thin
            "M 660 134 C 652 114 642 97 620 86 C 598 78 588 60 598 49 C 612 36 650 44 690 66 C 730 88 770 93 810 79 C 856 63 902 41 940 57 C 978 73 991 118 987 162 C 982 214 962 264 912 276 C 858 288 820 248 770 246 C 720 244 680 287 610 291 C 552 293 500 269 503 249 C 506 231 570 233 626 217 C 646 209 656 200 660 186 Z",
            // one horn, a round full body
            "M 640 134 C 646 116 634 108 612 96 C 588 83 584 62 604 54 C 640 40 700 62 748 64 C 800 66 850 18 920 30 C 978 42 995 104 993 160 C 991 222 974 284 914 292 C 852 300 800 254 742 256 C 690 258 640 294 588 282 C 548 270 552 214 598 192 C 618 183 632 186 640 184 Z",
        )
        private val GUITARS = listOf(
            "M 648 137 C 640 120 622 114 602 100 C 580 84 572 58 588 46 C 606 34 640 40 668 58 C 700 78 736 86 772 74 C 822 58 872 14 928 26 C 980 38 996 98 992 156 C 988 220 962 296 896 304 C 846 309 812 270 768 262 C 722 254 684 298 630 300 C 584 301 548 274 552 250 C 556 230 588 226 614 212 C 636 200 646 196 648 183 Z",
            "M 634 137 C 650 118 640 104 618 90 C 598 76 602 58 624 50 C 664 38 704 66 748 62 C 800 56 846 8 918 18 C 982 28 998 98 996 160 C 994 226 980 294 916 302 C 846 310 800 260 744 258 C 694 256 648 296 596 288 C 552 278 552 220 594 196 C 612 186 624 186 634 183 Z",
            "M 676 137 L 958 12 C 984 3 1002 24 991 46 L 884 150 C 880 156 880 164 884 170 L 991 274 C 1002 296 984 317 958 308 L 676 183 Z",
        )
        private val BASS_GUARDS = listOf(
            "M 652 132 C 640 116 612 98 620 80 C 632 64 676 86 716 98 C 752 108 790 104 822 92 C 842 86 852 98 842 112 C 830 128 818 136 812 150 L 806 206 C 772 224 730 214 704 218 C 676 222 656 208 654 190 Z",
            null,
            "M 656 128 C 664 104 690 92 724 96 C 762 100 786 96 806 92 C 824 92 826 106 818 118 L 806 132 Z",
        )
        private val GUITAR_GUARDS = listOf(
            "M 640 134 C 628 116 596 98 604 80 C 616 62 660 82 700 92 C 744 102 792 92 838 72 C 872 62 890 84 876 106 C 860 126 838 130 830 146 L 826 196 C 790 226 744 214 706 226 C 676 234 644 222 640 188 Z",
            "M 672 128 C 676 104 700 96 730 96 C 770 96 790 88 806 86 C 822 88 822 104 814 116 L 800 130 Z",
            null,
        )
    }
}

/** The instrument, still, over the whole of the scope (1000 to 320), with its own light under it. */
internal fun DrawScope.axe(p: AxePlan, glow: Float = 1f, belt: Color? = null, shine: Float = 0.5f, wornAt: (Int, Int) -> Float = { _, _ -> 0f }) {
    val k = size.width / AxePlan.WIDE
    val f = p.axe.finish
    val board = p.axe.board
    val m = Matrix().apply { scale(k, k) }
    fun on(path: Path) = Path().apply { addPath(path); transform(m) }
    fun at(x: Float, y: Float) = Offset(x * k, y * k)
    val mid = AxePlan.MID
    val body = on(p.body)
    val head = on(p.head)
    val round = StrokeJoin.Round
    val neon = f.kind == AxeFinish.Kind.Neon
    // the light it stands in
    if (glow > 0f) axeLight(p, glow)
    // ---- the body
    fun coat(path: Path, small: Boolean) {
        // (one halo, dying away: laid in many thin coats, two wide ones showed as outlines of their own)
        if (neon) for (i in 0 until HALO) { val t = i / (HALO - 1f); drawPath(path, f.glow.copy(alpha = 0.014f + 0.030f * t * t), style = Stroke((38f - 34f * t) * k * if (small) 0.6f else 1f, join = round)) }
        drawPath(path, Brush.linearGradient(listOf(f.top, f.body, lerp(f.body, f.edge, 0.55f)), at(740f, 20f), at(800f, 310f)))
        clipPath(path) {
            when (f.kind) {
                // dark at the edge, running in: a burst follows the outline, not a circle
                AxeFinish.Kind.Burst -> for (i in 0 until BURST) { val t = i / (BURST - 1f); drawPath(path, lerp(Color(0xFFB8460F), f.edge, t).copy(alpha = 0.07f + 0.13f * t), style = Stroke((118f - 100f * t) * k * if (small) 0.35f else 1f, join = round)) }
                AxeFinish.Kind.Wood -> for (i in 0..15) {
                    val y = 14f + i * 20f
                    val grain = Path().apply {
                        moveTo(0f, y * k)
                        for (s in 0..24) lineTo(s * 42f * k, (y + 5f * sin(s * 0.55f + i * 1.7f) + 9f * sin(s * 0.17f + i)) * k)
                    }
                    drawPath(grain, f.edge.copy(alpha = if (i % 3 == 0) 0.34f else 0.18f), style = Stroke((if (i % 3 == 0) 2.2f else 1.2f) * k))
                }
                AxeFinish.Kind.Sparkle -> {
                    var r = 7L
                    for (i in 0 until 420) {
                        r = (r * 1103515245L + 12345L) and 0x7fffffffL
                        val x = 500f + (r % 500)
                        r = (r * 1103515245L + 12345L) and 0x7fffffffL
                        val y = (r % 320).toFloat()
                        val big = i % 11 == 0
                        drawCircle((if (i % 3 == 0) Color(0xFFFFD9F4) else Color.White).copy(alpha = if (big) 0.8f else 0.34f), (if (big) 1.7f else 1f) * k, at(x, y))
                    }
                }
                else -> {}
            }
            // the room's light along its upper side, its lower side in shade
            if (!small) {
                drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = if (neon) 0.10f else 0.42f), Color.Transparent), at(880f, 52f), 150f * k), 150f * k, at(880f, 52f))
                drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = if (neon) 0.06f else 0.30f), Color.Transparent), at(630f, 60f), 90f * k), 90f * k, at(630f, 60f))
            }
            drawPath(path, f.edge.copy(alpha = 0.55f), style = Stroke(9f * k, join = round))
            drawPath(path, Color.White.copy(alpha = if (neon) 0.12f else 0.38f), style = Stroke(3.2f * k, join = round))
        }
        if (neon) {
            drawPath(path, f.glow, style = Stroke(4.4f * k, join = round))
            drawPath(path, lerp(f.glow, Color.White, 0.7f), style = Stroke(1.5f * k, join = round))
        } else drawPath(path, lerp(f.edge, Color.Black, 0.35f), style = Stroke(1.8f * k, join = round))
    }
    coat(body, false)
    p.guard?.let { g ->
        val guard = on(g)
        clipPath(body) { drawPath(guard, Brush.verticalGradient(listOf(lerp(f.guard, Color.White, 0.16f), f.guard, lerp(f.guard, Color.Black, 0.18f)), 40f * k, 240f * k)) }
        if (neon) {
            // (its edge runs under the body's tube, which is laid again over it)
            clipPath(body) { drawPath(guard, f.glow.copy(alpha = 0.55f), style = Stroke(1.6f * k, join = round)) }
            drawPath(body, f.glow, style = Stroke(4.4f * k, join = round))
            drawPath(body, lerp(f.glow, Color.White, 0.7f), style = Stroke(1.5f * k, join = round))
        } else clipPath(body) { drawPath(guard, Color.White.copy(alpha = 0.45f), style = Stroke(1.6f * k, join = round)) }
        for ((x, y) in GUARD_SCREWS) if (inside(g, x, y)) drawCircle(Color(0xFF9AA3B2), 2.1f * k, at(x, y))
    }
    // ---- its pickups, its bridge, its knobs
    val chrome = Brush.verticalGradient(listOf(Color(0xFFF4F7FC), Color(0xFF9BA6B8), Color(0xFFE2E8F2), Color(0xFF7B8698)), 120f * k, 200f * k)
    fun bar(x: Float, w: Float, h: Float, metal: Boolean = false, lean: Float = 0f, dy: Float = 0f) = rotate(lean, at(x, mid + dy)) {
        val a = at(x - w / 2f, mid + dy - h / 2f)
        val s = Size(w * k, h * k)
        if (metal) drawRoundRect(chrome, a, s, CornerRadius(5f * k)) else drawRoundRect(Brush.verticalGradient(listOf(Color(0xFF2B2F38), Color(0xFF0B0C10)), a.y, a.y + s.height), a, s, CornerRadius(6f * k))
        drawRoundRect(if (metal) Color(0xFF5E6878) else Color.White.copy(alpha = 0.22f), a, s, CornerRadius((if (metal) 5f else 6f) * k), style = Stroke(1.2f * k))
        for (i in 0 until p.n) {
            val y = p.stringY(i, x)
            if (y in (mid + dy - h / 2f)..(mid + dy + h / 2f)) drawCircle(if (metal) Color(0xFF4A5362) else Color(0xFFB9C2D0), 2.3f * k, at(x, y))
        }
    }
    val wide = p.boardHalf(780f) * 2f + 12f
    if (p.guitar) when (p.axe.shape) {
        0 -> { bar(702f, 16f, wide); bar(764f, 16f, wide); bar(826f, 16f, wide, lean = 12f) }
        1 -> { bar(706f, 34f, wide, metal = true); bar(816f, 34f, wide, metal = true) }
        else -> { bar(716f, 34f, wide); bar(812f, 34f, wide) }
    } else when (p.axe.shape) {
        0 -> { bar(770f, 24f, wide / 2f, dy = wide / 4f); bar(792f, 24f, wide / 2f, dy = -wide / 4f); bar(852f, 17f, wide) }
        1 -> { bar(752f, 34f, wide + 6f); bar(842f, 34f, wide + 6f) }
        else -> { bar(730f, 32f, wide, metal = true); bar(834f, 32f, wide, metal = true) }
    }
    val bx = p.bridge
    drawRoundRect(chrome, at(bx - 9f, mid - wide / 2f - 1f), Size(27f * k, (wide + 2f) * k), CornerRadius(4f * k))
    drawRoundRect(Color(0xFF566072), at(bx - 9f, mid - wide / 2f - 1f), Size(27f * k, (wide + 2f) * k), CornerRadius(4f * k), style = Stroke(1.2f * k))
    val knobs = if (p.guitar) when (p.axe.shape) { 0 -> listOf(858f to 92f, 894f to 74f, 930f to 62f); 1 -> listOf(862f to 78f, 906f to 62f, 890f to 100f, 932f to 90f); else -> listOf(880f to 86f, 906f to 62f, 932f to 38f) }
        else when (p.axe.shape) { 0 -> listOf(872f to 90f, 906f to 74f, 940f to 64f); 1 -> listOf(872f to 98f, 904f to 86f, 936f to 80f, 954f to 108f); else -> listOf(866f to 82f, 908f to 66f, 946f to 84f) }
    for ((x, y) in knobs) {
        drawCircle(Color.Black.copy(alpha = 0.35f), 13f * k, at(x + 1f, y + 3f))
        drawCircle(chrome, 11.5f * k, at(x, y))
        drawCircle(Color(0xFF3E4654), 11.5f * k, at(x, y), style = Stroke(1.3f * k))
        drawCircle(Color.White.copy(alpha = 0.5f), 5.5f * k, at(x - 1.5f, y - 2f))
        drawLine(Color(0xFF20242C), at(x, y - 4f), at(x, y - 10f), 1.8f * k, StrokeCap.Round)
    }
    // ---- the head and its tuners
    for ((x, y, way) in p.posts) {
        // (the ear on its stem, past the head's edge)
        val out = (if (p.guitar) 27f else 31f) + if (way > 0 && p.posts.count { it.third > 0 } >= 4) (AxePlan.MID + 12f - y).coerceAtLeast(0f) else 0f
        drawLine(Color(0xFF8D97A8), at(x, y), at(x, y + way * (out - 6f)), 4f * k)
        // (each lit from its own top: by the drawing's one gradient the upper ones were white, the lower grey)
        val ear = if (way > 0) y + out - 8f else y - out - 4f
        val steel = Brush.verticalGradient(listOf(Color(0xFFC9D1DE), Color(0xFF8A95A8), Color(0xFF6C7688)), ear * k, (ear + 12f) * k)
        drawRoundRect(steel, at(x - 7f, if (way > 0) y + out - 8f else y - out - 4f), Size(14f * k, 12f * k), CornerRadius(5f * k))
        drawRoundRect(Color(0xFF4A5362), at(x - 7f, if (way > 0) y + out - 8f else y - out - 4f), Size(14f * k, 12f * k), CornerRadius(5f * k), style = Stroke(1f * k))
    }
    // (the head of the neck's own maple, or in the body's coat where a builder would match it)
    if (neon || p.axe.shape != 0) coat(head, true) else {
        drawPath(head, Brush.verticalGradient(listOf(Color(0xFFF0CE93), Color(0xFFC99757)), 130f * k, 192f * k))
        drawPath(head, Color(0xFF6A4522), style = Stroke(1.6f * k, join = round))
    }
    // ---- the neck
    val end = p.boardEnd
    fun plank(grow: Float) = Path().apply {
        val a = p.boardHalf(p.nut) + grow
        val b = p.boardHalf(end) + grow
        moveTo(p.nut * k, (mid - a) * k); lineTo(end * k, (mid - b) * k); lineTo(end * k, (mid + b) * k); lineTo(p.nut * k, (mid + a) * k); close()
    }
    // (its light stops where the body begins: over it, it was a lit box)
    if (neon) clipPath(body, ClipOp.Difference) { for (i in 0 until 8) drawPath(plank(2.6f), f.glow.copy(alpha = 0.05f), style = Stroke((20f - 2.4f * i) * k, join = round)) }
    drawPath(plank(2.6f), if (neon) lerp(f.body, f.glow, 0.25f) else Color(0xFFB98A50))
    val wood = plank(0f)
    drawPath(wood, Brush.verticalGradient(listOf(lerp(board.real, Color.White, 0.14f), board.real, lerp(board.real, Color.Black, 0.30f)), 132f * k, 188f * k))
    if (neon) clipPath(body, ClipOp.Difference) { drawPath(plank(2.6f), f.glow.copy(alpha = 0.9f), style = Stroke(1.6f * k, join = round)) }
    // where it has been played, the wood shows it: rubbed along the strings, most just behind the fret
    clipPath(wood) {
        for (s in 0 until p.n) for (i in 1..p.frets) {
            val a = wornAt(s, i)
            if (a > 0f) rubbed(s * 7919L + i * 104729L + 17L, p.fretX(i - 1f), p.fretX(i.toFloat()), a, board.worn, board.rub, k) { x -> p.stringY(s, x) }
        }
    }
    for (i in 1..p.frets) {
        val x = p.fretX(i.toFloat())
        val h = p.boardHalf(x)
        drawLine(Color(0xFFD9E0EB).copy(alpha = 0.85f), at(x, mid - h), at(x, mid + h), 1.9f * k)
        // (the wire rubbed bright where the string is pressed on it)
        for (s in 0 until p.n) { val a = wornAt(s, i); if (a > 0.3f) drawLine(Color.White.copy(alpha = 0.9f * a), at(x, p.stringY(s, x) - 5f), at(x, p.stringY(s, x) + 5f), 2.3f * k) }
    }
    for (i in intArrayOf(3, 5, 7, 9, 12, 15, 17, 19, 21)) {
        if (i > p.frets) continue
        val x = (p.fretX(i.toFloat()) + p.fretX(i - 1f)) / 2f
        val r = (if (i > 12) 2.8f else 3.6f) * k
        if (i == 12) {
            // (the two at the octave in the colour of the belt the player has earned in Bass Dojo)
            val d = p.boardHalf(x) * 0.5f
            for (y in floatArrayOf(mid - d, mid + d)) {
                if (belt != null) { drawCircle(belt.copy(alpha = 0.35f), r * 2f, at(x, y)); drawCircle(Color.Black.copy(alpha = 0.5f), r * 1.45f, at(x, y)) }
                drawCircle(belt ?: board.inlay, r * if (belt != null) 1.2f else 1f, at(x, y))
            }
        }
        else drawCircle(board.inlay, r, at(x, mid))
    }
    drawRect(Color(0xFFF5F0E2), at(p.nut - 3.5f, mid - p.boardHalf(p.nut)), Size(5f * k, p.boardHalf(p.nut) * 2f * k))
    // ---- the strings, from their posts over the nut to the bridge
    // (new ones shine like a mirror; played for weeks they go dull and a little brown, as the metal does)
    val metal = if (shine > 0.5f) lerp(Color(0xFFD3DAE6), Color(0xFFE6EBF3), (shine - 0.5f) * 2f) else lerp(Color(0xFF958D7C), Color(0xFFD3DAE6), shine * 2f)
    for (s in 0 until p.n) {
        val w = stringWide(p, s) * k
        val post = p.posts[s]
        val a = at(p.nut, p.stringY(s, p.nut))
        val b = at(bx + 4f, p.stringY(s, bx + 4f))
        drawLine(Color.Black.copy(alpha = 0.30f), a + Offset(0f, 2.4f * k), b + Offset(0f, 2.4f * k), w)
        drawLine(lerp(metal, Color(0xFF8A94A6), 0.18f), at(post.first, post.second), a, w * 0.9f)
        drawLine(metal, a, b, w)
        // (round, not a white tube: its lower edge darker, and on a new one a thin light along the top)
        drawLine(lerp(metal, Color(0xFF3A3F4A), 0.55f).copy(alpha = 0.7f), a + Offset(0f, w * 0.34f), b + Offset(0f, w * 0.34f), w * 0.3f)
        if (shine > 0.2f) drawLine(Color.White.copy(alpha = ((shine - 0.2f) * 1.25f).coerceAtMost(1f)), a - Offset(0f, w * 0.26f), b - Offset(0f, w * 0.26f), w * 0.26f)
        // (the low ones are wound: seen where it is drawn large)
        if (s < 2 && w > 4f) {
            val step = w * 0.55f
            var x = a.x
            while (x < b.x) { val y = a.y + (b.y - a.y) * (x - a.x) / (b.x - a.x); drawLine(Color.Black.copy(alpha = 0.16f), Offset(x, y - w * 0.45f), Offset(x + w * 0.16f, y + w * 0.45f), (w * 0.12f).coerceAtLeast(0.7f)); x += step }
        }
    }
    for ((x, y, _) in p.posts) {
        drawCircle(Color(0xFF4A5362), 5.4f * k, at(x, y))
        drawCircle(chrome, 4.4f * k, at(x, y))
    }
    for (s in 0 until p.n) drawRoundRect(Color(0xFFF7FAFF), at(bx - 3f, p.stringY(s, bx) - 3.6f), Size(11f * k, 7.2f * k), CornerRadius(2f * k))
}

/**
 * The wood where a string is pressed, between the frets at [x0] and [x1] (the string at [yOf]), on a
 * grid [k] pixels to the unit: scratches along the string, on both sides of it,
 * each its own length and strength, over a soft rub. (As one lit oval it read as a reflection in the
 * lacquer, not as wear: the whole-OS critic, round 65.) [soft] is how much of the rub shows.
 */
internal fun DrawScope.rubbed(seed: Long, x0: Float, x1: Float, a: Float, c: Color, soft: Float, k: Float, most: Float = 1f, yOf: (Float) -> Float) {
    val w = x1 - x0
    // (always the same scratches in the same place: the wood keeps what it has)
    var r = seed
    fun next(): Float { r = (r * 1103515245L + 12345L) and 0x7fffffffL; return (r shr 8) % 1000 / 1000f }
    fun line(from: Float, to: Float, dy: Float, wide: Float, strong: Float, peak: Float) {
        val a0 = Offset(from * k, (yOf(from) + dy) * k)
        val a1 = Offset(to * k, (yOf(to) + dy) * k)
        drawLine(
            Brush.linearGradient(0f to c.copy(alpha = 0f), peak * 0.55f to c.copy(alpha = strong * 0.55f * most), peak to c.copy(alpha = strong * most), 1f to c.copy(alpha = 0f), start = a0, end = a1),
            a0, a1, wide * k
        )
    }
    val reach = 4.4f + 4.6f * a
    // the rub under them: soft, long, no edge of its own
    for (n in 0 until 6) { val u = 0.35f + 0.65f * n / 5f; line(x0 + w * 0.06f, x1 + w * 0.06f, 0f, reach * 2.1f * u, (0.05f + 0.19f * a) * soft, 0.66f) }
    // the scratches
    val many = ((6 + 16 * a) * (1.6f - 0.6f * soft)).toInt()
    for (n in 0 until many) {
        val side = (next() + next() - 1f) * reach
        val from = x0 + w * (0.04f + 0.5f * next())
        val to = (from + w * (0.28f + 0.5f * next())).coerceAtMost(x1 + w * 0.09f)
        line(from, to, side, 0.6f + 1.0f * next(), (0.4f + 0.6f * next()) * (0.5f + 0.5f * a), 0.45f + 0.35f * next())
    }
}

/** The light the instrument stands in, over the whole of the scope as [axe] is (and past it). */
internal fun DrawScope.axeLight(p: AxePlan, glow: Float) {
    val k = size.width / AxePlan.WIDE
    val c = Offset(770f * k, AxePlan.MID * k)
    drawCircle(Brush.radialGradient(listOf(p.axe.finish.glow.copy(alpha = 0.30f * glow), Color.Transparent), c, 330f * k), 330f * k, c)
}

/** The coats a neon body's light is laid of. */
private const val HALO = 16

/** The rings a burst is laid of (fewer show as steps across a wall). */
private const val BURST = 26

private val GUARD_SCREWS = listOf(628f to 88f, 700f to 100f, 800f to 104f, 830f to 104f, 690f to 210f, 770f to 210f, 660f to 200f, 860f to 82f, 616f to 88f, 730f to 104f)

private fun inside(g: Path, x: Float, y: Float): Boolean = g.getBounds().deflate(6f).contains(Offset(x, y))

/** A string's thickness on the drawing's grid: the low ones wound and heavy. */
private fun stringWide(p: AxePlan, s: Int): Float = if (p.guitar) 2.3f - 0.28f * s else (if (p.n == 5) 4.2f else 3.7f) - 0.62f * s

/**
 * The instrument alive: the strings the player plucks swing from the fret they hold, a light sits
 * where the finger is, and as it changes ([moved]) the room's light runs once over it.
 */
@Composable
internal fun LiveAxe(guitar: Boolean, modifier: Modifier = Modifier, moved: Int = 0, glow: Float = 1f, tell: Boolean = false, editor: AxeEditor? = null) {
    val axe = MyAxe.of(guitar)
    val plan = remember(guitar, axe) { AxePlan(guitar, axe) }
    val still = OsAccess.still
    val run = remember { Animatable(1f) }
    LaunchedEffect(moved) { if (moved > 0 && !still) { run.snapTo(0f); run.animateTo(1f, tween(620, easing = FastOutSlowInEasing)) } }
    // (the wear as it was last kept: read here, so a kept half minute draws it anew)
    val worn = MyAxe.worn
    val belt = if (guitar) null else com.lumera.app.dojo.DojoProgress.beltMark()
    val context = LocalContext.current
    // (the panel can be opened before the Dojo ever was: its belt read once, off the main thread first)
    if (!guitar) LaunchedEffect(Unit) {
        val dojo = com.lumera.app.dojo.DojoProgress
        if (!dojo.ready) { withContext(Dispatchers.IO) { dojo.warm(context) }; dojo.init(context) }
    }
    Box(modifier) {
        if (glow > 0f) Spacer(Modifier.fillMaxSize().drawBehind { axeLight(plan, glow) })
        // (the instrument in a picture of its own: a hundred paths were drawn again for every frame
        // a string swung over them)
        // (the picture a little larger than the instrument, or its light ended in a straight cut)
        val wear = remember(guitar, worn) { { s: Int, f: Int -> MyAxe.wornAt(guitar, s, f) } }
        StillAxe(plan, wear, belt, Modifier.fillMaxSize(), MyAxe.shine(guitar)) { 1f }
        PlayedStrings(plan, Modifier.fillMaxSize())
        if (editor != null) NewStrings(editor, plan, guitar)
        // ([tell]: the place it is worn most lights once as its page comes, the place the words name)
        val place = if (tell) MyAxe.wornPlace(guitar) else null
        if (place != null && !still) {
            val at = remember { Animatable(0f) }
            LaunchedEffect(Unit) { kotlinx.coroutines.delay(450); at.animateTo(1f, tween(1_500, easing = LinearEasing)) }
            Spacer(Modifier.fillMaxSize().drawBehind {
                val u = at.value
                if (u <= 0f || u >= 1f) return@drawBehind
                val k = size.width / AxePlan.WIDE
                val x = plan.fretX(place.second - 0.42f)
                val o = Offset(x * k, plan.stringY(place.first, x) * k)
                val a = sin(PI.toFloat() * u)
                val c = plan.axe.finish.glow
                drawCircle(Brush.radialGradient(listOf(c.copy(alpha = 0.8f * a), Color.Transparent), o, 26f * k), 26f * k, o)
            })
        }
        // (a band of light across body and neck, once, as the new coat goes on)
        val at = run.value
        if (at < 1f) Spacer(Modifier.fillMaxSize().drawBehind {
            val k = size.width / AxePlan.WIDE
            val m = Matrix().apply { scale(k, k) }
            val x = size.width * (1.25f - 0.75f * at)
            clipPath(Path().apply { addPath(plan.body); transform(m) }) {
                drawRect(Brush.linearGradient(0f to Color.Transparent, 0.5f to Color.White.copy(alpha = 0.55f * sin(PI.toFloat() * at)), 1f to Color.Transparent, start = Offset(x - 90f * k, 0f), end = Offset(x + 90f * k, 60f * k)))
            }
        })
    }
}

/** OK held: a new set goes on, every string drawn bright from its post to the bridge, a light at its end. */
@Composable
private fun NewStrings(editor: AxeEditor, p: AxePlan, guitar: Boolean) {
    var wind by remember { mutableFloatStateOf(0f) }
    var stays by remember { mutableFloatStateOf(0f) }
    val held = editor.heldAt
    suspend fun fades() {
        if (stays <= 0f) return
        var last = withFrameNanos { it }
        while (stays > 0f) withFrameNanos { stays = (stays - (it - last) / 1.1e9f).coerceAtLeast(0f); last = it }
    }
    LaunchedEffect(held) {
        if (held == 0L) {
            // (let go too soon: they run back)
            while (wind > 0f) { withFrameNanos { }; wind = (wind - 0.09f).coerceAtLeast(0f) }
            // (let go while their light still stood: it goes as it would have)
            fades()
            return@LaunchedEffect
        }
        while (true) { withFrameNanos { }; val w = editor.winding(guitar); wind = w; if (w >= 1f) break }
        // (on: their light stays a moment, then they lie there as new ones do)
        stays = 1f; wind = 0f
        fades()
    }
    if (wind <= 0f && stays <= 0f) return
    val lit = if (wind > 0f) 1f else stays
    Spacer(Modifier.fillMaxSize().drawBehind {
        val k = size.width / AxePlan.WIDE
        val c = p.axe.finish.glow
        for (s in 0 until p.n) {
            // (one after the other, the low string first, as they are put on)
            val u = ((if (wind > 0f) wind else 1f) * (1f + 0.12f * (p.n - 1)) - 0.12f * s).coerceIn(0f, 1f)
            if (u <= 0f) continue
            val post = p.posts[s]
            val nut = Offset(p.nut * k, p.stringY(s, p.nut) * k)
            val x = p.nut + (p.bridge - p.nut) * u
            val end = Offset(x * k, p.stringY(s, x) * k)
            val w = stringWide(p, s) * k
            drawLine(Color.White.copy(alpha = lit), Offset(post.first * k, post.second * k), nut, w, StrokeCap.Round)
            drawLine(c.copy(alpha = 0.45f * lit), nut, end, w * 3f, StrokeCap.Round)
            drawLine(Color.White.copy(alpha = lit), nut, end, w * 1.15f, StrokeCap.Round)
            if (u < 1f) { drawCircle(c.copy(alpha = 0.5f), 9f * k, end); drawCircle(Color.White, 4f * k, end) }
        }
    })
}

/** The strings as they are played, over the still drawing (nothing asked for while they rest). */
@Composable
private fun PlayedStrings(p: AxePlan, modifier: Modifier) {
    val still = OsAccess.still
    var swing by remember { mutableFloatStateOf(0f) }
    var phase by remember { mutableFloatStateOf(0f) }
    var midi by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        fun live() = if (Jam.live) ((Jam.meters.outRmsDb + 44f) / 34f).coerceIn(0f, 1f) else 0f
        // (or the last note played on it, still dying away: see JamEcho)
        fun played() = maxOf(live(), JamEcho.level(p.guitar))
        while (true) {
            snapshotFlow { played() > 0.04f }.first { it }
            var last = withFrameNanos { it }
            while (true) {
                val now = withFrameNanos { it }
                val dt = ((now - last) / 1e9f).coerceIn(0f, 0.05f)
                last = now
                if (live() < JamEcho.level(p.guitar)) midi = JamEcho.midi else Jam.note?.let { midi = it.midi.roundToInt() }
                val want = played()
                swing += (want - swing) * (1f - exp(-dt * if (want > swing) 45f else 7f))
                phase = (phase + dt * (2f * PI.toFloat()) * 9f) % (2f * PI.toFloat())
                if (swing < 0.01f && want < 0.04f) break
            }
            swing = 0f
        }
    }
    val open = MyAxe.open(p.guitar)
    val s = open.indexOfLast { it <= midi }
    val a = swing
    val ph = phase
    val body = remember { Path() }
    val core = remember { Path() }
    Spacer(modifier.graphicsLayer().drawBehind {
        if (s < 0 || s >= p.n || a < 0.02f) return@drawBehind
        sounding(p, s, (midi - open[s]).coerceIn(0, p.frets), a, ph, p.axe.finish.glow, still, body, core)
    })
}

/** Where the finger is on string [s] at [fret], in pixels of a scope the instrument fills. */
internal fun DrawScope.finger(p: AxePlan, s: Int, fret: Int): Offset {
    val k = size.width / AxePlan.WIDE
    val x = if (fret == 0) p.nut else p.fretX(fret.toFloat()) * 0.7f + p.fretX(fret - 1f) * 0.3f
    return Offset(x * k, p.stringY(s, x) * k)
}

/** One string sounding over the still drawing: it swings from the fret held to the bridge, [a] strong, a light at the finger. */
internal fun DrawScope.sounding(p: AxePlan, s: Int, fret: Int, a: Float, phase: Float, c: Color, still: Boolean, body: Path, core: Path) {
    val k = size.width / AxePlan.WIDE
    val x0 = p.fretX(fret.toFloat())
    val from = Offset(x0 * k, p.stringY(s, x0) * k)
    val to = Offset(p.bridge * k, p.stringY(s, p.bridge) * k)
    drawLine(c.copy(alpha = 0.35f * a), from, to, 12f * k * a + 2f * k, StrokeCap.Round)
    if (still) drawLine(lerp(c, Color.White, 0.6f), from, to, stringWide(p, s) * k * 1.4f)
    else swing(from, to, 8.5f * k * a, phase, c, stringWide(p, s) * k, 1f, body, core)
    if (fret > 0) {
        val o = finger(p, s, fret)
        // (it goes out with the note)
        val lit = (a * 5f).coerceAtMost(1f)
        drawCircle(c.copy(alpha = 0.45f * lit), 9f * k, o)
        drawCircle(Color.White.copy(alpha = lit), 4.4f * k, o)
    }
}

/** An instrument that only stands there, in a picture of its own (moved, dimmed and lit without being drawn again). */
@Composable
internal fun StillAxe(plan: AxePlan, wornAt: (Int, Int) -> Float, belt: Color?, modifier: Modifier, shine: Float = 0.5f, alpha: () -> Float) {
    Spacer(modifier.layout { m, c ->
        val pad = (c.maxWidth * 0.03f).roundToInt()
        val p = m.measure(Constraints.fixed(c.maxWidth + 2 * pad, c.maxHeight + 2 * pad))
        layout(c.maxWidth, c.maxHeight) { p.place(-pad, -pad) }
    }.graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen; this.alpha = alpha() }.drawWithCache {
        val pad = (size.width / 1.06f * 0.03f).roundToInt().toFloat()
        onDrawBehind { inset(pad) { axe(plan, 0f, belt, shine, wornAt) } }
    })
}

/** Only the instrument's outline, dashed: where one will stand. */
internal fun DrawScope.axeOutline(p: AxePlan, c: Color) {
    val k = size.width / AxePlan.WIDE
    val m = Matrix().apply { scale(k, k) }
    val dash = Stroke(1.5f * density, pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f * density, 6f * density)), join = StrokeJoin.Round)
    val body = Path().apply { addPath(p.body); transform(m) }
    val head = Path().apply { addPath(p.head); transform(m) }
    drawPath(body, c.copy(alpha = c.alpha * 0.12f))
    drawPath(head, c.copy(alpha = c.alpha * 0.12f))
    clipPath(head, ClipOp.Difference) { drawPath(body, c, style = dash) }
    drawPath(head, c, style = dash)
    clipPath(body, ClipOp.Difference) {
        for (way in floatArrayOf(-1f, 1f)) drawLine(c, Offset(p.nut * k, (AxePlan.MID + way * p.boardHalf(p.nut)) * k), Offset(p.boardEnd * k, (AxePlan.MID + way * p.boardHalf(p.boardEnd)) * k), 1.5f * density, pathEffect = dash.pathEffect)
    }
}

/**
 * Two of the player's own headstock, standing: the one behind an outline, dashed ([pale]), the one in
 * front in its finish. The sign of the other player.
 */
internal fun DrawScope.twoHeads(p: AxePlan, pale: Color, ink: Color) {
    val box = p.head.getBounds()
    val apart = size.width * 0.19f
    // (its ears hang past the outline: room for them in the measure)
    val k = minOf(size.height * 0.94f / box.width, (size.width - apart) * 0.94f / (box.height + 24f))
    fun turned(dx: Float) = Matrix().apply {
        // (the nut down, the head's top up)
        translate(size.width / 2f + dx, size.height / 2f)
        rotateZ(90f)
        scale(k, k)
        translate(-box.center.x, -box.center.y - 6f)
    }
    val back = Path().apply { addPath(p.head); transform(turned(apart / 2f)) }
    drawPath(back, pale.copy(alpha = 0.10f))
    drawPath(back, pale.copy(alpha = 0.8f), style = Stroke(1.4f * density, join = StrokeJoin.Round, pathEffect = PathEffect.dashPathEffect(floatArrayOf(3.4f * density, 2.6f * density))))
    val m = turned(-apart / 2f)
    val front = Path().apply { addPath(p.head); transform(m) }
    val f = p.axe.finish
    for ((x, y, way) in p.posts) drawLine(Color(0xFFB4BECF), m.map(Offset(x, y)), m.map(Offset(x, AxePlan.MID + way * (box.height / 2f + 7f))), 7f * k, StrokeCap.Round)
    drawPath(front, ink, style = Stroke(4f * density, join = StrokeJoin.Round))
    val natural = f.kind != AxeFinish.Kind.Neon && p.axe.shape == 0
    drawPath(front, if (natural) Color(0xFFE0B878) else lerp(f.body, f.top, 0.6f))
    drawPath(front, if (natural) Color(0xFFF6DFB2) else lerp(f.glow, Color.White, 0.15f), style = Stroke(1.6f * density, join = StrokeJoin.Round))
    for ((x, y, _) in p.posts) drawCircle(if (natural) Color(0xFF5E6878) else Color(0xFFF1F5FB), 4.6f * k, m.map(Offset(x, y)))
}
