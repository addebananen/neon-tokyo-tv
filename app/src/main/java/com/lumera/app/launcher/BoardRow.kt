package com.lumera.app.launcher

import android.util.Log
import android.view.KeyEvent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.lumera.app.launcher.glass.panesAt
import com.lumera.app.os.OsAccess
import com.lumera.app.os.OsSounds
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/*
 * Home's widgets on the box: four columns under the apps, laid out by BoardRules. Down from the
 * apps raises Home over them; OK does the widget's own thing; OK held opens its tools at the foot
 * of the screen, the focus staying on the widget, so everything it does shows on it at once.
 */

internal val BoardCell = 201.25.dp
internal val BoardGap = 15.dp
internal val BoardRowHeight = 84.dp
/** The board's own space over the screen's edge when it is up, and what its tools take of it. */
internal val BoardFoot = 30.dp
internal val BoardToolsRoom = 56.dp

internal fun boardDims(size: BoardSize): Pair<Dp, Dp> =
    (BoardCell * size.cols + BoardGap * (size.cols - 1)) to (BoardRowHeight * size.rows + BoardGap * (size.rows - 1))

/** How tall [rows] rows of it are. */
internal fun boardHeight(rows: Int): Dp = if (rows <= 0) 0.dp else BoardRowHeight * rows + BoardGap * (rows - 1)

/** A tile someone else draws (a guest's own card) asks this for what OK held does. */
internal val LocalTileHold = compositionLocalOf<(() -> Unit)?> { null }

/** What the arrows do while a widget's tools are up. */
internal enum class BoardTool { Undo, Move, Size, City, Lamp, Every, Clear, SetUp, Remove, Add, Sight }

/** A widget being changed: its tools, or on its way somewhere ([moving], from the order it had). */
internal data class BoardEdit(val id: String, val at: Int = 0, val moving: List<BoardItem>? = null)

/** The board's state, kept over Home's tabs: read by Home for how far it rises. */
internal class BoardUi {
    /** The focus is among the widgets. */
    var open by mutableStateOf(false)
    var edit by mutableStateOf<BoardEdit?>(null)
    var focused by mutableStateOf<String?>(null)
    /** Rows it has now, the plus's own among them. */
    var rows by mutableIntStateOf(0)
    var inSight by mutableStateOf(false)
    var places by mutableStateOf<List<BoardPlace>>(emptyList())
    var gallery by mutableStateOf(false)
    var setUp by mutableStateOf<String?>(null)
    /** A countdown on its way from the gallery: on the board once it is said and done. */
    var fresh by mutableStateOf<BoardItem?>(null)
    var panel by mutableStateOf<BoardPanel?>(null)
    /** What it was before the last Remove. */
    var before by mutableStateOf<List<BoardItem>?>(null)
    val up get() = open || edit != null || gallery || setUp != null || panel != null
    val requesters = HashMap<String, FocusRequester>()
    fun requester(id: String) = requesters.getOrPut(id) { FocusRequester() }
}

