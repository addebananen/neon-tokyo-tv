package com.lumera.app.assist

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.zIndex
import com.lumera.app.os.OsAccess
import kotlinx.coroutines.delay
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lumera.app.launcher.OutfitFamily
import kotlin.math.PI
import kotlin.math.sin

/** What stands at rest on the island: a timer, or the next thing in the calendar, sinking as its time nears. */
internal data class Drop(val key: String, val words: String, val name: String?, val share: Float, val late: Boolean, val day: Boolean = false)

/** What the island shows now; the overlay service's clock keeps it ([IslandKeeper]). */
internal object Island {
    var drops by mutableStateOf<List<Drop>>(emptyList())
    var accent by mutableStateOf(Color(0xFF6FD3FF))
    /** Whose voice it is: each has a body of its own. */
    var voice by mutableStateOf(AssistVoice.Mio)
    /** It is out on a journey ([Trips]). */
    var away by mutableStateOf(false)
        private set
    /** Where it stands on the screen, in pixels; null while it does not. */
    var at: Offset? = null
    internal var mate: Mate? = null

    /** It sets off from here: itself as it stands, or null where it was not out. */
    fun leaves(): Buddy? { away = true; return mate?.takeIf { it.out }?.buddy }
    fun back() { away = false }
}

/** The one who answers, as it lives on the island: it finishes coming before it does anything, and what it does before it is itself again. */
internal class Mate(voice: AssistVoice) {
    val buddy = Buddy(voice.kin())
    /** Counted up for each frame drawn. */
    val frame = mutableIntStateOf(0)
    var out = false
        private set
    private var wish = Act.Rest
    private var given: Any? = null
    /** Seconds since it was asked for what it does now. */
    var since = 0f
        private set

    /** [act] for [what]: asked again for the same, it goes on with what it is at. */
    fun wants(act: Act, what: Any?) { if (what !== given || act != wish) { wish = act; given = what; since = 0f; if (out && buddy.act != Act.Enter) buddy.begin(act) } }

    fun step(dt: Float, here: Boolean, level: Float, speaks: Boolean) {
        val b = buddy
        if (here && !out) { out = true; b.begin(Act.Enter); since = 0f }
        if (!here && out && b.act != Act.Leave) b.begin(Act.Leave)
        b.level = level; b.speaks = speaks
        b.step(dt)
        if (here) {
            if (b.act == Act.Leave) b.begin(Act.Enter)
            if (b.act == Act.Enter) { since = 0f; if (b.s > 0.46f) b.begin(wish) }
            else { since += dt; b.act.lasts?.let { if (b.s > it) b.begin(Act.Rest) } }
        } else if (b.act == Act.Leave && b.s > 0.5f) out = false
        frame.intValue++
    }
}

private val Glass = listOf(Color(0xEB1A2640), Color(0xEB0C1424))
private val Warm = Color(0xFFFFB45C)
private val Ink = Color(0xFFF4F7FF)

private fun style(size: Int, weight: FontWeight = FontWeight.Medium) = TextStyle(fontFamily = OutfitFamily, fontSize = size.sp, fontWeight = weight, fontFeatureSettings = "tnum")

/**
 * The island: one drop of glass at the top of the picture. At rest it is small, and the water in
 * it sinks as the time runs out. Spoken to, the one who answers comes down from the edge ([Buddy]);
 * what was heard, and what it says, slides out from behind it. What it does for you it does there,
 * and what it leaves behind (a clock that runs) stays as it goes.
 */
