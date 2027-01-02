package com.lumera.app.launcher

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.FloatState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lumera.app.os.OsAccess
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.sin

/*
 * The guide's pictures: a small Home that really moves, on the room's TV, and the remote that moves
 * it. What a choice does is seen as it is made, press by press, before anybody has to know a word
 * for it (Adrian, 1 Jan: "you have to show it, so one sees what the setting does").
 */

/**
 * Seconds since this came up (again from the start as [key] changes); [still] where nothing may move. Read
 * it as it is drawn. Left alone it comes to rest after some forty seconds, in the moment of its round of
 * [round] seconds that says the most ([still]): a guide somebody walked away from drew sixty frames a
 * second over Home's film all evening (speed critic, round 33).
 */
@Composable
internal fun rememberGuideClock(key: Any?, still: Float, round: Float = PressShow.LENGTH): FloatState {
    val time = remember { mutableFloatStateOf(0f) }
    val hold = OsAccess.still
    LaunchedEffect(key, hold) {
        if (hold) { time.floatValue = still; return@LaunchedEffect }
        time.floatValue = 0f
        val t0 = withFrameNanos { it }
        val rest = kotlin.math.ceil(40f / round) * round + still % round
        while (time.floatValue < rest) withFrameNanos { time.floatValue = ((it - t0) / 1e9f).coerceAtMost(rest) }
    }
    return time
}

private fun guideSmooth(x: Float): Float { val k = x.coerceIn(0f, 1f); return k * k * (3f - 2f * k) }
private fun guideOut(x: Float): Float { val k = 1f - x.coerceIn(0f, 1f); return 1f - k * k * k }

// ---- where the focus is ----

/** The focus going from one app to the next: it left [from] for [to], [since] seconds ago. */
internal class MiniFocus(val from: Int, val to: Int, val since: Float) {
    /** -1 or 1: the way it went. */
    val way: Int get() = if (to >= from) 1 else -1

    /** The same on a Home of [n] apps: at rest on the last of them where the walk goes on past it. */
    fun within(n: Int): MiniFocus {
        if (from < n && to < n) return this
        val a = from.coerceAtMost(n - 1)
        val b = to.coerceAtMost(n - 1)
        return MiniFocus(a, b, if (a == b) 9f else since)
    }

    companion object {
        const val BEAT = 1.9f
        private val WALK = intArrayOf(0, 1, 2, 3, 2, 1)

        /** Along the row and back again, a press every [BEAT] seconds. */
        fun at(t: Float): MiniFocus {
            val n = floor(t / BEAT).toInt().coerceAtLeast(0)
            val to = WALK[n % WALK.size]
            return MiniFocus(if (n == 0) to else WALK[(n - 1) % WALK.size], to, t - n * BEAT)
        }

        /** At rest on the first app. */
        val Rest = MiniFocus(0, 0, 9f)
    }
}

/** How an app stands on the small Home at a moment. */
private class MiniPose {
    var sx = 1f; var sy = 1f; var turn = 0f; var lit = 0f
    var iconUp = 0f; var iconSide = 0f; var iconTurn = 0f

    /** App [i] of a Home that moves as [m], with the focus as [f] says: what the real tiles do, a little larger than life. */
    fun of(m: GuideMotion, i: Int, f: MiniFocus): MiniPose {
        sx = 1f; sy = 1f; turn = 0f; lit = 0f; iconUp = 0f; iconSide = 0f; iconTurn = 0f
        if (i != f.to) {
            if (i != f.from) return this
            // (left behind: back down at once)
            val k = 1f - guideSmooth(f.since / 0.2f)
            lit = k
            val s = 1f + k * when (m) { GuideMotion.Still -> 0.03f; GuideMotion.Calm -> 0.08f; else -> 0.14f }
            sx = s; sy = s
            return this
        }
        val u = f.since
        lit = guideSmooth(u / 0.14f)
        when (m) {
            GuideMotion.Still -> { sx = 1f + 0.03f * lit; sy = sx }
            GuideMotion.Calm -> {
                sx = 1f + 0.08f * guideOut(u / 0.5f); sy = sx
                lit *= 0.86f + 0.14f * cos(u * 2.6f)
                iconUp = 0.8f * guideSmooth(u / 0.8f) * (0.5f - 0.5f * cos(u * 3.2f))
            }
            GuideMotion.Floating -> {
                val e = guideOut(u / 0.55f)
                val over = if (u < 0.9f) 0.05f * exp(-u * 5f) * sin(u * 14f) else 0f
                sx = 1f + 0.14f * e + over; sy = sx
                turn = -f.way * 26f * (1f - e) + 5f * sin(u * 1.9f) * e
                iconUp = 2.2f * e
                iconSide = f.way * 5f * (1f - e) - 0.9f * sin(u * 1.9f) * e
                iconTurn = 9f * sin(u * 6f) * exp(-u * 1.6f)
            }
            GuideMotion.Playful -> {
                val wob = 0.2f * exp(-u * 3.6f) * sin(u * 13f + 1.2f)
                val s = 1f + 0.14f * guideOut(u / 0.3f)
                sx = s * (1f + wob); sy = s * (1f - wob)
                iconUp = 4.5f * exp(-u * 2.6f) * abs(sin(u * 8f))
                iconTurn = 16f * sin(u * 9f) * exp(-u * 2f)
            }
        }
        return this
    }
}

