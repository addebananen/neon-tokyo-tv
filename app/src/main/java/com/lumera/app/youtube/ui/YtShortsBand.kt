package com.lumera.app.youtube.ui

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.PixelCopy
import android.view.SurfaceView
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import com.lumera.app.youtube.YtVideo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * Neon Tokyo OS: Shorts as one long band. Down draws it up by a screen: the Short that played leaves
 * at the top with the very picture it had, the next one comes in from below as its own still, and
 * plays where it lands. Pressed again on the way, the band simply goes on to the one after that
 * (gap critic 2's seventh move, 25 Dec).
 */
internal class ShortsBand(private val scope: CoroutineScope, /** Sideways, for videos as wide as the screen: Next and Previous ([com.lumera.app.youtube.YtPlayback.reelTurn]). */ val wide: Boolean = false) {
    /** A still's shape on this band. */
    private val still = if (wide) 16f / 9f else UPRIGHT

    /** One Short on the band: the last picture it showed ([frame], [shape] wide for its height), else its still. */
    class Picture(val video: YtVideo?, val frame: ImageBitmap?, val shape: Float)

    /** The pictures by their places on the band, [at] the place in the middle of the screen. */
    val pictures = mutableStateMapOf<Int, Picture>()
    val at = Animatable(0f)
    /** The band itself, over the player; it melts away once the Short under it stands in its place. */
    var cover by mutableFloatStateOf(0f)
        private set
    /** The way of the last turn: 1 down, -1 up, 0 before the first. */
    var way by mutableStateOf(0)
        private set
    private var goal = 0
    /** How far the one coming in has come, 1: it stands. */
    val come: Float get() = (1f - abs(at.value - goal)).coerceIn(0f, 1f)
    private var job: Job? = null
    /** The leaving picture is being taken: called, it is done without. */
    private var taking: (() -> Unit)? = null

    /** From the Short playing in [surface] to [to]; [go] starts it, once the leaving picture is taken. */
    fun turn(dir: Int, from: YtVideo?, to: YtVideo, surface: SurfaceView?, go: () -> Unit) {
        way = dir
        // (with Reduce motion one takes the other's place)
        if (com.lumera.app.os.OsAccess.still) { go(); return }
        // (a press on the heels of another doesn't wait for the other's picture)
        taking?.invoke()
        if (job?.isActive == true && abs(at.value - goal) > 0.02f) {
            // on its way already: what comes in now is a still, so there is nothing to take
            goal += dir
            // (turned back on the way, the one that was leaving comes back as it left)
            if (pictures[goal]?.video?.id != to.id) pictures[goal] = Picture(to, null, still)
            pictures.keys.filter { abs(it - goal) > 2 }.forEach { pictures.remove(it) }
            cover = 1f
            go()
            run(to.id)
            return
        }
        take(surface) { frame, shape ->
            pictures.clear()
            pictures[goal] = Picture(from, frame, shape)
            goal += dir
            pictures[goal] = Picture(to, null, still)
            // (over the player before it lets go of its picture, so no dark frame shows between)
            cover = 1f
            go()
            run(to.id)
        }
    }

    private fun run(id: String) {
        job?.cancel()
        job = scope.launch {
            val stop = holdAt
            if (stop < 1f) {
                val from = at.value
                at.animateTo(from + (goal - from) * stop, tween(200, easing = LinearEasing))
                Log.i("NeonYouTube", "${if (wide) "reel" else "shorts: band"} held at $stop")
                repeat(600) { if (holdAt < 1f) delay(50) }
            }
            // (a spring with no bounce: it keeps its speed when a second press sends it further)
            at.animateTo(goal.toFloat(), spring(dampingRatio = 1f, stiffness = 420f, visibilityThreshold = 0.001f))
            animate(1f, 0f, animationSpec = tween(140)) { v, _ -> cover = v }
            pictures.clear()
        }
        Log.i("NeonYouTube", if (wide) "reel: turns to $id" else "shorts: the band turns to $id")
    }

    /** The picture in [surface] now, half its size, taken by the GPU; none if it takes longer than a few frames. */
    private fun take(surface: SurfaceView?, then: (ImageBitmap?, Float) -> Unit) {
        val w = surface?.width ?: 0
        val h = surface?.height ?: 0
        if (surface == null || w < 2 || h < 2 || !surface.holder.surface.isValid) { then(null, still); return }
        val shape = w.toFloat() / h
        val handler = Handler(Looper.getMainLooper())
        var done = false
        fun once(frame: ImageBitmap?) {
            if (done) return
            done = true
            taking = null
            then(frame, if (frame == null) still else shape)
        }
        taking = { once(null) }
        handler.postDelayed({ once(null) }, 70)
        runCatching {
            val bitmap = Bitmap.createBitmap((w / 2).coerceAtLeast(1), (h / 2).coerceAtLeast(1), Bitmap.Config.ARGB_8888)
            PixelCopy.request(surface, bitmap, { result -> once(if (result == PixelCopy.SUCCESS) bitmap.asImageBitmap() else null) }, handler)
        }.onFailure { once(null) }
    }

    companion object {
        const val UPRIGHT = 9f / 16f
        /** CI hook: the band stops this far on its way (1: all the way), so it can be pictured. */
        @Volatile var holdAt = 1f
    }
}

/** The band, over the player's own frame while it moves; drawn from the layer only, nothing laid out again on its way. */
@Composable
internal fun ShortsBandLayer(band: ShortsBand) {
    if (band.pictures.isEmpty()) return
    Box(Modifier.fillMaxSize().clipToBounds().graphicsLayer { alpha = band.cover }, contentAlignment = Alignment.Center) {
        // (the dark between two of them; the video's own frame, never the light at its sides)
        Box((if (band.wide) Modifier.fillMaxSize() else Modifier.fillMaxHeight().aspectRatio(ShortsBand.UPRIGHT, matchHeightConstraintsFirst = true)).background(Yt.Night))
        for ((place, picture) in band.pictures.toList()) key(place) {
            Box(
                // (one wider than the screen's own shape fills it from side to side)
                (if (picture.shape > 16f / 9f) Modifier.fillMaxWidth().aspectRatio(picture.shape) else Modifier.fillMaxHeight().aspectRatio(picture.shape, matchHeightConstraintsFirst = true)).graphicsLayer {
                    val away = place - band.at.value
                    // (sideways by the whole screen, however wide each picture is: two of them never meet)
                    if (band.wide) translationX = away * (size.height * 16f / 9f + 20.dp.toPx()) else translationY = away * (size.height + 20.dp.toPx())
                    // (rounded on its way, the frame's own square corners where it stands)
                    val round = (abs(away) * 8f).coerceIn(0f, 1f)
                    shape = RoundedCornerShape(16.dp * round)
                    clip = round > 0f
                    alpha = if (abs(away) < 1.2f) 1f else 0f
                }
            ) {
                val frame = picture.frame
                val v = picture.video
                if (frame != null) Image(frame, null, contentScale = ContentScale.FillBounds, modifier = Modifier.fillMaxSize())
                else if (v != null) OpeningStill(v.id, upright = !band.wide, thumb = v.thumb, who = v.channel)
            }
        }
    }
}
