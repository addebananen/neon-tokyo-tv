package com.lumera.app.dojo

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lumera.app.jam.JamSongs
import com.lumera.app.jam.MyAxe
import com.lumera.app.jam.accentOf
import com.lumera.app.jam.gives
import com.lumera.app.jam.ownerOf
import com.lumera.app.jam.swing
import com.lumera.app.os.OsAccess
import kotlin.math.PI
import kotlin.math.roundToInt

// The Dojo's home is one page with one thing on it: what has the focus stands large at the top, the
// three ways in under it, and the ten skills are ten frets of the player's own neck. (Thirteen cards
// of one weight each asked to be read, critic rounds 64 to 69.)

/** What the head of the home says of the thing in focus. */
internal class Told(val over: String, val name: String, val line: String, val more: String = "", val color: Color = Cyan, val stars: Int = -1)

@Composable
internal fun told(focus: Int, go: Pair<Skill, Int>?): Told {
    val own = accentOf(false)
    return when {
        focus == DojoNav.BASS -> MyAxe.bass.let { a ->
            Told("YOUR OWN", ownerOf(false), MyAxe.story(false) ?: "${a.finish.label} · ${MyAxe.shapes(false)[a.shape].lowercase()} body · ${a.board.label.lowercase()} neck · ${a.strings} strings", color = own)
        }
        focus == DojoNav.SONGS -> JamSongs.all.firstOrNull().let { t ->
            if (t == null) Told("YOUR SONGS", "None yet", "The records you play along to gather here by themselves", color = own)
            else Told("YOUR SONGS · ${JamSongs.all.size}", t.title, t.by, DojoSongs.help(t), own)
        }
        focus == DojoNav.OTHER -> OtherPlayer.take.let { t ->
            if (t == null) Told("THE OTHER PLAYER", "Play with yesterday’s you", "Record eight bars. Tomorrow they play them back, and you answer", color = own)
            else Told("THE OTHER PLAYER", OtherPlayer.who(t), "Eight bars at ${t.bpm.roundToInt()} BPM, ${t.notes.size} notes",
                if (OtherPlayer.waits()) "Waits for an answer" else if (t.number > 1) "You have answered yourself ${t.number - 1} ${if (t.number == 2) "time" else "times"}" else "Your answer is what waits the next time", own)
        }
        focus < 0 && go != null -> go.let { (s, i) ->
            val l = s.levels[i]
            val got = DojoProgress.stars(s.id, i).coerceIn(0, 2)
            val at = if (l.game is Game.Groove || l.game is Game.Roots) listOf(55, 75, 90) else listOf(60, 80, 95)
            Told("NEXT · ${s.name.uppercase()} ${i + 1}", l.name, l.goal, "${listOf("First", "Second", "Third")[got]} pearl at ${at[got]}% accuracy", own)
        }
        else -> (DojoData.SKILLS.getOrNull(focus) ?: DojoData.SKILLS[0]).let { s ->
            val open = s.id == "tune" || DojoProgress.open(s)
            val next = if (s.levels.isEmpty()) null else s.levels[DojoProgress.next(s)]
            Told(
                if (s.levels.isEmpty()) "BEFORE YOU PLAY" else "${s.levels.size} LEVELS", s.name, s.line,
                when {
                    s.id == "tune" -> "Every string within 4 cents"
                    s.id == "sync" -> DojoProgress.syncMs(DojoSync.kindNow()).let { ms -> if (ms != null) "${DojoSync.outLabel()} · ${DojoSync.msText(ms)}" else "Once for each output" }
                    !open -> "Opens with a pearl in " + s.needs.joinToString(" and ") { (id, l) -> "${DojoData.skill(id).name} · ${DojoData.skill(id).levels[l].name}" }
                    else -> next?.let { "Next: ${it.name}" } ?: ""
                },
                s.color, if (s.levels.isEmpty() || !open) -1 else DojoProgress.starsOf(s)
            )
        }
    }
}

