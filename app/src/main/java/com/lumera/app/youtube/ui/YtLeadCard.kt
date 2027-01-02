package com.lumera.app.youtube.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.lumera.app.youtube.HomeLead

/**
 * Neon Tokyo OS: the words of what Home leads with ([HomeLead]), on the night beside its picture
 * ([LeadStage]): why it leads, its name, and Play with "Play something" beside it. Only the buttons
 * take the focus.
 */
@Composable
internal fun YtLeadCard(lead: HomeLead.Lead, first: FocusRequester, onPlay: () -> Unit, onSomething: (() -> Unit)?, onFocused: () -> Unit, goOn: String? = null, onGoOn: () -> Unit = {},
    /** Neon Tokyo OS, on Home: its picture stands behind the page ([LeadStage]), told here whether Play has the focus; no plate, and what is beside Play is its mark until the focus comes */
    onStage: (Boolean) -> Unit,
    /** ... and how far its name reaches from its start, in px: the picture begins clear of it */
    onReach: (Float) -> Unit = {},
    /** ... and how long one has, asked for from here ([com.lumera.app.youtube.YtWhen.Time]) */
    onTime: (() -> Unit)? = null
) {
    val v = lead.video
    // (with Play in focus the picture grows into the player, as a card's does: [YtFlight])
    var playLit by remember(v.id) { mutableStateOf(false) }
    // (what Home leads with is what is most likely played: its streams are asked for as it shows)
    androidx.compose.runtime.LaunchedEffect(v.id, playLit) { restThenWarm(com.lumera.app.youtube.YtFrames.of(v.id)?.video ?: v) }
    // (and OK going down on it asks again, whatever has run out since; critic round 77)
    LeadFrame(lead, v.title.let { playerTitle(it) }, first, bare = true, onReach = onReach, picture = {}, words = 0.52f, hint = if (holdHintOn.value && playLit) "Hold OK: play next, save" else null) {
        val word = when (lead.kind) { HomeLead.Kind.Resume -> "Continue"; HomeLead.Kind.Live -> "Watch live"; else -> "Play" }
        // (OK held on them opens the video's own menu, as on its card in a row)
        LeadChip(word, Icons.Rounded.PlayArrow, first, onFocused, last = onSomething == null && goOn == null && onTime == null, onHold = { YtCardMenu.ask(v) }, onPress = { com.lumera.app.youtube.YtPlayback.warm(v) }, seen = if (lead.kind == HomeLead.Kind.Resume) v.watchedPercent else 0, onLit = { playLit = it; onStage(it) }, onClick = onPlay)
        // (an evening dealt before and not over goes on, and a new one is a chip of its own beside it:
        // behind OK held nobody found it; both critics, round 46)
        if (goOn != null) LeadChip(goOn, Icons.AutoMirrored.Rounded.PlaylistPlay, null, onFocused, last = onSomething == null && onTime == null, onClick = onGoOn)
        if (onSomething != null) LeadChip("Play something", Icons.Rounded.Shuffle, null, onFocused, last = onTime == null, onHold = null, folds = true, onClick = onSomething)
        if (onTime != null) LeadChip("How long have you got?", Icons.Rounded.Schedule, null, onFocused, last = true, folds = true, onClick = onTime)
    }
}

/**
 * Neon Tokyo OS: what the music tab leads with: the music as it was left, or "Your mix"; the covers
 * of its songs stand fanned at the right, the first in front.
 */
