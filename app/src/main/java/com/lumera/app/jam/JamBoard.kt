package com.lumera.app.jam

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lumera.app.control.ccPane
import com.lumera.app.os.OsAccess
import kotlinx.coroutines.flow.first
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sin

/** A pedal's knob: the engine's setting it turns, from where to where, and what it reads. */
internal class JamKnob(val label: String, val param: Int, val min: Float, val max: Float, val step: Float, val text: (Float) -> String) {
    fun at(v: Float) = ((v - min) / (max - min)).coerceIn(0f, 1f)
}

/**
 * Where the player is on the pedalboard. A pedal is stomped on as a real one: its light turns at
 * the press, the sound as the foot lifts. Held down instead, its knob comes up under the thumb and
 * the arrows turn it (a pedal with two knobs: left and right the one, up and down the other).
 */
internal class JamBoard(private val snd: (com.lumera.app.os.OsSounds.Kind) -> Unit, private val post: (Runnable, Long) -> Unit, private val drop: (Runnable) -> Unit) {
    var at by mutableIntStateOf(0)
    /** The pedal under the foot now: its light has turned, its sound not yet. */
    var stomp by mutableIntStateOf(-1)
        private set
    /** The knob of the pedal in focus is held: the arrows turn it. */
    var turning by mutableStateOf(false)
        private set

    private fun pedals() = pedalsOf(Jam.guitar)

    fun on(i: Int): Boolean = pedals().getOrNull(i)?.let { Jam.on(it.on) != (stomp == i) } ?: false

    private val hold = Runnable {
        val p = pedals().getOrNull(stomp) ?: return@Runnable
        stomp = -1
        // (a knob on a pedal that is off turns nothing one can hear)
        if (!Jam.on(p.on)) Jam.tweak(p.on, 1f)
        turning = true
        snd(com.lumera.app.os.OsSounds.Kind.Open)
    }

    fun down() {
        if (turning) { turning = false; snd(com.lumera.app.os.OsSounds.Kind.Select); return }
        val p = pedals().getOrNull(at) ?: return
        stomp = at
        snd(if (Jam.on(p.on)) com.lumera.app.os.OsSounds.Kind.Off else com.lumera.app.os.OsSounds.Kind.On)
        post(hold, HOLD_MS)
    }

    fun up() {
        drop(hold)
        val p = pedals().getOrNull(stomp) ?: return
        Jam.tweak(p.on, if (Jam.on(p.on)) 0f else 1f)
        stomp = -1
    }

    /** The board is left, or another sound picked, with the foot still down: nothing was stomped on. */
    fun leave() {
        drop(hold)
        stomp = -1
        turning = false
    }

    /** An arrow; false when there is nothing that way. */
    fun move(dx: Int, dy: Int, repeat: Int): Boolean {
        val ps = pedals()
        if (turning) {
            val knobs = ps.getOrNull(at)?.knobs ?: return false
            val k = if (dy != 0 && knobs.size > 1) knobs[1] else knobs.firstOrNull() ?: return false
            val by = (dx - dy) * k.step * (if (repeat > 10) 3 else 1)
            val now = Jam.param(k.param)
            val to = (now + by).coerceIn(k.min, k.max)
            if (to == now) return false
            Jam.tweak(k.param, to)
            return true
        }
        val col = at % 3 + dx
        val row = at / 3 + dy
        val to = row * 3 + col
        if (col !in 0..2 || row < 0 || to !in ps.indices) return false
        at = to
        snd(com.lumera.app.os.OsSounds.Kind.Move)
        return true
    }

    companion object { const val HOLD_MS = 420L }
}

// ==================================================================== the signal

/**
 * What the player sends into the cable, a second of it: the newest at the front. It costs nothing
 * while they rest (no frame is asked for once the last of it has run out of the cable).
 */
private class Signal {
    val past = FloatArray(N)
    var tick by mutableIntStateOf(0)

