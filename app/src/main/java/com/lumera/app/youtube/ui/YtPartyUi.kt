package com.lumera.app.youtube.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import com.lumera.app.os.osGhost
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lumera.app.youtube.YtParty
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Neon Tokyo OS: the party's own sheet. The code to join stays at the left, as it was; at the
 * right the host runs the night: who may skip (any guest, or only the TV), whether guests take
 * turns, a pause on new songs, who gets in, and the guests themselves (OK twice takes one out,
 * with their songs still to come).
 */
@Composable
internal fun OsPartySheet(
    visible: Boolean, onClose: () -> Unit,
    /** Its songs kept as a playlist: whether they are (or are being saved) */
    onKeep: (List<com.lumera.app.youtube.YtVideo>) -> Boolean = { false }
) {
    val party by YtParty.info.collectAsState()
    val over by YtParty.over.collectAsState()
    // (seen once it has stood open: a night offered as the app starts was let go of before anyone saw it)
    var opened by remember { mutableStateOf(false) }
    LaunchedEffect(visible) { if (visible) opened = true else if (opened) { opened = false; if (over != null) { delay(400); YtParty.overSeen() } } }
    val context = LocalContext.current
    // (the code stays up while the room gathers round it: Now Playing keeps the screen awake for its
    // own, and lets go of it under this sheet; party critic, 26 Dec)
    val screen = androidx.compose.ui.platform.LocalView.current
    val awake = com.lumera.app.os.NeonOs.active && visible && party != null
    androidx.compose.runtime.DisposableEffect(screen, awake) {
        if (awake) screen.keepScreenOn = true
        onDispose { if (awake) screen.keepScreenOn = false }
    }
    AnimatedVisibility(visible, enter = fadeIn(tween(200)), exit = fadeOut(tween(160))) {
        val done = remember { FocusRequester() }
        LaunchedEffect(Unit) { runCatching { delay(80); done.requestFocus() } }
        // (a guest taken out, or gone while their row was lit, took the remote's place with them)
        var held by remember { mutableStateOf(true) }
        LaunchedEffect(held) { if (!held) { delay(160); if (!held) runCatching { done.requestFocus() } } }
        // (a deeper scrim: the cover and its letters peeked at the edges; looks critic round 5)
        // (round 7: the cover's grey edge still showed at the sheet's corner: deeper in the OS)
        // (round 18: the song's white title and red line still showed beside the sheet, m-129)
        // (round 25: the cover's grey plate still showed at the sheet's left as a strip, m-135: the
        // OS's night all round it, the sheet a room of its own)
        // (round 26: not black either, the OS's own night as every page has it, m-136)
        Box(Modifier.fillMaxSize().then(
            if (com.lumera.app.os.NeonOs.active) Modifier.background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Yt.Top, Yt.Night, Yt.Deep)))
            else Modifier.background(Color.Black.copy(alpha = 0.84f))
        ), contentAlignment = Alignment.Center) {
            val pop = remember { Animatable(0.94f) }
            LaunchedEffect(Unit) { pop.animateTo(1f, spring(dampingRatio = 0.7f, stiffness = 380f)) }
            // (Neon Tokyo OS: the two sides end level, the left's buttons at the foot beside the last
            // guest, and the guests get three rows: looks critic round 6 saw guests cut off beside
            // an empty stretch under the left side's buttons)
            val os = com.lumera.app.os.NeonOs.active
            var rules by remember { mutableStateOf(false) }
            var inRight by remember { mutableStateOf(false) }
            val rulesLine = remember { FocusRequester() }
            val firstRule = remember { FocusRequester() }
            var goTo by remember { mutableStateOf<FocusRequester?>(null) }
            LaunchedEffect(goTo) {
                val to = goTo ?: return@LaunchedEffect
                // (once it is there to be asked)
                for (i in 0 until 12) { androidx.compose.runtime.withFrameNanos { }; if (runCatching { to.requestFocus() }.isSuccess) break }
                goTo = null
            }
            // (left for the buttons, the rules fold; Back folds them first, the sheet the next time)
            LaunchedEffect(inRight) { if (!inRight && rules) { delay(300); if (!inRight) rules = false } }
            BackHandler(enabled = os && rules && inRight && party != null) { rules = false; goTo = rulesLine }
            // Neon Tokyo OS: the party just ended: its night kept as a playlist, or let go
            val ended = over
            if (os && party == null && ended != null) PartyOver(ended, onKeep = { onKeep(ended.songs) }, onClose = onClose)
            else androidx.compose.ui.layout.Layout(
                modifier = Modifier
                    .onFocusChanged { held = it.hasFocus || !os }
                    .then(if (os) Modifier.staysIn() else Modifier)
                    .width(824.dp)
                    .graphicsLayer { scaleX = pop.value; scaleY = pop.value }
                    .clip(RoundedCornerShape(28.dp))
                    // (solid: critic round 4 read the queue's QR and words through the 95 % sheet)
                    // (the night of the OS's other sheets and menus, not a grey of its own: looks critic round 5)
                    .background(Yt.Panel.copy(alpha = 1f))
                    // (Neon Tokyo OS: no rim on the night, the sheet a page's own panel: looks critic round 26)
                    .then(if (com.lumera.app.os.NeonOs.active) Modifier else Modifier.border(1.dp, Yt.Glow.copy(alpha = 0.18f), RoundedCornerShape(28.dp)))
                    // (Neon Tokyo OS: less at the right, where the rules' rows keep room of their own
                    // for their focus, so the words end as far in as the code card begins: looks
                    // critic round 18 measured 37 px left against 58 px right, m-129)
                    .padding(start = 28.dp, top = if (os) 24.dp else 28.dp, bottom = if (os) 22.dp else 28.dp, end = if (com.lumera.app.os.NeonOs.active) 16.dp else 28.dp),
                content = {
                Column(Modifier.width(340.dp)) {
                    Text("Listen together", style = YtType.headline(26.sp))
                    // (nobody in yet: the way in is all the left side has to say, large enough for the sofa;
                    // party critic, 26 Dec: the first thing a party does stood 104 dp high in its corner)
                    val empty = os && party?.people?.isEmpty() == true
                    // (someone here: what the code does is known, and its room goes to the QR; looks critic round 66)
                    if (os && !empty && party != null) Spacer(Modifier.height(14.dp))
                    else Text(
                        if (empty) "Scan it with a phone\u2019s camera and add the first song."
                        else if (party?.scanOnly == true) "Phones that scan the QR add songs, Spotify links too."
                        else "Anyone with the code adds songs from their phone, Spotify links too.",
                        // (Neon Tokyo OS: its two lines balanced, not three words left on the second:
                        // looks critic round 32, m-137)
                        style = Yt.body(14.sp, Yt.Muted).let { if (os) it.copy(lineBreak = androidx.compose.ui.text.style.LineBreak.Heading) else it }, modifier = Modifier.padding(top = 6.dp, bottom = 18.dp)
                    )
                    party?.let { p0 ->
                        // (the first guest in: one card gives way to the other, it was a cut; looks critic round 80)
                        if (os) AnimatedContent(empty, transitionSpec = { fadeIn(tween(200, 60)) togetherWith fadeOut(tween(120)) using null }, label = "partyCode") { big -> if (big) BigCode(p0) else CodeCard(p0, events = false) }
                        else CodeCard(p0, events = true)
                    } ?: (if (os) {
                        // (its card with the square's place in it, from the first frame)
                        val breath = com.lumera.app.os.rememberOsBreath()
                        Box(Modifier.fillMaxWidth().height(BIG_QR + 66.dp).clip(RoundedCornerShape(22.dp)).background(Color.White.copy(alpha = 0.07f)).padding(18.dp), contentAlignment = Alignment.CenterStart) { Box(Modifier.size(BIG_QR).osGhost(breath, 12.dp)) }
                    } else Box(Modifier.fillMaxWidth().height(176.dp), contentAlignment = Alignment.Center) { NeonSpinner(size = 40.dp) })
                    // Neon Tokyo OS: what the party has been up to, in the room under the code (looks
                    // critic round 7: an empty gap stood over the buttons)
                    if (os && !empty) party?.let { PartyLately(it) }
                    if (os) Spacer(Modifier.weight(1f))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 18.dp)) {
                        Box(Modifier.focusRequester(done)) { TextChip("Done", lit = true, onClick = onClose) }
                        if (party != null) {
                            // (both drop every phone: the first OK only asks, a second one does it,
                            // as removing a guest does; critic round 4)
                            var armed by remember { mutableStateOf<String?>(null) }
                            LaunchedEffect(armed) { if (armed != null) { kotlinx.coroutines.delay(4_000); armed = null } }
                            TextChip(if (armed == "code") "OK again: new code" else "New code", lit = armed == "code",
                                modifier = Modifier.onFocusChanged { if (!it.isFocused && armed == "code") armed = null }) {
                                if (armed == "code") { armed = null; YtParty.newCode(context) } else armed = "code"
                            }
                            // (set apart and in red, as it drops every phone: looks critic round 37
                            // read it as one more button beside New code, m-137)
                            if (os) Spacer(Modifier.width(14.dp))
                            TextChip(if (armed == "end") "OK again: end party" else "End party", lit = armed == "end", danger = true,
                                modifier = Modifier.onFocusChanged { if (!it.isFocused && armed == "end") armed = null }) {
                                if (armed == "end") { armed = null; YtParty.endByHost(); if (YtParty.over.value == null) onClose() } else armed = "end"
                            }
                        }
                    }
                }
                // Neon Tokyo OS: the party's people have this side to themselves, the rules one line at its foot
                // that opens them (looks critic round 69: seven rules outweighed the guests). Before the first one
                // is in too, their places waiting (whole-OS round 66: seven rules stood there and nobody)
                val paged = os && !rules
                Column(
                    if (!os) Modifier
                    else (if (paged) Modifier.fillMaxHeight() else Modifier).onFocusChanged {
                        inRight = it.hasFocus
                    }
                ) {
                    val p = party
                    val people = p?.people.orEmpty()
                    var ways by remember { mutableStateOf(false) }
                    val addingRow = remember { FocusRequester() }
                    val wayNow = remember { FocusRequester() }
                    // (left for the buttons, it is the rules again the next time)
                    LaunchedEffect(inRight) { if (!inRight && ways) { delay(300); if (!inRight) ways = false } }
                    // (one taken out holds the code still: a new one keeps them out for good)
                    var takenOut by remember { mutableStateOf<String?>(null) }
                    LaunchedEffect(takenOut) { if (takenOut != null) { delay(12_000); takenOut = null } }
                    @Composable
                    fun androidx.compose.foundation.layout.ColumnScope.Guests() {
                        val list = androidx.compose.foundation.lazy.rememberLazyListState()
                        // (and how many are under the list's edge, on this line: a line of its own under it
                        // made the sheet taller with the fourth guest; whole-OS critic round 53, code critic round 67)
                        val hidden by remember(people.size) { androidx.compose.runtime.derivedStateOf {
                            val seen = list.layoutInfo.visibleItemsInfo.count { it.offset + it.size <= list.layoutInfo.viewportEndOffset }
                            (people.size - seen).coerceAtLeast(0)
                        } }
                        Eyebrow(if (people.isEmpty()) "GUESTS" else "GUESTS \u00B7 ${people.size}" + if (os && hidden in 1 until people.size) "  \u00B7  $hidden MORE BELOW" else "")
                        // Neon Tokyo OS: the first one in is most often whoever lit the party: their phone
                        // then has the volume, the skips and the end without a walk to the remote. The row
                        // stays and says so, for one press to take it back.
                        // (more than one, and nobody's phone runs it: the same asked of them all, two
                        // presses into a guest's row before that; party critic, 26 Dec, round 4)
                        val asks = os && people.size > 1 && people.none { it.host }
                        var choosing by remember { mutableStateOf(false) }
                        val firstGuest = remember { FocusRequester() }
                        val toList = androidx.compose.runtime.rememberCoroutineScope()
                        if (asks) PickRow(
                            PickItem(8, "Whose phone runs the party?", if (choosing) "OK on their name" else "Pick a guest"), on = false, more = false, dot = false,
                            modifier = Modifier.height(ASK_ROW)
                        ) { choosing = true; toList.launch { runCatching { list.scrollToItem(0) }; delay(40); runCatching { firstGuest.requestFocus() } } }
                        if (os) people.singleOrNull()?.let { one ->
                            PickRow(
                                PickItem(7, if (one.host) "${one.name}\u2019s phone runs the party" else "Is ${one.name}\u2019s phone yours?", if (one.host) "Take it back" else "Let it run the party"), on = false, more = false, dot = false,
                                modifier = Modifier.height(ASK_ROW)
                            ) { YtParty.setHost(one.id, !one.host) }
                        }
                        if (people.isEmpty()) {
                            if (os) EmptyChairs() else Text("Nobody has joined yet. Scan the code with a phone camera.", style = Yt.body(14.sp, Yt.Muted), modifier = Modifier.padding(start = 16.dp, top = 6.dp))
                        } else {
                            // (more guests than fit: the last row fades out under the sheet's edge, so the
                            // list reads as one to scroll, not as cut off; run 369's third guest stood
                            // half under the edge)
                            // (no fade while the remote is in the list: it dimmed the lit row at the foot)
                            var inList by remember { mutableStateOf(false) }
                            LaunchedEffect(inList) { if (!inList && choosing) { delay(200); choosing = false } }
                            LazyColumn(
                                Modifier
                                    .onFocusChanged { inList = it.hasFocus }
                                    .then(if (os) Modifier.weight(1f).fillMaxWidth() else Modifier.heightIn(max = 120.dp))
                                    .graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }
                                    .drawWithContent {
                                        drawContent()
                                        if (list.canScrollForward && !(os && inList)) {
                                            val fade = 40.dp.toPx()
                                            drawRect(
                                                androidx.compose.ui.graphics.Brush.verticalGradient(
                                                    0f to Color.Black, 1f to Color.Transparent,
                                                    startY = size.height - fade, endY = size.height
                                                ),
                                                blendMode = androidx.compose.ui.graphics.BlendMode.DstIn
                                            )
                                        }
                                    },
                                state = list
                            ) {
                                items(people, key = { it.id }) { person ->
                                    GuestRow(
                                        person, enter = firstGuest.takeIf { person.id == people.first().id },
                                        choose = if (choosing && asks) ({ choosing = false; YtParty.setHost(person.id, true) }) else null
                                    ) { takenOut = person.name }
                                }
                            }
                        }
                    }
                    val skip = p?.skip ?: YtParty.SkipRule.Anyone
                    if (paged) {
                        Guests()
                        Spacer(Modifier.height(12.dp))
                        PickRow(
                            PickItem(9, "Party rules", listOfNotNull(
                                if (p?.turns != false) "Take turns" else "As they come",
                                when { skip == YtParty.SkipRule.Anyone && p?.guestPause == true -> "Skip and pause"; skip == YtParty.SkipRule.Anyone -> "Skip"; p?.guestPause == true -> "Pause"; else -> null },
                                when (YtParty.adding(p)) {
                                    YtParty.Adding.LastRound -> "Last round"; YtParty.Adding.PlayOut -> "No more songs"; YtParty.Adding.Paused -> "Paused"
                                    else -> p?.lastAt?.takeIf { it > 0L }?.let { "Last round ${clock(context, it)}" }
                                }
                            ).joinToString("  \u00B7  ")), on = false, more = true, dot = false,
                            modifier = Modifier.height(48.dp).focusRequester(rulesLine)
                        ) { rules = true; goTo = firstRule }
                        // (one taken out: how they are kept out, where the remote stands)
                        if (takenOut != null) Text("$takenOut is out, with their songs. New code keeps them out if they try again.", style = Yt.body(13.sp, Yt.Muted), maxLines = 2, modifier = Modifier.padding(start = 16.dp, top = 6.dp))
                    } else {
                        val ruleH = if (!os) 44.dp else 48.dp
                        Eyebrow(if (os && ways) "ADDING SONGS" else "PARTY RULES")
                        // (each way a line of its own, told before it is chosen: stepped through on one row, the
                        // last round was called while the host was still reading; party critic, 27 Dec)
                        if (os && ways) AddingWays(p, ruleH, wayNow) { ways = false; goTo = addingRow }
                        else {
                            // (the line under the rules explains the row in focus: at rest it explained
                            // Skipping from under Joining; looks critic round 9, m-122)
                            var ruleFocused by remember { mutableStateOf(-1) }
                            // (skipping and pausing are one choice, what a guest's phone may do to the song
                            // that plays: two rows made room for the library's; party critic, 26 Dec)
                            val anySkips = skip == YtParty.SkipRule.Anyone
                            val anyPauses = p?.guestPause == true
                            PickRow(PickItem(0, "Phones can", when {
                                anySkips && anyPauses -> "Skip and pause"
                                anySkips -> "Skip"
                                anyPauses -> "Pause"
                                else -> "Only add songs"
                            }), on = false, more = false, dot = false, modifier = Modifier.height(ruleH).focusRequester(firstRule).onFocusChanged { if (it.isFocused) ruleFocused = 0 else if (ruleFocused == 0) ruleFocused = -1 }) {
                                when {
                                    anySkips && !anyPauses -> YtParty.setGuestPause(true)
                                    anySkips || anyPauses -> { YtParty.setSkipRule(YtParty.SkipRule.TvOnly); YtParty.setGuestPause(false) }
                                    else -> YtParty.setSkipRule(YtParty.SkipRule.Anyone)
                                }
                            }
                            PickRow(PickItem(1, "Guests\u2019 songs", if (p?.turns != false) "Take turns" else "As they come"), on = false, more = false, dot = false,
                                modifier = Modifier.height(ruleH).onFocusChanged { if (it.isFocused) ruleFocused = 1 else if (ruleFocused == 1) ruleFocused = -1 }) {
                                YtParty.setTurns(p?.turns == false)
                            }
                            val adding = YtParty.adding(p)
                            PickRow(PickItem(2, "Adding songs", when (adding) {
                                YtParty.Adding.Open -> "Open"; YtParty.Adding.LastRound -> if (os) "One song each" else "Last round"
                                YtParty.Adding.PlayOut -> "Queue, then over"; YtParty.Adding.Paused -> "Paused"
                            }), on = false, more = os, dot = false,
                                modifier = Modifier.height(ruleH).focusRequester(addingRow).onFocusChanged { if (it.isFocused) ruleFocused = 2 else if (ruleFocused == 2) ruleFocused = -1 }) {
                                if (os) { ways = true; goTo = wayNow } else YtParty.setAdding(when (adding) {
                                    YtParty.Adding.Open -> YtParty.Adding.LastRound
                                    YtParty.Adding.LastRound, YtParty.Adding.PlayOut -> YtParty.Adding.Paused
                                    YtParty.Adding.Paused -> YtParty.Adding.Open
                                })
                            }
                            // Neon Tokyo OS: the end planned while the evening is young (party critic, 26 Dec)
                            if (os) PickRow(PickItem(6, "Last round", if (p?.last == true) (partyEnds(p)?.let { "Over about $it" } ?: "On now") else p?.lastAt?.takeIf { it > 0L }?.let { "At ${clock(context, it)}" } ?: "Not planned"), on = false, more = false, dot = false,
                                modifier = Modifier.height(ruleH).onFocusChanged { if (it.isFocused) ruleFocused = 6 else if (ruleFocused == 6) ruleFocused = -1 }) {
                                if (p?.last == true) YtParty.setAdding(YtParty.Adding.Open)
                                else YtParty.planLast(com.lumera.app.youtube.PartyPlan.next(p?.lastAt ?: 0L, System.currentTimeMillis()))
                            }
                            PickRow(PickItem(4, "Your library", if (p?.library != false) "Shared" else "Hidden"), on = false, more = false, dot = false,
                                modifier = Modifier.height(ruleH).onFocusChanged { if (it.isFocused) ruleFocused = 4 else if (ruleFocused == 4) ruleFocused = -1 }) {
                                YtParty.setLibrary(p?.library == false)
                            }
                            // Neon Tokyo OS: the fade Now Playing's menu has, where the night is set up
                            if (os) {
                                val fade by com.lumera.app.youtube.YtPlayback.songFadeSeconds.collectAsState()
                                PickRow(PickItem(5, "Fade between songs", if (fade == 0) "Off" else "$fade s"), on = false, more = false, dot = false,
                                    modifier = Modifier.height(ruleH).onFocusChanged { if (it.isFocused) ruleFocused = 5 else if (ruleFocused == 5) ruleFocused = -1 }) {
                                    com.lumera.app.youtube.YtPlayback.songFadeNext(context)
                                }
                            }
                            // Who gets in: the typed code (it knocks, the TV lets it in) or the QR alone
                            var joinFocused by remember { mutableStateOf(false) }
                            PickRow(PickItem(3, "Joining", if (p?.scanOnly == true) "QR only" else "Code or QR"), on = false, more = false, dot = false,
                                modifier = Modifier.height(ruleH).onFocusChanged { joinFocused = it.isFocused }
                                    // (the last of the rules: Down went on to End party)
                                    .then(if (os) Modifier.focusProperties { down = FocusRequester.Cancel } else Modifier)) {
                                YtParty.setScanOnly(p?.scanOnly != true)
                            }
                            // What the three rows mean tonight, in one line under them
                            val ends = partyEnds(p)
                            Text(
                                when {
                                    takenOut != null && !joinFocused && ruleFocused < 0 -> "$takenOut is out, with their songs. New code keeps them out if they try again."
                                    joinFocused && p?.scanOnly == true -> "Only a phone that scans the QR gets in; the code alone won\u2019t."
                                    joinFocused -> "A typed code asks the TV, which lets the phone in."
                                    ruleFocused == 1 && p?.turns != false -> "Guests take turns: one song each, round and round. Every ten minutes counts as a turn."
                                    ruleFocused == 1 -> "Guests\u2019 songs play in the order they come."
                                    ruleFocused == 4 && p?.library != false -> "Guests pick from your liked songs, playlists and what this TV played lately."
                                    ruleFocused == 4 -> "Guests search for their own; your songs and playlists stay yours."
                                    ruleFocused == 5 -> "One song fades out as the next comes in, never inside an album. OK steps through 3, 6 and 10 s."
                                    // (Adding songs is for tonight only, not kept for the next party, and
                                    // says so only while it has focus: function critic round 16)
                                    ruleFocused == 2 && adding == YtParty.Adding.PlayOut -> "No more songs. The queue plays out${ends?.let { ", about $it" }.orEmpty()}, then the party is over."
                                    ruleFocused == 2 && adding == YtParty.Adding.LastRound -> if (ends != null) "One song each, then the party is over, about $ends. The rest come back if you open it again." else "One song each. When the queue has played, the party ends and you can keep its songs."
                                    ruleFocused == 6 && p?.last == true -> (if (ends != null) "It ends about $ends. " else "") + "OK opens the party for more songs again."
                                    ruleFocused == 6 && (p?.lastAt ?: 0L) > 0L -> "Everyone gets one song then, and the party ends when they have played. OK for a later time."
                                    ruleFocused == 6 -> "Pick the hour, and everyone gets one last song before the party ends by itself."
                                    ruleFocused == 2 && adding == YtParty.Adding.Open -> "Guests add songs from their phones. OK to pause them, or to call the last round."
                                    ruleFocused == 2 -> "Guests can\u2019t add songs until you open it again."
                                    ruleFocused == 0 && anySkips && anyPauses -> "Any guest skips, pauses and plays from their phone."
                                    ruleFocused == 0 && anySkips -> "Any guest skips the song at once. Only the remote pauses."
                                    ruleFocused == 0 && anyPauses -> "Any guest pauses and plays. Only the remote skips."
                                    ruleFocused == 0 -> "Skipping and pausing stay with the remote."
                                    // (at rest it says how the rules change, not the first rule again: looks
                                    // critic round 12, m-124)
                                    // (kept for the next party, which "for tonight" didn\u2019t say: function critic round 15)
                                    // (and which one isn't kept, so the two lines never disagree: function critic round 17)
                                    // (in plainer words, and the rows 4 dp lower so the sheet keeps inside the
                                    // screen's safe edges: looks critic round 19, m-131)
                                    else -> "Press OK to change a rule. Rules carry over to your next party, except Adding songs."
                                },
                                style = Yt.body(13.sp, Yt.Muted).let { if (com.lumera.app.os.NeonOs.active) it.copy(lineBreak = androidx.compose.ui.text.style.LineBreak.Heading) else it }, maxLines = 2,
                                // (Neon Tokyo OS: more room under it, before GUESTS: looks critic round 26 found the two crowded, m-136)
                                modifier = Modifier.padding(start = 16.dp, top = 6.dp, bottom = if (com.lumera.app.os.NeonOs.active) 16.dp else 14.dp)
                            )
                        }
                        if (!os) Guests()
                    }
                }
                }
            ) { parts, c ->
                val gap = 32.dp.roundToPx()
                val leftW = 340.dp.roundToPx().coerceAtMost(c.maxWidth)
                val rightW = (c.maxWidth - leftW - gap).coerceAtLeast(0)
                // (Neon Tokyo OS: one height from the empty room to the full one: it grew as the first
                // guest came in and moved everything on it; looks critic round 66)
                val least = if (os) SHEET_ROOM.roundToPx().coerceAtMost(c.maxHeight) else 0
                val right = parts[1].measure(androidx.compose.ui.unit.Constraints(minWidth = rightW, maxWidth = rightW, minHeight = least, maxHeight = if (os && !rules) least else c.maxHeight))
                val left = if (os) {
                    // as tall as the right side, or as its own words need where they need more
                    // (said in the log when it can't be asked, never a silent 0 that squeezes the buttons)
                    val need = runCatching { parts[0].minIntrinsicHeight(leftW) }.onFailure { android.util.Log.w("NeonYouTube", "party sheet: left column height not known (${it.message})") }.getOrNull()
                    // (not known: as tall as the room allows, taller than needed but never squeezed;
                    // function and looks critics round 39)
                    val h = if (need == null) (if (c.hasBoundedHeight) c.maxHeight else right.height) else maxOf(need, right.height).coerceAtMost(c.maxHeight)
                    if (need != null && need > c.maxHeight) android.util.Log.w("NeonYouTube", "party sheet: left column squeezed ($need px wanted, ${c.maxHeight} px of room)")
                    parts[0].measure(androidx.compose.ui.unit.Constraints(leftW, leftW, h, h))
                } else parts[0].measure(androidx.compose.ui.unit.Constraints(maxWidth = leftW, maxHeight = c.maxHeight))
                val h = maxOf(left.height, right.height)
                layout(c.maxWidth, h) {
                    left.place(0, 0)
                    right.place(leftW + gap, 0)
                }
            }
        }
    }
}

