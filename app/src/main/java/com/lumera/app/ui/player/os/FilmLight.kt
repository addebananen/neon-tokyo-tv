package com.lumera.app.ui.player.os

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.SurfaceView
import android.view.View
import android.view.ViewGroup
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalView
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/**
 * Neon Tokyo OS: the film's own light for the controls. While they are up, a 32x18 copy of the
 * picture is taken twice a second (PixelCopy, done by the GPU) and its strongest colour, lifted a
 * little, tints the shade and the line's glow, so the chrome takes its colour from the film as
 * Apple does. A protected (DRM) picture can't be copied: then it keeps [fallback].
 */
@Composable
fun rememberFilmLight(active: Boolean, fallback: Color): State<Color> {
    val sample by rememberFilmSample(active)
    return animateColorAsState(sample?.color ?: fallback, tween(600), label = "film_light")
}

/** A tiny copy of the picture and its colour, taken twice a second while [active]. */
class FilmSample(val image: androidx.compose.ui.graphics.ImageBitmap, val color: Color?)

@Composable
fun rememberFilmSample(active: Boolean): State<FilmSample?> {
    val root = LocalView.current
    val state = remember { mutableStateOf<FilmSample?>(null) }
    LaunchedEffect(active) {
        if (!active) return@LaunchedEffect
        // (back from Home the picture's surface is not there yet as the controls are: it was asked for
        // once, and the film stood in pure black with a blue knob till they went, critic film round 70)
        var surface = findSurface(root.rootView)
        var since = System.currentTimeMillis()
        val bitmap = Bitmap.createBitmap(32, 18, Bitmap.Config.ARGB_8888)
        val handler = Handler(Looper.getMainLooper())
        var none = 0
        while (true) {
            var on = surface
            if (on == null || !on.isShown || on.holder.surface?.isValid != true) {
                on = findSurface(root.rootView)
                surface = on
                since = System.currentTimeMillis()
            }
            // (none for long: the film is behind Home, and the tree was gone through sixteen times a second
            // on the main thread for as long as it stayed there; speed critic, round 33)
            if (on == null) { delay(if (++none < 34) 60 else 500); continue }
            none = 0
            val ok = runCatching {
                suspendCancellableCoroutine { cont ->
                    PixelCopy.request(on, bitmap, { result -> if (cont.isActive) cont.resume(result == PixelCopy.SUCCESS) }, handler)
                }
            }.getOrDefault(false)
            // (a new surface is black till its first picture: what was there stays till then)
            if (ok && System.currentTimeMillis() - since < 4_000L && allBlack(bitmap)) { delay(80); continue }
            if (ok) state.value = FilmSample(
                bitmap.copy(Bitmap.Config.ARGB_8888, false).asImageBitmap(),
                strongest(bitmap)
            )
            delay(500)
        }
    }
    return state
}

private fun allBlack(b: Bitmap): Boolean {
    val pixels = IntArray(b.width * b.height)
    b.getPixels(pixels, 0, b.width, 0, 0, b.width, b.height)
    return pixels.all { (it and 0xFFFFFF) == 0 }
}

internal fun findSurface(view: View): SurfaceView? {
    if (view is SurfaceView && view.isShown && view.holder.surface?.isValid == true) return view
    if (view is ViewGroup) for (i in 0 until view.childCount) findSurface(view.getChildAt(i))?.let { return it }
    return null
}

/** The colour that carries the picture: saturated, bright pixels weigh most; lifted to glow. */
internal fun strongest(bitmap: Bitmap): Color? {
    val pixels = IntArray(bitmap.width * bitmap.height)
    bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
    return osStrongestHue(pixels)?.let { Color(android.graphics.Color.HSVToColor(floatArrayOf(it[0], 0.72f, it[1]))) }
}

/**
 * The hue (and how bright) of the colour there is most of in [pixels], vivid and bright ones weighing
 * most: a magenta sky wins over a larger navy one; null for a grey or black picture. One that is
 * there: the mean of an orange and a blue was a magenta neither had (games' visual critic 15).
 */
internal fun osStrongestHue(pixels: IntArray): FloatArray? {
    val n = 24
    val weight = FloatArray(n); val x = FloatArray(n); val y = FloatArray(n); val bright = FloatArray(n)
    for (p in pixels) {
        val r = (p shr 16 and 255) / 255f; val g = (p shr 8 and 255) / 255f; val b = (p and 255) / 255f
        val v = maxOf(r, g, b); val d = v - minOf(r, g, b)
        val s = if (v > 0f) d / v else 0f
        val w = s * s * v * v
        if (w <= 0.01f) continue
        val h = (60f * (if (v == r) (g - b) / d else if (v == g) 2f + (b - r) / d else 4f + (r - g) / d) + 360f) % 360f
        val i = (h / (360f / n)).toInt().coerceIn(0, n - 1)
        val a = Math.toRadians(h.toDouble())
        weight[i] += w; x[i] += (kotlin.math.cos(a) * w).toFloat(); y[i] += (kotlin.math.sin(a) * w).toFloat(); bright[i] += v * w
    }
    if (weight.sum() < 0.25f) return null
    fun near(of: FloatArray, i: Int) = of[(i + n - 1) % n] + of[i] + of[(i + 1) % n]
    val i = (0 until n).maxByOrNull { near(weight, it) } ?: return null
    val h = ((Math.toDegrees(kotlin.math.atan2(near(y, i), near(x, i)).toDouble()) + 360.0) % 360.0).toFloat()
    return floatArrayOf(h, (near(bright, i) / near(weight, i)).coerceIn(0.75f, 0.92f))
}