    fun at(u: Float): Float {
        val x = (u.coerceIn(0f, 1f) * (N - 1))
        val i = x.toInt().coerceAtMost(N - 2)
        return past[i] + (past[i + 1] - past[i]) * (x - i)
    }

    suspend fun run() {
        fun played() = if (Jam.live) ((Jam.meters.outRmsDb + 46f) / 38f).coerceIn(0f, 1f) else 0f
        while (true) {
            snapshotFlow { played() > 0.05f }.first { it }
            var last = withFrameNanos { it }
            var own = 0f
            var due = 0f
            while (true) {
                val now = withFrameNanos { it }
                val dt = ((now - last) / 1e9f).coerceIn(0f, 0.1f)
                last = now
                val want = played()
                own += (want - own) * (1f - exp(-dt * if (want > own) 60f else 9f))
                due += dt * N / SECONDS
                val steps = due.toInt().coerceAtMost(N)
                due -= steps
                if (steps > 0) {
                    System.arraycopy(past, 0, past, steps, N - steps)
                    for (i in 0 until steps) past[i] = own
                }
                tick++
                if (own < 0.02f && past.all { it < 0.02f }) break
            }
            past.fill(0f)
            tick++
        }
    }

    private companion object { const val N = 48; const val SECONDS = 0.7f }
}

/** A way through the pedals, cut into short pieces: where each piece is and which pedal it comes from. */
private class Way(val pts: List<Offset>, val u: FloatArray, val after: IntArray)

private fun wayOf(path: Path, longest: Float, after: (Offset, Float) -> Int): Way {
    val m = PathMeasure().apply { setPath(path, false) }
    val len = m.length
    val pts = ArrayList<Offset>()
    val us = ArrayList<Float>()
    // long pieces where it runs straight, short ones where it bends
    var at = 0f
    val fine = (longest / 6f).coerceAtLeast(1f)
    while (true) {
        pts += m.getPosition(at); us += at / len
        if (at >= len) break
        val dir = m.getTangent(at)
        var next = at + fine
        while (next < at + longest && next < len) {
            val t = m.getTangent(next)
            if (t.x * dir.x + t.y * dir.y < 0.985f) break
            next += fine
        }
        at = next.coerceAtMost(len)
    }
    return Way(pts, us.toFloatArray(), IntArray(pts.size - 1) { after(pts[it], us[it]) })
}

/**
 * The cable: dark rubber with the player's own sound running through it as light, in the
 * instrument's colour until a pedal that is on gives it some of its own.
 */
private fun DrawScope.cable(way: Way, colors: List<Color>, sig: Signal, still: Boolean, thick: Float, plate: Float, kick: Int = -1, gone: Float = 1f) {
    val n = way.pts.size - 1
    // (a pedal just stepped on sends its colour down the cable, from itself to the TV)
    val from = if (kick < 0 || gone >= 1f || still) -1f else way.u[way.after.indexOfFirst { it >= kick }.coerceAtLeast(0)]
    fun level(i: Int): Float {
        val s = if (still) sig.at(0f) else sig.at(way.u[i])
        if (from < 0f) return s
        val d = (way.u[i] - (from + gone * 0.5f)) / 0.045f
        return if (way.u[i] < from) s else maxOf(s, (1f - gone) * 1.2f * exp(-d * d)).coerceAtMost(1f)
    }
    fun tint(i: Int) = colors[(way.after[i] + 1).coerceIn(0, colors.size - 1)]
    // (each piece takes the place of what it overlaps, in a layer of its own: no beads where they meet)
    if (plate < 0.5f) for ((wide, share) in GLOW) for (i in 0 until n) {
        val s = level(i)
        if (s > 0.05f) drawLine(tint(i).copy(alpha = share * s), way.pts[i], way.pts[i + 1], thick * wide, StrokeCap.Round, blendMode = BlendMode.Src)
    }
    val rubber = if (plate > 0.5f) Color(0xFFD3DAE6) else Color(0xFF080E1D)
    for (i in 0 until n) drawLine(rubber, way.pts[i], way.pts[i + 1], thick, StrokeCap.Round)
    for (i in 0 until n) {
        val s = level(i)
        val c = if (plate > 0.5f) lerp(tint(i), Color(0xFF0B0D12), 0.25f) else lerp(tint(i), Color.White, 0.45f * s)
        drawLine(lerp(rubber, c, 0.38f + 0.62f * s), way.pts[i], way.pts[i + 1], thick * (0.34f + 0.26f * s), StrokeCap.Round)
    }
}