@Composable
internal fun YtMusicLeadCard(lead: HomeLead.Lead, first: FocusRequester, onPlay: () -> Unit, onOther: (() -> Unit)?, onFocused: () -> Unit, onGoOn: (() -> Unit)? = null) {
    val session = lead.kind == HomeLead.Kind.Session
    // (its first song's streams asked for once it has stood a moment: OK is heard at once)
    androidx.compose.runtime.LaunchedEffect(lead.video.id) {
        kotlinx.coroutines.delay(1_200)
        val song = when (lead.kind) {
            HomeLead.Kind.Session -> com.lumera.app.youtube.YtSession.now()?.song
            HomeLead.Kind.Mix -> kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { com.lumera.app.youtube.MusicListens.mixSongs().firstOrNull() }
            else -> null
        }
        if (song != null) com.lumera.app.youtube.YtPlayback.warm(song)
    }
    // (a shelf's own playlist leads: its songs' sleeves, once its page is read; Play is quick then too)
    val shelf = lead.kind == HomeLead.Kind.Shelf
    val songsOf by androidx.compose.runtime.produceState<List<com.lumera.app.youtube.YtVideo>>(emptyList(), lead.video.id, shelf) {
        value = emptyList()
        if (!shelf) return@produceState
        value = (com.lumera.app.youtube.YtPagesKept.musicPage(lead.video.id)?.page as? com.lumera.app.youtube.YtMusicApi.MusicPage ?: runCatching { com.lumera.app.youtube.YtPagesKept.read(lead.video.id) }.getOrNull())?.songs.orEmpty()
    }
    androidx.compose.runtime.LaunchedEffect(songsOf) { songsOf.firstOrNull { it.playable }?.let { kotlinx.coroutines.delay(500); com.lumera.app.youtube.YtPlayback.warm(it) } }
    val busy = YtCardMenu.working.collectAsState().value == lead.video.id
    val covers = remember(lead.video.id, lead.row, songsOf) {
        if (shelf) return@remember (listOfNotNull(lead.video.thumb?.takeIf { it.isNotBlank() }) + songsOf.take(24).mapNotNull { it.thumb?.takeIf { t -> t.isNotBlank() } }).distinct().take(4)
        val songs = if (session) com.lumera.app.youtube.YtSession.now()?.let { listOf(it.song) + it.upNext }.orEmpty() else lead.row?.items.orEmpty().filter { it.id != lead.video.id }
        songs.take(24).mapNotNull { s -> com.lumera.app.youtube.CoverArt.known(s) ?: s.thumb?.takeIf { it.isNotBlank() } }.distinct().take(4)
    }
    LeadFrame(lead, lead.video.title, first, picture = {
        // (the last sleeve first, so the first stands in front; each a little smaller, further right and dimmer)
        // (and all of them clear of the words: five at 96 dp lay over the song's name; run 751's m-170)
        val step = if (covers.size > 1) minOf(96.dp, 172.dp / covers.lastIndex) else 0.dp
        covers.withIndex().reversed().forEach { (i, url) -> androidx.compose.runtime.key(url) {
            val side = 172.dp - 14.dp * i
            // (a sleeve is there once its picture is: plates of flat colour stood in the fan; looks critic round 76)
            // (but the one in front stands from the first moment, as a sleeve still dark: half the card was bare; looks critic round 78)
            var there by remember(url) { mutableStateOf(i == 0) }
            // (one known before the rest stands at the card's right; it moves aside as they come, and they
            // slide out from behind it: half the card was bare, then four of them landed; looks critic round 79)
            val aside = androidx.compose.animation.core.animateDpAsState(step * (covers.lastIndex - i), androidx.compose.animation.core.tween(260, easing = androidx.compose.animation.core.CubicBezierEasing(0.2f, 0f, 0f, 1f)), label = "aside")
            val shown = animateFloatAsState(if (there) 1f else 0f, androidx.compose.animation.core.tween(140), label = "sleeve")
            Box(
                Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 34.dp)
                    .graphicsLayer { translationX = -aside.value.toPx(); alpha = shown.value; rotationZ = (i - 1) * 2.2f; shadowElevation = 14.dp.toPx(); shape = RoundedCornerShape(12.dp); clip = true }
                    .size(side)
                    // (one quiet colour for all that waits: this one stood brown; looks critic round 80)
                    .background(Yt.Waits)
            ) {
                val fanContext = androidx.compose.ui.platform.LocalContext.current
                AsyncImage(remember(url) { coil.request.ImageRequest.Builder(fanContext).data(url).crossfade(if (i == 0) 140 else 0).build() }, null, contentScale = ContentScale.Crop, onSuccess = { there = true }, modifier = Modifier.fillMaxSize().graphicsLayer { val z = barsZoom(url); scaleX = z; scaleY = z })
                if (i > 0) Box(Modifier.fillMaxSize().background(Yt.Night.copy(alpha = 0.12f * i)))
                else if (busy) Box(Modifier.fillMaxSize().background(Yt.Night.copy(alpha = 0.5f)), contentAlignment = Alignment.Center) { NeonSpinner(size = 34.dp) }
            }
        } }
    }, words = 0.44f) {
        LeadChip(if (session) "Continue" else "Play", Icons.Rounded.PlayArrow, first, onFocused, last = onOther == null && onGoOn == null, onHold = if (shelf) ({ YtCardMenu.ask(lead.video) }) else null, onClick = onPlay)
        if (onGoOn != null) LeadChip(if (com.lumera.app.youtube.YtSession.slept()) "Where you fell asleep" else "Where you left off", Icons.AutoMirrored.Rounded.PlaylistPlay, null, onFocused, last = onOther == null, onClick = onGoOn)
        if (onOther != null) LeadChip(if (session) "Your mix" else "Shuffle", Icons.Rounded.Shuffle, null, onFocused, last = true, folds = onGoOn != null, onClick = onOther)
    }
}

