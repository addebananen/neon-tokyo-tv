package com.lumera.app.assist

import android.util.Log
import androidx.compose.ui.platform.LocalContext
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.zIndex
import com.lumera.app.os.OsAccess
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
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
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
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
internal data class Drop(val key: String, val words: String, val name: String?, val share: Float, val late: Boolean, val day: Boolean = false, /** The day it is on, for its leaf. */ val date: Int = 0)

/** What the island shows now; the overlay service's clock keeps it ([IslandKeeper]). */
internal object Island {
    var drops by mutableStateOf<List<Drop>>(emptyList())
    var accent by mutableStateOf(Color(0xFF6FD3FF))
    /** Whose voice it is: each has a body of its own. */
    var voice by mutableStateOf(AssistVoice.Bluey)
    /** Pages open over Home whose name stands where it rests: it keeps to the right of them. */
    private val over = mutableIntStateOf(0)
    val aside get() = over.intValue > 0
    fun besides(on: Boolean) { over.intValue = (over.intValue + if (on) 1 else -1).coerceAtLeast(0) }
    /** A page that tells of the fetching itself is open: the island says nothing of it there. */
    private val tells = mutableIntStateOf(0)
    val toldHere get() = tells.intValue > 0
    fun told(on: Boolean) { tells.intValue = (tells.intValue + if (on) 1 else -1).coerceAtLeast(0) }
    /** It is out on a journey ([Trips]). */
    var away by mutableStateOf(false)
        private set
    /** Where it stands on the screen, in pixels; null while it does not. */
    var at: Offset? = null
    internal var mate: Mate? = null
    private var lovedAt = 0L
    /** A film was loved: a small star stays in it for the evening. */
    fun loved() { lovedAt = android.os.SystemClock.elapsedRealtime() }
    val keeps get() = lovedAt != 0L && android.os.SystemClock.elapsedRealtime() - lovedAt < 5 * 3_600_000L

    /** It sets off from here: itself as it stands, or null where it was not out. */
    fun leaves(): Buddy? { away = true; return mate?.takeIf { it.out }?.buddy }
    fun back() { away = false }
}

/** The one who answers, as it lives on the island: it finishes coming before it does anything, and what it does before it is itself again. */
internal class Mate(private val voice: AssistVoice) {
    /** Plays what it does; null where nobody is to hear it. */
    var sings: ((AssistVoice, Act, Boolean) -> Unit)? = null
    private fun begin(a: Act) { buddy.begin(a); sings?.invoke(voice, a, buddy.speaks) }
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
    fun wants(act: Act, what: Any?) { if (what !== given || act != wish) { wish = act; given = what; since = 0f; if (out && buddy.act != Act.Enter) begin(act) } }

    /** It has done what its words are about. */
    fun did(act: Act) = out && buddy.act != Act.Enter && given != null && since * buddy.kin.tempo >= act.tells

    fun step(dt: Float, here: Boolean, level: Float, speaks: Boolean, mouth: MouthShape? = null) {
        val b = buddy
        b.lips = mouth
        if (here && !out) { out = true; begin(Act.Enter); since = 0f }
        if (!here && out && b.act != Act.Leave) begin(Act.Leave)
        b.level = level; b.speaks = speaks
        b.step(dt)
        if (here) {
            if (b.act == Act.Leave) b.begin(Act.Enter)
            if (b.act == Act.Enter) { since = 0f; if (b.s > 0.46f) begin(wish) }
            else { since += dt; b.act.lasts?.let { if (b.s > it) b.begin(Act.Rest) } }
        } else if (b.act == Act.Leave && b.s > 0.82f) out = false
        frame.intValue++
    }
}

