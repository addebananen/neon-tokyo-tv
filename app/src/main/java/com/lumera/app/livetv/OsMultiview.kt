package com.lumera.app.livetv

import com.lumera.app.ui.motion.osTrailingFade
import android.view.TextureView
import androidx.annotation.OptIn
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import kotlinx.coroutines.delay

/** At most this many channels at once in a multiview (the box decodes four HD pictures). */
internal const val MULTIVIEW_MAX = 4

/**
 * Neon Tokyo OS (the box): two to four live channels at once, as sport is watched (critic film
 * round 21: YouTube TV's multiview). The arrows move the frame, and the sound with it; OK puts
 * the framed channel on the whole screen; Back leaves. Every picture is kept to 960 x 540 (four
 * of them still fit the box's decoder), and each lets go of its decoder when this closes.
 */
@Composable
internal fun OsMultiview(
    channels: List<IptvChannel>,
    guide: Map<String, List<Programme>>,
    onFull: (IptvChannel) -> Unit,
    onClose: () -> Unit,
    /** The household's channels, favourites first, to swap one in from. */
    others: List<IptvChannel> = emptyList(),
    /** The picture at an index changes channel. */
    onSwap: (Int, IptvChannel) -> Unit = { _, _ -> }
) {
    var framed by remember { mutableIntStateOf(0) }
    // (the sound stays on a channel that plays: framed on one with no picture, the sound followed
    // the frame there and nothing was heard, critic film round 29)
    var soundAt by remember { mutableIntStateOf(0) }
    val dead = remember { androidx.compose.runtime.mutableStateListOf<String>() }
    // Down from the lower pictures: a strip of the other channels, OK swaps the one picked in for
    // the framed picture, without leaving (critic film round 23: YouTube TV changes a picture in
    // place; here channels came only from the guide's menu)
    var picking by remember { mutableStateOf(false) }
    var pick by remember { mutableIntStateOf(0) }
    val choices = remember(others, channels) { others.filter { o -> channels.none { it.id == o.id } }.take(60) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        delay(60)
        runCatching { focus.requestFocus() }
        android.util.Log.i("NeonLive", "multiview: ${channels.joinToString { it.name }}")
    }
    // (a picture that fails while it has the sound hands it to the first that plays)
    val onDead: (Int) -> Unit = { i ->
        channels.getOrNull(i)?.let { c -> if (c.id !in dead) dead.add(c.id) }
        if (i == soundAt) channels.indices.firstOrNull { j -> channels[j].id !in dead }?.let { j ->
            soundAt = j
            android.util.Log.i("NeonLive", "multiview: sound to ${channels[j].name}, ${channels.getOrNull(i)?.name} has no picture")
        }
    }
    // Two side by side; three or four in a square of two by two
    val columns = 2
    val rows = (channels.size + columns - 1) / columns
    androidx.compose.ui.window.Dialog(
        onDismissRequest = onClose,
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
    Box(
        Modifier
            .fillMaxSize()
            .background(Color(0xFF02050D))
            .focusRequester(focus)
            .onPreviewKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent e.key == Key.Back
                val n = channels.size
                if (picking) {
                    when (e.key) {
                        Key.DirectionLeft -> pick = (pick - 1).coerceAtLeast(0)
                        Key.DirectionRight -> pick = (pick + 1).coerceAtMost(choices.lastIndex)
                        Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                            choices.getOrNull(pick)?.let { c ->
                                android.util.Log.i("NeonLive", "multiview: ${channels.getOrNull(framed)?.name} swapped for ${c.name}")
                                onSwap(framed, c)
                                // (the channel swapped in is heard, as the framed one is)
                                soundAt = framed
                            }
                            picking = false
                        }
                        Key.DirectionUp, Key.Back, Key.Escape -> picking = false
                        else -> return@onPreviewKeyEvent false
                    }
                    return@onPreviewKeyEvent true
                }
                if (e.key == Key.DirectionDown && framed + columns >= n && choices.isNotEmpty()) {
                    picking = true
                    pick = 0
                    android.util.Log.i("NeonLive", "multiview: channel strip for ${channels.getOrNull(framed)?.name}")
                    return@onPreviewKeyEvent true
                }
                val next = when (e.key) {
                    Key.DirectionLeft -> if (framed % columns > 0) framed - 1 else framed
                    Key.DirectionRight -> if (framed % columns < columns - 1 && framed + 1 < n) framed + 1 else framed
                    Key.DirectionUp -> if (framed - columns >= 0) framed - columns else framed
                    Key.DirectionDown -> if (framed + columns < n) framed + columns else framed
                    Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                        channels.getOrNull(framed)?.let { c ->
                            android.util.Log.i("NeonLive", "multiview: ${c.name} on the whole screen")
                            onFull(c)
                        }
                        return@onPreviewKeyEvent true
                    }
                    Key.Back, Key.Escape -> { onClose(); return@onPreviewKeyEvent true }
                    else -> return@onPreviewKeyEvent false
                }
                if (next != framed) {
                    framed = next
                    val c = channels.getOrNull(next)
                    if (c != null && c.id !in dead) {
                        soundAt = next
                        android.util.Log.i("NeonLive", "multiview: sound from ${c.name}")
                    } else android.util.Log.i("NeonLive", "multiview: ${c?.name} has no picture, the sound stays on ${channels.getOrNull(soundAt)?.name}")
                }
                true
            }
            .focusable()
            // (on the player's 55 dp keyline, as the channel banner and the player stand: the
            // pictures began at 58 px against their 74, critic film round 23)
            .padding(horizontal = 55.dp, vertical = 28.dp)
    ) {
        // (a head over the pictures, what this is and where the sound comes from, the clock on
        // its right as the channel banner has it: the pictures floated under an empty black band,
        // critic film round 34)
        val clock by androidx.compose.runtime.produceState(System.currentTimeMillis()) {
            while (true) { kotlinx.coroutines.delay(15_000L); value = System.currentTimeMillis() }
        }
        Row(Modifier.align(Alignment.TopStart).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                listOfNotNull("MULTIVIEW", channels.getOrNull(soundAt)?.name?.let { "SOUND FROM ${it.uppercase()}" }).joinToString("  \u00B7  "),
                color = Color.White.copy(alpha = 0.55f),
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 1.2.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Text(hhmm(clock), color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
        }
        Column(
            Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically)
        ) {
            for (r in 0 until rows) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterHorizontally)) {
                    for (c in 0 until columns) {
                        val i = r * columns + c
                        val channel = channels.getOrNull(i) ?: continue
                        val t = System.currentTimeMillis()
                        // (a picture swapped for another channel starts afresh: its own player,
                        // the old one let go)
                        androidx.compose.runtime.key(channel.id) {
                        if (rows == 1) {
                            // (two side by side: under each, how far it has got and what comes
                            // next, where the screen stood empty, critic film round 23)
                            Column(Modifier.weight(1f, fill = false).width(418.dp)) {
                                MultiviewTile(
                                    channel = channel,
                                    onNow = guide[channel.epgId]?.firstOrNull { it.isOn(t) }?.title,
                                    framed = i == framed,
                                    sound = i == soundAt,
                                    onDead = { onDead(i) },
                                    modifier = Modifier.fillMaxWidth()
                                )
                                MultiviewInfo(guide[channel.epgId], i == framed, hidden = picking)
                            }
                        } else MultiviewTile(
                            channel = channel,
                            onNow = guide[channel.epgId]?.firstOrNull { it.isOn(t) }?.title,
                            framed = i == framed,
                            sound = i == soundAt,
                            onDead = { onDead(i) },
                            // (four in a square that leaves the keys' line its room at the foot)
                            // (200 dp, so the head over them keeps its room)
                            modifier = Modifier.weight(1f, fill = false).height(200.dp)
                        )
                        }
                    }
                }
            }
        }
        // The keys, quiet, at the foot, as keycaps as everywhere else (critic film round 23: bare
        // glyphs in running text here only)
        if (!picking) Row(
            Modifier.align(Alignment.BottomCenter),
            horizontalArrangement = Arrangement.spacedBy(22.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            com.lumera.app.os.OsKeyHint("\u25C0 \u25B6", "Move the sound")
            com.lumera.app.os.OsKeyHint("OK", "Watch it alone")
            if (choices.isNotEmpty() && framed + columns >= channels.size) com.lumera.app.os.OsKeyHint("\u25BC", "Change this channel")
            // (the words Back has everywhere else, critic film round 26: "Leave" only here)
            com.lumera.app.os.OsKeyHint("Back", "Close")
        }
        if (picking) MultiviewStrip(
            choices = choices,
            pick = pick,
            replacing = channels.getOrNull(framed)?.name.orEmpty(),
            guide = guide,
            modifier = Modifier.align(Alignment.BottomCenter)
        )
    }
    }
}