/** Which of a video's stills leads, and the key it lies under in memory. */
private class LeadStill(val id: String, val frame: String?) {
    val stills = if (id.length != 11) listOfNotNull(frame) else listOfNotNull(frame?.takeIf { it.isNotEmpty() }) + listOf("https://i.ytimg.com/vi/$id/maxresdefault.jpg", "https://i.ytimg.com/vi/$id/hq720.jpg", "https://i.ytimg.com/vi/$id/hqdefault.jpg")
    var tried by mutableIntStateOf(0)
    var key: coil.memory.MemoryCache.Key? = null
    val url: String get() = stills.getOrElse(tried) { "" }
}

/**
 * A frame of the video itself before its card's picture, whose lettering the title lay over ([frameFor]);
 * then its large still, and the ones every video has, as the card's own do.
 */
@Composable
private fun rememberLeadStill(v: com.lumera.app.youtube.YtVideo): LeadStill {
    // (one begun here: the picture it was left on, and a frame one kept: that very frame; critic round 80)
    val own = com.lumera.app.youtube.YtLastFrame.news.collectAsState().value.let { n ->
        remember(v.id, n) { if (v.id.startsWith(com.lumera.app.youtube.YtFrames.CARD)) v.thumb else if (v.watchedPercent in 1..94) com.lumera.app.youtube.YtLastFrame.of(v.id) else null }
    }
    val frame = own ?: frameFor(v.id, large = true)
    return remember(v.id, frame) { LeadStill(v.id, frame) }
}

@Composable
private fun LeadPicture(v: com.lumera.app.youtube.YtVideo, at: LeadStill) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val frame = at.frame
    val stills = at.stills
    // (as it was when the page was kept, from the first frame: the page's right half was night until the
    // frame had been found and opened; else its card's colours; critic round 79)
    val stamp = remember(v.id) { com.lumera.app.youtube.YtSmall.of(com.lumera.app.youtube.YtSmall.leadKey(v.id)) }
    // (its card's small still first: on a slow line, or first after a start, the large one took
    // so long that the card stood with no picture at all; run 766's m-71 and m-153)
    // (where a frame is on its way, only once that has taken its time: two pictures in a second is a blink)
    // (its colours alone, never its lettering: that stood behind the name until the frame came; looks critic round 77)
    if (stamp != null) Box(Modifier.fillMaxSize().drawBehind { drawStamp(stamp) }) else YtWash(v.thumb, 0.5f)
    if (frame != null) AsyncImage(
        // (its card's small still at once where it is in memory, the large one over it)
        remember(v.id, at.tried, frame) {
            coil.request.ImageRequest.Builder(context).data(at.url).noBars()
                .apply { v.thumb?.takeIf { it.isNotBlank() && frame.isEmpty() }?.let { placeholderMemoryCacheKey(it) } }.crossfade(260).build()
        },
        null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize(),
        onError = { if (at.tried < stills.lastIndex) at.tried++ },
        // (YouTube's grey "no picture" is 120 x 90: the next still)
        onSuccess = { s -> at.key = s.result.memoryCacheKey; if (s.result.drawable.intrinsicWidth == 120 && at.tried < stills.lastIndex) at.tried++ }
    )
}