/** Neon Tokyo OS: the four ways a party takes songs, each with what it means under them, and OK to choose. Back leaves it as it was. */
@Composable
private fun AddingWays(p: YtParty.Info?, height: androidx.compose.ui.unit.Dp, now: FocusRequester, onDone: () -> Unit) {
    BackHandler(onBack = onDone)
    val on = YtParty.adding(p)
    var at by remember { mutableStateOf(on) }
    val ways = listOf(
        YtParty.Adding.Open to "Open", YtParty.Adding.Paused to "Paused",
        YtParty.Adding.LastRound to "Last round: one song each", YtParty.Adding.PlayOut to "No more: the queue, then over"
    )
    ways.forEachIndexed { i, (way, words) ->
        PickRow(
            PickItem(20 + i, words), on = way == on, more = false,
            modifier = Modifier.height(height).then(if (way == on) Modifier.focusRequester(now) else Modifier)
                .onFocusChanged { if (it.isFocused) at = way }
                .then(if (i == ways.lastIndex) Modifier.focusProperties { down = FocusRequester.Cancel } else Modifier)
        ) { if (way != on) YtParty.setAdding(way); onDone() }
    }
    Text(
        when (at) {
            YtParty.Adding.Open -> "Guests add songs from their phones."
            YtParty.Adding.Paused -> "Guests can\u2019t add songs until you open it again. What is in the queue plays on."
            YtParty.Adding.LastRound -> "Everyone keeps one song, the party ends when they have played. The rest wait, and come back if you open it again."
            YtParty.Adding.PlayOut -> "Nobody adds more. When what is in the queue has played, the party is over."
        },
        style = Yt.body(13.sp, Yt.Muted).copy(lineBreak = androidx.compose.ui.text.style.LineBreak.Heading), maxLines = 2,
        modifier = Modifier.padding(start = 16.dp, top = 6.dp, bottom = 16.dp)
    )
}

