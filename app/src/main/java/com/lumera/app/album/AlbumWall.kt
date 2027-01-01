package com.lumera.app.album

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Draws a picture as Home wears it, wherever on the screen it is put: the page that moves it about
 * under Home and the wallpaper made of it are the same drawing. Where it doesn't reach the screen's
 * edge it melts into its own light, carried on over the rest.
 */
internal class AlbumWall(private val photo: Photo, private val w: Int, private val h: Int, private val read: (Photo, Int, Int) -> Bitmap?) {
    /** The light round the picture, small, for where it stands ([light]); null while it covers all of the screen. */
    var field: Bitmap? = null
    /** The one it had where it stood before, as [turn] goes 0..1 from it to [field]. */
    var fieldBefore: Bitmap? = null
    var turn = 1f

    private val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)
    private val soft = Paint(Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)
    private val fade = Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) }
    private val all = RectF(0f, 0f, w.toFloat(), h.toFloat())
    // (a grain, so so wide and slow a gradient never bands)
    private val grain by lazy(LazyThreadSafetyMode.NONE) { Paint().apply {
        val rnd = java.util.Random(5)
        val g = Bitmap.createBitmap(IntArray(256 * 256) { val v = rnd.nextInt(256); Color.argb(7, v, v, v) }, 256, 256, Bitmap.Config.ARGB_8888)
        shader = android.graphics.BitmapShader(g, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
    } }

    fun covers(r: RectF) = r.left <= 0.5f && r.top <= 0.5f && r.right >= w - 0.5f && r.bottom >= h - 0.5f

    /** Half of how wide two side by side go over into each other. */
    private val seam = Math.round(w * AlbumWallpaper.SEAM / 2).toFloat()
    private val over = Paint().apply {
        xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
        shader = LinearGradient(w * 0.5f - seam, 0f, w * 0.5f + seam, 0f, IntArray(9) { val u = 1f - it / 8f; Color.argb((255 * u * u * (3 - 2 * u)).roundToInt(), 0, 0, 0) }, null, Shader.TileMode.CLAMP)
    }

    /** Another upright one in the left half, [m] read to the size of [r]; come [k] (0..1) of its way in from the left. */
    fun mate(c: Canvas, m: Bitmap, r: RectF, k: Float, alpha: Float = 1f) {
        if (k <= 0f || alpha <= 0f) return
        val half = w * 0.5f
        c.save()
        c.translate(-(1f - k) * half, 0f)
        paint.alpha = (alpha * 255).roundToInt()
        c.save()
        c.clipRect(0f, 0f, half - seam, h.toFloat())
        c.drawBitmap(m, r.left.roundToInt().toFloat(), r.top.roundToInt().toFloat(), paint)
        c.restore()
        // (only the strip where the one goes over into the other is a layer)
        val strip = c.saveLayer(half - seam, 0f, half + seam, h.toFloat(), null)
        c.drawBitmap(m, r.left.roundToInt().toFloat(), r.top.roundToInt().toFloat(), paint)
        c.drawRect(half - seam, 0f, half + seam, h.toFloat(), over)
        c.restoreToCount(strip)
        paint.alpha = 255
        c.restore()
    }

    /** [b], the picture read to about the size of [r], standing there. [joined]: how far (0..1) another has come in beside it: then no edge of it melts. [calm] comes after. */
    fun draw(c: Canvas, b: Bitmap, r: RectF, joined: Float = 0f) {
        // (read for this very size it stands pixel for pixel)
        val exact = kotlin.math.abs(b.width - r.width()) < 1.5f
        if (covers(r)) { if (exact) c.drawBitmap(b, r.left.roundToInt().toFloat(), r.top.roundToInt().toFloat(), paint) else c.drawBitmap(b, null, r, paint); return }
        c.drawColor(AlbumStage.shade(photo.tone, 0.2f))
        val before = fieldBefore
        if (before != null && turn < 1f) { soft.alpha = 255; c.drawBitmap(before, null, all, soft) }
        field?.let { soft.alpha = if (before == null) 255 else (AlbumStage.ease(turn) * 255).roundToInt(); c.drawBitmap(it, null, all, soft) }
        c.drawRect(all, grain)
        val layer = c.saveLayer(r, null)
        if (exact) c.drawBitmap(b, r.left.roundToInt().toFloat(), r.top.roundToInt().toFloat(), paint) else c.drawBitmap(b, null, r, paint)
        // (an edge that leaves the screen's own begins to melt as it goes, not all at once)
        val near = w * 0.05f
        val open = 1f - joined
        val l = (r.left / near).coerceIn(0f, 1f) * open
        val t = (r.top / near).coerceIn(0f, 1f) * open
        val e = ((w - r.right) / near).coerceIn(0f, 1f) * open
        val f = ((h - r.bottom) / near).coerceIn(0f, 1f) * open
        val wide = r.width() * (if (l > 0f && e > 0f) 0.30f else 0.5f)
        val high = r.height() * (if (t > 0f && f > 0f) 0.28f else 0.4f)
        if (l > 0f) edge(c, r.left, 0f, r.left + wide * l, 0f, r.left, r.top, r.left + wide * l, r.bottom)
        if (e > 0f) edge(c, r.right, 0f, r.right - wide * e, 0f, r.right - wide * e, r.top, r.right, r.bottom)
        if (t > 0f) edge(c, 0f, r.top, 0f, r.top + high * t, r.left, r.top, r.right, r.top + high * t)
        if (f > 0f) edge(c, 0f, r.bottom, 0f, r.bottom - high * f, r.left, r.bottom - high * f, r.right, r.bottom)
        c.restoreToCount(layer)
    }

    private val steps = IntArray(9) { val u = it / 8f; Color.argb((255 * u * u * (3 - 2 * u)).roundToInt(), 0, 0, 0) }
    /** Only over its own strip: a pass over the whole screen for each side was four of them. */
    private fun edge(c: Canvas, x0: Float, y0: Float, x1: Float, y1: Float, left: Float, top: Float, right: Float, bottom: Float) {
        fade.shader = LinearGradient(x0, y0, x1, y1, steps, null, Shader.TileMode.CLAMP)
        c.drawRect(left - 1f, top - 1f, right + 1f, bottom + 1f, fade)
    }

    // ---- The calm behind Home's own words ----
    // (one even side of night from the left edge, with no shape of its own anywhere: two pools of it were smudges on a pale sky, critic 4)
    private val calmPaint = Paint(Paint.DITHER_FLAG).apply {
        val n = 9
        // (as much as its own brightness there asks for: a dinner by candlelight is dark enough, and went to murk, critic 6)
        val calm = CALM * (0.3f + 1.6f * (photo.corners[4] + photo.corners[6]) / 2).coerceIn(0.35f, 1f)
        shader = LinearGradient(0f, 0f, w * 0.46f, 0f, IntArray(n) { val u = 1f - it / (n - 1f); Color.argb((255 * calm * u * u * (3 - 2 * u)).roundToInt(), 3, 7, 18) }, null, Shader.TileMode.CLAMP)
    }

    /** Laid once, over all there is. */
    fun calm(c: Canvas) = c.drawRect(0f, 0f, w * 0.46f, h.toFloat(), calmPaint)

    // ---- Its light ----
    private var tiny: Pair<Int, IntArray>? = null

    /**
     * The light of the picture standing at [r], carried on over the rest of the screen: the colours along
     * its edges go on outwards (the sky stays sky, the sea sea), spread until no shape is left in them.
     * Null where it covers the screen. Not for the drawing's own thread. [even]: as bright as this all over,
     * where nothing of Home's is to be read on it.
     */
    fun light(r: RectF, even: Float? = null): Bitmap? {
        if (covers(r)) return null
        val sw = 48
        val sh = 27
        val tw = (r.width() * sw / w).roundToInt().coerceAtLeast(2)
        val th = (r.height() * sh / h).roundToInt().coerceAtLeast(2)
        val own = tiny?.takeIf { it.first == tw * 1000 + th }?.second ?: run {
            val b = read(photo, tw, th) ?: return null
            // (kept in the graphics memory it can't be looked into)
            val plain = if (android.os.Build.VERSION.SDK_INT >= 26 && b.config == Bitmap.Config.HARDWARE) b.copy(Bitmap.Config.ARGB_8888, false) else b
            IntArray(tw * th).also { plain.getPixels(it, 0, tw, 0, 0, tw, th); tiny = tw * 1000 + th to it; if (plain !== b) b.recycle(); plain.recycle() }
        }
        val ox = (r.left * sw / w).roundToInt()
        val oy = (r.top * sh / h).roundToInt()
        var px = IntArray(sw * sh) { own[(it / sw - oy).coerceIn(0, th - 1) * tw + (it % sw - ox).coerceIn(0, tw - 1)] }
        repeat(3) { px = spread(px, sw, sh, 3) }
        // (so much mixed goes grey: the colours it had are brought back, and it is darker to the left and the foot)
        // (one with night along its edges has a light all the same: that of what is lit in it)
        val mean = px.sumOf { Color.red(it) * 0.3 + Color.green(it) * 0.59 + Color.blue(it) * 0.11 }.toFloat() / px.size
        val gain = (62f / mean.coerceAtLeast(1f)).coerceIn(1f, 2.6f)
        val warm = (gain - 1f) / 1.6f
        for (i in px.indices) {
            val c0 = px[i]
            fun up(v: Int, tone: Int) = AlbumStage.lerp(v * gain, tone * 0.34f, warm * 0.5f).roundToInt().coerceIn(0, 255)
            val r0 = up(Color.red(c0), Color.red(photo.tone)); val g0 = up(Color.green(c0), Color.green(photo.tone)); val b0 = up(Color.blue(c0), Color.blue(photo.tone))
            val l = (r0 * 0.3f + g0 * 0.59f + b0 * 0.11f)
            val k = if (even != null) even * (1f - 0.3f * (i / sw) / sh) else 0.40f + 0.42f * (i % sw) / sw - 0.26f * (i / sw) / sh
            fun one(v: Int, tone: Int) = ((l + (v - l) * 1.5f) * 0.72f + tone * 0.28f * (l / 255f + 0.25f)).let { it * k }.roundToInt().coerceIn(0, 255)
            val lit = Color.rgb(one(r0, Color.red(photo.tone)), one(g0, Color.green(photo.tone)), one(b0, Color.blue(photo.tone)))
            // (a white sky goes on as grey murk: what has next to no colour of its own takes the night's)
            val top = max(Color.red(lit), max(Color.green(lit), Color.blue(lit)))
            val has = (top - min(Color.red(lit), min(Color.green(lit), Color.blue(lit)))) / top.coerceAtLeast(1).toFloat()
            px[i] = if (even != null) lit else AlbumStage.mix(lit, NIGHT, 0.55f * (1f - has / 0.3f).coerceIn(0f, 1f))
        }
        // (straight to the screen from so few would show their grid: once by way of a middle size)
        return Bitmap.createScaledBitmap(Bitmap.createBitmap(px, sw, sh, Bitmap.Config.ARGB_8888), w / 8, h / 8, true)
    }

    private fun spread(px: IntArray, w: Int, h: Int, by: Int): IntArray {
        fun pass(from: IntArray, dx: Int, dy: Int) = IntArray(from.size) { i ->
            var r = 0; var g = 0; var b = 0
            val x = i % w
            val y = i / w
            for (k in -by..by) {
                val c = from[(y + dy * k).coerceIn(0, h - 1) * w + (x + dx * k).coerceIn(0, w - 1)]
                r += Color.red(c); g += Color.green(c); b += Color.blue(c)
            }
            val n = by * 2 + 1
            Color.rgb(r / n, g / n, b / n)
        }
        return pass(pass(px, 1, 0), 0, 1)
    }

    private companion object { const val CALM = 0.40f; const val NIGHT = 0xFF16264E.toInt() }
}
