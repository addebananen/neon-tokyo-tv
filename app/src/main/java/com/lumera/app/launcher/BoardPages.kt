package com.lumera.app.launcher

import android.util.Log
import android.view.KeyEvent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import com.lumera.app.os.OsAccess
import com.lumera.app.os.OsSounds
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs

// The pages Home's widgets open: the gallery one is chosen from, a countdown's dials, the note's
// keys, and the weather's, the sky's and the hockey's own panels.

private const val TAG = "HomeBoard"

@Composable
internal fun BoardPages(ui: BoardUi, room: BoardRoom, items: List<BoardItem>, keep: (List<BoardItem>) -> Unit) = CompositionLocalProvider(LocalPageFrom provides ui.from) {
    val context = LocalContext.current
    // A page gone gives the focus back to the widget it came from, or to the one it made
    val over = ui.gallery || ui.setUp != null || ui.panel != null
    val was = remember { booleanArrayOf(false) }
    LaunchedEffect(over) {
        if (over) { was[0] = true; HomeSheets.walked = false; return@LaunchedEffect }
        if (!was[0]) return@LaunchedEffect
        was[0] = false
        ui.goes = ui.from
        // (an arrow pressed as the page left has taken the focus on)
        if (HomeSheets.walked) return@LaunchedEffect
        // (what it stood on may be gone: a note answered, a board made anew)
        val id = ui.focused?.takeIf { f -> f == BoardRules.PLUS || ui.shown.any { it.id == f } } ?: ui.places.firstOrNull()?.id ?: BoardRules.PLUS
        for (n in 0 until 20) {
            withFrameNanos { }
            if (runCatching { ui.requester(id).requestFocus() }.isSuccess && ui.open) break
        }
    }
    /** Another board in the place of this one, which Undo brings back for a while. */
    fun anew(made: List<BoardItem>) {
        Log.i(TAG, "started anew, ${made.joinToString { "${it.id} ${it.size}" }}")
        ui.before = items
        ui.anew = true
        // (an hour set for a city that is no longer there is not told of another one)
        items.filter { was -> was.kind == BoardKind.City && made.none { it.id == was.id && it.opts["city"] == was.opts["city"] } }
            .forEach { HomeCalls.drop(context, HomeCalls.keyOf(room.profile.id, it.id)) }
        keep(made)
        ui.focused = made.firstOrNull()?.id
    }
    if (ui.gallery) BoardGallery(room, items, onAdd = { made ->
        // (a countdown is nothing until it has a day: on to its dials, and onto the board from there)
        if (made.kind == BoardKind.Countdown) { ui.fresh = made; ui.setUp = made.id }
        else {
            Log.i(TAG, "added ${made.id} ${made.size}")
            keep(items + made)
            ui.focused = made.id
        }
        ui.gallery = false
    }, onAsk = { ui.from = null; ui.panel = BoardPanel.Start; ui.gallery = false }, onClose = { ui.gallery = false })
    ui.setUp?.let { id ->
        val made = ui.fresh?.takeIf { it.id == id }
        val item = made ?: items.firstOrNull { it.id == id }
        if (item == null) LaunchedEffect(id) { ui.setUp = null }
        else key(id) {
            CountdownSetUp(item, room, fresh = made != null, onDone = { next ->
                if (made != null) {
                    Log.i(TAG, "added $id ${next.size}")
                    keep(items + next)
                    ui.focused = id
                } else keep(items.map { if (it.id == id) next else it })
                ui.fresh = null
                ui.setUp = null
            }, onClose = { ui.fresh = null; ui.setUp = null })
        }
    }
    when (val p = ui.panel) {
        BoardPanel.Weather -> boardForecast()?.let { WeatherPanel(it, onDismiss = { ui.panel = null }) }
        BoardPanel.Sky -> SkyPage(room.sea, onClose = { ui.panel = null })
        BoardPanel.Hockey -> boardHockey()?.let { SeasonPage(it.games, it.team, room.profile.id, onClose = { ui.panel = null }, watch = ::watchGame) }
        BoardPanel.Agenda -> AgendaPage(onClose = { ui.panel = null })
        BoardPanel.Listen -> ListenPanel(onDismiss = { ui.panel = null })
        is BoardPanel.Hue -> HuePairPanel(p.ip, onDone = { ui.panel = null })
        BoardPanel.Note -> OsNameSheet(
            title = "A note for the home", initial = HomeNote.get(context, emptyList())?.words.orEmpty(), face = null,
            maxLength = HomeNote.MOST, extra = HomeNote.SIGNS, mark = Glyph.Pencil, night = true, words = true,
            onDone = { HomeNote.write(context, it, room.profile); ui.panel = null }, onClose = { ui.panel = null }
        )
        BoardPanel.Week -> {
            val days = rememberWeek(room)
            val bits = days.flatMap { it.bits }
            WeekPage(
                days, names = rememberWeekNames(room), own = remember { !HomeBoard.untouched(context, room.profile.id) }, onMake = if (!WeekRules.known(bits)) null else ({
                    // (the day waited for and the city of somebody stay as they were told)
                    val day = items.firstOrNull { it.kind == BoardKind.Countdown }?.opts.orEmpty()
                    val home = items.firstOrNull { it.kind == BoardKind.City && it.opts["who"] != null }
                    // (a board of one's own is put in order, never made over: critic h17)
                    if (!HomeBoard.untouched(context, room.profile.id)) anew(WeekRules.ordered(items, HomeBoard.ofWeek(context, bits, day)))
                    else anew(HomeBoard.ofWeek(context, bits, day, home?.let { BoardCity.of(it.opts["city"]) }).map { if (home != null && it.kind == BoardKind.City) it.copy(id = home.id, opts = home.opts) else it })
                    ui.panel = null
                }),
                onForget = { HomeWeek.forget(context, room.profile.id); ui.panel = null }, onClose = { ui.panel = null },
                onLook = { n ->
                    ui.panel = null
                    if (n.kind == WeekKind.Films) openSearch(context, n.name)
                    else HomeApps.start(context, android.content.Intent(context, com.lumera.app.youtube.YouTubeActivity::class.java)
                        .putExtra(com.lumera.app.youtube.YouTubeActivity.EXTRA_FIND, n.name)
                        .putExtra(com.lumera.app.youtube.YouTubeActivity.EXTRA_FIND_MUSIC, n.kind == WeekKind.Music))
                }
            )
        }
        BoardPanel.Evening -> EveningPage(room, onClose = { ui.panel = null })
        BoardPanel.Start -> StartPage(
            room, photos = rememberPhotos().isNotEmpty(), people = HomeProfiles.get(context).profiles.value.size,
            week = rememberWeek(room).flatMap { it.bits }.takeIf { WeekRules.known(it) },
            onDone = { made, own, far ->
                anew(made)
                ui.panel = null
                // (a day of one's own is said next, or who it is that lives far away)
                if (own) made.firstOrNull { it.kind == BoardKind.Countdown }?.let { ui.focused = it.id; ui.from = null; ui.setUp = it.id }
                else if (far) made.firstOrNull { it.kind == BoardKind.City }?.let { ui.focused = it.id; ui.from = null; ui.panel = BoardPanel.Who(it.id) }
            },
            onOne = { ui.panel = null; ui.gallery = true }, onClose = { ui.panel = null }
        )
        BoardPanel.Mail -> {
            val people = HomeProfiles.get(context).profiles.value
            val minute = rememberMinute()
            // (kept as it was opened: answered, it is another note)
            val note = remember { HomeNote.mail(context, people, room.profile, minute) }
            var writing by remember { mutableStateOf(false) }
            fun away() { ui.mail = false; ui.panel = null }
            // (where the note was, Home says where the answer went: round 66 found nothing said at all)
            fun tell(words: String) { note?.who?.let { ui.said = BoardSaid(it, words) } }
            if (note == null) LaunchedEffect(Unit) { ui.panel = null }
            else if (writing) OsNameSheet(
                title = "To ${note.who?.name}", initial = "", face = null, maxLength = HomeNote.MOST, extra = HomeNote.SIGNS, mark = Glyph.Pencil, night = true, words = true,
                onDone = { said -> if (said.isBlank()) writing = false else { HomeNote.answer(context, note, said, room.profile); tell(said); away() } }, onClose = { writing = false }
            )
            else MailPage(
                note, maxOf(minute, note.at), face = { who, d -> BoardPerson(who, d) },
                onAnswer = { a ->
                    Log.i(TAG, "answered $a")
                    if (a == NoteAnswer.Read) HomeNote.read(context) else { HomeNote.answer(context, note, a.words, room.profile); tell(a.words) }
                    away()
                }, onWrite = { writing = true }, onClose = { ui.panel = null }
            )
        }
        is BoardPanel.Hours -> items.firstOrNull { it.id == p.id }.let { item ->
            if (item == null) LaunchedEffect(p) { ui.panel = null } else HoursPage(item, room, onClose = { ui.panel = null })
        }
        is BoardPanel.Who -> {
            val item = items.firstOrNull { it.id == p.id }
            if (item == null) LaunchedEffect(p) { ui.panel = null }
            else {
                // (Home blurred to light under it as under every page, and its words gone before these come)
                VeilsHome()
                var hushed by remember { mutableStateOf(HomeSheets.hushed) }
                LaunchedEffect(Unit) { if (!hushed) { withTimeoutOrNull(400L) { snapshotFlow { HomeSheets.hushed }.first { it } }; hushed = true } }
                if (hushed) OsNameSheet(
                    title = "Who lives in ${BoardCity.of(item.opts["city"]).title}?", initial = item.opts["who"].orEmpty(), face = null, maxLength = 12, mark = Glyph.Person, night = true, blank = true,
                    likely = listOf("Mum", "Dad", "Sister", "Brother", "Friend"),
                    // (the tile itself stands on the room's TV, and says each name as it is come to: h18)
                    onTv = { name -> TileOnTv(item.with("who", name.trim().ifBlank { null }), room) },
                    onDone = { name -> keep(items.map { if (it.id == p.id) it.with("who", name.ifBlank { null }) else it }); ui.panel = null },
                    onClose = { ui.panel = null }
                )
            }
        }
        null -> Unit
    }
}