/** Neon Tokyo OS: what the sheet asks about the guests, and what a guest's row opens. */
private val ASK_ROW = 44.dp

/** Neon Tokyo OS: the party sheet's height inside its edges, so it is 480 dp whoever is in. */
private val SHEET_ROOM = 454.dp

/** Neon Tokyo OS: the QR while the party goes on, as large as the party wall's: at 104 dp a phone on the sofa didn't read it (looks critic round 66). */
private val CODE_QR = 148.dp

/** [at] as the box's clock says it. */
// (in the OS as the player and the history write it, 19:40: the party and the rest screen said "7:40 PM"
// beside them; looks critic round 48)
internal fun clock(context: android.content.Context, at: Long): String =
    if (com.lumera.app.os.NeonOs.active) java.text.SimpleDateFormat("HH:mm", java.util.Locale.ENGLISH).format(java.util.Date(at))
    else android.text.format.DateFormat.getTimeFormat(context).format(java.util.Date(at))

/** About when the last round has played ("02:10"), looked at again as its songs come and go; null while it isn't on, or can't be told. */
@Composable
internal fun partyEnds(p: YtParty.Info?): String? {
    val context = LocalContext.current
    val on = p?.last == true
    val at by androidx.compose.runtime.produceState<Long?>(null, on, p?.lastEventAt) {
        while (on) { value = com.lumera.app.youtube.YtPlayback.roundEnds(); delay(10_000) }
        value = null
    }
    // (to the nearest five minutes: its songs' lengths are partly a guess)
    return at?.let { clock(context, (it + 150_000L) / 300_000L * 300_000L) }
}

