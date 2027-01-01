package com.lumera.app.livetv

import com.lumera.app.ui.player.base.letGo
import android.view.TextureView
import androidx.annotation.OptIn
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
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
/**
 * Neon Tokyo OS: the channel already playing in the guide's window, for the whole screen to take as
 * it is. OK on it threw the picture away and tuned in the same channel from nothing, a second or two
 * of night (speed critic, round 30).
 */
internal object LiveHandOver {
    private var url: String? = null
    private var player: ExoPlayer? = null
    private var given: (() -> Unit)? = null

    fun offer(url: String, player: ExoPlayer, given: () -> Unit) { this.url = url; this.player = player; this.given = given }

    fun withdraw(player: ExoPlayer) { if (this.player === player) { url = null; this.player = null; given = null } }

    /** The player of [url], live and with its picture up, now the caller's own; or null. */
    fun take(url: String): ExoPlayer? {
        val p = player?.takeIf { this.url == url && it.playbackState == Player.STATE_READY && it.playWhenReady } ?: return null
        given?.invoke()
        withdraw(p)
        android.util.Log.i("NeonLive", "preview: goes on over the whole screen")
        return p
    }

    // And the other way: the channel one was watching, on its way back down into the window
    private val main by lazy { android.os.Handler(android.os.Looper.getMainLooper()) }
    private var back: Pair<String, ExoPlayer>? = null
    private val nobodyCame = Runnable { back?.second?.letGo(); back = null }

    /** The whole screen is left with [player] live on [url]: the guide's window goes on with it (let go of if nobody asks). */
    fun giveBack(url: String, player: ExoPlayer) {
        main.removeCallbacks(nobodyCame)
        nobodyCame.run()
        back = url to player
        android.util.Log.i("NeonLive", "handed back to the guide")
        // (the focus finds its way to the channel's row first: on a slow start that took over a second)
        main.postDelayed(nobodyCame, 4_000)
    }

    /** The guide shows another channel, or is left: what was given back is let go of. */
    fun drop() {
        main.removeCallbacks(nobodyCame)
        nobodyCame.run()
    }

    fun waits(url: String?): Boolean = url != null && back?.first == url

    fun takeBack(url: String): ExoPlayer? {
        val p = back?.takeIf { it.first == url }?.second ?: return null
        main.removeCallbacks(nobodyCame)
        back = null
        if (p.playbackState == Player.STATE_IDLE || p.playbackState == Player.STATE_ENDED) { android.util.Log.i("NeonLive", "given back, but it no longer plays (${p.playbackState})"); p.letGo(); return null }
        android.util.Log.i("NeonLive", "preview: goes on in the guide's window")
        return p
    }
}

// (100 dp, as tall as the hero beside it: at 128 the guide's head took 44 % of the screen and
// left four rows, critic film round 17)
internal val GUIDE_PREVIEW_HEIGHT: Dp = 100.dp

/** How far the window stands up beside the group's name, above the guide's head. */
internal val GUIDE_PREVIEW_LIFT: Dp = 26.dp

/**
 * Neon Tokyo OS: the channel in focus, live and silent, in a small window at the right of the
 * guide's hero, the way a TV guide shows what is on before you tune in. It starts once the focus
 * has rested on a channel for a moment (zapping down the rows tunes nothing), and lets go of its
 * decoder whenever [active] goes false (the channel on the whole screen, the groups in focus,
 * the guide left), so there is never a second picture decoding behind the one you watch.
 * Until its first frame, and for a channel that doesn't play, the window shows the channel's logo.
 */
