package com.lumera.app.jam

import android.os.SystemClock
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawStyle
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lumera.app.os.OsAccess
import kotlin.math.roundToInt

/** How much of what comes is seen of the song, in seconds. */
private const val SEEN_S = 8.0
private val ROW = 58.dp

/** One chord of the line as it is drawn: read a few times a second, drawn in every picture between. */
private class Mark(val at: Double, val turn: Int, val s: Int, val text: String)

/**
 * The song's roots as a line of tablature under YouTube Music's own progress line: the instrument's
 * two low strings, and on them the fret of each root to come, on its way to the place where it is
 * played. So the music page is a page to play from while the sleeve, the queue and the words stand
 * as they stood; the chord card that lay over the sleeve steps aside for it. A guitar reads the
 * chord's name there. Before the song's round is known, only the chord now.
 *
 * It has a row of its own, large enough to be read from across the room with a bass in both hands,
 * and is fed by the same [RootsPlay] as the strings under the resting record: a root played here is
 * played, a round here is a round.
 */
@Composable
internal fun RootsScore(modifier: Modifier = Modifier, /** The page is awake; at rest the row keeps its room, so the sleeve doesn't move, and does nothing. */ awake: Boolean = true) {
    val wanted = JamRoots.wanted
    val on = wanted && awake
    val there = animateFloatAsState(if (wanted) 1f else 0f, tween(if (wanted) 420 else 260), label = "score")
    DisposableEffect(on) {
        if (on) { Jam.watching++; JamRoots.scored++ }
        onDispose { if (on) { Jam.watching = (Jam.watching - 1).coerceAtLeast(0); JamRoots.scored-- } }
    }
    val drawn by remember { derivedStateOf { there.value > 0f } }
    if (!wanted && !drawn) return
    val guitar = Jam.guitar
    val accent = accentOf(guitar)
    val still = OsAccess.still
    val open = MyAxe.open(guitar)
    val at0 = if (open.size == 5) 1 else 0
    val low = remember(guitar, open.contentHashCode()) { intArrayOf(open[at0], open[at0 + 1]) }
    val names = MyAxe.names(guitar).let { listOf(it[at0], it[at0 + 1]) }
    val song = JamSong.song
    val play = remember(low, song) { JamRoots.playFor(low, song, guitar) }
    var frame by remember { mutableLongStateOf(0L) }
    var line by remember { mutableStateOf<List<Mark>>(emptyList()) }
    var whose by remember { mutableStateOf(JamRoots.Whose.Unsaid) }
    // (the turns whose root was played, filled as they go by)
    val met = remember(play) { HashSet<Int>() }
    LaunchedEffect(on, play) {
        if (!on) return@LaunchedEffect
        var read = 0L
        var was = -1.0
        while (true) {
            val up = SystemClock.uptimeMillis()
            val h = JamSong.here(up)
            val w = JamRoots.look(play, h, up)
            if (w != whose) whose = w
            if (play.met && h != null && met.add(h.turn) && met.size > 64) { met.clear(); met.add(h.turn) }
            if (up - read > 200) {
                read = up
                val key = JamSong.key
                line = JamSong.ahead(up).map { a -> val (s, f) = SongRound.place(a.step.root, low); Mark(a.at, a.turn, s, if (guitar) JamSong.nameOf(a.step.root, a.step.q, key) else "$f") }
            }
            val t = JamSong.songAt(up)
            val goes = t != was
            was = t
            frame = up
            // (it slides only once it knows what comes, and while the song goes on, some three pixels at
            // a time: every other picture; with the still setting on it goes in steps)
            if (line.size > 1 && goes && !still) { withFrameMillis { }; withFrameMillis { } } else kotlinx.coroutines.delay(if (play.moves) 50 else 120)
        }
    }
    val words = rememberTextMeasurer()
    val laid = remember(accent) { Array(4) { HashMap<String, androidx.compose.ui.text.TextLayoutResult>() } }
    val saying = remember { arrayOf(JamRoots.Whose.Record) }.also { if (whose != JamRoots.Whose.Unsaid) it[0] = whose }[0]
    val say by animateFloatAsState(if (whose != JamRoots.Whose.Unsaid) 1f else 0f, tween(if (whose != JamRoots.Whose.Unsaid) 160 else 400), label = "scoreWhose")
    Box(
        // (the row opens for it, and the sleeve over it gives the room)
        modifier.clipToBounds().layout { m, c -> val p = m.measure(c.copy(minHeight = ROW.roundToPx(), maxHeight = ROW.roundToPx())); layout(p.width, (p.height * there.value).roundToInt()) { p.place(0, 0) } }
            .graphicsLayer { alpha = there.value }
    ) {
        Spacer(Modifier.fillMaxWidth().height(ROW).drawWithCache {
            val yA = size.height / 2f - 13.dp.toPx(); val yE = size.height / 2f + 13.dp.toPx()
            val from = 26.dp.toPx(); val to = size.width
            val hit = from + 26.dp.toPx()
            val r = 12.5.dp.toPx()
            fun strings(c: Color, a: Float, end: Float) = Brush.horizontalGradient(0f to c.copy(alpha = a), 0.7f to c.copy(alpha = a * 0.7f), 1f to c.copy(alpha = 0f), startX = from, endX = end)
            // (the whole way, and shorter while something is said at its end)
            val short = to - 104.dp.toPx()
            val pale = strings(Color.White, 0.42f, to); val own = strings(accent, 1f, to)
            val paleShort = strings(Color.White, 0.42f, short); val ownShort = strings(accent, 1f, short)
            val asked = Stroke(2.2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.5.dp.toPx(), 3.5.dp.toPx())))
            val ring = Stroke(1.6.dp.toPx())
            val toYou = Brush.horizontalGradient(listOf(lerp(accent, Color.White, 0.5f), Color.Transparent), 0f, 110.dp.toPx())
            val away = Brush.horizontalGradient(listOf(Color.Transparent, Color.White), 0f, 110.dp.toPx())
            onDrawBehind {
                val up = frame.takeIf { it > 0 } ?: SystemClock.uptimeMillis()
                val t = JamSong.songAt(up)
                // (style: 0 a string's letter, 1 to come, 2 now, 3 played)
                fun word(text: String, style: Int, at: Offset, a: Float = 1f) {
                    val l = laid[style].getOrPut(text) { words.measure(text, TextStyle(color = if (style == 3) Dark else Color.White, fontSize = (if (style == 0) 13f else if (text.length > 2) 14f else 18f).sp, fontFamily = Body, fontWeight = FontWeight.Medium)) }
                    drawText(l, topLeft = Offset(at.x - l.size.width / 2f, at.y - l.size.height / 2f), alpha = a)
                }
                val end = to - 104.dp.toPx() * say
                for (s in 0..1) {
                    val y = if (s == 0) yE else yA
                    val w = (if (s == 0) 2.4f else 1.6f).dp.toPx()
                    // (in the instrument's colour while the song's bass is the player's, as under the resting record)
                    for (k in 0..1) {
                        val part = if (k == 0) 1f - say else say
                        if (part <= 0f) continue
                        val stop = if (k == 0) to else short
                        if (play.lead < 1f) drawLine(if (k == 0) pale else paleShort, Offset(from, y), Offset(stop, y), w, StrokeCap.Round, alpha = (1f - play.lead) * part)
                        if (play.lead > 0f) drawLine(if (k == 0) own else ownShort, Offset(from, y), Offset(stop, y), w, StrokeCap.Round, alpha = play.lead * part)
                    }
                    word(names[s], 0, Offset(from - 16.dp.toPx(), y), 0.75f)
                    // (and the same light carries it over)
                    if (play.over > 0f && !still) {
                        val e = play.over * play.over * (3f - 2f * play.over)
                        val x = if (play.overToYou) end + (hit - end) * e else hit + (end - hit) * e - 110.dp.toPx()
                        clipRect(from, 0f, end, size.height) { translate(x, 0f) { drawLine(if (play.overToYou) toYou else away, Offset(0f, y), Offset(110.dp.toPx(), y), 3.5.dp.toPx(), StrokeCap.Round) } }
                    }
                }
                fun x(at: Double) = hit + ((at - t) / SEEN_S).toFloat() * (to - hit)
                val list = line
                val iNow = list.indexOfLast { it.at <= t }.coerceAtLeast(0)
                for (i in list.indices.reversed()) {
                    val a = list[i]
                    if (i < iNow - 1) continue
                    val y = if (a.s == 0) yE else yA
                    // (the one now waits where it is played; the one before it has gone as the next comes in)
                    if (i < iNow) {
                        val gone = ((t - list[iNow].at) / 0.3).toFloat()
                        if (gone < 1f && a.turn in met) drawCircle(accent.copy(alpha = 0.5f * (1f - gone)), r + 8.dp.toPx() * gone, Offset(hit, y), style = ring)
                        continue
                    }
                    val at = if (i == iNow) hit else maxOf(x(a.at), hit)
                    if (at > end - 6.dp.toPx()) continue
                    // (round for a number or a letter, longer for a chord's whole name)
                    val wide = r + (a.text.length - (if (guitar) 1 else 2)).coerceIn(0, 5) * 4.dp.toPx()
                    fun plate(color: Color, alpha: Float = 1f, grow: Float = 0f, style: DrawStyle = Fill) =
                        drawRoundRect(color, Offset(at - wide - grow, y - r - grow), Size((wide + grow) * 2f, (r + grow) * 2f), CornerRadius(r + grow), style, alpha)
                    val fade = ((end - at) / (to * 0.2f)).coerceIn(0f, 1f)
                    plate(Plate, if (i == iNow) 1f else fade)
                    if (i == iNow) {
                        val played = a.turn in met
                        if (played) { plate(accent, 0.25f, r * 0.4f); plate(accent) }
                        // (in the record's own round it only says where the record is: nothing is asked for)
                        else if (play.theirs) { plate(Color.White, 0.10f); plate(Color.White, 0.55f, style = ring) }
                        else { plate(accent, 0.2f); plate(accent, style = asked) }
                        word(a.text, if (played) 3 else 2, Offset(at, y))
                    } else word(a.text, 1, Offset(at, y), 0.92f * fade)
                }
            }
        })
        if (say > 0f) BasicText(
            saying.said, maxLines = 1, modifier = Modifier.align(Alignment.CenterEnd).graphicsLayer { alpha = say },
            style = TextStyle(color = if (saying == JamRoots.Whose.You || saying == JamRoots.Whose.YouNext) accent else Color.White, fontSize = 14.sp, fontFamily = Body, fontWeight = FontWeight.Medium)
        )
    }
}

private val Plate = Color(0xFF11131A)
private val Dark = Color(0xFF0B0D12)