/** Neon Tokyo OS: the party is over: its songs' covers in a row, and the way to keep them as a playlist. */
@Composable
private fun PartyOver(over: YtParty.Over, onKeep: () -> Boolean, onClose: () -> Unit) {
    val keep = remember { FocusRequester() }
    var has by remember { mutableStateOf(false) }
    // (kept: the same sheet says so and where they are, before it goes: looks critic round 44, m-170)
    var kept by remember(over) { mutableStateOf(false) }
    // (signed in, YouTube makes the playlist, which takes a while: the toasts say how it went)
    val ownAccount = remember { com.lumera.app.youtube.YtEngine.account.value != null }
    // (ended from the TV the music plays on, for those who stay: the way to silence it is here too;
    // from a phone it had faded away, from the remote it took another trip; party critic, 26 Dec, round 4)
    var plays by remember(over) { mutableStateOf(com.lumera.app.youtube.YtPlayback.isPlaying()) }
    LaunchedEffect(kept) { repeat(12) { if (!has) runCatching { keep.requestFocus() }; delay(40) } }
    val covers = remember(over) { over.songs.mapNotNull { com.lumera.app.youtube.CoverArt.known(it) ?: it.thumb?.takeIf { t -> t.isNotBlank() } }.distinct().take(20) }
    val tally = remember(over) { com.lumera.app.youtube.partyTally(over.songs.map { it.id }, over.who) }
    // (a card of its own size in the middle of an empty screen was no end to a night: its sleeves from
    // edge to edge, and who brought what; looks critic round 69)
    // (the evening it was, also when it is offered the day after)
    val began = remember(over) { java.util.Date(over.at.takeIf { it > 0L } ?: System.currentTimeMillis()) }
    val still = com.lumera.app.os.OsAccess.still
    val come = remember(over) { Animatable(if (still) 1f else 0f) }
    LaunchedEffect(over) { come.animateTo(1f, tween(1_100, easing = androidx.compose.animation.core.LinearEasing)) }
    // (its three buttons stand beside the tabs' rail: an arrow went out to what lies behind it)
    Box(Modifier.fillMaxSize().staysIn()) {
        SleeveWall(covers, { come.value }, Modifier.align(Alignment.CenterEnd))
        Column(
            Modifier.align(Alignment.CenterStart).padding(start = 55.dp).width(460.dp).onFocusChanged { has = it.hasFocus }
                .graphicsLayer { val t = (come.value * 3f).coerceAtMost(1f); alpha = t; translationY = (1f - t) * 14.dp.toPx() }
        ) {
            Text(remember(over) { java.text.SimpleDateFormat("EEEE d MMMM", java.util.Locale.ENGLISH).format(began) }.uppercase(java.util.Locale.ENGLISH), style = YtType.eyebrow(12.sp))
            Text(
                if (kept) (if (ownAccount) "Saving it to your playlists" else "Kept as a playlist") else "That was the party",
                style = YtType.headline(38.sp).copy(lineHeight = 44.sp), maxLines = 2, modifier = Modifier.padding(top = 8.dp)
            )
            Text(
                when {
                    kept && ownAccount -> "${over.songs.size} ${if (over.songs.size == 1) "song" else "songs"}, it takes a moment"
                    kept -> "\u201CParty, ${remember(over) { java.text.SimpleDateFormat("d MMM", java.util.Locale.ENGLISH).format(began) }}\u201D in the Library" + if (com.lumera.app.youtube.YtGuest.has()) "  \u00B7  until the guest leaves" else ""
                    // (a night kept from before it was known who picked what: the names alone)
                    tally.isEmpty() && over.by.isNotEmpty() -> com.lumera.app.youtube.partyOverLine(over.songs.size, over.by)
                    else -> com.lumera.app.youtube.partyLength(over.songs.size, over.long)
                },
                style = Yt.body(17.sp, Yt.Muted), maxLines = 2, modifier = Modifier.padding(top = 6.dp)
            )
            if (tally.isNotEmpty()) Column(Modifier.padding(top = 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                // (five of them have a line each; of more, the last line says how many)
                val lines = if (tally.size > 5) 4 else tally.size
                tally.take(lines).forEach { (name, n) ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        InitialDisc(name, 34.dp)
                        CutText(name, style = Yt.body(18.sp, Yt.Text, FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 14.dp).weight(1f, fill = false))
                        Text(if (n == 1) "1 song" else "$n songs", style = Yt.body(15.sp, Yt.Muted), maxLines = 1, modifier = Modifier.padding(start = 12.dp))
                    }
                }
                if (tally.size > lines) Text("and ${tally.size - lines} more", style = Yt.body(15.sp, Yt.Muted), modifier = Modifier.padding(start = 48.dp))
            }
            Row(Modifier.padding(top = 30.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (kept) TextChip("Done", lit = true, modifier = Modifier.focusRequester(keep), onClick = onClose)
                else {
                    TextChip("Keep it as a playlist", lit = true, modifier = Modifier.focusRequester(keep)) { if (onKeep()) kept = true }
                    if (plays) TextChip("Stop the music") { runCatching { keep.requestFocus() }; plays = false; com.lumera.app.youtube.YtPlayback.fadeAway() }
                    TextChip("Done", onClick = onClose)
                }
            }
        }
    }
}

/**
 * Neon Tokyo OS: a night's sleeves, the right half of the screen from edge to edge, a little aslant and
 * fading into the night at the left. They come one after the other once ([come], 0 to 1) and stand still.
 */
@Composable
private fun SleeveWall(covers: List<String>, come: () -> Float, modifier: Modifier = Modifier) {
    if (covers.isEmpty()) return
    // (few of them stand large; over again where they don't fill it)
    val across = if (covers.size <= 5) 2 else if (covers.size <= 11) 3 else 4
    val down = across + 1
    val tile = WALL / across
    Box(
        modifier.fillMaxHeight().width(WALL)
            .graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                drawRect(androidx.compose.ui.graphics.Brush.horizontalGradient(0f to Color.Transparent, 0.12f to Color.Transparent, 0.62f to Color.Black), blendMode = androidx.compose.ui.graphics.BlendMode.DstIn)
            },
        contentAlignment = Alignment.Center
    ) {
        Column(Modifier.requiredHeight(tile * down).graphicsLayer { rotationZ = -6f; scaleX = 1.16f; scaleY = 1.16f }) {
            for (r in 0 until down) Row {
                for (c in 0 until across) {
                    val i = r * across + c
                    val url = covers[i % covers.size]
                    var there by remember(url) { mutableStateOf(false) }
                    val shown = androidx.compose.animation.core.animateFloatAsState(if (there) 1f else 0f, tween(140), label = "sleeve")
                    Box(Modifier.size(tile).padding(5.dp).graphicsLayer {
                        val t = ((come() - i * 0.6f / (across * down)) / 0.4f).coerceIn(0f, 1f).let { 1f - (1f - it) * (1f - it) * (1f - it) }
                        alpha = t * 0.92f * shown.value
                        translationY = (1f - t) * 26.dp.toPx()
                    }.clip(RoundedCornerShape(12.dp)).background(androidx.compose.ui.graphics.lerp(com.lumera.app.launcher.HomeCatalog.monogramColor(url), Yt.Raised, 0.72f))) {
                        coil.compose.AsyncImage(url, null, contentScale = androidx.compose.ui.layout.ContentScale.Crop, onSuccess = { there = true }, modifier = Modifier.fillMaxSize().graphicsLayer { val z = barsZoom(url); scaleX = z; scaleY = z })
                    }
                }
            }
        }
    }
}
private val WALL = 540.dp

