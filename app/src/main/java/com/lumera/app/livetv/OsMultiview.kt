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
                        if (rows == 1) {
                            // (two side by side: under each, how far it has got and what comes
                            // next, where the screen stood empty, critic film round 23)
                            Column(Modifier.weight(1f, fill = false).width(430.dp)) {
                                MultiviewTile(
                                    channel = channel,
                                    onNow = guide[channel.epgId]?.firstOrNull { it.isOn(t) }?.title,
                                    framed = i == framed,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                MultiviewInfo(guide[channel.epgId], i == framed)
                            }
                        } else MultiviewTile(
                            channel = channel,
                            onNow = guide[channel.epgId]?.firstOrNull { it.isOn(t) }?.title,
                            framed = i == framed,
                            // (four in a square that leaves the keys' line its room at the foot)
                            modifier = Modifier.weight(1f, fill = false).height(212.dp)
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
private fun MultiviewTile(channel: IptvChannel, onNow: String?, framed: Boolean, modifier: Modifier) {
    val context = LocalContext.current
    var shown by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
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
    // The sound follows the frame
    LaunchedEffect(framed) { player.volume = if (framed) 1f else 0f }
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


/** Under a tile of two: a thin bar of how far what is on has got, then "1 h 3 min left · Next 17:15 …". */
@Composable
private fun MultiviewInfo(programmes: List<Programme>?, framed: Boolean) {
    val now by androidx.compose.runtime.produceState(System.currentTimeMillis()) {
        while (true) { kotlinx.coroutines.delay(30_000L); value = System.currentTimeMillis() }
    }
    val nn = remember(programmes, now / 60_000L) { programmes?.nowNext(now) }
    val on = nn?.now ?: return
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
