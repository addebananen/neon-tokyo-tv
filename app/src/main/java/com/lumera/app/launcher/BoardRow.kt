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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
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
import androidx.compose.ui.geometry.Rect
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
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onPlaced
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
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import androidx.lifecycle.repeatOnLifecycle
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

/** How tall the plus is on a row of its own. */
internal val PlusLow = 44.dp

/** An answer just given: whom it went to and what it said. */
internal data class BoardSaid(val to: HomeProfile, val words: String)

/** Where this stands in the whole window, in shares of it. */
internal fun LayoutCoordinates?.whole(): Rect? = this?.takeIf { it.isAttached }?.let { c ->
    val root = c.findRootCoordinates().size
    if (root.width == 0 || root.height == 0) return@let null
    val r = c.boundsInRoot()
    if (r.isEmpty) null else Rect(r.left / root.width, r.top / root.height, r.right / root.width, r.bottom / root.height)
}

/** How tall [rows] rows of it are. */
internal fun boardHeight(rows: Int): Dp = if (rows <= 0) 0.dp else BoardRowHeight * rows + BoardGap * (rows - 1)

/** A tile someone else draws (a guest's own card) asks this for what OK held does. */
internal val LocalTileHold = compositionLocalOf<(() -> Unit)?> { null }

/** How wide the place is that a guest's card has on the board: it fills it, so no hole stands beside it (round 66). */
internal val LocalCardWidth = compositionLocalOf<Dp?> { null }

/** What the arrows do while a widget's tools are up. */
internal enum class BoardTool { Undo, Move, Size, City, Who, Lamp, Every, For, Clear, SetUp, Remove, Add, Anew, Sight }

/** A widget being changed: its tools, or on its way somewhere ([moving], from the order it had). */
internal data class BoardEdit(val id: String, val at: Int = 0, val moving: List<BoardItem>? = null)

/**
 * The board's state, kept over Home's tabs. What stands on it is worked out here and nowhere else:
 * the row that draws the widgets and the Home that makes room for them read one answer in one
 * frame (round 64: two rows of cards and the small map lay on top of each other for a moment,
 * as Home heard of a change a frame after the row).
 */
internal class BoardUi {
    /** The person's own board, changed at the press. */
    var setup by mutableStateOf(BoardSetup(emptyList()))
    /** A note that waits for this person ([HomeNote]): it stands first until it is read. */
    var mail by mutableStateOf(false)
    /** The focus is among the widgets. */
    var open by mutableStateOf(false)
    var edit by mutableStateOf<BoardEdit?>(null)
    var focused by mutableStateOf<String?>(null)
    var gallery by mutableStateOf(false)
    var setUp by mutableStateOf<String?>(null)
    /** A countdown on its way from the gallery: on the board once it is said and done. */
    var fresh by mutableStateOf<BoardItem?>(null)
    var panel by mutableStateOf<BoardPanel?>(null)
    /** What it was before the last Remove. */
    var before by mutableStateOf<List<BoardItem>?>(null)
    /** That was the whole of it, made anew: kept longer than one widget is. */
    var anew by mutableStateOf(false)
    val up get() = open || edit != null || gallery || setUp != null || panel != null

    // (a mode in use puts its own card first, by itself, for as long as it lasts: the bass)
    private val guests by derivedStateOf {
        (if (mail || said != null) listOf(BoardItem(MAIL, BoardKind.Note)) else emptyList()) +
            TodayExtra.cards.filter { !it.byChoice }.map { BoardItem("guest-${it.key}", BoardKind.Extra, opts = mapOf("key" to it.key)) }
    }
    /** What is drawn: the guests, then the person's own as far as there is room. */
    val shown: List<BoardItem> by derivedStateOf {
        val known = TodayExtra.cards.map { it.key }
        (guests + setup.items.filter { (it.kind != BoardKind.Extra || it.opts["key"] in known) && !((mail || said != null) && it.kind == BoardKind.Note) })
            .fold(emptyList<BoardItem>()) { kept, i -> if (BoardRules.fits(kept + i)) kept + i else kept }
    }
    val places: List<BoardPlace> by derivedStateOf { BoardRules.lay(shown).orEmpty() }
    val plus: BoardPlace? by derivedStateOf { BoardRules.free(shown) }
    val all: List<BoardPlace> by derivedStateOf { places + listOfNotNull(plus) }
    /** Rows it has now, the plus's own among them. */
    val rows: Int by derivedStateOf { all.maxOfOrNull { it.foot } ?: 0 }
    val inSight: Boolean by derivedStateOf { (setup.inSight || guests.isNotEmpty()) && shown.isNotEmpty() }
    /** It is there, under the screen's edge. */
    val waits: Boolean by derivedStateOf { !inSight && shown.isNotEmpty() }
    /** The plus has a row to itself: it is a low line there ([PlusLow]), and the board so much shorter. */
    val plusLow: Boolean by derivedStateOf { plus.let { p -> p != null && p.row > 0 && places.all { it.foot <= p.row } } }
    /** How tall it stands. */
    val tall: Dp by derivedStateOf { if (plusLow) boardHeight(rows - 1) + BoardGap + PlusLow else boardHeight(rows) }

