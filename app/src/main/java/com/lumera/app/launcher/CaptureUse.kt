package com.lumera.app.launcher

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.media.ExifInterface
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import com.lumera.app.album.AlbumRead
import com.lumera.app.album.AlbumStore
import com.lumera.app.album.AlbumWallpaper
import com.lumera.app.os.GameFaces
import com.lumera.app.overlay.GameCapture
import java.io.File
import kotlin.math.min

/**
 * Neon Tokyo OS: what a screen kept from a game can become. Home's own picture, one of the album's
 * (its screensaver, Home's daily picture), or the picture its game stands in everywhere. Each is one
 * press and one press back; the capture itself is never changed. An old console's picture is kept
 * without the black at its sides, and drawn up only by whole pixels, so it stays as sharp as it was.
 */
internal object CaptureUse {
    private const val TAG = "CaptureUse"
    private const val PREFS = "neon_captures"

    /** Bumped at each change, for what shows what a capture is used for. */
    var changed by mutableIntStateOf(0)
        private set

    private val main by lazy { android.os.Handler(android.os.Looper.getMainLooper()) }
    private fun tell() = main.post { changed++ }
    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private fun dir(context: Context) = File(context.applicationContext.filesDir, "capture_use").apply { mkdirs() }

    // ---- Asked for, and shown so at the press ----

    /** [on]: what is so once it is; [ask]: what OK does before that (the rows beside a capture were nouns among verbs; whole-OS round 64). */
    enum class Use(val key: String, val on: String, val ask: String) { Home("home", "On Home", "Put on Home"), Face("face", "The game\u2019s picture", "Use for the game"), Album("album", "In the album", "Add to the album") }

    /** What was just asked for and is still being done: shown as done (main thread only). */
    private val asked = androidx.compose.runtime.mutableStateMapOf<String, Boolean>()
    private val worker = java.util.concurrent.Executors.newSingleThreadExecutor { r -> Thread(r, "capture-use").apply { isDaemon = true; priority = Thread.NORM_PRIORITY - 1 } }

    /** Behind, one after another: two asked for quickly end as the last one. */
    fun behind(work: () -> Unit) = worker.execute(work)

    fun used(context: Context, use: Use, c: GameCapture.Capture): Boolean {
        changed
        asked["${use.key}|${c.uri}"]?.let { return it }
        // (another one just asked for is what stands on Home, or what its game wears, from now on)
        if (use != Use.Album && asked.any { (k, on) -> on && k.startsWith("${use.key}|") }) return false
        return when (use) { Use.Home -> onHome(context, c); Use.Face -> isFace(context, c); Use.Album -> inAlbum(context, c) }
    }

    /** Asked for with a press: shown so at once, done behind, put back and said if it could not be. */
    fun ask(context: Context, use: Use, c: GameCapture.Capture, on: Boolean) {
        val app = context.applicationContext
        val key = "${use.key}|${c.uri}"
        asked[key] = on
        worker.execute {
            val ok = runCatching {
                when (use) {
                    Use.Home -> if (on) toHome(app, c) else { offHome(app); true }
                    Use.Face -> if (on) toFace(app, c) else { GameFaces.giveBack(app, titleOf(c), GameFaces.Slot.Picture); true }
                    Use.Album -> if (on) toAlbum(app, c) else { outOfAlbum(app, c); true }
                }
            }.onFailure { Log.w(TAG, "$key: ${it.message}") }.getOrDefault(false)
            main.post {
                if (asked[key] == on) asked.remove(key)
                changed++
                if (!ok) com.lumera.app.os.OsNote.say(app, when (use) {
                    Use.Home -> "Couldn\u2019t put it on Home"
                    Use.Face -> "Couldn\u2019t use it for ${c.game}"
                    Use.Album -> "Couldn\u2019t add it to the album"
                })
            }
        }
    }

    // ---- New since last looked at ----

    /** When the newest one was that has been seen on the Games tab; 0 before the first look. */
    fun seenAt(context: Context): Long = prefs(context).getLong("seen_at", 0L)
    fun seen(context: Context, at: Long) { if (at > seenAt(context)) prefs(context).edit().putLong("seen_at", at).apply() }