private val GLOW = listOf(3.6f to 0.13f, 2.1f to 0.32f)

/** The colour the sound has after each pedal: the instrument's own first, then tinted by each that is on. */
private fun tints(accent: Color, pedals: List<JamPedal>, on: (Int) -> Boolean): List<Color> {
    val out = ArrayList<Color>()
    out += accent
    pedals.forEachIndexed { i, p -> out += if (on(i)) lerp(out.last(), p.color, 0.75f) else out.last() }
    return out
}

// ==================================================================== the main page's line

/**
 * The pedals on the panel's front page: one line, one press. The cable runs through them all, those
 * that are on lit in their colours, and what is played runs through it as light. OK opens the board.
 */
@Composable
internal fun ChainLine(accent: Color, focused: Boolean, give: JamPress) {
    val pedals = pedalsOf(Jam.guitar)
    val lit by animateFloatAsState(if (focused) 1f else 0f, spring(dampingRatio = 1f, stiffness = 700f), label = "JamChain")
    val plate = lit
    val ink = if (plate > 0.5f) Ink else Color.White
    val states = pedals.map { Jam.on(it.on) }
    Row(
        Modifier.fillMaxWidth().height(50.dp).gives(give, focused)
            .ccPane(RoundedCornerShape(14.dp), { lit })
            .padding(start = 12.dp, end = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        PanelWords("Pedals", 12.5.sp, ink, shade = plate < 0.5f)
        Spacer(Modifier.width(10.dp))
        Box(Modifier.weight(1f).fillMaxHeight()) {
            Cable(Modifier.fillMaxWidth().fillMaxHeight(), 3.6.dp, tints(accent, pedals) { states[it] }, plate) { size ->
                val y = size.height / 2f
                val p = Path().apply { moveTo(0f, y); lineTo(size.width, y) }
                val step = size.width / pedals.size
                wayOf(p, 10.dp.toPx()) { at, _ -> (at.x / step - 0.5f).let { if (it < 0f) -1 else it.toInt() }.coerceAtMost(pedals.size - 1) }
            }
            Row(Modifier.fillMaxWidth().fillMaxHeight(), verticalAlignment = Alignment.CenterVertically) {
                pedals.forEachIndexed { i, p ->
                    val on by animateFloatAsState(if (states[i]) 1f else 0f, tween(160), label = "JamChainOn")
                    val g = on
                    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                        Box(Modifier.size(28.dp).drawBehind {
                            val r = size.minDimension / 2f
                            // (the ground first: the cable goes in at one side and out at the other)
                            drawCircle(if (plate > 0.5f) Color(0xFFE9EEF7) else Color(0xFF15213C), r)
                            drawCircle(lerp(ink.copy(alpha = 0.06f), p.color.copy(alpha = if (plate > 0.5f) 0.55f else 0.3f), g), r)
                            drawCircle(lerp(ink.copy(alpha = 0.22f), if (plate > 0.5f) lerp(p.color, Ink, 0.3f) else p.color, g), r - 0.8.dp.toPx(), style = Stroke(1.6.dp.toPx()))
                            val c = if (plate > 0.5f) Ink.copy(alpha = 0.4f + 0.6f * g) else lerp(Color.White.copy(alpha = 0.4f), lerp(p.color, Color.White, 0.35f), g)
                            translate(0f, -1.dp.toPx()) { scaleAbout(0.86f) { pedalGlyph(p.name, c) } }
                        })
                    }
                }
            }
        }
        Spacer(Modifier.width(6.dp))
        Box(Modifier.size(8.dp, 14.dp).drawBehind {
            val u = 1.dp.toPx()
            val path = Path().apply { moveTo(1.5f * u, 2f * u); lineTo(size.width - 1.5f * u, size.height / 2f); lineTo(1.5f * u, size.height - 2f * u) }
            drawPath(path, ink.copy(alpha = 0.6f), style = Stroke(1.8f * u, cap = StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round))
        })
    }
}