/** How far to the side the picture behind stands (-1..1) as the focus is at [f]. */
private fun leanAt(f: MiniFocus): Float {
    val a = f.from / 3f * 2f - 1f
    val b = f.to / 3f * 2f - 1f
    return a + (b - a) * guideOut(f.since / 0.8f)
}

/** The apps that stand on Home, as its own row has them. */
@Composable
internal fun rememberMiniRow(): List<HomeSlot> {
    val context = androidx.compose.ui.platform.LocalContext.current
    return remember(HomeRowKept.changed) { homeSlots(HomeRowKept.keys(context), emptyList()).take(HomeRowKept.MOST) }
}

/** The small Home's measures on a screen of 300 x 168.75 dp. */
private object MiniAt {
    val Left = 16.dp
    val Tile = 60.dp
    val Tall = 40.dp
    val Gap = 9.3.dp
    /** Where the row of apps stands alone, and with widgets under it. */
    val Alone = 88.dp
    val Above = 54.dp
    val Board = 103.dp
    /** How far over the apps the tabs stand. */
    val Tabs = 17.dp
    /** The top icons' line, and the middle of each from the right: Settings, Updates, Search, the face. */
    val Icons = 22.dp
    val IconAt = listOf(280.dp, 264.dp, 248.dp, 232.dp)
    /** A widget's size beside the real one. */
    const val K = 0.317f
}

/**
 * Home on the room's TV: its picture (or the look [look]'s), the clock, the apps with the focus at
 * [focus], moving as [motion] says, and [widgets] under them, each coming in from the side as it is
 * added. [away] 0..1 takes all but the picture out of sight; [up] 0..1 carries the apps up for the widgets.
 * [spot]: the one place on it that is lit, all else a step back in the dark. [plus] 0..1: the plus that adds
 * a widget, after the last one, with the focus on it. [apps]: others than the ones on Home now. [names]: the
 * apps' names under them, this large (1: as the box writes them).
 */
