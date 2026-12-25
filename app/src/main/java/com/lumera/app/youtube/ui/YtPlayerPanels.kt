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
import com.lumera.app.youtube.YtComment
import com.lumera.app.youtube.YtCountdown
import com.lumera.app.youtube.YtEngine
import com.lumera.app.youtube.YtNowPlaying
import com.lumera.app.youtube.YtPlaylistSlot
import com.lumera.app.youtube.YtVideo
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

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
    var slots by remember(videoId) { mutableStateOf<List<YtPlaylistSlot>?>(null) }
    val scope = rememberCoroutineScope()
    // (Neon Tokyo OS: "New playlist", named with the TV's keyboard: function critic round 14
    // found a song could go only into a list that already existed)
    var naming by remember(videoId) { mutableStateOf(false) }
    var asked by remember(videoId) { mutableStateOf(0) }
    // (what came of a new playlist, said at the list's head: function critic round 15 found a refusal said nothing)
    var made by remember(videoId) { mutableStateOf<String?>(null) }
    // (Neon Tokyo OS: a list YouTube didn't send says so, with OK to ask again, not "no playlists
    // on this account"; function critic round 16)
    var failed by remember(videoId) { mutableStateOf(false) }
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
        slots = got.orEmpty().sortedBy { if (it.id == "WL") 0 else 1 }
        android.util.Log.i("NeonYouTube", "playlists for $videoId: ${got?.size ?: "no answer"}")
    }
    if (naming && com.lumera.app.os.NeonOs.active) {
        NewPlaylistSheet(active, music = com.lumera.app.youtube.YtPlayback.state.value.let { it.songMode && it.video?.id == videoId } || video?.kind == com.lumera.app.youtube.YtVideo.Kind.Music, local = local, onDone = { name ->
            naming = false
            if (name != null && local) {
                made = if (com.lumera.app.youtube.YtLocalLists.newList(name, video) != null) "\u2713 Made on this TV"
                    else if (com.lumera.app.youtube.YtLocalLists.lists().size >= com.lumera.app.youtube.YtLocalLists.MAX_LISTS) "This TV keeps ${com.lumera.app.youtube.YtLocalLists.MAX_LISTS} playlists: delete one first"
                    else "Not made, try again"
                asked++
            } else if (name != null) scope.launch {
                slots = null
                made = if (YtEngine.newPlaylist(name, videoId)) "\u2713 Made" else "Not made, try again"
                asked++
            }
        })
        return
    }
    val list = slots
    val items = when {
        list == null -> listOf(PickItem(-1, "Finding your playlists…"))
        list.isEmpty() && failed -> listOf(PickItem(RETRY_PLAYLISTS, "Couldn\u2019t load your playlists", "OK to try again"))
        list.isEmpty() -> listOf(PickItem(-1, if (local) "No playlists on this TV yet" else "No playlists on this account yet"))
        else -> list.mapIndexed { i, p -> PickItem(i, if (p.id == "WL") "Watch later" else p.title, if (p.has) "✓ Saved" else null) }
    } + (if (com.lumera.app.os.NeonOs.active && list != null) listOf(PickItem(NEW_PLAYLIST, "New playlist", made)) else emptyList())
    PickSheet(if (local) "SAVE ON THIS TV" else "SAVE TO", items, items.first().key, active, back = back, dots = false) { i ->
        if (i == NEW_PLAYLIST) { naming = true; return@PickSheet }
        if (i == RETRY_PLAYLISTS) { slots = null; asked++; return@PickSheet }
        val p = list?.getOrNull(i) ?: return@PickSheet
        val on = !p.has
        slots = list.map { if (it.id == p.id) it.copy(has = on) else it }
        if (local && video != null) {
            val L = com.lumera.app.youtube.YtLocalLists
            L.set(if (p.id == "WL") L.WATCH_LATER else p.id, video, on)
            onChanged(p.id, on)
            return@PickSheet
        }
        scope.launch {
            val ok = YtEngine.keepIn(p.id, videoId, on)
            if (!ok) slots = slots?.map { if (it.id == p.id) it.copy(has = !on) else it }
            else onChanged(p.id, on)
        }
    }
}

