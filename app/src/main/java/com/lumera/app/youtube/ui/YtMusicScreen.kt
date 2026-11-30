package com.lumera.app.youtube.ui

import androidx.compose.foundation.border
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material.icons.rounded.Celebration
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.ThumbUp
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.ui.unit.IntOffset
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.lumera.app.ui.components.NeonType
import com.lumera.app.ui.components.glowLayer
import com.lumera.app.youtube.YtNowPlaying
import com.lumera.app.youtube.YtParty
import com.lumera.app.youtube.YtPlayback
import com.lumera.app.youtube.YtVideo
import kotlinx.coroutines.delay

/**
 * The music player. An 80s city-pop night: a striped neon sun sets behind the cover while a
 * synthwave floor rolls towards you, and the record slides out of its sleeve and spins while the
 * song plays. The queue sits on the right; party mode puts a code there for friends' phones.
 *
 * The moving parts (record, floor) only run while music plays and are drawn in their own layers,
 * so the rest of the screen is never redrawn by them.
 */
@Composable
fun YtMusicScreen(onBack: () -> Unit, onSearch: () -> Unit, onShowVideo: () -> Unit) {
    val context = LocalContext.current
    val player = remember { YtPlayback.player(context) }
    val now by YtPlayback.state.collectAsState()
    val party by YtParty.info.collectAsState()
    var playing by remember { mutableStateOf(player.isPlaying) }
    // Read only by the progress bar and its times, so the clock never recomposes the whole screen
    val pos = remember { mutableLongStateOf(0L) }
    val dur = remember { mutableLongStateOf(0L) }
    val playRequester = remember { FocusRequester() }

    DisposableEffect(player) {
        val l = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) { playing = isPlaying }
        }
        player.addListener(l)
        onDispose { player.removeListener(l) }
    }
    LaunchedEffect(Unit) {
        runCatching { delay(80); playRequester.requestFocus() }
        while (true) {
            pos.longValue = player.currentPosition.coerceAtLeast(0)
            dur.longValue = player.duration.takeIf { it > 0 } ?: YtPlayback.state.value.video?.durationMs ?: 0
            delay(500)
        }
    }

    val video = now.video
    // The album's own cover when it can be found; otherwise the middle of the video's picture
    val realCover by androidx.compose.runtime.produceState(video?.let { com.lumera.app.youtube.CoverArt.known(it) }, video?.id) {
        val v = video
        value = if (v == null) null else com.lumera.app.youtube.CoverArt.known(v) ?: com.lumera.app.youtube.CoverArt.find(v)
    }
    val cover = realCover ?: video?.let { "https://i.ytimg.com/vi/${it.id}/hqdefault.jpg" }

    Box(
        Modifier
            .fillMaxSize()
            .background(Yt.Deep)
            .onPreviewKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (e.key) {
                    Key.MediaPlayPause, Key.MediaPlay, Key.MediaPause -> { player.playWhenReady = !player.playWhenReady; true }
                    Key.MediaNext -> { YtPlayback.next(context); true }
                    Key.MediaPrevious -> { YtPlayback.previous(context); true }
                    Key.MediaFastForward -> { player.seekTo(player.currentPosition + 10_000); true }
                    Key.MediaRewind -> { player.seekTo((player.currentPosition - 10_000).coerceAtLeast(0)); true }
                    else -> false
                }
            }
    ) {
        CityPopSky(cover, playing)

        Row(Modifier.fillMaxSize().padding(start = 72.dp, end = 48.dp, top = 56.dp, bottom = 48.dp)) {
            // Left: the record and the song
            Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.Center) {
                Record(cover, playing, now.loading)
                Spacer(Modifier.height(30.dp))
                AnimatedContent(
                    video?.id,
                    transitionSpec = { (fadeIn(tween(300, 120)) + slideInHorizontally(tween(420)) { it / 8 }) togetherWith (fadeOut(tween(160)) + slideOutHorizontally(tween(240)) { -it / 10 }) },
                    label = "song"
                ) { _ ->
                    // Its glow drawn once into a layer, not again on each frame the record turns
                    Column(Modifier.glowLayer()) {
                        Text(now.title, style = NeonType.display(40.sp, Yt.Magenta), maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                            Text(now.channel, style = Yt.body(20.sp, Yt.Cyan, FontWeight.Medium), maxLines = 1)
                            now.video?.let { v -> now.addedBy[v.id] }?.let { by ->
                                Spacer(Modifier.width(12.dp))
                                Pill("♪ $by", Yt.Sun, dark = true)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(22.dp))
                MusicProgress({ pos.longValue }, { dur.longValue }, onSeekBy = { d ->
                    // From the player's own place (it already counts a seek just made), so held
                    // presses add up instead of all starting from the last clock read
                    val end = player.duration.takeIf { it > 0 } ?: Long.MAX_VALUE
                    val t = (player.currentPosition + d).coerceIn(0, end)
                    player.seekTo(t)
                    pos.longValue = t
                })
                Spacer(Modifier.height(18.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.Top) {
                    DeckButton(Icons.Rounded.Shuffle, "Blanda") { YtPlayback.shuffle() }
                    DeckButton(Icons.Rounded.SkipPrevious, "Föregående") { YtPlayback.previous(context) }
                    DeckButton(if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (playing) "Pausa" else "Spela", big = true, requester = playRequester) {
                        if (player.isPlaying) player.pause() else player.play()
                    }
                    DeckButton(Icons.Rounded.SkipNext, "Nästa") { YtPlayback.next(context) }
                    DeckButton(if (now.liked) Icons.Rounded.ThumbUp else Icons.Outlined.ThumbUp, if (now.liked) "Gillad" else "Gilla", lit = now.liked) { YtPlayback.toggleLike() }
                    DeckButton(Icons.Rounded.Search, "Sök & köa", onClick = onSearch)
                    DeckButton(Icons.Rounded.Tv, "Visa video") { YtPlayback.setVideoShown(true); onShowVideo() }
                    DeckButton(Icons.Rounded.Celebration, if (party != null) "Party på" else "Party", lit = party != null) {
                        if (party == null) YtParty.start(context) else YtParty.stop()
                    }
                }
            }
            Spacer(Modifier.width(36.dp))
            // Right: party code and queue
            // A dark glass pane, so the sun behind never runs through the song names
            Column(
                Modifier.width(400.dp).fillMaxHeight()
                    .clip(RoundedCornerShape(24.dp))
                    .background(Brush.verticalGradient(listOf(Yt.Deep.copy(alpha = 0.82f), Color(0xFF12052A).copy(alpha = 0.9f))))
                    .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(24.dp))
                    .padding(horizontal = 14.dp, vertical = 14.dp)
            ) {
                AnimatedVisibility(party != null, enter = fadeIn(tween(240)) + scaleIn(spring(dampingRatio = 0.7f), initialScale = 0.9f), exit = fadeOut(tween(200))) {
                    party?.let { PartyCard(it) }
                }
                QueueList(now) { v -> YtPlayback.play(context, v, now.upNext.drop(now.upNext.indexOf(v) + 1).take((now.queued - now.upNext.indexOf(v) - 1).coerceAtLeast(0)), true) }
            }
        }
        SkipToast(now, Modifier.align(Alignment.TopEnd).padding(28.dp))
    }
}

/**
 * Behind everything: the cover, huge and faint; a striped sun low on the horizon; a neon floor
 * whose lines roll towards the viewer while the music plays.
 */
@Composable
private fun CityPopSky(cover: String?, playing: Boolean) {
    val context = LocalContext.current
    Box(Modifier.fillMaxSize()) {
        // The next cover fades in over the last one, alpha per draw (no offscreen buffers)
        com.lumera.app.ui.motion.LayeredFade(cover, Modifier.fillMaxSize(), durationMs = 900) { c, alpha ->
            AsyncImage(
                model = remember(c) { ImageRequest.Builder(context).data(c).size(480, 360).build() },
                contentDescription = null, contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().graphicsLayer {
                    this.alpha = 0.22f * alpha(); scaleX = 1.3f; scaleY = 1.3f
                    compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.ModulateAlpha
                }
            )
        }
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Yt.Deep.copy(alpha = 0.55f), Color(0xFF1A0838).copy(alpha = 0.85f), Yt.Deep))))

        // The floor rolls only while playing; paused, it rests where it was
        val roll = remember { Animatable(0f) }
        LaunchedEffect(playing) {
            if (playing) while (true) {
                roll.animateTo(1f, tween(2400, easing = LinearEasing))
                roll.snapTo(0f)
            }
        }
        Canvas(Modifier.fillMaxSize().graphicsLayer()) {
            val horizon = size.height * 0.62f
            // Sun: a disc fading sun-yellow to magenta, cut by dark stripes that thicken towards the bottom
            val r = size.height * 0.26f
            val c = Offset(size.width * 0.70f, horizon)
            drawCircle(Brush.radialGradient(listOf(Yt.Magenta.copy(alpha = 0.35f), Color.Transparent), c, r * 1.9f), r * 1.9f, c)
            clipRect(top = 0f, bottom = horizon) {
                drawCircle(Brush.verticalGradient(listOf(Yt.Sun, Color(0xFFFF7A59), Yt.Magenta), c.y - r, c.y), r, c, alpha = 0.85f)
                var y = c.y - r * 0.45f
                var gap = 2f
                while (y < c.y) {
                    drawRect(Color(0xFF1A0838), Offset(c.x - r, y), Size(r * 2, gap))
                    y += gap * 3.2f; gap += 1.6f
                }
            }
            // Floor
            drawRect(Brush.verticalGradient(listOf(Color(0xFF240A45), Yt.Deep), horizon, size.height), Offset(0f, horizon), Size(size.width, size.height - horizon))
            val lineColor = Yt.Magenta
            val vanishing = Offset(size.width * 0.70f, horizon)
            for (i in -14..14) {
                val xBottom = vanishing.x + i * size.width * 0.09f
                drawLine(lineColor.copy(alpha = 0.32f), vanishing, Offset(xBottom, size.height), strokeWidth = 1.5f)
            }
            drawLine(Yt.Cyan.copy(alpha = 0.7f), Offset(0f, horizon), Offset(size.width, horizon), strokeWidth = 2f)
        }
        // Only the rolling lines redraw each frame, in a layer the size of the floor alone
        // (the sun, the gradients and the fan of lines above stay recorded as they are)
        Canvas(Modifier.fillMaxWidth().fillMaxHeight(0.38f).align(Alignment.BottomStart).graphicsLayer()) {
            val t = roll.value
            val lineColor = Yt.Magenta
            for (k in 0 until 9) {
                val p = ((k + t) / 9f)
                val y = size.height * p * p
                drawLine(lineColor.copy(alpha = 0.12f + 0.4f * p), Offset(0f, y), Offset(size.width, y), strokeWidth = 1f + 2f * p)
            }
        }
        // Night at the left keeps the song's name readable over the sun
        Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(0f to Yt.Deep.copy(alpha = 0.85f), 0.55f to Color.Transparent)))
    }
}