@Composable
internal fun MiniHome(
    profile: HomeProfile, motion: GuideMotion, focus: () -> MiniFocus,
    widgets: List<BoardItem> = emptyList(), look: String? = null, away: () -> Float = { 0f }, up: () -> Float = { 0f },
    lift: () -> Float = { 0f }, tint: IconTint = profile.tint, icons: IconPack = profile.icons, spot: GuideSpot? = null, plus: (() -> Float)? = null,
    apps: List<HomeSlot>? = null, names: Float? = null
) {
    val row = apps ?: rememberMiniRow()
    val n = row.size.coerceAtLeast(1)
    val seat: () -> MiniFocus = { focus().within(n) }
    val gap = if (n > 4) 6.dp else MiniAt.Gap
    val wide = if (n > 4) (MiniAt.Tile * 4 + MiniAt.Gap * 3 - gap * (n - 1)) / n else MiniAt.Tile
    val strong = OsAccess.contrast
    val raised = animateFloatAsState(if (widgets.isEmpty()) 0f else 1f, spring(dampingRatio = 0.9f, stiffness = 260f), label = "MiniUp")
    val reach = when (motion.lean) { HomeMotion.Lean.Off -> 0f; HomeMotion.Lean.Subtle -> 5f; HomeMotion.Lean.Normal -> 8f; HomeMotion.Lean.Strong -> 13f }
    Box(Modifier.fillMaxSize().background(Color(0xFF040914))) {
        Box(Modifier.fillMaxSize().graphicsLayer {
            val k = 1f + 0.1f * reach / 13f + 0.01f
            scaleX = k; scaleY = k
            translationX = -leanAt(focus()) * reach.dp.toPx()
        }) { HomePictureOf(profile, look) }
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = 1f - away() }) {
            Box(Modifier.fillMaxSize().drawBehind { drawRect(Brush.verticalGradient(0f to Color(0x40040914), 0.4f to Color.Transparent, 1f to Color(0x8C040914))) })
            val rise: () -> Float = { maxOf(raised.value, up()) }
            BasicText(
                rememberOsClock(), style = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = 24.sp, color = Color.White),
                modifier = Modifier.padding(start = MiniAt.Left, top = 10.dp).graphicsLayer { val k = 1f - 0.18f * rise(); scaleX = k; scaleY = k; transformOrigin = TransformOrigin(0f, 0f) }
            )
            // the corner as Home's own: who is watching, Search, Updates, Settings
            listOf(Glyph.Gear, Glyph.Update, Glyph.Search, null).forEachIndexed { i, g ->
                Box(Modifier.offset(x = MiniAt.IconAt[i] - 6.5.dp, y = MiniAt.Icons - 6.5.dp).size(13.dp).then(if (g == null) Modifier else Modifier.background(Color.White.copy(alpha = 0.16f), CircleShape)), contentAlignment = Alignment.Center) {
                    if (g == null) ProfileFace(profile, Modifier.size(13.dp), letterSize = 6.5.sp) else NeonGlyph(g, Color.White.copy(alpha = 0.92f), Modifier.size(7.5.dp), plain = true)
                }
            }
            // the tabs, the first of them the one that is open
            Row(
                Modifier.offset(x = MiniAt.Left - 5.dp, y = MiniAt.Alone - MiniAt.Tabs).graphicsLayer { translationY = (MiniAt.Above - MiniAt.Alone).toPx() * rise() },
                verticalAlignment = Alignment.CenterVertically
            ) {
                OsGuide.tabs.values.forEachIndexed { i, w ->
                    Box((if (i == 0) Modifier.background(Color.White.copy(alpha = 0.2f), CircleShape) else Modifier).padding(horizontal = 5.dp, vertical = 1.5.dp)) {
                        BasicText(w, style = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = 7.sp, lineHeight = 9.sp, color = Color.White.copy(alpha = if (i == 0) 1f else 0.8f)), maxLines = 1)
                    }
                }
            }
            // (one that comes while the row stands grows out of its place; the ones there were make room)
            val seated = remember { booleanArrayOf(false) }
            LaunchedEffect(Unit) { seated[0] = true }
            row.forEachIndexed { i, slot -> key(slot.key) {
                val pose = remember { MiniPose() }
                val come = remember { Animatable(if (seated[0] && !OsAccess.still) 0f else 1f) }
                LaunchedEffect(Unit) { come.animateTo(1f, spring(dampingRatio = 0.72f, stiffness = 320f)) }
                val x = androidx.compose.animation.core.animateDpAsState(MiniAt.Left + (wide + gap) * i, if (OsAccess.still) androidx.compose.animation.core.snap() else spring(dampingRatio = 0.86f, stiffness = 320f), label = "MiniX")
                val w by androidx.compose.animation.core.animateDpAsState(wide, if (OsAccess.still) androidx.compose.animation.core.snap() else spring(dampingRatio = 0.86f, stiffness = 320f), label = "MiniWide")
                Box(
                    Modifier.offset { androidx.compose.ui.unit.IntOffset(x.value.roundToPx(), MiniAt.Alone.roundToPx()) }.size(w, MiniAt.Tall).graphicsLayer {
                        val p = pose.of(motion, i, seat())
                        val l = if (i == seat().to) lift() else 0f
                        val c = come.value
                        alpha = (c * 2f).coerceIn(0f, 1f)
                        scaleX = p.sx * (1f + 0.16f * l) * (0.5f + 0.5f * c); scaleY = p.sy * (1f + 0.16f * l) * (0.5f + 0.5f * c)
                        rotationY = p.turn
                        cameraDistance = 5f * density
                        translationY = (MiniAt.Above - MiniAt.Alone).toPx() * rise() - 7.dp.toPx() * l
                    }
                ) {
                    val own = remember { MiniPose() }
                    val glass = remember { LitGlass() }
                    Canvas(Modifier.fillMaxSize()) {
                        val k = own.of(motion, i, seat()).lit
                        val r = CornerRadius(7.dp.toPx())
                        drawRoundRect(Color(0xFF0E1A30).copy(alpha = if (strong) 0.9f else 0.34f), cornerRadius = r)
                        drawRoundRect(glass.of(k), cornerRadius = r)
                        drawRoundRect(Color.White.copy(alpha = (if (strong) 0.6f else 0.3f) + (if (strong) 0.4f else 0.65f) * k), cornerRadius = r, style = Stroke((0.8f + 0.7f * k).dp.toPx()))
                    }
                    val at = remember { MiniPose() }
                    val moves = Modifier.align(Alignment.Center).graphicsLayer {
                        val p = at.of(motion, i, seat())
                        translationY = -p.iconUp.dp.toPx(); translationX = p.iconSide.dp.toPx(); rotationZ = p.iconTurn
                    }
                    val known = slot.known
                    if (known != null) AppIconSample(known, icons, tint, moves.size(23.dp), painted = true) else SlotSign(slot, 23.dp, moves)
                }
                if (names != null) BasicText(
                    slot.name, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    style = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = (7.6f * names).sp, lineHeight = (9f * names).sp, color = Color.White.copy(alpha = if (strong) 1f else if (i == 0) 0.95f else 0.66f), textAlign = androidx.compose.ui.text.style.TextAlign.Center),
                    modifier = Modifier.offset { androidx.compose.ui.unit.IntOffset((x.value - gap / 2).roundToPx(), (MiniAt.Alone + MiniAt.Tall + 5.dp).roundToPx()) }.width(w + gap)
                )
            } }
            val room = remember(profile) { BoardRoom(profile, null, sea = false, hockey = false, sample = true) }
            val places = remember(widgets) { BoardRules.lay(widgets).orEmpty() }
            widgets.zip(places).forEach { (item, place) ->
                key(item.id) {
                    val to = with(LocalDensity.current) { Offset(MiniAt.Left.toPx() + ((BoardCell + BoardGap) * MiniAt.K).toPx() * place.col, MiniAt.Board.toPx() + ((BoardRowHeight + BoardGap) * MiniAt.K).toPx() * place.row) }
                    val off = with(LocalDensity.current) { 90.dp.toPx() }
                    // (from where the choices are, over onto the TV)
                    val spot = remember { Animatable(if (OsAccess.still) to else to - Offset(off, 0f), Offset.VectorConverter) }
                    val here = remember { Animatable(if (OsAccess.still) 1f else 0f) }
                    LaunchedEffect(to) { if (OsAccess.still) spot.snapTo(to) else spot.animateTo(to, spring(dampingRatio = 0.78f, stiffness = 210f)) }
                    LaunchedEffect(Unit) { here.animateTo(1f, tween(260)) }
                    Box(Modifier.graphicsLayer { translationX = spot.value.x; translationY = spot.value.y; alpha = here.value }) { SmallStand(item, room, MiniAt.K) }
                }
            }
            if (plus != null) miniPlus(widgets)?.let { at ->
                val round = RoundedCornerShape(7.dp)
                Box(
                    Modifier.offset(at.left, at.top).size(at.right - at.left, at.bottom - at.top).graphicsLayer { val a = plus(); alpha = a; translationY = 26.dp.toPx() * (1f - a) }
                        .background(Color.White.copy(alpha = 0.2f), round).border(1.5.dp, Color.White.copy(alpha = 0.95f), round),
                    contentAlignment = Alignment.Center
                ) { Canvas(Modifier.size(11.dp)) { val w = 1.6.dp.toPx(); drawLine(Color.White, Offset(0f, center.y), Offset(size.width, center.y), w, StrokeCap.Round); drawLine(Color.White, Offset(center.x, 0f), Offset(center.x, size.height), w, StrokeCap.Round) } }
            }
            if (spot != null) SpotLight(spot, widgets)
        }
    }
}

