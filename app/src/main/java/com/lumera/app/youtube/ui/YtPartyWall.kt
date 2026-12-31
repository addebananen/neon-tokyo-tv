package com.lumera.app.youtube.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lumera.app.youtube.CoverRules
import com.lumera.app.youtube.YtLyrics
import com.lumera.app.youtube.YtNowPlaying
import com.lumera.app.youtube.YtParty
import com.lumera.app.youtube.YtVideo
import kotlinx.coroutines.delay

/**
 * Neon Tokyo OS: Now Playing at rest while a party is on, the room's jukebox: the song large with
 * the guest who picked it, whose turns come next, and the way in for whoever just came through
 * the door. Everything is sized to be read from the other side of a room full of people (party
 * critic, 26 Dec: at rest the wall showed the song and a small code, nothing of whose turn it was).
 */
@Composable
internal fun PartyWall(
    party: YtParty.Info, now: YtNowPlaying, words: YtLyrics?, night: () -> Float, pos: () -> Long, dur: () -> Long,
    /** The song's sleeve: a square one's side, a video's own picture's width. */
    sleeve: @Composable (Dp, Dp) -> Unit,
    /** Where the rest's slow wander is: the wall's code and its words stood in one place all night, the sleeve alone moved (party critic, 26 Dec). */
    wander: androidx.compose.ui.graphics.GraphicsLayerScope.() -> Unit
) {
    val video = now.video
    val step = songStep(48.dp)
    Box(
        Modifier.fillMaxSize()
            // (night under the words and the list, so the artist's picture never stands in them)
            .drawBehind { drawRect(Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.22f), 0.5f to Color.Black.copy(alpha = 0.36f), 1f to Color.Black.copy(alpha = 0.62f)), alpha = night()) }
            .padding(horizontal = 72.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(Modifier.fillMaxWidth()) {
            Row(Modifier.fillMaxWidth().height(WALL_SONG), verticalAlignment = Alignment.CenterVertically) {
                sleeve(WALL_SONG, 352.dp)
                Spacer(Modifier.width(40.dp))
                Column(Modifier.weight(1f).height(WALL_SONG).graphicsLayer { alpha = wordsIn(night()); wander() }) {
                    Text("NOW PLAYING" + (restSleepWords()?.let { "  \u00B7  \u263E $it" } ?: ""), style = YtType.eyebrow(13.sp), maxLines = 1)
                    Spacer(Modifier.height(6.dp))
                    AnimatedContent(
                        SongFace(video?.id, null, now.title.ifBlank { video?.title.orEmpty() }, now.channel.ifBlank { video?.channel.orEmpty() }, guest = video?.id?.let { now.addedBy[it] }),
                        contentKey = { it.id }, transitionSpec = { songTurn(step, behind = 80, deep = false) }, label = "wallName"
                    ) { face ->
                        Column(Modifier.fillMaxWidth()) {
                            CutText(playerTitle(face.title), style = YtType.display(36.sp).copy(lineHeight = 41.sp), maxLines = 2, overflow = TextOverflow.Ellipsis)
                            CutText(face.by, style = Yt.body(19.sp, Color.White.copy(alpha = 0.8f), FontWeight.Medium), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
                            // (whose song it is, the first thing the room asks)
                            // (their own disc and their name, not a line larger than the singer's: looks critic round 75)
                            face.guest?.takeIf { it.isNotBlank() }?.let { who ->
                                androidx.compose.foundation.layout.Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 10.dp)) {
                                    Box(Modifier.size(28.dp).clip(CircleShape).background(androidx.compose.ui.graphics.lerp(com.lumera.app.launcher.HomeCatalog.monogramColor(who), Color.Black, 0.2f)), contentAlignment = Alignment.Center) {
                                        Text(who.trim().take(1).uppercase(), style = Yt.body(14.sp, Color.White, FontWeight.SemiBold), maxLines = 1)
                                    }
                                    CutText("$who\u2019s song", style = Yt.body(19.sp, Yt.Sun, FontWeight.Medium), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 10.dp))
                                }
                            }
                        }
                    }
                    // (the line being sung in the room left, one line's worth of it at a time)
                    Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.BottomStart) {
                        words?.takeIf { it.synced && it.lines.isNotEmpty() }?.let { WallLine(it, pos) }
                    }
                    Spacer(Modifier.height(12.dp))
                    Box(Modifier.fillMaxWidth().height(4.dp).clip(CircleShape).drawBehind {
                        val d = dur()
                        val f = if (d > 0) (pos().toFloat() / d).coerceIn(0f, 1f) else 0f
                        drawRect(Color.White.copy(alpha = 0.18f))
                        drawRect(Color.White.copy(alpha = 0.85f), size = Size(size.width * f, size.height))
                    })
                }
            }
            Spacer(Modifier.height(26.dp))
            Row(Modifier.fillMaxWidth().height(WALL_FOOT).graphicsLayer { alpha = wordsIn(night()); wander() }) {
                WallNext(party, now, Modifier.weight(1f)) { dur().let { d -> d > 0 && d - pos() < NEXT_SOON_MS } }
                Spacer(Modifier.width(40.dp))
                WallJoin(party)
            }
        }
    }
}