/** Where on the screen the widget stands that the page comes out of, in shares of it; null: it comes up in the middle. */
internal val LocalPageFrom = compositionLocalOf<Rect?> { null }

/** Quick off the press and soft where it lands. */
internal val PageEase = CubicBezierEasing(0.22f, 0.8f, 0.24f, 1f)

/**
 * A pane of night glass [g] of the way from the widget at [from] to the whole screen: there at the
 * press where the widget stands, gone as it has filled the screen and the page's own words stand on it.
 */
internal fun DrawScope.growing(from: Rect, g: Float, corner: Float, light: Float) {
    if (light <= 0.004f) return
    fun at(a: Float, b: Float) = a + (b - a) * g
    val l = at(from.left, 0f) * size.width
    val t = at(from.top, 0f) * size.height
    val s = Size(at(from.width, 1f) * size.width, at(from.height, 1f) * size.height)
    val r = CornerRadius(corner * (1f - 0.6f * g))
    drawRoundRect(Brush.verticalGradient(listOf(Color(0xFF4A6AA6), Color(0xFF22376A)), t, t + s.height), Offset(l, t), s, r, alpha = light)
    drawRoundRect(Color.White, Offset(l, t), s, r, alpha = 0.34f * light, style = Stroke(1.dp.toPx()))
}