@OptIn(ExperimentalAnimationApi::class)
@Composable
internal fun AssistIslandUi(shown: Boolean) {
    val face = Assist.face
    val drops = Island.drops
    val spoken = face !is Face.None
    val voice = Island.voice
    val mate = remember(voice) { Mate(voice) }
    DisposableEffect(mate) { Island.mate = mate; onDispose { if (Island.mate === mate) { Island.mate = null; Island.at = null } } }
    val still = OsAccess.still
    val reply = (face as? Face.Answer)?.reply
    // (the words wait until it has done what they tell of)
    var told by remember { mutableStateOf<Reply?>(null) }
    LaunchedEffect(reply) { if (reply == null) told = null else { if (!still) delay((reply.act.tells * 1000 / mate.buddy.kin.tempo).toLong()); told = reply } }
    val kind = kindOf(face)
    val first = drops.firstOrNull()
    val about = reply?.key?.let { k -> drops.firstOrNull { it.key == k } }
    val says = when (kind) {
        Kind.Rest -> first != null
        Kind.Listening, Kind.Thinking -> Assist.words.isNotEmpty()
        Kind.Answer -> told === reply
        else -> true
    }
    val others = (if (kind == Kind.Rest) drops.drop(1) else drops.filter { it !== about && (reply?.key == null || it.key != reply.key) }).take(if (spoken) 1 else 2)
    val accent = Island.accent
    val out by animateFloatAsState(if (shown) 1f else 0f, if (shown) spring(0.7f, 300f) else tween(200), label = "out")
    val here = spoken && shown && !Island.away
    val level = Assist.level
    SideEffect {
        when (face) {
            Face.None -> Unit
            Face.Listening -> mate.wants(Act.Listen, Face.Listening)
            Face.Thinking, is Face.Fetching -> mate.wants(Act.Think, Kind.Thinking)
            is Face.Ringing -> mate.wants(Act.Ring, face.what)
            is Face.Answer -> { mate.buddy.turns = face.reply.n.toFloat(); mate.wants(face.reply.act, face.reply) }
        }
    }
    val speaks = Assist.speaking
    LaunchedEffect(here, mate, speaks) {
        // (it costs frames only while it is there)
        var last = withFrameNanos { it }
        do withFrameNanos { now -> val dt = ((now - last) / 1e9f).coerceIn(0f, 0.05f); last = now; mate.step(dt, here, level.floatValue, speaks) } while (here || mate.out)
    }
    Box(Modifier.fillMaxWidth().height(ROOM), contentAlignment = Alignment.TopCenter) {
        Row(Modifier.padding(top = TOP).height(OPEN), verticalAlignment = Alignment.CenterVertically) {
            // the one who answers, over the left end of what it says
            val seat by animateDpAsState(if (!spoken || Island.away) 0.dp else if (says) OPEN - TUCK else OPEN, spring(0.78f, 340f), label = "seat")
            Box(
                Modifier.zIndex(1f).width(seat).height(OPEN)
                    // (its seat is as high as it is wide once it has sat down)
                    .onGloballyPositioned { val p = it.positionInWindow(); val h = it.size.height.toFloat(); Island.at = Offset(p.x + h / 2 * (it.size.width / h / 0.45f).coerceAtMost(1f), p.y + h / 2) }
                    .drawBehind {
                        mate.frame.intValue
                        if (!mate.out || Island.away) return@drawBehind
                        val x = size.height / 2 * (size.width / size.height / 0.45f).coerceAtMost(1f)
                        if (still) mate.buddy.draw(this, Offset(x, size.height / 2), Trips.RADIUS.toPx(), fade = out) else mate.buddy.draw(this, Offset(x, size.height / 2), Trips.RADIUS.toPx(), ceiling = -TOP.toPx())
                    }
            )
            val tint = if (face is Face.Ringing || kind == Kind.Rest && first?.late == true) Warm else accent
            val fill by animateFloatAsState(
                when (face) {
                    is Face.Ringing -> 1.04f
                    is Face.Fetching -> face.share.coerceIn(0.04f, 1f)
                    is Face.Answer -> about?.share ?: 0f
                    Face.None -> first?.share ?: 0f
                    else -> 0f
                }, if (spoken) spring(0.8f, 120f) else tween(900), label = "fill"
            )
            AnimatedVisibility(
                says && shown && !Island.away,
                enter = fadeIn(tween(140)) + expandHorizontally(spring(0.76f, 380f), Alignment.Start, clip = false) { it / 3 } + if (spoken) slideInHorizontally(spring(0.76f, 380f)) { -it / 5 } else slideInVertically(spring(0.7f, 300f)) { -it * 2 },
                exit = fadeOut(tween(150)) + shrinkHorizontally(spring(1f, 420f), Alignment.Start, clip = false) + if (spoken) slideOutHorizontally(tween(180)) { -it / 5 } else slideOutVertically(tween(220)) { -it }
            ) {
                AnimatedContent(
                    targetState = if (kind == Kind.Answer && about != null) Kind.Live else kind, contentAlignment = Alignment.Center, label = "island",
                    transitionSpec = { (fadeIn(tween(190, 70)) + scaleIn(tween(240, 40), 0.94f)) togetherWith fadeOut(tween(90)) using SizeTransform(clip = false) { _, _ -> spring(0.76f, 380f) } },
                    modifier = Modifier.drawBehind { drop(fill, tint, if (face is Face.Ringing) 1f else 0f) }
                ) { k ->
                    when (k) {
                        Kind.Rest -> held(first)?.let { RestUi(it, accent) }
                        Kind.Listening, Kind.Thinking -> held(Assist.words.ifEmpty { null })?.let { ListeningUi(it, thinking = k == Kind.Thinking) }
                        Kind.Fetching -> held(Assist.face as? Face.Fetching)?.let { FetchingUi(it) }
                        Kind.Answer -> held((Assist.face as? Face.Answer)?.reply)?.let { AnswerUi(it) }
                        Kind.Live -> { val r = held((Assist.face as? Face.Answer)?.reply); held(about)?.let { LiveUi(it, r?.detail.orEmpty(), mate) } }
                        Kind.Ringing -> held((Assist.face as? Face.Ringing)?.what)?.let { RingingUi(it) }
                    }
                }
            }
            // (what runs beside: a drop of its own)
            for (i in 0 until 2) key(i) {
                val d = held(others.getOrNull(i))
                AnimatedVisibility(
                    others.getOrNull(i) != null && shown && !Island.away,
                    enter = fadeIn(tween(160)) + expandHorizontally(spring(0.7f, 380f), clip = false) + scaleIn(spring(0.66f, 380f), 0.4f, TransformOrigin(0f, 0.5f)),
                    exit = fadeOut(tween(120)) + shrinkHorizontally(spring(1f, 500f), clip = false) + scaleOut(tween(140), 0.4f, TransformOrigin(0f, 0.5f))
                ) {
                    if (d != null) {
                        val f by animateFloatAsState(d.share, tween(900), label = "fill2")
                        Box(Modifier.padding(start = 7.dp).drawBehind { drop(f, if (d.late) Warm else accent, 0f) }) { RestUi(d, accent, small = true) }
                    }
                }
            }
        }
    }
}