/** Widgets that wait out of sight show as their own small map at the foot, [on] while they do; [lit] is Home's own light. */
@Composable
internal fun BoardMapHint(places: List<BoardPlace>, on: Boolean, lit: () -> Float, modifier: Modifier) {
    // (read as it is drawn: in Home's own scope each step of its fade composed Home again as every
    // pane was on its way up; speed critic round 28)
    val hint = animateFloatAsState(if (on) 1f else 0f, tween(220), label = "BoardMap")
    val there by remember { androidx.compose.runtime.derivedStateOf { hint.value > 0.01f } }
    if (there) Column(modifier.graphicsLayer { alpha = 0.6f * hint.value * lit() }, horizontalAlignment = Alignment.CenterHorizontally) {
        BoardMap(places, cell = 14.dp, tall = 6.dp)
        // (and which way it is: h14 read the map alone as a stray pill)
        Canvas(Modifier.padding(top = 6.dp).size(13.dp, 6.dp)) {
            val p = Path().apply { moveTo(0f, 0f); lineTo(size.width / 2, size.height); lineTo(size.width, 0f) }
            drawPath(p, Color.White, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}

/** The tools of [item] (null: the plus), in their order. */
internal fun toolsOf(item: BoardItem?, items: List<BoardItem>, undo: Boolean, lamps: Int): List<BoardTool> = buildList {
    if (undo) add(BoardTool.Undo)
    if (item != null) {
        if (items.size > 1) add(BoardTool.Move)
        if (item.kind.sizes.size > 1) add(BoardTool.Size)
        when (item.kind) {
            BoardKind.City -> add(BoardTool.City)
            BoardKind.Lights -> if (item.size == BoardSize.Small && lamps > 1) add(BoardTool.Lamp)
            BoardKind.Photo -> add(BoardTool.Every)
            BoardKind.Countdown -> add(BoardTool.SetUp)
            BoardKind.Note -> add(BoardTool.Clear)
            else -> Unit
        }
        add(BoardTool.Remove)
    }
    add(BoardTool.Add)
    add(BoardTool.Sight)
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun HomeBoardRow(
    ui: BoardUi,
    profile: HomeProfile,
    watching: HomeWatching?,
    sea: Boolean,
    shape: RoundedCornerShape,
    onFocus: (String, Color) -> Unit
) {
    val context = LocalContext.current
    val version by HomeBoard.version.collectAsState()
    val today by HomeToday.version.collectAsState()
    val setup = remember(version, today, profile.id) { HomeBoard.get(context, profile.id) }
    // (what was chosen shows at once, before the store has said so)
    var items by remember(setup) { mutableStateOf(setup.items) }
    fun keep(next: List<BoardItem>, sight: Boolean = setup.inSight) {
        items = next
        HomeBoard.set(context, profile.id, BoardSetup(next, sight))
    }
    // A mode in use puts its own card first, by itself, for as long as it lasts (the bass)
    val guests = TodayExtra.cards.filter { !it.byChoice }.map { BoardItem("guest-${it.key}", BoardKind.Extra, opts = mapOf("key" to it.key)) }
    val known = TodayExtra.cards.map { it.key }
    val shown = remember(items, guests, known) {
        (guests + items.filter { it.kind != BoardKind.Extra || it.opts["key"] in known }).fold(emptyList<BoardItem>()) { kept, i -> if (BoardRules.fits(kept + i)) kept + i else kept }
    }
    val places = remember(shown) { BoardRules.lay(shown).orEmpty() }
    val plus = remember(shown) { BoardRules.free(shown) }
    val all = remember(places, plus) { if (plus == null) places else places + plus }
    val inSight = (setup.inSight || guests.isNotEmpty()) && shown.isNotEmpty()
    LaunchedEffect(all, inSight, places) {
        ui.places = places
        ui.inSight = inSight
        ui.rows = all.maxOfOrNull { it.foot } ?: 0
    }
    val open = ui.up
    val shownK by animateFloatAsState(if (open) 1f else 0f, tween(if (open) 240 else 180), label = "Board")

    val room = remember(profile, watching, sea, shown) {
        BoardRoom(
            profile, watching, sea, hockey = shown.any { it.kind == BoardKind.Hockey },
            change = { changed -> keep(items.map { if (it.id == changed.id) changed else it }) },
            open = { ui.panel = it }
        )
    }
    val editing = ui.edit
    val lampList = if (editing != null) TodayCache.allLights.ifEmpty { if (HomeToday.demo || HomeBoard.demo) TodayDemo.lights else emptyList() } else emptyList()
    val editItem = editing?.let { e -> shown.firstOrNull { it.id == e.id } }
    val tools = if (editing != null) toolsOf(editItem, items, ui.before != null, lampList.size) else emptyList()

    fun refuse() { editing?.let { HomeEdge.nudge(1, 0) } }
    fun done() {
        Log.i(TAG, "tools away")
        ui.edit = null
    }
    // (what was taken away can be put back for a while after its tools have gone too, h14)
    LaunchedEffect(ui.before, editing == null) {
        if (ui.before == null || editing != null) return@LaunchedEffect
        delay(12_000)
        ui.before = null
    }
    /** The dial [tool] turned one step: the widget itself shows it. */
    fun turn(tool: BoardTool, step: Int) {
        val item = editItem
        if (tool == BoardTool.Sight) { keep(items, !setup.inSight); return }
        if (item == null) return
        val next: BoardItem? = when (tool) {
            BoardTool.Size -> {
                val to = BoardRules.resized(items, item.id, step)
                if (to === items) refuse() else { keep(to); OsSounds.play(OsSounds.Kind.Move) }
                null
            }
            BoardTool.City -> item.with("city", BoardCity.entries.let { c -> c[Math.floorMod(BoardCity.of(item.opts["city"]).ordinal + step, c.size)] }.key)
            BoardTool.Lamp -> lampList.takeIf { it.isNotEmpty() }?.let { l -> item.with("lamp", l[Math.floorMod(l.indexOfFirst { it.key == item.opts["lamp"] } + step, l.size)].key) }
            BoardTool.Every -> item.with("every", if (item.opts["every"] == "hour") "day" else "hour")
            else -> null
        }
        if (next != null) { keep(items.map { if (it.id == item.id) next else it }); OsSounds.play(OsSounds.Kind.Move) }
    }
    fun press(tool: BoardTool) {
        val item = editItem
        Log.i(TAG, "tool $tool on ${item?.id}")
        when (tool) {
            BoardTool.Undo -> ui.before?.let { was ->
                val back = was.firstOrNull { w -> items.none { it.id == w.id } }
                keep(was)
                ui.before = null
                ui.edit = editing?.copy(id = back?.id ?: editing.id, at = 0)
            }
            BoardTool.Move -> ui.edit = editing?.copy(moving = items)
            // (OK on a dial turns it too, round and round)
            BoardTool.Size -> {
                val to = BoardRules.resized(items, item!!.id, 1).takeIf { it !== items } ?: run {
                    // (at its largest, or no room for larger: round to its smallest)
                    items.map { if (it.id == item.id) it.copy(size = it.kind.sizes.first()) else it }
                }
                keep(to)
            }
            BoardTool.City, BoardTool.Lamp, BoardTool.Every, BoardTool.Sight -> turn(tool, 1)
            BoardTool.Clear -> HomeNote.write(context, null, profile)
            BoardTool.SetUp -> { ui.setUp = item?.id; done() }
            BoardTool.Remove -> {
                val was = items
                val next = items.filter { it.id != item!!.id }
                val at = places.firstOrNull { it.id == item!!.id }
                keep(next)
                ui.before = was
                // The focus goes to what now stands where it stood
                val there = BoardRules.lay(next).orEmpty().firstOrNull { p -> at != null && p.covers(at.col, at.row) }?.id
                    ?: next.lastOrNull()?.id ?: BoardRules.PLUS
                ui.edit = BoardEdit(there, 0)
            }
            BoardTool.Add -> { ui.gallery = true; done() }
        }
    }

    // The widget being changed keeps the focus, also as another takes a removed one's place
    LaunchedEffect(editing?.id) {
        val id = editing?.id ?: return@LaunchedEffect
        if (ui.focused != id) for (n in 0 until 12) {
            withFrameNanos { }
            if (runCatching { ui.requester(id).requestFocus() }.isSuccess && ui.focused == id) break
        }
    }
    // Home left with the tools up (another app, a banner taking the focus): they go too
    LaunchedEffect(ui.open, editing) {
        if (ui.open || editing == null) return@LaunchedEffect
        delay(500)
        if (!ui.open) done()
    }

    val wasCol = remember { intArrayOf(-1) }
    val armed = remember { booleanArrayOf(false, false) }
    fun keys(native: KeyEvent, down: Boolean): Boolean {
        val code = native.keyCode
        val (dx, dy) = when (code) {
            KeyEvent.KEYCODE_DPAD_LEFT -> -1 to 0
            KeyEvent.KEYCODE_DPAD_RIGHT -> 1 to 0
            KeyEvent.KEYCODE_DPAD_UP -> 0 to -1
            KeyEvent.KEYCODE_DPAD_DOWN -> 0 to 1
            else -> 0 to 0
        }
        val arrow = dx != 0 || dy != 0
        val e = ui.edit
        if (e == null) {
            armed[1] = false
            if (!arrow || !down) return false
            val from = ui.focused ?: return false
            val next = BoardRules.next(all, from, dx, dy, if (dy != 0) wasCol[0] else -1) ?: return false
            if (dx != 0) wasCol[0] = -1 else if (wasCol[0] < 0) wasCol[0] = all.first { it.id == from }.col
            runCatching { ui.requester(next).requestFocus() }
            return true
        }
        val ok = code in BoardOk
        // (the OK that opened the tools is still held: its release belongs to the tile)
        if (!armed[1]) {
            if (ok && !down) armed[1] = true
            if (ok) return false
            armed[1] = true
        }
        val back = code == KeyEvent.KEYCODE_BACK
        if (e.moving != null) {
            when {
                arrow && down -> {
                    val to = BoardRules.moved(items, e.id, dx, dy)
                    if (to === items) HomeEdge.nudge(dx, dy) else { keep(to); OsSounds.play(OsSounds.Kind.Move) }
                }
                (ok || back) && down -> if (native.repeatCount == 0) armed[0] = true
                (ok || back) && armed[0] -> {
                    armed[0] = false
                    if (back) keep(e.moving)
                    Log.i(TAG, if (back) "put back" else "put down")
                    ui.edit = e.copy(moving = null)
                }
            }
            return true
        }
        when {
            arrow && down && dx != 0 -> {
                val to = e.at + dx
                if (to in tools.indices) { ui.edit = e.copy(at = to); OsSounds.play(OsSounds.Kind.Move) } else HomeEdge.nudge(dx, 0)
            }
            arrow && down -> tools.getOrNull(e.at)?.let { t -> if (t in Dials) turn(t, -dy) else HomeEdge.nudge(0, dy) }
            (ok || back) && down -> if (native.repeatCount == 0) armed[0] = true
            (ok || back) && armed[0] -> {
                armed[0] = false
                if (back) done() else tools.getOrNull(e.at)?.let { press(it) }
            }
        }
        // (the volume and the other keys go on as they always do)
        return arrow || ok || back
    }

    val rowsNow = all.maxOfOrNull { it.foot } ?: 0
    Box(
        Modifier
            .size(BoardCell * 4 + BoardGap * 3, boardHeight(rowsNow))
            .onPreviewKeyEvent { keys(it.nativeKeyEvent, it.type == KeyEventType.KeyDown) }
            .onFocusChanged {
                if (it.hasFocus && !ui.open) Log.i(TAG, "up, ${shown.joinToString { i -> "${i.id} ${i.size}" }}")
                ui.open = it.hasFocus
                if (!it.hasFocus) wasCol[0] = -1
            }
            // (Up from its first row goes to the apps; there is nothing past its other edges)
            .focusProperties { exit = { if (it == FocusDirection.Up || it == FocusDirection.Enter || it == FocusDirection.Exit) FocusRequester.Default else FocusRequester.Cancel } }
            .focusGroup()
    ) {
        shown.forEach { item ->
            val place = places.first { it.id == item.id }
            key(item.id) {
                BoardTile(
                    item, place, room, ui, shape,
                    // (at rest a large one stands as its wide self, and unfolds as Home rises)
                    folded = !open && inSight && place.row == 0 && item.size == BoardSize.Large,
                    alpha = { if (inSight && place.row == 0) 1f else shownK },
                    onFocus = onFocus,
                    onHold = {
                        if (ui.edit == null && !item.id.startsWith("guest-")) {
                            Log.i(TAG, "tools for ${item.id}")
                            armed[1] = false
                            armed[0] = false
                            // (what was just taken away waits one step to the left)
                            ui.edit = BoardEdit(item.id, if (ui.before != null) 1 else 0)
                        }
                    }
                )
            }
        }
        if (plus != null) key(BoardRules.PLUS) {
            PlusTile(plus, ui, shape, { shownK }, onFocus, onAdd = { ui.gallery = true }, onHold = { armed[1] = false; ui.edit = BoardEdit(BoardRules.PLUS, if (ui.before != null) 1 else 0) })
        }
    }

    BoardPages(ui, room, items, keep = { keep(it) })
}

private const val TAG = "HomeBoard"
private val BoardOk = setOf(KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER, KeyEvent.KEYCODE_BUTTON_A)
internal val Dials = setOf(BoardTool.Size, BoardTool.City, BoardTool.Lamp, BoardTool.Every, BoardTool.Sight)

/** Slides to its place on the board; where it first stands shows at once. */
@Composable
private fun placedAt(place: BoardPlace, moving: Boolean): () -> IntOffset {
    val density = LocalDensity.current
    val to = with(density) { Offset((BoardCell + BoardGap).toPx() * place.col, (BoardRowHeight + BoardGap).toPx() * place.row) }
    val at = remember { Animatable(to, Offset.VectorConverter) }
    LaunchedEffect(to) {
        if (at.value == to) return@LaunchedEffect
        if (OsAccess.still) at.snapTo(to) else at.animateTo(to, spring(dampingRatio = 0.82f, stiffness = if (moving) 520f else 340f))
    }
    return { IntOffset(at.value.x.roundToInt(), at.value.y.roundToInt()) }
}

@Composable
private fun BoxScope.BoardTile(
    item: BoardItem,
    place: BoardPlace,
    room: BoardRoom,
    ui: BoardUi,
    shape: RoundedCornerShape,
    folded: Boolean,
    alpha: () -> Float,
    onFocus: (String, Color) -> Unit,
    onHold: () -> Unit
) {
    val edit = ui.edit
    val mine = edit?.id == item.id
    val at = placedAt(place, mine)
    val size = if (folded) BoardSize.Wide else item.size
    val (w, h) = boardDims(size)
    val width by animateDpAsState(w, spring(dampingRatio = 0.86f, stiffness = 380f), label = "BoardWidth")
    val height by animateDpAsState(h, spring(dampingRatio = 0.86f, stiffness = 380f), label = "BoardHeight")
    // (the one in the hand passes over the others)
    val place0 = Modifier.zIndex(if (mine) 1f else 0f).offset { at() }.panesAt(alpha).graphicsLayer { this.alpha = alpha() }
    if (item.kind == BoardKind.Extra) {
        val card = TodayExtra.cards.firstOrNull { it.key == item.opts["key"] } ?: return
        Box(
            place0
                .graphicsLayer { if (edit != null && !mine) this.alpha = 0.45f }
                .focusRequester(ui.requester(item.id))
                .onFocusChanged { if (it.hasFocus) { ui.focused = item.id; onFocus(card.title, Color.White) } }
                .focusGroup()
        ) {
            CompositionLocalProvider(LocalTileHold provides onHold) { card.content(Modifier.width(w).height(h)) }
        }
        return
    }
    val fact = boardFact(item, room)
    NeonTile(
        width = width, height = height, shape = shape, color = fact.color,
        modifier = place0,
        onClick = { if (ui.edit == null) { Log.i(TAG, "OK on ${item.id}"); fact.act() } },
        onLongClick = onHold,
        focusRequester = ui.requester(item.id),
        onFocus = { ui.focused = item.id; onFocus(fact.label, fact.color) },
        lift = if (edit == null) Lift.None else if (!mine) Lift.Other else if (edit.moving != null) Lift.Lifted else Lift.None,
        onGlass = { BoardFold(size, shape, item.kind == BoardKind.Photo) { s -> fact.under?.invoke(this, s) } }
    ) { focused ->
        BoardFold(size, shape, item.kind == BoardKind.Photo) { s -> fact.face(this, s, focused && ui.edit == null) }
        if (fact.whole) Box(Modifier.fillMaxSize().border(1.dp, Color.White.copy(alpha = 0.22f), shape))
    }
}

/**
 * What a widget shows, drawn whole at each size it takes: the last one melts into the next as the tile grows.
 * A picture ([flows]) needs no melting: it is the same one, and its frame opens round it.
 */
@Composable
internal fun BoardFold(size: BoardSize, shape: RoundedCornerShape, flows: Boolean = false, content: @Composable BoxScope.(BoardSize) -> Unit) {
    Box(Modifier.fillMaxSize().clip(shape)) {
        if (flows) { content(size); return@Box }
        AnimatedContent(
            size, transitionSpec = { fadeIn(tween(200, delayMillis = 40)) togetherWith fadeOut(tween(120)) using null },
            contentAlignment = Alignment.TopStart, label = "BoardSize"
        ) { s ->
            val (w, h) = boardDims(s)
            Box(Modifier.wrapContentSize(Alignment.TopStart, unbounded = true).size(w, h)) { content(s) }
        }
    }
}

@Composable
private fun PlusTile(place: BoardPlace, ui: BoardUi, shape: RoundedCornerShape, alpha: () -> Float, onFocus: (String, Color) -> Unit, onAdd: () -> Unit, onHold: () -> Unit) {
    val at = placedAt(place, false)
    val (w, h) = boardDims(BoardSize.Small)
    val edit = ui.edit
    NeonTile(
        width = w, height = h, shape = shape, color = Color(0xFF9FC4FF),
        modifier = Modifier.offset { at() }.panesAt(alpha).graphicsLayer { this.alpha = alpha() * (if (ui.focused == BoardRules.PLUS) 1f else 0.62f) },
        onClick = { if (ui.edit == null) onAdd() },
        onLongClick = onHold,
        focusRequester = ui.requester(BoardRules.PLUS),
        onFocus = { ui.focused = BoardRules.PLUS; onFocus("Add a widget", Color(0xFF9FC4FF)) },
        lift = if (edit == null || edit.id == BoardRules.PLUS) Lift.None else Lift.Other
    ) {
        Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
            Canvas(Modifier.size(18.dp)) {
                val c = Color.White.copy(alpha = 0.9f)
                drawLine(c, Offset(size.width / 2, 0f), Offset(size.width / 2, size.height), 2.2.dp.toPx(), StrokeCap.Round)
                drawLine(c, Offset(0f, size.height / 2), Offset(size.width, size.height / 2), 2.2.dp.toPx(), StrokeCap.Round)
            }
            Spacer(Modifier.width(11.dp))
            BoardWords("Add a widget", 15f, bold = true)
        }
    }
}

// ---- The tools at the foot ----

/** The words of [tool] for [item]: its name, and what a dial stands at. */
private fun toolWords(tool: BoardTool, item: BoardItem?, inSight: Boolean, lamps: List<HomeLight>): Pair<String, String?> = when (tool) {
    BoardTool.Undo -> "Put it back" to null
    BoardTool.Move -> "Move" to null
    BoardTool.Size -> "Size" to item?.size?.title
    BoardTool.City -> "City" to BoardCity.of(item?.opts?.get("city")).title
    BoardTool.Lamp -> "Lamp" to (lamps.firstOrNull { it.key == item?.opts?.get("lamp") } ?: lamps.firstOrNull())?.name
    BoardTool.Every -> "New photo" to if (item?.opts?.get("every") == "hour") "Every hour" else "Every day"
    BoardTool.Clear -> "Clear" to null
    BoardTool.SetUp -> "Set it up" to null
    BoardTool.Remove -> "Remove" to null
    BoardTool.Add -> "Add a widget" to null
    BoardTool.Sight -> "Widgets" to if (inSight) "Always shown" else "Shown after Down"
}

/** The tools of the widget being changed, in a line at the foot of the screen; drawn by Home over everything. */
@Composable
internal fun BoardTools(ui: BoardUi, profile: HomeProfile, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val edit = ui.edit
    val k by animateFloatAsState(if (edit != null) 1f else 0f, tween(if (edit != null) 200 else 140), label = "BoardTools")
    val last = remember { mutableStateOf<BoardEdit?>(null) }
    if (edit != null) last.value = edit
    if (k <= 0.01f && edit == null) return
    val e = last.value ?: return
    val version by HomeBoard.version.collectAsState()
    val setup = remember(version, profile.id) { HomeBoard.get(context, profile.id) }
    val item = setup.items.firstOrNull { it.id == e.id }
    val lamps = TodayCache.allLights.ifEmpty { if (HomeToday.demo || HomeBoard.demo) TodayDemo.lights else emptyList() }
    val tools = toolsOf(item, setup.items, ui.before != null, lamps.size)
    Box(modifier.graphicsLayer { alpha = k; translationY = (1f - k) * 12.dp.toPx() }) {
        AnimatedContent(e.moving != null, transitionSpec = { fadeIn(tween(160)) togetherWith fadeOut(tween(100)) using null }, contentAlignment = Alignment.Center, label = "BoardToolLine") { moving ->
            if (moving) Row(horizontalArrangement = Arrangement.spacedBy(24.dp), verticalAlignment = Alignment.CenterVertically, modifier = Modifier.height(36.dp)) {
                SheetHint("\u25C0 \u25B6 \u25B2 \u25BC", "Move")
                SheetHint("OK", "Put down")
                SheetHint("Back", "Cancel")
            } else Row(
                Modifier.clip(RoundedCornerShape(50)).background(ToolsGlass).border(1.dp, ToolsRim, RoundedCornerShape(50)).padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically
            ) {
                tools.forEachIndexed { i, tool ->
                    // (what follows is about the whole board, not this widget: h14 read one line of both)
                    if (tool == BoardTool.Add && i > 0) Box(Modifier.padding(horizontal = 6.dp).size(1.dp, 18.dp).background(Color.White.copy(alpha = 0.24f)))
                    val on by animateFloatAsState(if (i == e.at.coerceIn(tools.indices)) 1f else 0f, tween(120), label = "BoardTool")
                    val (name, value) = toolWords(tool, item, setup.inSight, lamps)
                    val ink = androidx.compose.ui.graphics.lerp(Color.White, Color(0xFF0A1530), on)
                    Row(
                        Modifier.clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.94f * on)).padding(horizontal = 14.dp).height(32.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        BoardWords(name, 14f, color = ink, alpha = if (value == null) 0.86f + 0.14f * on else 0.66f, bold = value == null)
                        if (value != null) {
                            Spacer(Modifier.width(7.dp))
                            BoardWords(value, 14f, color = ink, bold = true)
                            Spacer(Modifier.width(6.dp))
                            DialMark(ink.copy(alpha = 0.35f + 0.5f * on))
                        }
                    }
                }
            }
        }
    }
}

/** The tools' own night glass, lit from above as the Control Center's is. */
private val ToolsGlass = Brush.verticalGradient(listOf(Color(0xE62B4474), Color(0xE6142648)))
private val ToolsRim = Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.34f), Color.White.copy(alpha = 0.1f)))