/** What a page is called, over its foot of things to choose. */
@Composable
internal fun BoxScope.BoardTitle(words: String) = BoardWords(words, 21f, Modifier.align(Alignment.TopCenter).padding(top = 28.dp), alpha = 0.94f, bold = true)

/** A full page over Home blurred to light, its keys all taken by [onKey] (down and up, true when used). */
@Composable
internal fun BoardPage(label: String, onClose: () -> Unit, covered: Boolean = false, /** The film itself is the page: Home steps off it and nothing is blurred or dimmed. */ clear: Boolean = false, /** What Back does first, true when that was all. */ back: () -> Boolean = { false }, onKey: (KeyEvent, Boolean) -> Boolean, content: @Composable BoxScope.() -> Unit) {
    val leaving = rememberLeaving(clear, onClose)
    val from0 = LocalPageFrom.current
    Dialog(onDismissRequest = { if (!back()) leaving.go() }, properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = false)) {
        val view = LocalView.current
        DisposableEffect(view) {
            (view.parent as? DialogWindowProvider)?.window?.let { w ->
                leaving.window = w
                w.setDimAmount(0f)
                // (the page's own way in is the only one)
                w.setWindowAnimations(0)
                w.setLayout(android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.MATCH_PARENT)
                androidx.core.view.WindowCompat.setDecorFitsSystemWindows(w, false)
                androidx.core.view.WindowCompat.getInsetsController(w, w.decorView).hide(androidx.core.view.WindowInsetsCompat.Type.systemBars())
            }
            onDispose { }
        }
        // (the page comes out of the widget that was pressed: its pane is there in the first frame
        // and grows to the whole screen; round 66: Home only dimmed while the tile stayed)
        val from = remember { from0 }
        val corner = LocalHomeLook.current.corner
        val grow = remember { Animatable(if (OsAccess.still) 1f else 0f) }
        LaunchedEffect(Unit) { grow.animateTo(1f, tween(300, easing = PageEase)) }
        val rise = remember { Animatable(0f) }
        LaunchedEffect(Unit) {
            // (its words once Home's own have stepped back, about a tenth of a second: never two texts in one place)
            withTimeoutOrNull(600L) { snapshotFlow { if (clear) HomeSheets.cleared else HomeSheets.hushed }.first { it } }
            rise.animateTo(1f, tween(if (OsAccess.still) 120 else 200, easing = FastOutSlowInEasing))
        }
        // (under the keys of a name being written the page is put out: they are a page of their own)
        val out by animateFloatAsState(if (covered) 0f else 1f, tween(160), label = "PageOut")
        val first = remember { FocusRequester() }
        var landed by remember { mutableStateOf(false) }
        FocusOnceShown(first) { landed }
        Box(
            Modifier
                .fillMaxSize()
                .drawBehind {
                    if (!clear) drawRect(Color(0xFF050B1E), alpha = (if (OsAccess.contrast) 0.66f else 0.5f) * (if (from == null) 1f else grow.value) * leaving.left)
                    from?.let { growing(it, grow.value, corner.toPx(), 0.8f * (1f - grow.value)) }
                }
                .graphicsLayer {
                    alpha = rise.value * out * leaving.left
                    if (!OsAccess.still) { scaleX = 0.94f + 0.06f * rise.value; scaleY = scaleX }
                    from?.let { transformOrigin = TransformOrigin(it.center.x, it.center.y) }
                }
                .onPreviewKeyEvent { onKey(it.nativeKeyEvent, it.type == KeyEventType.KeyDown) }
                .focusRequester(first)
                .onFocusChanged { landed = it.isFocused }
                .focusable()
                .semantics { contentDescription = label },
            content = content
        )
    }
}