/**
 * Neon Tokyo OS: the one picture Home opens on: wide, with no plate and no edge, melting into the night
 * at its left and its foot, its colours falling on the row under it. The words of what leads stand on
 * the night beside it ([YtLeadCard]). It lies behind the rows and goes as they come up over it
 * (looks critic round 76: Home could have been any TV's).
 */
@Composable
internal fun LeadStage(lead: HomeLead.Lead?, lit: () -> Boolean, list: androidx.compose.foundation.lazy.LazyListState, modifier: Modifier = Modifier, /** how far the name beside it reaches, in px; 0: not known */ reach: () -> Float = { 0f }) {
    val gutter = LocalYtGutter.current
    val dim by leadDim(lead)
    androidx.compose.animation.AnimatedContent(
        lead?.video, contentKey = { it?.id },
        transitionSpec = { androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(320)) togetherWith androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(320)) using null },
        modifier = modifier.graphicsLayer {
            // (gone by the time the head has scrolled away)
            val off = if (list.firstVisibleItemIndex == 0) list.firstVisibleItemScrollOffset.toFloat() else Float.MAX_VALUE
            // (over the whole of its way up, its words going with it: over 72 dp it dropped out in one blow
            // while they still stood; looks critic round 79)
            val gone = (off / 220.dp.toPx()).coerceIn(0f, 1f)
            alpha = dim * (1f - gone * gone * (3f - 2f * gone))
            translationY = -(off * 0.7f).coerceAtMost(size.height)
        }, label = "leadStage"
    ) { v ->
        if (v == null) Box(Modifier.width(LEAD_W).height(LEAD_H))
        else {
            val at = rememberLeadStill(v)
            Box(
                Modifier.width(LEAD_W).height(LEAD_H)
                    .ytPictureSpot(lit(), 0.dp, id = v.id, url = at.url, key = { at.key })
                    .graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }
                    .drawWithContent {
                        drawContent()
                        // (the head's own marks are read over it whatever it shows)
                        drawRect(Brush.verticalGradient(0f to Yt.Night.copy(alpha = 0.62f), 1f to Color.Transparent, endY = 104.dp.toPx()))
                        // (none of it under the name, however long that is, then all of it over 180 dp: the name lay
                        // across whatever stood in the picture's first third; looks critic round 79)
                        // (and the closed rail, which the page stands beside: a long name still lay on it; looks critic round 80)
                        val from = ((RailClosed.toPx() + gutter.toPx() + (reach().takeIf { it > 0f } ?: 406.dp.toPx()) + 24.dp.toPx() - (960.dp.toPx() - size.width)) / size.width).coerceIn(0.06f, 0.62f)
                        val over = 180.dp.toPx() / size.width
                        drawRect(Brush.horizontalGradient(0f to Color.Transparent, from to Color.Transparent, from + over * 0.3f to Color.Black.copy(alpha = 0.22f), from + over * 0.7f to Color.Black.copy(alpha = 0.78f), from + over to Color.Black), blendMode = androidx.compose.ui.graphics.BlendMode.DstIn)
                        drawRect(Brush.verticalGradient(0f to Color.Black, 0.5f to Color.Black, 0.72f to Color.Black.copy(alpha = 0.6f), 0.88f to Color.Black.copy(alpha = 0.16f), 1f to Color.Transparent), blendMode = androidx.compose.ui.graphics.BlendMode.DstIn)
                    }
            ) { LeadPicture(v, at) }
        }
    }
}
private val LEAD_W = 660.dp
private val LEAD_H = 371.dp