private enum class Kind { Rest, Listening, Thinking, Fetching, Answer, /** A clock it just set, running. */ Live, Ringing }

private fun kindOf(f: Face) = when (f) {
    Face.None -> Kind.Rest
    Face.Listening -> Kind.Listening
    Face.Thinking -> Kind.Thinking
    is Face.Fetching -> Kind.Fetching
    is Face.Answer -> Kind.Answer
    is Face.Ringing -> Kind.Ringing
}

/** The last one that was something, for what fades out. */
@Composable
private fun <T : Any> held(x: T?): T? {
    val h = remember { arrayOfNulls<Any>(1) }
    if (x != null) h[0] = x
    @Suppress("UNCHECKED_CAST") return h[0] as T?
}

/** What is left free at the glass's left end for the one who stands before it. */
private val LEAD: Dp = 38.dp

@Composable
private fun RestUi(d: Drop, accent: Color, small: Boolean = false) {
    Row(Modifier.height(REST).padding(start = if (d.day) 15.dp else 7.dp, end = 15.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        // (the clock it took down for you stays there, and runs)
        if (!d.day) ClockMark(d.share, if (d.late) Warm else accent, 19.dp)
        if (d.name != null) Text(d.name, style = style(13), color = Ink.copy(alpha = 0.82f), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = if (small) 84.dp else 190.dp))
        Text(d.words, style = style(15, FontWeight.SemiBold), color = Ink, maxLines = 1)
    }
}

@Composable
private fun ClockMark(share: Float, tint: Color, size: Dp, seen: () -> Boolean = { true }) {
    val s by animateFloatAsState(share, tween(900), label = "clock")
    Spacer(Modifier.size(size).drawBehind { if (seen()) BuddyProps.face(this, center, this.size.minDimension / 2, s, tint, lerp(tint, Color(0xFF0A2A6A), 0.55f)) })
}

/** The clock just set, as it runs: where the one who set it put it down. */
@Composable
private fun LiveUi(d: Drop, what: String, mate: Mate) {
    Row(Modifier.height(OPEN - 4.dp).padding(start = LEAD, end = 24.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(11.dp)) {
        ClockMark(d.share, mate.buddy.kin.light, Trips.RADIUS * (2 * BuddyProps.CLOCK_R)) { mate.frame.intValue; mate.buddy.act != Act.Timer || mate.buddy.s > BuddyProps.KEPT }
        Text(d.words, style = style(22, FontWeight.SemiBold), color = Ink, maxLines = 1)
        Text(d.name ?: what, style = style(14, FontWeight.Normal), color = Ink.copy(alpha = 0.78f), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 260.dp))
    }
}

