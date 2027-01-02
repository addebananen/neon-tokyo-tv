package com.lumera.app.album

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.media.ExifInterface
import android.os.Build
import java.io.File
import java.text.SimpleDateFormat
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Reads a picture's file: the picture itself to a size, and once, as it arrives, what the views need to know of it. */
internal object AlbumRead {
    /**
     * [photo] at [w] x [h], the right way up; on the box's graphics memory ([shown]) so drawing it
     * costs nothing. Read straight to that size, never enlarged afterwards.
     */
    fun picture(photo: Photo, w: Int, h: Int, shown: Boolean = true): Bitmap? {
        // (one just put back is in the list a moment before its file is; asked of a reader's thread)
        if (!photo.file.exists()) Thread.sleep(150)
        if (Build.VERSION.SDK_INT >= 28) {
            return runCatching {
                ImageDecoder.decodeBitmap(ImageDecoder.createSource(photo.file)) { d, _, _ ->
                    val s = photo.strip
                    d.setTargetSize(s?.first ?: w, h)
                    if (s != null) d.crop = android.graphics.Rect(s.second, 0, s.second + w, h)
                    d.allocator = if (shown) ImageDecoder.ALLOCATOR_HARDWARE else ImageDecoder.ALLOCATOR_SOFTWARE
                    // (a phone's photo cut off by a dropped connection still shows what came)
                    d.setOnPartialImageListener { true }
                }
            }.onFailure { android.util.Log.w("Album", "couldn't read ${photo.file.name}: ${it.message}") }.getOrNull()
        }
        val side = max(photo.w, photo.h)
        val want = max(w, h)
        var sample = 1
        while (side / (sample * 2) >= want) sample *= 2
        val b = BitmapFactory.decodeFile(photo.file.path, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
        val m = Matrix().apply { postRotate(turnOf(photo.file).toFloat()) }
        val up = Bitmap.createBitmap(b, 0, 0, b.width, b.height, m, true)
        photo.strip?.let { (full, at) -> return Bitmap.createBitmap(Bitmap.createScaledBitmap(up, full, h, true), at, 0, w, h) }
        return Bitmap.createScaledBitmap(up, w, h, true)
    }

    private fun turnOf(file: File): Int = when (runCatching { ExifInterface(file.path).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1) }.getOrDefault(1)) {
        3, 4 -> 180
        5, 6 -> 90
        7, 8 -> 270
        else -> 0
    }