private fun DrawScope.scaleAbout(k: Float, block: DrawScope.() -> Unit) {
    drawContext.canvas.save()
    drawContext.transform.scale(k, k, Offset(size.width / 2f, size.height / 2f))
    block()
    drawContext.canvas.restore()
}

/** The cable in a layer of its own: its frames never draw the glass sheet round it again. */
@Composable
private fun Cable(modifier: Modifier, thick: Dp, colors: List<Color>, plate: Float, kick: Int = -1, gone: () -> Float = { 1f }, end: Boolean = false, way: DrawScope.(Size) -> Way) {
    val still = OsAccess.still
    val sig = remember { Signal() }
    LaunchedEffect(Unit) { sig.run() }
    // (read here: a draw-only read in the panel's window did not always reach the screen)
    val tick = sig.tick
    val card = (Jam.route?.outKind ?: Jam.outPick ?: OutKind.Card) == OutKind.Card
    val kept = remember { arrayOfNulls<Any>(2) }
    val sheet = remember { Paint() }
    Spacer(modifier.graphicsLayer().drawBehind {
        if (tick < 0) return@drawBehind
        if (kept[0] != size) { kept[0] = size; kept[1] = way(size) }
        // (a sheet of its own, wider than the row: the cable runs out past both sides)
        val room = 30.dp.toPx()
        drawContext.canvas.saveLayer(Rect(-room, -room, size.width + room, size.height + room), sheet)
        cable(kept[1] as Way, colors, sig, still, thick.toPx(), plate, kick, gone())
        drawContext.canvas.restore()
        // where it goes out, on the sheet's edge: the sound card's own jack, headphones or the TV
        if (end) (kept[1] as Way).pts.last().let { e ->
            val d = density
            val c = Offset(e.x - 1f * d, e.y)
            val w = colors.last()
            drawRoundRect(Color(0xFF101A33), c - Offset(11f * d, 12f * d), Size(22f * d, 24f * d), CornerRadius(7f * d))
            drawRoundRect(lerp(Color.White, w, 0.5f).copy(alpha = 0.5f), c - Offset(11f * d, 12f * d), Size(22f * d, 24f * d), CornerRadius(7f * d), style = Stroke(1.2f * d))
            val ink = Color.White.copy(alpha = 0.9f)
            if (card) {
                drawCircle(ink, 5.6f * d, c, style = Stroke(1.5f * d))
                drawCircle(ink, 2.1f * d, c)
            } else {
                drawRoundRect(ink, c - Offset(6.5f * d, 5.5f * d), Size(13f * d, 8.5f * d), CornerRadius(1.8f * d), style = Stroke(1.4f * d))
                drawLine(ink, c + Offset(-3f * d, 5.8f * d), c + Offset(3f * d, 5.8f * d), 1.4f * d, StrokeCap.Round)
            }
        }
    })
}

// ==================================================================== the board

private val BOX_W = 102.dp
private val BOX_H = 142.dp
private val JACK = 46.dp

/**
 * The pedalboard: the six pedals as they stand on a stage floor, the cable from the player's own
 * string (the sheet's edge) through each of them in the order the sound goes, and out to the TV.
 */