@Composable
private fun Eyebrow(text: String) {
    Text(text, style = YtType.eyebrow(11.sp, Yt.Muted), modifier = Modifier.padding(start = 16.dp, bottom = 4.dp))
}

/**
 * A guest: their songs still to come at the right. OK opens what the host can do with them, two rows
 * under their name: let their phone run the party, or take them out (party critic, 26 Dec: removing
 * was all there was, and it took the TV's remote to turn the music down).
 */
@Composable
private fun GuestRow(
    person: YtParty.Person, enter: FocusRequester? = null,
    /** The sheet asks whose phone runs the party: OK here answers it. */
    choose: (() -> Unit)? = null, onRemoved: () -> Unit = {}
) {
    var open by remember(person.id) { mutableStateOf(false) }
    var inside by remember(person.id) { mutableStateOf(false) }
    val own = remember(person.id) { FocusRequester() }
    val first = remember(person.id) { FocusRequester() }
    LaunchedEffect(open) { if (open) { delay(40); runCatching { first.requestFocus() } } }
    // (left behind, it folds)
    LaunchedEffect(inside) { if (!inside && open) { delay(120); if (!inside) open = false } }
    // (Neon Tokyo OS: their next song named, with its place in the queue: every guest read "1 song
    // to come" alike; looks critic round 40, m-137)
    val os = com.lumera.app.os.NeonOs.active
    val now by com.lumera.app.youtube.YtPlayback.state.collectAsState()
    // (by the guest's phone, their name only for a song queued before ids were kept: two guests
    // named alike read each other's song; function critic round 41)
    val theirs = if (!os) emptyList() else remember(now.upNext, now.queued, now.addedBy, person.id, person.name) {
        now.upNext.take(now.queued).withIndex().filter { YtParty.guestKeyOf(it.value.id)?.let { g -> g == person.id } ?: (now.addedBy[it.value.id] == person.name) }
    }
    val next = theirs.firstOrNull()
    // (21st, 22nd, 23rd as English writes them, not "21th": looks and function critics round 42)
    fun place(index: Int) = if (index == 0) "next up" else (index + 1).let { n ->
        val end = if (n % 100 in 11..13) "th" else when (n % 10) { 1 -> "st"; 2 -> "nd"; 3 -> "rd"; else -> "th" }
        "$n$end in line"
    }
    fun short(title: String) = playerTitle(title).let { full ->
        if (full.length <= 30) full else full.take(29).let { c -> c.lastIndexOf(' ').takeIf { it >= 14 }?.let { c.take(it) } ?: c }.trimEnd(' ', ',', '-', '\u00A0', '\u2060', '\u00B7') + "\u2026"
    }
    val note = (if (person.host && !os) "Host\u2019s phone  \u00B7  " else "") + when {
        // (in words, never "#2 · +1", which read as code on a TV: looks critic round 41)
        next != null -> "${short(next.value.title)}  \u00B7  ${place(next.index)}" + if (person.songs > 1) "  \u00B7  ${person.songs - 1} more" else ""
        person.songs == 1 -> "1 song to come"
        person.songs > 1 -> "${person.songs} songs to come"
        // (a phone in a pocket: still a guest, said as what it is)
        person.away -> "Not on the page now"
        else -> "No songs queued"
    }
    // (Back folds the two rows first, the sheet the next time)
    BackHandler(enabled = open) { runCatching { own.requestFocus() }; open = false }
    Column(Modifier.onFocusChanged { inside = it.hasFocus }) {
        if (os) GuestFace(person, note, mark = if (choose != null) "Make host" else if (person.host) "Host" else "", quiet = person.away,
            modifier = Modifier.focusRequester(own).then(if (enter != null) Modifier.focusRequester(enter) else Modifier)
        ) { if (choose != null) choose() else open = !open }
        else PickRow(
            PickItem(person.id.hashCode(), person.name, note), on = open, more = false, dot = false, modifier = Modifier.height(44.dp).focusRequester(own)
        ) { open = !open }
        if (open) {
            PickRow(
                PickItem(1, if (person.host) "Take the party back" else "Let them run the party", if (person.host) "" else "Volume, skip, pause, end"), on = false, more = false, dot = false,
                modifier = Modifier.height(ASK_ROW).padding(start = 44.dp).focusRequester(first)
            ) { YtParty.setHost(person.id, !person.host); runCatching { own.requestFocus() }; open = false }
            PickRow(
                PickItem(2, "Remove them", if (person.songs > 0) "Their songs go too" else ""), on = false, more = false, dot = false,
                modifier = Modifier.height(ASK_ROW).padding(start = 44.dp)
            ) { onRemoved(); YtParty.removeGuest(person.id) }
            // (what they have put in, each to be taken out: only a phone that runs the party could, one song
            // at a time out of the whole queue; party critic, 27 Dec)
            var asked by remember { mutableStateOf<String?>(null) }
            LaunchedEffect(asked) { if (asked != null) { delay(4_000); asked = null } }
            theirs.take(5).forEach { (i, v) ->
                androidx.compose.runtime.key(v.id) {
                    PickRow(
                        PickItem(3, short(v.title), if (asked == v.id) "OK again: take it out" else place(i)), on = false, more = false, dot = false,
                        modifier = Modifier.height(ASK_ROW).padding(start = 44.dp).onFocusChanged { if (!it.isFocused && asked == v.id) asked = null }
                    ) {
                        if (asked != v.id) asked = v.id
                        else { runCatching { first.requestFocus() }; com.lumera.app.youtube.YtPlayback.removeFromQueue(v.id); YtParty.songGone(v, "takenout", null) }
                    }
                }
            }
        }
    }
}

