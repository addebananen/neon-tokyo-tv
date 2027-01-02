package com.lumera.app.launcher

import android.content.Context
import android.net.Uri
import android.view.Gravity
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.widget.FrameLayout
import androidx.annotation.OptIn
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import com.lumera.app.dream.BACKDROP_DETACH_MS
import com.lumera.app.dream.backdropLoadControl
import com.lumera.app.dream.videoFrame
import com.lumera.app.launcher.glass.DeepBlueTide
import com.lumera.app.launcher.glass.NeonGlass
import com.lumera.app.launcher.glass.NeonGlassRenderer
import com.lumera.app.os.NeonOs
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File

/*
 * The picture behind the home screen and a style's screensaver is shown by the TV's video chip
 * rather than drawn. A TV like the 75" TCL draws its menus at 1080p and scales them up to its 4K
 * panel coarsely, so a photo drawn there looks pixelated; video goes out at the panel's own
 * resolution through the TV's picture processing, and costs the graphics chip nothing. The film
 * or still sits on a SurfaceView under the window, and everything drawn shows on top of it.
 */

/** What the video chip shows: a film on a loop, or a still that plays once and stays. */
internal data class PlaneMedia(val uri: Uri, val loop: Boolean, val tide: Boolean = false, /** A picture painted straight onto the glass ([NeonGlassRenderer.paint]), no film of it made first. */ val painted: String? = null)

/** What the video chip shows for [style], or for a profile's own [picture]; null when it shows nothing. */
internal fun planeMedia(context: Context, style: HomeStyle, picture: String?, /** Home's real glass is under it: a picture goes on it as it is. */ glass: Boolean = false): PlaneMedia? = when {
    picture != null && isVideo(picture) -> PlaneMedia(Uri.fromFile(File(picture)), loop = true)
    // (Neon Tokyo OS: pixel for pixel, with no film made of it that loses its fine grain, and on a
    // box whose encoder can't make one too: there the photo was drawn over the glass, so nothing of
    // it bent in the panes and no weather came on them, run 1102)
    picture != null && glass && NeonOs.active -> PlaneMedia(Uri.fromFile(File(picture)), loop = false, painted = picture)
    picture != null -> PictureStill.of(picture)?.let { PlaneMedia(Uri.fromFile(it), loop = false) }
    // Deep Blue's own film follows the day and the year on the SK3 (DeepBlueTide relights it on
    // the GPU); on the TCL it plays as filmed, straight on the video chip
    style.video != null -> PlaneMedia(resource(context, style.video), loop = true, tide = NeonOs.box && style.key == "deepblue")
    else -> style.still?.let { PlaneMedia(resource(context, it), loop = false) }
}

private fun resource(context: Context, id: Int) = Uri.parse("android.resource://${context.packageName}/$id")

/** Which media the video chip has on screen, and those it could not play. */
@Stable
internal class Plane {
    var shown by mutableStateOf<Uri?>(null)
    var failed by mutableStateOf<Set<Uri>>(emptySet())

    /**
     * Neon Tokyo OS: films the decoder can't play whose painting stands on the glass in their
     * place, relit by the hour as the film would be, under real glass (not drawn over it).
     */
    var onGlass by mutableStateOf<Set<Uri>>(emptySet())

    /** Those of [failed] the TV's decoder can't do at all: never tried again. */
    var beyond: Set<Uri> = emptySet()

    /** How many times in a row a failed film has been tried again. */
    var again = 0

    /** Whether [media] has to be drawn instead: there is none, or the TV can't play it. */
    fun drawn(media: PlaneMedia?) = media == null || media.uri in failed
}

/**
 * The video chip's picture, under everything drawn after it. A new [media] waits until what is
 * drawn for it has faded in over the old one, so the change never shows as a cut.
 *
 * While an app is open in front the film lets go of the TV's video decoder at once, and coming
 * back it loads again from the frame it was on; until its first frame is on the screen the
 * painting stands in, so the screen is never black. It never keeps a decoder while its surface is
 * gone: on a TV like the TCL, moving a paused decoder off the screen and back again (to the
 * player's stand-in surface while away) could leave the picture black and the decoder stuck, and
 * every later surface change then held the whole app for seconds. A film that shows no frame, or
 * stops moving while it should play, is loaded again, then given a whole new player, and in the
 * end the painting stays.
 */
