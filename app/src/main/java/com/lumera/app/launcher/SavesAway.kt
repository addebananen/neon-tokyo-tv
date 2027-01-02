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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import com.lumera.app.os.RetroStick
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val Soft = Color.White.copy(alpha = 0.72f)
private val Faint = Color.White.copy(alpha = 0.56f)

/**
 * Neon Tokyo OS: every classic save on a phone as well ([RetroBags]). The code opens the page where
 * they are taken as one file and put back from one; here stands what there is, when it was last
 * taken, and what the phone is doing with it now. From a game's Options.
 */
@Composable
internal fun SavesSheet(onClose: () -> Unit) {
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
    fun atStick(what: String, work: () -> String?) {
        if (stickAt != null) return
        stickAt = what
        bad = false
        scope.launch {
            val w = withContext(Dispatchers.IO) { runCatching(work).getOrElse { bad = true; "It didn\u2019t work. Nothing was changed" } }
            stickAt = null
            said = w ?: "Done"
            badly = bad
            android.util.Log.i("RetroStick", "sheet: $w")
            tick++; stickTick++
        }
    }
    val qr = remember(address) { address?.let { com.lumera.app.ui.profiles.qrCode(it, 360) } }
    val busy = said == "" && stickAt == null
    val waits = com.lumera.app.os.rememberOsWait(!read || busy)

    VeilsHome()
    Dialog(onDismissRequest = { if (picking) picking = false else onClose() }, properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnBackPress = true, dismissOnClickOutside = false)) {
        val doneButton = remember { FocusRequester() }
        // (the days gone again: the focus back where they were asked for)
        val daysButton = remember { FocusRequester() }
        var hadDays by remember { mutableStateOf(false) }
        LaunchedEffect(picking) { if (picking) hadDays = true else if (hadDays) { hadDays = false; com.lumera.app.os.OsFocus.whenThere(daysButton) } }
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
        Box(Modifier.fillMaxSize().drawBehind { sheetNight(rise.value) }) {
            Column(Modifier.fillMaxSize().sheetWords(rise).padding(start = Side, end = Side, top = 40.dp, bottom = 32.dp)) {
                BasicText("Your saves, somewhere else too", style = TextStyle(fontFamily = OutfitFamily, fontSize = 28.sp, color = Color.White))
                Spacer(Modifier.height(6.dp))
                BasicText("Every classic game\u2019s saves as one file, GameCube and Wii too. Should the box break or start over, they come back from it.", style = TextStyle(fontFamily = OutfitFamily, fontSize = 15.sp, color = Soft))
                Spacer(Modifier.height(34.dp))
                Row(Modifier.weight(1f).fillMaxWidth()) {
                    // (the phone's way steps back while a day is chosen)
                    val phoneLit by androidx.compose.animation.core.animateFloatAsState(if (picking) 0.35f else 1f, tween(200), label = "SavesPhone")
                    Row(Modifier.width(440.dp).graphicsLayer { alpha = phoneLit }, verticalAlignment = Alignment.Top) {
                        Box(Modifier.size(176.dp).clip(RoundedCornerShape(18.dp)).background(Color.White).padding(12.dp), contentAlignment = Alignment.Center) {
                            if (qr != null) Image(qr.asImageBitmap(), "Code for the page", modifier = Modifier.fillMaxSize()) else if (!noNetwork) LookingDot()
                        }
                        Spacer(Modifier.width(24.dp))
                        Column(Modifier.padding(top = 6.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                            OsStep(1, "Scan the code with your phone")
                            OsStep(2, "Keep a copy there")
                            OsStep(3, "Put it back the same way, any day. Nothing here is written over")
                            if (address != null) BasicText("On a computer: " + address!!.removePrefix("http://"), style = TextStyle(fontFamily = OutfitFamily, fontSize = 14.sp, color = Soft))
                        }
                    }
                    Spacer(Modifier.width(52.dp))
                    Crossfade(picking, Modifier.weight(1f), animationSpec = tween(200), label = "SavesDays") { days ->
                    if (days) CopyDays(stick, { picking = false }, Modifier.fillMaxWidth()) { copy ->
                        val app = context.applicationContext
                        picking = false
                        atStick("Putting back from ${dayOf(copy)}") {
                            val r = RetroStick.putBack(app, copy)
                            differ = r.plan?.left?.count { it.puts.isNotEmpty() } ?: 0
                            changed = false
                            if (r.problem != null) bad = true
                            listOfNotNull(r.plan?.let(RetroBags::words), r.problem).joinToString(" \u00B7 ")
                        }
                    } else Column(Modifier.fillMaxWidth().padding(top = 4.dp)) {
                        BasicText("ON THE BOX NOW", style = TextStyle(fontFamily = OutfitFamily, fontSize = 11.sp, letterSpacing = 1.6.sp, color = Faint))
                        Spacer(Modifier.height(8.dp))
                        val s = state
                        BasicText(
                            when {
                                !read -> " "
                                s == null -> "The saves can\u2019t be read"
                                s.sum.games == 0 && s.sum.bytes == 0L -> "No saves yet"
                                else -> if (s.sum.games == 1) "1 game" else "${s.sum.games} games"
                            },
                            style = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = 34.sp, color = Color.White)
                        )
                        Spacer(Modifier.height(4.dp))
                        BasicText(
                            when {
                                noNetwork -> "Connect the box to your network first"
                                s == null -> if (read) "The box needs its root access for them" else " "
                                else -> sizeSaid(s.sum.bytes) + " of saves \u00B7 " + when {
                                    s.taken == 0L -> "no copy on a phone yet"
                                    s.newer -> "taken to a phone ${momentSaid(s.taken)}, newer since"
                                    else -> "taken to a phone ${momentSaid(s.taken)}, nothing newer"
                                }
                            },
                            style = TextStyle(fontFamily = OutfitFamily, fontSize = 15.sp, color = Soft)
                        )
                        Spacer(Modifier.height(22.dp))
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
                    SheetHint("OK", "Put back")
                    SheetHint("Back", "Not now")
                } else Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(Modifier.focusRequester(doneButton).onFocusChanged { inFocus = it.hasFocus }) { SheetButton("Done", primary = true) { onClose() } }
                    val from = stick?.stick?.takeIf { stick?.copies?.isNotEmpty() == true }
                    if (from != null) Box(Modifier.focusRequester(daysButton)) { SheetButton("Put back from ${from.label}") { if (stickAt == null) picking = !picking } }
                    // (what the box had another of stayed: the file's instead, and back again)
                    if (differ > 0) SheetButton(if (changed) "The box\u2019s own again" else if (differ == 1) "Use the copy\u2019s for that one" else "Use the copy\u2019s for those $differ") {
                        val app = context.applicationContext
                        val undo = changed
                        atStick(if (undo) "Changing back" else "Changing") { val (ok, words) = RetroBags.change(app, undo); if (ok) changed = !undo else bad = true; words }
                    }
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
    Column(modifier.padding(top = 4.dp).graphicsLayer { alpha = come.value }.onFocusChanged { if (it.hasFocus) has = true }) {
        BasicText("FROM WHICH DAY", style = TextStyle(fontFamily = OutfitFamily, fontSize = 11.sp, letterSpacing = 1.6.sp, color = Faint))
        Spacer(Modifier.height(6.dp))
        BasicText("What the box lacks comes back, and nothing here is written over.", style = TextStyle(fontFamily = OutfitFamily, fontSize = 15.sp, color = Soft))
        Spacer(Modifier.height(16.dp))
        val along = androidx.compose.foundation.rememberScrollState()
        Column(Modifier.weight(1f).softEnds(top = { along.canScrollBackward }, foot = { along.canScrollForward }).verticalScroll(along), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            copies.forEachIndexed { i, c ->
                androidx.compose.runtime.key(c.name) {
                    androidx.tv.material3.Surface(
                        onClick = { onPick(c) }, modifier = Modifier.fillMaxWidth().height(42.dp).then(if (i == 0) Modifier.focusRequester(first) else Modifier),
                        shape = androidx.tv.material3.ClickableSurfaceDefaults.shape(shape = RoundedCornerShape(14.dp)), scale = androidx.tv.material3.ClickableSurfaceDefaults.scale(focusedScale = 1f, pressedScale = 0.985f),
                        colors = androidx.tv.material3.ClickableSurfaceDefaults.colors(
                            containerColor = Color.White.copy(alpha = 0.06f), contentColor = Color.White, focusedContainerColor = Color.White, focusedContentColor = Color(0xFF0A1022),
                            pressedContainerColor = Color.White, pressedContentColor = Color(0xFF0A1022)
                        )
                    ) {
                        val ink = androidx.tv.material3.LocalContentColor.current
                        Row(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                            BasicText(dayOf(c).replaceFirstChar { it.uppercase() }, style = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = 16.sp, color = ink), maxLines = 1, modifier = Modifier.weight(1f))
                            BasicText(
                                listOfNotNull(if (c.box != s?.box) "another box" else null, gamesSaid(c.games), sizeSaid(c.bytes)).joinToString(" \u00B7 "),
                                style = TextStyle(fontFamily = OutfitFamily, fontSize = 14.sp, color = ink.copy(alpha = 0.68f)), maxLines = 1
                            )
                        }
                    }
                }
            }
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