    // ---- On Home ----

    /** Whether [c] is the picture behind Home for the profile there now. */
    fun onHome(context: Context, c: GameCapture.Capture): Boolean {
        val p = HomeProfiles.get(context).active()
        val path = p.background ?: return false
        return prefs(context).getString("home:${p.id}", null) == "${c.uri}|$path"
    }

    /** [c] behind Home; what was there is kept for [offHome]. Not for the main thread. */
    fun toHome(context: Context, c: GameCapture.Capture): Boolean {
        val profiles = HomeProfiles.get(context)
        val before = profiles.active()
        val file = File(dir(context), "home.jpg")
        if (!make(context, c, file, wholePixels = isClassic(c.game))) return false
        // (already one of ours there: what was before the first of them is what comes back)
        val ours = prefs(context).getString("home:${before.id}", null)?.substringAfter('|') == before.background && before.background != null
        // (no room to keep what stands there: then it stays, rather than being lost)
        if (!ours && !keepBefore(context, before)) { file.delete(); return false }
        val photo = AlbumRead.look("capture", file, System.currentTimeMillis()) ?: return false
        if (!AlbumWallpaper.wear(context, photo)) return false
        file.delete()
        // (the profile takes it up on the main thread: noted there, once it has)
        main.post {
            AlbumWallpaper.noted(context, before.id, null, "")
            profiles.active().background?.let { prefs(context).edit().putString("home:${before.id}", "${c.uri}|$it").apply() }
            changed++
        }
        Log.i(TAG, "on Home: ${c.game}")
        return true
    }

    /**
     * One of the album's pictures behind Home, hung there from a phone: what was there comes back with
     * [offHome], as after a capture. Not for the main thread.
     */
    fun albumToHome(context: Context, photo: com.lumera.app.album.Photo): Boolean {
        val profiles = HomeProfiles.get(context)
        val before = profiles.active()
        val ours = before.background != null && prefs(context).getString("home:${before.id}", null)?.substringAfter('|') == before.background
        if (!ours && !keepBefore(context, before)) return false
        if (!AlbumWallpaper.wear(context, photo)) return false
        main.post {
            profiles.profiles.value.firstOrNull { it.id == before.id }?.background?.let { prefs(context).edit().putString("home:${before.id}", "$FROM_PHONE|$it").apply() }
            changed++
        }
        return true
    }

    /** Whether what stands behind Home now was hung there from a phone. */
    fun hungFromPhone(context: Context): Boolean {
        val p = HomeProfiles.get(context).active()
        return p.background != null && prefs(context).getString("home:${p.id}", null) == "$FROM_PHONE|${p.background}"
    }
    private const val FROM_PHONE = "phone"

    private fun keepBefore(context: Context, p: HomeProfile): Boolean {
        val now = p.background?.let(::File)?.takeIf { it.length() > 0L }
        // (whole and aside first, so neither it nor the one kept before is lost to a full box)
        val aside = File(dir(context), "aside-${p.id}")
        if (now != null && !runCatching { now.copyTo(aside, overwrite = true).length() == now.length() }.getOrDefault(false)) { aside.delete(); return false }
        dir(context).listFiles { f -> f.name.startsWith("before-${p.id}.") }?.forEach { it.delete() }
        val album = AlbumWallpaper.worn(context)
        prefs(context).edit().apply { if (album == null) remove("album:${p.id}") else putString("album:${p.id}", album) }.apply()
        return now == null || aside.renameTo(File(dir(context), "before-${p.id}.${now.extension}"))
    }