private val Glass = listOf(Color(0xF0182440), Color(0xF00A1222))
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
    val box = LocalContext.current.applicationContext
    val mate = remember(voice) { Mate(voice).also { m -> m.sings = { v, a, s -> BuddySounds.play(box, v, a, s) }; BuddySounds.warm(v = voice) } }
    DisposableEffect(mate) { Island.mate = mate; onDispose { if (Island.mate === mate) { Island.mate = null; Island.at = null } } }
    val still = OsAccess.still
    val reply = (face as? Face.Answer)?.reply
    // (the words wait until it has done what they tell of)
    var told by remember { mutableStateOf<Reply?>(null) }
    // (told by its own clock: a slow frame holds the words back with the body, but an answer is never kept from anyone for more than a breath)
    LaunchedEffect(reply) { if (reply == null) told = null else { if (!still) withTimeoutOrNull((reply.act.tells * 1000).toLong() + LATE) { snapshotFlow { mate.frame.intValue; mate.did(reply.act) }.first { it } }; told = reply; Log.i("NeonAssist", "the words stand: ${reply.title.length} letters") } }
    val come by remember(mate) { derivedStateOf { mate.frame.intValue; mate.out && mate.buddy.act != Act.Enter } }
    val gone by remember(mate) { derivedStateOf { mate.frame.intValue; !mate.out } }
    val kind = kindOf(face)
    val first = drops.firstOrNull()
    val about = reply?.key?.let { k -> drops.firstOrNull { it.key == k } }
    val says = when (kind) {
        Kind.Rest -> first != null
        Kind.Listening, Kind.Thinking -> Assist.words.isNotEmpty() && (come || still)
        Kind.Answer -> told === reply
        else -> true
    }
    val others = if (kind == Kind.Rest) drops.drop(1) else drops.filter { told !== reply || reply?.key == null || it.key != reply.key }.sortedBy { it.key != reply?.near }
    // (spoken to, there is one thing to look at: the nearest of what runs stands on beside it until an answer
    // comes, which is the only thing there unless it is about a clock itself)
    val beside = when { !spoken -> others.take(2); face is Face.Ringing || kind == Kind.Fetching -> emptyList(); kind == Kind.Answer && told === reply && reply?.key == null -> emptyList(); else -> others.take(1) }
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
    LaunchedEffect(speaks) { BuddySounds.under(speaks) }
    LaunchedEffect(face is Face.Listening) { if (face is Face.Listening) BuddySounds.hush() }
    LaunchedEffect(here, mate, speaks) {
        // (it costs frames only while it is there)
        var last = withFrameNanos { it }; val lips = MouthShape()
        do withFrameNanos { now -> val dt = ((now - last) / 1e9f).coerceIn(0f, 0.05f); last = now; mate.step(dt, here, level.floatValue, speaks, if (Assist.mouth(now, lips)) lips else null) } while (here || mate.out)
    }
    // (beside a page's name, never over it on its way there either: gone here, come there)
    var aside by remember { mutableStateOf(Island.aside) }
    val veil = remember { androidx.compose.animation.core.Animatable(1f) }
    LaunchedEffect(Island.aside) { if (Island.aside != aside) { if (!spoken && !still) veil.animateTo(0f, tween(120)); aside = Island.aside; veil.animateTo(1f, tween(if (still) 0 else 160)) } }
    // (spoken to, the one who answers always stands in the same place, and the words grow away from it; what
    // runs moves in to the middle again once it is gone)
    val met by animateFloatAsState(if (spoken || !gone) 1f else 0f, if (still) tween(0) else spring(0.9f, 480f), label = "met")
    // what it holds up beside itself has room there: the words stand that much further in meanwhile
    val things by remember(mate) { derivedStateOf { mate.frame.intValue; if (mate.out) BuddyProps.room(mate.buddy.act, mate.buddy.s) else 0f } }
    val lead by animateDpAsState(LEAD + Trips.RADIUS * things, spring(0.82f, 340f), label = "lead")
    // (an empty glass behind it as soon as it listens: one sees that one is heard before there is a word to read)
    val bare = (kind == Kind.Listening || kind == Kind.Thinking) && Assist.words.isEmpty() && (come || still)
    val lens by animateFloatAsState(if (bare) 1f else 0f, tween(if (bare) 140 else 90), label = "lens")
    BoxWithConstraints(Modifier.fillMaxWidth().height(ROOM)) {
        val screen = maxWidth
        val most = if (spoken || !gone) screen * (FAR - NEAR) + OPEN / 2 else screen * (if (aside) 0.5f else 2 * FAR - 1f)
        Row(Modifier.padding(top = TOP).graphicsLayer { alpha = veil.value; compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.ModulateAlpha }.layout { m, c ->
            val p = m.measure(c.copy(minWidth = 0, maxWidth = most.roundToPx()))
            layout(c.maxWidth, p.height) {
                val rest = if (aside) c.maxWidth - p.width - 48.dp.roundToPx() else (c.maxWidth - p.width) / 2
                p.place((rest + (c.maxWidth * NEAR - OPEN.toPx() / 2 - rest) * met).toInt(), 0)
            }
        }.height(OPEN), verticalAlignment = Alignment.CenterVertically) {
            // the one who answers, over the left end of what it says; as it leaves, what stays moves in only once it is gone
            val seat by animateDpAsState(if (Island.away || !spoken && (gone || still)) 0.dp else if (spoken && says) OPEN - TUCK else OPEN + (if (spoken) 0.dp else 6.dp), spring(0.78f, 340f), label = "seat")
            Box(
                Modifier.zIndex(1f).width(seat).height(OPEN)
                    // (its seat is as high as it is wide once it has sat down)
                    .onGloballyPositioned { val p = it.positionInWindow(); val h = it.size.height.toFloat(); Island.at = Offset(p.x + h / 2 * (it.size.width / h / 0.45f).coerceAtMost(1f), p.y + h / 2) }
                    .drawBehind {
                        mate.frame.intValue
                        if (!mate.out || Island.away) return@drawBehind
                        if (lens > 0.01f) { val low = level.floatValue.coerceIn(0f, 1f) * 4.dp.toPx(); val r = OPEN.toPx() / 2; val left = size.width / 2 - r
                            inset(left, 0f, size.width - left - 2 * r, -low) { drop(0f, accent, 0f, seen = lens) } }
                        mate.buddy.words = if (says) OPEN.toPx() / 2 else 0f; mate.buddy.keeps = Island.keeps
                        val x = size.height / 2 * (size.width / size.height / 0.45f).coerceAtMost(1f)
                        if (still) mate.buddy.draw(this, Offset(x, size.height / 2), Trips.RADIUS.toPx(), fade = out) else mate.buddy.draw(this, Offset(x, size.height / 2), Trips.RADIUS.toPx(), ceiling = -TOP.toPx())
                    }
            )
            // (a meeting is no alarm: it nears without the water turning)
            val tint = if (face is Face.Ringing || kind == Kind.Rest && first?.late == true && !first.day) Warm else accent
            // (at rest the water steps with its clock, a hair a second: gliding there drew the glass anew sixty
            // times a second for as long as a timer ran, over a film too; it glides only from what was said)
            var glides by remember { mutableStateOf(false) }
            LaunchedEffect(spoken) { if (spoken) glides = true else { kotlinx.coroutines.delay(900L); glides = false } }
            val fill by animateFloatAsState(
                when (face) {
                    is Face.Ringing -> 1.04f
                    is Face.Fetching -> face.share.coerceIn(0.04f, 1f)
                    is Face.Answer -> about?.share ?: 0f
                    Face.None -> first?.share ?: 0f
                    else -> 0f
                }, if (spoken || glides) spring(0.8f, 120f) else snap(), label = "fill"
            )
            val rim by animateFloatAsState(if (kind == Kind.Rest && first?.late == true) 1f else 0f, tween(500), label = "rim")
            AnimatedVisibility(
                says && shown && !Island.away, Modifier.hangs(OPEN),
                enter = fadeIn(tween(140)) + expandHorizontally(spring(0.76f, 380f), Alignment.Start, clip = false) { it / 3 } + if (spoken) slideInHorizontally(spring(0.76f, 380f)) { -it / 5 } else slideInVertically(spring(0.7f, 300f)) { -it * 2 },
                exit = fadeOut(tween(150)) + shrinkHorizontally(spring(1f, 420f), Alignment.Start, clip = false) + if (spoken) slideOutHorizontally(tween(180)) { -it / 5 } else slideOutVertically(tween(220)) { -it }
            ) {
                AnimatedContent(
                    targetState = if (kind == Kind.Answer && about != null) Kind.Live else kind, contentAlignment = Alignment.Center, label = "island",
                    transitionSpec = { (fadeIn(tween(190, 70)) + scaleIn(tween(240, 40), 0.94f)) togetherWith fadeOut(tween(90)) using SizeTransform(clip = false) { _, _ -> spring(0.76f, 380f) } },
                    modifier = Modifier.drawBehind { drop(fill, tint, if (face is Face.Ringing) 1f else 0f, rim, quiet = kind == Kind.Rest && first?.day == true) }
                ) { k ->
                    when (k) {
                        Kind.Rest -> held(first)?.let { RestUi(it, accent) }
                        Kind.Listening, Kind.Thinking -> held(Assist.words.ifEmpty { null })?.let { ListeningUi(it, thinking = k == Kind.Thinking, lead) }
                        Kind.Fetching -> held(Assist.face as? Face.Fetching)?.let { FetchingUi(it, lead) }
                        Kind.Answer -> held((Assist.face as? Face.Answer)?.reply)?.let { AnswerUi(it, lead) }
                        Kind.Live -> { val r = held((Assist.face as? Face.Answer)?.reply); held(about)?.let { LiveUi(it, r?.detail.orEmpty(), mate) } }
                        Kind.Ringing -> held((Assist.face as? Face.Ringing)?.what)?.let { RingingUi(it) }
                    }
                }
            }
            // (what runs beside: a drop of its own)
            for (i in 0 until 2) key(i) {
                val d = held(beside.getOrNull(i))
                AnimatedVisibility(
                    beside.getOrNull(i) != null && shown && !Island.away,
                    enter = fadeIn(tween(160)) + expandHorizontally(spring(0.7f, 380f), clip = false) + scaleIn(spring(0.66f, 380f), 0.4f, TransformOrigin(0f, 0.5f)),
                    exit = fadeOut(tween(120)) + shrinkHorizontally(spring(1f, 500f), clip = false) + scaleOut(tween(140), 0.4f, TransformOrigin(0f, 0.5f))
                ) {
                    if (d != null) {
                        val f by animateFloatAsState(d.share, snap(), label = "fill2")
                        val edge by animateFloatAsState(if (d.late) 1f else 0f, tween(500), label = "rim2")
                        Box(Modifier.padding(start = 7.dp).drawBehind { drop(f, if (d.late && !d.day) Warm else accent, 0f, edge, quiet = d.day) }) { RestUi(d, accent, small = !spoken || reply?.near != d.key) }
                    }
                }
            }
        }
    }
}

