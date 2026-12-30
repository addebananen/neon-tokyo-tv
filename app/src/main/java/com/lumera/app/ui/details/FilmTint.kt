package com.lumera.app.ui.details

import android.content.Context
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.util.LruCache
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import coil.size.Precision
import com.lumera.app.ui.player.base.NowPlayingMeta
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The film's own colour: read from its poster (a 40 px copy, so it costs nothing), made bright
 * enough to glow like the neon theme, and put in place of the theme colour on the details page,
 * the focus glow, the buttons and later the player. A grey or black-and-white poster keeps the
 * theme's colour.
 */
object PosterColor {
    private val cache = LruCache<String, Int>(120)
    private const val NONE = 0

    fun cached(url: String?): Int? = url?.let { cache.get(it) }?.takeIf { it != NONE }

    suspend fun of(context: Context, url: String?): Int? {
        if (url.isNullOrBlank()) return null
        cache.get(url)?.let { return it.takeIf { c -> c != NONE } }
        val request = ImageRequest.Builder(context)
            .data(url)
            .size(40, 60)
            .precision(Precision.INEXACT)
            .allowHardware(false)
            .memoryCacheKey("poster_color:$url")
            .build()
        val result = context.imageLoader.execute(request) as? SuccessResult ?: return null
        val bitmap = (result.drawable as? BitmapDrawable)?.bitmap ?: return null
        val color = withContext(Dispatchers.Default) { vivid(bitmap) }
        cache.put(url, color ?: NONE)
        return color
    }

    /**
     * The hue most of the colourful pixels share, weighted by how colourful and bright each one
     * is, then lifted to a glowing shade of it.
     */
    internal fun vivid(bitmap: Bitmap): Int? {
        val w = bitmap.width
        val h = bitmap.height
        if (w <= 0 || h <= 0) return null
        val pixels = IntArray(w * h)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
        return vividOf(pixels)
    }

    internal fun vividOf(pixels: IntArray): Int? {
        val bins = 24
        val weight = FloatArray(bins)
        val hsv = FloatArray(3)
        var colourful = 0
        for (p in pixels) {
            android.graphics.Color.colorToHSV(p, hsv)
            val s = hsv[1]
            val v = hsv[2]
            if (s < 0.28f || v < 0.22f) continue
            colourful++
            val bin = ((hsv[0] / 360f) * bins).toInt().coerceIn(0, bins - 1)
            weight[bin] += s * s * v
        }
        // Mostly grey, black or white: the theme's colour suits it better than a stray speck
        if (colourful < pixels.size / 12) return null
        var best = 0
        var bestScore = -1f
        for (i in 0 until bins) {
            // Neighbouring hues count a little, so a gradient beats a single loud spot
            val score = weight[i] + 0.5f * (weight[(i + 1) % bins] + weight[(i + bins - 1) % bins])
            if (score > bestScore) { bestScore = score; best = i }
        }
        val hue = (best + 0.5f) * 360f / bins
        return android.graphics.Color.HSVToColor(floatArrayOf(hue, 0.72f, 1f))
    }
}

/**
 * The details page in the film's colour. The colour fades in from the theme's as soon as the
 * poster is read, and is handed to the player for its seek bar, pause screen and next-up card.
 */
@Composable
fun FilmTint(posterUrl: String?, content: @Composable () -> Unit) {
    val context = LocalContext.current
    val theme = MaterialTheme.colorScheme
    val film by produceState<Int?>(PosterColor.cached(posterUrl), posterUrl) {
        value = runCatching { PosterColor.of(context.applicationContext, posterUrl) }.getOrNull()
    }
    val primary by animateColorAsState(
        targetValue = film?.let { Color(it) } ?: theme.primary,
        // (Neon Tokyo OS: at once. The whole page reads this colour, so fading it composed all of it
        // again on every frame of its own entrance; the speed critic, round 20)
        animationSpec = if (com.lumera.app.os.NeonOs.active) androidx.compose.animation.core.snap() else tween(700),
        label = "film_tint"
    )
    LaunchedEffect(film) { NowPlayingMeta.accent = film }
    MaterialTheme(
        colorScheme = theme.copy(primary = primary),
        shapes = MaterialTheme.shapes,
        typography = MaterialTheme.typography,
        content = content
    )
}

/**
 * One step of the details page's entrance: the title first, then the facts, then the story,
 * each rising a little and fading in just after the one before. Once [played], it stands still,
 * so scrolling back to the top doesn't replay it.
 */
fun androidx.compose.ui.Modifier.entranceStep(
    step: Int,
    played: androidx.compose.runtime.State<Boolean>
): androidx.compose.ui.Modifier = composed {
    val progress = androidx.compose.runtime.remember {
        // (the OS: the name is there from the page's first frame, and stays: it stood on the page's
        // way in already, went out and rose again; the speed critic, round 25)
        androidx.compose.animation.core.Animatable(if (played.value || (com.lumera.app.os.NeonOs.active && step == 0)) 1f else 0f)
    }
    LaunchedEffect(Unit) {
        if (progress.value < 1f) {
            kotlinx.coroutines.delay(step * (if (com.lumera.app.os.NeonOs.active) 30L else 90L))
            progress.animateTo(
                1f,
                androidx.compose.animation.core.spring(
                    dampingRatio = 0.86f,
                    stiffness = if (com.lumera.app.os.NeonOs.active) androidx.compose.animation.core.Spring.StiffnessMediumLow else androidx.compose.animation.core.Spring.StiffnessLow
                )
            )
        }
    }
    graphicsLayer {
        val p = progress.value
        alpha = p.coerceIn(0f, 1f)
        translationY = (1f - p) * (if (com.lumera.app.os.NeonOs.active) 14.dp else 26.dp).toPx()
    }
}