@Composable
internal fun PlaneSurface(plane: Plane, media: PlaneMedia?, glass: Boolean = false, poster: Int? = null) {
    val context = LocalContext.current
    val wantGlass = remember { glass && NeonGlass.wanted(context) }
    if (!wantGlass) {
        PlaneFilm(plane, media, remember { PlaneView(context, null) }, poster)
        return
    }
    // NeonGlass: its GL setup is waited for off the main thread, and the film comes on once it is
    // up. Home draws meanwhile with its painting standing in and the panes smoked, as it already
    // does until the film's first frame. (Home's composition waited for it, up to 3.5 s on the
    // CI's software chip, "Home waited 2929 ms" in run 507, and on the box at the first start
    // after an update, when the glass's shaders compile again: the speed critic, round 10.)
    val made = remember { GlassMade(plane) }
    DisposableEffect(made) {
        made.make()
        onDispose { made.gone = true }
    }
    if (!made.done) return
    val renderer = made.renderer
    key(renderer) { PlaneFilm(plane, media, remember { PlaneView(context, renderer) }, poster) }
}

/**
 * The glass being set up for one PlaneSurface: [done] once there is a surface to show the film on,
 * [renderer] the glass on it. A glass that is slow to come up (over 3.5 s: a loaded chip, its
 * shaders built again after an update) or that can't be made just then leaves the plain video
 * surface for now and takes over from it later: until run 764 one slow setup left Home without its
 * glass, its film neither relit nor under glass, for as long as Home lived, weeks on the box.
 */
private class GlassMade(private val plane: Plane) {
    var renderer by mutableStateOf<NeonGlassRenderer?>(null)
        private set
    var done by mutableStateOf(false)
        private set

    /** Set as the PlaneSurface leaves: a glass that comes up after that is let go at once. */
    @Volatile var gone = false

    fun make(tries: Int = 0) {
        NeonGlassRenderer.lane.execute {
            if (gone) return@execute
            val r = runCatching { NeonGlassRenderer.create(slow = { mainLooper.post { done = true } }) }
                .onFailure { android.util.Log.w("PlaneSurface", "no glass", it) }
                .getOrNull()
            mainLooper.post {
                if (gone) {
                    r?.release()
                    return@post
                }
                // (the plain surface goes: the painting stands in again until the glass has drawn,
                // and a film that surface couldn't show is tried once more, on the glass)
                if (done && r != null) {
                    plane.shown = null
                    plane.beyond = emptySet()
                    plane.failed = emptySet()
                    android.util.Log.i("PlaneSurface", "the glass came up late: it takes over from the plain surface")
                }
                renderer = r
                done = true
                if (r == null && tries < GLASS_AGAIN_MS.size) {
                    mainLooper.postDelayed({ if (!gone) make(tries + 1) }, GLASS_AGAIN_MS[tries])
                }
            }
        }
    }
}

/** How long after a glass that couldn't be made it is tried again, each time. */
private val GLASS_AGAIN_MS = longArrayOf(30_000L, 2 * 60_000L, 10 * 60_000L)

private val mainLooper by lazy { android.os.Handler(android.os.Looper.getMainLooper()) }