/** A widget as it will stand on Home, on the TV of the room names are written in. */
@Composable
private fun TileOnTv(item: BoardItem, room: BoardRoom) = Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF16307A), Color(0xFF0A1538)))), contentAlignment = Alignment.Center) {
    val (w, _) = boardDims(item.size)
    Box(Modifier.requiredSize(w, boardDims(item.size).second).graphicsLayer { val k = 236.dp / w; scaleX = k; scaleY = k }) { BoardStand(item, room) }
}

/** A widget shown on a page: a pane of night glass of its own, as a page is a window Home's glass doesn't reach. */
@Composable
internal fun BoardStand(item: BoardItem, room: BoardRoom, modifier: Modifier = Modifier) {
    val (w, h) = boardDims(item.size)
    val width by animateDpAsState(w, spring(dampingRatio = 0.86f, stiffness = 380f), label = "StandWidth")
    val height by animateDpAsState(h, spring(dampingRatio = 0.86f, stiffness = 380f), label = "StandHeight")
    val shape = RoundedCornerShape(LocalHomeLook.current.corner)
    val fact = boardFact(item, room)
    Box(
        modifier.size(width, height).clip(shape)
            .background(Brush.verticalGradient(listOf(Color(0xB84A6AA6), Color(0xB82A4378))))
            .border(0.8.dp, Color.White.copy(alpha = 0.22f), shape)
    ) {
        BoardFold(item.size, shape) { s -> fact.under?.invoke(this, s) }
        BoardFold(item.size, shape) { s -> fact.face(this, s, false) }
    }
}

/** The days most people wait for, nearest first, each with what makes a countdown of it. */
internal fun daysToWaitFor(today: Long): List<Pair<String, Map<String, String>>> = Countdown.feasts(today).filter { it.second > today }.map { (name, day) ->
    name to mapOf("name" to name, "day" to "$day") + if (name == "Midsummer") mapOf("since" to "$today") else mapOf("yearly" to "1")
}

/** What the gallery offers: every kind not there yet, and those there can be more of. */
internal fun nextDay(used: List<BoardItem>, today: Long): Map<String, String> {
    val all = Countdown.feasts(today)
    val taken = used.map { it.opts["name"] ?: all.first().first }
    // (one that is today is nothing to wait for)
    val (name, day) = all.firstOrNull { it.first !in taken && it.second > today } ?: return emptyMap()
    return mapOf("name" to name, "day" to "$day") + if (name == "Midsummer") mapOf("since" to "$today") else mapOf("yearly" to "1")
}

internal fun galleryOf(items: List<BoardItem>, extras: List<Pair<String, String>>): List<BoardItem> =
    BoardKind.entries.filter { k -> k != BoardKind.Extra && (k.many || items.none { it.kind == k }) }.map { k ->
        val used = items.filter { it.kind == k }
        // (another city than the ones already looked in on)
        // (and another day than the ones already waited for: New Year stood twice on New Year's Day, h17)
        val opts = if (k == BoardKind.Countdown) nextDay(used, dayOf(System.currentTimeMillis())) else if (k == BoardKind.City) mapOf("city" to (BoardCity.entries.firstOrNull { c -> used.none { BoardCity.of(it.opts["city"]) == c } } ?: BoardCity.Tokyo).key) else emptyMap()
        HomeBoard.fresh(items, k, opts)
    } + extras.filter { (key, _) -> items.none { it.id == "extra-$key" } }.map { (key, _) -> BoardItem("extra-$key", BoardKind.Extra, opts = mapOf("key" to key)) }

internal fun titleOf(item: BoardItem): String = if (item.kind == BoardKind.Extra) TodayExtra.cards.firstOrNull { it.key == item.opts["key"] }?.title ?: "Widget" else item.kind.title

/** The sign each kind goes by in the gallery's line. */
internal fun glyphOf(kind: BoardKind): Glyph = when (kind) {
    BoardKind.Tonight -> Glyph.Moon
    BoardKind.Countdown -> Glyph.Timer
    BoardKind.Photo -> Glyph.Picture
    BoardKind.Household -> Glyph.Person
    BoardKind.Week -> Glyph.Calendar
    BoardKind.Note -> Glyph.Pencil
    BoardKind.City -> Glyph.Globe
    BoardKind.Music -> Glyph.Note
    BoardKind.Lights -> Glyph.Bulb
    BoardKind.Sky -> Glyph.Sun
    BoardKind.Weather -> Glyph.Cloud
    BoardKind.Agenda -> Glyph.Clock
    BoardKind.Hockey -> Glyph.Hockey
    BoardKind.Extra -> Glyph.Sparkle
}