/** The channels to swap in for the framed picture, on a night band over the pictures' foot. */
@Composable
private fun MultiviewStrip(
    choices: List<IptvChannel>,
    pick: Int,
    replacing: String,
    guide: Map<String, List<Programme>>,
    modifier: Modifier = Modifier
) {
    val row = androidx.compose.foundation.lazy.rememberLazyListState()
    LaunchedEffect(pick) { row.animateScrollToItem((pick - 1).coerceAtLeast(0)) }
    val now = remember { System.currentTimeMillis() }
    Column(
        modifier
            .fillMaxWidth()
            .background(androidx.compose.ui.graphics.Brush.verticalGradient(0f to Color.Transparent, 0.3f to Color(0xE602050D), 1f to Color(0xFA02050D)))
            .padding(top = 28.dp)
    ) {
        Text(
            "IN PLACE OF ${replacing.uppercase()}",
            // (grey, as every list's head: cyan names the one thing featured, critic film round 31)
            color = Color.White.copy(alpha = 0.55f),
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 1.4.sp,
            maxLines = 1
        )
        Spacer(Modifier.height(10.dp))
        androidx.compose.foundation.lazy.LazyRow(
            state = row,
            userScrollEnabled = false,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            // (the channels past the edge melt out there, as other rows' do: the last card was cut
            // hard at the picture's edge, critic film round 26)
            modifier = Modifier.osTrailingFade(48.dp) { row.canScrollForward }
        ) {
            items(choices.size) { i ->
                val c = choices[i]
                val on = i == pick
                val shape = RoundedCornerShape(12.dp)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .width(220.dp)
                        .height(56.dp)
                        .clip(shape)
                        .background(if (on) Color(0xFFF4FBFF) else Color.White.copy(alpha = 0.08f))
                        .border(1.dp, if (on) Color.Transparent else Color.White.copy(alpha = 0.12f), shape)
                        .padding(horizontal = 12.dp)
                ) {
                    Box(
                        Modifier.size(width = 40.dp, height = 28.dp).clip(RoundedCornerShape(6.dp)).background(Color(0xFF0B1426)),
                        contentAlignment = Alignment.Center
                    ) {
                        if (c.logo.isNotBlank()) coil.compose.AsyncImage(model = c.logo, contentDescription = null, contentScale = androidx.compose.ui.layout.ContentScale.Fit, modifier = Modifier.fillMaxSize().padding(3.dp))
                        else Text(osChannelLetters(c.name), color = Color.White.copy(alpha = 0.85f), fontSize = 10.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                    }
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(c.name, color = if (on) Color(0xFF0A1530) else Color.White.copy(alpha = 0.92f), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        val onNow = guide[c.epgId]?.firstOrNull { it.isOn(now) }?.title
                        if (onNow != null) Text(onNow, color = if (on) Color(0xFF55607A) else Color.White.copy(alpha = 0.55f), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        // (centred at the foot, where the multiview's own keys stand: at the strip's left edge the
        // keys moved sides as it opened, critic film round 28)
        Row(Modifier.align(Alignment.CenterHorizontally), horizontalArrangement = Arrangement.spacedBy(22.dp), verticalAlignment = Alignment.CenterVertically) {
            com.lumera.app.os.OsKeyHint("OK", "Swap it in")
            com.lumera.app.os.OsKeyHint("\u25B2", "Cancel")
        }
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun MultiviewTile(channel: IptvChannel, onNow: String?, framed: Boolean, sound: Boolean, onDead: () -> Unit, modifier: Modifier) {
    val context = LocalContext.current
    var shown by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val deadNow by androidx.compose.runtime.rememberUpdatedState(onDead)
    val player = remember {
        val renderers = DefaultRenderersFactory(context)
            .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON)
            .setEnableDecoderFallback(true)
        val load = DefaultLoadControl.Builder()
            .setBufferDurationsMs(3_000, 10_000, 800, 1_500)
            .setTargetBufferBytes(10 * 1024 * 1024)
            .setPrioritizeTimeOverSizeThresholds(false)
            .build()
        ExoPlayer.Builder(context, renderers)
            .setLoadControl(load)
            .setMediaSourceFactory(DefaultMediaSourceFactory(OkHttpDataSource.Factory(streamHttp).setUserAgent("NeonTokyoTV")))
            // (the four share the sound out: none takes the focus from another)
            .setAudioAttributes(androidx.media3.common.AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), false)
            .build()
            .apply {
                volume = 0f
                playWhenReady = true
                trackSelectionParameters = trackSelectionParameters.buildUpon().setMaxVideoSize(960, 540).build()
            }
    }
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onRenderedFirstFrame() {
                shown = true
                android.util.Log.i("NeonLive", "multiview: playing ${channel.name}")
            }

            override fun onPlayerError(error: PlaybackException) {
                failed = true
                shown = false
                deadNow()
                android.util.Log.i("NeonLive", "multiview: no picture on ${channel.name} (${error.errorCodeName})")
            }
        }
        player.addListener(listener)
        player.setMediaItem(MediaItem.Builder().setUri(channel.url).setMediaId(channel.name).build())
        player.prepare()
        onDispose {
            player.removeListener(listener)
            player.release()
        }
    }
    // The sound follows the frame, to a channel that plays
    LaunchedEffect(sound) { player.volume = if (sound) 1f else 0f }
    val lit by animateFloatAsState(if (framed) 1f else 0f, tween(180), label = "multiview")
    val picture by animateFloatAsState(if (shown) 1f else 0f, tween(380), label = "multiviewPicture")
    val shape = RoundedCornerShape(14.dp)
    Box(
        modifier
            .aspectRatio(16f / 9f)
            .graphicsLayer { alpha = 0.72f + 0.28f * lit }
            .clip(shape)
            .background(Color(0xFF050B1E))
            .border(if (framed) 3.dp else 1.dp, Color.White.copy(alpha = 0.14f + 0.8f * lit), shape)
    ) {
        // The channel's name while its picture comes (or when it has none)
        Column(Modifier.fillMaxSize().padding(24.dp).graphicsLayer { alpha = 1f - picture }, verticalArrangement = Arrangement.Center) {
            Box(Modifier.size(width = 22.dp, height = 2.dp).background(com.lumera.app.ui.components.NeonPalette.Cyan.copy(alpha = 0.9f), RoundedCornerShape(1.dp)))
            Spacer(Modifier.size(8.dp))
            // (what is on, when the guide knows: the foot names the channel already, and "Neon One"
            // stood twice in one tile, critic film round 28)
            Text(
                onNow ?: channel.name,
                color = Color.White.copy(alpha = 0.88f),
                fontFamily = com.lumera.app.ui.theme.GlassFamily,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        // (one way of saying a channel has no picture, the guide window's: its name as it waits,
        // and a small "No picture" chip in the corner, critic film round 26: here it was part of
        // the headline)
        if (failed) Text(
            "No picture",
            color = Color.White.copy(alpha = 0.92f),
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.8.sp,
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(8.dp)
                .background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(50))
                .padding(horizontal = 7.dp, vertical = 2.dp)
        )
        AndroidView(
            factory = { ctx -> TextureView(ctx).also { player.setVideoTextureView(it) } },
            onRelease = { player.clearVideoTextureView(it) },
            modifier = Modifier.fillMaxSize().graphicsLayer { alpha = picture }
        )
        // Its name and what is on, on a night foot; the framed one says the sound is its
        Row(
            Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.78f))))
                .padding(start = 14.dp, end = 14.dp, top = 22.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // (no red dot before the name: every tile is live, and the guide, its menus and
            // Recordings keep the bare red dot for "recording", critic film round 27)
            Text(
                // (with no picture the middle names the programme, so the foot the channel alone)
                (if (picture < 0.5f && onNow != null) listOf(channel.name) else listOfNotNull(channel.name, onNow)).joinToString("  \u00B7  "),
                color = Color.White.copy(alpha = 0.9f),
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (sound) Icon(
                Icons.AutoMirrored.Rounded.VolumeUp,
                contentDescription = "Sound",
                tint = com.lumera.app.ui.components.NeonPalette.Cyan,
                modifier = Modifier.size(16.dp)
            ) else if (framed && failed) Icon(
                // (framed with nothing to hear: the speaker struck through, the sound left where it plays)
                Icons.AutoMirrored.Rounded.VolumeOff,
                contentDescription = "No sound",
                tint = Color.White.copy(alpha = 0.55f),
                modifier = Modifier.size(16.dp)
            )
        }
    }
}


/** Under a tile of two: a thin bar of how far what is on has got, then "1 h 3 min left · Next 17:15 …". */
@Composable
private fun MultiviewInfo(programmes: List<Programme>?, framed: Boolean, hidden: Boolean = false) {
    val now by androidx.compose.runtime.produceState(System.currentTimeMillis()) {
        while (true) { kotlinx.coroutines.delay(30_000L); value = System.currentTimeMillis() }
    }
    val nn = remember(programmes, now / 60_000L) { programmes?.nowNext(now) }
    val on = nn?.now ?: return
    // (gone while the strip of channels is up: its head "IN PLACE OF …" printed over these lines,
    // critic film round 25)
    val shown by animateFloatAsState(if (hidden) 0f else 1f, tween(if (hidden) 160 else 320), label = "multiviewInfo")
    androidx.compose.foundation.layout.Column(Modifier.graphicsLayer { alpha = shown }) {
    Spacer(Modifier.size(12.dp))
    Box(
        Modifier
            .fillMaxWidth()
            .height(2.dp)
            .clip(RoundedCornerShape(1.dp))
            .background(Color.White.copy(alpha = 0.2f))
    ) {
        val share = if (on.stop > on.start) ((now - on.start).toFloat() / (on.stop - on.start)).coerceIn(0f, 1f) else 0f
        Box(Modifier.fillMaxWidth(share).height(2.dp).background(Color.White.copy(alpha = if (framed) 0.92f else 0.6f)))
    }
    Spacer(Modifier.size(8.dp))
    Text(
        listOfNotNull(leftOf(on.stop - now), nn.next?.let { "Next ${hhmm(it.start)}  \u00B7  ${it.title}" }).joinToString("  \u00B7  "),
        color = Color.White.copy(alpha = if (framed) 0.82f else 0.6f),
        fontSize = 15.sp,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis
    )
    }
}