/** The tile's sheen at [k] lit, made again only as that changes (most tiles stand still). */
private class LitGlass {
    private var at = -1f
    private var made: Brush? = null
    fun of(k: Float): Brush {
        made?.let { if (at == k) return it }
        at = k
        return Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.2f + 0.14f * k), Color.White.copy(alpha = 0.05f + 0.07f * k))).also { made = it }
    }
}

/** Where the plus stands after [widgets] on the small Home, or null where it has no room. */
private fun miniPlus(widgets: List<BoardItem>): androidx.compose.ui.unit.DpRect? {
    val all = BoardRules.lay(widgets).orEmpty()
    val p = if (widgets.isEmpty()) BoardPlace("plus", 0, 0, BoardSize.Small) else BoardRules.free(widgets) ?: return null
    if (p.row > 1 && all.isNotEmpty()) return null
    val left = MiniAt.Left + (BoardCell + BoardGap) * MiniAt.K * p.col
    val top = MiniAt.Board + (BoardRowHeight + BoardGap) * MiniAt.K * p.row
    return androidx.compose.ui.unit.DpRect(left, top, left + BoardCell * MiniAt.K, top + BoardRowHeight * MiniAt.K)
}

/** [profile]'s own widgets as the guide's small Home shows them. */
internal fun guideBoard(context: android.content.Context, profile: HomeProfile): List<BoardItem> =
    if (com.lumera.app.os.NeonOs.box) miniBoard(HomeBoard.get(context, profile.id).items) else emptyList()

/** The widgets of a board the small Home has room for: its first two rows. */
internal fun miniBoard(items: List<BoardItem>): List<BoardItem> {
    var kept = emptyList<BoardItem>()
    for (i in items) { if (BoardRules.lay(kept + i)?.all { it.foot <= 2 } == true) kept = kept + i else break }
    return kept
}

/** One place on the small Home lit, and the rest of it in the dark; the light goes over from one place to the next. */
@Composable
private fun SpotLight(spot: GuideSpot, widgets: List<BoardItem>) {
    val top = (if (widgets.isEmpty()) MiniAt.Alone else MiniAt.Above).value
    fun icon(i: Int) = MiniAt.IconAt[i].value.let { x -> androidx.compose.ui.geometry.Rect(x - 10f, MiniAt.Icons.value - 10f, x + 10f, MiniAt.Icons.value + 10f) }
    val to = when (spot) {
        GuideSpot.Tabs -> androidx.compose.ui.geometry.Rect(8f, top - MiniAt.Tabs.value - 3f, 152f, top - MiniAt.Tabs.value + 15f)
        GuideSpot.Apps -> androidx.compose.ui.geometry.Rect(7f, top - 7f, 293f, top + MiniAt.Tall.value + 7f)
        GuideSpot.Widgets -> {
            val rows = BoardRules.lay(widgets).orEmpty().maxOfOrNull { it.foot } ?: 1
            val wide = BoardRules.lay(widgets).orEmpty().maxOfOrNull { it.right } ?: 1
            val one = (BoardCell + BoardGap).value * MiniAt.K
            val tall = (BoardRowHeight + BoardGap).value * MiniAt.K
            if (widgets.isEmpty()) androidx.compose.ui.geometry.Rect(10f, MiniAt.Board.value - 6f, 86f, MiniAt.Board.value + 33f)
            else androidx.compose.ui.geometry.Rect(10f, MiniAt.Board.value - 6f, 17f + one * wide, (MiniAt.Board.value + tall * rows + 1f).coerceAtMost(166f))
        }
        GuideSpot.Face -> icon(3)
        GuideSpot.Search -> icon(2)
        GuideSpot.Gear -> icon(0)
    }
    val at by androidx.compose.animation.core.animateRectAsState(to, if (OsAccess.still) androidx.compose.animation.core.snap() else spring(dampingRatio = 0.86f, stiffness = 190f), label = "SpotLight")
    val path = remember { Path() }
    Canvas(Modifier.fillMaxSize()) {
        val d = 1.dp.toPx()
        val r = androidx.compose.ui.geometry.Rect(at.left * d, at.top * d, at.right * d, at.bottom * d)
        val round = CornerRadius(minOf(11f * d, r.height / 2, r.width / 2))
        path.rewind()
        path.fillType = androidx.compose.ui.graphics.PathFillType.EvenOdd
        path.addRect(androidx.compose.ui.geometry.Rect(0f, 0f, size.width, size.height))
        path.addRoundRect(androidx.compose.ui.geometry.RoundRect(r, round))
        drawPath(path, Color(0xFF040914).copy(alpha = 0.66f))
        drawRoundRect(Color(0xFF7FD6FF).copy(alpha = 0.28f), r.topLeft, r.size, round, style = Stroke(5f * d))
        drawRoundRect(Color.White.copy(alpha = 0.95f), r.topLeft, r.size, round, style = Stroke(1.4f * d))
    }
}

