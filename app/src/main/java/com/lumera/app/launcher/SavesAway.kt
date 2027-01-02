package com.lumera.app.launcher

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.lumera.app.os.GameDropServer
import com.lumera.app.os.RetroBags
import com.lumera.app.os.RetroLibrary
import com.lumera.app.os.RetroStick
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val Soft = Color.White.copy(alpha = 0.72f)
private val Faint = Color.White.copy(alpha = 0.56f)
/** What a stick is at, whoever is looking. */
private val AtStick = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + Dispatchers.Main)

/**
 * Neon Tokyo OS: every classic save on a phone as well ([RetroBags]). The code opens the page where
 * they are taken as one file and put back from one; here stands what there is, when it was last
 * taken, and what the phone is doing with it now. From a game's Options.
 */
@Composable
internal fun SavesSheet(/** The game it was asked for from: first among a day's. */ game: RetroLibrary.Game? = null, /** Goes to a game just put back, to choose where to go on from; null where that can't be done from here. */ onOpen: ((RetroLibrary.Game) -> Unit)? = null, onClose: () -> Unit) {
    val context = LocalContext.current
    var address by remember { mutableStateOf<String?>(null) }
    var noNetwork by remember { mutableStateOf(false) }
    var opened by remember { mutableStateOf(false) }
    var said by remember { mutableStateOf<String?>(null) }
    var tick by remember { mutableIntStateOf(0) }
    var state by remember { mutableStateOf<RetroBags.State?>(null) }
    var read by remember { mutableStateOf(false) }
    /** What is said is that something didn't come about; [bad] is the work's own word for it, until it is done. */
    var badly by remember { mutableStateOf(false) }
    val listener = remember {
        object : GameDropServer.Listener {
            override fun onOpened() { opened = true }
            override fun onChanged(files: List<GameDropServer.Arrival>) {}
            override fun onSaves(words: String) { said = words; badly = false; if (words.isNotEmpty()) { tick++; android.util.Log.i("RetroBags", "sheet: $words") } }
        }
    }
    LaunchedEffect(Unit) {
        val started = withContext(Dispatchers.IO) { com.lumera.app.os.GameDropPage.open(context, listener) }
        if (started == null) noNetwork = true else { address = "$started#saves"; android.util.Log.i("RetroBags", "open $started") }
    }
    LaunchedEffect(tick) {
        state = withContext(Dispatchers.IO) { runCatching { RetroBags.state(context) }.getOrNull() }
        read = true
        android.util.Log.i("RetroBags", "here: ${state?.sum}")
    }
    DisposableEffect(Unit) { onDispose { com.lumera.app.os.GameDropPage.closed() } }
    // A stick or card in the box: a copy on it by itself, and back from it
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var stick by remember { mutableStateOf<RetroStick.State?>(null) }
    var stickTick by remember { mutableIntStateOf(0) }
    /** What the stick is at now ("Copying", "Putting back"), or null. */
    var stickAt by remember { mutableStateOf<String?>(null) }
    var wished by remember { mutableStateOf<Boolean?>(null) }
    var differ by remember { mutableIntStateOf(0) }
    /** The days on the stick, to put one back from. */
    var picking by remember { mutableStateOf(false) }
    /** The day chosen among them, to put all of it or one of its games back. */
    var day by remember { mutableStateOf<com.lumera.app.os.RetroBag.Copy?>(null) }
    var changed by remember { mutableStateOf(false) }
    LaunchedEffect(stickTick) {
        // (and one put in while the sheet is up)
        while (true) {
            val s = withContext(Dispatchers.IO) { runCatching { RetroStick.state(context) }.getOrNull() }
            if (stickAt == null) { stick = s; wished = null }
            kotlinx.coroutines.delay(4_000)
        }
    }
    var bad by remember { mutableStateOf(false) }
    /** The game put back just now, to go on to. */
    var opens by remember { mutableStateOf<RetroLibrary.Game?>(null) }
    val left = remember { java.util.concurrent.atomic.AtomicBoolean(false) }
    DisposableEffect(Unit) { onDispose { left.set(true) } }
    fun atStick(what: String, work: () -> String?) {
        if (stickAt != null) return
        stickAt = what
        bad = false
        opens = null
        // (it goes on, and is told, also where the sheet is closed meanwhile)
        AtStick.launch {
            val w = withContext(Dispatchers.IO) { runCatching(work).getOrElse { bad = true; "It didn\u2019t work. Nothing was changed" } }
            stickAt = null
            said = w ?: "Done"
            badly = bad
            android.util.Log.i("RetroStick", "sheet: $w")
            if (left.get()) com.lumera.app.overlay.NeonOverlayService.current?.showBanner(com.lumera.app.overlay.BannerNote(Glyph.Stick, if (bad) "Your saves need a look" else "Your saves", w ?: "Done"), holdMs = 6_000L)
            tick++; stickTick++
        }
    }
    val qr = remember(address) { address?.let { com.lumera.app.ui.profiles.qrCode(it, 360) } }
    val busy = said == "" && stickAt == null
    val waits = com.lumera.app.os.rememberOsWait(!read || busy)

    VeilsHome()
    Dialog(onDismissRequest = { if (day != null) day = null else if (picking) picking = false else onClose() }, properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnBackPress = true, dismissOnClickOutside = false)) {
        val doneButton = remember { FocusRequester() }
        // (the days gone again: the focus back where they were asked for)
        val daysButton = remember { FocusRequester() }
        var hadDays by remember { mutableStateOf(false) }
        LaunchedEffect(picking) { if (picking) hadDays = true else if (hadDays) { hadDays = false; com.lumera.app.os.OsFocus.whenThere(daysButton) } }
        // (a game is back: on to it is what comes next)
        val openButton = remember { FocusRequester() }
        LaunchedEffect(opens) { if (opens != null && onOpen != null && !picking) com.lumera.app.os.OsFocus.whenThere(openButton) }
        var inFocus by remember { mutableStateOf(false) }
        FocusOnceShown(doneButton) { inFocus }
        val view = androidx.compose.ui.platform.LocalView.current
        val blur = with(androidx.compose.ui.platform.LocalDensity.current) { 40.dp.toPx() }
        DisposableEffect(view) {
            val window = (view.parent as? androidx.compose.ui.window.DialogWindowProvider)?.window
            window?.setDimAmount(0f)
            blurBehind(window, blur)
            onDispose { }
        }
        // (the box stays awake while the phone has them)
        DisposableEffect(busy || stickAt != null) { view.keepScreenOn = busy || stickAt != null; onDispose { view.keepScreenOn = false } }
        val rise = rememberSheetRise()
        Box(Modifier.fillMaxSize().drawBehind { sheetNight(rise.value); pageLight(rise.value) }) {
            Column(Modifier.fillMaxSize().sheetWords(rise).padding(start = Side, end = Side, top = 40.dp, bottom = 32.dp)) {
                BasicText("Your saves, somewhere else too", style = TextStyle(fontFamily = OutfitFamily, fontSize = 28.sp, color = Color.White))
                Spacer(Modifier.height(6.dp))
                BasicText("Every classic game\u2019s saves as one file, GameCube and Wii too. Should the box break or start over, they come back from it.", style = TextStyle(fontFamily = OutfitFamily, fontSize = 15.sp, color = Soft))
                Spacer(Modifier.height(24.dp))
                Row(Modifier.weight(1f).fillMaxWidth()) {
                    // (the phone's way steps back while a day is chosen)
                    val phoneLit by androidx.compose.animation.core.animateFloatAsState(if (picking) 0.35f else 1f, tween(200), label = "SavesPhone")
                    Column(Modifier.width(400.dp).fillMaxHeight()) {
                        Row(Modifier.graphicsLayer { alpha = phoneLit }, verticalAlignment = Alignment.Top) {
                            Box(Modifier.size(148.dp).clip(RoundedCornerShape(16.dp)).background(Color.White).padding(10.dp), contentAlignment = Alignment.Center) {
                                if (qr != null) Image(qr.asImageBitmap(), "Code for the page", modifier = Modifier.fillMaxSize()) else if (!noNetwork) LookingDot()
                            }
                            Spacer(Modifier.width(22.dp))
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                BasicText("On your phone", style = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = 18.sp, color = Color.White))
                                BasicText("Scan to keep a copy, and to put it back any day.", style = TextStyle(fontFamily = OutfitFamily, fontSize = 14.sp, lineHeight = 19.sp, color = Soft))
                                BasicText(
                                    when {
                                        noNetwork -> "Connect the box to your network first"
                                        address != null -> "Or on a computer"
                                        else -> " "
                                    }, style = TextStyle(fontFamily = OutfitFamily, fontSize = 13.sp, lineHeight = 17.sp, color = Faint)
                                )
                                // (on a line of its own: it is read off the TV and typed)
                                address?.let { BasicText(it.removePrefix("http://"), style = TextStyle(fontFamily = OutfitFamily, fontSize = 15.sp, color = Color.White), maxLines = 1) }
                            }
                        }
                        // What there is to keep: the very games, on a shelf of their own
                        val s = state
                        Spacer(Modifier.height(20.dp))
                        BasicText(
                            when {
                                !read -> " "
                                s == null -> "The saves can\u2019t be read"
                                s.sum.games == 0 && s.sum.bytes == 0L -> "No saves yet"
                                else -> (if (s.sum.games == 1) "1 game" else "${s.sum.games} games") + " with saves here"
                            },
                            style = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = 18.sp, color = Color.White)
                        )
                        Spacer(Modifier.height(2.dp))
                        BasicText(
                            if (s == null) (if (read) "The box needs its root access for them" else " ")
                            else sizeSaid(s.sum.bytes) + " \u00B7 " + when {
                                s.taken == 0L -> "no copy on a phone yet"
                                s.newer -> "taken to a phone ${momentSaid(s.taken)}, newer since"
                                else -> "taken to a phone ${momentSaid(s.taken)}, nothing newer"
                            },
                            style = TextStyle(fontFamily = OutfitFamily, fontSize = 14.sp, color = Soft), maxLines = 1
                        )
                        Spacer(Modifier.height(10.dp))
                        val boxes = remember(s) { s?.games.orEmpty().map(::anyGameOf) }
                        val stands by androidx.compose.animation.core.animateFloatAsState(if (boxes.isEmpty()) 0f else 1f, tween(240), label = "SavesShelf")
                        if (boxes.isNotEmpty()) QuietShelf(boxes, 88.dp, Color(0xFF6FA0FF), Modifier.fillMaxWidth().graphicsLayer { alpha = stands }, others = (s!!.sum.games - boxes.size).coerceAtLeast(0))
                    }
                    Spacer(Modifier.width(44.dp))
                    Crossfade(if (!picking) null else true to day, Modifier.weight(1f), animationSpec = tween(200), label = "SavesDays") { step ->
                    if (step != null) {
                        val of = step.second
                        if (of == null) CopyDays(stick, { picking = false; day = null }, Modifier.fillMaxWidth()) { day = it }
                        else DayGames(of, game, gone = stick?.stick == null, { picking = false; day = null }, Modifier.fillMaxWidth()) { one, its ->
                            val app = context.applicationContext
                            picking = false
                            day = null
                            atStick(if (one == null) "Putting back from ${dayOf(of)}" else "Putting back ${one.name}") {
                                val r = RetroStick.putBack(app, of, one?.id)
                                differ = r.plan?.left?.count { it.puts.isNotEmpty() } ?: 0
                                changed = false
                                if (r.problem != null) bad = true
                                if ((r.plan?.let { it.games + it.beside } ?: 0) > 0) opens = its
                                listOfNotNull(r.plan?.let { if (one == null) RetroBags.words(it) else RetroBags.words(it, one.name) }, r.problem).joinToString(" \u00B7 ")
                            }
                        }
                    } else Column(Modifier.fillMaxWidth()) {
                        BasicText("On a stick in the box", style = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = 18.sp, color = Color.White))
                        Spacer(Modifier.height(12.dp))
                        // The stick's own row: whether it keeps a copy by itself, and how the last one went
                        val st = stick
                        val on = wished ?: (st?.on == true)
                        // (down from it is the way back from that stick, whichever button lies nearest)
                        StickRow(st, on, stickAt, Modifier.focusProperties { down = if (st?.stick != null && st.copies.isNotEmpty()) daysButton else FocusRequester.Default }) {
                            val to = st?.stick ?: return@StickRow
                            if (stickAt != null) return@StickRow
                            wished = !on
                            val app = context.applicationContext
                            if (on) { scope.launch { withContext(Dispatchers.IO) { RetroStick.choose(app, null) }; stickTick++ } }
                            else atStick("Copying to ${to.label}") {
                                RetroStick.choose(app, to)
                                val why = RetroStick.now(app)
                                // (a stick that can't be written to is no place for them: as it was)
                                if (why != null && why != RetroStick.NONE_YET) { RetroStick.choose(app, null); bad = true; why } else why ?: "A copy is on ${to.label}. New ones come by themselves after you play"
                            }
                        }
                        // The way back from it, right under it
                        val from = st?.stick?.takeIf { st.copies.isNotEmpty() }
                        if (from != null || differ > 0 || opens != null) {
                            Spacer(Modifier.height(12.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                opens?.let { g -> if (onOpen != null) Box(Modifier.focusRequester(openButton)) { SheetButton("Choose where to start", primary = true) { if (stickAt == null) onOpen(g) } } }
                                if (from != null) Box(Modifier.focusRequester(daysButton)) { SheetButton("Put back from it") { if (stickAt == null) picking = true } }
                                // (what the box had another of stayed: the file's instead, and back again)
                                if (differ > 0) SheetButton(if (changed) "The box\u2019s own again" else if (differ == 1) "Use the copy\u2019s for that one" else "Use the copy\u2019s for those $differ") {
                                    val app = context.applicationContext
                                    val undo = changed
                                    atStick(if (undo) "Changing back" else "Changing") { val (ok, words) = RetroBags.change(app, undo); if (ok) changed = !undo else bad = true; words }
                                }
                            }
                        }
                        Spacer(Modifier.height(18.dp))
                        // (a copy just taken is said by the row above it, once)
                        // (three lines' room kept for it, as long as what came of a file can be: nothing moves as the phone begins)
                        Box(Modifier.height(64.dp), contentAlignment = Alignment.TopStart) {
                            Crossfade(if (stickAt != null) stickAt!! else if (busy && waits) "At it with your phone" else (if (on && !badly && said == "A copy is on ${st?.stick?.label}. New ones come by themselves after you play") "" else said.orEmpty()).ifEmpty { if (opened && !busy) "The page is open on your phone" else "" }, animationSpec = tween(220), label = "SavesSaid") { w ->
                                if (w.isNotEmpty()) Row(verticalAlignment = Alignment.CenterVertically) {
                                    if (busy || stickAt != null) { LookingDot(); Spacer(Modifier.width(10.dp)) }
                                    // (bad news is not in the colour of good news)
                                    else if (badly) { Box(Modifier.size(7.dp).background(Color(0xFFFF7A6B), androidx.compose.foundation.shape.CircleShape)); Spacer(Modifier.width(10.dp)) }
                                    BasicText(w, style = TextStyle(fontFamily = OutfitFamily, fontSize = 16.sp, lineHeight = 21.sp, color = if (busy || stickAt != null) Soft else if (badly) Color.White else OsChosen), maxLines = 3)
                                }
                            }
                        }
                    }
                    }
                }
                Spacer(Modifier.height(10.dp))
                if (picking) Row(Modifier.height(48.dp), horizontalArrangement = Arrangement.spacedBy(26.dp), verticalAlignment = Alignment.CenterVertically) {
                    SheetHint("OK", if (day == null) "Choose" else "Put back")
                    SheetHint("Back", if (day == null) "Not now" else "Other days")
                } else Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(Modifier.focusRequester(doneButton).onFocusChanged { inFocus = it.hasFocus }) { SheetButton("Done", primary = true) { onClose() } }
                }
            }
        }
    }
}