/** What has the focus, large: its name alone is what one reads from the sofa. */
@Composable
internal fun HomeStage(t: Told, focus: Int, modifier: Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        // (another thing, at once; only its light comes up)
        val came = remember(t.over, t.name) { Animatable(0.55f) }
        LaunchedEffect(came) { came.animateTo(1f, tween(160, easing = LinearEasing)) }
        Column(Modifier.weight(1f).graphicsLayer { alpha = came.value }) {
            Say(t.over, 12.sp, color = lerp(t.color, Color.White, 0.2f), font = Heavy, spacing = 2.sp)
            Spacer(Modifier.height(3.dp))
            Say(t.name, if (t.name.length > 30) 30.sp else 42.sp, font = Display)
            Spacer(Modifier.height(5.dp))
            Say(t.line, 17.sp, color = Color.White.copy(alpha = 0.86f))
            Spacer(Modifier.height(3.dp))
            Row(Modifier.height(20.dp), verticalAlignment = Alignment.CenterVertically) {
                if (t.stars >= 0) {
                    Box(Modifier.size(14.dp).drawBehind { pearl(center, size.minDimension / 2f, t.stars > 0) })
                    Spacer(Modifier.width(6.dp))
                    Say("${t.stars} of ${(DojoData.SKILLS.getOrNull(focus)?.levels?.size ?: 0) * 3}", 14.sp, color = if (t.stars > 0) PearlTone else Soft, font = Heavy)
                    Spacer(Modifier.width(14.dp))
                }
                Say(t.more, 14.sp, color = Soft)
            }
        }
        Spacer(Modifier.width(24.dp))
        Box(Modifier.size(width = 236.dp, height = 132.dp).graphicsLayer { alpha = came.value }, contentAlignment = Alignment.CenterEnd) {
            when (focus) {
                DojoNav.BASS -> {}
                DojoNav.SONGS -> {
                    // (the crate, its latest in front)
                    val all = JamSongs.all
                    for (i in 2 downTo 0) all.getOrNull(i)?.let { s ->
                        Sleeve(s, Modifier.align(Alignment.CenterStart).offset(x = (52 + i * 46).dp, y = (i * 3).dp).size((128 - i * 18).dp).drawBehind { drawRoundRect(Night, Offset(-2.dp.toPx(), -2.dp.toPx()), androidx.compose.ui.geometry.Size(size.width + 4.dp.toPx(), size.height + 4.dp.toPx()), CornerRadius(12.dp.toPx())) }, 10.dp, letter = i == 0)
                    }
                }
                DojoNav.OTHER -> DuetMark(Modifier.size(width = 112.dp, height = 130.dp))
                else -> {
                    val s = if (focus < 0) DojoProgress.continueAt()?.first else DojoData.SKILLS.getOrNull(focus)
                    if (s != null) Box(Modifier.size(124.dp).drawBehind {
                        drawCircle(Brush.radialGradient(listOf(s.color.copy(alpha = 0.20f), Color.Transparent)))
                        skillMark(s.id, s.color)
                    })
                }
            }
        }
    }
}