    /** Where on the screen (in shares of it) the widget stands whose page is open: the page grows out of it and goes back into it. */
    var from by mutableStateOf<Rect?>(null)
    /** The same, while the page goes back into it. */
    var goes by mutableStateOf<Rect?>(null)
    /** What the note's place says for a moment once it is answered. */
    var said by mutableStateOf<BoardSaid?>(null)

    val requesters = HashMap<String, FocusRequester>()
    fun requester(id: String) = requesters.getOrPut(id) { FocusRequester() }

    companion object { const val MAIL = "guest-note" }
}

/** Keeps [ui] with [profile]'s board: there in Home's first frame, and after that whenever it changes elsewhere. */
@Composable
internal fun BoardFollows(ui: BoardUi, profile: HomeProfile) {
    val context = LocalContext.current
    remember(profile.id) { ui.setup = HomeBoard.get(context, profile.id); ui.mail = HomeNote.waits(context, profile.id); ui }
    LaunchedEffect(profile.id) {
        launch { HomeBoard.version.collect { ui.setup = HomeBoard.get(context, profile.id) } }
        launch { HomeToday.version.collect { if (HomeBoard.untouched(context, profile.id)) ui.setup = HomeBoard.get(context, profile.id) } }
        launch { HomeNote.version.collect { ui.mail = HomeNote.waits(context, profile.id) } }
    }
    // (a board nobody has touched follows the hour, seen again after a while away: never under the eyes)
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(profile.id, lifecycle) {
        lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.STARTED) {
            if (!ui.up && HomeBoard.untouched(context, profile.id)) ui.setup = HomeBoard.get(context, profile.id)
            // (and once the weeks say what somebody does here, it is theirs from the next time on)
            delay(6_000)
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { com.lumera.app.album.AlbumStore.load(context); HomeBoard.settle(context, profile.id) }
        }
    }
}