/** The wall's song and its foot, high enough for the room, both together inside the screen's safe edges. */
private val WALL_SONG = 264.dp
private val WALL_FOOT = 168.dp
/** This near the song's end the guest whose turn is next is told so by name. */
private const val NEXT_SOON_MS = 40_000L

/** The words come once the night under them is dark, as the resting screen's own do. */
private fun wordsIn(night: Float) = ((night - 0.5f) * 2f).coerceIn(0f, 1f)

/** The line being sung, on two rows at the most. */
@Composable
private fun WallLine(l: YtLyrics, pos: () -> Long) {
    val at by remember(l) { derivedStateOf { l.lines.indexOfLast { it.atMs <= pos() + 250 } } }
    AnimatedContent(at, transitionSpec = { fadeIn(tween(280, 60)) togetherWith fadeOut(tween(160)) using null }, contentAlignment = Alignment.BottomStart, label = "wallLine") { i ->
        val line = l.lines.getOrNull(i)?.text.orEmpty()
        var size by remember(line) { mutableIntStateOf(22) }
        Text(
            if (lyricGap(line)) "\u2022  \u2022  \u2022" else line,
            style = Yt.body(size.sp, Color.White.copy(alpha = 0.92f), FontWeight.SemiBold).copy(lineBreak = LineBreak.Heading, lineHeight = (size + 5).sp),
            maxLines = 2, overflow = TextOverflow.Ellipsis,
            // (a step smaller while it would be cut, never cut with "…")
            onTextLayout = { r -> if (r.hasVisualOverflow && size > 15) size -= 2 }
        )
    }
}

