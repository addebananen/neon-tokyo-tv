package com.lumera.app.youtube.ui

import androidx.compose.material.icons.rounded.SkipNext
import com.lumera.app.ui.motion.osBottomFade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material3.Text
import coil.compose.AsyncImage
import com.lumera.app.os.osGhost
import com.lumera.app.youtube.YtComment
import com.lumera.app.youtube.YtCountdown
import com.lumera.app.youtube.YtEngine
import com.lumera.app.youtube.YtNowPlaying
import com.lumera.app.youtube.YtPlaylistSlot
import com.lumera.app.youtube.YtVideo
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first
import androidx.compose.animation.core.tween

/*
 * Neon Tokyo OS: the player's "More" panels, as YouTube's TV player has them: the video's chapters,
 * its description, its comments, and the account's playlists to save it to; and the card that
 * counts down to the next video when one ends. Each sits at the bottom right over the video, which
 * stays bright round it (pools under the words only, never a dim over the picture).
 */

/** The video's chapters, the one playing marked; picking one jumps there. */
@Composable
internal fun ChaptersSheet(now: YtNowPlaying, posMs: () -> Long, active: Boolean, back: Boolean, onPick: (Long) -> Unit) {
    val chapters = now.chapters
    val playing = remember(chapters) { chapters.indexOfLast { it.startMs <= posMs() }.coerceAtLeast(0) }
    val items = chapters.mapIndexed { i, c -> PickItem(i, c.title.ifBlank { "Chapter ${i + 1}" }, formatDuration(c.startMs.coerceAtLeast(1))) }
    PickSheet("CHAPTERS", items, playing, active, back = back) { i -> chapters.getOrNull(i)?.let { onPick(it.startMs) } }
}

/**
 * The account's playlists, Watch later first, each marked when the video is in it; OK puts it in
 * or takes it out, and the list stays open for the next one.
 */
@Composable
internal fun PlaylistsSheet(videoId: String, active: Boolean, back: Boolean, video: com.lumera.app.youtube.YtVideo? = null, onChanged: (String, Boolean) -> Unit) {
    // (Neon Tokyo OS, signed out: this TV's own Watch later and playlists, kept here: function
    // critic round 19 found Save to playlist only there with an account)
    val local = com.lumera.app.os.NeonOs.active && YtEngine.account.value == null && video != null
    // (Neon Tokyo OS: the account's lists as they were known last stand there at once, their ticks as YouTube
    // answers: every look at them began with "Finding your playlists"; critic round 72)
    var slots by remember(videoId) { mutableStateOf(if (local || !com.lumera.app.os.NeonOs.active) null else YtEngine.ownLists.takeIf { it.isNotEmpty() }?.map { (k, n) -> YtPlaylistSlot(k, n, false) }?.sortedBy { if (it.id == "WL") 0 else 1 }) }
    var guessed by remember(videoId) { mutableStateOf(slots != null) }
    // (pressed before the ticks came: sent once it is known the video isn't in it already)
    val early = remember(videoId) { LinkedHashSet<String>() }
    val scope = rememberCoroutineScope()
    // (Neon Tokyo OS: "New playlist", named here: function critic round 14
    // found a song could go only into a list that already existed)
    var naming by remember(videoId) { mutableStateOf(false) }
    var asked by remember(videoId) { mutableStateOf(0) }
    // (what came of a new playlist, said at the list's head: function critic round 15 found a refusal said nothing)
    var made by remember(videoId) { mutableStateOf<String?>(null) }
    // (Neon Tokyo OS: a list YouTube didn't send says so, with OK to ask again, not "no playlists
    // on this account"; function critic round 16)
    var failed by remember(videoId) { mutableStateOf(false) }
    // (the list YouTube just refused the video for: said on it, not only the tick taken back again)
    var refused by remember(videoId) { mutableStateOf<String?>(null) }
    LaunchedEffect(videoId, asked) {
        if (local) {
            val L = com.lumera.app.youtube.YtLocalLists
            slots = listOf(YtPlaylistSlot("WL", "Watch later", L.has(L.WATCH_LATER, videoId))) + L.lists().map { (k, n) -> YtPlaylistSlot(k, n, L.has(k, videoId)) }
            failed = false
            return@LaunchedEffect
        }
        val got = if (com.lumera.app.os.NeonOs.active) YtEngine.playlistsOrNull(videoId) else YtEngine.playlistsFor(videoId)
        failed = got == null
        // Watch later first, as YouTube lists it
        val picked = early.toSet()
        early.clear()
        guessed = false
        slots = got.orEmpty().sortedBy { if (it.id == "WL") 0 else 1 }.map { if (it.id in picked) it.copy(has = true) else it }
        if (got == null) picked.forEach { onChanged(it, false) }
        else got.filter { it.id in picked && !it.has }.forEach { p ->
            scope.launch {
                if (!com.lumera.app.youtube.YtAtOnce.keepIn(p.id, videoId, true)) {
                    slots = slots?.map { if (it.id == p.id) it.copy(has = false) else it }
                    refused = p.id
                    onChanged(p.id, false)
                }
            }
        }
        android.util.Log.i("NeonYouTube", "playlists for $videoId: ${got?.size ?: "no answer"}")
    }
    if (naming && com.lumera.app.os.NeonOs.active) {
        NewPlaylistSheet(active, video ?: com.lumera.app.youtube.YtPlayback.state.value.video?.takeIf { it.id == videoId }, music = com.lumera.app.youtube.YtPlayback.state.value.let { it.songMode && it.video?.id == videoId } || video?.kind == com.lumera.app.youtube.YtVideo.Kind.Music, local = local, onDone = { name ->
            naming = false
            if (name != null && local) {
                made = if (com.lumera.app.youtube.YtLocalLists.newList(name, video) != null) "\u2713 Made on this TV"
                    else if (com.lumera.app.youtube.YtLocalLists.lists().size >= com.lumera.app.youtube.YtLocalLists.MAX_LISTS) "This TV keeps ${com.lumera.app.youtube.YtLocalLists.MAX_LISTS} playlists: delete one first"
                    else "Not made, try again"
                asked++
            } else if (name != null) scope.launch {
                // (the new list stands there, ticked, as it is made)
                val had = slots
                if (com.lumera.app.os.NeonOs.active && had != null) { made = null; slots = had.filter { it.id == "WL" } + YtPlaylistSlot(COMING_LIST, name, true) + had.filter { it.id != "WL" } }
                else slots = null
                made = if (YtEngine.newPlaylist(name, videoId)) "\u2713 Made" else "Not made, try again"
                asked++
                // (its own row says it from there on; whole-OS critic round 62)
                if (made?.startsWith("\u2713") == true) { delay(1_500); made = null }
            }
        })
        return
    }
    val list = slots
    val items = when {
        // (Watch later is there on every account and every TV: the panel stands with it from the first frame, the rest
        // under it as they come; looks critic round 73)
        list == null && com.lumera.app.os.NeonOs.active -> listOf(PickItem(-1, "Watch later"))
        list == null -> listOf(PickItem(-1, "Finding your playlists…"))
        list.isEmpty() && failed -> listOf(PickItem(RETRY_PLAYLISTS, "Couldn\u2019t load your playlists", "OK to try again"))
        list.isEmpty() -> listOf(PickItem(-1, if (local) "No playlists on this TV yet" else "No playlists on this account yet"))
        else -> list.mapIndexed { i, p -> PickItem(i, if (p.id == "WL") "Watch later" else p.title, if (p.id == refused && com.lumera.app.os.NeonOs.active) "Not taken, try again" else if (p.has) "✓ Saved" else null) }
    } + (if (com.lumera.app.os.NeonOs.active && list != null) listOf(PickItem(NEW_PLAYLIST, "New playlist", made)) else emptyList())
    PickSheet(if (local) "SAVE ON THIS TV" else "SAVE TO", items, items.first().key, active, back = back, dots = false) { i ->
        if (i == NEW_PLAYLIST) { naming = true; return@PickSheet }
        if (i == RETRY_PLAYLISTS) { slots = null; asked++; return@PickSheet }
        val p = list?.getOrNull(i) ?: return@PickSheet
        // (on its way to YouTube, with this video in it)
        if (p.id == COMING_LIST) return@PickSheet
        val on = !p.has
        slots = list.map { if (it.id == p.id) it.copy(has = on) else it }
        refused = null
        if (local && video != null) {
            val L = com.lumera.app.youtube.YtLocalLists
            L.set(if (p.id == "WL") L.WATCH_LATER else p.id, video, on)
            onChanged(p.id, on)
            return@PickSheet
        }
        // (Neon Tokyo OS: ticked and told of at the press, and once more should YouTube say no)
        if (com.lumera.app.os.NeonOs.active) {
            onChanged(p.id, on)
            if (guessed) { if (on) early += p.id else early -= p.id; return@PickSheet }
            scope.launch {
                if (!com.lumera.app.youtube.YtAtOnce.keepIn(p.id, videoId, on)) {
                    slots = slots?.map { if (it.id == p.id) it.copy(has = !on) else it }
                    refused = p.id
                    onChanged(p.id, !on)
                }
            }
        } else scope.launch {
            val ok = YtEngine.keepIn(p.id, videoId, on)
            if (!ok) { slots = slots?.map { if (it.id == p.id) it.copy(has = !on) else it }; refused = p.id }
            else onChanged(p.id, on)
        }
    }
}

