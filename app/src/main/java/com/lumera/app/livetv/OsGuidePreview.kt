package com.lumera.app.livetv

import android.view.TextureView
import androidx.annotation.OptIn
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.withStarted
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
import coil.compose.AsyncImage
import kotlinx.coroutines.delay

/** How long the focus rests on a channel before its picture starts in the guide's window. */
private const val PREVIEW_AFTER_MS = 1_200L

/** The guide's live window: 16:9 beside the hero, as tall as it. */
// (100 dp, as tall as the hero beside it: at 128 the guide's head took 44 % of the screen and
// left four rows, critic film round 17)
internal val GUIDE_PREVIEW_HEIGHT: Dp = 100.dp

/**
 * Neon Tokyo OS: the channel in focus, live and silent, in a small window at the right of the
 * guide's hero, the way a TV guide shows what is on before you tune in. It starts once the focus
 * has rested on a channel for a moment (zapping down the rows tunes nothing), and lets go of its
 * decoder whenever [active] goes false (the channel on the whole screen, the groups in focus,
 * the guide left), so there is never a second picture decoding behind the one you watch.
 * Until its first frame, and for a channel that doesn't play, the window shows the channel's logo.
 */
@OptIn(UnstableApi::class)
@Composable
internal fun OsGuidePreview(channel: IptvChannel?, active: Boolean, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var shown by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val player = remember {
        val renderers = DefaultRenderersFactory(context)
            .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON)
            .setEnableDecoderFallback(true)
        // A preview only needs a moment in hand: it starts on half a second and keeps little
        val load = DefaultLoadControl.Builder()
            .setBufferDurationsMs(2_000, 6_000, 500, 1_000)
            .setTargetBufferBytes(8 * 1024 * 1024)
            .setPrioritizeTimeOverSizeThresholds(false)
            .build()
        ExoPlayer.Builder(context, renderers)
            .setLoadControl(load)
            .setMediaSourceFactory(DefaultMediaSourceFactory(OkHttpDataSource.Factory(streamHttp).setUserAgent("NeonTokyoTV")))
            // silent, and it never takes the sound from anything else
            .setAudioAttributes(androidx.media3.common.AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), false)
            .build()
            .apply {
                volume = 0f
                playWhenReady = true
                // the window is small: never decode more than it can show
                trackSelectionParameters = trackSelectionParameters.buildUpon().setMaxVideoSize(1280, 720).build()
            }
    }
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onRenderedFirstFrame() {
                shown = true
                android.util.Log.i("NeonLive", "preview: playing ${player.currentMediaItem?.mediaId}")
            }

            override fun onPlayerError(error: PlaybackException) {
                failed = true
                shown = false
                android.util.Log.i("NeonLive", "preview: no picture (${error.errorCodeName})")
            }
        }
        player.addListener(listener)
        onDispose {
            player.removeListener(listener)
            player.release()
        }
    }
    PlayerRests(player, live = true)
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(channel?.id, active) {
        shown = false
        failed = false
        player.stop()
        player.clearMediaItems()
        val target = channel ?: return@LaunchedEffect
        if (!active || target.url.isBlank()) return@LaunchedEffect
        delay(PREVIEW_AFTER_MS)
        // (Home pressed within that moment: it starts once the guide is back on the screen)
        lifecycle.withStarted {
            player.setMediaItem(MediaItem.Builder().setUri(target.url).setMediaId(target.name).build())
            player.prepare()
            player.play()
        }
    }
    val picture by animateFloatAsState(if (shown && active) 1f else 0f, tween(if (shown) 420 else 160), label = "guidePreview")
    val shape = RoundedCornerShape(12.dp)
    Box(
        modifier
            .size(width = GUIDE_PREVIEW_HEIGHT * 16f / 9f, height = GUIDE_PREVIEW_HEIGHT)
            .clip(shape)
            .background(Color(0xFF050B1E))
            .border(1.dp, Color.White.copy(alpha = 0.14f), shape)
    ) {
        // The channel's logo (or its name) while nothing plays
        if (channel != null) Box(Modifier.fillMaxSize().padding(22.dp), contentAlignment = Alignment.Center) {
            if (channel.logo.isNotBlank()) AsyncImage(
                model = channel.logo,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize().graphicsLayer { alpha = 0.8f * (1f - picture) }
            ) else androidx.compose.foundation.layout.Column(
                // (set in type as an artless poster is, a short rule over the name in the display
                // face: a bare grey name in the window was a third kind of empty art, critic film
                // round 20)
                Modifier.fillMaxSize().graphicsLayer { alpha = 1f - picture },
                verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center
            ) {
                Box(Modifier.size(width = 22.dp, height = 2.dp).background(com.lumera.app.ui.components.NeonPalette.Cyan.copy(alpha = 0.9f), RoundedCornerShape(1.dp)))
                Spacer(Modifier.size(8.dp))
                Text(
                    channel.name,
                    color = Color.White.copy(alpha = 0.88f),
                    fontFamily = com.lumera.app.ui.theme.GlassFamily,
                    fontSize = 17.sp,
                    lineHeight = 20.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        // a TextureView, so the window's rounded corners clip the picture
        AndroidView(
            factory = { ctx -> TextureView(ctx).also { player.setVideoTextureView(it) } },
            onRelease = { player.clearVideoTextureView(it) },
            modifier = Modifier.fillMaxSize().graphicsLayer { alpha = picture }
        )
        // LIVE, once the picture is in (and "No picture" for a channel that doesn't play)
        if (picture > 0.01f || failed) Row(
            Modifier
                .align(Alignment.TopStart)
                .padding(8.dp)
                .graphicsLayer { alpha = if (failed) 1f else picture }
                .background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(50))
                .padding(horizontal = 7.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (!failed) {
                Box(Modifier.size(6.dp).clip(CircleShape).background(Color(0xFFFF3B5C)))
                Spacer(Modifier.width(5.dp))
            }
            Text(
                if (failed) "No picture" else "LIVE",
                color = Color.White.copy(alpha = 0.92f),
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.8.sp
            )
        }
    }
}