/** The largest size [item] comes in up to [want] that [items] has room for, or null on a full board. */
internal fun roomFor(items: List<BoardItem>, item: BoardItem, want: BoardSize): BoardSize? =
    item.kind.sizes.filter { it.cells <= want.cells }.sortedByDescending { it.cells }.firstOrNull { BoardRules.fits(items + item.copy(size = it)) }

/**
 * The gallery: one widget at a time in the middle, alive and as large as it will be read, the ones
 * beside it waiting in the dark; under it where it lands on the board, drawn small.
 */
@Composable
private fun BoardGallery(room: BoardRoom, items: List<BoardItem>, onAdd: (BoardItem) -> Unit, onAsk: () -> Unit, onClose: () -> Unit) {
    val offers = remember { galleryOf(items, TodayExtra.cards.filter { it.byChoice }.map { it.key to it.title }) }
    val sizes = remember { mutableStateMapOf<Int, BoardSize>() }
    var at by remember { mutableIntStateOf(0) }
    val shownAt by animateFloatAsState(at.toFloat(), if (OsAccess.still) tween(1) else spring(dampingRatio = 0.9f, stiffness = 320f), label = "Gallery")
    val sample = remember(room) { BoardRoom(room.profile, room.watching, room.sea, room.hockey, sample = true) }
    fun sizeOf(i: Int): BoardSize = sizes[i] ?: roomFor(items, offers[i], offers[i].kind.first) ?: offers[i].kind.sizes.first()
    val offer = offers.getOrNull(at) ?: run { LaunchedEffect(Unit) { onClose() }; return }
    val size = sizeOf(at)
    val landing = remember(at, size) { BoardRules.lay(items + offer.copy(size = size)) }
    val armed = remember { booleanArrayOf(false) }
    val bump = remember { Animatable(0f) }
    var bumps by remember { mutableIntStateOf(0) }
    LaunchedEffect(bumps) { if (bumps > 0 && !OsAccess.still) { bump.snapTo(1f); bump.animateTo(0f, spring(dampingRatio = 0.35f, stiffness = 600f)) } }
    fun refuse() { bumps += 1; OsSounds.play(OsSounds.Kind.Edge) }
    LaunchedEffect(Unit) { Log.i(TAG, "gallery, ${offers.size} to choose from") }
    BoardPage("Add a widget", onClose, onKey = { e, down ->
        val code = e.keyCode
        when {
            code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_DPAD_RIGHT -> {
                if (down) {
                    val to = at + if (code == KeyEvent.KEYCODE_DPAD_RIGHT) 1 else -1
                    if (to in offers.indices) { at = to; OsSounds.play(OsSounds.Kind.Move) } else refuse()
                }
                true
            }
            code == KeyEvent.KEYCODE_DPAD_UP || code == KeyEvent.KEYCODE_DPAD_DOWN -> {
                if (down) {
                    val all = offer.kind.sizes
                    val to = all.getOrNull(all.indexOf(size) + if (code == KeyEvent.KEYCODE_DPAD_UP) 1 else -1)
                    if (to != null) { sizes[at] = to; OsSounds.play(OsSounds.Kind.Move) } else refuse()
                }
                true
            }
            code in GalleryOk -> {
                if (down && e.repeatCount == 0) armed[0] = true
                // (held: the whole board from three questions, for who would rather not choose one by one)
                else if (down && armed[0] && (e.isLongPress || e.eventTime - e.downTime >= 480)) { armed[0] = false; OsSounds.play(OsSounds.Kind.Select); onAsk() }
                else if (!down && armed[0]) {
                    armed[0] = false
                    if (landing == null) refuse() else { OsSounds.play(OsSounds.Kind.Select); onAdd(offer.copy(size = size)) }
                }
                true
            }
            else -> false
        }
    }) {
        BoardTitle("Add a widget")
        Box(Modifier.align(Alignment.TopCenter).padding(top = 72.dp).fillMaxWidth().height(238.dp), contentAlignment = Alignment.Center) {
            offers.forEachIndexed { i, o ->
                if (abs(i - shownAt) > 1.7f) return@forEachIndexed
                key(o.id) {
                    BoardStand(
                        o.copy(size = sizeOf(i)), sample,
                        Modifier.graphicsLayer {
                            val d = i - shownAt
                            val near = (1f - abs(d)).coerceIn(0f, 1f)
                            translationX = d * 452.dp.toPx() + (if (i == at) bump.value * 9.dp.toPx() else 0f)
                            scaleX = 0.8f + 0.44f * near
                            scaleY = scaleX
                            alpha = 0.32f + 0.68f * near
                        }
                    )
                }
            }
        }
        // Every kind there is, in one line, the one in the middle of the page lit in it (one name at a
        // time under "3 of 11" said nothing of what else there was, round 64)
        // (within Home's own margins, and going along under them where there are more kinds than that holds: h20)
        val cell = minOf(78f, GalleryWide.value / offers.size.coerceAtMost(12)).dp
        val seen = minOf(cell * offers.size, GalleryWide)
        fun androidx.compose.ui.unit.Density.slides(): Float = (seen.toPx() / 2 - cell.toPx() * (shownAt + 0.5f)).coerceIn(seen.toPx() - cell.toPx() * offers.size, 0f)
        Box(Modifier.align(Alignment.TopCenter).padding(top = 324.dp).width(seen).height(58.dp).graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen; clip = true }.drawWithContent {
            drawContent()
            // (it goes soft where there is more of it, and stands whole at its ends)
            val fade = 44.dp.toPx()
            val before = (-slides() / fade).coerceIn(0f, 1f)
            val after = ((cell.toPx() * offers.size + slides() - seen.toPx()) / fade).coerceIn(0f, 1f)
            if (before > 0f) drawRect(androidx.compose.ui.graphics.Brush.horizontalGradient(listOf(Color.Black.copy(alpha = 1f - before), Color.Black), 0f, fade), size = androidx.compose.ui.geometry.Size(fade, this.size.height), blendMode = androidx.compose.ui.graphics.BlendMode.DstIn)
            if (after > 0f) drawRect(androidx.compose.ui.graphics.Brush.horizontalGradient(listOf(Color.Black, Color.Black.copy(alpha = 1f - after)), this.size.width - fade, this.size.width), androidx.compose.ui.geometry.Offset(this.size.width - fade, 0f), androidx.compose.ui.geometry.Size(fade, this.size.height), blendMode = androidx.compose.ui.graphics.BlendMode.DstIn)
        }) {
          Box(Modifier.wrapContentWidth(Alignment.Start, unbounded = true).graphicsLayer { translationX = slides() }.width(cell * offers.size)) {
            Box(
                Modifier.graphicsLayer { translationX = cell.toPx() * shownAt }.width(cell).height(58.dp).padding(horizontal = 1.dp)
                    .background(Color.White.copy(alpha = 0.94f), RoundedCornerShape(16.dp))
            )
            Row {
                offers.forEachIndexed { i, o ->
                    val near by animateFloatAsState(if (i == at) 1f else 0f, tween(120), label = "GalleryName")
                    val ink = androidx.compose.ui.graphics.lerp(Color.White.copy(alpha = 0.72f), Color(0xFF0A1530), near)
                    Column(Modifier.width(cell).height(58.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                        NeonGlyph(if (o.opts["key"] == "dojo") Glyph.Bass else glyphOf(o.kind), ink, Modifier.size(24.dp), plain = true)
                        BoardWords(titleOf(o), 12f, Modifier.padding(top = 3.dp), color = ink.copy(alpha = 1f), alpha = 0.72f + 0.28f * near)
                    }
                }
            }
          }
        }
        Column(Modifier.align(Alignment.TopCenter).padding(top = 396.dp).widthIn(max = 720.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            BoardWords(
                if (landing == null) "No room for it at this size. Make it smaller, or take another one away first"
                else if (offer.kind == BoardKind.Extra) "A card of its own, as it stands in its app" else offer.kind.says,
                17f, alpha = 0.88f, color = if (landing == null) BoardLate else null
            )
            Spacer(Modifier.height(16.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (offer.kind.sizes.size > 1) {
                    SizeDial(size)
                    Spacer(Modifier.width(26.dp))
                }
                BoardMap(landing ?: BoardRules.lay(items).orEmpty(), lit = offer.id, cell = 17.dp, tall = 7.dp, rows = BoardRules.ROWS)
            }
        }
        Row(Modifier.align(Alignment.BottomCenter).padding(bottom = 32.dp), horizontalArrangement = Arrangement.spacedBy(26.dp)) {
            SheetHint("\u25C0 \u25B6", "Choose")
            if (offer.kind.sizes.size > 1) SheetHint("\u25B2 \u25BC", "Size")
            SheetHint("OK", "Add")
            SheetHint("Hold OK", "Make it for me")
            SheetHint("Back", "Close")
        }
    }
}

/** As wide as Home's own rows. */
private val GalleryWide = 850.dp

internal val GalleryOk = setOf(KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER, KeyEvent.KEYCODE_BUTTON_A)

/** The size it is shown at, turned with Up and Down as the tools' dials are (h14: three sizes in a row asked for Left and Right). */
@Composable
private fun SizeDial(at: BoardSize) = Row(
    Modifier.clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.1f)).padding(horizontal = 16.dp).height(34.dp),
    verticalAlignment = Alignment.CenterVertically
) {
    BoardWords("Size", 14f, alpha = 0.7f)
    Spacer(Modifier.width(8.dp))
    BoardWords(at.title, 15f, bold = true)
    Spacer(Modifier.width(8.dp))
    DialMark(Color.White.copy(alpha = 0.8f))
}