@Composable
internal fun BoardPage(accent: Color, board: JamBoard, give: JamPress, width: Dp, height: Dp?) {
    val pedals = pedalsOf(Jam.guitar)
    Column(Modifier.width(width).then(if (height != null) Modifier.height(height) else Modifier)) {
        val name = Jam.current?.name ?: ""
        PageHead("Pedals", "$name · each sound keeps its own")
        Spacer(Modifier.height(7.dp))
        val gap = (width - BOX_W * 3) / 2
        val between = 24.dp
        val wins = tints(accent, pedals) { board.on(it) }
        var kick by remember { mutableIntStateOf(-1) }
        val gone = remember { Animatable(1f) }
        var kicks by remember { mutableIntStateOf(0) }
        LaunchedEffect(board.stomp) { if (board.stomp >= 0) { kick = board.stomp; kicks++ } }
        LaunchedEffect(kicks) { if (kicks > 0) { gone.snapTo(0f); gone.animateTo(1f, tween(620)) } }
        Box(Modifier.fillMaxWidth().height(BOX_H * 2 + between)) {
            Cable(Modifier.fillMaxWidth().height(BOX_H * 2 + between), 5.dp, wins, 0f, kick, { gone.value }, end = true) { size ->
                val y1 = JACK.toPx()
                val y2 = (BOX_H + between + JACK).toPx()
                val turn = (BOX_H + between / 2).toPx()
                val out = 9.dp.toPx()
                val r = 10.dp.toPx()
                val w = size.width
                val p = Path().apply {
                    moveTo(-14.dp.toPx(), y1)
                    lineTo(w + out - r, y1)
                    quadraticTo(w + out, y1, w + out, y1 + r)
                    lineTo(w + out, turn - r)
                    quadraticTo(w + out, turn, w + out - r, turn)
                    lineTo(-out + r, turn)
                    quadraticTo(-out, turn, -out, turn + r)
                    lineTo(-out, y2 - r)
                    quadraticTo(-out, y2, -out + r, y2)
                    lineTo(w + 14.dp.toPx(), y2)
                }
                val cell = (BOX_W + gap).toPx()
                val half = BOX_W.toPx() / 2f
                wayOf(p, 12.dp.toPx()) { at, _ ->
                    val second = at.y > turn + 1f || (at.y >= y2 - r)
                    val first = at.y < y1 + 1f
                    when {
                        first -> if (at.x < half) -1 else ((at.x - half) / cell).toInt().coerceIn(0, 2)
                        second && at.x > half && at.y > y2 - 1f -> 3 + ((at.x - half) / cell).toInt().coerceIn(0, 2)
                        else -> 2
                    }
                }
            }
            pedals.forEachIndexed { i, p ->
                Box(Modifier.offset((BOX_W + gap) * (i % 3), (BOX_H + between) * (i / 3))) {
                    Stompbox(p, board.on(i), board.at == i, board.at == i && board.turning, board.turning && board.at != i, board.stomp == i, give)
                }
            }
        }
        Spacer(Modifier.weight(1f))
        // what the pedal in focus is, and what the remote does to it
        val p = pedals.getOrNull(board.at)
        if (p != null) {
            val two = p.knobs.size > 1
            PanelWords(
                if (board.turning) p.knobs.joinToString("   ") { "${it.label} ${it.text(Jam.param(it.param))}" } else "${p.name} ${p.what}",
                13.sp, Color.White, Modifier.fillMaxWidth().padding(horizontal = 4.dp)
            )
            Spacer(Modifier.height(3.dp))
            PanelWords(
                if (board.turning) "The arrows turn ${if (two) "them" else "it"} · OK when it sounds right"
                else "OK turns it ${if (board.on(board.at)) "off" else "on"} · hold OK for its ${if (two) "knobs" else "knob"}",
                12.sp, Color.White.copy(alpha = 0.7f), Modifier.fillMaxWidth().padding(horizontal = 4.dp)
            )
        }
        Spacer(Modifier.height(4.dp))
    }
}