    /** Home as it was before a capture was put there. Not for the main thread. */
    fun offHome(context: Context) {
        val profiles = HomeProfiles.get(context)
        val id = profiles.active().id
        val was = dir(context).listFiles { f -> f.name.startsWith("before-$id.") }?.firstOrNull()?.takeIf { it.length() > 0L }
        val back = was?.let { w -> profiles.newFile("background", w.extension).also { w.copyTo(it, overwrite = true) } }
        if (back != null) AlbumWallpaper.noted(context, id, prefs(context).getString("album:$id", null), back.absolutePath)
        prefs(context).edit().remove("home:$id").remove("album:$id").apply()
        main.post { profiles.edit(id) { it.copy(background = back?.absolutePath) }; changed++ }
        was?.delete()
        Log.i(TAG, "off Home${if (back != null) ", what was there is back" else ""}")
    }

    // ---- In the album ----

    /** Whether [c] is in the album (once the album has been read). */
    fun inAlbum(context: Context, c: GameCapture.Capture): Boolean {
        val id = prefs(context).getString("photo:${c.uri}", null) ?: return false
        return AlbumStore.photos.value.any { it.id == id }
    }

    /** [c] in the album, taken when it was kept. Not for the main thread. */
    fun toAlbum(context: Context, c: GameCapture.Capture): Boolean {
        if (c.clip) return false
        AlbumStore.load(context)
        val part = AlbumStore.partial(context)
        if (!make(context, c, part, wholePixels = isClassic(c.game))) { part.delete(); return false }
        // (the album goes by when a picture was taken: a screen kept has no camera to say it)
        runCatching {
            val at = java.text.SimpleDateFormat("yyyy:MM:dd HH:mm:ss", java.util.Locale.ROOT).format(java.util.Date(c.at))
            ExifInterface(part.path).apply { setAttribute(ExifInterface.TAG_DATETIME_ORIGINAL, at); setAttribute(ExifInterface.TAG_DATETIME, at); saveAttributes() }
        }
        val id = when (val said = AlbumStore.add(context, part, "${c.game}.jpg")) {
            is AlbumStore.Added.In -> said.photo.id
            is AlbumStore.Added.Twice -> said.photo.id
            else -> null
        } ?: return false
        prefs(context).edit().putString("photo:${c.uri}", id).apply()
        Log.i(TAG, "in the album: ${c.game}")
        tell()
        return true
    }

    /** The album's photo that [c] became, by its id, or null. */
    fun photoOf(context: Context, c: GameCapture.Capture): String? = prefs(context).getString("photo:${c.uri}", null)

    fun outOfAlbum(context: Context, c: GameCapture.Capture) {
        val id = prefs(context).getString("photo:${c.uri}", null) ?: return
        AlbumStore.photos.value.firstOrNull { it.id == id }?.let { AlbumStore.remove(context, it) }
        prefs(context).edit().remove("photo:${c.uri}").apply()
        Log.i(TAG, "out of the album: ${c.game}")
        tell()
    }

    /** New ones go into the album by themselves, where that was asked for on the captures' wall. */
    fun keepsNew(context: Context): Boolean = prefs(context).getBoolean("new_in_album", false)
    fun setKeepsNew(context: Context, on: Boolean) {
        prefs(context).edit().putBoolean("new_in_album", on).apply()
        Log.i(TAG, "new ones in the album: $on")
        changed++
    }

    /** Just kept from a game (on the capture's own worker). */
    fun newOne(context: Context, c: GameCapture.Capture) {
        LastKept.newOne(context, c)
        if (keepsNew(context)) toAlbum(context, c)
    }

    // ---- Its game's picture ----

    /** The name of the game [c] is of, as the box's lists have it. */
    private fun titleOf(c: GameCapture.Capture): String = gameNamed(c.game)?.title ?: c.game

    fun isFace(context: Context, c: GameCapture.Capture): Boolean = GameFaces.from(context, titleOf(c), GameFaces.Slot.Picture) == c.uri.toString()

    /** [c] as the picture its game stands in: its channel, the game view, its card. Not for the main thread. */
    fun toFace(context: Context, c: GameCapture.Capture, game: String = titleOf(c), lent: Boolean = true): Boolean {
        val whole = picture(context, c) ?: return false
        // (an old console's drawn among pictures of a few hundred pixels, a PC game's over the whole screen)
        val most = if (isClassic(game)) 1280 to 720 else 2560 to 1440
        val k = min(1f, min(most.first / whole.width.toFloat(), most.second / whole.height.toFloat()))
        val pic = if (k >= 1f) whole else Bitmap.createScaledBitmap(whole, (whole.width * k).toInt(), (whole.height * k).toInt(), true)
        return GameFaces.put(context, game, GameFaces.Slot.Picture, pic, c.uri.toString(), lent).also { tell() }
    }