private const val NEW_PLAYLIST = -2
private const val RETRY_PLAYLISTS = -3

/**
 * Neon Tokyo OS: a new playlist's name, typed with the TV's own keyboard (it opens as the field
 * takes the focus); OK on Create, or the keyboard's Done, makes it. [onDone] null: left unmade.
 */
@Composable
private fun NewPlaylistSheet(active: Boolean, music: Boolean = true, local: Boolean = false, onDone: (String?) -> Unit) {
    var name by remember { mutableStateOf("") }
    // (one press makes one playlist: a second OK while YouTube answers made two; function critic round 16)
    var sent by remember { mutableStateOf(false) }
    val field = remember { FocusRequester() }
    // (Back leaves the name unmade and the list shows again, not the whole menu closed)
    androidx.activity.compose.BackHandler(enabled = active) { onDone(null) }
    LaunchedEffect(active) { if (active) { delay(120); runCatching { field.requestFocus() } } }
    val make = { if (name.isNotBlank() && !sent) { sent = true; onDone(name.trim().take(150)) } }
    Column(
        Modifier
            .padding(end = 55.dp, bottom = 36.dp)
            .width(440.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(Yt.Panel.copy(alpha = 0.985f))
            .border(1.dp, Yt.Glow.copy(alpha = 0.16f), RoundedCornerShape(24.dp))
            .padding(horizontal = 22.dp, vertical = 16.dp)
    ) {
        Text("\u2039  NEW PLAYLIST", style = YtType.eyebrow(12.sp), modifier = Modifier.padding(bottom = 12.dp))
        var typing by remember { mutableStateOf(false) }
        androidx.compose.foundation.text.BasicTextField(
            value = name, onValueChange = { name = it.take(150) }, singleLine = true,
            textStyle = Yt.body(17.sp, Yt.Text, FontWeight.Medium),
            cursorBrush = androidx.compose.ui.graphics.SolidColor(Yt.Red),
            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Done),
            keyboardActions = androidx.compose.foundation.text.KeyboardActions(onDone = { make() }),
            modifier = Modifier.fillMaxWidth().focusRequester(field).onFocusChanged { typing = it.isFocused },
            decorationBox = { inner ->
                Box(
                    Modifier.fillMaxWidth().height(48.dp).clip(RoundedCornerShape(12.dp))
                        .background(Color.White.copy(alpha = if (typing) 0.14f else 0.08f))
                        .border(if (typing) 2.dp else 1.dp, Color.White.copy(alpha = if (typing) 0.7f else 0.16f), RoundedCornerShape(12.dp))
                        .padding(horizontal = 14.dp),
                    contentAlignment = Alignment.CenterStart
                ) {
                    if (name.isEmpty()) Text("Name it", style = Yt.body(17.sp, Yt.Muted))
                    inner()
                }
            }
        )
        Text(
            if (local) (if (music) "Kept on this TV. The song goes in first." else "Kept on this TV. The video goes in first.")
            else if (music) "Private, on your account. The song goes in first." else "Private, on your account. The video goes in first.", style = Yt.body(13.sp, Yt.Muted), modifier = Modifier.padding(top = 8.dp, bottom = 14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            TextChip("Create", lit = name.isNotBlank()) { make() }
            TextChip("Cancel") { onDone(null) }
        }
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
            Text(
                if (words.isBlank()) androidx.compose.ui.text.AnnotatedString(when {
                    came -> "This video has no description."
                    failed -> "YouTube didn\u2019t send the description. OK asks again."
                    else -> "The description hasn\u2019t come from YouTube yet. Asking again\u2026"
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
            replies.isEmpty() && (loading || next != null) -> Text("Finding the replies…", style = Yt.body(16.sp, Yt.Muted), modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp))
            replies.isEmpty() -> Text("No replies to show here.", style = Yt.body(16.sp, Yt.Muted), modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp))
            else -> LazyColumn(
                modifier = Modifier.onFocusChanged { inside = it.hasFocus }.padding(start = 28.dp),
                contentPadding = PaddingValues(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                itemsIndexed(replies, key = { i, _ -> "r$i" }) { i, c ->
                    CommentRow(c, if (i == 0) Modifier.focusRequester(first) else Modifier, onOpen = null) { if (i >= replies.size - 3) more() }
                }
            }
        }
    }
}

@Composable
private fun CommentsList(key: String, active: Boolean, back: Boolean) {
    // (Neon Tokyo OS: the comments read so far, kept while a comment's replies show, so Back lands
    // on that comment again rather than loading page one anew; function critic round 8)
    val kept = remember(key) { keptComments.takeIf { it?.key == key } }
    val comments = remember(key) { mutableStateListOf<YtComment>().apply { kept?.let { addAll(it.comments) } } }
    var next by remember(key) { mutableStateOf<String?>(if (kept != null) kept.next else key) }
    var loading by remember(key) { mutableStateOf(false) }
    var failed by remember(key) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    fun more() {
        val k = next ?: return
        if (loading) return
        loading = true
        scope.launch {
            val page = YtEngine.comments(k)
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
    ReadPanel("COMMENTS", back) {
        when {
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
                }
            }
        }
    }
}

/** Neon Tokyo OS: a video's comments read so far and the one whose replies were opened. */
private class KeptComments(val key: String, val comments: List<YtComment>, val next: String?, val at: Int)
private var keptComments: KeptComments? = null

@Composable
private fun CommentRow(c: YtComment, modifier: Modifier, onOpen: (() -> Unit)? = null, onFocused: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val f by animateFloatAsState(if (focused) 1f else 0f, Yt.focusSpring, label = "comment")
    val os = com.lumera.app.os.NeonOs.active
    // (Neon Tokyo OS: a comment of many lines is lit by a light plate and a bright rim, its words
    // staying white: a solid white block of a whole comment glared on a TV; looks critic round 19, m-84)
    val ink = Yt.Text
    val quiet = if (os) androidx.compose.ui.graphics.lerp(Yt.Muted, Color.White.copy(alpha = 0.8f), f) else Yt.Muted
    Row(
        modifier
            .fillMaxWidth()
            .drawBehind {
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
 * When a video ends: what plays next, with a line that runs out, as YouTube's TV app counts down.
 * OK plays it now, Back (or Cancel) stays on the video that ended.
 */
@Composable
internal fun UpNextCountdown(countdown: YtCountdown, onPlay: () -> Unit, onCancel: () -> Unit, modifier: Modifier = Modifier, onReplay: (() -> Unit)? = null) {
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
    val facts = if (com.lumera.app.os.NeonOs.active) listOfNotNull(channel.takeIf { it.isNotBlank() }, length?.let { formatDuration(it) }).joinToString("  \u00B7  ") else v.channel
    // (never "0" in an empty ring at its last instant: looks critic round 22, m-98)
    val secondsNow = kotlin.math.ceil(left * countdown.lengthMs / 1000f).toInt().coerceAtLeast(1)
    // Neon Tokyo OS: at a video's end, the countdown in the end card's own shape: the next video's
    // still beside its name, the ring and "Up next" where the end card says the video ended, on the
    // sheets' 36 dp foot and side lines (looks critic round 32 found it a tall card of its own, a
    // picture 512 px wide, ending 15 px over the others' foot, m-99 against m-100)
    if (com.lumera.app.os.NeonOs.active && !small) {
        Column(
            modifier
                .graphicsLayer { alpha = cardIn.value }
                .padding(end = 55.dp, bottom = 36.dp)
                .width(460.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(Yt.Panel.copy(alpha = 0.985f))
                .border(1.dp, Yt.Glow.copy(alpha = 0.18f), RoundedCornerShape(24.dp))
                .padding(start = 18.dp, top = 18.dp, end = 18.dp)
        ) {
            // (the ring and its seconds on the next video's still, as YouTube counts down on the
            // picture, and the words beside it in the end card's own lines, eyebrow then title: the
            // ring beside the eyebrow made the words a taller block than the still, the still left
            // floating in its middle; looks critic round 34)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.width(128.dp).height(72.dp).clip(RoundedCornerShape(12.dp)).background(Yt.Raised), contentAlignment = Alignment.Center) {
                    AsyncImage(stills.getOrNull(tried), null, contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize(), onError = { if (tried < stills.size - 1) tried++ })
                    Box(Modifier.matchParentSize().background(Color.Black.copy(alpha = 0.38f)))
                    // (a dark round pool under the ring, so it and its seconds hold on a white or
                    // yellow still: looks critic round 35)
                    Box(Modifier.size(64.dp).background(androidx.compose.ui.graphics.Brush.radialGradient(0f to Color.Black.copy(alpha = 0.62f), 0.7f to Color.Black.copy(alpha = 0.45f), 1f to Color.Transparent)))
                    // (the seconds as large as on the small card: looks critic round 33)
                    Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
                        androidx.compose.foundation.Canvas(Modifier.matchParentSize()) {
                            val w = 3.dp.toPx()
                            val inset = w / 2
                            val box = androidx.compose.ui.geometry.Size(size.width - w, size.height - w)
                            drawArc(Color.White.copy(alpha = 0.22f), 0f, 360f, false, androidx.compose.ui.geometry.Offset(inset, inset), box, style = androidx.compose.ui.graphics.drawscope.Stroke(w))
                            drawArc(Yt.Red, -90f, 360f * left, false, androidx.compose.ui.geometry.Offset(inset, inset), box, style = androidx.compose.ui.graphics.drawscope.Stroke(w, cap = androidx.compose.ui.graphics.StrokeCap.Round))
                        }
                        Text("$secondsNow", style = Yt.body(17.sp, Yt.Text, FontWeight.SemiBold).copy(fontFeatureSettings = "tnum"))
                    }
                }
                Spacer(Modifier.width(14.dp))
                // (the channel and the length as the words' third line, beside the still: alone under
                // it they left the card's right half empty; looks critic round 36, m-99)
                // (a title on two lines takes the length up on the eyebrow's line, "UP NEXT · 18:06",
                // and leaves the third line out, so the words stay as tall as the still: three lines
                // beside it floated the still in their middle again; looks critic round 37)
                androidx.compose.foundation.layout.BoxWithConstraints(Modifier.weight(1f)) {
                    val title = playerTitle(v.title)
                    val titleStyle = Yt.body(18.sp, Yt.Text, FontWeight.SemiBold).copy(lineBreak = androidx.compose.ui.text.style.LineBreak.Heading)
                    val measurer = androidx.compose.ui.text.rememberTextMeasurer()
                    val wide = constraints.maxWidth
                    val twoLines = remember(title, wide) { measurer.measure(title, titleStyle, maxLines = 2, constraints = androidx.compose.ui.unit.Constraints(maxWidth = wide)).lineCount >= 2 }
                    Column {
                        Text(if (twoLines && length != null) "${nextWord(v).uppercase()}  \u00B7  ${formatDuration(length)}" else nextWord(v).uppercase(), style = YtType.eyebrow(11.sp), maxLines = 1)
                        Spacer(Modifier.height(6.dp))
                        CutText(title, style = titleStyle, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        if (facts.isNotBlank() && !twoLines) {
                            Spacer(Modifier.height(4.dp))
                            CutText(facts, style = Yt.body(14.sp, Yt.Muted), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                TextChip("Play now", lit = true, modifier = Modifier.focusRequester(play).onFocusChanged { playHas = it.hasFocus }) { onPlay() }
                // (the end card's name and place for it: looks critic round 34)
                onReplay?.let { TextChip("Watch from the start") { it() } }
                TextChip("Cancel") { onCancel() }
            }
        }
        return
    }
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

/**
 * Neon Tokyo OS: the video ended and nothing was found to come after it, asked three ways: a card
 * where the countdown would stand, with Play again in focus and the way on to more videos, so the
 * last frame isn't left alone once a note has gone (function and looks critics round 28, m-98/m-99).
 */
@Composable
internal fun EndCard(title: String, onAgain: () -> Unit, onMore: () -> Unit, modifier: Modifier = Modifier, next: String? = null, autoplayOff: Boolean = false, onNext: () -> Unit = {}, still: String? = null, live: Boolean = false, finding: Boolean = false, onReplay: (() -> Unit)? = null, focusedAction: Array<(() -> Unit)?>? = null, nextVideo: YtVideo? = null) {
    val first = remember { FocusRequester() }
    var has by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { repeat(12) { if (has) return@LaunchedEffect; runCatching { first.requestFocus() }; delay(50) } }
    // (a replay that YouTube names late, while More videos held the focus as the only way on, takes
    // the focus as the card's first chip: function critic round 34)
    LaunchedEffect(live && next == null && onReplay != null) {
        // (never under a press the viewer is making: only on a card not yet touched; round 35)
        if (live && next == null && onReplay != null && !com.lumera.app.youtube.YtPlayback.endCardTouchedNow()) repeat(6) { runCatching { first.requestFocus() }; delay(50) }
    }
    Column(
        modifier
            // (the sheets' own foot and side lines: looks critic round 29 found 48 dp beside their 36)
            .padding(end = 55.dp, bottom = 36.dp)
            // (room for its three chips at their focused size: looks critic round 30; wider for a
            // stream's Play now, Watch from the start and More videos: looks critic round 35)
            .width(if (live && onReplay != null && next != null) 510.dp else 460.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(Yt.Panel.copy(alpha = 0.985f))
            .border(1.dp, Yt.Glow.copy(alpha = 0.18f), RoundedCornerShape(24.dp))
            // (the chips' own 18 dp under them is the card's foot, as its top: looks critic round 30
            // found 36 dp under them against 18 over the eyebrow)
            .padding(start = 18.dp, top = 18.dp, end = 18.dp)
    ) {
        // (its words as sentences of their own, never read on from a title cut with "…": looks
        // critic round 29; with what would come next named when there is one)
        // (with the video's own still beside its name, as YouTube's end screens show it: looks
        // critic round 29)
        // (the eyebrow says what happened, the line under the title what comes: "NOTHING UP NEXT"
        // over the ended video's own name read as if it were next; looks critic round 30)
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (still != null) {
                // (Neon Tokyo OS: the same size as the next video's still under it, so the two
                // texts start on one edge: looks critic round 41 found x 807 against x 740, m-100)
                val osStill = com.lumera.app.os.NeonOs.active
                AsyncImage(still, null, contentScale = ContentScale.Crop,
                    modifier = Modifier.width(if (osStill) 80.dp else 128.dp).height(if (osStill) 45.dp else 72.dp).clip(RoundedCornerShape(if (osStill) 8.dp else 12.dp)).background(Color.White.copy(alpha = 0.08f)))
                Spacer(Modifier.width(if (osStill) 12.dp else 14.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(if (live) "STREAM ENDED" else "VIDEO ENDED", style = YtType.eyebrow(11.sp))
                Spacer(Modifier.height(6.dp))
                CutText(playerTitle(title).ifBlank { if (live) "This stream" else "This video" }, style = Yt.body(18.sp, Yt.Text, FontWeight.SemiBold).let { if (com.lumera.app.os.NeonOs.active) it.copy(lineBreak = androidx.compose.ui.text.style.LineBreak.Heading) else it }, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        Spacer(Modifier.height(8.dp))
        // (Neon Tokyo OS: the next video's name in white after a grey "Up next:", so it reads as
        // the thing Play now starts, not as more of the note: looks critic round 31, m-100)
        // (while YouTube is still asked what comes next: said here, the card's buttons working
        // meanwhile; function and looks critics round 32)
        // (Neon Tokyo OS: in the next video's own shape, its still and lines breathing where they
        // will stand, so the card keeps its size when the next video comes; a lone line read as
        // the card's end: looks critic round 40, m-100)
        if (finding && next == null && com.lumera.app.os.NeonOs.active) Row(verticalAlignment = Alignment.CenterVertically) {
            val breath = loadingBreath()
            Box(Modifier.width(80.dp).height(45.dp).graphicsLayer { alpha = breath.value }.clip(RoundedCornerShape(8.dp)).background(Color.White.copy(alpha = 0.08f)))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("Finding what\u2019s next\u2026", style = Yt.body(13.sp, Yt.Muted), maxLines = 1)
                Box(Modifier.padding(top = 5.dp).fillMaxWidth(0.72f).height(12.dp).graphicsLayer { alpha = breath.value }.clip(RoundedCornerShape(5.dp)).background(Color.White.copy(alpha = 0.09f)))
                Box(Modifier.padding(top = 7.dp).fillMaxWidth(0.4f).height(10.dp).graphicsLayer { alpha = breath.value }.clip(RoundedCornerShape(4.dp)).background(Color.White.copy(alpha = 0.06f)))
            }
        }
        else if (finding && next == null) Text("Finding what\u2019s next\u2026", style = Yt.body(14.sp, Yt.Muted), maxLines = 1)
        // (Neon Tokyo OS: the next video as a small card of its own, its still, name, channel and
        // length, so Play now says what it starts as the countdown card does: looks critic round 38)
        else if (next != null && nextVideo != null && com.lumera.app.os.NeonOs.active) {
            val nv = nextVideo
            // (hqdefault, cropped to 16:9, before a list's mqdefault: a 4:3 video's mqdefault holds
            // side bars, hqdefault's bars are top and bottom and the crop takes them, as for the
            // ended still beside it; looks critic round 42, m-100)
            // (hqdefault first, before hq720 too, which pillarboxes a 4:3 video as mqdefault does; at
            // 80 dp wide its size is plenty: looks critic round 43)
            val stills = remember(nv.id) { listOfNotNull("https://i.ytimg.com/vi/${nv.id}/hqdefault.jpg", nv.wideThumb?.takeUnless { it.contains("mqdefault") }, nv.thumb, "https://i.ytimg.com/vi/${nv.id}/mqdefault.jpg").filter { it.isNotBlank() }.distinct() }
            var tried by remember(nv.id) { mutableStateOf(0) }
            // (the channel and length asked of the video's details when the list didn't carry them,
            // as the countdown card does: run 722's card said the length alone)
            var asked by remember(nv.id) { mutableStateOf<Pair<String, Long>?>(null) }
            if (nv.channel.isBlank() || nv.durationMs <= 0) LaunchedEffect(nv.id) {
                val meta = kotlinx.coroutines.withTimeoutOrNull(4_000L) { com.lumera.app.youtube.YtEngine.metadata(nv.copy(playlistId = null)) }
                if (meta != null) asked = meta.author.orEmpty() to meta.durationMs
            }
            val nvChannel = com.lumera.app.youtube.bylineName(nv.channel.ifBlank { asked?.first.orEmpty() })
            val nvLength = nv.durationMs.takeIf { it > 0 } ?: asked?.second?.takeIf { it > 0 }
            val facts = listOfNotNull(nvChannel.takeIf { it.isNotBlank() }, nvLength?.let { formatDuration(it) }).joinToString("  \u00B7  ")
            LaunchedEffect(nv.id) { android.util.Log.i("NeonYouTube", "end card: next video shown with its still (${nv.id}${if (facts.isNotBlank()) ", " + facts else ""})") }
            Row(verticalAlignment = Alignment.CenterVertically) {
                AsyncImage(stills.getOrNull(tried), null, contentScale = ContentScale.Crop, onError = { if (tried < stills.size - 1) tried++ },
                    modifier = Modifier.width(80.dp).height(45.dp).clip(RoundedCornerShape(8.dp)).background(Color.White.copy(alpha = 0.08f)))
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(if (autoplayOff) "Autoplay is off  \u00B7  ${nextWord(nv)}" else nextWord(nv), style = Yt.body(13.sp, Yt.Muted), maxLines = 1)
                    CutText(playerTitle(next), style = Yt.body(14.sp, Yt.Text, FontWeight.Medium), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    // (its line kept from the start, empty while the details are asked, so the card
                    // never grows under the eye when they come; 13 sp: looks critic round 40)
                    CutText(facts.ifBlank { "\u00A0" }, style = Yt.body(13.sp, Yt.Muted), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        else if (next != null && com.lumera.app.os.NeonOs.active) Text(
            androidx.compose.ui.text.buildAnnotatedString {
                append(if (autoplayOff) "Autoplay is off. Up next: " else "Up next: ")
                withStyle(androidx.compose.ui.text.SpanStyle(color = Yt.Text, fontWeight = FontWeight.Medium)) { append(playerTitle(next)) }
            },
            style = Yt.body(14.sp, Yt.Muted), maxLines = 2, overflow = TextOverflow.Ellipsis
        ) else CutText(
            when {
                next != null && autoplayOff -> "Autoplay is off. Up next: ${playerTitle(next)}"
                next != null -> "Up next: ${playerTitle(next)}"
                live -> "The live stream is over."
                else -> "Nothing is set to play after it."
            },
            style = Yt.body(14.sp, Yt.Muted), maxLines = 2, overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(16.dp))
        // ("Play now" for the next video, as the countdown card says it: "Play next" is the card
        // menus' "after this one"; looks critic round 30)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            val focus = Modifier.focusRequester(first).onFocusChanged { has = it.hasFocus }
            // (each chip says what it does while it has the focus, for the remote's Play key)
            // (by the chip's name, its action looked up anew on every pass: a chip that went away
            // gives none, one still in focus keeps its own though the others change; function
            // critics rounds 37 and 38)
            var litChip by remember { mutableStateOf<String?>(null) }
            // (read here in the card's body, so a focus move recomposes it and the SideEffect below
            // runs with the chip now lit: a read inside the SideEffect alone is not watched, and
            // Play kept the chip lit at the last recomposition; function critic round 39)
            val chip = litChip
            // (each said in the log by its name as Play presses it, so the walk knows which it was)
            fun named(n: String, f: (() -> Unit)?): (() -> Unit)? = f?.let { g -> { android.util.Log.i("NeonYouTube", "end card: Play on the \"$n\" chip"); g() } }
            androidx.compose.runtime.SideEffect {
                focusedAction?.set(0, when (chip) {
                    "again" -> named("Play again", onAgain.takeIf { !live })
                    "next" -> named("Play now", onNext.takeIf { next != null })
                    "replay" -> named("Watch from the start", onReplay?.takeIf { live })
                    "more" -> named("More videos", onMore)
                    else -> null
                })
            }
            fun Modifier.tells(name: String) = this.onFocusChanged { if (it.isFocused) litChip = name else if (litChip == name) litChip = null }
            if (!live) TextChip("Play again", lit = true, modifier = focus.tells("again")) { onAgain() }
            // (a stream that ended and is a replay now: from its start; function critic round 32)
            // (one name and one place for the replay on both cards, after Play now: looks critic
            // round 34 found "From the start" last on the countdown and "Watch from the start"
            // first here)
            if (next != null) TextChip("Play now", lit = live, modifier = (if (live) focus else Modifier).tells("next")) { onNext() }
            if (live && onReplay != null) TextChip("Watch from the start", lit = next == null, modifier = (if (next == null) focus else Modifier).tells("replay")) { onReplay() }
            TextChip("More videos", modifier = (if (live && next == null && onReplay == null) focus else Modifier).tells("more")) { onMore() }
        }
    }
}

/** "Up next", or "Next episode" when [next] is the next one of the series that plays. */
internal fun nextWord(next: com.lumera.app.youtube.YtVideo?): String =
    if (next != null && com.lumera.app.youtube.YtPlayback.isNextEpisode(next)) com.lumera.app.youtube.YtSeries.nextWord(next.title) else "Up next"