@Composable
private fun Stompbox(p: JamPedal, on: Boolean, focused: Boolean, turning: Boolean, aside: Boolean, foot: Boolean, give: JamPress) {
    val lit by animateFloatAsState(if (focused) 1f else 0f, spring(dampingRatio = 0.8f, stiffness = 700f), label = "JamBox")
    val glow by animateFloatAsState(if (on) 1f else 0f, tween(if (on) 70 else 160), label = "JamBoxOn")
    val up by animateFloatAsState(if (turning) 1f else 0f, spring(dampingRatio = 0.75f, stiffness = 420f), label = "JamBoxKnob")
    val back by animateFloatAsState(if (aside) 1f else 0f, tween(180), label = "JamBoxAside")
    val vals = p.knobs.map { k -> val v = k.at(Jam.param(k.param)); val a by animateFloatAsState(v, spring(dampingRatio = 0.8f, stiffness = 900f), label = "JamKnob"); a }
    val sunk = remember { Animatable(0f) }
    // (the lamp flares as it is stepped on, and settles)
    val flare = remember { Animatable(0f) }
    val was = remember { booleanArrayOf(on) }
    LaunchedEffect(on) { if (on && !was[0]) { was[0] = true; flare.snapTo(1f); flare.animateTo(0f, tween(420)) } else was[0] = on }
    val bloom = flare.value
    LaunchedEffect(foot) { if (foot) sunk.snapTo(1f) else sunk.animateTo(0f, spring(dampingRatio = 0.45f, stiffness = 900f)) }
    // (all read here, in the composition: draw-only reads in the glass did not always reach the screen)
    val l = lit
    val g = glow
    val u = up
    val dip = sunk.value
    val away = back
    val told = remember(focused, on, turning) { booleanArrayOf(!focused) }
    Box(
        Modifier.size(BOX_W, BOX_H)
            .gives(give, focused && !turning)
            .graphicsLayer { val k = 1f + 0.045f * l; scaleX = k; scaleY = k }
            .drawWithCache {
                val d = density
                val w = size.width
                val h = size.height
                val round = CornerRadius(15f * d)
                val face = lerp(lerp(Color(0xFF26324D), p.color, 0.14f), lerp(p.color, Color(0xFF0A1022), 0.10f), g)
                val foot2 = lerp(lerp(Color(0xFF18213A), p.color, 0.08f), lerp(p.color, Color(0xFF0A1022), 0.42f), g)
                val top = Brush.verticalGradient(listOf(face, foot2))
                val edge = lerp(foot2, Color(0xFF04070F), 0.55f)
                val shine = Brush.verticalGradient(0f to Color.White.copy(alpha = 0.26f), 0.35f to Color.White.copy(alpha = 0f), endY = h)
                val chrome = Brush.verticalGradient(listOf(Color(0xFFF4F7FC), Color(0xFF8D97AB), Color(0xFFD5DBE7)), startY = h - 44f * d, endY = h - 14f * d)
                val ink = lerp(Color.White.copy(alpha = 0.75f), Color(0xFF0B0D12), g)
                val arrow = Path()
                onDrawWithContent {
                    // its shade on the floor, and its light when it is on
                    drawRoundRect(Color(0xFF02040A).copy(alpha = 0.42f), Offset(1f * d, 5f * d), Size(w - 2f * d, h), round)
                    if (g > 0f) drawRoundRect(p.color.copy(alpha = 0.16f * g * (1f - away)), Offset(-5f * d, -4f * d), Size(w + 10f * d, h + 9f * d), CornerRadius(20f * d))
                    // the cable's plugs
                    for (x in floatArrayOf(-5f * d, w - 3f * d)) drawRoundRect(Color(0xFFAEB7C8), Offset(x, JACK.toPx() - 5f * d), Size(8f * d, 10f * d), CornerRadius(2f * d))
                    // the box: its side, its face, the light along its upper edge
                    drawRoundRect(edge, size = size, cornerRadius = round)
                    drawRoundRect(top, Offset(0f, 0f), Size(w, h - 4f * d), round)
                    drawRoundRect(shine, Offset(0f, 0f), Size(w, h - 4f * d), round)
                    drawRoundRect(Color.White.copy(alpha = 0.28f), Offset(0.6f * d, 0.6f * d), Size(w - 1.2f * d, h - 5.2f * d), round, style = Stroke(1.2f * d))
                    for (sx in floatArrayOf(9f * d, w - 9f * d)) for (sy in floatArrayOf(10f * d, h - 14f * d)) {
                        drawCircle(Color.Black.copy(alpha = 0.28f), 2.2f * d, Offset(sx, sy))
                        drawCircle(Color.White.copy(alpha = 0.35f), 2.2f * d, Offset(sx, sy), style = Stroke(0.6f * d))
                    }
                    // the light
                    val lamp = Offset(w / 2f, 11f * d)
                    if (g > 0f) (12f + 26f * bloom).let { drawCircle(Brush.radialGradient(0f to Color.White.copy(alpha = 0.95f * g), 0.35f to lerp(p.color, Color.White, 0.6f).copy(alpha = 0.5f * g), 1f to p.color.copy(alpha = 0f), center = lamp, radius = it * d), it * d, lamp) }
                    drawCircle(lerp(Color(0xFF0A0F1D), Color.White, g), 3f * d, lamp)
                    drawCircle(Color.Black.copy(alpha = 0.35f), 3.6f * d, lamp, style = Stroke(1f * d))
                    // the knobs, larger while they are turned
                    val n = vals.size
                    for (i in 0 until n) {
                        val r = (if (n > 1) 15f else 20f) * d * (1f + (if (n > 1) 0.16f else 0.22f) * u)
                        val c = Offset(if (n > 1) w * (0.27f + 0.46f * i) else w / 2f, 47f * d)
                        knob(c, r, vals[i], ink, u, g)
                    }
                    // the switch under the foot: it goes down into its ring; a knob in hand, its place
                    // says which way each one turns
                    val fy = h - 28.5f * d
                    val here = 1f - u.coerceIn(0f, 1f)
                    if (here > 0.01f) {
                        val s = Offset(w / 2f, fy - 0.5f * d + 3.4f * d * dip)
                        val cap = 12f * d * (1f - 0.12f * dip)
                        drawCircle(Color.Black.copy(alpha = 0.32f * here), 16.5f * d, Offset(w / 2f, fy + 1f * d))
                        drawCircle(lerp(Color(0xFF5D6679), Color(0xFF1B2130), dip.coerceIn(0f, 1f)).copy(alpha = here), 15f * d, Offset(w / 2f, fy))
                        drawCircle(chrome, cap, s, alpha = here)
                        drawCircle(Color.Black.copy(alpha = (0.45f * dip.coerceIn(0f, 1f)) * here), cap, s)
                        drawCircle(Color.Black.copy(alpha = (0.16f + 0.3f * dip.coerceIn(0f, 1f)) * here), cap, s, style = Stroke((1.2f + 1.6f * dip.coerceIn(0f, 1f)) * d))
                        drawCircle(Color.White.copy(alpha = 0.55f * (1f - dip).coerceIn(0f, 1f) * here), 4.5f * d, s + Offset(-3f * d, -3.5f * d))
                    }
                    if (u > 0.01f) for (i in 0 until n) {
                        val c = Offset(if (n > 1) w * (0.27f + 0.46f * i) else w / 2f, fy)
                        for (way in intArrayOf(-1, 1)) {
                            arrow.rewind()
                            val q = 5f * d
                            if (i == 0) { val x0 = c.x + way * 5f * d; arrow.moveTo(x0, c.y - q); arrow.lineTo(x0 + way * 7f * d, c.y); arrow.lineTo(x0, c.y + q) }
                            else { val y0 = c.y + way * 4f * d; arrow.moveTo(c.x - q, y0); arrow.lineTo(c.x, y0 + way * 7f * d); arrow.lineTo(c.x + q, y0) }
                            arrow.close()
                            drawPath(arrow, ink.copy(alpha = 0.85f * u.coerceIn(0f, 1f)))
                        }
                    }
                    drawContent()
                    // another pedal's knob is in hand: this one steps back into the dark
                    if (away > 0f) drawRoundRect(Color(0xFF16223F).copy(alpha = 0.66f * away), Offset(-1f * d, -1f * d), Size(w + 2f * d, h + 2f * d), round)
                    // in focus: the white frame
                    if (l > 0f) drawRoundRect(Color.White.copy(alpha = l.coerceIn(0f, 1f)), Offset(-4.5f * d, -4.5f * d), Size(w + 9f * d, h + 9f * d), CornerRadius(19f * d), style = Stroke(3f * d))
                    if (!told[0] && l > 0.98f && g == (if (on) 1f else 0f) && (!turning || u > 0.97f)) {
                        told[0] = true
                        android.util.Log.i("JamPanel", "drawn pedal ${p.name}${if (turning) " knob" else ""} ${if (on) "on" else "off"}")
                    }
                }
            }
    ) {
        // (a knob in hand: what it reads stands where the name was, right under it)
        val c = lerp(lerp(Color.White.copy(alpha = 0.8f), Ink, g), Color.White, away)
        if (turning) Row(Modifier.align(Alignment.TopCenter).offset(y = 78.dp).fillMaxWidth().padding(horizontal = if (p.knobs.size > 1) 4.dp else 0.dp)) {
            for (k in p.knobs) PanelWords(k.text(Jam.param(k.param)), if (p.knobs.size > 1) 13.sp else 16.sp, c, Modifier.weight(1f), align = TextAlign.Center, shade = false)
        } else PanelWords(p.name, 14.sp, c, Modifier.align(Alignment.TopCenter).offset(y = 77.dp).fillMaxWidth(), align = TextAlign.Center, shade = false)
    }
}