/** How far what leads stands back with no network. */
@Composable
private fun leadDim(lead: HomeLead.Lead?): androidx.compose.runtime.State<Float> {
    val away = com.lumera.app.youtube.YtPlayback.offline.collectAsState().value && lead != null && lead.kind != HomeLead.Kind.Session && lead.kind != HomeLead.Kind.Disk && com.lumera.app.youtube.YtAhead.news.collectAsState().value.let { !com.lumera.app.youtube.YtAhead.ready(lead.video.id) }
    return androidx.compose.animation.core.animateFloatAsState(if (away) 0.55f else 1f, androidx.compose.animation.core.tween(260), label = "leadAway")
}

/** The lead card's plate (none where it is [bare]), its words ([words] of its width) and its buttons over [picture]. */
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
private fun LeadFrame(lead: HomeLead.Lead, title: String, play: FocusRequester, picture: @Composable BoxScope.() -> Unit, words: Float, hint: String? = null, bare: Boolean = false, onReach: ((Float) -> Unit)? = null, buttons: @Composable RowScope.() -> Unit) {
    val v = lead.video
    // (with no network it stands back as every card does that needs one)
    val dim by leadDim(lead)
    Box(
        Modifier
            .padding(start = LocalYtGutter.current, end = 55.dp, top = 2.dp, bottom = 4.dp)
            .fillMaxWidth()
            .height(212.dp)
            .then(if (bare) Modifier else Modifier.clip(RoundedCornerShape(22.dp)).background(Yt.Raised))
    ) {
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = dim }) { picture() }
        // (as much over the words as the chips carry under them, so what is seen stands in the
        // card's middle: 28 px over it and 42 under, run 751's m-126)
        Column(Modifier.align(Alignment.CenterStart).padding(start = if (bare) 0.dp else 28.dp, end = 12.dp, top = 18.dp).fillMaxWidth(words)) {
            val back = Modifier.graphicsLayer { alpha = dim; compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.ModulateAlpha }
            Row(back, verticalAlignment = Alignment.CenterVertically) {
                if (lead.kind == HomeLead.Kind.Live) Box(Modifier.padding(end = 8.dp).width(8.dp).height(8.dp).drawBehind { drawCircle(Yt.Red) })
                // (what one let lead says whose choice it is, in the colour one gave it; critic round 78)
                val own = if (lead.hand) com.lumera.app.youtube.YtMine.tintOf(lead.video) else null
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (own != null) { Box(Modifier.size(14.dp, 3.dp).background(Color(own), RoundedCornerShape(2.dp))); Spacer(Modifier.width(8.dp)) }
                    Text((if (lead.hand) "You chose  \u00B7  ${lead.why}" else lead.why).uppercase(), style = YtType.eyebrow(11.sp), maxLines = 1)
                }
            }
            CutText(title, style = YtType.headline(24.sp), maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = back.padding(top = 8.dp), onReach = { onReach?.invoke(it) })
            // (what holding OK does, in its place the first visits, as on a card in a row)
            if (hint != null) Text(hint, style = Yt.body(14.sp, Color.White, FontWeight.Medium), maxLines = 1, modifier = back.padding(top = 6.dp))
            else if (lead.facts.isNotBlank()) FactsText(lead.facts, style = Yt.body(14.sp, Yt.Muted, FontWeight.Medium), modifier = back.padding(top = 6.dp))
            // (three of them reach over the picture's faded edge rather than squeeze one another)
            // (Up from a card and Down from the head land on Play: the folded marks beside it lie as near
            // to the middle of the first card, and Up opened one of them; run 1051's yt-home-something)
            Row(
                Modifier.padding(top = 16.dp).wrapContentWidth(Alignment.Start, unbounded = true)
                    .focusProperties { enter = { d -> if (d == androidx.compose.ui.focus.FocusDirection.Up || d == androidx.compose.ui.focus.FocusDirection.Down) play else FocusRequester.Default } }
                    .focusGroup(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                // (the one in focus as bright as anywhere: it is where one is; critics, round 47)
                androidx.compose.runtime.CompositionLocalProvider(LeadDim provides { dim }) { buttons() }
            }
        }
        // How far one got, along the card's foot
        // (on Home it lies in the button that goes on with it: under them it belonged to nothing; looks critic round 77)
        if (!bare && v.watchedPercent in 1..99 && (lead.kind == HomeLead.Kind.Resume || lead.kind == HomeLead.Kind.Session)) Box(
            (if (bare) Modifier.align(Alignment.BottomStart).width(300.dp).height(3.dp).clip(RoundedCornerShape(2.dp)) else Modifier.align(Alignment.BottomStart).fillMaxWidth().height(4.dp)).drawBehind {
                drawRect(Color.White.copy(alpha = 0.16f))
                drawRect(Yt.Red, Offset.Zero, Size(size.width * v.watchedPercent / 100f, size.height))
            }
        )
    }
}

