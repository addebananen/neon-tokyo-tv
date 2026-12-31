package com.lumera.app.launcher

import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.lumera.app.os.OsAccess
import com.lumera.app.overlay.GameCapture
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** An arrow has rested this long on a picture before anything heavy is done for it. */
internal const val CAPTURE_REST_MS = 160L

/** Captures are read whole one at a time: a held arrow began a 4K picture at every step, none of which could be stopped. */
internal val CaptureLane: CoroutineDispatcher = Dispatchers.IO.limitedParallelism(1)

/**
 * The room behind [of], lit by its own colours: the picture read down to a hundred points across,
 * softened there once and drawn stretched. It was a whole screen's blur for each picture passed,
 * five to seven of them at once under a held arrow (speed critic, round 28). The light follows
 * where the arrow rests; [strength] is read as it is drawn.
 */
@Composable
internal fun CaptureLight(of: GameCapture.Capture?, strength: () -> Float) {
    val context = LocalContext.current
    var now by remember { mutableStateOf<Pair<Uri, ImageBitmap>?>(null) }
    var before by remember { mutableStateOf<ImageBitmap?>(null) }
    val come = remember { Animatable(1f) }
    LaunchedEffect(of?.uri) {
        if (of == null || now?.first == of.uri) return@LaunchedEffect
        if (now != null) delay(CAPTURE_REST_MS)
        val soft = withContext(Dispatchers.IO) { (CaptureThumbs.small[of.uri] ?: smallCopy(context, of))?.let { softLight(it.asAndroidBitmap()) } }
            ?: return@LaunchedEffect
        come.snapTo(0f)
        before = now?.second
        now = of.uri to soft
    }
    LaunchedEffect(now?.first) {
        if (now == null) return@LaunchedEffect
        if (OsAccess.still) come.snapTo(1f) else come.animateTo(1f, tween(420))
        before = null
    }
    Box(Modifier.fillMaxSize().drawBehind {
        val k = strength().coerceIn(0f, 1f)
        if (k <= 0f) return@drawBehind
        val p = come.value
        fun lay(pic: ImageBitmap, a: Float) {
            // (the middle of it over the whole screen, so its colours reach the edges)
            val w = (pic.width / 1.3f).toInt()
            val h = (pic.height / 1.3f).toInt()
            drawImage(
                pic, srcOffset = IntOffset((pic.width - w) / 2, (pic.height - h) / 2), srcSize = IntSize(w, h),
                dstSize = IntSize(size.width.toInt(), size.height.toInt()), alpha = a
            )
        }
        before?.let { if (p < 1f) lay(it, k * (1f - p)) }
        now?.let { lay(it.second, k * p) }
    })
}

/** [from] at 96 x 54, its middle, softened as an 80 dp blur over the whole screen is. */
internal fun softLight(from: Bitmap): ImageBitmap {
    val w = 96
    val h = 54
    val plain = if (from.config == Bitmap.Config.HARDWARE) from.copy(Bitmap.Config.ARGB_8888, false) else from
    val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val scale = maxOf(w / plain.width.toFloat(), h / plain.height.toFloat())
    val cw = (w / scale).toInt().coerceIn(1, plain.width)
    val ch = (h / scale).toInt().coerceIn(1, plain.height)
    // (halved step by step on the way down, so a bright speck doesn't flicker into one point)
    var step = Bitmap.createBitmap(plain, (plain.width - cw) / 2, (plain.height - ch) / 2, cw, ch)
    while (step.width > w * 2 && step.height > h * 2) step = Bitmap.createScaledBitmap(step, step.width / 2, step.height / 2, true)
    android.graphics.Canvas(out).drawBitmap(step, null, android.graphics.Rect(0, 0, w, h), android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG))
    val px = IntArray(w * h)
    out.getPixels(px, 0, w, 0, 0, w, h)
    softened(px, w, h, 3, 3)
    out.setPixels(px, 0, w, 0, 0, w, h)
    return out.asImageBitmap()
}

/** [px] ([w] x [h]) averaged over [r] points each way, [times] times over, its edges held. */
internal fun softened(px: IntArray, w: Int, h: Int, r: Int, times: Int) {
    val line = IntArray(maxOf(w, h))
    fun run(start: Int, step: Int, n: Int) {
        for (i in 0 until n) line[i] = px[start + i * step]
        for (i in 0 until n) {
            var red = 0
            var green = 0
            var blue = 0
            for (d in -r..r) {
                val c = line[(i + d).coerceIn(0, n - 1)]
                red += c shr 16 and 255
                green += c shr 8 and 255
                blue += c and 255
            }
            val m = 2 * r + 1
            px[start + i * step] = (255 shl 24) or ((red + r) / m shl 16) or ((green + r) / m shl 8) or ((blue + r) / m)
        }
    }
    repeat(times) {
        for (y in 0 until h) run(y * w, 1, w)
        for (x in 0 until w) run(x, w, h)
    }
}