private const val NEW_PLAYLIST = -2
private const val COMING_LIST = "coming"
private const val RETRY_PLAYLISTS = -3

/**
 * Neon Tokyo OS: a new playlist's name, typed on the search's keys or taken ready made; Create makes
 * it, with [video] in it first. [onDone] null: left unmade.
 */
@Composable
private fun NewPlaylistSheet(active: Boolean, video: com.lumera.app.youtube.YtVideo?, music: Boolean = true, local: Boolean = false, onDone: (String?) -> Unit) {
    // (Back leaves the name unmade and the list shows again, not the whole menu closed)
    androidx.activity.compose.BackHandler(enabled = active) { onDone(null) }
    val ideas = remember { nameIdeas(video, music) }
    Column(
        Modifier
            .padding(end = 55.dp, bottom = 26.dp)
            .width(440.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(Yt.Panel.copy(alpha = 0.985f))
            .border(1.dp, Yt.Glow.copy(alpha = 0.16f), RoundedCornerShape(24.dp))
            .padding(horizontal = 22.dp, vertical = 14.dp)
    ) {
        // (whose it is in the head's own line: with a line for it the panel was taller than the screen, and its
        // two buttons were squeezed till their words were gone; whole-OS critic round 69, critic round 79)
        Text("\u2039  NEW PLAYLIST  \u00B7  " + if (local) "ON THIS TV" else "PRIVATE", style = YtType.eyebrow(12.sp), modifier = Modifier.padding(bottom = 10.dp))
        NameTyping(
            "", done = "Create", hint = "Name it", active = active, ideas = ideas, onDone = onDone, tight = true
        )
    }
}

/** The player's Share switch and the second it holds, kept while the panel comes and goes (function critic round 31). */
internal class ShareHold {
    var at by mutableStateOf(-1)
    var fromHere by mutableStateOf(false)
}

/**
 * Neon Tokyo OS: YouTube's "Share" for a TV: the video's link as a QR a phone's camera opens, the
 * short link under it, and a switch to have it start where the TV is now.
 */
@Composable
internal fun SharePanel(now: YtNowPlaying, posMs: () -> Long, active: Boolean, back: Boolean, hold: ShareHold) {
    val id = now.video?.id ?: return
    // (the time as the panel opened: a link that changed under the camera would never be read)
    // (but the switch's time follows the video while it's off, as the card menu's does, and holds
    // from the second it's turned on: looks critic round 29 found it stood at the opening second)
    // (kept with the switch, so a panel opened again with it on holds the second it was set to:
    // function critic round 30)
    // (the switch and its second live in the player, not here: the panel goes from the screen when it
    // closes, so it reopened Off every time; function critic round 31)
    var live by remember(id) { mutableStateOf((posMs() / 1000L).toInt()) }
    val fromHere = hold.fromHere
    LaunchedEffect(id, active, fromHere) { while (active && !fromHere) { live = (posMs() / 1000L).toInt(); delay(500) } }
    val at = if (fromHere && hold.at >= 0) hold.at else live
    // (a live stream has no time to start at, and a Short opens as a Short: function critic round 13)
    val timed = at >= 5 && now.video?.isLive != true && !now.shorts
    val url = if (now.shorts) "https://youtube.com/shorts/$id" else "https://youtu.be/$id" + if (fromHere && timed) "?t=$at" else ""
    val qr = remember(url) { com.lumera.app.ui.profiles.qrCode(url, 360) }
    val me = remember { FocusRequester() }
    var inside by remember { mutableStateOf(false) }
    LaunchedEffect(active) { while (active) { delay(if (inside) 400 else 80); if (!inside) runCatching { me.requestFocus() } } }
    ReadPanel("SHARE", back) {
        // (the words beside the code centred on it, no empty foot under them: looks critic round 14, m-85)
        Row(Modifier.onFocusChanged { inside = it.hasFocus }.padding(horizontal = 24.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(196.dp).clip(RoundedCornerShape(14.dp)).background(Color.White).padding(10.dp)) {
                if (qr != null) androidx.compose.foundation.Image(qr.asImageBitmap(), "QR code for the video's link", Modifier.fillMaxSize())
            }
            Spacer(Modifier.width(24.dp))
            Column(Modifier.weight(1f)) {
                CutText(playerTitle(now.title), style = Yt.body(18.sp, Yt.Text, FontWeight.SemiBold), maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(url.removePrefix("https://"), style = Yt.body(16.sp, Yt.Text, FontWeight.Medium), maxLines = 1, modifier = Modifier.padding(top = 10.dp))
                Text("Point a phone\u2019s camera at the code to open the video on YouTube.", style = Yt.body(14.sp, Yt.Muted).copy(lineBreak = androidx.compose.ui.text.style.LineBreak.Heading), modifier = Modifier.padding(top = 6.dp, bottom = 14.dp))
                // (the row's words on the column's line: its plate reaches out by its own 16 dp
                // inset, looks critic round 16 found "Start at" 16 dp in from the title, m-85)
                // (no room kept for a chosen mark either: "Start at" stood 20 dp in from the title;
                // looks critic round 20, m-85)
                if (timed) PickRow(PickItem(0, "Start at ${formatDuration(at * 1000L)}", if (fromHere) "On" else "Off", toggle = true), on = false, more = false, dot = false,
                    // (its plate reaching out 16 dp at both ends, so the switch ends on the column's
                    // line as its words start on it: it stood 32 dp short of the panel's side; looks
                    // critic round 35, m-85)
                    modifier = Modifier.layout { m, c ->
                        val reach = 16.dp.roundToPx()
                        val w = if (c.hasBoundedWidth) c.maxWidth + 2 * reach else c.maxWidth
                        val p = m.measure(c.copy(minWidth = w, maxWidth = w))
                        layout(if (c.hasBoundedWidth) c.maxWidth else p.width, p.height) { p.place(-reach, 0) }
                    }.focusRequester(me)) {
                    if (active) {
                        if (!hold.fromHere) { hold.at = live; hold.fromHere = true } else hold.fromHere = false
                        android.util.Log.i("YtPlayer", "share: start at ${if (hold.fromHere) "${hold.at} s" else "the start"}")
                    }
                }
                // (with no switch to stand on, the panel itself holds the focus, so Back still closes it)
                else Box(Modifier.size(1.dp).focusRequester(me).focusable())
            }
        }
    }
    LaunchedEffect(id) { android.util.Log.i("YtPlayer", "share: link for $id") }
}

/** A wider glass panel for words to read (the description, the comments), at the bottom right. */
// (Neon Tokyo OS: every reading panel, description, comments, replies and share, one width, 600 dp:
// looks critic round 38 counted five panel widths over the player)
@Composable
private fun ReadPanel(title: String, back: Boolean, width: androidx.compose.ui.unit.Dp = if (com.lumera.app.os.NeonOs.active) 600.dp else 660.dp, content: @Composable () -> Unit) {
    Column(
        Modifier
            .padding(end = if (com.lumera.app.os.NeonOs.active) 55.dp else 36.dp, bottom = 36.dp)
            .width(width)
            // (Neon Tokyo OS: held off the screen's top as from its foot: looks critic round 7 found
            // the panel against the top edge, its title outside the safe area)
            .heightIn(max = if (com.lumera.app.os.NeonOs.active) 468.dp else 600.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(Yt.Panel.copy(alpha = 0.985f))
            .border(1.dp, Yt.Glow.copy(alpha = 0.16f), RoundedCornerShape(24.dp))
            .padding(vertical = 16.dp)
    ) {
        // (Neon Tokyo OS: the "‹" hung before the line, the word on the words' line, as the list
        // sheets have it: looks critic round 20, m-83/84/85)
        Text((if (back) "‹  " else "") + title, style = YtType.eyebrow(12.sp), modifier = Modifier.padding(start = if (back && com.lumera.app.os.NeonOs.active) 10.dp else 24.dp, bottom = 10.dp))
        content()
    }
}

/**
 * The video's description, as YouTube's "Description" panel: its name, views, date and likes, then
 * the words. Up and Down scroll it.
 */
@Composable
internal fun DescriptionPanel(now: YtNowPlaying, active: Boolean, back: Boolean) {
    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    val me = remember { FocusRequester() }
    var inside by remember { mutableStateOf(false) }
    LaunchedEffect(active) { while (active) { delay(if (inside) 400 else 80); if (!inside) runCatching { me.requestFocus() } } }
    // (Neon Tokyo OS: the panel as wide as its reading line, 540 dp and its sides: the words
    // stopped 72 dp short of its right edge; looks critic round 34)
    ReadPanel("DESCRIPTION", back) {
        Column(
            Modifier
                .focusRequester(me)
                .onFocusChanged { inside = it.hasFocus }
                .onKeyEvent { e ->
                    if (e.type != KeyEventType.KeyDown) return@onKeyEvent false
                    when (e.key) {
                        Key.DirectionDown -> { scope.launch { scroll.animateScrollBy(220f) }; true }
                        Key.DirectionUp -> { scope.launch { scroll.animateScrollBy(-220f) }; true }
                        // (Neon Tokyo OS: details YouTube didn't send are asked for again)
                        Key.DirectionCenter, Key.Enter -> if (com.lumera.app.os.NeonOs.active && com.lumera.app.youtube.YtPlayback.detailsFailed.value == now.video?.id && now.video != null) { com.lumera.app.youtube.YtPlayback.refreshDetails(); true } else false
                        Key.DirectionLeft, Key.DirectionRight -> true
                        else -> false
                    }
                }
                .focusable()
                // (Neon Tokyo OS: more words below melt away at the foot, so it reads as more to
                // scroll, not as the end: looks critic round 7)
                .osBottomFade(56.dp) { scroll.canScrollForward }
                .verticalScroll(scroll)
                .padding(horizontal = 24.dp)
        ) {
            CutText(playerTitle(now.title), style = Yt.body(20.sp, Yt.Text, FontWeight.SemiBold), maxLines = 3, overflow = TextOverflow.Ellipsis)
            val facts = listOfNotNull(
                now.channel.trim().takeIf { it.isNotBlank() },
                now.views.trim().takeIf { it.isNotBlank() },
                osDate(now.published).takeIf { it.isNotBlank() },
                now.likeCount.takeIf { it.isNotBlank() }?.let { "$it likes" }
            ).joinToString("  ·  ")
            if (facts.isNotEmpty()) Text(facts, style = Yt.body(14.sp, Yt.Muted), modifier = Modifier.padding(top = 6.dp, bottom = 14.dp))
            val os = com.lumera.app.os.NeonOs.active
            val words = remember(now.description) { if (os) tidyDescription(now.description) else androidx.compose.ui.text.AnnotatedString(now.description.trim()) }
            // (Neon Tokyo OS: details that never came are not "no description": they're asked for
            // again as the panel opens; looks critic round 13, m-83)
            val came = !os || com.lumera.app.youtube.YtPlayback.detailsOf.collectAsState().value == now.video?.id
            val failed = os && !came && com.lumera.app.youtube.YtPlayback.detailsFailed.collectAsState().value == now.video?.id
            if (os && !came) LaunchedEffect(now.video?.id) { com.lumera.app.youtube.YtPlayback.refreshDetails() }
            val coming = os && words.isBlank() && !came && !failed
            if (com.lumera.app.os.rememberOsWait(coming)) {
                val breath = com.lumera.app.os.rememberOsBreath()
                Column(Modifier.padding(top = 6.dp, bottom = 6.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    listOf(500.dp, 430.dp, 480.dp, 260.dp, 380.dp).forEach { w -> com.lumera.app.os.OsGhostLine(breath, w, 12.dp) }
                }
            }
            else if (!coming) Text(
                if (words.isBlank()) androidx.compose.ui.text.AnnotatedString(when {
                    came -> "This video has no description."
                    failed -> "YouTube didn\u2019t send the description. OK asks again."
                    else -> "Getting the description\u2026"
                }) else words,
                // (Neon Tokyo OS: a reading line of about seventy letters, a size up: ninety-five
                // to a line across the panel read as a wall; looks critic round 22, m-83)
                style = if (os) Yt.body(17.sp, Yt.Text).copy(lineHeight = 26.sp) else Yt.body(16.sp, Yt.Text).copy(lineHeight = 24.sp),
                modifier = if (os) Modifier.widthIn(max = 540.dp) else Modifier
            )
            Spacer(Modifier.height(12.dp))
        }
    }
}

private val INNER_SPACES = Regex("[ \u00A0]{2,}")

/**
 * Neon Tokyo OS: a description as it reads best on a TV: runs of empty lines (and lines of only
 * spaces) close to one empty line, and web links go quieter than the words round them, as there
 * is nothing to click (looks critic round 12 found four empty lines in a row, m-83).
 */
internal fun tidyDescription(raw: String): androidx.compose.ui.text.AnnotatedString {
    // (and two or more spaces inside a line as one, never at its start, where they may indent a
    // list: looks critic round 25 read double spaces as gaps in the words)
    val text = raw.replace("\r\n", "\n").lines().joinToString("\n") { l ->
        val lead = if (l.isBlank()) "" else l.takeWhile { it == ' ' || it == '\t' }
        lead + l.substring(lead.length).trimEnd().replace(INNER_SPACES, " ")
    }.replace(Regex("\n{3,}"), "\n\n").trim()
    return androidx.compose.ui.text.buildAnnotatedString {
        append(text)
        Regex("https?://\\S+").findAll(text).forEach { m ->
            addStyle(androidx.compose.ui.text.SpanStyle(color = Yt.Muted), m.range.first, m.range.last + 1)
        }
    }
}

/**
 * The video's comments, as YouTube's TV app lists them: who, when, the words, likes and replies.
 * Down walks through them; the next page comes as the last one is reached.
 */
/**
 * Neon Tokyo OS: the comment whose replies show in the comments' panel (OK on a comment with
 * replies, as YouTube's TV app opens them; Back goes back to the comments). Function critic round 7.
 */
internal val commentThread = mutableStateOf<YtComment?>(null)

@Composable
internal fun CommentsPanel(key: String, active: Boolean, back: Boolean) {
    val thread by commentThread
    androidx.compose.runtime.DisposableEffect(key) { onDispose { commentThread.value = null } }
    LaunchedEffect(active) { if (!active) commentThread.value = null }
    // (the list keeps its place under the replies: Back lands on the comment that opened them)
    val shownThread = thread
    val replyKey = shownThread?.repliesKey
    if (com.lumera.app.os.NeonOs.active && shownThread != null && replyKey != null) {
        androidx.compose.runtime.key(replyKey) { RepliesPanel(shownThread, replyKey, active) }
        return
    }
    CommentsList(key, active, back)
}

/** Neon Tokyo OS: one comment's replies, under the comment itself. */
@Composable
private fun RepliesPanel(parent: YtComment, key: String, active: Boolean) {
    val replies = remember(key) { mutableStateListOf<YtComment>() }
    var next by remember(key) { mutableStateOf<String?>(key) }
    var loading by remember(key) { mutableStateOf(false) }
    var failed by remember(key) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    fun more() {
        val k = next ?: return
        if (loading) return
        loading = true
        scope.launch {
            val page = YtEngine.comments(k)
            if (page == null) failed = true
            else { failed = false; replies += page.comments.map { it.copy(repliesKey = null) }; next = page.next?.takeIf { page.comments.isNotEmpty() } }
            loading = false
            android.util.Log.i("NeonYouTube", "comment replies: ${replies.size} so far")
        }
    }
    LaunchedEffect(key) { more() }
    val list = rememberLazyListState()
    if (com.lumera.app.os.NeonOs.active) ReadsOn(list, key, size = { replies.size }, more = { next != null }, busy = { loading }) { more() }
    val first = remember { FocusRequester() }
    var inside by remember { mutableStateOf(false) }
    LaunchedEffect(active, replies.isNotEmpty()) { while (active && replies.isNotEmpty()) { delay(if (inside) 400 else 80); if (!inside) runCatching { first.requestFocus() } } }
    ReadPanel("REPLIES", true) {
        // (the comment they answer, quieter, above them)
        Row(Modifier.padding(start = 24.dp, end = 24.dp, bottom = 10.dp).alpha(0.72f)) {
            Text(parent.author, style = Yt.body(13.sp, Yt.Text, FontWeight.SemiBold), maxLines = 1)
            Spacer(Modifier.width(10.dp))
            CutText(parent.text, style = Yt.body(13.sp, Yt.Muted), maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        when {
            replies.isEmpty() && failed -> Column(Modifier.padding(horizontal = 24.dp, vertical = 8.dp)) {
                val again = remember { FocusRequester() }
                Text("The replies didn't load.", style = Yt.body(16.sp, Yt.Muted))
                Spacer(Modifier.height(16.dp))
                TextChip(if (loading) "Trying again…" else "Try again", lit = true, modifier = Modifier.focusRequester(again)) { failed = false; more() }
                LaunchedEffect(active) { if (active) { delay(120); runCatching { again.requestFocus() } } }
            }
            replies.isEmpty() && (loading || next != null) && com.lumera.app.os.NeonOs.active -> CommentsComing(shown = true, tall = 190.dp, lines = 2)
            replies.isEmpty() && (loading || next != null) -> Text("Finding the replies…", style = Yt.body(16.sp, Yt.Muted), modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp))
            replies.isEmpty() -> Text("No replies to show here.", style = Yt.body(16.sp, Yt.Muted), modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp))
            else -> LazyColumn(
                state = list,
                modifier = Modifier.onFocusChanged { inside = it.hasFocus }.padding(start = 28.dp),
                contentPadding = PaddingValues(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                itemsIndexed(replies, key = { i, _ -> "r$i" }) { i, c ->
                    CommentRow(c, if (i == 0) Modifier.focusRequester(first) else Modifier, onOpen = null) { if (i >= replies.size - 3) more() }
                }
                if (com.lumera.app.os.NeonOs.active && next != null) item(key = "coming") { CommentsComing(shown = true, tall = 116.dp, lines = 2) }
            }
        }
    }
}

/** Neon Tokyo OS: a video's first comments, asked for as More opens, so the panel opens with them (critic round 72). */
internal val CommentsAhead by lazy {
    com.lumera.app.os.OsAhead<String, com.lumera.app.youtube.YtCommentPage>(kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Default), most = 6, forMs = 5 * 60_000L) { YtEngine.comments(it) }
}

@Composable
private fun CommentsList(key: String, active: Boolean, back: Boolean) {
    // (Neon Tokyo OS: the comments read so far, kept while a comment's replies show, so Back lands
    // on that comment again rather than loading page one anew; function critic round 8)
    val kept = remember(key) { keptComments.takeIf { it?.key == key } }
    val ahead = remember(key) { if (kept == null && com.lumera.app.os.NeonOs.active) CommentsAhead.ready(key)?.takeIf { it.comments.isNotEmpty() } else null }
    val comments = remember(key) { mutableStateListOf<YtComment>().apply { (kept?.comments ?: ahead?.comments)?.let { addAll(it) } } }
    var next by remember(key) { mutableStateOf<String?>(if (kept != null) kept.next else if (ahead != null) ahead.next else key) }
    var loading by remember(key) { mutableStateOf(false) }
    var failed by remember(key) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    fun more() {
        val k = next ?: return
        if (loading) return
        loading = true
        scope.launch {
            val page = if (com.lumera.app.os.NeonOs.active && k == key) CommentsAhead.get(k) else YtEngine.comments(k)
            // (Neon Tokyo OS: no answer keeps the page to ask for again, Try again or the next
            // reach of the end: it read as "No comments" and stayed so; function critic round 7)
            if (page == null) failed = true
            else { failed = false; comments += page.comments; next = page.next }
            if (page != null && page.comments.isEmpty()) next = null
            if (page == null && !com.lumera.app.os.NeonOs.active) next = null
            loading = false
            android.util.Log.i("NeonYouTube", "comments: ${comments.size} so far")
        }
    }
    LaunchedEffect(key) { if (comments.isEmpty()) more() }
    val first = remember { FocusRequester() }
    val returnTo = remember { FocusRequester() }
    val backAt = kept?.at?.takeIf { it in comments.indices } ?: -1
    var inside by remember { mutableStateOf(false) }
    LaunchedEffect(active, comments.isNotEmpty()) {
        while (active && comments.isNotEmpty()) {
            delay(if (inside) 400 else 80)
            if (!inside) runCatching { if (backAt >= 0) returnTo.requestFocus() else first.requestFocus() }
        }
    }
    val coming = comments.isEmpty() && (loading || next != null) && !failed && com.lumera.app.os.NeonOs.active
    val comingShown = com.lumera.app.os.rememberOsWait(coming)
    ReadPanel("COMMENTS", back) {
        when {
            coming || comingShown -> CommentsComing(comingShown)
            comments.isEmpty() && (loading || next != null) && !failed -> Text("Finding the comments…", style = Yt.body(16.sp, Yt.Muted), modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp))
            comments.isEmpty() && failed && next != null -> Column(Modifier.padding(horizontal = 24.dp, vertical = 8.dp)) {
                val again = remember { FocusRequester() }
                Text("The comments didn't load.", style = Yt.body(16.sp, Yt.Muted))
                Spacer(Modifier.height(16.dp))
                TextChip(if (loading) "Trying again…" else "Try again", lit = true, modifier = Modifier.focusRequester(again)) { failed = false; more() }
                LaunchedEffect(active) { if (active) { delay(120); runCatching { again.requestFocus() } } }
            }
            comments.isEmpty() -> Text("No comments to show here.", style = Yt.body(16.sp, Yt.Muted), modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp))
            else -> {
                val list = rememberLazyListState(initialFirstVisibleItemIndex = (backAt - 1).coerceAtLeast(0))
                if (com.lumera.app.os.NeonOs.active) ReadsOn(list, key, size = { comments.size }, more = { next != null }, busy = { loading }) { more() }
                // (Neon Tokyo OS: the rows past the panel's foot melt away, as the description's do,
                // never a half row cut through: looks critic round 18, m-84)
                LazyColumn(state = list, modifier = Modifier.onFocusChanged { inside = it.hasFocus }.then(if (com.lumera.app.os.NeonOs.active) Modifier.osBottomFade(56.dp) { list.canScrollForward } else Modifier), contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = if (com.lumera.app.os.NeonOs.active) 24.dp else 0.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    itemsIndexed(comments, key = { i, _ -> "c$i" }) { i, c ->
                        CommentRow(
                            c, when (i) { backAt -> Modifier.focusRequester(returnTo); 0 -> Modifier.focusRequester(first); else -> Modifier },
                            onOpen = if (com.lumera.app.os.NeonOs.active && c.repliesKey != null) ({
                                android.util.Log.i("NeonYouTube", "comment replies: opened (${c.replies})")
                                keptComments = KeptComments(key, comments.toList(), next, i)
                                commentThread.value = c
                            }) else null
                        ) { if (i >= comments.size - 3) more() }
                    }
                    if (com.lumera.app.os.NeonOs.active && next != null) item(key = "coming") { CommentsComing(shown = true, tall = 116.dp, lines = 2) }
                }
            }
        }
    }
}

/** Neon Tokyo OS: Comments opened before the video's page has said where they are: the same panel and shapes, or why there are none. */
@Composable
internal fun CommentsSoon(id: String?, back: Boolean) {
    val said by com.lumera.app.youtube.YtPlayback.detailsOf.collectAsState()
    val failed by com.lumera.app.youtube.YtPlayback.detailsFailed.collectAsState()
    val off = id != null && said == id
    val lost = !off && id != null && failed == id
    val shown = com.lumera.app.os.rememberOsWait(!off && !lost)
    ReadPanel("COMMENTS", back) {
        if (!off && !lost) CommentsComing(shown)
        else Column(Modifier.padding(horizontal = 24.dp, vertical = 8.dp)) {
            Text(if (off) "Comments are turned off for this video." else "The comments didn\u2019t load.", style = Yt.body(16.sp, Yt.Muted))
            if (lost) {
                val again = remember { FocusRequester() }
                LaunchedEffect(Unit) { com.lumera.app.os.OsFocus.whenThere(again) }
                TextChip("Try again", lit = true, modifier = Modifier.padding(top = 16.dp).focusRequester(again)) { com.lumera.app.youtube.YtPlayback.refreshDetails() }
            }
        }
    }
}

/** Neon Tokyo OS: comments on their way: their shapes where they will stand, the panel as tall as it will be, so nothing moves as they come. */
@Composable
private fun CommentsComing(shown: Boolean, tall: androidx.compose.ui.unit.Dp = COMMENTS_TALL, lines: Int = 5) {
    val breath = com.lumera.app.os.rememberOsBreath()
    Column(Modifier.fillMaxWidth().height(tall).padding(horizontal = 24.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(24.dp)) {
        if (shown) listOf(0.92f, 0.66f, 0.84f, 0.58f, 0.76f).take(lines).forEach { w ->
            Row {
                Box(Modifier.size(32.dp).osGhost(breath, 16.dp))
                Spacer(Modifier.width(12.dp))
                Column {
                    com.lumera.app.os.OsGhostLine(breath, 96.dp, 9.dp)
                    Spacer(Modifier.height(10.dp))
                    com.lumera.app.os.OsGhostLine(breath, 470.dp * w, 11.dp)
                }
            }
        }
    }
}
private val COMMENTS_TALL = 402.dp

/**
 * Neon Tokyo OS: a list read a part at a time goes on ten rows before its end, and by itself after a part
 * that didn't come, slower and slower and at once as the network is back: Down stood dead at the twentieth
 * comment until one went up and down again (critic round 75).
 */
@Composable
internal fun ReadsOn(list: androidx.compose.foundation.lazy.LazyListState, key: Any?, size: () -> Int, more: () -> Boolean, busy: () -> Boolean, ask: () -> Unit) {
    val askNow by androidx.compose.runtime.rememberUpdatedState(ask)
    LaunchedEffect(list, key) {
        var tries = 0
        while (true) {
            androidx.compose.runtime.snapshotFlow { more() && !busy() && (list.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) >= size() - 10 }.first { it }
            val had = size()
            askNow()
            androidx.compose.runtime.snapshotFlow { busy() }.first { !it }
            if (size() > had || !more()) { tries = 0; continue }
            kotlinx.coroutines.withTimeoutOrNull((4_000L * ++tries).coerceAtMost(60_000L)) { com.lumera.app.youtube.YtNet.back.first() }
        }
    }
}

/** Neon Tokyo OS: a video's comments read so far and the one whose replies were opened. */
private class KeptComments(val key: String, val comments: List<YtComment>, val next: String?, val at: Int)
private var keptComments: KeptComments? = null

@Composable
private fun CommentRow(c: YtComment, modifier: Modifier, onOpen: (() -> Unit)? = null, onFocused: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val os = com.lumera.app.os.NeonOs.active
    // (the ring comes in the draw alone: three comments of many lines were laid out again for every frame of
    // a held arrow; critic round 75)
    val ring = animateFloatAsState(if (focused) 1f else 0f, if (os) tween(if (focused) 50 else 80) else Yt.focusSpring, label = "comment")
    val f = if (os) (if (focused) 1f else 0f) else ring.value
    // (Neon Tokyo OS: a comment of many lines is lit by a light plate and a bright rim, its words
    // staying white: a solid white block of a whole comment glared on a TV; looks critic round 19, m-84)
    val ink = Yt.Text
    val quiet = if (os) androidx.compose.ui.graphics.lerp(Yt.Muted, Color.White.copy(alpha = 0.8f), f) else Yt.Muted
    Row(
        modifier
            .fillMaxWidth()
            .drawBehind {
                val f = ring.value
                // (Neon Tokyo OS: the white focus plate every other list has, dark words on it: a
                // 10 % lift read as no focus at all; looks critic round 15, m-84)
                if (f > 0.01f) {
                    // (Neon Tokyo OS: the ring alone, without a faint plate under it, as the cards have
                    // it: looks critic round 42, m-84)
                    if (!os) drawRoundRect(Color.White, cornerRadius = CornerRadius(18.dp.toPx()), alpha = 0.10f * f)
                    if (os) {
                        // (the cards' own focus, one white ring of 2 dp, no halo round it: a third
                        // focus style of its own; looks critic round 41, m-84)
                        val w = 2.dp.toPx()
                        drawRoundRect(
                            Color.White.copy(alpha = 0.92f * f), topLeft = androidx.compose.ui.geometry.Offset(w / 2, w / 2),
                            size = androidx.compose.ui.geometry.Size(size.width - w, size.height - w),
                            cornerRadius = CornerRadius(18.dp.toPx() - w / 2), style = androidx.compose.ui.graphics.drawscope.Stroke(w)
                        )
                    }
                }
            }
            .onFocusChanged { focused = it.isFocused; if (it.isFocused) onFocused() }
            .then(if (onOpen != null) Modifier.clickable(remember { MutableInteractionSource() }, indication = null) { onOpen() } else Modifier.focusable())
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        // (Neon Tokyo OS: the writer's initial on their colour under the picture, as the chat has it,
        // and in place of a picture that is blank or one flat tone: an empty disc stood there;
        // looks critic round 35)
        if (com.lumera.app.os.NeonOs.active) Box(
            Modifier.size(36.dp).clip(CircleShape)
                .background(androidx.compose.ui.graphics.lerp(com.lumera.app.launcher.HomeCatalog.monogramColor(c.author.ifBlank { "?" }), Color.Black, 0.3f)),
            contentAlignment = Alignment.Center
        ) {
            Text(c.author.trimStart('@').take(1).uppercase(), style = Yt.body(15.sp, Color.White, FontWeight.SemiBold), maxLines = 1)
            var blankPhoto by remember(c.photo) { mutableStateOf(false) }
            if (c.photo != null && !blankPhoto) AsyncImage(
                coil.request.ImageRequest.Builder(androidx.compose.ui.platform.LocalContext.current).data(c.photo).size(96).allowHardware(false).build(),
                null, contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize(),
                onSuccess = { ok -> if (blankPicture(ok.result.drawable)) blankPhoto = true }
            )
        }
        else if (c.photo != null) AsyncImage(c.photo, null, contentScale = ContentScale.Crop, modifier = Modifier.size(36.dp).clip(CircleShape))
        else Box(Modifier.size(36.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.1f)))
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CutText(c.author, style = Yt.body(14.sp, ink, FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                if (c.published.isNotBlank()) Text("  ·  ${c.published}", style = Yt.body(13.sp, quiet), maxLines = 1)
            }
            CutText(c.text, style = Yt.body(15.sp, ink).copy(lineHeight = 22.sp), maxLines = if (focused) 12 else 4, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
            val counts = listOfNotNull(
                c.likes.takeIf { it.isNotBlank() && it != "0" }?.let { "${it.trim().replace(Regex("(?i)\\s*(likes|like)$"), "")} likes" },
                c.replies.takeIf { it.isNotBlank() && it != "0" }?.let {
                    // (YouTube may send the count with its word already: "791 replies"; critic round 4 read "791 replies replies")
                    val n = it.trim().replace(Regex("(?i)\\s*(replies|reply)$"), "")
                    // (Neon Tokyo OS: replies that open say so, with the key's mark)
                    // (on every comment whose replies open, not only the focused one, as the Account
                    // page's rows that open carry theirs: looks critic round 31)
                    (if (n == "1") "1 reply" else "$n replies") + if (onOpen != null) "  \u203A" else "" /* (no "OK ›": looks critic round 12 found it cryptic, m-84) */
                }
            ).joinToString("  ·  ")
            if (counts.isNotEmpty()) Text(counts, style = Yt.body(13.sp, quiet), modifier = Modifier.padding(top = 6.dp))
        }
    }
}

/**
 * What plays next, counted down as YouTube's TV app does: in the OS over the video's last seconds
 * (once it has ended [YtEndPage] takes over). Back (or Cancel) stays on the video.
 */
@Composable
internal fun UpNextCountdown(countdown: YtCountdown, onPlay: () -> Unit, onCancel: () -> Unit, modifier: Modifier = Modifier) {
    val play = remember { FocusRequester() }
    // (Neon Tokyo OS: over a video still playing, the card takes no focus: it only says what comes)
    val passive = com.lumera.app.os.NeonOs.active && countdown.early
    // (asked at once, the card's first frame already with Play now in focus, and only until it
    // has it: looks critic round 17 caught Play now unlit, m-99)
    // (keyed on what is counted down to, not the count itself: its end is set again to the
    // video's own time as it plays, which must not deal the card again; round 35)
    val dealt = countdown.next.id to countdown.early
    var playHas by remember(dealt) { mutableStateOf(false) }
    LaunchedEffect(dealt) { if (!passive) repeat(12) { if (playHas) return@LaunchedEffect; runCatching { play.requestFocus() }; delay(50) } }
    // (from the time truly left, not full: a card coming back as the deck went read 10 beside the
    // chip's 3 s; looks critic round 33, m-98)
    var left by remember(countdown) { mutableStateOf(((countdown.at - android.os.SystemClock.uptimeMillis()).toFloat() / countdown.lengthMs).coerceIn(0f, 1f)) }
    // (the small card fades in a moment after the deck has gone, never over it: looks critic round 33, m-98)
    val cardIn = remember(dealt) { androidx.compose.animation.core.Animatable(0f) }
    LaunchedEffect(dealt) { cardIn.animateTo(1f, androidx.compose.animation.core.tween(220, delayMillis = if (com.lumera.app.os.NeonOs.active && countdown.early) 180 else 0)) }
    LaunchedEffect(countdown) {
        while (true) {
            val rest = countdown.at - android.os.SystemClock.uptimeMillis()
            left = (rest.toFloat() / countdown.lengthMs).coerceIn(0f, 1f)
            if (rest <= 0) break
            delay(50)
        }
    }
    val v = countdown.next
    // Neon Tokyo OS: over a video still playing its last seconds the card is smaller, as YouTube's
    // own end card keeps out of the picture
    val small = com.lumera.app.os.NeonOs.active && countdown.early
    val pictureH = if (small) 170.dp else 216.dp
    // (hq720 is missing for many videos, run 326's among them: then the card's own still, then
    // the plain hqdefault every video has; run 352's card stayed empty on a painter that never loaded)
    val stills = remember(v.id) {
        // (Neon Tokyo OS: hqdefault, cropped, before a list's mqdefault, whose 4:3 videos hold side
        // bars: looks critic round 42)
        listOfNotNull(v.wideThumb, v.thumb?.takeUnless { com.lumera.app.os.NeonOs.active && it.contains("mqdefault") }, "https://i.ytimg.com/vi/${v.id}/hqdefault.jpg", v.thumb).filter { it.isNotBlank() }.distinct()
    }
    var tried by remember(v.id) { mutableStateOf(0) }
    var asked by remember(v.id) { mutableStateOf<Pair<String, Long>?>(null) }
    if (com.lumera.app.os.NeonOs.active && (v.channel.isBlank() || v.durationMs <= 0)) LaunchedEffect(v.id) {
        val meta = kotlinx.coroutines.withTimeoutOrNull(4_000L) { com.lumera.app.youtube.YtEngine.metadata(v.copy(playlistId = null)) }
        if (meta != null) asked = meta.author.orEmpty() to meta.durationMs
    }
    val channel = v.channel.ifBlank { asked?.first.orEmpty() }
    val length = v.durationMs.takeIf { it > 0 } ?: asked?.second?.takeIf { it > 0 }
    // (over a video still playing: a low strip at its corner, its still, the seconds and its name; the card
    // hid two thirds of the picture's height; looks critic round 69)
    if (small) {
        val strip = kotlin.math.ceil(left * countdown.lengthMs / 1000f).toInt().coerceAtLeast(1)
        Row(
            modifier.graphicsLayer { alpha = cardIn.value }.padding(end = 40.dp, bottom = 34.dp).width(384.dp).height(108.dp)
                .clip(RoundedCornerShape(20.dp)).background(Yt.Panel.copy(alpha = 0.985f)).border(1.dp, Yt.Glow.copy(alpha = 0.18f), RoundedCornerShape(20.dp)).padding(9.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AsyncImage(
                stills.getOrNull(tried), null, contentScale = ContentScale.Crop, modifier = Modifier.size(160.dp, 90.dp).clip(RoundedCornerShape(12.dp)).background(Yt.Raised),
                onError = { if (tried < stills.size - 1) tried++ }
            )
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f).height(90.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(28.dp), contentAlignment = Alignment.Center) {
                        androidx.compose.foundation.Canvas(Modifier.matchParentSize()) {
                            val w = 2.5.dp.toPx()
                            val box = androidx.compose.ui.geometry.Size(size.width - w, size.height - w)
                            val at = androidx.compose.ui.geometry.Offset(w / 2, w / 2)
                            drawArc(Color.White.copy(alpha = 0.16f), 0f, 360f, false, at, box, style = androidx.compose.ui.graphics.drawscope.Stroke(w))
                            drawArc(Yt.Red, -90f, 360f * left, false, at, box, style = androidx.compose.ui.graphics.drawscope.Stroke(w, cap = androidx.compose.ui.graphics.StrokeCap.Round))
                        }
                        Text("$strip", style = Yt.body(12.sp, Yt.Text, FontWeight.SemiBold).copy(fontFeatureSettings = "tnum"))
                    }
                    Spacer(Modifier.width(9.dp))
                    Text(nextWord(countdown.next), style = Yt.body(14.sp, Yt.Text, FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                CutText(playerTitle(v.title), style = Yt.body(14.sp, Yt.Text, FontWeight.Medium).copy(lineHeight = 17.sp), maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 5.dp))
                Spacer(Modifier.weight(1f))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Back", style = Yt.body(10.sp, Yt.Text, FontWeight.SemiBold), maxLines = 1, modifier = Modifier.border(1.dp, Color.White.copy(alpha = 0.4f), RoundedCornerShape(5.dp)).padding(horizontal = 5.dp, vertical = 1.dp))
                    Spacer(Modifier.width(7.dp))
                    Text("Stay on this video", style = Yt.body(12.sp, Yt.Muted), maxLines = 1)
                }
            }
        }
        return
    }
    val facts = if (com.lumera.app.os.NeonOs.active) listOfNotNull(channel.takeIf { it.isNotBlank() }, length?.let { formatDuration(it) }).joinToString("  \u00B7  ") else v.channel
    Column(
        modifier
            .graphicsLayer { alpha = cardIn.value }
            .padding(end = 56.dp, bottom = 48.dp)
            .width(if (small) 330.dp else 420.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(Yt.Panel.copy(alpha = 0.985f))
            .border(1.dp, Yt.Glow.copy(alpha = 0.18f), RoundedCornerShape(24.dp))
            .padding(18.dp)
    ) {
        // (never "0" in an empty ring at its last instant: looks critic round 22, m-98)
        val seconds = kotlin.math.ceil(left * countdown.lengthMs / 1000f).toInt().coerceAtLeast(1)
        // (Neon Tokyo OS: says it as the hint under the deck does, "Up next in 7 s": looks critic
        // round 6 read "UP NEXT IN 7" beside "Up next in 9 s" as two voices)
        if (com.lumera.app.os.NeonOs.active) {
            // (Neon Tokyo OS: the seconds big in a ring that runs out, as YouTube's TV app counts
            // down: "Up next in 9 s" in small grey type and a red line under the picture read as the
            // video's own progress; looks critic round 10, m-81)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
                    androidx.compose.foundation.Canvas(Modifier.matchParentSize()) {
                        val w = 3.dp.toPx()
                        val inset = w / 2
                        val box = androidx.compose.ui.geometry.Size(size.width - w, size.height - w)
                        drawArc(Color.White.copy(alpha = 0.16f), 0f, 360f, false, androidx.compose.ui.geometry.Offset(inset, inset), box, style = androidx.compose.ui.graphics.drawscope.Stroke(w))
                        // (over the video's last seconds the ring runs out too, white, to the video's
                        // end: a still grey ring read as a button out of focus, looks critic round 18, m-97)
                        // (red on both cards, the seconds to the video's end in it over its last
                        // seconds too: a thin light ring holding a mark said neither what nor when;
                        // looks critic round 21, m-97/m-98)
                        drawArc(Yt.Red, -90f, 360f * left, false, androidx.compose.ui.geometry.Offset(inset, inset), box, style = androidx.compose.ui.graphics.drawscope.Stroke(w, cap = androidx.compose.ui.graphics.StrokeCap.Round))
                    }
                    Text("$seconds", style = Yt.body(17.sp, Yt.Text, FontWeight.SemiBold).copy(fontFeatureSettings = "tnum"))
                }
                Spacer(Modifier.width(12.dp))
                Column {
                    Text(nextWord(countdown.next), style = Yt.body(16.sp, Yt.Text, FontWeight.SemiBold))
                    // (the ring already says the seconds: "Plays in 7 s" beside it said it twice, looks critic round 13)
                    // (what the seconds count to: the video's end, or the next one's start)
                    Text(if (passive) "Plays when this video ends" else "Starts on its own", style = Yt.body(13.sp, Yt.Muted), maxLines = 1)
                }
            }
        } else Text("UP NEXT IN $seconds", style = YtType.eyebrow(12.sp))
        Spacer(Modifier.height(if (com.lumera.app.os.NeonOs.active) 14.dp else 10.dp))
        // (Neon Tokyo OS: a soft night, not black, while the picture comes: looks critic round 6
        // found a black hole where it hadn't yet)
        Box(Modifier.fillMaxWidth().height(pictureH).clip(RoundedCornerShape(16.dp)).background(if (com.lumera.app.os.NeonOs.active) Yt.Raised else Color.Black)) {
            // (hq720 is missing for many videos, run 326's among them: then the card's own still, then
            // the plain hqdefault every video has; run 352's card stayed empty on a painter that never loaded)
            AsyncImage(
                stills.getOrNull(tried), null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxWidth().height(pictureH),
                onError = { if (tried < stills.size - 1) tried++ }
            )
            // the time left, as a red line running out along the picture's foot (the OS: the ring)
            if (!com.lumera.app.os.NeonOs.active) {
                Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(4.dp).background(Color.Black.copy(alpha = 0.4f)))
                Box(Modifier.align(Alignment.BottomStart).fillMaxWidth(left).height(4.dp).background(Yt.Red))
            }
        }
        Spacer(Modifier.height(12.dp))
        CutText(playerTitle(v.title), style = Yt.body(17.sp, Yt.Text, FontWeight.SemiBold), maxLines = 2, overflow = TextOverflow.Ellipsis)
        // (Neon Tokyo OS: the channel and the length, what one decides by: looks critic round 21;
        // asked of the video's own page when its card came without them, a few seconds at most:
        // function critic round 22 found both missing on run 628's countdown)
        // (Neon Tokyo OS: its line's room kept from the first frame, so the card doesn't grow 23 px
        // when the facts come: looks critic round 27, m-97 against m-98)
        if (facts.isNotBlank() || com.lumera.app.os.NeonOs.active) CutText(facts.ifBlank { " " }, style = Yt.body(14.sp, Yt.Muted), maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(14.dp))
        // (the Back key shown as a key and what it does, not an order: looks critic round 17 read
        // "Back to keep watching" as one, m-97)
        if (passive) Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Back", style = Yt.body(11.sp, Yt.Text, FontWeight.SemiBold), maxLines = 1,
                modifier = Modifier.border(1.dp, Color.White.copy(alpha = 0.4f), RoundedCornerShape(6.dp)).padding(horizontal = 7.dp, vertical = 2.dp)
            )
            Spacer(Modifier.width(9.dp))
            Text("Stay on this video", style = Yt.body(13.sp, Yt.Muted), maxLines = 1)
        }
        else Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TextChip("Play now", lit = true, modifier = Modifier.focusRequester(play).onFocusChanged { playHas = it.hasFocus }) { onPlay() }
            TextChip("Cancel") { onCancel() }
        }
    }
}

/** "Up next", or "Next episode" when [next] is the next one of the series that plays. */
internal fun nextWord(next: com.lumera.app.youtube.YtVideo?): String =
    if (next != null && com.lumera.app.youtube.YtPlayback.isNextEpisode(next)) com.lumera.app.youtube.YtSeries.nextWord(next.title) else "Up next"