// [big]: a window larger than the guide's (the film home's On TV window), its no-picture card in
// larger type
// [warm]: the channel just watched on the whole screen, back in the guide: it plays on in the
// window at once and with its sound, as a small picture of what you were watching, until the
// focus moves to another channel (which plays silent, as ever) or the guide is left
@OptIn(UnstableApi::class)
@Composable
internal fun OsGuidePreview(
    channel: IptvChannel?,
    active: Boolean,
    modifier: Modifier = Modifier,
    warm: Boolean = false,
    big: Boolean = false,
    /** Edge to edge as a backdrop (the film home's On TV hero): no frame, no corners, no LIVE chip. */
    bleed: Boolean = false
) {
    val context = LocalContext.current
    var shown by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    // Away from the app (Home pressed), the window lets its stream and its decoder go, and never
    // plays its sound behind another app; back, it starts again
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    var inFront by remember { mutableStateOf(lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)) }
    DisposableEffect(lifecycle) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            when (event) {
                androidx.lifecycle.Lifecycle.Event.ON_STOP -> {
                    inFront = false
                    // (one just handed back to this window would sound on over Home for seconds: round 32)
                    LiveHandOver.drop()
                }
                androidx.lifecycle.Lifecycle.Event.ON_START -> inFront = true
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    // (the player given to the whole screen is not this window's any more: a new one once it plays here again)
    var round by remember { androidx.compose.runtime.mutableIntStateOf(0) }
    var givenAway by remember { mutableStateOf<ExoPlayer?>(null) }
    // (and the channel just left comes back into it as it plays: it was tuned in again from nothing, a
    // second or two of its logo while its sound was gone too; the speed critic's list, film round 71)
    val cameBack = remember { arrayOfNulls<ExoPlayer>(1) }
    LaunchedEffect(active, inFront, warm) { if (active && inFront && (givenAway != null || (warm && LiveHandOver.waits(channel?.url)))) round++ }
    val player = remember(round) {
        givenAway = null
        if (warm && com.lumera.app.os.NeonOs.box) channel?.let { LiveHandOver.takeBack(it.url) }?.let { p ->
            cameBack[0] = p
            return@remember p
        }
        val renderers = DefaultRenderersFactory(context)
            .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON)
            .setEnableDecoderFallback(true)
        // A preview only needs a moment in hand: it starts on half a second and keeps little
        // (on the box as much as the whole screen keeps, which may take it over as it plays)
        val load = DefaultLoadControl.Builder()
            .apply { if (com.lumera.app.os.NeonOs.box) setBufferDurationsMs(15_000, 30_000, 500, 2_500) else setBufferDurationsMs(2_000, 6_000, 500, 1_000) }
            .setTargetBufferBytes((if (com.lumera.app.os.NeonOs.box) 32 else 8) * 1024 * 1024)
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
    // (the whole screen keeps the player it was given through every channel, so the very same one comes back:
    // whose it is goes by the round, else this window put away the player it was just handed, run 1089)
    val mine = remember(player, round) { booleanArrayOf(true) }
    DisposableEffect(player, round) {
        val listener = object : Player.Listener {
            override fun onRenderedFirstFrame() {
                if (givenAway === player) return
                shown = true
                android.util.Log.i("NeonLive", "preview: playing ${player.currentMediaItem?.mediaId}")
                val url = player.currentMediaItem?.localConfiguration?.uri?.toString()
                if (com.lumera.app.os.NeonOs.box && url != null) LiveHandOver.offer(url, player) { givenAway = player; mine[0] = false }
            }

            override fun onPlayerError(error: PlaybackException) {
                if (givenAway === player) return
                LiveHandOver.withdraw(player)
                failed = true
                shown = false
                android.util.Log.i("NeonLive", "preview: no picture (${error.errorCodeName})")
            }
        }
        player.addListener(listener)
        onDispose {
            player.removeListener(listener)
            LiveHandOver.withdraw(player)
            if (mine[0]) player.letGo()
        }
    }
    if (givenAway !== player) PlayerRests(player, live = true)
    LaunchedEffect(channel?.id, active, inFront, player, round) {
        if (cameBack[0] === player) {
            cameBack[0] = null
            if (active && inFront && channel?.url == player.currentMediaItem?.localConfiguration?.uri?.toString()) return@LaunchedEffect
        }
        if (active && inFront && warm && LiveHandOver.waits(channel?.url)) return@LaunchedEffect
        shown = false
        failed = false
        LiveHandOver.withdraw(player)
        if (givenAway === player) return@LaunchedEffect
        player.stop()
        player.clearMediaItems()
        val target = channel ?: return@LaunchedEffect
        if (!active || !inFront || target.url.isBlank()) return@LaunchedEffect
        // (warm: no wait, the viewer has just been watching it)
        if (!warm) delay(PREVIEW_AFTER_MS)
        // (Home pressed within that moment: it starts once the guide is back on the screen)
        lifecycle.withStarted {
            player.trackSelectionParameters = player.trackSelectionParameters.buildUpon().setMaxVideoSize(1280, 720).build()
            player.volume = if (warm) 1f else 0f
            player.setMediaItem(MediaItem.Builder().setUri(target.url).setMediaId(if (warm) "${target.name} with sound" else target.name).build())
            player.prepare()
            player.play()
        }
    }
    // the focus moved on (or the warm channel's sound was let go): silent from here on
    LaunchedEffect(warm, player, round) {
        if (warm || givenAway === player) return@LaunchedEffect
        player.volume = 0f
        // (one that came back from the whole screen held the sound for itself there)
        if (com.lumera.app.os.NeonOs.box) player.setAudioAttributes(player.audioAttributes, false)
    }
    val picture by animateFloatAsState(if (shown && active) 1f else 0f, tween(if (shown) 420 else 160), label = "guidePreview")
    val shape = if (bleed) androidx.compose.ui.graphics.RectangleShape else RoundedCornerShape(12.dp)
    Box(
        modifier
            .size(width = GUIDE_PREVIEW_HEIGHT * 16f / 9f, height = GUIDE_PREVIEW_HEIGHT)
            .clip(shape)
            .then(if (bleed) Modifier else Modifier.background(Color(0xFF050B1E)).border(1.dp, Color.White.copy(alpha = 0.14f), shape))
    ) {
        // A channel that doesn't play: its letters over its name, said in words, centred (a dash
        // and the name in the top half over an empty foot read as a slab, critic film round 39)
        if (channel != null && failed) OsNoPicture(
            letters = osChannelLetters(channel.name),
            name = channel.name,
            big = big,
            modifier = Modifier.fillMaxSize()
        )
        // The channel's logo (or its name) while nothing plays
        else if (channel != null && channel.logo.isNotBlank()) Box(Modifier.fillMaxSize().padding(22.dp), contentAlignment = Alignment.Center) {
            AsyncImage(
                model = channel.logo,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize().graphicsLayer { alpha = 0.8f * (1f - picture) }
            )
        }
        // (no logo: the same card, its letters over its name, until the picture comes; a cyan
        // dash over a left-set name was a second card for one window, critic film round 40)
        else if (channel != null) OsNoPicture(
            letters = osChannelLetters(channel.name),
            name = channel.name,
            big = big,
            sub = null,
            modifier = Modifier.fillMaxSize().graphicsLayer { alpha = 1f - picture }
        )
        // a TextureView, so the window's rounded corners clip the picture
        androidx.compose.runtime.key(player, round) { AndroidView(
            factory = { ctx -> TextureView(ctx).also { player.setVideoTextureView(it) } },
            onRelease = { player.clearVideoTextureView(it) },
            modifier = Modifier.fillMaxSize().graphicsLayer { alpha = picture }
        ) }
        // LIVE, once the picture is in (a channel that doesn't play says so in its card)
        if (picture > 0.01f && !failed && !bleed) Row(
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
            // (playing on with its sound: a small speaker says so)
            if (!failed && warm) {
                Spacer(Modifier.width(5.dp))
                androidx.compose.material3.Icon(
                    Icons.AutoMirrored.Rounded.VolumeUp,
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.92f),
                    modifier = Modifier.size(11.dp)
                )
            }
        }
    }
}

