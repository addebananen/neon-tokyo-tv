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

    private val split = Paint().apply { color = 0xFF05070C.toInt() }
    /** The thin dark between two pictures side by side. */
    private val gap = w * 7f / 3840f

    /** Another upright one in the left half, [m] read to the size of [r]; come [k] (0..1) of its way in from the left. */
    fun mate(c: Canvas, m: Bitmap, r: RectF, k: Float, alpha: Float = 1f) {
        if (k <= 0f || alpha <= 0f) return
        val half = w * 0.5f
        c.save()
        c.translate(-(1f - k) * half, 0f)
        c.drawRect(half - gap, 0f, half + gap, h.toFloat(), split)
        c.clipRect(0f, 0f, half - gap, h.toFloat())
        paint.alpha = (alpha * 255).roundToInt()
        c.drawBitmap(m, r.left.roundToInt().toFloat(), r.top.roundToInt().toFloat(), paint)
        paint.alpha = 255
        c.restore()
        // (Home's own words lie over this half)
        if (k >= 1f && alpha >= 1f) calm(c)
    }

    /** [b], the picture read to about the size of [r], standing there. [joined]: how far (0..1) another has come in beside it: then no edge of it melts. */
    fun draw(c: Canvas, b: Bitmap, r: RectF, joined: Float = 0f) {
        // (read for this very size it stands pixel for pixel)
        val exact = kotlin.math.abs(b.width - r.width()) < 1.5f
        if (covers(r)) { if (exact) c.drawBitmap(b, r.left.roundToInt().toFloat(), r.top.roundToInt().toFloat(), paint) else c.drawBitmap(b, null, r, paint); calm(c); return }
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
        // (under two side by side it is laid once, by the other)
        if (joined < 1f) calm(c)
    }

    private val steps = IntArray(9) { val u = it / 8f; Color.argb((255 * u * u * (3 - 2 * u)).roundToInt(), 0, 0, 0) }
    /** Only over its own strip: a pass over the whole screen for each side was four of them. */
    private fun edge(c: Canvas, x0: Float, y0: Float, x1: Float, y1: Float, left: Float, top: Float, right: Float, bottom: Float) {
        fade.shader = LinearGradient(x0, y0, x1, y1, steps, null, Shader.TileMode.CLAMP)
        c.drawRect(left - 1f, top - 1f, right + 1f, bottom + 1f, fade)
    }

    // ---- The calm behind Home's own words ----
    // (a sign or a face behind the tabs made both unreadable, run 958: a breath of night there, with no edge anywhere)
    private val calmPaint = Paint(Paint.DITHER_FLAG)
    private fun calm(c: Canvas) {
        fun pool(cx: Float, cy: Float, rx: Float, ry: Float, a: Float) {
            val n = 7
            calmPaint.shader = RadialGradient(0f, 0f, 1f, IntArray(n) { val u = 1f - it / (n - 1f); Color.argb((255 * a * u * u * (3 - 2 * u)).roundToInt(), 3, 7, 18) }, null, Shader.TileMode.CLAMP)
            c.save()
            c.translate(cx * w, cy * h)
            c.scale(rx * w, ry * h)
            c.drawRect(-1f, -1f, 1f, 1f, calmPaint)
            c.restore()
        }
        pool(0.17f, 0.575f, 0.34f, 0.17f, CALM)
        pool(0.08f, 0.13f, 0.26f, 0.24f, CALM * 0.72f)
    }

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
        for (i in px.indices) {
            val c0 = px[i]
            val r0 = Color.red(c0); val g0 = Color.green(c0); val b0 = Color.blue(c0)
            val l = (r0 * 0.3f + g0 * 0.59f + b0 * 0.11f)
            val k = if (even != null) even * (1f - 0.3f * (i / sw) / sh) else 0.40f + 0.42f * (i % sw) / sw - 0.26f * (i / sw) / sh
            fun one(v: Int, tone: Int) = ((l + (v - l) * 1.5f) * 0.72f + tone * 0.28f * (l / 255f + 0.25f)).let { it * k }.roundToInt().coerceIn(0, 255)
            px[i] = Color.rgb(one(r0, Color.red(photo.tone)), one(g0, Color.green(photo.tone)), one(b0, Color.blue(photo.tone)))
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

    private companion object { const val CALM = 0.42f }
}