/** The sleeve and its record: the record slides out when the song starts and spins while it plays. */
@Composable
private fun Record(cover: String?, playing: Boolean, loading: Boolean) {
    val out by animateFloatAsState(if (playing) 1f else 0.25f, spring(dampingRatio = 0.75f, stiffness = 90f), label = "out")
    val spin = remember { Animatable(0f) }
    LaunchedEffect(playing) {
        if (playing) while (true) {
            spin.animateTo(spin.value + 360f, tween(1800, easing = LinearEasing))
            if (spin.value > 3600f) spin.snapTo(spin.value % 360f)
        }
    }
    val sleeve = 260.dp
    Box(Modifier.width(sleeve + 150.dp).height(sleeve)) {
        // Record
        Canvas(
            Modifier
                .size(sleeve - 12.dp)
                .align(Alignment.CenterStart)
                .offset(x = 6.dp)
                .graphicsLayer { translationX = 140.dp.toPx() * out; rotationZ = spin.value }
        ) {
            val r = size.minDimension / 2
            drawCircle(Color(0xFF0B0B10), r)
            for (i in 1..14) drawCircle(Color.White.copy(alpha = 0.035f), r * (0.42f + i * 0.04f), style = Stroke(1f))
            // A sheen that turns with the record
            drawArc(Brush.sweepGradient(listOf(Color.Transparent, Color.White.copy(alpha = 0.14f), Color.Transparent, Color.Transparent, Color.White.copy(alpha = 0.10f), Color.Transparent)), 0f, 360f, true)
            drawCircle(Brush.linearGradient(listOf(Yt.Magenta, Yt.Sun)), r * 0.34f)
            drawCircle(Color(0xFF0B0B10), r * 0.04f)
        }
        // Sleeve with the cover
        Box(
            Modifier
                .size(sleeve)
                .graphicsLayer { shadowElevation = 30.dp.toPx(); shape = RoundedCornerShape(10.dp); clip = true }
                .background(Color(0xFF1B0F38))
        ) {
            // A video's picture has black bars round the cover: zoom past them; a real cover fills as it is
            val zoom = if (cover?.contains("ytimg") == true) 1.34f else 1f
            AsyncImage(cover, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize().graphicsLayer { scaleX = zoom; scaleY = zoom })
            Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Color.White.copy(alpha = 0.12f), Color.Transparent, Color.Transparent))))
            if (loading) NeonSpinner(Modifier.align(Alignment.Center), color = Yt.Cyan)
        }
    }
}

