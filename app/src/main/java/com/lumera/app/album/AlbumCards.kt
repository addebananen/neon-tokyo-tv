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

/** The small pictures on the album's cards: each view as it really is with this album, played a moment from the small pictures and stopped. */
internal object AlbumCards {
    const val W = 656
    const val H = 369
    private val cache = object : LruCache<String, Bitmap>(24 * 1024) { override fun sizeOf(key: String, value: Bitmap) = value.byteCount / 1024 }

    /** What of the album a card shows: with another picture in it, it is another card. */
    private fun key(view: AlbumView, photos: List<Photo>) = "${view.key}-${photos.size}-${Integer.toHexString(photos.take(40).fold(7) { a, p -> a * 31 + p.id.hashCode() })}"

    fun ready(view: AlbumView, photos: List<Photo>): Bitmap? = cache.get(key(view, photos))

    /** Another picture kept in small beside the cards, by its file. */
    fun small(path: String): Bitmap? = cache.get(path)
    fun keep(path: String, small: Bitmap) { cache.put(path, small) }

    /** Not for the main thread. */
    fun card(context: Context, view: AlbumView, photos: List<Photo>): Bitmap? {
        if (photos.isEmpty()) return null
        val k = key(view, photos)
        cache.get(k)?.let { return it }
        val folder = File(context.cacheDir, "album_cards").apply { mkdirs() }
        val file = File(folder, "$k-3.jpg")
        val kept = android.graphics.BitmapFactory.decodeFile(file.path)
        if (kept != null) { cache.put(k, kept); return kept }
        val medium = runCatching { ResourcesCompat.getFont(context, R.font.outfit_medium) }.getOrNull() ?: Typeface.DEFAULT
        val regular = runCatching { ResourcesCompat.getFont(context, R.font.outfit_regular) }.getOrNull() ?: Typeface.DEFAULT
        val month = SimpleDateFormat("MMMM yyyy", Locale.ENGLISH)
        val made = runCatching {
            // (the album in small: each picture with as many of the card's pixels as it has of the screen's)
            val small = photos.take(40).map { it.kept(AlbumStore.thumb(context, it), W / 3840f) }
            draw(view, small, medium, regular, osClock(context) to osDate(System.currentTimeMillis())) { month.format(Date(it)) }
        }.onFailure { android.util.Log.w("Album", "no card for ${view.key}", it) }.getOrNull() ?: return null
        folder.listFiles { f -> f.name.startsWith("${view.key}-") }?.forEach { it.delete() }
        runCatching { file.outputStream().use { made.compress(Bitmap.CompressFormat.JPEG, 92, it) } }
        cache.put(k, made)
        return made
    }

    fun draw(view: AlbumView, small: List<Photo>, medium: Typeface, regular: Typeface, clock: Pair<String, String>, month: (Long) -> String): Bitmap {
        if (view == AlbumView.Mix) {
            // Three of the views side by side, each through a slanted pane
            val three = listOf(AlbumView.Lanterns, AlbumView.Mosaic, AlbumView.Gallery, AlbumView.Full).filter { it.least <= small.size }.take(3)
            val b = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
            val c = Canvas(b)
            val pane = W.toFloat() / three.size
            val lean = if (three.size > 1) H * 0.12f else 0f
            three.forEachIndexed { i, v ->
                val one = draw(v, small, medium, regular, clock, month)
                val p = android.graphics.Path().apply {
                    val l = if (i == 0) -lean * 2 else pane * i + 2.5f
                    val r = if (i == three.size - 1) W + lean * 2 else pane * (i + 1) - 2.5f
                    moveTo(l + lean, 0f); lineTo(r + lean, 0f); lineTo(r - lean, H.toFloat()); lineTo(l - lean, H.toFloat()); close()
                }
                c.save()
                c.clipPath(p)
                // (its middle brought under its pane)
                c.drawBitmap(one, (pane * (i + 0.5f) - W / 2f) * 0.62f, 0f, null)
                c.restore()
                one.recycle()
            }
            return b
        }
        val rnd = java.util.Random(small.size * 31L + view.ordinal)
        val stage = AlbumStage(
            W, H, AlbumDeck(small, AlbumOrder.Moments, System.currentTimeMillis(), rnd), AlbumLoader({ it.run() }) { p, w, h -> AlbumRead.picture(p, w, h, shown = false) },
            // (no clock: the card is kept for days and would tell the hour it was made)
            AlbumLook(clock = false, dates = false), medium, regular, rnd, { clock }, month
        )
        val show = AlbumShow(stage, if (view == AlbumView.Mix) AlbumView.Full else view)
        var t = 0f
        val until = if (view == AlbumView.Prints) 26f else 5f
        while (t < until) { show.step(0.05f); t += 0.05f }
        val b = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        show.draw(Canvas(b))
        show.leave()
        return b
    }
}
