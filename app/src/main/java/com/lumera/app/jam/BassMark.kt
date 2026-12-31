package com.lumera.app.jam

import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.PathParser

/**
 * The bass mode's mark: an electric bass leaning right, its long neck, four tuners and offset
 * body drawn as one neon tube on the 100 by 100 grid of the OS's other icons (drawn here, not any
 * maker's logo). The guitar's is the same with a shorter neck and six tuners.
 */
internal object BassShape {
    // (drawn standing up, then leaned 38 degrees and grown a tenth to fill the square)
    private const val BASS =
        "M47.2 16 V6.5 Q47.2 2 51.5 2 H53.5 Q57.8 2 57 6.5 L55.2 16 " +
            "M47.2 4.8 H43.6 M47.2 8.4 H43.6 M47.2 12 H43.6 M47.2 15.6 H43.6 " +
            "M47.2 16 V60 M52.8 16 V62 " +
            "M47.2 60 C44 53.5 37.5 53.5 36.5 59 C35.8 63.5 38.6 66 37.6 70 C35 75.5 33.8 84.5 38.8 91 " +
            "C44.5 98 56.5 98 62 91 C66.6 85 65.8 78 63.2 73.6 C61.4 70.4 64.8 67 63.8 63.4 C62.9 60 58.5 59.6 52.8 62 " +
            "M44 72.5 H49.5 M50.5 76 H56 M44.5 87 H55.5"
    private const val GUITAR =
        "M47.4 26 V12 Q47.4 7 51 7 H53.5 Q57.4 7 56.6 12 L55 26 " +
            "M47.4 10 H44 M47.4 14 H44 M47.4 18 H44 M47.4 22 H44 " +
            "M55.8 10 H59 M55.4 14 H58.6 " +
            "M47.4 26 V56 M52.6 26 V58 " +
            "M47.4 56 C44 49.5 36 49.5 35 56 C34.2 61.5 37.8 64.5 36.4 69 C33.4 75.5 32 84.5 38 91 " +
            "C44 97.5 57 97.5 63 91 C68.5 84.5 67.2 76 64.2 71 C62 67.5 66 64 65 60 C64 55.5 58.8 54.8 52.6 58 " +
            "M44 70 H56 M44 76 H56 M44.5 87 H55.5"

    // (each one's body alone, closed: what the player's own finish fills)
    private const val BASS_BODY =
        "M47.2 60 C44 53.5 37.5 53.5 36.5 59 C35.8 63.5 38.6 66 37.6 70 C35 75.5 33.8 84.5 38.8 91 " +
            "C44.5 98 56.5 98 62 91 C66.6 85 65.8 78 63.2 73.6 C61.4 70.4 64.8 67 63.8 63.4 C62.9 60 58.5 59.6 52.8 62 Z"
    private const val GUITAR_BODY =
        "M47.4 56 C44 49.5 36 49.5 35 56 C34.2 61.5 37.8 64.5 36.4 69 C33.4 75.5 32 84.5 38 91 " +
            "C44 97.5 57 97.5 63 91 C68.5 84.5 67.2 76 64.2 71 C62 67.5 66 64 65 60 C64 55.5 58.8 54.8 52.6 58 Z"
    val bassBody: Path by lazy { PathParser().parsePathString(BASS_BODY).toPath() }
    val guitarBody: Path by lazy { PathParser().parsePathString(GUITAR_BODY).toPath() }
    /** A five-string's fifth tuner, across from the four. */
    val five: Path by lazy { PathParser().parsePathString("M57.2 10.5 H60.8").toPath() }

    val bass: Path by lazy { PathParser().parsePathString(BASS).toPath() }
    val guitar: Path by lazy { PathParser().parsePathString(GUITAR).toPath() }

    fun placed(path: Path, size: Float): Path {
        val k = size / 100f
        val m = Matrix().apply {
            scale(k, k)
            translate(50f, 50f)
            rotateZ(38f)
            scale(1.1f, 1.1f)
            translate(-50f, -50f)
        }
        return Path().apply { addPath(path); transform(m) }
    }

    /**
     * The mark as a small picture (the OS banner's disc wants one): on a disc of [back] when given,
     * the mark then a little in from the edge.
     */
    fun bitmap(px: Int, color: Color, guitar: Boolean = false, back: Color? = null): ImageBitmap {
        val b = android.graphics.Bitmap.createBitmap(px, px, android.graphics.Bitmap.Config.ARGB_8888)
        val c = android.graphics.Canvas(b)
        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        if (back != null) {
            paint.color = back.toArgb()
            c.drawCircle(px / 2f, px / 2f, px / 2f, paint)
        }
        val inner = if (back != null) px * 0.66f else px.toFloat()
        val p = placed(if (guitar) this.guitar else bass, inner).asAndroidPath()
        p.offset((px - inner) / 2f, (px - inner) / 2f)
        paint.style = android.graphics.Paint.Style.STROKE
        paint.strokeCap = android.graphics.Paint.Cap.ROUND
        paint.strokeJoin = android.graphics.Paint.Join.ROUND
        paint.color = color.toArgb()
        paint.strokeWidth = inner * 0.1f
        paint.alpha = 60
        c.drawPath(p, paint)
        paint.strokeWidth = inner * 0.055f
        paint.alpha = 255
        c.drawPath(p, paint)
        return b.asImageBitmap()
    }
}

/** The mark lit as a neon tube ([plain]: a solid line with no glow, for small sizes and plates). */
@Composable
internal fun BassMark(color: () -> Color, modifier: Modifier = Modifier, guitar: Boolean = false, plain: Boolean = false) {
    // (the player's own: its body in their finish, a fifth tuner where it has five strings)
    val axe = MyAxe.of(guitar)
    Spacer(
        modifier.drawWithCache {
            val s = size.minDimension
            val path = BassShape.placed(if (guitar) BassShape.guitar else BassShape.bass, s)
            if (axe.strings == 5) path.addPath(BassShape.placed(BassShape.five, s))
            val body = if (plain) null else BassShape.placed(if (guitar) BassShape.guitarBody else BassShape.bassBody, s)
            val coat = body?.getBounds()?.let { b -> androidx.compose.ui.graphics.Brush.linearGradient(listOf(axe.finish.top, axe.finish.body, axe.finish.edge), b.topRight, b.bottomLeft) }
            val dx = (size.width - s) / 2f
            val dy = (size.height - s) / 2f
            val k = s / 100f
            val glow = Stroke(width = 10f * k, cap = StrokeCap.Round, join = StrokeJoin.Round)
            val tube = Stroke(width = (if (plain) 6f else 4.2f) * k, cap = StrokeCap.Round, join = StrokeJoin.Round)
            onDrawBehind {
                val c = color()
                translate(dx, dy) {
                    if (!plain) drawPath(path, c, alpha = 0.22f, style = glow)
                    if (body != null && coat != null) drawPath(body, coat, alpha = 0.9f)
                    drawPath(path, c, style = tube)
                }
            }
        }
    )
}

@Composable
internal fun BassMark(color: Color, modifier: Modifier = Modifier, guitar: Boolean = false, plain: Boolean = false) =
    BassMark({ color }, modifier, guitar, plain)