/** How far the lead card stands back ([LeadFrame]). */
private val LeadDim = androidx.compose.runtime.staticCompositionLocalOf<() -> Float> { { 1f } }

/**
 * One of the lead card's buttons; the [last] one keeps Right from leaving for another row. One that
 * [folds] is its mark alone until the focus opens it: the third of them lay over the picture's own
 * lettering (looks critic round 66, m-143).
 */
@Composable
private fun LeadChip(text: String, icon: ImageVector?, requester: FocusRequester?, onFocused: () -> Unit, last: Boolean, onHold: (() -> Unit)? = null, onPress: () -> Unit = {}, /** how far it was seen, a line in the button's own foot */ seen: Int = 0, onLit: (Boolean) -> Unit = {}, folds: Boolean = false, onClick: () -> Unit) {
    val sink = LocalFocusSink.current
    val self = remember { FocusRequester() }
    val dim = LeadDim.current
    var here by remember { mutableStateOf(false) }
    TextChip(
        text, lit = requester != null, icon = icon, folded = if (folds) !here else null,
        modifier = Modifier
            .graphicsLayer { alpha = if (here) 1f else dim(); compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.ModulateAlpha }
            .then(if (requester != null) Modifier.focusRequester(requester) else Modifier)
            .focusRequester(self)
            .then(if (last) Modifier.focusProperties { right = FocusRequester.Cancel } else Modifier)
            .onFocusChanged { here = it.isFocused; onLit(it.isFocused); if (it.isFocused) { sink(self); onFocused() } }
            .then(if (onHold != null) Modifier.holdForMenu(onPress = onPress, onHold = onHold) else Modifier)
            .then(if (seen !in 1..99) Modifier else Modifier.drawWithContent {
                drawContent()
                val side = 16.dp.toPx(); val h = 2.dp.toPx()
                val y = size.height - 18.dp.toPx() - 5.dp.toPx() - h
                val r = androidx.compose.ui.geometry.CornerRadius(h / 2f)
                drawRoundRect(if (here) Yt.Night.copy(alpha = 0.18f) else Color.White.copy(alpha = 0.2f), Offset(side, y), Size(size.width - 2 * side, h), r)
                drawRoundRect(Yt.Red, Offset(side, y), Size((size.width - 2 * side) * seen / 100f, h), r)
            }),
        onClick = onClick
    )
}

/**
 * Neon Tokyo OS: what the words most likely mean on YouTube Music, one large answer over the rest: its
 * picture, its name and what one wants of it a press away. It stood as the first of three equal
 * cards, and an album or an artist took a page more to hear (looks critic round 66).
 */