/** For a page over Home with its name along the top. */
@Composable
internal fun IslandAside() { DisposableEffect(Unit) { Island.besides(true); onDispose { Island.besides(false) } } }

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
    // (its last minute is the one to see: larger, and warm along its edge)
    val near by animateFloatAsState(if (d.late && !d.day) 1f else 0f, spring(0.72f, 260f), label = "near")
    Row(Modifier.height(REST + 6.dp * near).padding(start = 7.dp, end = 15.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        // (the clock it took down for you stays there, and runs)
        if (!d.day) ClockMark(d.share, if (d.late) Warm else accent, 19.dp + 4.dp * near) else Leaf(d.date, if (d.late) Warm else accent)
        if (d.name != null && !small) Text(d.name, style = style(14), color = Ink.copy(alpha = 0.96f), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false).widthIn(max = 190.dp))
        Text(d.words, style = style(15, FontWeight.SemiBold).copy(fontSize = (15f + 4f * near).sp), color = Ink, maxLines = 1)
    }
}

/** The calendar's mark: a leaf with the day on it. */
@Composable
private fun Leaf(date: Int, tint: Color) {
    Box(Modifier.padding(start = 3.dp).size(17.dp, 19.dp).drawBehind {
        val r = CornerRadius(4.dp.toPx()); drawRoundRect(Ink, cornerRadius = r)
        drawPath(Path().apply { addRoundRect(RoundRect(0f, 0f, size.width, size.height * 0.27f, r, r, CornerRadius.Zero, CornerRadius.Zero)) }, if (tint == Warm) Color(0xFFE8873A) else lerp(tint, Color(0xFF0A3FA8), 0.45f))
    }, contentAlignment = Alignment.BottomCenter) { Text("$date", style = style(10, FontWeight.Bold).copy(lineHeight = 13.sp), color = Color(0xFF12203C), maxLines = 1, softWrap = false) }
}