@OptIn(UnstableApi::class)
@Composable
private fun PlaneFilm(plane: Plane, media: PlaneMedia?, view: PlaneView, poster: Int?) {
    val context = LocalContext.current
    // Declared before the player's effect, so it lets go after the player has (effects end in reverse)
    DisposableEffect(view) { onDispose { view.release() } }
    // The relight only once the chip shows that film, so a style switching away never flashes;
    // but kept on while nothing is shown yet (the film loading again after an app, a wake, a
    // panel), so its first frames come back in the hour's light, never as filmed for a moment
    // (round 27: Home came back cyan after the profiles, a wake, the Home-once zoom)
    val tide = media?.tide == true && (plane.shown == null || plane.shown == media.uri)
    LaunchedEffect(view, tide) {
        if (tide) DeepBlueTide.load(context)
        view.renderer?.setTide(tide)
    }
    // Goes up for a whole new player, when the old one got stuck on the TV's decoder
    var generation by remember { mutableIntStateOf(0) }
    val player = remember(generation) { quietPlayer(context) }
    var started by remember { mutableStateOf(false) }
    // Deep Blue's depth follows the film: where it is, told to the relight twice a second (only
    // while Home is in front: behind an app the film has let go and there is nothing to follow)
    LaunchedEffect(player, tide, started) {
        if (!tide || !started) return@LaunchedEffect
        while (true) {
            DeepBlueTide.filmClock(player.currentPosition, player.duration, player.isPlaying)
            kotlinx.coroutines.delay(500)
        }
    }
    // Goes up to load the film again after an error or when it got stuck
    var reload by remember { mutableIntStateOf(0) }
    val errors = remember { intArrayOf(0) }
    // New players given in a row without a frame showing, and the claim on the chip made last
    val renewals = remember { intArrayOf(0) }
    val mine = remember { intArrayOf(-1) }
    val held = remember { Held() }
    val claims = PlaneClaim.claims
    val startedNow = remember { booleanArrayOf(false) }

    /** Lets go of the decoder, keeping the place in a film to carry on from. */
    fun letGo() {
        held.keep(player)
        android.util.Log.i("PlaneSurface", "let go")
        plane.shown = null
        player.stop()
    }

    val scope = androidx.compose.runtime.rememberCoroutineScope()

    /**
     * [uri] counts as shown, so what covers the plane may fade, only once the glass (when there is
     * one) has put a frame on the screen: a new glass takes seconds on a slow chip to draw its first,
     * and Home stood over a black sea meanwhile (round 29, m-zoom-once-b). [still] says whether it
     * is still wanted once that frame is there.
     */
    fun showOnceDrawn(uri: Uri?, said: String, still: () -> Boolean) {
        val r = view.renderer
        if (r == null || r.onScreen) {
            plane.shown = uri
            android.util.Log.i("PlaneSurface", said)
            return
        }
        scope.launch {
            var waited = 0L
            while (!r.onScreen && waited < GLASS_FIRST_DRAW_MS) {
                delay(50)
                waited += 50
            }
            if (!view.live || !still()) return@launch
            plane.shown = uri
            android.util.Log.i("PlaneSurface", "$said (the glass drew it after $waited ms)")
        }
    }

    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onRenderedFirstFrame() {
                // Only a frame on our own surface on the screen counts: the player also reports
                // one drawn to its stand-in surface while the window is gone
                if (!startedNow[0] || !view.live) return
                val uri = player.currentMediaItem?.localConfiguration?.uri
                renewals[0] = 0
                showOnceDrawn(uri, "showing ${uri?.lastPathSegment}") {
                    player.currentMediaItem?.localConfiguration?.uri == uri && player.playbackState != Player.STATE_IDLE
                }
            }

            override fun onVideoSizeChanged(videoSize: VideoSize) {
                if (videoSize.width > 0 && videoSize.height > 0) view.fit(videoSize.width * videoSize.pixelWidthHeightRatio / videoSize.height)
            }

            override fun onPlayerError(error: PlaybackException) {
                android.util.Log.w("PlaneSurface", "can't play the backdrop", error)
                plane.shown = null
                // A film beyond what the TV's decoder can do (its size or level) is drawn instead
                // at once, rather than tried again and again: each try showed a dark first frame
                // for a while before it failed (the 4K CI's emulator, round 28)
                val beyond = (error as? androidx.media3.exoplayer.ExoPlaybackException)?.let {
                    it.type == androidx.media3.exoplayer.ExoPlaybackException.TYPE_RENDERER &&
                        it.rendererFormatSupport == androidx.media3.common.C.FORMAT_EXCEEDS_CAPABILITIES
                } == true
                if (beyond) {
                    val uri = player.currentMediaItem?.localConfiguration?.uri
                    player.stop()
                    if (uri == null) return
                    // Neon Tokyo OS: on the glass, the film's painting takes its place there, relit
                    // as the film would be, so the glass stays real glass over it (round 29's run:
                    // drawn over the glass instead, every pane blurred Home again each frame and
                    // the 4K emulator stalled under the panels and sheets)
                    if (view.renderer != null && poster != null) {
                        android.util.Log.i("PlaneSurface", "beyond the decoder: its painting on the glass")
                        plane.onGlass = plane.onGlass + uri
                    } else {
                        android.util.Log.i("PlaneSurface", "beyond the decoder: drawn instead")
                        plane.beyond = plane.beyond + uri
                        plane.failed = plane.failed + uri
                    }
                    return
                }
                // Away, the TV may take the decoder back for the app in front: load again on return
                if (!startedNow[0]) {
                    player.stop()
                    return
                }
                // A film that has played before gets a few more tries; one that never plays is drawn instead
                errors[0]++
                if (errors[0] <= PLANE_TRIES) {
                    reload++
                } else {
                    player.currentMediaItem?.localConfiguration?.uri?.let { plane.failed = plane.failed + it }
                }
            }
        }
        player.addListener(listener)
        // NeonGlass takes the film onto the graphics chip, to draw real glass over it
        val glassInput = view.renderer?.input
        if (glassInput != null) player.setVideoSurface(glassInput) else player.setVideoSurfaceView(view.surface)
        // The surface goes just after the window hides: the decoder has let go of it by then
        view.onGone = { letGo() }
        onDispose {
            view.onGone = null
            player.removeListener(listener)
            player.release()
        }
    }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle, player) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> {
                    // This film takes the chip: another one of ours, paused under a screensaver,
                    // lets go of it
                    if (mine[0] != PlaneClaim.claims) {
                        PlaneClaim.claims++
                        mine[0] = PlaneClaim.claims
                    }
                    started = true
                    startedNow[0] = true
                }
                // An app is opening over the home screen: the film holds its frame until it is gone
                Lifecycle.Event.ON_PAUSE -> player.pause()
                Lifecycle.Event.ON_RESUME -> {
                    // Back in front without having stopped, as from under a screensaver
                    if (mine[0] != PlaneClaim.claims) {
                        PlaneClaim.claims++
                        mine[0] = PlaneClaim.claims
                    } else if (player.mediaItemCount > 0) {
                        player.play()
                    }
                }
                // Gone behind an app: the decoder goes back to it now, before the surface goes
                Lifecycle.Event.ON_STOP -> {
                    started = false
                    startedNow[0] = false
                    letGo()
                }
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    val surfaces = view.surfaces
    val onGlass = plane.onGlass
    LaunchedEffect(media, started, reload, claims, surfaces, player, onGlass) {
        if (media == null || media.uri in plane.failed) {
            player.stop()
            player.clearMediaItems()
            plane.shown = null
            return@LaunchedEffect
        }
        if (media.painted != null) {
            player.stop()
            player.clearMediaItems()
            if (!started || !view.live) {
                plane.shown = null
                return@LaunchedEffect
            }
            val renderer = view.renderer
            // What is drawn for it has faded in over the old one by then
            if (plane.shown != null && plane.shown != media.uri) delay(PLANE_SWITCH_MS)
            val file = File(media.painted)
            val key = "${media.painted}|${file.lastModified()}|${file.length()}"
            // (the glass keeps its last picture while Home is away: nothing is read again on a return)
            var painted = renderer != null && renderer.painting == key
            if (!painted && renderer != null) {
                val bitmap = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { decodeCover(file, PAINTED_LONG, PAINTED_SHORT, crop = true) }
                if (bitmap != null) {
                    val across = if (view.width > 0 && view.height > 0) view.width.toFloat() / view.height else 16f / 9f
                    for (i in 0 until 8) {
                        painted = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { renderer.paint(bitmap, across) }
                        if (painted) break
                        delay(200)
                    }
                    if (painted) {
                        view.fit(across)
                        renderer.painting = key
                    }
                    // (33 MB at 4K: what Home draws until the glass shows it is a smaller one of its own)
                    bitmap.recycle()
                }
            }
            if (painted) {
                showOnceDrawn(media.uri, "the photo is on the glass") { view.live && renderer?.painting == key }
            } else {
                // No glass (yet), or its surface can't be drawn on: the photo is drawn, and tried again later
                plane.shown = null
                plane.failed = plane.failed + media.uri
            }
            return@LaunchedEffect
        }
        view.renderer?.painting = null
        if (media.uri in onGlass) {
            player.stop()
            player.clearMediaItems()
            if (!started || !view.live) {
                plane.shown = null
                return@LaunchedEffect
            }
            // The painting put on the film's own surface, where the glass relights it; again on
            // each return, as the glass may be new (the player lets go of the surface a moment
            // after its stop, so a few tries)
            val renderer = view.renderer
            val picture = poster?.let { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { PaintingCache.load(context, it) } }
            var painted = false
            if (renderer != null && picture != null) {
                val bitmap = picture.asAndroidBitmap()
                view.fit(bitmap.width.toFloat() / bitmap.height)
                for (i in 0 until 8) {
                    painted = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { renderer.paint(bitmap) }
                    if (painted) break
                    delay(200)
                }
            }
            if (painted) {
                showOnceDrawn(media.uri, "showing its painting on the glass") { media.uri in plane.onGlass }
            } else {
                plane.shown = null
                plane.failed = plane.failed + media.uri
            }
            return@LaunchedEffect
        }
        if (!started || claims != mine[0] || !view.live) {
            // Not in front, another film of ours (the screensaver) has the chip, or there is no
            // surface yet: nothing may hold the decoder
            if (player.playbackState != Player.STATE_IDLE) letGo()
            plane.shown = null
            return@LaunchedEffect
        }
        // Plays only while in front; started but not yet resumed, it shows its frame and waits
        val front = lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
        val loaded = player.currentMediaItem?.localConfiguration?.uri == media.uri &&
            player.playbackState != Player.STATE_IDLE && view.loadedOn == surfaces && reload == held.reload
        if (loaded) {
            player.playWhenReady = front
        } else {
            if (plane.shown != null && plane.shown != media.uri) delay(PLANE_SWITCH_MS)
            held.reload = reload
            view.loadedOn = surfaces
            player.repeatMode = if (media.loop) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
            // A film carries on from where it was; a still is one frame
            player.setMediaItem(MediaItem.fromUri(media.uri), if (media.loop) held.at(media.uri) else 0L)
            player.prepare()
            player.playWhenReady = front
            // Its first frame has to reach the screen, or the painting would fade out over black
            var waited = 0L
            val allowed = PLANE_FIRST_FRAME_MS + if (view.renderer != null) GLASS_FIRST_DRAW_MS else 0L
            while (plane.shown != media.uri && waited < allowed) {
                delay(100)
                waited += 100
            }
            if (plane.shown != media.uri) {
                stuck(media, "no frame on the screen", plane, renewals, onReload = { reload++ }, onRenew = { generation++ })
                return@LaunchedEffect
            }
        }
        if (!media.loop) return@LaunchedEffect
        // A film must never freeze or go black: when neither its place nor the frames it puts on
        // the screen have moved while it should play, it is loaded again
        var last = -1L
        var lastFrames = -1
        var lastCounters: Any? = null
        var still = 0
        while (true) {
            delay(PLANE_CHECK_MS)
            if (!player.playWhenReady) {
                still = 0
                continue
            }
            val at = player.currentPosition
            val counters = player.videoDecoderCounters
            val frames = counters?.let { it.ensureUpdated(); it.renderedOutputBufferCount } ?: -1
            val moving = player.playbackState == Player.STATE_READY && at != last &&
                (counters == null || counters !== lastCounters || frames != lastFrames)
            still = if (moving) 0 else still + 1
            if (moving) {
                errors[0] = 0
                renewals[0] = 0
                plane.again = 0
            }
            last = at
            lastFrames = frames
            lastCounters = counters
            if (still >= PLANE_STUCK_CHECKS) {
                held.keep(player)
                stuck(media, "the film stood still", plane, renewals, onReload = { reload++ }, onRenew = { generation++ })
                return@LaunchedEffect
            }
        }
    }
    // A film that failed is tried again, with a new player, after 30 s, 2 and 10 min and then every
    // half hour in front: an app that kept the decoder as Home came back, or the media service
    // starting again, left the painting for as long as Home lived (the speed critic, round 15)
    val failed = plane.failed
    LaunchedEffect(media, failed, started) {
        val uri = media?.uri ?: return@LaunchedEffect
        if (!started || uri !in failed || uri in plane.beyond) return@LaunchedEffect
        delay(PLANE_AGAIN_MS[plane.again.coerceAtMost(PLANE_AGAIN_MS.lastIndex)])
        plane.again++
        errors[0] = 0
        renewals[0] = 0
        android.util.Log.i("PlaneSurface", "tried again after it failed (${plane.again})")
        plane.failed = plane.failed - uri
        generation++
    }
    if (view.renderer != null) {
        val showing = plane.shown != null
        LaunchedEffect(showing) { NeonGlass.showing = showing }
    }
    AndroidView(factory = { view }, modifier = Modifier.fillMaxSize())
}

