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
        val surface = findSurface(root.rootView) ?: return@LaunchedEffect
        val bitmap = Bitmap.createBitmap(32, 18, Bitmap.Config.ARGB_8888)
        val handler = Handler(Looper.getMainLooper())
        while (true) {
            val ok = runCatching {
                suspendCancellableCoroutine { cont ->
                    PixelCopy.request(surface, bitmap, { result -> if (cont.isActive) cont.resume(result == PixelCopy.SUCCESS) }, handler)
                }
            }.getOrDefault(false)
            if (ok) state.value = FilmSample(
                bitmap.copy(Bitmap.Config.ARGB_8888, false).asImageBitmap(),
                strongest(bitmap)
            )
            delay(500)
        }
    }
    return state
}

internal fun findSurface(view: View): SurfaceView? {
    if (view is SurfaceView && view.isShown && view.holder.surface?.isValid == true) return view
    if (view is ViewGroup) for (i in 0 until view.childCount) findSurface(view.getChildAt(i))?.let { return it }
    return null
}

/** The colour that carries the picture: saturated, bright pixels weigh most; lifted to glow. */
internal fun strongest(bitmap: Bitmap): Color? {
    val hsv = FloatArray(3)
    var x = 0f; var y = 0f; var weight = 0f; var value = 0f
    for (py in 0 until bitmap.height) for (px in 0 until bitmap.width) {
        android.graphics.Color.colorToHSV(bitmap.getPixel(px, py), hsv)
        // Vivid and bright weigh most: a magenta sky wins over a larger navy one
        val w = hsv[1] * hsv[1] * hsv[2] * hsv[2]
        if (w <= 0.01f) continue
        val a = Math.toRadians(hsv[0].toDouble())
        x += (kotlin.math.cos(a) * w).toFloat()
        y += (kotlin.math.sin(a) * w).toFloat()
        weight += w
        value += hsv[2] * w
    }
    if (weight < 0.25f) return null // a grey or black picture: no colour to take
    val hue = ((Math.toDegrees(kotlin.math.atan2(y, x).toDouble()) + 360.0) % 360.0).toFloat()
    val v = (value / weight).coerceIn(0.75f, 1f)
    return Color(android.graphics.Color.HSVToColor(floatArrayOf(hue, 0.72f, v.coerceAtMost(0.92f))))
}