@Composable
private fun ListeningUi(words: String, thinking: Boolean) {
    // (what was said last is what one looks for: a long sentence keeps its end)
    val text = words.let { if (it.length <= 52) it else "…" + it.takeLast(50).substringAfter(' ') }
    Box(Modifier.height(OPEN - 8.dp).widthIn(max = 560.dp).padding(start = LEAD, end = 24.dp), contentAlignment = Alignment.CenterStart) {
        Text(text, style = style(19), color = Ink.copy(alpha = if (thinking) 0.72f else 1f), maxLines = 1, softWrap = false)
    }
}

@Composable
private fun FetchingUi(f: Face.Fetching) {
    val sv = Assist.sv
    Column(Modifier.heightIn(min = OPEN).padding(start = LEAD, end = 26.dp, top = 8.dp, bottom = 8.dp), verticalArrangement = Arrangement.Center) {
        Text(if (f.trouble) (if (sv) "Hämtningen avbröts" else "The download stopped") else (if (sv) "Hämtar rösten, " else "Fetching the voice, ") + "${(f.share * 100).toInt()} %", style = style(17), color = Ink)
        Text(if (f.trouble) (if (sv) "Kolla nätet och tryck igen" else "Check the network and press again") else if (sv) "En gång bara. Gör annat så länge." else "Only this once. Carry on meanwhile.", style = style(13, FontWeight.Normal), color = Ink.copy(alpha = 0.72f))
    }
}

@Composable
private fun AnswerUi(r: Reply) {
    Column(Modifier.heightIn(min = OPEN - 6.dp).widthIn(max = 560.dp).padding(start = LEAD, end = 24.dp, top = 7.dp, bottom = 7.dp), verticalArrangement = Arrangement.Center) {
        Text(r.title, style = style(18, FontWeight.SemiBold), color = Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (r.detail.isNotEmpty()) Text(r.detail, style = style(13, FontWeight.Normal), color = Ink.copy(alpha = 0.78f), maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun RingingUi(t: AssistTimers.One) {
    Row(Modifier.height(OPEN).padding(start = LEAD + 4.dp, end = 26.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(Assist.told(t), style = style(21, FontWeight.SemiBold), color = Color(0xFF1B1206), maxLines = 1)
        Text(if (t.swedish) "OK stoppar" else "OK stops", style = style(13), color = Color(0xFF1B1206).copy(alpha = 0.80f), maxLines = 1)
    }
}

/** The glass and the water in it up to [fill]. */
private fun DrawScope.drop(fill: Float, tint: Color, lit: Float) {
    val w = size.width; val h = size.height
    val r = minOf(h / 2f, 29.dp.toPx())
    val glass = Path().apply { addRoundRect(RoundRect(Rect(0f, 0f, w, h), CornerRadius(r, r))) }
    // its shade on the picture, soft and wide, so it reads over snow as over night
    for (i in 3 downTo 1) { val g = i * 3.dp.toPx(); drawRoundRect(Color.Black.copy(alpha = 0.075f), Offset(-g, -g + 3.dp.toPx()), androidx.compose.ui.geometry.Size(w + 2 * g, h + 2 * g), CornerRadius(r + g, r + g)) }
    drawPath(glass, Brush.verticalGradient(Glass))
    if (fill > 0.002f) clipPath(glass) {
        val top = h * (1f - fill); val amp = 0.9.dp.toPx(); val long = (w / 62.dp.toPx()).coerceIn(2.2f, 9f)
        val water = Path().apply {
            moveTo(0f, h)
            val n = 40
            // (calm at the walls, so the water belongs to the glass)
            for (i in 0..n) { val u = i / n.toFloat(); lineTo(w * u, top - amp * sin(PI.toFloat() * (0.12f + 0.76f * u)) * (sin(u * long) * 0.62f + sin(u * long * 2.3f) * 0.38f)) }
            lineTo(w, h); close()
        }
        drawPath(water, Brush.verticalGradient(listOf(lerp(tint, Color.White, 0.12f).copy(alpha = 0.66f), tint.copy(alpha = 0.38f)), startY = top, endY = h))
        if (fill < 0.985f) drawPath(water, Color.White.copy(alpha = 0.5f), style = Stroke(1.dp.toPx()))
    }
    // the light along its upper edge
    drawPath(glass, Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.38f), Color.White.copy(alpha = 0.06f))), style = Stroke(1.dp.toPx()))
    if (lit > 0f) drawPath(glass, tint.copy(alpha = 0.22f * lit), style = Stroke(2.dp.toPx()))
}

private val ROOM: Dp = 190.dp
private val TOP: Dp = 20.dp
private val REST: Dp = 32.dp
private val OPEN: Dp = 54.dp
/** How far the glass goes in behind the one who stands before it. */
private val TUCK: Dp = 26.dp
