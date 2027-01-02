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
    private val cache = object : LruCache<String, Bitmap>(24 * 1024) { override fun sizeOf(key: String, value: Bitmap) = value.byteCount / 1024 }.let(com.lumera.app.os.OsMemory::keep)

    /** What of the album a card shows: with another picture in it, it is another card. */
    // (what On This Day says of them is true today alone)
    private fun key(view: AlbumView, photos: List<Photo>) = "${view.key}-${if (view == AlbumView.Day) "${java.util.Calendar.getInstance().get(java.util.Calendar.DAY_OF_YEAR)}-" else ""}${photos.size}-${Integer.toHexString(shown(view, photos).fold(7) { a, p -> a * 31 + p.id.hashCode() })}" + AlbumStore.setup.value.let { s -> (if (view in COLLAGES) "-${s.many.key}" else "") + (if (view == AlbumView.Gallery) "-${s.frames.key}" else "") }

    /** What "How many at once" is seen in. */
    val COLLAGES = setOf(AlbumView.Mosaic, AlbumView.Gallery, AlbumView.Prints, AlbumView.Sheet, AlbumView.Rivers, AlbumView.Lanterns)

    /** The pictures the card is made of: for these days in other years theirs first, so it is another card tomorrow if they are others. */
    private fun shown(view: AlbumView, photos: List<Photo>) =
        if (view == AlbumView.Day) AlbumDeck.thisDay(photos, System.currentTimeMillis()).flatMap { it.photos.take(3) }.takeLast(40)
        // (one that fills the screen: a small one in the middle of a blue card told of a view of small pictures)
        else if (view == AlbumView.Full) (photos.filter { AlbumWallpaper.fills(it) && !it.upright }.sortedByDescending { it.heads?.let { f -> if (f.size in 3..9) 1 else 0 } ?: 0 }.take(1)).ifEmpty { photos.take(1) }
        // (each from a part of the album of its own, as far as it goes round: the same dinner was on five of them)
        else if (photos.size > view.least * 2 && view != AlbumView.Rivers) (photos.size * (view.ordinal * 3 % 8) / 8).let { from -> photos.drop(from) + photos.take(from) }.take(max(if (view == AlbumView.Sheet) 30 else 14, view.least + 4)) else photos.take(40)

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
        val file = File(folder, if (large) "large-$k-11.jpg" else "$k-11.jpg")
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
            // Four of them side by side, each as it really is with this album, cut aslant
            val four = listOf(AlbumView.Full, AlbumView.Mosaic, AlbumView.Gallery, AlbumView.Lanterns).filter { small.size >= it.least }
            val wide = small.firstOrNull { it.w >= w * 0.99f && it.h >= h * 0.99f && !it.upright }
            val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val c = Canvas(b)
            c.drawColor(0xFF05070C.toInt())
            val paint = android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG)
            val one = w / four.size.toFloat()
            val slant = if (four.size > 1) h * 0.10f else 0f
            val cut = android.graphics.Path()
            four.forEachIndexed { i, v ->
                // (each begins at another picture, and the part shown is the middle of it, or what its first picture is of)
                val from = i * small.size / four.size
                val of = small.drop(from) + small.take(from)
                val whole = draw(v, if (v == AlbumView.Full) listOf(wide ?: of.first()) else of, medium, regular, clock, w, look, month)
                val x0 = one * i
                val x1 = one * (i + 1)
                val g = 2f * s
                cut.rewind()
                cut.moveTo(if (i == 0) 0f else x0 + slant + g, 0f); cut.lineTo(if (i == four.size - 1) w.toFloat() else x1 + slant - g, 0f)
                cut.lineTo(if (i == four.size - 1) w.toFloat() else x1 - slant - g, h.toFloat()); cut.lineTo(if (i == 0) 0f else x0 - slant + g, h.toFloat()); cut.close()
                val middle = if (v == AlbumView.Full) (wide?.fx ?: 0.5f) else if (v == AlbumView.Lanterns) 0.3f else 0.5f
                val reach = one / 2 + slant
                c.save()
                c.clipPath(cut)
                c.drawBitmap(whole, (x0 + x1) / 2 - (middle * w).coerceIn(reach, w - reach), 0f, paint)
                c.restore()
                whole.recycle()
            }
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
        val until = if (view == AlbumView.Prints) 26f else if (view == AlbumView.Sheet) 3.9f else 5f
        // (and not while one is fading: it stayed a grey ghost on the card)
        while (t < until || (t < until + 8f && !show.calm && view != AlbumView.Sheet)) { show.step(0.05f); t += 0.05f }
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        show.draw(Canvas(b))
        show.leave()
        return b
    }
}
