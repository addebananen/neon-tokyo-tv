package com.lumera.app.livetv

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
    onClose: () -> Unit
) {
    var framed by remember { mutableIntStateOf(0) }
    val focus = remember { FocusRequester() }
    val sound = rememberLiveSound()
    LiveOnScreen.Counted()
    LaunchedEffect(Unit) {
        delay(60)
        runCatching { focus.requestFocus() }
        android.util.Log.i("NeonLive", "multiview: ${channels.joinToString { it.name }}")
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
                    // (something else took the sound: moving the frame takes it back)
                    if (!sound.ours) sound.take()
                    android.util.Log.i("NeonLive", "multiview: sound from ${channels.getOrNull(next)?.name}")
                }
                true
            }
            .focusable()
            .padding(horizontal = 40.dp, vertical = 28.dp)
    ) {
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
                        MultiviewTile(
                            channel = channel,
                            onNow = guide[channel.epgId]?.firstOrNull { it.isOn(t) }?.title,
                            framed = i == framed,
                            sound = i == framed && sound.ours,
                            modifier = Modifier.weight(1f, fill = false).then(
                                // (two side by side as wide as the screen allows; four in a square
                                // that leaves the keys' line its room at the foot)
                                if (rows == 1) Modifier.width(430.dp) else Modifier.height(212.dp)
                            )
                        )
                    }
                }
            }
        }
        // The keys, quiet, at the foot
        Row(Modifier.align(Alignment.BottomCenter), verticalAlignment = Alignment.CenterVertically) {
            Text(
                "\u25C0 \u25B6 \u25B2 \u25BC  Move the sound   \u00B7   OK  Watch it alone   \u00B7   Back  Leave",
                color = Color.White.copy(alpha = 0.55f),
                fontSize = 12.sp,
                letterSpacing = 0.3.sp
            )
        }
    }
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun MultiviewTile(channel: IptvChannel, onNow: String?, framed: Boolean, sound: Boolean, modifier: Modifier) {
    val context = LocalContext.current
    var shown by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val cut = remember { com.lumera.app.ui.player.base.NetworkCut(context, scope) }
    // A channel that stopped for another reason (the provider's own error, or its stream ended) is
    // asked for again too, after a wait that grows: it stood dead until the multiview was left
    val again = remember { LiveAgain(firstMs = 4_000L) }
    var stopped by remember { mutableIntStateOf(0) }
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
                failed = false
                cut.back()
                again.plays()
                android.util.Log.i("NeonLive", "multiview: playing ${channel.name}")
            }

            override fun onPlayerError(error: PlaybackException) {
                failed = true
                shown = false
                android.util.Log.i("NeonLive", "multiview: no picture on ${channel.name} (${error.errorCodeName})")
                // (the network was gone for a moment: on again, live)
                val waits = cut.lost(error) {
                    player.seekToDefaultPosition()
                    player.prepare()
                }
                if (!waits) stopped++
            }

            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_ENDED) stopped++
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
    PlayerRests(player, live = true, onRest = cut::back)
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(stopped) {
        if (stopped == 0) return@LaunchedEffect
        delay(again.waitMs())
        // (never behind Home, where the pictures rest; back in front they start anew by themselves)
        if (!lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)) return@LaunchedEffect
        if (player.playbackState != Player.STATE_IDLE && player.playbackState != Player.STATE_ENDED) return@LaunchedEffect
        // (an ended stream has to be stopped first: prepare does nothing to it)
        player.stop()
        player.seekToDefaultPosition()
        player.prepare()
    }
    // The sound follows the frame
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
            Text(
                if (failed) "${channel.name}  \u00B7  No picture" else channel.name,
                color = Color.White.copy(alpha = 0.88f),
                fontFamily = com.lumera.app.ui.theme.GlassFamily,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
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
            if (shown) {
                Box(Modifier.size(6.dp).clip(CircleShape).background(Color(0xFFFF3B5C)))
                Spacer(Modifier.width(7.dp))
            }
            Text(
                listOfNotNull(channel.name, onNow).joinToString("  \u00B7  "),
                color = Color.White.copy(alpha = 0.9f),
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (framed) Icon(
                Icons.AutoMirrored.Rounded.VolumeUp,
                contentDescription = "Sound",
                tint = com.lumera.app.ui.components.NeonPalette.Cyan,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}