@Composable
internal fun YtTopResult(v: com.lumera.app.youtube.YtVideo, first: FocusRequester?, onOpen: () -> Unit, onFocused: () -> Unit, modifier: Modifier = Modifier) {
    val move = LocalCardMove.current
    fun does(action: CardAction) { YtCardMenu.asCard(); move(v, action) }
    val song = v.playable
    val artist = v.kind == com.lumera.app.youtube.YtVideo.Kind.Channel
    // (a song's streams are asked for as it stands there: OK is heard at once)
    if (song) androidx.compose.runtime.LaunchedEffect(v.id) { restThenWarm(v) }
    // (and an album's or an artist's songs read ahead: Play stood mute until the network had answered;
    // critic of an evening with music, round 4)
    else androidx.compose.runtime.LaunchedEffect(v.id) { restThenWarm(v, page = true, rest = 500) }
    val busy = YtCardMenu.working.collectAsState().value == v.id
    val here = remember { FocusRequester() }
    // (a record one is in the middle of says where, and goes on from there with one press: it was begun
    // from its first song again; critic of an evening with music, round 5. Held while a button is stood
    // on: the first of them moved from under the focus as its song changed)
    val marks by com.lumera.app.youtube.YtMarks.news.collectAsState()
    var onIt by remember(v.id) { mutableStateOf(false) }
    var mark by remember(v.id) { mutableStateOf(if (song || artist) null else com.lumera.app.youtube.YtMarks.of(v.id)) }
    androidx.compose.runtime.LaunchedEffect(v.id, marks, onIt) {
        if (onIt || song || artist) return@LaunchedEffect
        // (between two of the buttons the focus is on neither for a moment)
        kotlinx.coroutines.delay(150)
        mark = com.lumera.app.youtube.YtMarks.of(v.id)
    }
    val left = mark
    Row(
        modifier.fillMaxWidth().height(132.dp).clip(RoundedCornerShape(20.dp)).background(Color.White.copy(alpha = 0.07f)).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(contentAlignment = Alignment.Center) {
            AsyncImage(
                com.lumera.app.youtube.CoverArt.known(v) ?: v.thumb, null, contentScale = ContentScale.Crop,
                modifier = Modifier.size(108.dp).clip(if (artist) androidx.compose.foundation.shape.CircleShape else RoundedCornerShape(12.dp))
                    .graphicsLayer { alpha = if (busy) 0.45f else 1f }
            )
            if (busy) NeonSpinner(size = 34.dp)
        }
        Column(Modifier.padding(start = 18.dp).weight(1f)) {
            Text(v.title, style = Yt.body(22.sp, Yt.Text, FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                remember(v) { HomeLead.facts(v).ifBlank { if (artist) "Artist" else if (song) "Song" else "Album" } } + (left?.let { "  \u00B7  ${it.at} of ${it.of}" } ?: ""),
                style = Yt.body(13.5.sp, Yt.Muted), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 1.dp)
            )
            // (the chips carry air under them for a chosen one's dot, which none here has)
            Row(Modifier.onFocusChanged { onIt = it.hasFocus }.padding(top = 10.dp).height(44.dp).wrapContentHeight(Alignment.Top, unbounded = true), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                val hold = { YtCardMenu.ask(v) }
                if (left != null) LeadChip("Go on from ${left.at}", Icons.Rounded.PlayArrow, first ?: here, onFocused, last = false, onHold = hold) { does(CardAction.PageGoOn) }
                LeadChip("Play", if (left != null) null else Icons.Rounded.PlayArrow, if (left != null) null else first ?: here, onFocused, last = false, onHold = hold) { if (song) onOpen() else does(CardAction.PagePlay) }
                if (song) LeadChip("Radio", Icons.Rounded.Radio, null, onFocused, last = true, onHold = hold) { does(CardAction.StartRadio) }
                else {
                    if (artist) LeadChip("Radio", Icons.Rounded.Radio, null, onFocused, last = false, onHold = hold) { does(CardAction.PageRadio) }
                    // (words alone: with a mark of its own the third of them had no room for its last letter, run 827)
                    LeadChip("Open", null, null, onFocused, last = true, onHold = hold, onClick = onOpen)
                }
            }
        }
    }
}

/** How many of its songs stand under the large answer, in two columns, each as long as the other. */
private const val TOP_SONGS = 6
private val TOP_SONG = 48.dp
/** An artist's song's plays, among its facts. */
private val PLAYS = Regex("[\\d.,]+\\s?[KMB]? plays", RegexOption.IGNORE_CASE)

/**
 * Neon Tokyo OS: the record's first songs, or what its artist is best known for, right under the large
 * answer: "that album, the fourth song" took a page of its own (critic of an evening with music, round
 * 4). One picked plays on through the rest. Their room is kept while they are on their way.
 */
