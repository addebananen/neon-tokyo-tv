package com.lumera.app.launcher

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.lumera.app.os.NeonOs
import com.lumera.app.os.wordPool
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Neon Tokyo OS: how much night Home's words need under them, from 0 (none, the picture is dark
 * there) to 1 (it is as good as white), where the [clock] stands, the names of the [rows] and the
 * top [buttons]. Read once from the picture itself, so it holds for the box's own films and for a
 * photo from a phone alike (the themes' shots 352 and 353: "Today" and "Watch & listen" on Sakura
 * Tree's white cloud at about 1.5:1).
 */
internal data class PictureLight(
    val clock: Float, val rows: Float, val buttons: Float,
    /** The colour of night a picture of one's own asks for, out of its own shadows; null: the sea's. */
    val night: androidx.compose.ui.graphics.Color? = null
) {
    companion object {
        val None = PictureLight(0f, 0f, 0f)
    }
}

/** The light of the picture Home stands on, for whatever writes straight on it. */
internal val LocalPictureLight = compositionLocalOf { PictureLight.None }

internal object PictureLightRules {
    /** The night a picture of this brightness (0 to 1, its brighter parts) asks for under white words. */
    fun depth(light: Float): Float = ((light - 0.34f) / 0.48f).coerceIn(0f, 1f)

    /** The brightness four fifths of [lights] stay under: a cloud behind half a word counts, one spark doesn't. */
    fun bright(lights: FloatArray): Float {
        if (lights.isEmpty()) return 0f
        val sorted = lights.sortedArray()
        return sorted[(sorted.size * 0.8f).toInt().coerceAtMost(sorted.lastIndex)]
    }

    /** What [at] (a point of a [WIDE] x [TALL] copy of the picture, as the screen shows it) says of each place. */
    fun of(at: (x: Int, y: Int) -> Float): PictureLight {
        fun place(x0: Float, x1: Float, y0: Float, y1: Float): Float {
            val xs = (x0 * WIDE).toInt() until (x1 * WIDE).toInt()
            val ys = (y0 * TALL).toInt() until (y1 * TALL).toInt()
            val all = FloatArray(xs.count() * ys.count())
            var i = 0
            for (y in ys) for (x in xs) all[i++] = at(x, y)
            return depth(bright(all))
        }
        return PictureLight(
            clock = place(0.04f, 0.26f, 0.06f, 0.2f),
            rows = place(0.04f, 0.3f, 0.42f, 0.72f),
            buttons = place(0.74f, 0.96f, 0.04f, 0.18f)
        )
    }

    /** The night of a picture (its points as 0xRRGGBB): the colour its darker half leans to, brought down deep. */
    fun nightOf(points: IntArray): Int {
        if (points.isEmpty()) return 0x0A1430
        fun light(p: Int) = 0.2126f * (p shr 16 and 255) + 0.7152f * (p shr 8 and 255) + 0.0722f * (p and 255)
        val dark = points.sortedBy { light(it) }.take((points.size + 1) / 2)
        val r = dark.sumOf { it shr 16 and 255 } / dark.size.toFloat()
        val g = dark.sumOf { it shr 8 and 255 } / dark.size.toFloat()
        val b = dark.sumOf { it and 255 } / dark.size.toFloat()
        val top = maxOf(r, g, b).coerceAtLeast(1f)
        // (a golden sky dimmed goes redder, as a real one does; its own yellow taken down was mustard, round 67)
        val lit = points.sortedByDescending { light(it) }.take((points.size + 2) / 3)
        fun of(by: Int) = lit.sumOf { it shr by and 255 } / lit.size.toFloat()
        val gold = ((of(16) - of(0) - 40f) / 110f).coerceIn(0f, 1f) * if (of(16) >= of(8)) 1f else 0f
        // (never more colour than a night has: the least of the three stays above a third of the most)
        fun deep(v: Float, by: Float = 1f) = (34f * by * (0.34f + 0.66f * (v / top))).toInt().coerceIn(0, 255)
        return (deep(r, 1f + 0.3f * gold) shl 16) or (deep(g, 1f - 0.3f * gold) shl 8) or deep(b)
    }

    const val WIDE = 96
    const val TALL = 54
}

/**
 * [style]'s own film or painting, or the profile's [picture], read for [LocalPictureLight]. Deep
 * Blue without a picture of the profile's is relit by the hour and has its own shades.
 */
@Composable
internal fun rememberPictureLight(style: HomeStyle, picture: String?): PictureLight {
    if (!NeonOs.active || (picture == null && (style == HomeStyle.DeepBlue || style.backdrop == null))) return PictureLight.None
    val context = LocalContext.current.applicationContext
    val light by produceState(PictureLight.None, style, picture) {
        value = withContext(Dispatchers.IO) { runCatching { read(context, style, picture) }.getOrNull() } ?: PictureLight.None
        android.util.Log.i("HomeShade", "${if (picture != null) "own picture" else style.key}: clock %.2f, rows %.2f, buttons %.2f".format(value.clock, value.rows, value.buttons))
    }
    return light
}

private fun read(context: Context, style: HomeStyle, picture: String?): PictureLight? {
    fun small(decode: (BitmapFactory.Options) -> Bitmap?): Bitmap? {
        val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        decode(size)
        var sample = 1
        while (size.outWidth / (sample * 2) >= PictureLightRules.WIDE * 2) sample *= 2
        return decode(BitmapFactory.Options().apply { inSampleSize = sample })
    }
    val seen = when {
        picture == null -> small { BitmapFactory.decodeResource(context.resources, style.backdrop ?: return@small null, it) }
        isVideo(picture) -> OwnVideoPoster.load(picture)?.asAndroidBitmap()?.let { if (it.config == Bitmap.Config.HARDWARE) it.copy(Bitmap.Config.ARGB_8888, false) else it }
        else -> small { BitmapFactory.decodeFile(picture, it) }
    } ?: return null
    // Cropped to the screen's shape round its middle, as Home shows it
    val w = minOf(seen.width, seen.height * PictureLightRules.WIDE / PictureLightRules.TALL).coerceAtLeast(1)
    val h = minOf(seen.height, seen.width * PictureLightRules.TALL / PictureLightRules.WIDE).coerceAtLeast(1)
    val cut = Bitmap.createBitmap(seen, (seen.width - w) / 2, (seen.height - h) / 2, w, h)
    val fit = Bitmap.createScaledBitmap(cut, PictureLightRules.WIDE, PictureLightRules.TALL, true)
    val light = PictureLightRules.of { x, y ->
        val p = fit.getPixel(x, y)
        (0.2126f * android.graphics.Color.red(p) + 0.7152f * android.graphics.Color.green(p) + 0.0722f * android.graphics.Color.blue(p)) / 255f
    }
    if (picture == null) return light
    val points = IntArray(PictureLightRules.WIDE * PictureLightRules.TALL).also { fit.getPixels(it, 0, PictureLightRules.WIDE, 0, 0, PictureLightRules.WIDE, PictureLightRules.TALL) }
    return light.copy(night = androidx.compose.ui.graphics.Color(0xFF000000.toInt() or PictureLightRules.nightOf(points)))
}

/** A soft pool of night behind words standing straight on a picture, as deep as [depth] asks; none on a dark one. */
internal fun Modifier.pictureShade(depth: Float): Modifier =
    if (depth <= 0.02f) this else wordPool(0.62f * depth, padStart = 44.dp, padEnd = 44.dp, padY = 15.dp, colour = Color(0xFF06101F))