/** Two small arrows, up and down: this turns. */
@Composable
internal fun DialMark(color: Color, modifier: Modifier = Modifier) = Canvas(modifier.size(8.dp, 15.dp)) {
    val line = Stroke(1.6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
    val w = size.width
    val h = size.height
    drawPath(Path().apply { moveTo(w * 0.1f, h * 0.36f); lineTo(w * 0.5f, h * 0.12f); lineTo(w * 0.9f, h * 0.36f) }, color, style = line)
    drawPath(Path().apply { moveTo(w * 0.1f, h * 0.64f); lineTo(w * 0.5f, h * 0.88f); lineTo(w * 0.9f, h * 0.64f) }, color, style = line)
}

/**
 * The board drawn small, each widget a pane: at the foot of a Home whose widgets wait out of sight,
 * so it shows there is something under it and what it looks like; and in the gallery, where the new
 * one lands ([lit]).
 */
@Composable
internal fun BoardMap(places: List<BoardPlace>, modifier: Modifier = Modifier, lit: String? = null, cell: Dp = 13.dp, tall: Dp = 5.dp, gap: Dp = 2.dp, rows: Int? = null) {
    val n = rows ?: (places.maxOfOrNull { it.foot } ?: return)
    // (at the foot only as wide as what stands on it, so it is in the middle: h14)
    val cols = if (rows != null) 4 else places.maxOfOrNull { it.right } ?: 4
    Canvas(modifier.size(cell * cols + gap * (cols - 1), tall * n + gap * (n - 1))) {
        val r = CornerRadius(1.8.dp.toPx())
        if (rows != null) for (row in 0 until n) for (col in 0..3) if (places.none { it.covers(col, row) })
            drawRoundRect(Color.White.copy(alpha = 0.08f), Offset((cell + gap).toPx() * col, (tall + gap).toPx() * row), Size(cell.toPx(), tall.toPx()), r)
        places.forEach { p ->
            drawRoundRect(
                if (p.id == lit) BoardWarm else Color.White.copy(alpha = if (lit != null) 0.34f else 0.8f),
                Offset((cell + gap).toPx() * p.col, (tall + gap).toPx() * p.row),
                Size(cell.toPx() * p.size.cols + gap.toPx() * (p.size.cols - 1), tall.toPx() * p.size.rows + gap.toPx() * (p.size.rows - 1)), r
            )
        }
    }
}