/**
 * Neon Tokyo OS: a guest as a person: their letter on their own colour, their name, and the song of
 * theirs that comes next under it (looks critic round 69: 33 dp lines of settings, the people among
 * them). [mark] stands at the right: whose phone runs the party, or that OK gives it to them.
 */
@Composable
private fun GuestFace(person: YtParty.Person, note: String, mark: String, quiet: Boolean, modifier: Modifier, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val f by androidx.compose.animation.core.animateFloatAsState(if (focused) 1f else 0f, Yt.focusSpring, label = "guest")
    Row(
        modifier.fillMaxWidth().height(56.dp)
            .drawBehind {
                if (f > 0.01f) {
                    val r = androidx.compose.ui.geometry.CornerRadius(size.height / 2f)
                    drawRoundRect(Yt.Glow, cornerRadius = r, alpha = 0.22f * f, style = androidx.compose.ui.graphics.drawscope.Stroke(5.dp.toPx()))
                    drawRoundRect(Yt.GlowCore, cornerRadius = r, alpha = f)
                }
            }
            .onFocusChanged { focused = it.isFocused }
            .clickable(remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, indication = null, onClick = onClick)
            .padding(start = 10.dp, end = 18.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        InitialDisc(person.name, 36.dp, Modifier.graphicsLayer { alpha = if (quiet) 0.55f + 0.45f * f else 1f })
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            CutText(person.name, style = Yt.body(17.sp, plateInk(Yt.Text, f), FontWeight.SemiBold).copy(lineHeight = 21.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
            CutText(note, style = Yt.body(13.sp, plateInk(Yt.Muted, f)).copy(lineHeight = 17.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (mark.isNotEmpty()) {
            Spacer(Modifier.width(12.dp))
            Text(mark, style = Yt.body(13.sp, androidx.compose.ui.graphics.lerp(Yt.Sun, Color(0xFF7A4E00), f), FontWeight.SemiBold), maxLines = 1, softWrap = false)
        }
    }
}

/** Neon Tokyo OS: the party's last few happenings, the newest lit, under the code. */
@Composable
private fun PartyLately(info: YtParty.Info) {
    // (on the code card's edge: looks critic round 19, m-131)
    Column(Modifier.padding(top = 18.dp)) {
        Text("LATELY", style = YtType.eyebrow(11.sp))
        if (info.recent.isEmpty()) {
            Text(
                if (info.turns) "Guests\u2019 songs go into Up next, taking turns." else "Guests\u2019 songs go into Up next as they come.",
                style = Yt.body(14.sp, Yt.Muted), maxLines = 2, modifier = Modifier.padding(top = 6.dp)
            )
        }
        info.recent.take(3).forEachIndexed { i, e ->
            // (the newest in white with an amber note, not amber through: looks critic round 15)
            Text(
                androidx.compose.ui.text.buildAnnotatedString {
                    // (the note only for a song added; a removal, a skip, a guest coming or going a
                    // plain dash: looks critic round 43 found a removal wearing the add mark, m-137)
                    val added = e.contains(" added ") || e.contains(" la till ")
                    withStyle(androidx.compose.ui.text.SpanStyle(color = if (i == 0 && added) Yt.Sun else Yt.Muted)) { append(if (added) "\u266A " else "\u2013 ") }
                    append(e)
                },
                style = Yt.body(14.sp, if (i == 0) Yt.Text else Yt.Muted, FontWeight.Medium),
                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = if (i == 0) 6.dp else 3.dp)
            )
        }
    }
}

/** Neon Tokyo OS: before anyone has come, the place the first of them will have. */
@Composable
private fun androidx.compose.foundation.layout.ColumnScope.EmptyChairs() {
    // (one ring and two lines: three ghosts under it read as guests still loading; looks critics round 78 and 79)
    Column(Modifier.weight(1f).fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(44.dp).border(1.5.dp, Color.White.copy(alpha = 0.5f), CircleShape))
            Spacer(Modifier.width(14.dp))
            Column {
                Text("The first one in sits here", style = Yt.body(16.sp, Yt.Text, FontWeight.Medium), maxLines = 1)
                Text("Their name, and the song they picked", style = Yt.body(13.sp, Yt.Muted), maxLines = 1)
            }
        }
    }
}

/** Neon Tokyo OS: the way in while nobody has come: the QR for a phone held at the sofa, the code to type beside it. */
@Composable
private fun BigCode(info: YtParty.Info) {
    val qr = remember(info.url) { com.lumera.app.ui.profiles.qrCode(info.url, 600) }
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Color.White.copy(alpha = 0.07f)).padding(18.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(8.dp).clip(CircleShape).background(if (info.online) Color(0xFF3EF0FF) else Yt.Sun))
            Spacer(Modifier.width(8.dp))
            Text(partyWord(info), style = YtType.eyebrow(11.sp, Yt.Sun))
        }
        Box(Modifier.padding(top = 12.dp).align(Alignment.CenterHorizontally).size(BIG_QR).clip(RoundedCornerShape(12.dp)).background(Color.White), contentAlignment = Alignment.Center) {
            if (qr != null) Image(qr.asImageBitmap(), "QR code to join the party", Modifier.size(BIG_QR))
        }
        // (the code whole, on one line: in two halves beside the picture it read as two codes; looks critic
        // round 76. Dimmed where typing it isn't enough)
        Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(if (info.scanOnly) "Its code" else "Or type", style = Yt.body(14.sp, Yt.Muted), maxLines = 1)
            Text(info.pretty, style = YtType.display(30.sp).copy(color = if (info.scanOnly) Yt.Muted else Yt.Text, lineHeight = 34.sp), maxLines = 1, softWrap = false, modifier = Modifier.padding(start = 12.dp))
        }
        Text(info.shortUrl.replaceFirst(".io/", ".io/\u200B"), style = Yt.body(13.sp, Yt.Muted), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
    }
}
private val BIG_QR = 168.dp