@Composable
private fun ClockMark(share: Float, tint: Color, size: Dp, seen: () -> Boolean = { true }) {
    val s by animateFloatAsState(share, snap(), label = "clock")
    Spacer(Modifier.size(size).drawBehind { if (seen()) BuddyProps.face(this, center, this.size.minDimension / 2, s, tint, lerp(tint, Color(0xFF0A2A6A), 0.55f)) })
}

/** The clock just set, as it runs: where the one who set it put it down. */
@Composable
private fun LiveUi(d: Drop, what: String, mate: Mate) {
    Row(Modifier.height(OPEN - 4.dp).padding(start = LEAD, end = 24.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(11.dp)) {
        ClockMark(d.share, mate.buddy.kin.light, Trips.RADIUS * (2 * BuddyProps.CLOCK_R)) { mate.frame.intValue; mate.buddy.act != Act.Timer || mate.buddy.s > BuddyProps.KEPT }
        Text(d.words, style = style(22, FontWeight.SemiBold), color = Ink, maxLines = 1)
        Text(d.name ?: what, style = style(14, FontWeight.Normal), color = Ink.copy(alpha = 0.78f), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false).widthIn(max = 260.dp))
    }
}

@Composable
private fun ListeningUi(words: String, thinking: Boolean, lead: Dp) {
    // (what was said last is what one looks for: a long sentence keeps its end)
    val text = words.let { if (it.length <= 36) it else "…" + it.takeLast(34).substringAfter(' ') }
    Box(Modifier.height(OPEN - 8.dp).widthIn(max = 480.dp).padding(start = lead, end = 24.dp), contentAlignment = Alignment.CenterStart) {
        Text(text, style = style(19), color = Ink.copy(alpha = if (thinking) 0.72f else 1f), maxLines = 1, softWrap = false)
    }
}