/**
 * A film that shows nothing or stopped: first loaded again in the same player, then once more in
 * a new one, since a decoder stuck on the TV's side keeps its player stuck too; after that the
 * painting stays for good rather than a black screen.
 */
private fun stuck(media: PlaneMedia, why: String, plane: Plane, renewals: IntArray, onReload: () -> Unit, onRenew: () -> Unit) {
    plane.shown = null
    renewals[0]++
    when {
        renewals[0] == 1 -> {
            android.util.Log.w("PlaneSurface", "$why, loading it again")
            onReload()
        }
        renewals[0] <= 1 + PLANE_RENEWALS -> {
            android.util.Log.w("PlaneSurface", "$why, starting a new player")
            onRenew()
        }
        else -> {
            android.util.Log.w("PlaneSurface", "$why, the painting stays")
            plane.failed = plane.failed + media.uri
        }
    }
}

/** Where a film was when its decoder was let go, and the reload it was loaded for. */
private class Held {
    private var uri: Uri? = null
    private var position = 0L
    var reload = -1

    fun keep(player: Player) {
        val now = player.currentMediaItem?.localConfiguration?.uri ?: return
        if (player.playbackState == Player.STATE_IDLE) return
        uri = now
        position = player.currentPosition.coerceAtLeast(0L)
        val length = player.duration
        if (length != C.TIME_UNSET && length > 0) position %= length
    }

