package com.lumera.app.launcher

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.lumera.app.os.GameDrop
import com.lumera.app.os.GameDropServer
import com.lumera.app.os.GameUsb
import com.lumera.app.os.RetroLibrary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val Soft = Color.White.copy(alpha = 0.7f)
private val Faint = Color.White.copy(alpha = 0.5f)
// (the OS's one done colour, cyan, as "Connected" in pairing; games critic 4)
private val Good = OsChosen
private val Warm = Color(0xFFFFB86B)
private val Cyan = Color(0xFF39C4FF)

/**
 * Neon Tokyo OS: the Games tab's "Add games". A page on the box's own network, opened from the
 * code on a phone or by its address on a computer, takes game files (a whole folder from a
 * computer); here each one is seen arriving, told apart by its console, and on Games the moment
 * it is in, its box art with it. Home blurs into light under it, as under every full sheet.
 */
@Composable
internal fun GameDropSheet(/** The console it was asked for from: a disc or a zip that doesn't say its own is its. */ console: RetroLibrary.Console? = null, onClose: () -> Unit) {
    DisposableEffect(console) { com.lumera.app.os.GameDropPage.wanted = console?.let { GameDrop.folderOf(it.short) }; onDispose { com.lumera.app.os.GameDropPage.wanted = null } }
    val context = LocalContext.current
    var address by remember { mutableStateOf<String?>(null) }
    var noNetwork by remember { mutableStateOf(false) }
    var opened by remember { mutableStateOf(false) }
    var arrivals by remember { mutableStateOf(emptyList<GameDropServer.Arrival>()) }
    var onBox by remember { mutableStateOf(0) }
    var receiving by remember { mutableStateOf(false) }
    val listener = remember {
        object : GameDropServer.Listener {
            override fun onOpened() { if (!opened) { opened = true; android.util.Log.i("GameDrop", "page opened") } }
            override fun onChanged(files: List<GameDropServer.Arrival>) { arrivals = files }
            override fun onReceiving(now: Boolean) { receiving = now }
        }
    }
    // (the screen kept on while a file arrives: the screensaver coming over the sheet half way
    // through a big disc would leave the box looking idle while it works)
    val view = androidx.compose.ui.platform.LocalView.current
    DisposableEffect(receiving) {
        view.keepScreenOn = receiving
        onDispose { view.keepScreenOn = false }
    }
    LaunchedEffect(Unit) {
        // (the page kept up between openings: the same address, and what is still on its way goes on)
        val started = withContext(Dispatchers.IO) { com.lumera.app.os.GameDropPage.open(context, listener) }
        if (started == null) {
            noNetwork = true
            android.util.Log.i("GameDrop", "open: no network")
        } else {
            address = started
            android.util.Log.i("GameDrop", "open $started")
        }
    }
    DisposableEffect(Unit) { onDispose { com.lumera.app.os.GameDropPage.closed(); android.util.Log.i("GameDrop", "closed") } }
    val qr = remember(address) { address?.let { com.lumera.app.ui.profiles.qrCode(it, 360) } }
    val retroArch = remember { OsGamesRetro.installed(context) }

    // A USB stick: in the box now, or plugged in while the sheet is up
    var sticks by remember { mutableStateOf(GameUsb.sticks(context)) }
    var usbRows by remember { mutableStateOf(emptyList<GameDropServer.Arrival>()) }
    var usbBusy by remember { mutableStateOf<String?>(null) }
    // (and while a stick's games are read in: the screensaver over a long import read as a box gone idle)
    DisposableEffect(usbBusy != null) {
        if (usbBusy != null) view.keepScreenOn = true
        onDispose { if (!receiving) view.keepScreenOn = false }
    }
    var usbNote by remember { mutableStateOf<String?>(null) }
    DisposableEffect(Unit) {
        val receiver = object : android.content.BroadcastReceiver() {
            override fun onReceive(c: android.content.Context, i: android.content.Intent) {
                sticks = GameUsb.sticks(context)
                android.util.Log.i("GameUsb", "sticks: ${sticks.joinToString { it.label }.ifEmpty { "none" }}")
            }
        }
        val filter = android.content.IntentFilter().apply {
            addAction(android.content.Intent.ACTION_MEDIA_MOUNTED)
            addAction(android.content.Intent.ACTION_MEDIA_UNMOUNTED)
            addAction(android.content.Intent.ACTION_MEDIA_EJECT)
            addAction(android.content.Intent.ACTION_MEDIA_REMOVED)
            addDataScheme("file")
        }
        runCatching { androidx.core.content.ContextCompat.registerReceiver(context, receiver, filter, androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED) }
        onDispose { runCatching { context.unregisterReceiver(receiver) } }
    }
    val main = remember { android.os.Handler(android.os.Looper.getMainLooper()) }
    fun stickDone(label: String, found: List<GameUsb.Found>?, result: Pair<Int, Int>?) {
        usbNote = when {
            found == null -> "The box couldn't open it. Send them from a phone or computer instead."
            found.isEmpty() -> "No games on it"
            result == null -> null
            result.first > 0 && result.second > 0 -> "${result.first} added from $label, ${result.second} already here"
            result.first > 0 -> if (result.first == 1) "1 game added from $label" else "${result.first} games added from $label"
            result.second > 0 -> "Everything on it is already in Games"
            else -> "No games the box plays on it"
        }
        usbBusy = null
        android.util.Log.i("GameUsb", "done: ${usbNote ?: ""}")
    }
    fun readStick(label: String, look: () -> List<GameUsb.Found>?) {
        usbBusy = label
        usbNote = null
        android.util.Log.i("GameUsb", "reading $label")
        // (on a thread of its own with the box kept awake, so closing the sheet or the box going
        // to sleep half way never leaves a stick half read and the library unread; function
        // critic 4)
        val app = context.applicationContext
        Thread({
            val lock = app.getSystemService(android.os.PowerManager::class.java)
                ?.newWakeLock(android.os.PowerManager.PARTIAL_WAKE_LOCK, "neon:usb-games")
                ?.apply { setReferenceCounted(false); acquire(3 * 60 * 60_000L) }
            var found: List<GameUsb.Found>? = null
            var result: Pair<Int, Int>? = null
            try {
                found = runCatching { look() }.getOrNull()
                result = found?.takeIf { it.isNotEmpty() }?.let { f -> GameUsb.import(app, f) { rows -> main.post { usbRows = rows } } }
            } finally {
                if (result != null && result.first > 0) RetroLibrary.dropped(app)
                runCatching { lock?.release() }
            }
            val f = found
            val r = result
            main.post { stickDone(label, f, r) }
        }, "usb-games").start()
    }
    // How many games the box has had sent, read again as each one lands
    val done = arrivals.count { it.done } + usbRows.count { it.done }
    LaunchedEffect(done) {
        onBox = withContext(Dispatchers.IO) { GameDrop.playable(GameDrop.list(context)).size }
    }
    // (said once drawn, for the CI: round 39's shot came while two of three rows were still to draw)
    LaunchedEffect(arrivals.size, done) {
        if (arrivals.isNotEmpty()) { withFrameNanos { }; android.util.Log.i("GameDrop", "sheet: ${arrivals.size} arriving, $done in") }
    }
    val askStick = rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()) { res ->
        val tree = res.data?.data
        if (res.resultCode == android.app.Activity.RESULT_OK && tree != null) {
            GameUsb.keepGrant(context, tree)
            readStick(sticks.firstOrNull { it.uuid != null && it.uuid.equals(GameUsb.treeVolume(tree), ignoreCase = true) }?.label ?: "the USB stick") { GameUsb.scan(context, tree) }
        } else android.util.Log.i("GameUsb", "not let in")
    }
    fun fromStick(stick: GameUsb.Stick) {
        if (usbBusy != null) return
        if (GameUsb.demo) { android.util.Log.i("GameUsb", "reading ${stick.label} (demo)"); return }
        val tree = GameUsb.granted(context, stick)
        val ask = if (tree == null) GameUsb.askIntent(context, stick) else null
        when {
            tree != null -> readStick(stick.label) { GameUsb.scan(context, tree) }
            ask != null -> runCatching { askStick.launch(ask) }.onFailure { readStick(stick.label) { GameUsb.scanAsRoot() } }
            else -> readStick(stick.label) { GameUsb.scanAsRoot() }
        }
    }

    VeilsHome()
    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnBackPress = true, dismissOnClickOutside = false)
    ) {
        val doneButton = remember { FocusRequester() }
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
        val rise = rememberSheetRise()
        Box(
            Modifier.fillMaxSize().drawBehind {
                sheetNight(rise.value)
            }
        ) {
            // (Done inside the TV's title-safe edge, 5 % from the foot; whole-OS round 54)
            Column(Modifier.fillMaxSize().sheetWords(rise).padding(start = Side, end = Side, top = 40.dp, bottom = 32.dp)) {
                BasicText(if (console == null) "Add games" else "Add ${console.name} games", style = TextStyle(fontFamily = OutfitFamily, fontSize = 28.sp, color = Color.White))
                Spacer(Modifier.height(6.dp))
                BasicText(
                    "Each one stands here as it arrives, then on its console\u2019s own shelf.",
                    style = TextStyle(fontFamily = OutfitFamily, fontSize = 15.sp, color = Soft)
                )
                Spacer(Modifier.height(24.dp))
                Row(Modifier.weight(1f).fillMaxWidth()) {
                    // Where to send them from: the code for a phone, the address for a computer
                    Column(Modifier.width(400.dp)) {
                        Row(verticalAlignment = Alignment.Top) {
                            Box(
                                Modifier.size(148.dp).clip(RoundedCornerShape(16.dp)).background(Color.White).padding(10.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                if (qr != null) Image(qr.asImageBitmap(), "Code for the page", modifier = Modifier.fillMaxSize())
                                else if (!noNetwork) LookingDot()
                            }
                            Spacer(Modifier.width(22.dp))
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                BasicText("From your phone", style = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = 18.sp, color = Color.White))
                                BasicText("Scan, and drop your games on the page. A\u00A0whole folder is fine.", style = TextStyle(fontFamily = OutfitFamily, fontSize = 14.sp, lineHeight = 19.sp, color = Soft))
                                // (the address on a line of its own: it is read off the TV and typed)
                                BasicText(
                                    when {
                                        noNetwork -> "Connect the box to your network first"
                                        address != null -> "Or on a computer"
                                        else -> "Starting\u2026"
                                    },
                                    style = TextStyle(fontFamily = OutfitFamily, fontSize = 13.sp, color = Faint), modifier = Modifier.padding(top = 4.dp)
                                )
                                address?.let { BasicText(it.removePrefix("http://"), style = TextStyle(fontFamily = OutfitFamily, fontSize = 17.sp, color = Color.White), maxLines = 1) }
                            }
                        }
                        Spacer(Modifier.height(30.dp))
                        BasicText("From a USB stick", style = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = 18.sp, color = Color.White))
                        Spacer(Modifier.height(10.dp))
                        val stick = sticks.firstOrNull()
                        when {
                            usbBusy != null -> Row(verticalAlignment = Alignment.CenterVertically) {
                                LookingDot()
                                Spacer(Modifier.width(10.dp))
                                BasicText("Reading $usbBusy", style = TextStyle(fontFamily = OutfitFamily, fontSize = 15.sp, color = Soft), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            stick != null -> SheetButton("Add the games on ${stick.label}") { fromStick(stick) }
                            else -> BasicText("Plug one in with games on it", style = TextStyle(fontFamily = OutfitFamily, fontSize = 15.sp, color = Soft))
                        }
                        usbNote?.let {
                            Spacer(Modifier.height(6.dp))
                            BasicText(it, style = TextStyle(fontFamily = OutfitFamily, fontSize = 12.sp, color = Faint), maxLines = 2)
                        }
                        Spacer(Modifier.height(26.dp))
                        BasicText(
                            "From NES and Game Boy to PlayStation and PSP. A PlayStation\u2019s BIOS finds its own place.",
                            style = TextStyle(fontFamily = OutfitFamily, fontSize = 12.sp, color = Faint, lineHeight = 17.sp)
                        )
                    }
                    Spacer(Modifier.width(44.dp))
                    // What has come and is coming
                    Column(Modifier.weight(1f).fillMaxHeight()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            BasicText(if (arrivals.isEmpty() && usbRows.isEmpty()) "Your next games" else "Just in", style = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = 18.sp, color = Color.White))
                            Spacer(Modifier.width(10.dp))
                            if (address != null && usbBusy == null && arrivals.none { !it.done && it.problem == null && !it.paused }) LookingDot()
                            Spacer(Modifier.weight(1f))
                            // (games and a console's BIOS counted apart: round 42 read "2 games" over
                            // three rows, one of them a BIOS)
                            val bios = (arrivals + usbRows).count { it.done && it.console == GameDrop.BIOS_FOLDER }
                            if (onBox > 0) BasicText(
                                (if (onBox == 1) "1 game on the box" else "$onBox games on the box") + (if (bios > 0) " · $bios BIOS" else ""),
                                style = TextStyle(fontFamily = OutfitFamily, fontSize = 12.sp, color = Faint)
                            )
                        }
                        Spacer(Modifier.height(18.dp))
                        val shownRows = arrivals + usbRows
                        // (the newest first, on the glass; a BIOS is no game and stands only in the words)
                        ArrivalShelf(shownRows.filter { it.console != GameDrop.BIOS_FOLDER && it.problem == null }.reversed(), console, Modifier.fillMaxWidth())
                        Spacer(Modifier.height(14.dp))
                        if (shownRows.isEmpty()) {
                            BasicText(
                                if (opened) "The page is open. Drop a game on it" else "They fill up here as they come, each in its console\u2019s own box",
                                style = TextStyle(fontFamily = OutfitFamily, fontSize = 14.sp, color = Soft)
                            )
                        } else {
                            Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                                shownRows.takeLast(4).reversed().forEach { a -> ArrivalRow(a) }
                            }
                        }
                        if (!retroArch) {
                            Spacer(Modifier.height(16.dp))
                            BasicText(
                                "RetroArch plays them: get it from the store, and the games here are ready in it",
                                style = TextStyle(fontFamily = OutfitFamily, fontSize = 12.sp, color = Warm)
                            )
                        }
                    }
                }
                // Done at the sheet's foot, on its keyline, as every other sheet has it, standing
                // for Back's "Close" too (round 46: it stood under the right column, round 43 read
                // Done and "Back Close" as two ways out)
                Spacer(Modifier.height(10.dp))
                Box(Modifier.focusRequester(doneButton).onFocusChanged { inFocus = it.hasFocus }) {
                    SheetButton("Done", primary = true) { onClose() }
                }
            }
        }
    }
}

