package com.lumera.app.album

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Typeface
import android.util.LruCache
import androidx.core.content.res.ResourcesCompat
import com.lumera.app.R
import com.lumera.app.os.osClock
import com.lumera.app.os.osDate
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.max

/** The small pictures on the album's cards: each view as it really is with this album, played a moment from the small pictures and stopped. */
internal object AlbumCards {
    // (a card in focus on the 4K panel, pixel for pixel)
    const val W = 784
    const val H = 441
    /** And the large picture beside the theme picker's cards. */
    const val LARGE = 1112
    private val cache = object : LruCache<String, Bitmap>(24 * 1024) { override fun sizeOf(key: String, value: Bitmap) = value.byteCount / 1024 }

    /** What of the album a card shows: with another picture in it, it is another card. */
    private fun key(view: AlbumView, photos: List<Photo>) = "${view.key}-${photos.size}-${Integer.toHexString(shown(view, photos).fold(7) { a, p -> a * 31 + p.id.hashCode() })}" + AlbumStore.setup.value.let { s -> (if (view in COLLAGES) "-${s.many.key}" else "") + (if (view == AlbumView.Gallery) "-${s.frames.key}" else "") }

    /** What "How many at once" is seen in. */
    val COLLAGES = setOf(AlbumView.Mosaic, AlbumView.Gallery, AlbumView.Prints, AlbumView.Rivers, AlbumView.Lanterns)

    /** The pictures the card is made of: for these days in other years theirs first, so it is another card tomorrow if they are others. */
    private fun shown(view: AlbumView, photos: List<Photo>) =
        if (view == AlbumView.Day) AlbumDeck.thisDay(photos, System.currentTimeMillis()).flatMap { it.photos.take(3) }.takeLast(40)
        // (one that fills the screen: a small one in the middle of a blue card told of a view of small pictures)
        else if (view == AlbumView.Full) (photos.filter { AlbumWallpaper.fills(it) && !it.upright }.sortedByDescending { it.heads?.let { f -> if (f.size in 3..9) 1 else 0 } ?: 0 }.take(1)).ifEmpty { photos.take(1) }
        // (each from a part of the album of its own, as far as it goes round: the same dinner was on five of them)
        else if (photos.size > view.least * 2 && view != AlbumView.Rivers) (photos.size * (view.ordinal * 3 % 8) / 8).let { from -> photos.drop(from) + photos.take(from) }.take(max(14, view.least + 4)) else photos.take(40)

    fun ready(view: AlbumView, photos: List<Photo>): Bitmap? = cache.get(key(view, photos))

    /** Another picture kept in small beside the cards, by its file. */
    fun small(path: String): Bitmap? = cache.get(path)
    fun keep(path: String, small: Bitmap) { cache.put(path, small) }

    /** Not for the main thread. [large]: [LARGE] across, of the pictures themselves, and not kept in memory. */
    fun card(context: Context, view: AlbumView, photos: List<Photo>, large: Boolean = false): Bitmap? {
        if (photos.isEmpty()) return null
        val k = key(view, photos)
        if (!large) cache.get(k)?.let { return it }
        val folder = File(context.cacheDir, "album_cards").apply { mkdirs() }
        val file = File(folder, if (large) "large-$k-9.jpg" else "$k-9.jpg")
        val kept = android.graphics.BitmapFactory.decodeFile(file.path)
        if (kept != null) { if (!large) cache.put(k, kept); return kept }
        val medium = runCatching { ResourcesCompat.getFont(context, R.font.outfit_medium) }.getOrNull() ?: Typeface.DEFAULT
        val regular = runCatching { ResourcesCompat.getFont(context, R.font.outfit_regular) }.getOrNull() ?: Typeface.DEFAULT
        val month = SimpleDateFormat("MMMM yyyy", Locale.ENGLISH)
        val made = runCatching {
            // (the album in small: each picture with as many of the card's pixels as it has of the screen's)
            val small = shown(view, photos).ifEmpty { photos.take(40) }.map { if (large) it.kept(it.file, LARGE / 3840f) else it.kept(AlbumStore.thumb(context, it), W / 3840f) }
            draw(view, small, medium, regular, osClock(context) to osDate(System.currentTimeMillis()), if (large) LARGE else W, AlbumStore.setup.value.let { AlbumLook(clock = false, dates = false, many = it.many.k, frames = it.frames) }) { month.format(Date(it)) }
        }.onFailure { android.util.Log.w("Album", "no card for ${view.key}", it) }.getOrNull() ?: return null
        folder.listFiles { f -> f.name.startsWith(if (large) "large-${view.key}-" else "${view.key}-") }?.forEach { it.delete() }
        runCatching { file.outputStream().use { made.compress(Bitmap.CompressFormat.JPEG, 92, it) } }
        if (!large) cache.put(k, made)
        return made
    }