/** What comes next, each with the guest who picked it; what just happened stands in its heading's place for a moment. */
@Composable
private fun WallNext(party: YtParty.Info, now: YtNowPlaying, modifier: Modifier, soon: () -> Boolean) {
    val newsAt = party.lastEventAt
    val newsOn by produceState(false, newsAt) {
        val left = PARTY_NEWS_MS - (android.os.SystemClock.uptimeMillis() - newsAt)
        value = newsAt > 0L && left > 0
        if (value) { delay(left); value = false }
    }
    // (in the last round only what will play: the radio after its songs never comes)
    val next = remember(now.upNext, now.queued, now.repeat, party.last) {
        if (now.repeat == com.lumera.app.youtube.YtRepeat.One) emptyList() else (if (party.last) com.lumera.app.youtube.YtPlayback.roundQueue() else now.upNext).take(3)
    }
    val nearly by remember { derivedStateOf { soon() } }
    // (nobody's song waits: the room is told whose hands it is in, and that theirs goes first)
    val tvPicks = remember(now.upNext, now.queued, now.addedBy) { com.lumera.app.youtube.YtPlayback.queuedByHand().isEmpty() }
    val turn = next.firstOrNull()?.let { now.addedBy[it.id] }?.takeIf { it.isNotBlank() && nearly }
    Column(modifier) {
        AnimatedContent(
            party.lastEvent?.takeIf { newsOn } ?: turn?.let { TURN + it }, modifier = Modifier.height(26.dp),
            transitionSpec = {
                if (com.lumera.app.os.OsAccess.still) fadeIn(tween(240)) togetherWith fadeOut(tween(160))
                else (fadeIn(tween(240)) + slideInVertically(tween(320)) { it / 2 }) togetherWith fadeOut(tween(160))
            }, label = "wallNews"
        ) { news ->
            if (news?.startsWith(TURN) == true) CutText("${news.removePrefix(TURN)}, you\u2019re next", style = Yt.body(18.sp, Yt.Sun, FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis)
            else if (news != null) CutText(partyNews(news), style = Yt.body(18.sp, if (partyAdds(news)) Yt.Sun else Yt.Text, FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis)
            else Row(verticalAlignment = Alignment.CenterVertically) {
                Text(if (next.isEmpty()) "" else if (tvPicks && !party.last) (if (party.paused) "THE TV PICKS NEXT" else "THE TV PICKS  \u00B7  YOUR SONG GOES FIRST") else "UP NEXT", style = YtType.eyebrow(13.sp), maxLines = 1, softWrap = false)
            }
        }
        if (next.isEmpty()) {
            Text(
                if (now.repeat == com.lumera.app.youtube.YtRepeat.One) "This song again, until Repeat is turned off." else if (party.last && YtParty.roundJustCalled(now.video?.id)) "One more song each, then the party is over. Pick yours." else if (party.last) "The last song of the night." else if (party.paused) "Nothing more in the queue." else "Nothing more in the queue. The next song is yours to pick.",
                style = Yt.body(18.sp, Color.White.copy(alpha = 0.8f), FontWeight.Medium).copy(lineBreak = LineBreak.Heading), maxLines = 2, modifier = Modifier.padding(top = 8.dp)
            )
        } else androidx.compose.foundation.lazy.LazyColumn(userScrollEnabled = false, modifier = Modifier.fillMaxWidth().padding(top = 4.dp)) {
            // (the same song twice in a row of three still has a key of its own)
            itemsIndexed(next, key = { i, v -> v.id + "#" + next.take(i).count { it.id == v.id } }) { _, v ->
                WallTurn(v, now.addedBy[v.id], if (com.lumera.app.os.OsAccess.still) Modifier else Modifier.animateItem(tween(360), tween(520), tween(200)))
            }
        }
    }
}

/** Marks the line above the queue as someone's turn, not as news. */
private const val TURN = "\u0001"

/**
 * One turn to come: the song's sleeve, the guest whose it is large enough to be read from across the
 * room, and the song after it. "When is it me?" is what a room asks of a jukebox (party critic,
 * 26 Dec, round 4); three sleeves in a row with a name under each showed one record three times and
 * named no songs (looks critic round 69). One the TV picks has the song's name alone, dimmed.
 */
@Composable
private fun WallTurn(v: YtVideo, by: String?, modifier: Modifier) {
    val song = remember(v.id, v.title, v.channel) { CoverRules.query(v.title, v.channel)?.second ?: v.title }
    Row(modifier.fillMaxWidth().height(46.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.clip(RoundedCornerShape(8.dp))) { SongSquare(v, 40.dp) }
        Spacer(Modifier.width(14.dp))
        // (the song first, as a queue is read, and whose it is by their own disc and name at the right:
        // two amber columns of names stood before the songs; looks critic round 74)
        CutText(song, style = Yt.body(20.sp, Color.White.copy(alpha = if (by.isNullOrBlank()) 0.7f else 0.95f), FontWeight.SemiBold).copy(lineHeight = 25.sp), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        if (!by.isNullOrBlank()) {
            Spacer(Modifier.width(14.dp))
            CutText(by, style = WALL_GUEST, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 120.dp))
            Spacer(Modifier.width(10.dp))
            InitialDisc(by, 28.dp)
        }
    }
}
private val WALL_GUEST get() = Yt.body(17.sp, Yt.Sun, FontWeight.SemiBold).copy(lineHeight = 22.sp)

/** The way in: the QR large enough for a phone held at the sofa, and the code beside it. */
@Composable
private fun WallJoin(p: YtParty.Info) {
    val qr = remember(p.url) { com.lumera.app.ui.profiles.qrCode(p.url, 420) }
    Row(
        Modifier.height(WALL_FOOT).clip(RoundedCornerShape(22.dp)).background(Color.Black.copy(alpha = 0.4f)).padding(start = 22.dp, top = 10.dp, bottom = 10.dp, end = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.width(164.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(9.dp).clip(CircleShape).background(if (p.online) Color(0xFF3EF0FF) else Yt.Sun))
                Spacer(Modifier.width(9.dp))
                Text(if (p.online) "JOIN THE PARTY" else "CONNECTING", style = YtType.eyebrow(12.sp), maxLines = 1, softWrap = false)
            }
            Spacer(Modifier.height(6.dp))
            // (a party only the QR lets in names no code to type)
            if (!p.scanOnly) Text(p.pretty, style = YtType.display(29.sp), maxLines = 1, softWrap = false)
            val here = p.people.size
            val ends = partyEnds(p)
            val context = androidx.compose.ui.platform.LocalContext.current
            // (looked at again as the hour comes near)
            val planned by produceState(false, p.lastAt) { while (true) { value = p.lastAt > 0L && p.lastAt - System.currentTimeMillis() < 60 * 60_000L; delay(30_000) } }
            Text(
                when {
                    p.closing -> "No more songs" + (ends?.let { ": it ends about $it" } ?: ", the queue plays out")
                    p.last -> "Last round: one more song each" + (ends?.let { ". Ends about $it" } ?: "")
                    p.paused -> "Adding songs is paused"
                    planned -> "Last round at ${clock(context, p.lastAt)}"
                    here == 0 -> "Scan it and pick a song"
                    here == 1 -> "1 guest here"
                    else -> "$here guests here"
                },
                style = Yt.body(15.sp, Color.White.copy(alpha = 0.8f), FontWeight.Medium).copy(lineHeight = 19.sp), maxLines = 3, modifier = Modifier.padding(top = 6.dp)
            )
        }
        if (qr != null) {
            Spacer(Modifier.width(14.dp))
            Image(qr.asImageBitmap(), null, Modifier.size(148.dp).clip(RoundedCornerShape(14.dp)))
        }
    }
}