/** One way in, under the stage: a pill, its own sign and its name; filled from the left as its string rings. */
@Composable
internal fun Door(name: String, focused: Boolean, string: Int, wide: Dp, sign: @Composable () -> Unit, after: @Composable RowScope.() -> Unit = {}) {
    val own = accentOf(false)
    val lit by animateFloatAsState(if (focused) 1f else 0f, spring(dampingRatio = 1f, stiffness = 700f), label = "DojoDoor")
    Row(
        Modifier.width(wide).height(52.dp).gives(DojoNav.give, focused)
            .graphicsLayer { val k = 1f + 0.03f * lit; scaleX = k; scaleY = k }
            .drawBehind {
                val r = size.height / 2f
                drawRoundRect(Color(0xFF0A1226).copy(alpha = 0.6f), cornerRadius = CornerRadius(r))
                drawRoundRect(lerp(Color.White.copy(alpha = 0.07f), own.copy(alpha = 0.34f), lit), cornerRadius = CornerRadius(r))
                ringFill(LetRing.fillOf(string), own.copy(alpha = 0.55f), r)
                focusRim(lit, r)
            }
            .padding(start = 8.dp, end = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        sign()
        Spacer(Modifier.width(11.dp))
        Say(name, 17.sp, Modifier.weight(1f), font = Heavy)
        after()
        LetRing.string(string)?.let { Spacer(Modifier.width(8.dp)); StringTag(it, LetRing.fillOf(string)) }
    }
}

/** The play button: a disc in the bass's own colour, its triangle in ink. */
@Composable
internal fun PlaySign() {
    val own = accentOf(false)
    Box(Modifier.size(36.dp).drawBehind {
        drawCircle(own)
        val w = size.width
        drawPath(Path().apply { moveTo(w * 0.4f, w * 0.29f); lineTo(w * 0.73f, w * 0.5f); lineTo(w * 0.4f, w * 0.71f); close() }, Ink)
    })
}

/** How high the wood stands, and the names under it. */
internal val NECK_TALL = 112.dp

/**
 * The ten skills as ten frets of the player's own neck, out of both sides of the screen: its wood, its
 * wear. The strings are lit as far as they have come, what waits next is asked for as everywhere (a
 * broken ring), and the remote is a finger: its white ring slides from place to place, and the string
 * it lands on rings from there to the bridge.
 */
@Composable
internal fun SkillNeck(focus: Int, next: Int, modifier: Modifier) {
    val skills = DojoData.SKILLS
    val own = accentOf(false)
    val still = OsAccess.still
    DojoProgress.version
    // (as far as they have come without a gap: one pearl further up lit the strings across a locked skill)
    val reached = skills.indices.drop(1).takeWhile { i -> skills[i].levels.indices.any { DojoProgress.stars(skills[i].id, it) > 0 } }.lastOrNull() ?: -1
    val along by animateFloatAsState((reached + 1).toFloat(), tween(900, easing = FastOutSlowInEasing), label = "DojoWay")
    val on by animateFloatAsState(if (focus >= 0) 1f else 0f, tween(140), label = "DojoFinger")
    val at = remember { Animatable(focus.coerceAtLeast(0).toFloat()) }
    val rings = remember { Animatable(0f) }
    LaunchedEffect(focus) {
        if (focus < 0) return@LaunchedEffect
        if (on < 0.05f || still) at.snapTo(focus.toFloat()) else at.animateTo(focus.toFloat(), spring(dampingRatio = 0.86f, stiffness = 1_400f))
    }
    LaunchedEffect(focus) {
        if (focus < 0 || still) { rings.snapTo(0f); return@LaunchedEffect }
        rings.snapTo(1f); rings.animateTo(0f, tween(620, easing = LinearEasing))
    }
    val body = remember { Path() }
    val core = remember { Path() }
    Column(modifier) {
        Box(Modifier.fillMaxWidth().height(NECK_TALL)) {
            val strings = Neck.all.toList()
            fun y(s: Int, tall: Float) = tall * (0.5f - 0.37f * (2f * (s - Neck.low) / (strings.size - 1f) - 1f))
            NeckWood(0..9, strings, 0.dp, Modifier.fillMaxSize(), light = 2.2f) { s ->
                WoodPlace(Rect(-20.dp.toPx(), 0f, s.width + 20.dp.toPx(), s.height), y(0, s.height) - y(1, s.height)) { y(it, s.height) }
            }
            // (the whole of the neck that stands still: drawn once)
            Spacer(Modifier.fillMaxSize().graphicsLayer().drawBehind {
                val left = SIDE.toPx()
                val cell = (size.width - 2 * left) / skills.size
                // (in shade at both ends, where it leaves the screen)
                drawRect(Brush.horizontalGradient(0f to Night.copy(alpha = 0.55f), 0.1f to Color.Transparent, 0.9f to Color.Transparent, 1f to Night.copy(alpha = 0.55f)))
                drawLine(Color.White.copy(alpha = 0.16f), Offset(0f, 0f), Offset(size.width, 0f), 1.dp.toPx())
                drawLine(Color.Black.copy(alpha = 0.5f), Offset(0f, size.height), Offset(size.width, size.height), 2.dp.toPx())
                for (i in 1 until skills.size) {
                    val x = left + i * cell
                    // (the nut after the first: tuning is played on the open strings)
                    val w = (if (i == 1) 5f else 2f).dp.toPx()
                    drawLine(Color.Black.copy(alpha = 0.35f), Offset(x + w * 0.7f, 0f), Offset(x + w * 0.7f, size.height), w)
                    drawLine(Color.White.copy(alpha = if (i == 1) 0.72f else 0.34f), Offset(x, 0f), Offset(x, size.height), w)
                }
                val to = left + along * cell
                for (s in strings) {
                    val t = (2.8f - 0.45f * (s - Neck.low)).dp.toPx()
                    drawLine(Color.Black.copy(alpha = 0.35f), Offset(0f, y(s, size.height) + t), Offset(size.width, y(s, size.height) + t), t)
                    drawLine(Color.White.copy(alpha = 0.30f), Offset(0f, y(s, size.height)), Offset(size.width, y(s, size.height)), t)
                    if (along > 0f) drawLine(Brush.horizontalGradient(0f to lerp(own, Color.White, 0.35f), 0.85f to lerp(own, Color.White, 0.35f), 1f to own.copy(alpha = 0f), startX = 0f, endX = to), Offset(0f, y(s, size.height)), Offset(to, y(s, size.height)), t)
                }
            })
            // the finger's string, ringing from it to the bridge
            Spacer(Modifier.fillMaxSize().graphicsLayer().drawBehind {
                val a = rings.value
                if (a <= 0f || focus < 0) return@drawBehind
                val left = SIDE.toPx()
                val cell = (size.width - 2 * left) / skills.size
                val s = strings[strings.size - 1 - Math.floorMod(focus, strings.size)]
                val from = Offset(left + (at.value + 0.5f) * cell, y(s, size.height))
                swing(from, Offset(size.width + 20.dp.toPx(), from.y), 6.dp.toPx() * a * a, (1f - a) * 2f * PI.toFloat() * 9f, lerp(own, Color.White, 0.4f), 2.dp.toPx(), a, body, core)
            })
            Row(Modifier.fillMaxSize().padding(horizontal = SIDE)) {
                skills.forEachIndexed { i, s -> Inlay(s, i == focus, i == next, Modifier.weight(1f).fillMaxHeight()) }
            }
            // the remote's finger
            Spacer(Modifier.fillMaxSize().graphicsLayer().drawBehind {
                if (on <= 0.01f) return@drawBehind
                val left = SIDE.toPx()
                val cell = (size.width - 2 * left) / skills.size
                val c = Offset(left + (at.value + 0.5f) * cell, size.height / 2f)
                for (k in 1..4) drawCircle(Color.Black.copy(alpha = 0.10f * on), FINGER.toPx() + k * 3.dp.toPx(), c, style = Stroke(6.dp.toPx()))
                drawCircle(Color.White.copy(alpha = on), FINGER.toPx(), c, style = Stroke(3.dp.toPx()))
            })
        }
        Spacer(Modifier.height(9.dp))
        Row(Modifier.fillMaxWidth().padding(horizontal = SIDE)) {
            skills.forEachIndexed { i, s ->
                val open = s.id == "tune" || DojoProgress.open(s)
                Row(Modifier.weight(1f), horizontalArrangement = androidx.compose.foundation.layout.Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                    Say(s.name, 12.sp, color = if (i == focus) Color.White else if (open) Color.White.copy(alpha = 0.72f) else Color.White.copy(alpha = 0.42f), font = Heavy, align = TextAlign.Center)
                }
            }
        }
    }
}

private val INLAY = 25.dp
private val FINGER = 32.dp

/** One skill as an inlay in the wood: its mark, and its stars as the ring that closes round it. */
@Composable
private fun Inlay(s: Skill, focused: Boolean, next: Boolean, modifier: Modifier) {
    val open = s.id == "tune" || DojoProgress.open(s)
    val lit by animateFloatAsState(if (focused) 1f else 0f, spring(dampingRatio = 1f, stiffness = 700f), label = "DojoInlay")
    val max = s.levels.size * 3
    val v = if (s.id == "sync") (if (DojoProgress.syncMs(DojoSync.kindNow()) != null) 1f else 0f) else if (max == 0) 0f else DojoProgress.starsOf(s) / max.toFloat()
    val got by animateFloatAsState(v, tween(700), label = "DojoInlayGot")
    Box(modifier, contentAlignment = Alignment.Center) {
        Box(Modifier.size(INLAY * 2).gives(DojoNav.give, focused).drawBehind {
            val r = INLAY.toPx()
            drawCircle(Color.Black.copy(alpha = 0.35f), r + 2.dp.toPx(), center + Offset(0f, 1.5.dp.toPx()))
            drawCircle(lerp(Color(0xFF0C1526), s.color, if (open) 0.10f + 0.22f * lit else 0f), r)
            val w = 2.5.dp.toPx()
            if (next) {
                val p = (2 * PI * r / 14).toFloat()
                // (what is won of it stands closed, the rest is asked for)
                drawArc(s.color, -90f + 360f * got, 360f * (1f - got), false, Offset(w / 2f, w / 2f), androidx.compose.ui.geometry.Size(size.width - w, size.height - w), style = Stroke(w, pathEffect = PathEffect.dashPathEffect(floatArrayOf(p * 0.62f, p * 0.38f), -p * 0.38f)))
            } else drawCircle(Color.White.copy(alpha = if (open) 0.16f else 0.08f), r - w / 2f, style = Stroke(w))
            if (got > 0f) drawArc(s.color, -90f, 360f * got, false, Offset(w / 2f, w / 2f), androidx.compose.ui.geometry.Size(size.width - w, size.height - w), style = Stroke(w, cap = StrokeCap.Round))
        }, contentAlignment = Alignment.Center) {
            Spacer(Modifier.size(34.dp).drawBehind { skillMark(s.id, if (open) lerp(s.color, Color.White, 0.25f * lit) else Color.White.copy(alpha = 0.28f), glow = open) })
        }
    }
}