/** A knob from seven o'clock to five: its marks round it, the way it has been turned lit, a white line to where it stands. */
private fun DrawScope.knob(c: Offset, r: Float, v: Float, ink: Color, up: Float, on: Float) {
    val d = density
    fun dir(k: Float): Offset { val a = (135f + 270f * k) * PI.toFloat() / 180f; return Offset(cos(a), sin(a)) }
    for (i in 0..10) {
        val k = i / 10f
        val q = dir(k)
        drawLine(ink.copy(alpha = ink.alpha * if (k <= v + 0.01f) 0.95f else 0.35f), c + q * (r + 3.2f * d), c + q * (r + (if (i % 5 == 0) 7f else 5.6f) * d), 1.5f * d, StrokeCap.Round)
    }
    // (in hand: how far it is turned, a white arc round it)
    if (up > 0.01f) drawArc(Color.White.copy(alpha = up.coerceIn(0f, 1f)), 135f, 270f * v.coerceIn(0.01f, 1f), false, c - Offset(r + 3.4f * d, r + 3.4f * d), Size(2f * (r + 3.4f * d), 2f * (r + 3.4f * d)), style = Stroke(2.6f * d, cap = StrokeCap.Round))
    drawCircle(Color.Black.copy(alpha = 0.3f), r, c + Offset(0f, 2.2f * d))
    drawCircle(Brush.verticalGradient(listOf(Color(0xFF3B4357), Color(0xFF0D111C)), c.y - r, c.y + r), r, c)
    drawCircle(Color.White.copy(alpha = 0.22f), r - 0.6f * d, c, style = Stroke(1.1f * d))
    drawCircle(Brush.verticalGradient(listOf(Color(0xFF141926), Color(0xFF2A3144)), c.y - r, c.y + r), r * 0.68f, c)
    val q = dir(v)
    drawLine(Color.White.copy(alpha = 0.7f + 0.3f * on), c + q * (r * 0.30f), c + q * (r * 0.88f), 2.6f * d, StrokeCap.Round)
}