    fun draw(view: AlbumView, small: List<Photo>, medium: Typeface, regular: Typeface, clock: Pair<String, String>, w: Int = W, look: AlbumLook = AlbumLook(clock = false, dates = false), month: (Long) -> String): Bitmap {
        val h = (w * 9f / 16f + 0.5f).toInt()
        val s = w / 656f
        if (view == AlbumView.Mix) {
            // Three of them, a view each: over the whole screen, framed on the wall, a print on the table
            val all = small.filter { it.aspect in 1.25f..1.9f }.ifEmpty { small }
            var p = all.first()
            val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val c = Canvas(b)
            val stage = AlbumStage(w, h, AlbumDeck(small, AlbumOrder.Moments, 0L), AlbumLoader({ it.run() }) { _, _, _ -> null }, AlbumLook(clock = false, dates = false), medium, regular, java.util.Random(1), { clock }, month)
            fun read(wide: Float) = AlbumRead.picture(p, wide.toInt().coerceAtLeast(1), (wide / p.aspect).toInt().coerceAtLeast(1), shown = false)
            val paint = android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG or android.graphics.Paint.ANTI_ALIAS_FLAG)
            c.drawColor(AlbumStage.shade(p.tone, 0.3f))
            read(maxOf(w.toFloat(), h * p.aspect))?.let { c.drawBitmap(it, (w - it.width) / 2f, (h - it.height) * 0.4f, paint); it.recycle() }
            // (the wall and the table come up out of its right half)
            paint.shader = android.graphics.LinearGradient(w * 0.30f, 0f, w * 0.52f, 0f, 0x0014161D, 0xFF14161D.toInt(), android.graphics.Shader.TileMode.CLAMP)
            c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)
            paint.shader = null
            fun stands(cx: Float, cy: Float, wide: Float, lean: Float, frame: Float, mat: Float) {
                val tall = wide / p.aspect
                val r = android.graphics.RectF(-wide / 2 - frame - mat, -tall / 2 - frame - mat, wide / 2 + frame + mat, tall / 2 + frame + mat)
                c.save(); c.translate(w * cx, h * cy); c.rotate(lean)
                stage.shadow(c, r, 34f * s, 0f, 9f * s, 0.7f)
                if (frame > 0f) { paint.color = 0xFF14151A.toInt(); c.drawRect(r, paint); r.inset(frame, frame) }
                paint.color = 0xFFF4F1EA.toInt(); c.drawRect(r, paint)
                read(wide)?.let { c.drawBitmap(it, null, android.graphics.RectF(-wide / 2, -tall / 2, wide / 2, tall / 2), paint); it.recycle() }
                c.restore()
            }
            p = all.getOrElse(1) { p }
            stands(0.63f, 0.34f, w * 0.26f, 0f, 4f * s, 13f * s)
            p = all.getOrElse(2) { p }
            stands(0.80f, 0.68f, w * 0.25f, 7f, 0f, 7f * s)
            return b
        }
        val rnd = java.util.Random(small.size * 31L + view.ordinal)
        val stage = AlbumStage(
            w, h, AlbumDeck(small, AlbumOrder.Moments, System.currentTimeMillis(), rnd), AlbumLoader({ it.run() }) { p, pw, ph -> AlbumRead.picture(p, pw, ph, shown = false) },
            // (no clock: the card is kept for days and would tell the hour it was made)
            look, medium, regular, rnd, { clock }, month
        )
        val show = AlbumShow(stage, view)
        var t = 0f
        val until = if (view == AlbumView.Prints) 26f else 5f
        // (and not while one is fading: it stayed a grey ghost on the card)
        while (t < until || (t < until + 8f && !show.calm)) { show.step(0.05f); t += 0.05f }
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        show.draw(Canvas(b))
        show.leave()
        return b
    }
}