@Composable
private fun MusicProgress(pos: () -> Long, dur: () -> Long, onSeekBy: (Long) -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val lit by animateFloatAsState(if (focused) 1f else 0f, Yt.focusSpring, label = "mp")
    Column(Modifier.width(560.dp)) {
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(18.dp)
                .onFocusChanged { focused = it.isFocused }
                .onPreviewKeyEvent { e ->
                    if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    val step = if (e.nativeKeyEvent.repeatCount > 6) 15_000L else 5_000L
                    when (e.key) {
                        Key.DirectionLeft -> { onSeekBy(-step); true }
                        Key.DirectionRight -> { onSeekBy(step); true }
                        else -> false
                    }
                }
                .clickable(remember { MutableInteractionSource() }, indication = null) {}
        ) {
            val h = (4 + 3 * lit).dp.toPx()
            val y = size.height / 2 - h / 2
            val d = dur()
            val p = if (d > 0) (pos().toFloat() / d).coerceIn(0f, 1f) else 0f
            drawRoundRect(Color.White.copy(alpha = 0.18f), Offset(0f, y), Size(size.width, h), CornerRadius(h))
            drawRoundRect(Brush.horizontalGradient(listOf(Yt.Cyan, Yt.Magenta)), Offset(0f, y), Size(size.width * p, h), CornerRadius(h))
            drawCircle(Color.White, (5 + 4 * lit).dp.toPx(), Offset(size.width * p, size.height / 2))
        }
        Row(Modifier.fillMaxWidth().padding(top = 6.dp)) {
            // Whole seconds only: the text changes once a second, not on every clock read
            val shownPos by remember { derivedStateOf { formatDuration(pos().coerceAtLeast(1)) } }
            val shownDur by remember { derivedStateOf { formatDuration(dur()) } }
            Text(shownPos, style = Yt.body(13.sp, Yt.Muted))
            Spacer(Modifier.weight(1f))
            Text(shownDur, style = Yt.body(13.sp, Yt.Muted))
        }
    }
}

