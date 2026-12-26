package com.lumera.app.launcher

import com.lumera.app.os.osTv

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Surface
import coil.compose.AsyncImage
import com.lumera.app.os.WatchMatch
import com.lumera.app.os.WatchMatchServer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState

private val Soft = Color.White.copy(alpha = 0.7f)
private val Faint = Color.White.copy(alpha = 0.5f)
private val Warm = Color(0xFFFFB86B)
private val Cyan = Color(0xFF39C4FF)

/** Each phone's colour by its seat, the same on the phones' own page. */
internal val SeatColours = listOf(
    Color(0xFF39C4FF), Color(0xFFFF6AD5), Color(0xFF86FF6A), Color(0xFFFFB86B), Color(0xFFB48CFF), Color(0xFFFFE66B)
)

private fun posterOf(id: String) = "https://images.metahub.space/poster/medium/$id/img"
private fun backdropOf(id: String) = "https://images.metahub.space/background/medium/$id/img"

/**
 * Neon Tokyo OS: "What should we watch?". Each phone in the room scans the code and swipes the
 * same pile of films; here the TV shows who is in, how far each has come, which films are
 * closest, and the match the moment every phone has said yes to one. OK on it opens its page in
 * Neon Tokyo. Nothing to install: the phones' page is served by the box.
 */