/** The day [copy] is of, as it is said: "Tonight", "Yesterday", "Tuesday", "28 December". */
private fun dayOf(copy: com.lumera.app.os.RetroBag.Copy): String {
    val day = runCatching { java.time.LocalDate.parse(copy.day) }.getOrNull() ?: return copy.day
    val today = java.time.LocalDate.now()
    val ago = java.time.temporal.ChronoUnit.DAYS.between(day, today)
    return when {
        ago == 0L -> "today"
        ago == 1L -> "yesterday"
        ago in 2..6 -> day.dayOfWeek.getDisplayName(java.time.format.TextStyle.FULL, java.util.Locale.ENGLISH)
        else -> "${day.dayOfMonth} ${day.month.getDisplayName(java.time.format.TextStyle.FULL, java.util.Locale.ENGLISH)}"
    }
}

private fun gamesSaid(n: Int) = if (n == 1) "1 game" else "$n games"

/** The days there are copies of on the stick, the newest first: OK puts that day's saves back among the box's own. */
@OptIn(androidx.tv.material3.ExperimentalTvMaterial3Api::class, androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
private fun CopyDays(s: RetroStick.State?, onGone: () -> Unit, modifier: Modifier, onPick: (com.lumera.app.os.RetroBag.Copy) -> Unit) {
    val copies = s?.copies.orEmpty()
    // (the stick pulled out meanwhile: there is nothing to choose between)
    LaunchedEffect(copies.isEmpty()) { if (copies.isEmpty()) onGone() }
    val first = remember { FocusRequester() }
    var has by remember { mutableStateOf(false) }
    FocusOnceShown(first) { has }
    val come = remember { androidx.compose.animation.core.Animatable(0f) }
    LaunchedEffect(Unit) { come.animateTo(1f, tween(200)); android.util.Log.i("RetroStick", "days: ${copies.size}") }
    Column(modifier.graphicsLayer { alpha = come.value }.onFocusChanged { if (it.hasFocus) has = true }) {
        BasicText("From which day", style = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = 18.sp, color = Color.White))
        Spacer(Modifier.height(4.dp))
        BasicText("What the box lacks comes back, and nothing here is written over.", style = TextStyle(fontFamily = OutfitFamily, fontSize = 15.sp, color = Soft))
        Spacer(Modifier.height(16.dp))
        val along = androidx.compose.foundation.rememberScrollState()
        Column(Modifier.weight(1f).softEnds(top = { along.canScrollBackward }, foot = { along.canScrollForward }).verticalScroll(along), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            copies.forEachIndexed { i, c ->
                androidx.compose.runtime.key(c.name) {
                    PickRow(
                        dayOf(c).replaceFirstChar { it.uppercase() }, listOfNotNull(if (c.box != s?.box) "another box" else null, gamesSaid(c.games), sizeSaid(c.bytes)).joinToString(" \u00B7 "),
                        if (i == 0) Modifier.focusRequester(first) else Modifier
                    ) { onPick(c) }
                }
            }
        }
    }
}

