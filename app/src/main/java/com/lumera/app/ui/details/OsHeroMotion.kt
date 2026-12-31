package com.lumera.app.ui.details

import com.lumera.app.ui.player.base.letGo
import android.view.TextureView
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive

/** Whether a player is on the screen (a film or a trailer): then no title page plays its trailer behind it. */
object OsPlayerOnScreen {
    // (counted: the next player is up before the one it follows has gone)
    private var players by androidx.compose.runtime.mutableIntStateOf(0)
    val up: Boolean get() = players > 0
    fun came() { players++ }
    fun went() { players = (players - 1).coerceAtLeast(0) }
}

/**
 * Neon Tokyo OS on the box: a title page's trailer, silent, where its backdrop is, once the focus
 * has rested on the buttons for a few seconds (the Apple TV app's pages, Netflix's). Any key, the
 * focus leaving the buttons, a player coming up or the app going behind another takes it away;
 * after the next rest it goes on from where it was. It lets go of its decoder a little after it
 * stops, so a film started from the page never has a second picture decoding behind it.
 */
@OptIn(UnstableApi::class)
@Composable
internal fun OsHeroMotion(youtubeKey: String?, active: Boolean, keys: androidx.compose.runtime.IntState, modifier: Modifier = Modifier) {
    if (youtubeKey.isNullOrBlank()) return
    // (the box alone: on the TV a second picture under the whole interface costs the TV's GPU a full
    // redraw every frame, and its app is the light edition; the backdrop stays as it was)
    if (!com.lumera.app.os.NeonOs.box) return
    val pressed = keys.intValue
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var resumed by remember { mutableStateOf(lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) }
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, _ -> resumed = lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    var shown by remember { mutableStateOf(false) }
    var url by remember(youtubeKey) { mutableStateOf<String?>(null) }
    var unplayable by remember(youtubeKey) { mutableStateOf(false) }
    val player = remember {
        val load = DefaultLoadControl.Builder()
            .setBufferDurationsMs(3_000, 12_000, 1_000, 2_000)
            .setTargetBufferBytes(12 * 1024 * 1024)
            .setPrioritizeTimeOverSizeThresholds(false)
            .build()
        ExoPlayer.Builder(context)
            .setLoadControl(load)
            // silent, and it never takes the sound from anything else
            .setAudioAttributes(androidx.media3.common.AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), false)
            .build()
            .apply {
                volume = 0f
                trackSelectionParameters = trackSelectionParameters.buildUpon()
                    .setMaxVideoSize(1920, 1080)
                    .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true)
                    .build()
            }
    }
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onRenderedFirstFrame() {
                shown = true
                android.util.Log.i("NeonFilm", "hero trailer playing")
            }

            override fun onPlaybackStateChanged(state: Int) {
                // at its end the backdrop comes back, and stays
                if (state == Player.STATE_ENDED) { shown = false; unplayable = true }
            }

            override fun onPlayerError(error: PlaybackException) {
                shown = false
                unplayable = true
                android.util.Log.i("NeonFilm", "hero trailer: no picture (${error.errorCodeName})")
            }
        }
        player.addListener(listener)
        // (Home pressed: a stopped screen draws no more, so [playing] below may never turn false)
        val stops = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_STOP) player.stop() }
        lifecycle.addObserver(stops)
        onDispose {
            lifecycle.removeObserver(stops)
            player.removeListener(listener)
            player.letGo()
        }
    }
    val playing = active && resumed && !OsPlayerOnScreen.up && !unplayable
    LaunchedEffect(youtubeKey, playing, pressed) {
        shown = false
        player.playWhenReady = false
        if (!playing) {
            // let go of the decoder a little after it stops (a film from the page needs it)
            delay(if (OsPlayerOnScreen.up) 0L else 8_000L)
            player.stop()
            return@LaunchedEffect
        }
        delay(REST_MS)
        val u = url ?: runCatching { com.lumera.app.data.trailer.YouTubeExtractor().extractPlaybackSource(youtubeKey)?.videoUrl }.getOrNull()
        // (a key pressed meanwhile starts this over: a cancelled look-up isn't "no trailer")
        ensureActive()
        if (u.isNullOrBlank()) {
            unplayable = true
            android.util.Log.i("NeonFilm", "hero trailer: none found")
            return@LaunchedEffect
        }
        url = u
        if (player.currentMediaItem?.localConfiguration?.uri?.toString() != u) player.setMediaItem(MediaItem.fromUri(u))
        if (player.playbackState == Player.STATE_IDLE) player.prepare()
        player.playWhenReady = true
        // (the picture comes back in once it has a frame again after a pause)
        if (player.playbackState == Player.STATE_READY) shown = true
    }
    val picture by animateFloatAsState(if (shown && playing) 1f else 0f, tween(if (shown && playing) 1_200 else 320), label = "heroMotion")
    if (playing || picture > 0.001f) AndroidView(
        factory = { ctx -> TextureView(ctx).also { player.setVideoTextureView(it) } },
        onRelease = { player.clearVideoTextureView(it) },
        modifier = modifier.graphicsLayer { alpha = picture }
    )
}

private const val REST_MS = 4_500L