@Composable
internal fun YtTopSongs(v: com.lumera.app.youtube.YtVideo, onOpen: (com.lumera.app.youtube.YtVideo, com.lumera.app.youtube.YtRow) -> Unit, onFocused: (com.lumera.app.youtube.YtVideo) -> Unit) {
    if (v.playable) return
    var asked by remember(v.id) { mutableStateOf(false) }
    val page by androidx.compose.runtime.produceState(com.lumera.app.youtube.YtPagesKept.musicPage(v.id)?.page as? com.lumera.app.youtube.YtMusicApi.MusicPage, v.id) {
        if (value == null) { kotlinx.coroutines.delay(600); value = runCatching { com.lumera.app.youtube.YtPagesKept.read(v.id) }.getOrNull() }
        asked = true
    }
    // (an even count: five of them left a hole in the second column)
    val songs = page?.songs.orEmpty().filter { it.playable }.take(TOP_SONGS).let { if (it.size > 1) it.dropLast(it.size % 2) else it }
    if (songs.isEmpty() && asked) return
    val rows = if (songs.isEmpty()) TOP_SONGS / 2 else (songs.size + 1) / 2
    val artist = v.kind == com.lumera.app.youtube.YtVideo.Kind.Channel
    val all = remember(page) { page?.let { com.lumera.app.youtube.YtRow(it.title, it.songs, null, com.lumera.app.youtube.YtRow.WHOLE, page = it.id) } }
    Row(Modifier.fillMaxWidth().padding(top = 10.dp).height(TOP_SONG * rows), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        for (side in 0..1) Column(Modifier.weight(1f)) {
            for (i in side * rows until minOf((side + 1) * rows, songs.size)) TopSong(songs[i], if (artist) 0 else i + 1, onFocused) { all?.let { onOpen(songs[i], it) } }
        }
    }
}

@Composable
private fun TopSong(v: com.lumera.app.youtube.YtVideo, nr: Int, onFocused: (com.lumera.app.youtube.YtVideo) -> Unit, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val f by animateFloatAsState(if (focused) 1f else 0f, Yt.focusSpring, label = "topSong")
    // (its menu opens beside it, and closed gives the focus back here)
    val sink = LocalFocusSink.current
    val self = remember { FocusRequester() }
    Row(
        Modifier.fillMaxWidth().height(TOP_SONG)
            .drawBehind { if (f > 0.01f) drawRoundRect(Color(0xFFF5F5F7), cornerRadius = androidx.compose.ui.geometry.CornerRadius(10.dp.toPx()), alpha = f) }
            .focusRequester(self)
            .onFocusChanged { focused = it.isFocused; if (it.isFocused) { sink(self); onFocused(v) } }
            .ytFocusSpot(focused)
            .holdForMenu { YtCardMenu.ask(v) }
            .clickable(remember { MutableInteractionSource() }, indication = null, onClick = onClick)
            .padding(start = if (nr > 0) 12.dp else 6.dp, end = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // (a record's songs by their number, its sleeve is the answer over them; an artist's each by its own)
        if (nr == 0) { SongSquare(v, 36.dp); Spacer(Modifier.width(12.dp)) }
        if (nr > 0) Text("$nr", style = Yt.body(13.sp, plateInk(Yt.Muted, f)).copy(fontFeatureSettings = "tnum"), textAlign = androidx.compose.ui.text.style.TextAlign.End, maxLines = 1, modifier = Modifier.padding(end = 12.dp).width(20.dp))
        // (how often an artist's is played under its name: beside it the name was cut after a word, run 853)
        val plays = remember(v.subtitle) { PLAYS.find(v.subtitle)?.value }
        Column(Modifier.weight(1f)) {
            CutText(playerTitle(v.title), style = Yt.body(15.sp, plateInk(Yt.Text, f), FontWeight.Medium), maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (plays != null) Text(plays, style = Yt.body(12.sp, plateInk(Yt.Muted, f)), maxLines = 1)
        }
        if (plays == null && v.durationMs > 0) Text(formatDuration(v.durationMs), style = Yt.body(12.sp, plateInk(Yt.Muted, f)).copy(fontFeatureSettings = "tnum"), maxLines = 1, modifier = Modifier.padding(start = 12.dp))
    }
}