@Composable
private fun PartyCard(info: YtParty.Info) {
    val qr = remember(info.url) { com.lumera.app.ui.profiles.qrCode(info.url, 300) }
    Column(
        Modifier
            .fillMaxWidth()
            .padding(bottom = 18.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(Brush.verticalGradient(listOf(Color(0xE61E0B3A), Color(0xE6120624))))
            .padding(18.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    // Green while the TV reaches the internet relay, amber while it reconnects
                    Box(Modifier.size(8.dp).clip(CircleShape).background(if (info.online) Color(0xFF3DFFA8) else Yt.Sun))
                    Spacer(Modifier.width(8.dp))
                    Text(if (info.online) "PARTY · ÖPPET" else "PARTY · ANSLUTER", style = NeonType.eyebrow(11.sp, Yt.Sun))
                }
                Spacer(Modifier.height(6.dp))
                Text(info.pretty, style = NeonType.display(44.sp, Yt.Text), maxLines = 1)
                Text(info.shortUrl, style = Yt.body(14.sp, Yt.Cyan, FontWeight.Medium), maxLines = 1)
            }
            if (qr != null) Image(qr.asImageBitmap(), null, Modifier.size(96.dp).clip(RoundedCornerShape(10.dp)))
        }
        Spacer(Modifier.height(10.dp))
        val g = info.guests
        Text(
            if (g.isEmpty()) "Öppna adressen i mobilen och skriv koden, eller skanna. Funkar på 4G också."
            else "${g.size} med: " + g.take(5).joinToString(", ") + if (g.size > 5) " +${g.size - 5}" else "",
            style = Yt.body(13.sp, Yt.Muted), maxLines = 2
        )
        AnimatedContent(info.lastEvent, transitionSpec = { (fadeIn(tween(200)) + slideInVertically { it / 2 }) togetherWith fadeOut(tween(150)) }, label = "partyEvent") { e ->
            if (e != null) Text("♪ $e", style = Yt.body(13.sp, Yt.Sun, FontWeight.Medium), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
        }
    }
}