/** Whether RetroArch is on the box, for the sheet's word on what plays the games. */
private object OsGamesRetro {
    fun installed(context: android.content.Context): Boolean =
        com.lumera.app.os.OsGames.demo || com.lumera.app.os.OsGames.services.first { it.name == "RetroArch" }.packages.any { p ->
            runCatching { context.packageManager.getPackageInfo(p, 0) }.isSuccess
        }
}

/** The glass the games land on: each fills up in its console's own box as it comes, and stands there in its film once it is in. */
@Composable
private fun ArrivalShelf(files: List<GameDropServer.Arrival>, console: RetroLibrary.Console?, modifier: Modifier) {
    // (a disc comes as its sheet and its tracks, each a file: one box for all of them)
    val rows = remember(files) {
        files.groupBy { RetroLibrary.shortName(it.name.substringBeforeLast('.')) }.values.map { l ->
            l.last().copy(total = l.sumOf { it.total }, got = l.sumOf { it.got }, done = l.all { it.done }, console = l.firstNotNullOfOrNull { it.console })
        }
    }
    val tall = 138.dp
    val light = rows.firstOrNull()?.console?.let { GameDrop.consoleOf(it)?.color }?.let { com.lumera.app.os.glowOf(it, it) } ?: Cyan
    val lit by animateFloatAsState(if (rows.any { !it.done }) 1f else 0.4f, tween(400), label = "ArrivalLight")
    androidx.compose.foundation.layout.BoxWithConstraints(modifier.height(tall + ShelfUnder).drawBehind { glassShelf(tall.toPx(), 0f, size.width, light, if (rows.isEmpty()) null else 70.dp.toPx(), lit) }) {
        val wide = maxWidth
        Row(Modifier.height(tall), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.Bottom) {
            if (rows.isEmpty()) for (c in if (console != null) List(3) { console.short } else listOf("SNES", "NES", "GBA")) {
                val at = boxSize(c, "", tall)
                Box(Modifier.size(at.width, at.height).drawBehind { boxOutline(Color.White.copy(alpha = 0.26f)) })
            }
            var room = wide + 16.dp
            for (a in rows) {
                val at = boxSize(a.console?.let { GameDrop.consoleOf(it)?.short } ?: "", a.name, tall)
                room -= at.width + 16.dp
                if (room < 0.dp) break
                androidx.compose.runtime.key(a.name) { ArrivalBox(a, at) }
            }
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.boxOutline(color: Color) = drawRoundRect(
    color, cornerRadius = CornerRadius(5.dp.toPx()),
    style = androidx.compose.ui.graphics.drawscope.Stroke(1.2.dp.toPx(), pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 5.dp.toPx())))
)

/** One game on its way: its box drawn in light, its front coming up in it from the foot as the file comes. */
@Composable
private fun ArrivalBox(a: GameDropServer.Arrival, size: androidx.compose.ui.unit.DpSize) {
    val name = remember(a.name) { RetroLibrary.shortName(a.name.substringBeforeLast('.')) }
    val console = a.console?.let { GameDrop.consoleOf(it) }
    val game = RetroLibrary.now.games.firstOrNull { it.name == name && (console == null || it.console.short == console.short) }
    val art = if (game != null) rememberClassicArt(game) else null
    val color = console?.color ?: Color(0xFF6C7FA8)
    val part by animateFloatAsState(if (a.done) 1f else if (a.total > 0) (a.got.toFloat() / a.total).coerceIn(0f, 1f) else 0f, tween(240), label = "ArrivalFill")
    // (it is in: it lifts off the glass and sets itself down)
    val hop = remember { androidx.compose.animation.core.Animatable(0f) }
    val was = remember { booleanArrayOf(a.done) }
    LaunchedEffect(a.done) {
        if (a.done && !was[0] && !com.lumera.app.os.OsAccess.still) hop.animateTo(0f, androidx.compose.animation.core.keyframes { durationMillis = 260; 0f at 0; -6f at 110; 0f at 260 })
        was[0] = a.done
    }
    val foot = rememberFoot(art)
    Box(Modifier.size(size.width, size.height).graphicsLayer { translationY = hop.value.dp.toPx() }.drawBehind { if (part > 0f) onGlass(foot, color, 0.3f) }.clip(RoundedCornerShape(5.dp)).drawWithContent {
        val y = this.size.height * (1f - part)
        clipRect(top = y) { this@drawWithContent.drawContent() }
        if (part >= 1f) shrinkWrap(this.size.width, this.size.height, 0f)
        else {
            boxOutline(Color.White.copy(alpha = 0.4f))
            if (part > 0f) drawRect(Color.White.copy(alpha = 0.9f), androidx.compose.ui.geometry.Offset(0f, y), Size(this.size.width, 1.4.dp.toPx()))
        }
    }) {
        if (art != null) Image(art, name, contentScale = androidx.compose.ui.layout.ContentScale.Crop, modifier = Modifier.fillMaxSize())
        else PlainBox(color, name, console?.let { if (size.width < 120.dp) it.short else it.name }.orEmpty(), null, Modifier.fillMaxSize(), low = size.height < 115.dp)
    }
}

/** One file: its name, its console once known, and how far it has come. */
@Composable
private fun ArrivalRow(a: GameDropServer.Arrival) {
    val part = if (a.total > 0) (a.got.toFloat() / a.total).coerceIn(0f, 1f) else 0f
    val shown by animateFloatAsState(part, tween(240), label = "ArrivalPart")
    Column(
        Modifier
            .fillMaxWidth()
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BasicText(
                // (a BIOS by what it is for: round 43 read the raw "scph5501")
                (if (a.console == GameDrop.BIOS_FOLDER) GameDrop.biosName(a.name) else null)
                    ?: RetroLibrary.shortName(a.name.substringBeforeLast('.')),
                style = TextStyle(fontFamily = OutfitFamily, fontSize = 15.sp, color = Color.White),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            a.console?.let { c ->
                Spacer(Modifier.width(8.dp))
                // (a column of its own, grey: what isn't pressed isn't blue; visual critic 10)
                Box(Modifier.widthIn(min = 62.dp).clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.12f)).padding(horizontal = 8.dp, vertical = 2.dp), contentAlignment = Alignment.Center) {
                    BasicText(c.uppercase(), style = TextStyle(fontFamily = OutfitFamily, fontSize = 10.sp, letterSpacing = 0.8.sp, color = Color.White.copy(alpha = 0.82f)))
                }
            }
            Spacer(Modifier.width(10.dp))
            BasicText(
                // (a BIOS isn't a game: it is in place for its console, not "in Games")
                // (cut off on its way: the phone's page sends the rest when it finds the box again)
                a.problem ?: if (a.done) (if (a.console == GameDrop.BIOS_FOLDER) "Installed" else "In Games")
                else if (a.paused) "Paused at ${(part * 100).toInt()}%" else "${(part * 100).toInt()}%",
                style = TextStyle(fontFamily = OutfitFamily, fontSize = 12.sp, color = if (a.problem != null) Warm else if (a.done) Good else Faint, textAlign = androidx.compose.ui.text.style.TextAlign.End),
                modifier = Modifier.widthIn(min = 56.dp)
            )
        }
    }
}
