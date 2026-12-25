package com.lumera.app.youtube.ui

import android.util.Log
import android.view.LayoutInflater
import android.view.SurfaceView
import android.view.View
import android.view.ViewGroup
import androidx.annotation.OptIn
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.PlayerView
import com.lumera.app.youtube.YtPlayback
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest

/**
 * Neon Tokyo OS: a video has one picture in the whole of YouTube. Its surface lies at the very back
 * of the window and stays there while the video goes from the whole screen to the corner and back:
 * the decoder is never handed another surface on the way, so the picture never goes black, never
 * stands still and never starts over (gap critic 2's eighth move, 25 Dec; each of the two had a
 * surface of its own before, with the video's still over the change).
 *
 * The screens that show it say where it is ([ShowsPicture]) and open a window in themselves to it
 * ([pictureWindow]); what they draw after the window stands over the video.
 */
internal object YtPicture {
    /** Where a screen wants the picture, read on every frame that moves it. */
    class Place(val at: GraphicsLayerScope.() -> Unit)

    // (the last one come has it: the corner's is there before the whole player's has faded out)
    private val places = mutableStateListOf<Place>()
    val place: Place? get() = places.lastOrNull()
    fun show(p: Place) { places.add(p) }
    fun leave(p: Place) { places.remove(p) }

    /** CI hook: the video stops this far on its way to the corner (1: all the way), so it can be pictured. */
    @Volatile var holdAt = 1f

    var surface: SurfaceView? = null
    /** A frame of what plays stands on it: until then the window is black, never the last video's picture. */
    var drawn by mutableStateOf(false)
    /** The video's own shape, its width over its height (0: not known yet). */
    var shape by mutableFloatStateOf(0f)

    fun sized(size: VideoSize) {
        shape = if (size.width <= 0 || size.height <= 0) 0f else size.width * size.pixelWidthHeightRatio / size.height
    }
}

/** The video is shown on this screen for as long as this is there, placed in the whole window by [at]. */
@Composable
internal fun ShowsPicture(at: GraphicsLayerScope.() -> Unit) {
    val wanted by rememberUpdatedState(at)
    DisposableEffect(Unit) {
        val place = YtPicture.Place { wanted(this) }
        YtPicture.show(place)
        onDispose { YtPicture.leave(place) }
    }
}

/**
 * The window to the video: black in the bars beside its shape, and clear through everything drawn
 * under it where the picture is. Bars and shape as the player's own frame has them (a video within
 * a hundredth of the frame's shape fills it).
 */
internal fun Modifier.pictureWindow(): Modifier = drawBehind {
    drawRect(Color.Black)
    if (!YtPicture.drawn || size.height <= 0f) return@drawBehind
    val video = YtPicture.shape
    val frame = size.width / size.height
    val seen = when {
        video <= 0f || kotlin.math.abs(video / frame - 1f) <= 0.01f -> size
        video > frame -> Size(size.width, size.width / video)
        else -> Size(size.height * video, size.height)
    }
    drawRect(Color.Black, Offset((size.width - seen.width) / 2f, (size.height - seen.height) / 2f), seen, blendMode = BlendMode.Clear)
}

/** The picture itself, first in the window, under every page; there only while a screen shows it. */
@OptIn(UnstableApi::class)
@Composable
internal fun YtPictureLayer() {
    val place = YtPicture.place ?: return
    val context = LocalContext.current
    val player = remember(place) { YtPlayback.player(context) }
    DisposableEffect(player) {
        val l = object : Player.Listener {
            override fun onRenderedFirstFrame() { YtPicture.drawn = true }
            override fun onVideoSizeChanged(videoSize: VideoSize) { YtPicture.sized(videoSize) }
            // (another video, or none: what stands on the surface is the last one's)
            override fun onTracksChanged(tracks: Tracks) { if (tracks.isEmpty) YtPicture.drawn = false }
        }
        YtPicture.sized(player.videoSize)
        player.addListener(l)
        onDispose { player.removeListener(l) }
    }
    // (another video asked for: black until its own first frame, the last one's picture stood on while
    // its streams were fetched. And a decoder that never says its first frame is on: the player takes
    // it as shown once it plays, not for sound alone)
    LaunchedEffect(player) {
        YtPlayback.firstFrame.collectLatest {
            if (it == null) YtPicture.drawn = false
            else { delay(400); if (player.currentTracks.isTypeSelected(C.TRACK_TYPE_VIDEO)) YtPicture.drawn = true }
        }
    }
    AndroidView(
        factory = { ctx ->
            (LayoutInflater.from(ctx).inflate(com.lumera.app.R.layout.yt_player_view, null) as PlayerView).apply {
                layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                // (the words are the player's own, over its window)
                subtitleView?.visibility = View.GONE
                YtPicture.drawn = false
                YtPicture.surface = videoSurfaceView as? SurfaceView
                this.player = player
                screenOnWhilePlaying(player)
                Log.i("NeonYouTube", "picture: a surface of its own, at the back of the window")
            }
        },
        update = { v ->
            if (v.player !== player) { screenOnReleased(v); v.player = player; v.screenOnWhilePlaying(player) }
        },
        onRelease = { v ->
            screenOnReleased(v)
            v.player = null
            YtPicture.surface = null
            YtPicture.drawn = false
        },
        modifier = Modifier.fillMaxSize().graphicsLayer { place.at(this) }
    )
}