@Composable
private fun QueueList(now: YtNowPlaying, onPick: (YtVideo) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 8.dp)) {
        Text(if (now.queued > 0) "Din kö" else "Härnäst", style = NeonType.rowTitle(18.sp).copy(color = Yt.Text))
        Spacer(Modifier.width(10.dp))
        QueueBadge(now.queued)
    }
    if (now.upNext.isEmpty()) {
        Text("YouTube väljer nästa låt åt dig", style = Yt.body(14.sp, Yt.Muted))
        return
    }
    if (now.queued == 0) {
        Text("Tryck på Sök & köa för att lägga till låtar medan musiken spelar", style = Yt.body(13.sp, Yt.Muted), modifier = Modifier.padding(bottom = 8.dp))
    }
    val list = rememberLazyListState()
    LazyColumn(state = list, verticalArrangement = Arrangement.spacedBy(4.dp), contentPadding = PaddingValues(bottom = 40.dp)) {
        // Keyed by song, so a new song slides the others down with a spring instead of redrawing all
        itemsIndexed(now.upNext.take(60).distinctBy { it.id }, key = { _, v -> v.id }) { i, v ->
            Column(Modifier.animateItem(fadeInSpec = null, fadeOutSpec = tween(160), placementSpec = spring(dampingRatio = 0.72f, stiffness = 420f, visibilityThreshold = IntOffset.VisibilityThreshold))) {
                if (i == now.queued && now.queued > 0) {
                    Text("Sen spelar YouTube", style = NeonType.eyebrow(10.sp, Yt.Muted), modifier = Modifier.padding(top = 12.dp, bottom = 4.dp))
                }
                QueueRow(v, now.addedBy[v.id], i, onPick)
            }
        }
    }
}

@Composable
private fun QueueRow(v: YtVideo, by: String?, index: Int, onPick: (YtVideo) -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val f by animateFloatAsState(if (focused) 1f else 0f, Yt.focusSpring, label = "q")
    val enter = rememberQueueEntrance(index)
    Row(
        Modifier
            .fillMaxWidth()
            .graphicsLayer { alpha = enter.value.coerceIn(0f, 1f); translationX = 28.dp.toPx() * (1 - enter.value); val s = 1f + 0.03f * f; scaleX = s; scaleY = s }
            .clip(RoundedCornerShape(12.dp))
            .background(Color.White.copy(alpha = 0.10f * f))
            .onFocusChanged { focused = it.isFocused }
            .clickable(remember { MutableInteractionSource() }, indication = null) { onPick(v) }
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AsyncImage(v.thumb ?: "https://i.ytimg.com/vi/${v.id}/mqdefault.jpg", null, contentScale = ContentScale.Crop,
            modifier = Modifier.size(52.dp).clip(RoundedCornerShape(8.dp)))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(v.title, style = Yt.body(14.sp, Yt.Text, FontWeight.Medium), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(listOfNotNull(v.channel.ifBlank { null }, by?.let { "♪ $it" }).joinToString("  ·  "), style = Yt.body(12.sp, if (by != null) Yt.Sun else Yt.Muted), maxLines = 1)
        }
        if (v.durationMs > 0) Text(formatDuration(v.durationMs), style = Yt.body(12.sp, Yt.Muted))
    }
}