    /** What there is to know of a file just landed, or null when it isn't a picture that can be shown. */
    fun look(id: String, file: File, now: Long, saved: Long = 0L): Photo? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        val turned = turnOf(file).let { it == 90 || it == 270 }
        val w = if (turned) bounds.outHeight else bounds.outWidth
        val h = if (turned) bounds.outWidth else bounds.outHeight
        // (what a chat has passed on says nothing of when it was taken: the day the phone had it from is close to it, and
        // one made this very moment is only the copy it sends)
        val plain = Photo(id, file, w, h, takenOf(file).let { if (it > 0L) it else saved.takeIf { s -> s in 631_152_000_000L..now - 600_000L } ?: 0L }, now, shot = shotAt(file))
        val k = min(1f, 480f / max(w, h))
        val sw = (w * k).roundToInt().coerceAtLeast(2)
        val sh = (h * k).roundToInt().coerceAtLeast(2)
        val small = picture(plain, sw, sh, shown = false) ?: return null
        return judged(plain, small) {
            // (people a little way off are too small to be found at that size: looked for once more, twice as near)
            val n = min(1f, 960f / max(w, h))
            if (n < k * 1.3f) null else picture(plain, (w * n).roundToInt(), (h * n).roundToInt(), shown = false)
        }.also { small.recycle() }
    }

    private fun shotAt(file: File): Boolean = runCatching { ExifInterface(file.path).getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL) != null }.getOrDefault(false)

    private fun takenOf(file: File): Long = runCatching {
        val e = ExifInterface(file.path)
        val t = e.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL) ?: e.getAttribute(ExifInterface.TAG_DATETIME) ?: return 0L
        SimpleDateFormat("yyyy:MM:dd HH:mm:ss", Locale.ROOT).parse(t)?.time?.takeIf { it > 0L } ?: 0L
    }.getOrDefault(0L)

    /** [p] with what [small], a small reading of it, tells: where its faces are, its light, how sharp it is, its quiet corners. */
    private fun judged(p: Photo, small: Bitmap, nearer: () -> Bitmap?): Photo {
        val w = small.width
        val h = small.height
        val px = IntArray(w * h)
        small.getPixels(px, 0, w, 0, 0, w, h)
        val lum = FloatArray(w * h) { val c = px[it]; (Color.red(c) * 0.299f + Color.green(c) * 0.587f + Color.blue(c) * 0.114f) / 255f }

        // Its light: the colours that have any, weighed by how much
        var r = 0.0; var g = 0.0; var b = 0.0; var sum = 0.0
        for (i in px.indices step 7) {
            val c = px[i]
            val hi = max(Color.red(c), max(Color.green(c), Color.blue(c)))
            val lo = min(Color.red(c), min(Color.green(c), Color.blue(c)))
            val weight = 0.04 + (hi - lo) / 255.0 * (hi / 255.0)
            r += Color.red(c) * weight; g += Color.green(c) * weight; b += Color.blue(c) * weight; sum += weight
        }
        val top = max(r, max(g, b)) / sum
        // (brought to one strength, so a dark picture's light and a bright one's are both a light)
        val lift = if (top <= 1.0) 1.0 else (178.0 / top).coerceIn(0.6, 3.2)
        val tone = Color.rgb((r / sum * lift).roundToInt().coerceIn(0, 255), (g / sum * lift).roundToInt().coerceIn(0, 255), (b / sum * lift).roundToInt().coerceIn(0, 255))

        // And how much of it is of each colour there is a name for
        val hues = FloatArray(Photo.LIGHTS)
        var looked = 0
        for (i in px.indices step 7) { looked++; Photo.lightOf(px[i]).let { if (it >= 0) hues[it] += 1f } }
        for (i in hues.indices) hues[i] /= looked.coerceAtLeast(1).toFloat()

        // How sharp: the mean of what each pixel differs from those round it. And where: detail pulls the eye
        var sharp = 0.0
        var ex = 0.0; var ey = 0.0; var es = 0.0
        val grid = 12
        val cells = DoubleArray(grid * grid)
        for (y in 1 until h - 1) for (x in 1 until w - 1) {
            val i = y * w + x
            val d = abs(4 * lum[i] - lum[i - 1] - lum[i + 1] - lum[i - w] - lum[i + w]).toDouble()
            sharp += d
            cells[(y * grid / h) * grid + x * grid / w] += d
        }
        sharp /= (w * h).toDouble()
        for (y in 0 until grid) for (x in 0 until grid) {
            val v = cells[y * grid + x].let { it * it }
            ex += v * (x + 0.5) / grid; ey += v * (y + 0.5) / grid; es += v
        }
        var fx = if (es > 0) (ex / es).toFloat() else 0.5f
        var fy = if (es > 0) (ey / es).toFloat() else 0.42f
        // (without a face to go by, people stand with their heads in the upper half: never led to their feet)
        fx = fx.coerceIn(0.25f, 0.75f)
        fy = fy.coerceIn(0.3f, 0.46f)
        val eyes = Photo.EYES
        val busy = FloatArray(eyes * eyes)
        // (a tenth is not a twelfth: each part of the one takes from the parts of the other it lies over)
        run {
            val mean = cells.average()
            for (y in 0 until eyes) for (x in 0 until eyes) {
                val v = cells[(y * 2 + 1) * grid / (2 * eyes) * grid + (x * 2 + 1) * grid / (2 * eyes)]
                busy[y * eyes + x] = max(0.0, v - mean * 0.8).let { it * kotlin.math.sqrt(it) }.toFloat()
            }
            val sum = busy.sum()
            for (i in busy.indices) busy[i] = if (sum > 0f) busy[i] / sum else 1f / busy.size
        }
        val faces = runCatching {
            val first = AlbumFaces.find(px, w, h)
            if (first != null && (0 until first.size / 3).maxOf { first[it * 3 + 2] } > 0.026f) first
            else nearer()?.let { b ->
                val near = IntArray(b.width * b.height).also { b.getPixels(it, 0, b.width, 0, 0, b.width, b.height) }
                AlbumFaces.find(near, b.width, b.height, sure = 0.66f).also { b.recycle() }
            } ?: first
        }.onFailure { android.util.Log.w("Album", "faces: ${it.message}") }.getOrNull()

        // The corners a clock could stand in: how much they vary, and how bright they are
        val corners = FloatArray(8)
        val cw = (w * 0.3f).toInt().coerceAtLeast(1)
        val ch = (h * 0.24f).toInt().coerceAtLeast(1)
        for (k in 0..3) {
            val x0 = if (k % 2 == 0) 0 else w - cw
            val y0 = if (k < 2) 0 else h - ch
            var m = 0.0; var m2 = 0.0; var edge = 0.0; var n = 0
            for (y in y0 until y0 + ch) for (x in x0 until x0 + cw) {
                val v = lum[y * w + x].toDouble()
                m += v; m2 += v * v; n++
                if (x > x0) edge += abs(v - lum[y * w + x - 1])
            }
            m /= n
            corners[k] = (kotlin.math.sqrt(max(0.0, m2 / n - m * m)) * 1.6 + edge / n * 6).toFloat().coerceIn(0f, 1f)
            corners[k + 4] = m.toFloat()
        }
        return Photo(p.id, p.file, p.w, p.h, p.taken, p.added, fx, fy, tone, sharp.toFloat(), corners, p.shot, busy, faces, hues, AlbumFaces.FACES, from = p.from).also { led(it, faces, 0) }
    }

    /**
     * [p] is of [found], as [Photo.faces], who are [before] beside others it was of already. The middle of them all
     * is what it is of: each counts for itself, with what is under it (one point between them all left a father
     * without his head on Home).
     */
    private fun led(p: Photo, found: FloatArray?, before: Int) {
        val n = (found ?: return).size / 3
        val busy = p.busy ?: return
        val eyes = Photo.EYES
        val all = p.heads ?: return
        val sizes = (0 until all.size / 3).map { all[it * 3 + 2] }
        p.fx = sizes.indices.sumOf { (all[it * 3] * sizes[it]).toDouble() }.toFloat() / sizes.sum()
        p.fy = sizes.indices.sumOf { (all[it * 3 + 1] * sizes[it]).toDouble() }.toFloat() / sizes.sum()
        val seen = FloatArray(busy.size)
        for (k in 0 until n) {
            var sum = 0f
            val one = FloatArray(busy.size) { i -> val dx = ((i % eyes + 0.5f) / eyes - found[k * 3]) / 0.11f; val dy = ((i / eyes + 0.5f) / eyes - found[k * 3 + 1] - 0.04f) / 0.14f; kotlin.math.exp(-dx * dx - dy * dy).also { sum += it } }
            for (i in seen.indices) seen[i] += one[i] / sum / n
        }
        val part = if (before == 0) 0.65f else 0.65f * n / (n + before)
        p.busy = FloatArray(busy.size) { busy[it] * (1f - part) + seen[it] * part }
    }

    /** [p] looked through once more by [folk], for those in it without a face to be seen. Takes a second or so on the box. */
    fun folk(p: Photo, folk: AlbumFolk) {
        val k = min(1f, AlbumFolk.SIDE.toFloat() / max(p.w, p.h))
        val b = picture(p, (p.w * k).roundToInt().coerceAtLeast(32), (p.h * k).roundToInt().coerceAtLeast(32), shown = false)
        if (b != null) {
            val px = IntArray(b.width * b.height).also { b.getPixels(it, 0, b.width, 0, 0, b.width, b.height) }
            val all = folk.find(px, b.width, b.height)
            p.faces = AlbumFolk.people(all, p.faces)
            val found = AlbumFolk.heads(all, p.faces, p.aspect, AlbumFolk.Look(px, b.width, b.height))
            b.recycle()
            if (found != null) {
                p.others = found
                led(p, FloatArray(found.size / 4 * 3) { found[it / 3 * 4 + it % 3] }, (p.faces?.size ?: 0) / 3)
            }
        }
        p.finder = AlbumFaces.FINDER
    }
}