/** What is in the copy of one day: all of it, or one game alone. */
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
private fun DayGames(copy: com.lumera.app.os.RetroBag.Copy, asked: RetroLibrary.Game?, gone: Boolean, onGone: () -> Unit, modifier: Modifier, onPick: (com.lumera.app.os.RetroBag.In?, RetroLibrary.Game?) -> Unit) {
    val context = LocalContext.current
    LaunchedEffect(gone) { if (gone) onGone() }
    var games by remember { mutableStateOf<List<Pair<com.lumera.app.os.RetroBag.In, RetroLibrary.Game?>>?>(null) }
    var none by remember { mutableStateOf(false) }
    LaunchedEffect(copy.name) {
        val l = withContext(Dispatchers.IO) {
            runCatching { RetroStick.gamesIn(context, copy) }.getOrNull()?.let { all ->
                // (each with its own game of the library: by its file, as the saves are named)
                val by = RetroLibrary.now.games.associateBy { com.lumera.app.os.RetroStage.folderOf(it.console.short) + "/" + java.io.File(it.path).nameWithoutExtension }
                all.map { it to (by[it.id] ?: RetroLibrary.now.games.firstOrNull { g -> g.console.short == it.console.replace('_', ' ') && g.name == it.name }) }
                    // (the one it was asked for from stands first)
                    .sortedBy { it.second == null || it.second?.path != asked?.path }
            }
        }
        games = l.orEmpty()
        none = l == null
    }
    DisposableEffect(copy.name) { onDispose { val app = Thread { RetroStick.leftAlone() }; app.start() } }
    val waits = com.lumera.app.os.rememberOsWait(games == null)
    val first = remember { FocusRequester() }
    var has by remember { mutableStateOf(false) }
    FocusOnceShown(first) { has }
    Column(modifier.onFocusChanged { if (it.hasFocus) has = true }) {
        BasicText("From ${dayOf(copy)}", style = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = 18.sp, color = Color.White))
        Spacer(Modifier.height(12.dp))
        PickRow("Everything", gamesSaid(copy.games), Modifier.focusRequester(first)) { onPick(null, null) }
        Spacer(Modifier.height(14.dp))
        // (a word where the games will stand, while the stick is read)
        Box(Modifier.height(20.dp)) {
            val l = games
            BasicText(
                if (l == null) (if (waits) "Looking at what is in it" else " ") else if (none) "The stick couldn\u2019t be read" else if (l.size < 2) " " else "Or one of them alone",
                style = TextStyle(fontFamily = OutfitFamily, fontSize = 14.sp, color = Soft), maxLines = 1
            )
        }
        Spacer(Modifier.height(6.dp))
        val l = games.orEmpty()
        val come by androidx.compose.animation.core.animateFloatAsState(if (l.size < 2) 0f else 1f, tween(220), label = "DayGames")
        val along = androidx.compose.foundation.lazy.rememberLazyListState()
        if (l.size > 1) LazyColumn(Modifier.weight(1f).graphicsLayer { alpha = come }.softEnds(top = { along.canScrollBackward }, foot = { along.canScrollForward }), state = along, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(l, key = { it.first.id }) { (g, own) ->
                PickRow(g.name, own?.console?.name ?: g.console.replace('_', ' '), Modifier, lead = { Box(Modifier.size(38.dp, 30.dp), contentAlignment = Alignment.Center) { if (own != null) ClassicBox(own, Modifier.fillMaxSize()) else NeonGlyph(Glyph.Gamepad, it.copy(alpha = 0.7f), Modifier.size(20.dp), plain = true) } }) { onPick(g, own) }
            }
        }
    }
}