@Composable
internal fun WatchMatchSheet(onClose: () -> Unit, onOpened: () -> Unit = {}) {
    val context = LocalContext.current
    var address by remember { mutableStateOf<String?>(null) }
    var noNetwork by remember { mutableStateOf(false) }
    val server = remember { arrayOfNulls<WatchMatchServer>(1) }
    // (the sheet closed while its page was still starting: the page was never stopped, and kept its
    // port and the address on the phones; the speed critic, round 18)
    val closed = remember { java.util.concurrent.atomic.AtomicBoolean(false) }
    var tick by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    fun open(t: WatchMatch.Title) {
        android.util.Log.i("WatchMatch", "open ${t.name} on the TV")
        onOpened()
        scope.launch {
            com.lumera.app.handoff.HandoffOpen.showPage(context, t.id, t.type, name = t.name, poster = t.poster, background = t.background)
            onClose()
        }
    }
    val listener = remember {
        object : WatchMatchServer.Listener {
            override fun onChanged() { tick++ }
            override fun onOpen(title: WatchMatch.Title) { open(title) }
        }
    }
    LaunchedEffect(Unit) {
        // (the room the phone remote already started, when it asked for one, else a new one)
        val started = WatchMatchServer.adopt(listener)?.also { tick++ }
            ?: withContext(Dispatchers.IO) {
                WatchMatchServer.start(context, listener)?.also { new ->
                    synchronized(server) { if (closed.get()) { new.first.stop() } else { server[0] = new.first } }
                }
            }
        if (started == null) {
            noNetwork = true
            android.util.Log.i("WatchMatch", "sheet: no network")
        } else {
            server[0] = started.first
            address = started.second
            android.util.Log.i("WatchMatch", "sheet: open ${started.second}")
        }
    }
    DisposableEffect(Unit) {
        onDispose {
            synchronized(server) { closed.set(true); server[0]?.stop(); server[0] = null }
            android.util.Log.i("WatchMatch", "sheet: closed")
        }
    }
    // (a phone goes "away" by the clock, not by a request: looked at again every few seconds)
    LaunchedEffect(Unit) { while (true) { delay(5_000); tick++ } }
    val qr = remember(address) { address?.let { com.lumera.app.ui.profiles.qrCode(it, 360) } }

    val now = remember(tick) { android.os.SystemClock.elapsedRealtime() }
    val s = server[0]
    val players = remember(tick, s) { s?.room?.players(now).orEmpty() }
    val match = remember(tick, s) { s?.room?.match }
    val closest = remember(tick, s) { s?.room?.closest(now).orEmpty() }
    val inRoom = remember(tick, s) { s?.room?.inRoom(now) ?: 0 }
    val pile = remember(tick, s) { s?.room?.deck?.size ?: 0 }
    val loading = s?.loading ?: true
    val problem = s?.problem
    var kind by remember { mutableStateOf("movie") }
    var mood by remember { mutableStateOf<String?>(null) }
    // (a phone may choose the pile too, from the room's page: the chips follow what the room has)
    LaunchedEffect(tick, s) {
        val room = s ?: return@LaunchedEffect
        if (room.kind != kind) kind = room.kind
        if (room.mood != mood) mood = room.mood
    }

    // (said once drawn, for the CI's shots)
    LaunchedEffect(players.size, players.sumOf { it.swiped }, closest.size) {
        if (players.isNotEmpty()) { withFrameNanos { }; android.util.Log.i("WatchMatch", "sheet: ${players.size} phones, ${players.sumOf { it.swiped }} swiped, ${closest.size} close") }
    }

    VeilsHome()
    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnBackPress = true, dismissOnClickOutside = false)
    ) {
        val firstChip = remember { FocusRequester() }
        var inFocus by remember { mutableStateOf(false) }
        FocusOnceShown(firstChip) { inFocus }
        val view = androidx.compose.ui.platform.LocalView.current
        val blur = with(androidx.compose.ui.platform.LocalDensity.current) { 40.dp.toPx() }
        DisposableEffect(view) {
            val window = (view.parent as? androidx.compose.ui.window.DialogWindowProvider)?.window
            window?.setDimAmount(0f)
            blurBehind(window, blur)
            onDispose { }
        }
        Box(
            Modifier.fillMaxSize().drawBehind {
                val more = if (com.lumera.app.os.OsAccess.contrast) 0.2f else 0f
                val night = Color(0xFF050A1A)
                drawRect(
                    Brush.horizontalGradient(
                        0f to night.copy(alpha = 0.52f + more),
                        0.06f to night.copy(alpha = 0.64f + more),
                        0.5f to night.copy(alpha = 0.66f + more),
                        0.94f to night.copy(alpha = 0.6f + more),
                        1f to night.copy(alpha = 0.46f + more)
                    )
                )
            }
        ) {
            Column(Modifier.fillMaxSize().padding(start = Side, end = Side, top = 40.dp, bottom = 24.dp)) {
                OsSheetTitle("What should we watch?")
                Spacer(Modifier.height(6.dp))
                BasicText(
                    "Everyone swipes the same films on their phone. The first one you all say yes to shows up here.",
                    style = TextStyle(fontFamily = OutfitFamily, fontSize = 15.sp, color = Soft)
                )
                Spacer(Modifier.height(24.dp))
                Row(Modifier.weight(1f).fillMaxWidth()) {
                    // How to join, and what to swipe
                    Column(Modifier.width(400.dp)) {
                        Row(verticalAlignment = Alignment.Top) {
                            Box(
                                Modifier.size(148.dp).clip(RoundedCornerShape(16.dp)).background(Color.White).padding(10.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                if (qr != null) Image(qr.asImageBitmap(), "Code for the page", modifier = Modifier.fillMaxSize())
                                else if (!noNetwork) LookingDot()
                            }
                            Spacer(Modifier.width(20.dp))
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                OsStep(1, "Each of you scans the code with the phone\u2019s camera")
                                OsStep(2, "Swipe right for yes, left for\u00A0no")
                                OsStep(3, "The first film you all like shows up here")
                            }
                        }
                        Spacer(Modifier.height(16.dp))
                        // (the address on one line with its heading: the moods' row needed the room)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            BasicText("ON A COMPUTER", style = TextStyle(fontFamily = OutfitFamily, fontSize = 11.sp, letterSpacing = 1.6.sp, color = Faint))
                            Spacer(Modifier.width(12.dp))
                            BasicText(
                                when {
                                    noNetwork -> osTv("Connect the box to your network first")
                                    address != null -> address!!.removePrefix("http://")
                                    else -> "Starting…"
                                },
                                style = TextStyle(fontFamily = OutfitFamily, fontSize = 17.sp, color = Color.White),
                                maxLines = 1, overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(Modifier.height(20.dp))
                        BasicText("WHAT TO SWIPE", style = TextStyle(fontFamily = OutfitFamily, fontSize = 11.sp, letterSpacing = 1.6.sp, color = Faint))
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("movie" to "Films", "series" to "Series", "both" to "Both").forEachIndexed { i, (k, label) ->
                                KindChip(
                                    label, chosen = kind == k,
                                    modifier = if (i == 0) Modifier.focusRequester(firstChip).onFocusChanged { inFocus = it.hasFocus } else Modifier
                                ) {
                                    if (kind != k) {
                                        kind = k
                                        server[0]?.choose(k, mood)
                                        android.util.Log.i("WatchMatch", "swipe $k")
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        // The pile's mood: a row that runs on past the column, faded where it goes on
                        val moods = rememberScrollState()
                        Row(
                            Modifier.fillMaxWidth()
                                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                                .drawWithContent {
                                    drawContent()
                                    // (a long melt, so the chip cut at the column's end fades out rather than stops: round 53)
                                    val fade = 76.dp.toPx() / size.width
                                    val start = if (moods.value > 0) fade else 0f
                                    val end = if (moods.value < moods.maxValue) 1f - fade else 1f
                                    drawRect(
                                        Brush.horizontalGradient(0f to Color.Black.copy(alpha = if (start > 0f) 0f else 1f), start to Color.Black, end to Color.Black, 1f to Color.Black.copy(alpha = if (end < 1f) 0f else 1f)),
                                        blendMode = BlendMode.DstIn
                                    )
                                }
                                .horizontalScroll(moods),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            WatchMatch.MOODS.forEach { m ->
                                KindChip(WatchMatch.moodLabel(m), chosen = mood == m) {
                                    if (mood != m) {
                                        mood = m
                                        server[0]?.choose(kind, m)
                                        android.util.Log.i("WatchMatch", "mood ${m ?: "any"}")
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        BasicText(
                            when {
                                problem != null -> problem
                                loading -> "Getting the most watched…"
                                else -> "$pile of the most watched${WatchMatch.pileWords(kind, mood).let { if (it.isEmpty()) "" else " $it" }}, in a new order each time. A new choice starts the swipes again."
                            },
                            style = TextStyle(fontFamily = OutfitFamily, fontSize = 12.sp, color = if (problem != null) Warm else Faint, lineHeight = 17.sp),
                            maxLines = 2, overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(Modifier.width(44.dp))
                    // Who is in, and how close the room is
                    Column(Modifier.weight(1f).fillMaxHeight()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            BasicText("IN THE ROOM", style = TextStyle(fontFamily = OutfitFamily, fontSize = 12.sp, letterSpacing = 1.6.sp, color = Faint))
                            Spacer(Modifier.width(10.dp))
                            if (address != null && inRoom < 2) LookingDot()
                            Spacer(Modifier.weight(1f))
                            if (players.isNotEmpty()) BasicText(
                                if (inRoom == 1) "1 phone" else "$inRoom phones",
                                style = TextStyle(fontFamily = OutfitFamily, fontSize = 12.sp, color = Faint)
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                        if (players.isEmpty()) {
                            BasicText("Waiting for the first phone", style = TextStyle(fontFamily = OutfitFamily, fontSize = 15.sp, color = Soft))
                        } else {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                players.take(if (closest.isNotEmpty()) 4 else 6).forEach { p -> PlayerRow(p, pile) }
                            }
                            if (inRoom < 2) {
                                Spacer(Modifier.height(10.dp))
                                BasicText(
                                    if (s?.room?.solo == true) "Just one phone: its first yes is the one" else "One more phone and you can match",
                                    style = TextStyle(fontFamily = OutfitFamily, fontSize = 13.sp, color = Faint)
                                )
                            }
                        }
                        if (closest.isNotEmpty()) {
                            Spacer(Modifier.height(18.dp))
                            BasicText("CLOSEST SO FAR", style = TextStyle(fontFamily = OutfitFamily, fontSize = 12.sp, letterSpacing = 1.6.sp, color = Faint))
                            Spacer(Modifier.height(10.dp))
                            // One row a film, as the phones above it: a small poster, the whole title on one
                            // line across the column, and how many said yes at the right (round 53: posters
                            // side by side cut the titles after six letters and broke "said yes" in two)
                            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                                // (only the rows that fit whole: a third squeezed under the column's end came out
                                // shorter, its poster narrower and its title out of line, round 56)
                                val fits = ((maxHeight + 8.dp) / (44.dp + 8.dp)).toInt().coerceIn(1, 3)
                                val shown = closest.take(fits)
                                val rowH = ((maxHeight - 8.dp * (shown.size - 1)) / shown.size).coerceIn(44.dp, 60.dp)
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    shown.forEach { (t, yes) -> CloseRow(t, yes, inRoom, rowH) }
                                }
                            }
                        }
                    }
                }
                // (things to choose here, so the foot names the way out rather than offering a Done)
                Spacer(Modifier.height(12.dp))
                SheetHint("Back", "Close")
            }

            // The match, over everything
            AnimatedVisibility(
                visible = match != null,
                enter = fadeIn(tween(420)) + scaleIn(tween(520, easing = FastOutSlowInEasing), initialScale = 1.04f),
                exit = fadeOut(tween(260))
            ) {
                val shown = remember { mutableStateOf(match) }
                if (match != null) shown.value = match
                shown.value?.let { t ->
                    MatchReveal(t, players.filter { !it.away }.map { it.name }, onOpen = { open(t) }, onAgain = {
                        server[0]?.room?.keepGoing(android.os.SystemClock.elapsedRealtime())
                        android.util.Log.i("WatchMatch", "keep swiping (TV)")
                        tick++
                    })
                }
            }
        }
    }
}

/** A phone in the room: its colour and first letter, its name, how far through the pile it is. */
@Composable
private fun PlayerRow(p: WatchMatch.Player, pile: Int) {
    val colour = SeatColours[p.seat % SeatColours.size]
    val part = if (pile > 0) (p.swiped.toFloat() / pile).coerceIn(0f, 1f) else 0f
    val shown by animateFloatAsState(part, tween(400), label = "SwipedPart")
    Row(
        Modifier
            .fillMaxWidth()
            .graphicsLayer { alpha = if (p.away) 0.45f else 1f }
            .clip(RoundedCornerShape(14.dp))
            .background(Color.White.copy(alpha = 0.07f))
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(30.dp).background(colour, CircleShape), contentAlignment = Alignment.Center) {
            BasicText(p.name.take(1).uppercase(), style = TextStyle(fontFamily = OutfitFamily, fontSize = 14.sp, color = Color(0xFF06101F)))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                BasicText(p.name, style = TextStyle(fontFamily = OutfitFamily, fontSize = 15.sp, color = Color.White), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                Spacer(Modifier.width(10.dp))
                BasicText(
                    when {
                        p.away -> "Away"
                        p.swiped == 0 -> "Just joined"
                        p.swiped == 1 -> "1 swiped"
                        else -> "${p.swiped} swiped"
                    },
                    style = TextStyle(fontFamily = OutfitFamily, fontSize = 12.sp, color = Faint)
                )
            }
            Spacer(Modifier.height(6.dp))
            Box(Modifier.fillMaxWidth().height(3.dp).clip(RoundedCornerShape(2.dp)).background(Color.White.copy(alpha = 0.12f))) {
                Box(Modifier.fillMaxWidth(shown).fillMaxHeight().background(colour))
            }
        }
    }
}

/** A film close to a match: its poster and how many said yes. */
@Composable
private fun CloseRow(t: WatchMatch.Title, yes: Int, of: Int, height: androidx.compose.ui.unit.Dp) {
    Row(
        Modifier.fillMaxWidth().height(height).clip(RoundedCornerShape(14.dp)).background(Color.White.copy(alpha = 0.05f)).padding(end = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AsyncImage(
            model = posterOf(t.id),
            contentDescription = t.name,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxHeight().aspectRatio(2f / 3f).clip(RoundedCornerShape(topStart = 14.dp, bottomStart = 14.dp)).background(Color.White.copy(alpha = 0.08f))
        )
        Spacer(Modifier.width(14.dp))
        BasicText(t.name, style = TextStyle(fontFamily = OutfitFamily, fontSize = 15.sp, color = Color.White), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        Spacer(Modifier.width(12.dp))
        BasicText("$yes of $of", style = TextStyle(fontFamily = OutfitFamily, fontSize = 13.sp, color = Cyan.copy(alpha = 0.9f)), maxLines = 1)
    }
}

/** The match: the film's own picture behind, its poster lit in neon, and OK to watch it. */
@Composable
private fun MatchReveal(t: WatchMatch.Title, names: List<String>, onOpen: () -> Unit, onAgain: () -> Unit) {
    val watch = remember { FocusRequester() }
    val again = remember { FocusRequester() }
    var onWatch by remember { mutableStateOf(true) }
    LaunchedEffect(t.id) {
        repeat(20) { runCatching { watch.requestFocus() }; delay(60) }
    }
    LaunchedEffect(t.id) { withFrameNanos { }; android.util.Log.i("WatchMatch", "match drawn ${t.name}") }
    // (the two buttons are all there is: the sheet under the match never takes the focus)
    Box(
        Modifier.fillMaxSize().background(Color(0xFF050A1A)).onPreviewKeyEvent { e ->
            when (e.key) {
                Key.DirectionLeft, Key.DirectionRight -> {
                    if (e.type == KeyEventType.KeyDown) {
                        val toWatch = e.key == Key.DirectionLeft
                        if (toWatch != onWatch) runCatching { (if (toWatch) watch else again).requestFocus() }
                    }
                    true
                }
                Key.DirectionUp, Key.DirectionDown -> true
                else -> false
            }
        }
    ) {
        AsyncImage(
            model = backdropOf(t.id),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize().blur(18.dp).graphicsLayer { alpha = 0.55f }
        )
        Box(
            Modifier.fillMaxSize().background(
                Brush.horizontalGradient(0f to Color(0xF2050A1A), 0.55f to Color(0xB3050A1A), 1f to Color(0x66050A1A))
            )
        )
        Row(Modifier.fillMaxSize().padding(start = Side + 40.dp, end = Side), verticalAlignment = Alignment.CenterVertically) {
            AsyncImage(
                model = posterOf(t.id),
                contentDescription = t.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .height(360.dp)
                    .aspectRatio(2f / 3f)
                    // (the match in the OS cyan, as every yes is on the phones and the TV, round 54)
                    .shadow(40.dp, RoundedCornerShape(18.dp), ambientColor = Cyan, spotColor = Cyan)
                    .clip(RoundedCornerShape(18.dp))
                    .border(1.5.dp, Cyan.copy(alpha = 0.7f), RoundedCornerShape(18.dp))
                    .background(Color.White.copy(alpha = 0.08f))
            )
            Spacer(Modifier.width(48.dp))
            Column(Modifier.weight(1f)) {
                BasicText("IT'S A MATCH", style = TextStyle(fontFamily = OutfitFamily, fontSize = 14.sp, letterSpacing = 4.sp, color = Cyan))
                Spacer(Modifier.height(10.dp))
                BasicText(t.name, style = TextStyle(fontFamily = OutfitFamily, fontSize = 44.sp, lineHeight = 48.sp, color = Color.White), maxLines = 2, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(10.dp))
                val facts = listOfNotNull(
                    t.year.takeIf { it.isNotBlank() },
                    t.genres.take(2).joinToString(", ").takeIf { it.isNotBlank() },
                    if (t.type == "series") "Series" else null,
                    t.rating.takeIf { it.isNotBlank() }?.let { "IMDb $it" },
                    if (t.mine) "On your list" else null
                )
                BasicText(facts.joinToString("  ·  "), style = TextStyle(fontFamily = OutfitFamily, fontSize = 16.sp, color = Soft))
                if (names.size > 1) {
                    Spacer(Modifier.height(6.dp))
                    BasicText(
                        (if (names.size == 2) names.joinToString(" and ") + " both" else names.dropLast(1).joinToString(", ") + " and " + names.last() + " all") + " said yes",
                        style = TextStyle(fontFamily = OutfitFamily, fontSize = 14.sp, color = Faint)
                    )
                }
                if (t.about.isNotBlank()) {
                    Spacer(Modifier.height(16.dp))
                    BasicText(t.about, style = TextStyle(fontFamily = OutfitFamily, fontSize = 15.sp, lineHeight = 22.sp, color = Color.White.copy(alpha = 0.82f)), maxLines = 4, overflow = TextOverflow.Ellipsis, modifier = Modifier.width(560.dp))
                }
                Spacer(Modifier.height(26.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(Modifier.focusRequester(watch).onFocusChanged { if (it.hasFocus) onWatch = true }) { SheetButton("Watch it", primary = true) { onOpen() } }
                    Box(Modifier.focusRequester(again).onFocusChanged { if (it.hasFocus) onWatch = false }) { SheetButton("Keep swiping") { onAgain() } }
                }
            }
        }
    }
}

/** Films, Series or Both: the chosen one filled, the focus the white plate. */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun KindChip(label: String, chosen: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val lit = if (focused) 1f else 0f
    val shape = RoundedCornerShape(50)
    Surface(
        onClick = onClick,
        modifier = modifier.height(34.dp).onFocusChanged { focused = it.isFocused },
        shape = ClickableSurfaceDefaults.shape(shape = shape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.05f, pressedScale = 0.97f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.Transparent, contentColor = Color.White,
            focusedContainerColor = Color.Transparent, focusedContentColor = Color.White,
            pressedContainerColor = Color.Transparent, pressedContentColor = Color.White
        )
    ) {
        Box(
            Modifier.fillMaxHeight().drawBehind {
                val r = androidx.compose.ui.geometry.CornerRadius(size.height / 2f)
                if (lit < 1f) drawRoundRect(Color.White.copy(alpha = if (chosen) 0.2f else 0.06f), cornerRadius = r)
                if (lit > 0f) drawRoundRect(Color.White.copy(alpha = 0.95f), cornerRadius = r)
            }.padding(horizontal = 18.dp),
            contentAlignment = Alignment.Center
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (chosen) {
                    Box(Modifier.size(6.dp).background(lerp(Cyan, Color(0xFF0A1222), lit), CircleShape))
                    Spacer(Modifier.width(8.dp))
                }
                BasicText(label, style = TextStyle(fontFamily = OutfitFamily, fontSize = 13.sp, color = lerp(if (chosen) Color.White else Soft, Color(0xFF0A1222), lit)))
            }
        }
    }
}