/** Widgets that wait out of sight show as their own small map at the foot, [on] while they do; [lit] is Home's own light. */
@Composable
internal fun BoardMapHint(ui: BoardUi, on: Boolean, lit: () -> Float, modifier: Modifier) {
    // (read as it is drawn: in Home's own scope each step of its fade composed Home again as every
    // pane was on its way up; speed critic round 28)
    // (gone at once when the widgets themselves come into sight: they stand where it stood, round 64)
    if (ui.inSight) return
    val hint = animateFloatAsState(if (on) 1f else 0f, if (on) tween(220, delayMillis = 170) else tween(120), label = "BoardMap")
    val there by remember { derivedStateOf { hint.value > 0.01f } }
    if (there) Column(modifier.graphicsLayer { alpha = 0.6f * hint.value * lit() }, horizontalAlignment = Alignment.CenterHorizontally) {
        BoardMap(ui.places, cell = 14.dp, tall = 6.dp)
        // (and which way it is: h14 read the map alone as a stray pill)
        Canvas(Modifier.padding(top = 6.dp).size(13.dp, 6.dp)) {
            val p = Path().apply { moveTo(0f, 0f); lineTo(size.width / 2, size.height); lineTo(size.width, 0f) }
            drawPath(p, Color.White, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}

/** The tools of [item] (null: the plus), in their order. */
internal fun toolsOf(item: BoardItem?, items: List<BoardItem>, undo: Boolean, lamps: Int, people: Int = 1): List<BoardTool> = buildList {
    if (undo) add(BoardTool.Undo)
    if (item != null) {
        if (items.size > 1) add(BoardTool.Move)
        if (item.kind.sizes.size > 1) add(BoardTool.Size)
        when (item.kind) {
            BoardKind.City -> { add(BoardTool.City); add(BoardTool.Who) }
            BoardKind.Lights -> if (item.size == BoardSize.Small && lamps > 1) add(BoardTool.Lamp)
            BoardKind.Photo -> add(BoardTool.Every)
            BoardKind.Countdown -> add(BoardTool.SetUp)
            BoardKind.Note -> { if (people > 1) add(BoardTool.For); add(BoardTool.Clear) }
            else -> Unit
        }
        add(BoardTool.Remove)
    }
    add(BoardTool.Add)
    if (item == null) add(BoardTool.Anew)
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
    val setup = ui.setup
    val items = setup.items
    // (what was chosen shows at once, before the store has said so)
    fun keep(next: List<BoardItem>, sight: Boolean = setup.inSight) {
        ui.setup = BoardSetup(next, sight)
        HomeBoard.set(context, profile.id, ui.setup)
    }
    val shown = ui.shown
    val places = ui.places
    val plus = ui.plus
    val all = ui.all
    val inSight = ui.inSight
    val open = ui.up
    val shownK by animateFloatAsState(if (open) 1f else 0f, tween(if (open) 240 else 180), label = "Board")
    // (kept in sight from now on, or a guest's card come by itself: the first row comes up out of the dark)
    val sightK by animateFloatAsState(if (inSight) 1f else 0f, tween(if (inSight) 260 else 160), label = "BoardSight")

    val room = remember(profile, watching, sea, shown, ui.said) {
        BoardRoom(
            profile, watching, sea, hockey = shown.any { it.kind == BoardKind.Hockey }, said = ui.said,
            change = { changed -> keep(items.map { if (it.id == changed.id) changed else it }) },
            open = { ui.panel = it }
        )
    }
    val editing = ui.edit
    val lampList = if (editing != null) TodayCache.allLights.ifEmpty { if (HomeToday.demo || HomeBoard.demo) TodayDemo.lights else emptyList() } else emptyList()
    val editItem = editing?.let { e -> shown.firstOrNull { it.id == e.id } }
    val people = if (editing != null) HomeProfiles.get(context).profiles.value else emptyList()
    val tools = if (editing != null) toolsOf(editItem, items, ui.before != null, lampList.size, people.size) else emptyList()

    fun refuse() { editing?.let { HomeEdge.nudge(1, 0) } }
    fun done() {
        Log.i(TAG, "tools away")
        ui.edit = null
    }
    // (what was taken away can be put back for a while after its tools have gone too, h14)
    LaunchedEffect(ui.before, editing == null) {
        if (ui.before == null || editing != null) return@LaunchedEffect
        delay(if (ui.anew) 90_000L else 12_000L)
        ui.before = null
        ui.anew = false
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
            BoardTool.City -> item.also { HomeCalls.drop(context, HomeCalls.keyOf(profile.id, it.id)) }.with("city", BoardCity.entries.let { c -> c[Math.floorMod(BoardCity.of(item.opts["city"]).ordinal + step, c.size)] }.key)
            BoardTool.Lamp -> lampList.takeIf { it.isNotEmpty() }?.let { l -> item.with("lamp", l[Math.floorMod(l.indexOfFirst { it.key == item.opts["lamp"] } + step, l.size)].key) }
            BoardTool.For -> {
                HomeNote.turn(context, people.map { it.id } - profile.id, step)
                OsSounds.play(OsSounds.Kind.Move)
                null
            }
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
                ui.anew = false
                ui.edit = editing?.copy(id = back?.id ?: editing.id.takeIf { id -> was.any { it.id == id } } ?: was.firstOrNull()?.id ?: BoardRules.PLUS, at = 0)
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
            BoardTool.City, BoardTool.Lamp, BoardTool.Every, BoardTool.For, BoardTool.Sight -> turn(tool, 1)
            BoardTool.Who -> { ui.from = null; ui.panel = BoardPanel.Who(item!!.id); done() }
            BoardTool.Clear -> HomeNote.write(context, null, profile)
            BoardTool.SetUp -> { ui.setUp = item?.id; done() }
            BoardTool.Remove -> {
                val was = items
                val next = items.filter { it.id != item!!.id }
                val at = places.firstOrNull { it.id == item!!.id }
                keep(next)
                ui.before = was
                ui.anew = false
                if (item!!.kind == BoardKind.City) HomeCalls.drop(context, HomeCalls.keyOf(profile.id, item.id))
                // The focus goes to what now stands where it stood
                val there = BoardRules.lay(next).orEmpty().firstOrNull { p -> at != null && p.covers(at.col, at.row) }?.id
                    ?: next.lastOrNull()?.id ?: BoardRules.PLUS
                ui.edit = BoardEdit(there, 0)
            }
            BoardTool.Add -> { ui.from = null; ui.gallery = true; done() }
            BoardTool.Anew -> { ui.from = null; ui.panel = BoardPanel.Start; done() }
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

    val spots = remember { BoardSpots() }
    // (an answer given is said where the note was, and then the widgets close up)
    LaunchedEffect(ui.said) { if (ui.said != null) { delay(if (HomeBoard.demo) 24_000 else 3_600); ui.said = null } }
    // What has just gone, still where it stood while it fades
    val was = remember { arrayOf(shown.zip(places)) }
    // (one that goes to another row is out of the way before the others slide to where it stood)
    val hops = remember(shown, places) { was[0].any { (i, p) -> places.any { it.id == i.id && it.row != p.row } } }
    var leaving by remember(shown) {
        mutableStateOf(was[0].filter { (i, _) -> shown.none { it.id == i.id } }).also { was[0] = shown.zip(places) }
    }
    LaunchedEffect(leaving) { if (leaving.isNotEmpty()) { delay(240); leaving = emptyList() } }
    // (one that went by itself, a note once it is read, hands the focus to what takes its place)
    LaunchedEffect(shown) {
        val id = ui.focused ?: return@LaunchedEffect
        if (!ui.open || ui.edit != null || id == BoardRules.PLUS || shown.any { it.id == id }) return@LaunchedEffect
        val to = (places.firstOrNull { it.covers(0, 0) } ?: all.firstOrNull())?.id ?: return@LaunchedEffect
        withFrameNanos { }
        runCatching { ui.requester(to).requestFocus() }
    }
    // (what was here from the start is just there; what comes later comes in)
    val settled = remember { booleanArrayOf(false) }
    LaunchedEffect(Unit) { settled[0] = true }
    // (the plus stands where another widget is going: it is let out first, none slides over its words, h16)
    val plusWas = remember { arrayOf(plus) }
    val clears = remember(shown, plus) { (plusWas[0]?.let { p -> p != plus && places.any { it.covers(p.col, p.row) } } == true).also { plusWas[0] = plus } }
    Box(
        Modifier
            .size(BoardCell * 4 + BoardGap * 3, ui.tall)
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
        (shown.zip(places) + leaving).forEach { (item, place) ->
            val goes = leaving.any { it.first.id == item.id }
            key(item.id) {
                BoardTile(
                    item, place, room, ui, shape,
                    // (at rest a large one stands as its wide self, and unfolds as Home rises)
                    folded = !open && inSight && place.row == 0 && item.size == BoardSize.Large,
                    alpha = { if (place.row == 0) maxOf(sightK, shownK) else shownK },
                    comesIn = settled[0], goes = goes, spots = spots, after = if (leaving.isNotEmpty() || hops || clears) 90L else 0L,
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
            // (one press, one thing: on a board nobody had touched it had another name and asked three questions,
            // round 70. They wait in the gallery now, a hold away, and among this tile's own tools)
            val new = remember(setup) { HomeBoard.untouched(context, profile.id) }
            // (one that changed by itself says why, where it is changed again: h17)
            val lived = remember(setup) { new && HomeBoard.fromWeek(context, profile.id) }
            PlusTile(plus, ui, shape, "Add a widget", if (lived) "These came from your week" else null, { shownK }, onFocus, spots, late = settled[0], onAdd = { ui.gallery = true }, onHold = { armed[1] = false; ui.edit = BoardEdit(BoardRules.PLUS, if (ui.before != null) 1 else 0) })
        }
    }

    BoardPages(ui, room, items, keep = { keep(it) })
}

private const val TAG = "HomeBoard"
private val BoardOk = setOf(KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER, KeyEvent.KEYCODE_BUTTON_A)
internal val Dials = setOf(BoardTool.Size, BoardTool.City, BoardTool.Lamp, BoardTool.Every, BoardTool.For, BoardTool.Sight)

/** Where a tile stands just now, and how much of it is there ([placedAt]). */
private class Placed(val at: () -> IntOffset, val there: () -> Float)

/**
 * Where every tile is drawn just now. One that comes in, or comes back in another row, waits here
 * until nothing of anybody else is left where it goes: by what is seen, never by a time guessed at
 * (round 66: on a slow frame a note came in over the evening that was still on its way aside, two
 * texts in one tile).
 */
internal class BoardSpots {
    private class Spot(val at: () -> IntOffset, val size: () -> Pair<Float, Float>, val light: () -> Float)
    private val all = androidx.compose.runtime.mutableStateMapOf<String, Spot>()

    fun put(id: String, at: () -> IntOffset, size: () -> Pair<Float, Float>, light: () -> Float) { all[id] = Spot(at, size, light) }
    fun drop(id: String) { all.remove(id) }

    private fun clear(id: String, x: Float, y: Float, w: Float, h: Float): Boolean = all.none { (other, s) ->
        if (other == id || s.light() <= 0.03f) return@none false
        val o = s.at()
        val (ow, oh) = s.size()
        apart(x, w, o.x.toFloat(), ow) < 0f && apart(y, h, o.y.toFloat(), oh) < 0f
    }

    /** Until [id] can stand at [x], [y], [w] by [h]; never longer than most of a second. */
    suspend fun await(id: String, x: Float, y: Float, w: Float, h: Float) {
        kotlinx.coroutines.withTimeoutOrNull(900L) { androidx.compose.runtime.snapshotFlow { clear(id, x, y, w, h) }.first { it } }
    }

    companion object {
        /** How far apart two stretches are; below nought they lie over each other (by more than a hair). */
        fun apart(a: Float, al: Float, b: Float, bl: Float): Float = maxOf(b - (a + al), a - (b + bl)) + 6f
    }
}

/**
 * To its place on the board; where it first stands shows at once. Along its own row it slides; to
 * another it goes out where it stood and comes in where it stands (unless it is the one in the
 * hand, or [hops] always): sliding, three panes one sees through crossed with their words over each
 * other as one took more room (critic h15).
 */
@Composable
private fun placedAt(place: BoardPlace, moving: Boolean, after: Long = 0L, hops: Boolean = false, late: Boolean = false, aside: Dp = 0.dp, clear: suspend (Offset) -> Unit = {}): Placed {
    val density = LocalDensity.current
    val to = with(density) { Offset((BoardCell + BoardGap).toPx() * place.col + aside.toPx(), (BoardRowHeight + BoardGap).toPx() * place.row) }
    val at = remember { Animatable(to, Offset.VectorConverter) }
    // ([late]: it comes in where another may still be on its way out)
    val there = remember { Animatable(if (late && !OsAccess.still) 0f else 1f) }
    LaunchedEffect(to) {
        if (at.value == to) { if (late && there.value == 0f) clear(to); if (there.value < 1f) there.animateTo(1f, tween(120)); return@LaunchedEffect }
        if (OsAccess.still) { at.snapTo(to); there.snapTo(1f); return@LaunchedEffect }
        if (!moving && (hops || at.targetValue.y != to.y)) {
            there.animateTo(0f, tween(80))
            at.snapTo(to)
            // (until the last of the others has gone from where it goes)
            clear(to)
            there.animateTo(1f, tween(160))
            return@LaunchedEffect
        }
        launch { there.animateTo(1f, tween(120)) }
        if (after > 0L) delay(after)
        at.animateTo(to, spring(dampingRatio = 0.82f, stiffness = if (moving) 520f else 340f))
    }
    return remember { Placed({ IntOffset(at.value.x.roundToInt(), at.value.y.roundToInt()) }, { there.value }) }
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
    spots: BoardSpots,
    comesIn: Boolean,
    goes: Boolean,
    after: Long,
    onFocus: (String, Color) -> Unit,
    onHold: () -> Unit
) {
    val edit = ui.edit
    val mine = edit?.id == item.id
    // (the others close up once what went is gone, so none passes over its words)
    val density = LocalDensity.current
    val size = if (folded) BoardSize.Wide else item.size
    val (w, h) = boardDims(size)
    val wide = with(density) { w.toPx() }
    val tall = with(density) { h.toPx() }
    val takes by rememberUpdatedState(wide to tall)
    val placed = placedAt(place, mine, after) { spots.await(item.id, it.x, it.y, takes.first, takes.second) }
    // One put up while the board stands comes in once the others have stepped aside for it
    val here = remember { Animatable(if (comesIn && !OsAccess.still) 0f else 1f) }
    LaunchedEffect(goes) {
        val to = if (goes) 0f else 1f
        if (here.value == to) return@LaunchedEffect
        if (OsAccess.still) { here.snapTo(to); return@LaunchedEffect }
        // (the others see where this one is going in the frame it comes, and step aside first)
        if (!goes) { withFrameNanos { }; placed.at().let { spots.await(item.id, it.x.toFloat(), it.y.toFloat(), takes.first, takes.second) } }
        here.animateTo(to, tween(if (goes) 120 else 240))
    }
    DisposableEffect(item.id) {
        spots.put(item.id, placed.at, { takes }) { here.value * placed.there() }
        onDispose { spots.drop(item.id) }
    }
    fun light() = alpha() * here.value * placed.there()
    val width by animateDpAsState(w, spring(dampingRatio = 0.86f, stiffness = 380f), label = "BoardWidth")
    val height by animateDpAsState(h, spring(dampingRatio = 0.86f, stiffness = 380f), label = "BoardHeight")
    // (the one in the hand passes over the others)
    val place0 = Modifier.zIndex(if (mine) 1f else if (goes) -1f else 0f).offset { placed.at() }.panesAt { light() }.graphicsLayer {
        this.alpha = light()
        // (cut to its own round corners as it fades: the layer it fades in has square ones)
        if (goes) { this.shape = shape; clip = true }
        scaleX = 0.94f + 0.06f * here.value
        scaleY = scaleX
    }
    if (item.kind == BoardKind.Extra) {
        val card = TodayExtra.cards.firstOrNull { it.key == item.opts["key"] } ?: return
        Box(
            place0
                .graphicsLayer { if (edit != null && !mine) this.alpha = 0.45f }
                .focusRequester(ui.requester(item.id))
                .onFocusChanged { if (it.hasFocus) { ui.focused = item.id; onFocus(card.title, Color.White) } }
                .focusGroup()
        ) {
            CompositionLocalProvider(LocalTileHold provides onHold, LocalCardWidth provides w) { card.content(Modifier.width(w).height(h)) }
        }
        return
    }
    val fact = boardFact(item, room)
    val coords = remember { arrayOfNulls<LayoutCoordinates>(1) }
    NeonTile(
        width = width, height = height, shape = shape, color = fact.color,
        modifier = place0.onPlaced { coords[0] = it },
        onClick = { if (ui.edit == null) { Log.i(TAG, "OK on ${item.id}"); ui.from = coords[0].whole(); fact.act() } },
        onLongClick = onHold,
        focusRequester = ui.requester(item.id),
        onFocus = { ui.focused = item.id; onFocus(fact.label, fact.color) },
        lift = if (edit == null) Lift.None else if (!mine) Lift.Other else if (edit.moving != null) Lift.Lifted else Lift.None,
        // (the one being changed is outlined for as long as it is, wherever the focus is on its way: one
        // line, in the place of the focus's own; two of them made white corners, h16)
        ringed = mine,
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
private fun PlusTile(place: BoardPlace, ui: BoardUi, shape: RoundedCornerShape, words: String, under: String?, alpha: () -> Float, onFocus: (String, Color) -> Unit, spots: BoardSpots, late: Boolean, onAdd: () -> Unit, onHold: () -> Unit) {
    // (alone under full rows it is a low line in the middle, not a tile that looks like the first of a row: round 66)
    val low = ui.plusLow
    val (w, tall) = boardDims(BoardSize.Small)
    val h = if (low) PlusLow else tall
    val (pw, ph) = with(LocalDensity.current) { w.toPx() to h.toPx() }
    val placed = placedAt(place, false, hops = true, late = late, aside = if (low) (BoardCell * 3 + BoardGap * 3) / 2 else 0.dp) { spots.await(BoardRules.PLUS, it.x, it.y, pw, ph) }
    DisposableEffect(Unit) {
        spots.put(BoardRules.PLUS, placed.at, { pw to ph }, placed.there)
        onDispose { spots.drop(BoardRules.PLUS) }
    }
    val edit = ui.edit
    val coords = remember { arrayOfNulls<LayoutCoordinates>(1) }
    NeonTile(
        width = w, height = h, shape = if (low) RoundedCornerShape(PlusLow / 2) else shape, color = Color(0xFF9FC4FF),
        modifier = Modifier.offset { placed.at() }.onPlaced { coords[0] = it }.panesAt { alpha() * placed.there() }.graphicsLayer { this.alpha = alpha() * placed.there() * (if (ui.focused == BoardRules.PLUS) 1f else 0.62f) },
        onClick = { if (ui.edit == null) { ui.from = coords[0].whole(); onAdd() } },
        onLongClick = onHold,
        focusRequester = ui.requester(BoardRules.PLUS),
        onFocus = { ui.focused = BoardRules.PLUS; onFocus(words, Color(0xFF9FC4FF)) },
        lift = if (edit == null || edit.id == BoardRules.PLUS) Lift.None else Lift.Other
    ) {
        Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
            Canvas(Modifier.size(18.dp)) {
                val c = Color.White.copy(alpha = 0.9f)
                drawLine(c, Offset(size.width / 2, 0f), Offset(size.width / 2, size.height), 2.2.dp.toPx(), StrokeCap.Round)
                drawLine(c, Offset(0f, size.height / 2), Offset(size.width, size.height / 2), 2.2.dp.toPx(), StrokeCap.Round)
            }
            Spacer(Modifier.width(11.dp))
            Column {
                BoardWords(words, 15f, bold = true)
                if (under != null && !low) BoardWords(under, 12.5f, alpha = 0.74f)
            }
        }
    }
}

// ---- The tools at the foot ----

/** The words of [tool] for [item]: its name (empty where the value says it all), and what a dial stands at. */
private fun toolWords(tool: BoardTool, item: BoardItem?, inSight: Boolean, lamps: List<HomeLight>, noteFor: String?): Pair<String, String?> = when (tool) {
    BoardTool.Undo -> "Undo" to null
    BoardTool.Move -> "Move" to null
    BoardTool.Size -> "Size" to item?.size?.title
    BoardTool.City -> "" to BoardCity.of(item?.opts?.get("city")).title
    BoardTool.Who -> (item?.opts?.get("who") ?: "Who lives there?") to null
    BoardTool.Lamp -> "Lamp" to (lamps.firstOrNull { it.key == item?.opts?.get("lamp") } ?: lamps.firstOrNull())?.name
    BoardTool.Every -> "New photo" to if (item?.opts?.get("every") == "hour") "Every hour" else "Every day"
    BoardTool.For -> "For" to (noteFor ?: "Everyone")
    BoardTool.Clear -> "Clear" to null
    BoardTool.SetUp -> "Set it up" to null
    BoardTool.Remove -> "Remove" to null
    BoardTool.Add -> "Add a widget" to null
    BoardTool.Anew -> "Three questions" to null
    BoardTool.Sight -> "" to if (inSight) "Always shown" else "Shown after Down"
}

/**
 * The tools at the foot of the screen, drawn by Home over everything: the widget's own in one
 * capsule, the whole board's in another beside it with the board drawn small (round 64 read them
 * as one line of the widget's).
 */
@Composable
internal fun BoardTools(ui: BoardUi, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val edit = ui.edit
    val k by animateFloatAsState(if (edit != null) 1f else 0f, tween(if (edit != null) 200 else 140), label = "BoardTools")
    val last = remember { mutableStateOf<BoardEdit?>(null) }
    if (edit != null) last.value = edit
    if (k <= 0.01f && edit == null) return
    val e = last.value ?: return
    val setup = ui.setup
    val item = setup.items.firstOrNull { it.id == e.id }
    val lamps = TodayCache.allLights.ifEmpty { if (HomeToday.demo || HomeBoard.demo) TodayDemo.lights else emptyList() }
    val people by HomeProfiles.get(context).profiles.collectAsState()
    val told by HomeNote.version.collectAsState()
    val noteFor = remember(told, people) { HomeNote.to(context)?.let { id -> people.firstOrNull { it.id == id }?.name } }
    val tools = toolsOf(item, setup.items, ui.before != null, lamps.size, people.size)
    val at = e.at.coerceIn(tools.indices)
    @Composable
    fun one(i: Int) {
        val tool = tools[i]
        val on by animateFloatAsState(if (i == at) 1f else 0f, tween(120), label = "BoardTool")
        val (name, value) = toolWords(tool, item, setup.inSight, lamps, noteFor)
        val ink = androidx.compose.ui.graphics.lerp(Color.White, Color(0xFF0A1530), on)
        Row(
            Modifier.clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.94f * on)).padding(horizontal = if (item != null) 11.5.dp else 14.dp).height(32.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (name.isNotEmpty()) BoardWords(name, 14f, color = ink, alpha = if (value == null) 0.86f + 0.14f * on else 0.66f, bold = value == null)
            if (value != null) {
                if (name.isNotEmpty()) Spacer(Modifier.width(7.dp))
                BoardWords(value, 14f, color = ink, bold = true)
                Spacer(Modifier.width(6.dp))
                DialMark(ink.copy(alpha = 0.35f + 0.5f * on))
            }
        }
    }
    @Composable
    fun capsule(which: List<Int>, mark: (@Composable () -> Unit)? = null) = Row(
        Modifier.clip(RoundedCornerShape(50)).background(ToolsGlass).border(1.dp, ToolsRim, RoundedCornerShape(50)).padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically
    ) {
        mark?.invoke()
        which.forEach { one(it) }
    }
    Box(modifier.graphicsLayer { alpha = k; translationY = (1f - k) * 12.dp.toPx() }) {
        AnimatedContent(e.moving != null, transitionSpec = { fadeIn(tween(160)) togetherWith fadeOut(tween(100)) using null }, contentAlignment = Alignment.Center, label = "BoardToolLine") { moving ->
            if (moving) Row(horizontalArrangement = Arrangement.spacedBy(24.dp), verticalAlignment = Alignment.CenterVertically, modifier = Modifier.height(36.dp)) {
                SheetHint("\u25C0 \u25B6 \u25B2 \u25BC", "Move")
                SheetHint("OK", "Put down")
                SheetHint("Back", "Cancel")
            } else {
                val (whole, own) = tools.indices.partition { tools[it] in setOf(BoardTool.Add, BoardTool.Anew, BoardTool.Sight) }
                // (two bars end where the tiles over them do, the widget's under its own left edge, the board's at the right: h18)
                Row(if (own.isEmpty()) Modifier else Modifier.width(BoardCell * 4 + BoardGap * 3), horizontalArrangement = if (own.isEmpty()) Arrangement.Center else Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                // (whose tools they are, said first: nothing but the light on it told which one was being changed)
                if (own.isNotEmpty()) capsule(own, item?.let { i ->
                    {
                        NeonGlyph(glyphOf(i.kind), BoardWarm, Modifier.padding(start = 12.dp).size(18.dp), plain = true)
                        BoardWords(titleOf(i), 14f, Modifier.padding(start = 7.dp, end = 6.dp), color = BoardWarm, bold = true)
                    }
                })
                capsule(whole) { BoardMap(ui.places, Modifier.padding(start = 12.dp, end = 2.dp).graphicsLayer { alpha = 0.8f }, cell = 6.dp, tall = 4.dp, gap = 1.5.dp) }
                }
            }
        }
    }
}

/** The tools' own night glass, lit from above as the Control Center's is. */
internal val ToolsGlass = Brush.verticalGradient(listOf(Color(0xE62B4474), Color(0xE6142648)))
internal val ToolsRim = Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.34f), Color.White.copy(alpha = 0.1f)))

/** A page just closed goes back into the widget it came out of, drawn by Home over everything; the keys are Home's already. */
@Composable
internal fun BoardPageGoes(ui: BoardUi, modifier: Modifier = Modifier) {
    val g = remember { Animatable(0f) }
    LaunchedEffect(ui.goes) {
        if (ui.goes == null || OsAccess.still) return@LaunchedEffect
        g.snapTo(1f)
        g.animateTo(0f, tween(240, easing = PageEase))
        ui.goes = null
    }
    val to = ui.goes ?: return
    val corner = LocalHomeLook.current.corner
    Canvas(modifier.fillMaxSize()) { growing(to, g.value, corner.toPx(), 0.62f * kotlin.math.sin(Math.PI.toFloat() * g.value.coerceIn(0f, 1f))) }
}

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