/** One thing to put back, and what there is of it: bare glass, white in focus. */
@OptIn(androidx.tv.material3.ExperimentalTvMaterial3Api::class)
@Composable
private fun PickRow(name: String, note: String, modifier: Modifier, lead: (@Composable (Color) -> Unit)? = null, onClick: () -> Unit) {
    androidx.tv.material3.Surface(
        onClick = onClick, modifier = modifier.fillMaxWidth().height(42.dp),
        shape = androidx.tv.material3.ClickableSurfaceDefaults.shape(shape = RoundedCornerShape(14.dp)), scale = androidx.tv.material3.ClickableSurfaceDefaults.scale(focusedScale = 1f, pressedScale = 0.985f),
        colors = androidx.tv.material3.ClickableSurfaceDefaults.colors(
            containerColor = Color.White.copy(alpha = 0.06f), contentColor = Color.White, focusedContainerColor = Color.White, focusedContentColor = Color(0xFF0A1022),
            pressedContainerColor = Color.White, pressedContentColor = Color(0xFF0A1022)
        )
    ) {
        val ink = androidx.tv.material3.LocalContentColor.current
        Row(Modifier.fillMaxSize().padding(start = if (lead == null) 16.dp else 10.dp, end = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            if (lead != null) { lead(ink); Spacer(Modifier.width(12.dp)) }
            BasicText(name, style = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = 16.sp, color = ink), maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            Spacer(Modifier.width(12.dp))
            BasicText(note, style = TextStyle(fontFamily = OutfitFamily, fontSize = 14.sp, color = ink.copy(alpha = 0.68f)), maxLines = 1)
        }
    }
}

/** A stick or card in the box, and whether a copy comes on it by itself; with none, that one could. */
@OptIn(androidx.tv.material3.ExperimentalTvMaterial3Api::class)
@Composable
private fun StickRow(s: RetroStick.State?, on: Boolean, at: String?, modifier: Modifier = Modifier, onClick: () -> Unit) {
    // (its room is kept until it is known what is in the box)
    Box(modifier.fillMaxWidth().height(58.dp)) {
        if (s == null) return@Box
        if (s.stick == null) {
            BasicText(
                if (s.missing != null) "${s.missing} isn\u2019t in the box. Put it back in, and the copies go on by themselves" else "Leave a USB stick or a memory card in the box, and a copy can come on it by itself after you play",
                style = TextStyle(fontFamily = OutfitFamily, fontSize = 14.sp, lineHeight = 19.sp, color = Soft), maxLines = 2
            )
            return@Box
        }
        var focused by remember { mutableStateOf(false) }
        val lit by androidx.compose.animation.core.animateFloatAsState(if (focused) 1f else 0f, tween(140), label = "StickLit")
        val shape = RoundedCornerShape(16.dp)
        androidx.tv.material3.Surface(
            onClick = onClick, modifier = Modifier.fillMaxSize().onFocusChanged { focused = it.isFocused },
            shape = androidx.tv.material3.ClickableSurfaceDefaults.shape(shape = shape), scale = androidx.tv.material3.ClickableSurfaceDefaults.scale(focusedScale = 1f, pressedScale = 0.985f),
            colors = androidx.tv.material3.ClickableSurfaceDefaults.colors(
                containerColor = Color.White.copy(alpha = 0.06f), contentColor = Color.White, focusedContainerColor = Color.White, focusedContentColor = Color(0xFF0A1022),
                pressedContainerColor = Color.White, pressedContentColor = Color(0xFF0A1022)
            )
        ) {
            val ink = androidx.tv.material3.LocalContentColor.current
            Row(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    BasicText("A copy on ${s.stick.label} by itself", style = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = 15.sp, color = ink), maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    BasicText(
                        when {
                            on && s.problem != null && at == null -> s.problem
                            on && s.newest > 0L -> "Last one ${momentSaid(s.newest)} \u00B7 the last ${RetroStick.MOST} days are kept"
                            on -> "After you have played"
                            s.newest > 0L -> "There is one from ${momentSaid(s.newest)} on it"
                            s.copies.isNotEmpty() -> "${gamesSaid(s.copies.first().games)} from another box on it. They stay there"
                            else -> "After you have played, the last ${RetroStick.MOST} days kept"
                        },
                        style = TextStyle(fontFamily = OutfitFamily, fontSize = 13.sp, color = ink.copy(alpha = 0.68f)), maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.width(14.dp))
                com.lumera.app.os.OsSwitch(on, { lit })
            }
        }
    }
}

private fun sizeSaid(bytes: Long): String = when {
    bytes >= 1_000_000_000L -> String.format(java.util.Locale.ENGLISH, "%.1f GB", bytes / 1e9)
    bytes >= 1_000_000L -> "${bytes / 1_000_000L} MB"
    else -> "${maxOf(1L, bytes / 1000L)} KB"
}