    // ---- The picture itself ----

    /** Whether [game] is one of the classic consoles' (its pixels are few and square). */
    fun isClassic(game: String): Boolean = gameNamed(game)?.classic != null

    /** [c] whole, at its own size, without black at its sides. Not for the main thread. */
    fun picture(context: Context, c: GameCapture.Capture): Bitmap? {
        val whole = decode(context, c) ?: return null
        return trimmed(whole)
    }

    private fun decode(context: Context, c: GameCapture.Capture): Bitmap? = runCatching {
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, c.uri)) { d, _, _ -> d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE }
    }.onFailure { Log.w(TAG, "couldn't read it: ${it.message}") }.getOrNull()

    /** [whole] without black at two facing sides; itself where there is none. */
    fun trimmed(whole: Bitmap): Bitmap {
        val box = lit(whole.width, whole.height, whole::getPixel)
        return if (box[2] == whole.width && box[3] == whole.height) whole else Bitmap.createBitmap(whole, box[0], box[1], box[2], box[3])
    }

    /** [c] written to [to]: the very file where nothing needs taking off, else its picture anew. */
    private fun make(context: Context, c: GameCapture.Capture, to: File, wholePixels: Boolean): Boolean = runCatching {
        val whole = decode(context, c) ?: return false
        val pic = trimmed(whole)
        // (the very file, not a copy of a copy)
        if (pic === whole && (!wholePixels || wholeTimes(pic.width, pic.height) == 1))
            return context.contentResolver.openInputStream(c.uri)?.use { s -> to.outputStream().use { s.copyTo(it) } > 0L } ?: false
        val times = if (wholePixels) wholeTimes(pic.width, pic.height) else 1
        val out = if (times > 1) Bitmap.createScaledBitmap(pic, pic.width * times, pic.height * times, false) else pic
        to.outputStream().use { out.compress(Bitmap.CompressFormat.JPEG, 95, it) } && to.length() > 0L
    }.onFailure { Log.w(TAG, "not made: ${it.message}") }.getOrDefault(false)

    /** How many times larger a picture of [w] x [h] can stand on a 4K screen in whole pixels. */
    internal fun wholeTimes(w: Int, h: Int): Int = min(3840 / w.coerceAtLeast(1), 2160 / h.coerceAtLeast(1)).coerceIn(1, 8)

    /**
     * Where in a [w] x [h] picture anything is lit, as x, y, width, height: black left at two facing
     * sides alike (an old console's picture on a wide screen) is outside it. Black at one side only,
     * or a little of it, is the game's own.
     */
    internal fun lit(w: Int, h: Int, at: (Int, Int) -> Int): IntArray {
        fun dark(c: Int) = ((c shr 16) and 255) + ((c shr 8) and 255) + (c and 255) <= 18
        val n = 48
        fun column(x: Int) = (0 until n).all { dark(at(x, (h - 1) * it / (n - 1))) }
        fun row(y: Int) = (0 until n).all { dark(at((w - 1) * it / (n - 1), y)) }
        fun pair(size: Int, isDark: (Int) -> Boolean): Pair<Int, Int> {
            val most = (size * 0.4f).toInt()
            var a = 0
            while (a < most && isDark(a)) a++
            var b = 0
            while (b < most && isDark(size - 1 - b)) b++
            val even = kotlin.math.abs(a - b) <= size * 0.02f
            return if (a < most && b < most && even && min(a, b) >= size * 0.04f) a to b else 0 to 0
        }
        val (l, r) = pair(w, ::column)
        val (t, b) = pair(h, ::row)
        return intArrayOf(l, t, w - l - r, h - t - b)
    }
}