// ---- A countdown's dials ----

private enum class DayDial(val title: String) { Name("What"), Day("Day"), Month("Month"), Yearly("Every year"), Year("Year"), Picture("Picture"), Done("") }

/** [opts] with [dial] turned [step], [today] being the day it is; the photos to choose among in [photos]. */
internal fun dayTurned(opts: Map<String, String>, dial: String, step: Int, today: Long, photos: List<String>): Map<String, String> {
    val day = opts["day"]?.toLongOrNull() ?: return dayTurned(opts + ("day" to "${Countdown.feast(today).second}"), dial, step, today, photos)
    val (y, m, d) = Countdown.parts(day)
    val now = Countdown.parts(today).first
    fun to(y: Int, m: Int, d: Int) = opts + ("day" to "${Countdown.dayOf(y, m, d)}") + ("since" to "$today")
    return when (dial) {
        "Day" -> {
            val most = Countdown.parts(Countdown.dayOf(y, m, 31)).third
            to(y, m, Math.floorMod(d - 1 + step, most) + 1)
        }
        "Month" -> to(y, Math.floorMod(m - 1 + step, 12) + 1, d)
        "Year" -> to((y + step).coerceIn(now - 60, now + 30), m, d)
        "Yearly" -> opts + ("yearly" to if (opts["yearly"] == "1") "0" else "1")
        "Picture" -> {
            // (none, then each of one's own)
            val all = listOf<String?>(null) + photos
            val next = all[Math.floorMod(all.indexOf(opts["photo"]).coerceAtLeast(0) + step, all.size)]
            if (next == null) opts - "photo" else opts + ("photo" to next)
        }
        else -> opts
    }
}