    fun at(media: Uri): Long = if (media == uri) position else 0L
}

/** Which film last took the video chip: one starting tells the others, paused under it, to let go. */
private object PlaneClaim {
    var claims by mutableStateOf(0)
}

// Long enough for the Crossfade between two styles to finish
private const val PLANE_SWITCH_MS = 700L

// A photo painted on the glass is read as large as the panel shows it
private const val PAINTED_LONG = 3_840
private const val PAINTED_SHORT = 2_160

// How long a film may take to put its first frame on the screen before it counts as stuck
private const val PLANE_FIRST_FRAME_MS = 6_000L

// How long a new glass may take to draw its first frame before what it shows counts as shown anyway
private const val GLASS_FIRST_DRAW_MS = 4_000L

// How often a playing film is checked, and how many checks in a row it may stand still
private const val PLANE_CHECK_MS = 2_000L
private const val PLANE_STUCK_CHECKS = 3

// Tries again after an error, before the painting stands in for good
private const val PLANE_TRIES = 3

// How long after a film failed it is tried again, the last one over and over
private val PLANE_AGAIN_MS = longArrayOf(30_000L, 2 * 60_000L, 10 * 60_000L, 30 * 60_000L)

// New players a stuck film gets, after loading it again in the same one did not help
private const val PLANE_RENEWALS = 1