/** The widget [item] itself, [k] times its size on Home. */
@Composable
internal fun SmallStand(item: BoardItem, room: BoardRoom, k: Float, modifier: Modifier = Modifier) {
    val (w, h) = boardDims(item.size)
    Box(modifier.size(w * k, h * k)) {
        Box(Modifier.wrapContentSize(Alignment.TopStart, unbounded = true).requiredSize(w, h).graphicsLayer { scaleX = k; scaleY = k; transformOrigin = TransformOrigin(0f, 0f) }) { BoardStand(item, room) }
    }
}

// ---- the remote ----

internal enum class RemoteKey { Left, Right, Up, Down, Ok, Back, Home }

/**
 * A remote as most are, standing beside the TV: [key] is the button to press now, [down] how far it
 * is pressed. The button glows before it is pressed and sends a ring out as it is.
 */
@Composable
internal fun GuideRemote(key: () -> RemoteKey?, down: () -> Float, modifier: Modifier = Modifier) {
    Canvas(modifier.size(58.dp, 150.dp)) {
        val d = 1.dp.toPx()
        val body = CornerRadius(20f * d)
        // its shadow, its body, and the room's light down one side
        for (i in 3 downTo 1) drawRoundRect(Color.Black.copy(alpha = 0.06f), Offset(-i * 1.5f * d, i * 2f * d), Size(size.width + 3f * i * d, size.height + i * d), body)
        drawRoundRect(Brush.verticalGradient(listOf(Color(0xFF2B3550), Color(0xFF10172B))), cornerRadius = body)
        drawRoundRect(Brush.horizontalGradient(listOf(Color.White.copy(alpha = 0.5f), Color.White.copy(alpha = 0.08f), Color.White.copy(alpha = 0.2f))), cornerRadius = body, style = Stroke(1f * d))
        val now = key(); val p = down().coerceIn(0f, 1f)
        val ring = Offset(size.width / 2, 40f * d)
        drawCircle(Color.White.copy(alpha = 0.1f), 21f * d, ring)
        drawCircle(Color.White.copy(alpha = 0.16f), 21f * d, ring, style = Stroke(0.8f * d))
        drawCircle(Color(0xFF1A2340), 9.5f * d, ring)
        drawCircle(Color.White.copy(alpha = 0.2f), 9.5f * d, ring, style = Stroke(0.8f * d))
        fun arrow(dx: Float, dy: Float, lit: Boolean) {
            val c = ring + Offset(dx * 15.2f * d, dy * 15.2f * d)
            val s = 2.6f * d
            val path = Path().apply {
                moveTo(c.x - dx * s * 0.5f - dy * s, c.y - dy * s * 0.5f - dx * s); lineTo(c.x + dx * s * 0.5f, c.y + dy * s * 0.5f); lineTo(c.x - dx * s * 0.5f + dy * s, c.y - dy * s * 0.5f + dx * s)
            }
            drawPath(path, Color.White.copy(alpha = if (lit) 1f else 0.6f), style = Stroke(1.4f * d, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
        val at = when (now) {
            RemoteKey.Left -> ring + Offset(-15.2f * d, 0f); RemoteKey.Right -> ring + Offset(15.2f * d, 0f)
            RemoteKey.Up -> ring + Offset(0f, -15.2f * d); RemoteKey.Down -> ring + Offset(0f, 15.2f * d)
            RemoteKey.Ok -> ring; RemoteKey.Back -> Offset(18f * d, 76f * d); RemoteKey.Home -> Offset(40f * d, 76f * d); null -> null
        }
        for (c in listOf(Offset(18f * d, 76f * d), Offset(40f * d, 76f * d))) {
            drawCircle(Color.White.copy(alpha = 0.1f), 8f * d, c)
            drawCircle(Color.White.copy(alpha = 0.16f), 8f * d, c, style = Stroke(0.8f * d))
        }
        if (at != null) {
            val cyan = Color(0xFF39C6FF)
            val r = if (now == RemoteKey.Ok) 9.5f * d else if (now == RemoteKey.Home || now == RemoteKey.Back) 8f * d else 6f * d
            drawCircle(Brush.radialGradient(listOf(cyan.copy(alpha = 0.55f + 0.35f * p), Color.Transparent), at, r * 2.6f), r * 2.6f, at)
            drawCircle(lerp(cyan.copy(alpha = 0.55f), Color.White, 0.75f * p), r * (1f - 0.1f * p), at)
            if (p > 0f) drawCircle(cyan.copy(alpha = 0.8f * (1f - p * 0.6f)), r * (1.2f + 1.1f * p), at, style = Stroke(1.6f * d))
        }
        arrow(-1f, 0f, now == RemoteKey.Left); arrow(1f, 0f, now == RemoteKey.Right); arrow(0f, -1f, now == RemoteKey.Up); arrow(0f, 1f, now == RemoteKey.Down)
        // Back's arrow and Home's house
        val line = Stroke(1.3f * d, cap = StrokeCap.Round, join = StrokeJoin.Round)
        fun ink(k: RemoteKey) = if (now == k) Color(0xFF06121F) else Color.White.copy(alpha = 0.8f)
        drawPath(Path().apply { moveTo(20.5f * d, 72.6f * d); lineTo(15.5f * d, 76f * d); lineTo(20.5f * d, 79.4f * d) }, ink(RemoteKey.Back), style = line)
        drawPath(Path().apply { moveTo(35.8f * d, 76.2f * d); lineTo(40f * d, 72.4f * d); lineTo(44.2f * d, 76.2f * d); moveTo(37f * d, 75.6f * d); lineTo(37f * d, 79.6f * d); lineTo(43f * d, 79.6f * d); lineTo(43f * d, 75.6f * d) }, ink(RemoteKey.Home), style = line)
        // and what every remote has below: the volume, two small buttons
        drawRoundRect(Color.White.copy(alpha = 0.1f), Offset(11f * d, 92f * d), Size(14f * d, 32f * d), CornerRadius(7f * d))
        drawRoundRect(Color.White.copy(alpha = 0.1f), Offset(33f * d, 92f * d), Size(14f * d, 32f * d), CornerRadius(7f * d))
        fun tick(c: Offset, plus: Boolean) {
            drawLine(Color.White.copy(alpha = 0.5f), c - Offset(2.4f * d, 0f), c + Offset(2.4f * d, 0f), 1.1f * d)
            if (plus) drawLine(Color.White.copy(alpha = 0.5f), c - Offset(0f, 2.4f * d), c + Offset(0f, 2.4f * d), 1.1f * d)
        }
        tick(Offset(18f * d, 100f * d), true); tick(Offset(18f * d, 116f * d), false)
    }
}

// ---- what a press does ----

/** A press being shown: [t] seconds into it. What the remote does and how far its answer has come, 0..1. */
internal class PressShow(val press: GuidePress, val t: Float) {
    val key: RemoteKey get() = when (press) { GuidePress.HoldOk -> RemoteKey.Ok; GuidePress.Down -> RemoteKey.Down; else -> RemoteKey.Home }

    val down: Float get() = when (press) {
        GuidePress.Down -> bump(0.9f, 0.3f)
        GuidePress.HomeTwice -> maxOf(bump(0.8f, 0.2f), bump(1.12f, 0.2f))
        else -> guideSmooth((t - 0.8f) / 0.12f) * (1f - guideSmooth((t - 1.7f) / 0.15f))
    }
    /** When its answer begins. */
    private val from: Float get() = when (press) { GuidePress.Down -> 1f; GuidePress.HomeTwice -> 1.25f; else -> 1.45f }
    val answer: Float get() = guideSmooth((t - from) / 0.4f) * (1f - guideSmooth((t - (LENGTH - 0.9f)) / 0.4f))

    private fun bump(at: Float, long: Float) = if (t in at..(at + long)) sin((t - at) / long * PI.toFloat()) else 0f

    companion object {
        const val LENGTH = 5.2f
        fun at(press: GuidePress, time: Float) = PressShow(press, time % LENGTH)
    }
}

/**
 * What [press] does, on the room's TV: the small Home, and the answer to the press [answer] of the
 * way in. Drawn as the real thing looks, with little in it, so the one thing that happens is what is seen;
 * [own] are the widgets this person has just put there.
 */
@Composable
internal fun PressOnTv(press: GuidePress, profile: HomeProfile, own: List<BoardItem> = emptyList(), answer: () -> Float) {
    Box(Modifier.fillMaxSize()) {
        MiniHome(
            // (Down leaves the apps: the focus is on the plus then)
            profile, GuideMotion.Calm, { answer().let { a -> if (press == GuidePress.Down && a > 0f) MiniFocus(0, -1, 0.2f * a) else MiniFocus.Rest } }, widgets = own,
            plus = if (press == GuidePress.Down) answer else null,
            away = { if (press == GuidePress.HomeTwice) answer() else 0f },
            up = { if (press == GuidePress.Down) answer() else 0f },
            lift = { if (press == GuidePress.HoldOk) answer() else 0f }
        )
        when (press) {
            GuidePress.HoldOk -> HoldAnswer(if (own.isEmpty()) 62.dp else 40.dp, answer = answer)
            GuidePress.Down -> Unit
            GuidePress.HomeTwice -> SwitcherAnswer(profile, answer)
            GuidePress.HoldHome -> ControlAnswer(answer)
        }
    }
}

private val GuidePane get() = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = 10.5.sp, color = Color.White)

/** A pane of the OS's night glass. */
private fun Modifier.guidePane(round: Dp) = clip(RoundedCornerShape(round)).background(Brush.verticalGradient(listOf(Color(0xF0324C86), Color(0xF0182A55)))).border(0.8.dp, Color.White.copy(alpha = 0.26f), RoundedCornerShape(round))

/** The same as Increase contrast has it, and as thin glass without it. */
private fun Modifier.plainPane(round: Dp, strong: Boolean) = if (strong) clip(RoundedCornerShape(round)).background(Color(0xFF060C1C)).border(1.2.dp, Color.White.copy(alpha = 0.8f), RoundedCornerShape(round))
    else clip(RoundedCornerShape(round)).background(Brush.verticalGradient(listOf(Color(0x8C5A78B8), Color(0x7A2C4688)))).border(0.8.dp, Color.White.copy(alpha = 0.26f), RoundedCornerShape(round))

/** An app held: it lifts, and says what can be done with it. */
@Composable
private fun BoxScope.HoldAnswer(top: Dp, /** Drawn as Increase contrast is now, where that is what is shown. */ plain: Boolean = false, answer: () -> Float) {
    Column(
        Modifier.offset(x = 92.dp, y = top).graphicsLayer { val a = answer(); alpha = a; val k = 0.86f + 0.14f * a; scaleX = k; scaleY = k; transformOrigin = TransformOrigin(0f, 0.5f) }.width(116.dp).then(if (plain) Modifier.plainPane(11.dp, OsAccess.contrast) else Modifier.guidePane(11.dp)).padding(6.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        listOf(Glyph.Motion to "Move it", Glyph.Replay to "Swap it", Glyph.Sliders to "About the app").forEachIndexed { i, (g, words) ->
            Row(
                Modifier.clip(RoundedCornerShape(7.dp)).background(if (i == 0) Color.White.copy(alpha = 0.92f) else Color.Transparent).padding(horizontal = 7.dp, vertical = 5.dp).width(104.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val ink = if (i == 0) Color(0xFF0A1222) else Color.White.copy(alpha = if (plain && !OsAccess.contrast) 0.8f else 1f)
                NeonGlyph(g, ink, Modifier.size(11.dp), plain = true)
                Spacer(Modifier.width(6.dp))
                BasicText(words, style = GuidePane.copy(color = ink), maxLines = 1)
            }
        }
    }
}

/**
 * What a row of Settings › Accessibility does, on the small Home as it is right now: it changes with the
 * switch (whole-OS critic round 70: one had to leave Settings to see what had happened). [size]: words that
 * large, for Text size; the small writing stands nearer, so it can be read from the sofa.
 */
@Composable
internal fun EasyOnTv(profile: HomeProfile, row: String, size: Float?) {
    val still = OsAccess.still
    val moves = row == "access:still" || row == "access:motion"
    val context = androidx.compose.ui.platform.LocalContext.current
    val worn = remember(still) { HomeMotion.load(context); if (still) GuideMotion.Still else GuideMotion.worn(profile) }
    val t = rememberGuideClock(still to moves, 1f)
    val near = animateFloatAsState(if (moves) 1f else 1.5f, tween(if (still) 1 else 420, easing = FastOutSlowInEasing), label = "EasyNear")
    val now = LocalDensity.current.fontScale
    val grown by animateFloatAsState((size ?: now) / now, if (still) androidx.compose.animation.core.snap() else spring(dampingRatio = 0.7f, stiffness = 260f), label = "EasyWords")
    Box(Modifier.fillMaxSize().graphicsLayer { scaleX = near.value; scaleY = near.value; transformOrigin = TransformOrigin(0f, 0.78f) }) {
        MiniHome(profile, worn, { if (moves) MiniFocus.at(t.floatValue) else MiniFocus.Rest }, names = grown)
        val menu = animateFloatAsState(if (row == "access:contrast") 1f else 0f, tween(if (still) 1 else 200), label = "EasyMenu")
        if (row == "access:contrast" || menu.value > 0f) HoldAnswer(66.dp, plain = true) { menu.value }
    }
}

/** The open apps, side by side: Home zooms out into the cards. */
@Composable
private fun BoxScope.SwitcherAnswer(profile: HomeProfile, answer: () -> Float) {
    val cards = listOf(
        Triple(HomeCatalog.YouTube, Color(0xFF5E1020), Color(0xFFB83A4E)), Triple(HomeCatalog.NeonTokyo, Color(0xFF12245E), Color(0xFF6E4FC8)), Triple(HomeCatalog.Spotify, Color(0xFF0C3A2A), Color(0xFF35A06B))
    )
    Box(Modifier.fillMaxSize().graphicsLayer { alpha = 0.5f * answer() }.background(Color(0xFF040914)))
    listOf(0, 2, 1).forEach { i ->
        val (app, dark, light) = cards[i]
        val side = i - 1
        Column(
            Modifier.align(Alignment.Center).graphicsLayer {
                val a = answer()
                alpha = a
                translationX = side * 92.dp.toPx() * a
                val k = (if (side == 0) 1f else 0.84f) * (1.3f - 0.3f * a)
                scaleX = k; scaleY = k
            },
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AppIconSample(app, profile.icons, profile.tint, Modifier.size(12.dp), painted = true)
                Spacer(Modifier.width(5.dp))
                BasicText(app.name, style = GuidePane, maxLines = 1)
            }
            Spacer(Modifier.height(6.dp))
            Box(
                Modifier.size(118.dp, 67.dp).clip(RoundedCornerShape(8.dp)).background(Brush.linearGradient(listOf(light, dark)))
                    .border(if (side == 0) 1.6.dp else 0.8.dp, Color.White.copy(alpha = if (side == 0) 0.95f else 0.25f), RoundedCornerShape(8.dp))
            ) {
                Canvas(Modifier.fillMaxSize()) { guideAppLines(i) }
            }
        }
    }
}

/** What an app's card shows, in a few lines: pictures in a grid, a film, a record. */
private fun DrawScope.guideAppLines(which: Int) {
    val d = 1.dp.toPx()
    val soft = Color.White.copy(alpha = 0.28f)
    when (which) {
        0 -> for (r in 0..1) for (c in 0..2) drawRoundRect(soft, Offset((9f + c * 35f) * d, (9f + r * 27f) * d), Size(30f * d, 20f * d), CornerRadius(3f * d))
        1 -> {
            drawCircle(Color(0xFFFFC7A0).copy(alpha = 0.85f), 13f * d, Offset(78f * d, 30f * d))
            drawPath(Path().apply { moveTo(0f, 67f * d); lineTo(30f * d, 34f * d); lineTo(52f * d, 54f * d); lineTo(74f * d, 40f * d); lineTo(118f * d, 67f * d); close() }, Color(0xFF0A1230).copy(alpha = 0.8f))
        }
        else -> {
            drawRoundRect(soft, Offset(10f * d, 12f * d), Size(42f * d, 42f * d), CornerRadius(4f * d))
            drawRoundRect(Color.White.copy(alpha = 0.7f), Offset(60f * d, 22f * d), Size(44f * d, 4f * d), CornerRadius(2f * d))
            drawRoundRect(soft, Offset(60f * d, 31f * d), Size(30f * d, 3.4f * d), CornerRadius(2f * d))
            drawRoundRect(soft, Offset(60f * d, 48f * d), Size(46f * d, 2.4f * d), CornerRadius(1f * d))
            drawRoundRect(Color.White, Offset(60f * d, 48f * d), Size(20f * d, 2.4f * d), CornerRadius(1f * d))
        }
    }
}

/** The Control Center coming in at the right. */
@Composable
private fun BoxScope.ControlAnswer(answer: () -> Float) {
    Column(
        Modifier.align(Alignment.TopEnd).padding(top = 10.dp, end = 10.dp).graphicsLayer { val a = answer(); alpha = a; translationX = 60.dp.toPx() * (1f - a) }.width(112.dp).guidePane(14.dp).padding(10.dp)
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(Glyph.Wifi, Glyph.Headphones, Glyph.Power).forEachIndexed { i, g ->
                Box(Modifier.size(25.dp).background(if (i == 0) Color.White.copy(alpha = 0.92f) else Color.White.copy(alpha = 0.16f), CircleShape), contentAlignment = Alignment.Center) {
                    NeonGlyph(g, if (i == 0) Color(0xFF0A1222) else Color.White, Modifier.size(14.dp), plain = true)
                }
            }
        }
        Spacer(Modifier.height(9.dp))
        listOf(Triple(Glyph.Speaker, "Sound", 0.62f), Triple(Glyph.Sun, "Light", 0.8f)).forEach { (g, name, v) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                NeonGlyph(g, Color.White.copy(alpha = 0.9f), Modifier.size(11.dp), plain = true)
                Spacer(Modifier.width(5.dp))
                BasicText(name, style = GuidePane.copy(fontSize = 9.5.sp))
            }
            Spacer(Modifier.height(3.dp))
            Canvas(Modifier.size(92.dp, 6.dp)) {
                drawRoundRect(Color.White.copy(alpha = 0.2f), cornerRadius = CornerRadius(size.height / 2))
                drawRoundRect(Color.White.copy(alpha = 0.92f), size = Size(size.width * v, size.height), cornerRadius = CornerRadius(size.height / 2))
            }
            Spacer(Modifier.height(8.dp))
        }
        Row(Modifier.clip(RoundedCornerShape(8.dp)).background(Color.White.copy(alpha = 0.12f)).width(92.dp).padding(horizontal = 7.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
            NeonGlyph(Glyph.Hourglass, Color.White.copy(alpha = 0.9f), Modifier.size(11.dp), plain = true)
            Spacer(Modifier.width(5.dp))
            BasicText("Sleep timer", style = GuidePane.copy(fontSize = 9.5.sp), maxLines = 1)
        }
    }
}

// ---- the whole of it in a few seconds ----

/** What the guide will make of Home, seen before it begins: another look, its way of moving, a widget or two, and what plays at rest. */
@Composable
internal fun GuideTrailer(profile: HomeProfile) {
    val t = rememberGuideClock(Unit, 1.2f)
    val n = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) { androidx.compose.runtime.snapshotFlow { floor(t.floatValue / TRAILER_PART) }.collect { n.floatValue = it } }
    val part = n.floatValue.toInt()
    val looks = listOf<String?>(null, "sakuratree", "aurora", "blocksunset")
    val look = looks[(part / 2) % looks.size]
    val some = remember { listOf(BoardItem("t-w", BoardKind.Weather), BoardItem("t-c", BoardKind.Countdown)) }
    val stage = part % 4
    Box(Modifier.fillMaxSize()) {
        Crossfade(look, animationSpec = tween(700), label = "TrailerLook") { l ->
            MiniHome(profile, if (part % 8 < 4) GuideMotion.Floating else GuideMotion.Playful, { MiniFocus.at(t.floatValue) }, widgets = if (stage >= 2) some else emptyList(), look = l)
        }
        val rest by animateFloatAsState(if (stage == 3) 1f else 0f, tween(600, easing = FastOutSlowInEasing), label = "TrailerRest")
        if (rest > 0f) Box(Modifier.fillMaxSize().graphicsLayer { alpha = rest }) { RestPictureOf(if (part % 8 < 4) com.lumera.app.dream.NeonDreamStyle.SKYLINE else com.lumera.app.dream.NeonDreamStyle.DRIVE, profile) }
    }
}

private const val TRAILER_PART = 3.8f