/**
 * A live picture that doesn't come: the channel's letters in a small tile, as the guide's rows
 * wear them, over its [name] and "No picture right now", centred in the window or tile. The one
 * card for it, in the guide's window, the film home's On TV window and the multiview.
 */
@Composable
internal fun OsNoPicture(letters: String, name: String, modifier: Modifier = Modifier, big: Boolean = false, sub: String? = "No picture right now") {
    androidx.compose.foundation.layout.Column(
        modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center
    ) {
        val tile = RoundedCornerShape(8.dp)
        Box(
            Modifier
                .size(width = if (big) 60.dp else 46.dp, height = if (big) 36.dp else 28.dp)
                .background(Color.White.copy(alpha = 0.08f), tile)
                .border(1.dp, Color.White.copy(alpha = 0.16f), tile),
            contentAlignment = Alignment.Center
        ) {
            Text(letters, color = Color.White.copy(alpha = 0.86f), fontSize = if (big) 14.sp else 11.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        }
        Spacer(Modifier.size(if (big) 10.dp else 7.dp))
        Text(
            name,
            color = Color.White.copy(alpha = 0.9f),
            fontFamily = com.lumera.app.ui.theme.GlassFamily,
            fontSize = if (big) 18.sp else 14.sp,
            lineHeight = if (big) 22.sp else 17.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 12.dp)
        )
        if (sub != null) Text(
            sub,
            color = Color.White.copy(alpha = 0.55f),
            fontSize = if (big) 13.sp else 11.sp,
            lineHeight = if (big) 16.sp else 14.sp,
            maxLines = 1
        )
    }
}