/**
 * How much of what is drawn for [media] still shows over the video chip: all of it until the chip
 * shows [media], then it fades away; at once again whenever the chip lets go of it.
 */
@Composable
internal fun rememberCover(plane: Plane, media: PlaneMedia?): State<Float> {
    val cover = remember { Animatable(1f) }
    val onPlane = media != null && plane.shown == media.uri
    // A still is the same picture as its painting, so it can melt in slowly; a film has moved on
    // from the painting, so it takes over quickly
    val fade = if (media?.loop == true) 280 else 600
    LaunchedEffect(onPlane) { if (onPlane) cover.animateTo(0f, tween(fade)) else cover.snapTo(1f) }
    // Whole in the very frame the chip lets go, not a frame or more later once the effect above
    // has run: back from an app the first frames of Home are the slowest, and the zoom out of
    // the app showed Home over a black sea for them (round 28, m-zoom-once-b)
    return remember(onPlane) { androidx.compose.runtime.derivedStateOf { if (onPlane) cover.value else 1f } }
}

/**
 * The shade over a profile's own film, which has none of its own: the clock's corner and the band
 * the tiles sit in. A style's film and stills have it painted in.
 */
@Composable
internal fun VideoShade() {
    Spacer(
        Modifier.fillMaxSize().drawBehind {
            val w = size.width
            val h = size.height
            drawCircle(
                Brush.radialGradient(0f to Color.Black.copy(alpha = 0.42f), 1f to Color.Transparent, center = Offset(w * 0.14f, h * 0.12f), radius = w * 0.3f),
                radius = w * 0.3f,
                center = Offset(w * 0.14f, h * 0.12f)
            )
            drawRect(
                Brush.verticalGradient(
                    0.4f to Color.Transparent,
                    0.53f to Color.Black.copy(alpha = 0.3f),
                    0.69f to Color.Black.copy(alpha = 0.3f),
                    0.82f to Color.Transparent,
                    startY = 0f,
                    endY = h
                )
            )
        }
    )
}