@Composable
private fun FetchingUi(f: Face.Fetching, lead: Dp) {
    val sv = Assist.sv
    Column(Modifier.heightIn(min = OPEN).padding(start = lead, end = 26.dp, top = 7.dp, bottom = 8.dp), verticalArrangement = Arrangement.Center) {
        Text(if (f.trouble) (if (sv) "Hämtningen avbröts" else "The download stopped") else (if (sv) "Hämtar rösten, " else "Fetching the voice, ") + "${(f.share * 100).toInt()} %", style = style(17), color = Ink)
        Text(if (f.trouble && f.full) (if (sv) "Det behövs ungefär 1 GB ledigt på boxen" else "It needs about 1 GB free on the box") else if (f.trouble) (if (sv) "Kolla nätet och tryck igen" else "Check the network and press again") else if (sv) "En gång bara. Gör annat så länge." else "Only this once. Carry on meanwhile.", style = style(15, FontWeight.Normal), color = Ink.copy(alpha = 0.92f))
    }
}

@Composable
private fun AnswerUi(r: Reply, lead: Dp) {
    // (as high as its words need, and never a letter's foot cut off)
    Column(Modifier.heightIn(min = if (r.detail.isEmpty()) OPEN - 6.dp else 58.dp).padding(start = lead, end = 24.dp, top = 8.dp, bottom = 9.dp), verticalArrangement = Arrangement.Center) {
        Text(r.title, style = style(if (r.title.length > 36) 17 else 18, FontWeight.SemiBold).copy(lineHeight = 22.sp), color = Ink, maxLines = if (r.detail.isEmpty()) 2 else 1, overflow = TextOverflow.Ellipsis)
        if (r.detail.isNotEmpty()) Text(r.detail, style = style(15, FontWeight.Normal).copy(lineHeight = 19.sp), color = Ink.copy(alpha = 0.85f), maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun RingingUi(t: AssistTimers.One) {
    Row(Modifier.height(OPEN).padding(start = LEAD + 4.dp, end = 26.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(Assist.told(t), style = style(21, FontWeight.SemiBold), color = Color(0xFF1B1206), maxLines = 1)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            Text("OK", style = style(14, FontWeight.SemiBold), color = Color(0xFF1B1206), maxLines = 1, modifier = Modifier.drawBehind { drawRoundRect(Color(0xFF1B1206).copy(alpha = 0.14f), cornerRadius = CornerRadius(7.dp.toPx())) }.padding(horizontal = 8.dp, vertical = 2.dp))
            Text(if (t.swedish) "stoppar" else "stops", style = style(16), color = Color(0xFF1B1206), maxLines = 1)
        }
    }
}

/** The glass and the water in it up to [fill]: deep and quiet, so what is written on it is always read first. */
internal fun DrawScope.drop(fill: Float, tint: Color, lit: Float, rim: Float = 0f, /** A meeting nears: a thin line, no glow. */ quiet: Boolean = false, /** How much of it is there. */ seen: Float = 1f) {
    val w = size.width; val h = size.height; val dp = 1.dp.toPx()
    val r = (h / 2f).coerceAtMost(29 * dp)
    val glass = Path().apply { addRoundRect(RoundRect(Rect(0f, 0f, w, h), CornerRadius(r, r))) }
    // its shade on the picture, soft and wide, so it reads over snow as over night
    for (i in 9 downTo 1) { val g = i * 1.3f * dp; drawRoundRect(Color.Black.copy(alpha = 0.030f * seen), Offset(-g, -g + 3 * dp), androidx.compose.ui.geometry.Size(w + 2 * g, h + 2 * g), CornerRadius(r + g, r + g)) }
    drawPath(glass, Brush.verticalGradient(Glass), alpha = seen)
    val deep = lerp(tint, Color(0xFF0A3FA8), 0.60f)
    clipPath(glass) {
        if (lit > 0f) drawRect(Brush.verticalGradient(listOf(Color(0xFFFFD08A), Color(0xFFF59A3A))), alpha = lit)
        else if (fill > 0.002f) {
            val top = h * (1f - fill); val soft = 3.5f * dp; val amp = 1.1f * dp; val long = (w / (62 * dp)).coerceIn(2.2f, 9f); val n = 40
            fun y(u: Float) = top - amp * sin(PI.toFloat() * (0.12f + 0.76f * u)) * (sin(u * long) * 0.62f + sin(u * long * 2.3f) * 0.38f)
            // (its surface is soft: a hard edge read as a dark stripe along a glass that was almost full)
            val water = Path().apply { moveTo(0f, h); for (i in 0..n) lineTo(w * i / n, y(i / n.toFloat()) - soft); lineTo(w, h); close() }
            val low = lerp(deep, Color(0xFF0A1A3C), 0.25f); val edge = (3 * soft / (h - top + 2 * soft)).coerceIn(0.01f, 0.9f)
            drawPath(water, Brush.verticalGradient(0f to low.copy(alpha = 0f), edge to low.copy(alpha = 0.46f), 1f to lerp(deep, tint, 0.10f).copy(alpha = 0.62f), startY = top - 2 * soft, endY = h))
            // (its surface is seen at the walls, where it climbs the glass, and never through a word)
            if (fill < 0.80f) {
                val line = Path().apply { for (i in 0..n) if (i == 0) moveTo(0f, y(0f)) else lineTo(w * i / n, y(i / n.toFloat())) }
                val wall = (h * 0.22f / w).coerceAtMost(0.5f); val light = lerp(tint, Color.White, 0.55f)
                drawPath(line, Brush.horizontalGradient(0f to light.copy(alpha = 0.22f), wall to light.copy(alpha = 0f), 1f - wall to light.copy(alpha = 0f), 1f to light.copy(alpha = 0.22f)), style = Stroke(1.2f * dp))
            }
        }
        // the lamp in the room, a breath of it along the upper wall
        drawRect(Brush.verticalGradient(listOf(Color.White.copy(alpha = if (lit > 0f) 0.30f else 0.11f * seen), Color.White.copy(alpha = 0f)), startY = 0f, endY = h * 0.5f))
    }
    drawPath(glass, Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.46f), Color.White.copy(alpha = 0.10f), lerp(tint, Color.White, 0.3f).copy(alpha = 0.34f))), style = Stroke(dp), alpha = seen)
    if (rim > 0.01f) if (quiet) drawPath(glass, Warm.copy(alpha = 0.55f * rim), style = Stroke(dp)) else { for (i in 8 downTo 1) drawPath(glass, tint.copy(alpha = 0.035f * rim), style = Stroke((1 + 1.4f * i) * dp)); drawPath(glass, tint.copy(alpha = 0.92f * rim), style = Stroke(2 * dp)) }
}

/** Where the one who answers stands, of the screen's width, and how far its words may reach: clear of the clock and of who watches. */
private const val NEAR = 0.3125f
private const val FAR = 0.75f

/** Centred on a row [high], and where it is higher than that only downwards: the top edge stays. */
private fun Modifier.hangs(high: Dp) = layout { m, c ->
    val p = m.measure(c.copy(minHeight = 0, maxHeight = androidx.compose.ui.unit.Constraints.Infinity))
    layout(p.width, high.roundToPx().coerceAtMost(p.height)) { p.place(0, if (p.height <= high.roundToPx()) 0 else ((high.roundToPx() - p.height) / 2).coerceAtLeast(-2.dp.roundToPx())) }
}

private val ROOM: Dp = 190.dp
private val TOP: Dp = 20.dp
private val REST: Dp = 32.dp
private val OPEN: Dp = 54.dp
/** How far the glass goes in behind the one who stands before it. */
private val TUCK: Dp = 26.dp
/** How long the words wait for the one who brings them beyond what it does first, in milliseconds. */
private const val LATE = 800L
