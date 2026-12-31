package com.lumera.app.album

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.graphics.Shader
import com.lumera.app.launcher.HomeProfiles
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * A picture of your own behind Home. One with the pixels for it fills the screen, cut round what it
 * is of; one without is never drawn larger than it is: it stands at its real size in the upper right corner, its
 * edges melting into a night of its own light, where Home's clock and rows have the calm side.
 */
internal object AlbumWallpaper {
    private const val PREFS = "neon_album"
    const val W = 3840
    const val H = 2160

    /** How [photo] would be placed: true when it fills the whole screen with its own pixels. */
    fun fills(photo: Photo, w: Int = W, h: Int = H): Boolean = photo.w >= w * 0.996f && photo.h >= h * 0.996f && photo.aspect > 1.15f

    /** The picture of Home's whole screen, [w] x [h]; [read] reads the photo to a size. */
    fun compose(photo: Photo, w: Int = W, h: Int = H, read: (Photo, Int, Int) -> Bitmap?): Bitmap? {
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)
        if (fills(photo, w, h)) {
            val k = max(w.toFloat() / photo.w, h.toFloat() / photo.h).coerceAtMost(1f)
            val b = read(photo, (photo.w * k).roundToInt(), (photo.h * k).roundToInt()) ?: return null
            val x = -((photo.fx * b.width - w * 0.56f).coerceIn(0f, max(0f, b.width - w.toFloat())))
            val y = -((photo.fy * b.height - h * 0.36f).coerceIn(0f, max(0f, b.height - h.toFloat())))
            c.drawBitmap(b, x.roundToInt().toFloat(), y.roundToInt().toFloat(), paint)
            b.recycle()
            return out
        }
        // As large as it is and the screen allows, in the upper right corner
        val k = min(1f, max(h.toFloat() / photo.h, min(w * 0.66f / photo.w, 1f)))
        val pw = (photo.w * k).roundToInt()
        val ph = (photo.h * k).roundToInt()
        val b = read(photo, pw, ph) ?: return null
        val r = RectF()
        // (in the upper corner, so it has only two edges to melt away: a picture let go on all four
        // sides floats like a cut-out)
        r.right = w.toFloat()
        r.left = r.right - pw
        r.top = if (ph >= h) -((photo.fy * ph - h * 0.4f).coerceIn(0f, ph - h.toFloat())) else 0f
        r.bottom = r.top + ph
        light(photo, r, c, w, h, read)
        val layer = c.saveLayer(null, null)
        c.drawBitmap(b, r.left, r.top, paint)
        b.recycle()
        val fade = Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) }
        fun edge(x0: Float, y0: Float, x1: Float, y1: Float) {
            val n = 9
            val colours = IntArray(n) { val u = it / (n - 1f); Color.argb((255 * u * u * (3 - 2 * u)).roundToInt(), 0, 0, 0) }
            fade.shader = LinearGradient(x0, y0, x1, y1, colours, null, Shader.TileMode.CLAMP)
            c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), fade)
        }
        edge(r.left, 0f, r.left + pw * 0.5f, 0f)
        if (r.bottom < h - 1f) edge(0f, r.bottom, 0f, r.bottom - ph * 0.4f)
        c.restoreToCount(layer)
        return out
    }

    /**
     * The light of [photo], standing at [r], carried on over the rest of the screen: the colours along its
     * edges go on outwards (the sky stays sky, the sea sea), spread until no shape is left in them.
     */
    private fun light(photo: Photo, r: RectF, c: Canvas, w: Int, h: Int, read: (Photo, Int, Int) -> Bitmap?) {
        val sw = 48
        val sh = 27
        val tw = (r.width() * sw / w).roundToInt().coerceAtLeast(2)
        val th = (r.height() * sh / h).roundToInt().coerceAtLeast(2)
        val tiny = read(photo, tw, th)
        c.drawColor(AlbumStage.shade(photo.tone, 0.2f))
        if (tiny != null) {
            val own = IntArray(tw * th).also { tiny.getPixels(it, 0, tw, 0, 0, tw, th) }
            tiny.recycle()
            val ox = (r.left * sw / w).roundToInt()
            val oy = (r.top * sh / h).roundToInt()
            var px = IntArray(sw * sh) { own[(it / sw - oy).coerceIn(0, th - 1) * tw + (it % sw - ox).coerceIn(0, tw - 1)] }
            repeat(3) { px = spread(px, sw, sh, 3) }
            // (so much mixed goes grey: the colours it had are brought back, and it is darker to the left and the foot)
            for (i in px.indices) {
                val c0 = px[i]
                val r0 = Color.red(c0); val g0 = Color.green(c0); val b0 = Color.blue(c0)
                val l = (r0 * 0.3f + g0 * 0.59f + b0 * 0.11f)
                val k = 0.26f + 0.5f * (i % sw) / sw - 0.24f * (i / sw) / sh
                fun one(v: Int, tone: Int) = ((l + (v - l) * 1.5f) * 0.72f + tone * 0.28f * (l / 255f + 0.25f)).let { it * k }.roundToInt().coerceIn(0, 255)
                px[i] = Color.rgb(one(r0, Color.red(photo.tone)), one(g0, Color.green(photo.tone)), one(b0, Color.blue(photo.tone)))
            }
            // (straight to the screen from so few would show their grid: once by way of a middle size)
            val field = Bitmap.createBitmap(px, sw, sh, Bitmap.Config.ARGB_8888)
            val mid = Bitmap.createScaledBitmap(field, w / 8, h / 8, true)
            c.drawBitmap(mid, null, RectF(0f, 0f, w.toFloat(), h.toFloat()), Paint(Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG))
        }
        // a grain, so so wide and slow a gradient never bands
        val rnd = java.util.Random(5)
        val g = Bitmap.createBitmap(IntArray(256 * 256) { val v = rnd.nextInt(256); Color.argb(7, v, v, v) }, 256, 256, Bitmap.Config.ARGB_8888)
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), Paint().apply { shader = android.graphics.BitmapShader(g, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT) })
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

    // ---- On Home ----

    /** The album's picture on Home for the profile there now, or null (none, or a picture of another kind). */
    fun worn(context: Context): String? {
        val profile = HomeProfiles.get(context).active()
        val path = profile.background ?: return null
        val said = prefs(context).getString("wall:${profile.id}", null) ?: return null
        return said.substringBefore('|').takeIf { said.substringAfter('|') == path }
    }

    /** Home's profile [profile] wears [path] again, a picture kept in a look: the album's [photo] when it is one of its own. */
    fun wornAgain(context: Context, profile: String, photo: String?, path: String) {
        prefs(context).edit().apply { if (photo == null) remove("wall:$profile") else putString("wall:$profile", "$photo|$path").putLong("wall_day:$profile", today()) }.apply()
    }

    /** The one just put on, before Home has taken it up. */
    fun lastWorn(context: Context): String? = prefs(context).getString("wall:${HomeProfiles.get(context).active().id}", null)?.substringBefore('|')

    /** [file], a picture put back on Home by who took it down, is the album's [id] again (null: not one of its). */
    fun noted(context: Context, profile: String, id: String?, file: String) {
        prefs(context).edit().apply { if (id == null) remove("wall:$profile") else putString("wall:$profile", "$id|$file") }.apply()
    }

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    // (a worker of its own: a picture made for Home takes a second or so, and one put back in the album
    // stood in line behind it with nothing said, critic round 27)
    private val maker = java.util.concurrent.Executors.newSingleThreadExecutor { r -> Thread(r, "album-home").apply { isDaemon = true; priority = Thread.NORM_PRIORITY - 1 } }
    fun making(work: () -> Unit) { maker.execute { runCatching(work).onFailure { android.util.Log.w("Album", "Home's picture failed", it) } } }

    /** [photo] made into Home's picture and put on for the profile there now. Not for the main thread. */
    fun wear(context: Context, photo: Photo): Boolean {
        val app = context.applicationContext
        val at = android.os.SystemClock.uptimeMillis()
        val whole = runCatching { compose(photo) { p, w, h -> AlbumRead.picture(p, w, h, shown = false) } }.getOrNull() ?: return false
        val profiles = HomeProfiles.get(app)
        val file = profiles.newFile("background")
        val ok = runCatching { file.outputStream().use { whole.compress(Bitmap.CompressFormat.JPEG, 96, it) } }.getOrDefault(false)
        whole.recycle()
        if (!ok) { file.delete(); return false }
        val id = profiles.active().id
        prefs(app).edit().putString("wall:$id", "${photo.id}|${file.absolutePath}").putLong("wall_day:$id", today()).apply()
        android.os.Handler(android.os.Looper.getMainLooper()).post { profiles.edit(id) { it.copy(background = file.absolutePath) } }
        android.util.Log.i("Album", "on Home: ${photo.w}x${photo.h}, ${if (fills(photo)) "the whole screen" else "at its real size"}, ${android.os.SystemClock.uptimeMillis() - at} ms")
        return true
    }

    /** Home's own wallpaper again. */
    fun takeDown(context: Context) {
        val profiles = HomeProfiles.get(context)
        val id = profiles.active().id
        prefs(context).edit().remove("wall:$id").apply()
        profiles.edit(id) { it.copy(background = null) }
        AlbumStore.set(context) { it.copy(daily = false) }
        android.util.Log.i("Album", "taken down from Home")
    }

    private fun today() = java.util.Calendar.getInstance().let { it.get(java.util.Calendar.YEAR) * 1000L + it.get(java.util.Calendar.DAY_OF_YEAR) }

    /** A new picture for a new day, where that was asked for: one that fills the screen if the album has any. */
    fun daily(context: Context) {
        val p = prefs(context)
        if (!p.getBoolean("daily", false) || p.getLong("wall_day:${HomeProfiles.get(context).active().id}", 0L) == today()) return
        making {
            if (worn(context) != null) another(context)
        }
    }

    fun changesDaily(context: Context): Boolean = prefs(context).getBoolean("daily", false)

    /** Another picture of the album on Home; false when there is none to take. */
    fun another(context: Context): Boolean {
        val photos = AlbumStore.load(context)
        val now = worn(context)
        val others = photos.filter { it.id != now }
        val best = others.filter { fills(it) }.ifEmpty { others }
        val day = best.filter { AlbumDeck.yearsAgo(it.taken, System.currentTimeMillis()) != null }.ifEmpty { best }
        return day.randomOrNull()?.let { wear(context, it) } ?: false
    }
}