/**
 * The SurfaceView, centred: it fills the screen when that only trims the edges a little, and
 * shows a phone's upright film whole rather than as a strip, as the video screensaver does.
 */
private class PlaneView(
    context: Context,
    /** NeonGlass, when asked for and the graphics chip can run it; it then fits the film itself. */
    val renderer: NeonGlassRenderer?,
) : FrameLayout(context), SurfaceHolder.Callback {
    val surface = SurfaceView(context)
    private var aspect = 0f

    /** Whether the surface is there to show a picture on, and how many it has had so far. */
    var live = false
        private set
    var surfaces by mutableIntStateOf(0)
        private set

    /** The surface a film was last loaded for. */
    var loadedOn = -1

    /** Called as the surface goes, before the player hears of it. */
    var onGone: (() -> Unit)? = null

    init {
        // Before the player's own callback, so the decoder is let go before the surface goes
        surface.holder.addCallback(this)
        addView(surface, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT, Gravity.CENTER))
    }

    override fun surfaceCreated(holder: SurfaceHolder) {
        live = true
        surfaces++
    }

    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
        renderer?.attach(holder.surface, width, height)
    }

    override fun surfaceDestroyed(holder: SurfaceHolder) {
        live = false
        onGone?.invoke()
        renderer?.attach(null, 0, 0)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        renderer?.let { NeonGlass.bind(it, surface) }
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        if (renderer != null) NeonGlass.unbind(renderer)
    }

    fun release() {
        if (renderer != null) NeonGlass.unbind(renderer)
        renderer?.release()
    }

    fun fit(videoAspect: Float) {
        aspect = videoAspect
        // NeonGlass places the film inside its full-screen surface
        if (renderer != null) renderer.setVideoAspect(videoAspect) else place(width, height)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        post { place(w, h) }
    }

    private fun place(w: Int, h: Int) {
        if (aspect <= 0f || w == 0 || h == 0) return
        val (sw, sh) = videoFrame(w, h, aspect)
        val params = surface.layoutParams as LayoutParams
        if (params.width == sw && params.height == sh) return
        surface.layoutParams = LayoutParams(sw, sh, Gravity.CENTER)
    }
}

@OptIn(UnstableApi::class)
private fun quietPlayer(context: Context): ExoPlayer =
    ExoPlayer.Builder(context)
        .setLoadControl(backdropLoadControl())
        .setDetachSurfaceTimeoutMs(BACKDROP_DETACH_MS)
        .build().apply {
        // Only the picture: no sound is decoded, and the TV's audio is left alone
        trackSelectionParameters = trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true)
            .build()
        volume = 0f
    }