/** How the room is doing, in a word: during its last round it read "open", with nothing more to put in (looks critic round 48). */
internal fun partyWord(info: YtParty.Info): String = "PARTY \u00B7 " + when {
    !info.online -> "CONNECTING"
    com.lumera.app.os.NeonOs.active && info.last -> "LAST ROUND"
    com.lumera.app.os.NeonOs.active && info.paused -> "PAUSED"
    info.scanOnly -> "QR ONLY"
    else -> "OPEN"
}

/** The code, the address and the QR, with how the room is doing. */
@Composable
private fun CodeCard(info: YtParty.Info, events: Boolean = true) {
    val qr = remember(info.url) { com.lumera.app.ui.profiles.qrCode(info.url, 300) }
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(Color.White.copy(alpha = 0.07f))
            .padding(18.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    // Cyan while the TV reaches the internet relay, amber while it reconnects (the OS says
                    // "connected" in cyan, never green: whole-OS critic round 54)
                    Box(Modifier.size(8.dp).clip(CircleShape).background(if (info.online) (if (com.lumera.app.os.NeonOs.active) Color(0xFF3EF0FF) else Color(0xFF3DFFA8)) else Yt.Sun))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        // (beside the larger QR the state alone has room: the sheet is the party's own)
                        if (com.lumera.app.os.NeonOs.active) partyWord(info).substringAfter(" \u00B7 ") else partyWord(info),
                        style = YtType.eyebrow(11.sp, Yt.Sun), maxLines = 1
                    )
                }
                Spacer(Modifier.height(6.dp))
                // (QR only: the code still names the room, dimmed: typing it isn't enough tonight)
                // (Neon Tokyo OS: stepped down to fit its column with 12 dp to spare, never under
                // 24 sp: a code heavy in W and M ran up to the QR, looks critic round 36, m-137)
                // (sized against the sheet's own column, 340 dp less the card's padding, the QR and
                // 12 dp, never by asking its width while laid out: a BoxWithConstraints here could
                // not tell the sheet its height, which then squeezed Done, New code and End party
                // to empty pills; both critics round 38, m-137)
                if (com.lumera.app.os.NeonOs.active) {
                    val measurer = androidx.compose.ui.text.rememberTextMeasurer()
                    val room = with(androidx.compose.ui.platform.LocalDensity.current) { (340.dp - 36.dp - CODE_QR - 12.dp).roundToPx() }
                    val sp = remember(info.pretty, room) {
                        var v = 40f
                        while (v > 24f && measurer.measure(info.pretty, YtType.display(v.sp)).size.width > room) v -= 2f
                        v
                    }
                    Text(info.pretty, style = YtType.display(sp.sp).copy(color = if (info.scanOnly) Yt.Muted else Yt.Text), maxLines = 1, softWrap = false)
                }
                else Text(info.pretty, style = YtType.display(40.sp, if (info.scanOnly) Yt.Muted else Yt.Text), maxLines = 1)
                // (the whole address, on two lines where it needs them: run 395's showed only its
                // first part, the rest cut off)
                // (quiet, so the code is the one thing read first, broken after the host's name:
                // looks critic round 17 found two bold lines competing with it, m-129)
                Text(info.shortUrl.replaceFirst(".io/", ".io/\u200B"), style = Yt.body(13.sp, if (com.lumera.app.os.NeonOs.active) Yt.Muted else Yt.Text, if (com.lumera.app.os.NeonOs.active) FontWeight.Normal else FontWeight.Medium), maxLines = if (com.lumera.app.os.NeonOs.active) 3 else 2)
            }
            if (com.lumera.app.os.NeonOs.active) Spacer(Modifier.width(12.dp))
            if (qr != null) Image(qr.asImageBitmap(), null, Modifier.size(if (com.lumera.app.os.NeonOs.active) CODE_QR else 104.dp).clip(RoundedCornerShape(10.dp)))
        }
        AnimatedContent(info.lastEvent?.takeIf { events }, transitionSpec = { (fadeIn(tween(200)) + slideInVertically { it / 2 }) togetherWith fadeOut(tween(150)) }, label = "partyEvent") { e ->
            CutText(
                if (e != null) partyNews(e) else "Works on any network, 4G too.",
                style = Yt.body(13.sp, if (e != null) Yt.Sun else Yt.Muted, FontWeight.Medium),
                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 10.dp)
            )
        }
    }
}

/** The arrows never leave the sheet for the page behind it; a focus asked for by name does (as it closes). */
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
private fun Modifier.staysIn(): Modifier = this
    .focusProperties {
        exit = { way ->
            if (way == FocusDirection.Left || way == FocusDirection.Right || way == FocusDirection.Up || way == FocusDirection.Down) FocusRequester.Cancel
            else FocusRequester.Default
        }
    }
    .focusGroup()