@Composable
internal fun CountdownSetUp(was: BoardItem, room: BoardRoom, fresh: Boolean, onDone: (BoardItem) -> Unit, onClose: () -> Unit) {
    // (turned here, and on the board only when it is said to be done: Back leaves everything as it was)
    var item by remember { mutableStateOf(was) }
    val photos = rememberPhotos()
    val today = dayOf(System.currentTimeMillis())
    var at by remember { mutableIntStateOf(0) }
    // (one just put up asks what it is first, over the next day everyone waits for)
    var naming by remember { mutableStateOf(fresh || item.opts["day"] == null) }
    val armed = remember { booleanArrayOf(false) }
    // (one just put up starts on the next day everyone waits for, to be turned from there)
    val c = Countdown.of(item.opts, System.currentTimeMillis())
    val told = item.opts["day"]?.toLongOrNull() ?: c.day
    val (y, m, d) = Countdown.parts(told)
    // (which year means nothing to a day that comes back every year)
    val dials = DayDial.entries.filter { (it != DayDial.Picture || photos.isNotEmpty()) && (it != DayDial.Year || !c.yearly) }
    // (as it will stand on the board, the page's own picture of it too; the train of a day that
    // comes every year is always on its way, a new day's starts out today)
    val ready = item.copy(opts = (item.opts + ("name" to (item.opts["name"] ?: c.name)) + ("day" to "$told") + ("yearly" to (if (c.yearly) "1" else "0"))).let {
        if (c.yearly) it - "since" else it + ("since" to (item.opts["since"] ?: "$today"))
    })
    fun done() = onDone(ready)
    fun turn(step: Int) {
        val dial = dials[at]
        if (dial == DayDial.Name || dial == DayDial.Done) { OsSounds.play(OsSounds.Kind.Edge); return }
        item = item.copy(opts = dayTurned(item.opts + ("name" to (item.opts["name"] ?: c.name)), dial.name, step, today, photos.map { it.id }))
        OsSounds.play(OsSounds.Kind.Move)
    }
    BoardPage("Set up the countdown", onClose, covered = naming, onKey = { e, down ->
        val code = e.keyCode
        when {
            code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_DPAD_RIGHT -> {
                if (down) {
                    val to = at + if (code == KeyEvent.KEYCODE_DPAD_RIGHT) 1 else -1
                    if (to in dials.indices) { at = to; OsSounds.play(OsSounds.Kind.Move) } else OsSounds.play(OsSounds.Kind.Edge)
                }
                true
            }
            code == KeyEvent.KEYCODE_DPAD_UP || code == KeyEvent.KEYCODE_DPAD_DOWN -> { if (down) turn(if (code == KeyEvent.KEYCODE_DPAD_UP) 1 else -1); true }
            code in GalleryOk -> {
                if (down && e.repeatCount == 0) armed[0] = true
                else if (!down && armed[0]) {
                    armed[0] = false
                    OsSounds.play(OsSounds.Kind.Select)
                    if (dials[at] == DayDial.Name) naming = true else if (dials[at] == DayDial.Yearly) turn(1) else done()
                }
                true
            }
            else -> false
        }
    }) {
        BoardTitle("What are you waiting for?")
        Box(Modifier.align(Alignment.TopCenter).padding(top = 72.dp).fillMaxWidth().height(238.dp), contentAlignment = Alignment.Center) {
            BoardStand(ready, room, Modifier.graphicsLayer { scaleX = 1.24f; scaleY = 1.24f })
        }
        Row(Modifier.align(Alignment.TopCenter).padding(top = 348.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            dials.forEachIndexed { i, dial ->
                val value = when (dial) {
                    DayDial.Name -> item.opts["name"] ?: c.name
                    DayDial.Day -> "$d"
                    DayDial.Month -> MONTHS[m - 1]
                    DayDial.Year -> "$y"
                    DayDial.Yearly -> if (c.yearly) "Yes" else "No"
                    DayDial.Done -> ""
                    DayDial.Picture -> photos.indexOfFirst { it.id == item.opts["photo"] }.let { if (it < 0) "None" else "${it + 1} of ${photos.size}" }
                }
                if (dial == DayDial.Done) PageDial(null, if (fresh) "Add" else "Save", i == at, Modifier.padding(start = 10.dp))
                else PageDial(dial.title, value, i == at, turns = dial != DayDial.Name)
            }
        }
        Row(Modifier.align(Alignment.BottomCenter).padding(bottom = 32.dp), horizontalArrangement = Arrangement.spacedBy(26.dp)) {
            val put = if (fresh) "Add" else "Save"
            when (dials[at]) {
                DayDial.Name -> SheetHint("OK", "Write")
                DayDial.Done -> SheetHint("OK", put)
                else -> { SheetHint("\u25B2 \u25BC", "Change"); SheetHint("OK", if (dials[at] == DayDial.Yearly) "Change" else put) }
            }
            SheetHint("Back", "Cancel")
        }
    }
    if (naming) OsNameSheet(
        title = "What are you waiting for?", initial = if (fresh && item.opts["name"] == was.opts["name"]) "" else item.opts["name"].orEmpty(), face = null, maxLength = 22, extra = "0123456789", mark = Glyph.Calendar, night = true, words = true,
        onTv = { name -> TileOnTv(item.copy(opts = item.opts + ("name" to name.ifBlank { "\u2026" }) + ("day" to "$told")), room) },
        onDone = { name ->
            item = item.copy(opts = item.opts + ("name" to name) + ("day" to "$told") + ("since" to (item.opts["since"] ?: "$today")) + ("yearly" to (item.opts["yearly"] ?: "0")))
            naming = false
            at = 1
        },
        onClose = { naming = false }
    )
}

private val DialHeight = 58.dp

/** One of a page's dials: what it is ([title]) over what it stands at; without a title a plain button as tall as they are. */
@Composable
internal fun PageDial(title: String?, value: String, lit: Boolean, modifier: Modifier = Modifier, turns: Boolean = false, /** Every answer it has: it is as wide as the longest, so nothing beside it moves as it turns (h16). */ all: List<String> = emptyList(), /** A little closer, where five stand in a row. */ tight: Boolean = false) {
    val on by animateFloatAsState(if (lit) 1f else 0f, tween(120), label = "PageDial")
    val ink = androidx.compose.ui.graphics.lerp(Color.White, Color(0xFF0A1530), on)
    if (title == null) Box(
        modifier.height(DialHeight).clip(RoundedCornerShape(16.dp)).background(Color.White.copy(alpha = 0.16f + 0.78f * on)).padding(horizontal = if (tight) 20.dp else 26.dp),
        contentAlignment = Alignment.Center
    ) { BoardWords(value, if (tight) 17f else 18f, color = ink, bold = true) }
    else Column(
        modifier.height(DialHeight).clip(RoundedCornerShape(16.dp)).background(Color.White.copy(alpha = 0.07f + 0.87f * on)).padding(horizontal = if (tight) 15.dp else 18.dp),
        verticalArrangement = Arrangement.Center
    ) {
        BoardWords(title, 13f, color = ink, alpha = 0.7f)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box {
                remember(all) { all.sortedByDescending { it.length }.take(3) }.forEach { BoardWords(it, if (tight) 18f else 20f, Modifier.widthIn(max = 220.dp).graphicsLayer { alpha = 0f }.clearAndSetSemantics { }, bold = true) }
                BoardWords(value, if (tight) 18f else 20f, Modifier.widthIn(max = 220.dp), color = ink, bold = true)
            }
            if (turns) { Spacer(Modifier.width(10.dp)); DialMark(ink.copy(alpha = 0.3f + 0.55f * on)) }
        }
    }
}

private val MONTHS = listOf("January", "February", "March", "April", "May", "June", "July", "August", "September", "October", "November", "December")
