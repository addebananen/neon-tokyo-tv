package com.lumera.app.launcher

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.media.ExifInterface
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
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

    /** Whether what is behind Home at [path] is a screen hung lit in the dark ([onWall]): the evening doesn't dim it, its room is dark already. */
    fun litOnHome(context: Context, path: String): Boolean = prefs(context).getString("lit:${HomeProfiles.get(context).active().id}", null) == path

    /**
     * A game's cover made of [pic], one of its screens: whole across it, over its own colours melted. (Cut to a
     * cover's shape it was a slice of the middle; visual critic 16.) One already tall is only cut.
     */
    fun asCover(pic: Bitmap, tall: Int): Bitmap {
        if (pic.width / pic.height.toFloat() < 0.85f) return cut(pic, 2f / 3f, 0.5f, 0.5f, tall)
        val w = tall * 2 / 3
        val out = Bitmap.createBitmap(w, tall, Bitmap.Config.ARGB_8888)
        val c = android.graphics.Canvas(out)
        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG or android.graphics.Paint.FILTER_BITMAP_FLAG or android.graphics.Paint.DITHER_FLAG)
        val far = tall * 16f / 9f
        c.drawBitmap(melted(pic), null, android.graphics.RectF((w - far) / 2f, 0f, (w + far) / 2f, tall.toFloat()), paint)
        c.drawColor(0x59050A1A)
        val h = w * pic.height / pic.width.toFloat()
        val y = (tall - h) * 0.42f
        for (i in 8 downTo 1) { paint.color = (0x0E shl 24); c.drawRect(-1f, y - i * tall / 90f, w + 1f, y + h + i * tall / 90f, paint) }
        paint.color = -0x1000000
        c.drawBitmap(pic, null, android.graphics.RectF(0f, y, w.toFloat(), y + h), paint)
        return out
    }

    /** [c] behind Home; what was there is kept for [offHome]. Not for the main thread. */
    fun toHome(context: Context, c: GameCapture.Capture): Boolean {
        val profiles = HomeProfiles.get(context)
        val before = profiles.active()
        val file = File(dir(context), "home.jpg")
        val classic = isClassic(c.game)
        val small = picture(context, c)?.takeIf { classic || it.height < FILLS_FROM }
        // (an old console's few hundred lines behind all of Home were letters as tall as its tiles:
        // whole and sharp on the wall beside the clock instead; whole-OS round 65)
        val made = if (small == null) make(context, c, file, wholePixels = false)
        else runCatching { file.outputStream().use { onWall(small).compress(Bitmap.CompressFormat.JPEG, 95, it) } && file.length() > 0L }.onFailure { Log.w(TAG, "not hung: ${it.message}") }.getOrDefault(false)
        if (!made) return false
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
            profiles.active().background?.let { prefs(context).edit().putString("home:${before.id}", "${c.uri}|$it").putString("lit:${before.id}", if (small != null) it else null).apply() }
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
        val id = when (val said = AlbumStore.add(context, part, "${c.game}.jpg", from = c.game.takeIf { it != "Screen" })) {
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
        return trimmed(whole, CaptureShapes.of(c))
    }

    private fun decode(context: Context, c: GameCapture.Capture): Bitmap? = runCatching {
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, c.uri)) { d, _, _ -> d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE }
    }.onFailure { Log.w(TAG, "couldn't read it: ${it.message}") }.getOrNull()

    /**
     * [whole] without black at two facing sides; itself where there is none. Where its own dark runs into
     * it, the sides its game's pictures have ([known]), if they are black in this one too.
     */
    fun trimmed(whole: Bitmap, known: CaptureShape? = null): Bitmap {
        var box = lit(whole.width, whole.height, whole::getPixel)
        if (box[2] == whole.width && box[3] == whole.height && known != null && known.w < 0.96f && known.h > 0.99f) {
            val l = (known.x * whole.width).toInt()
            val w = (known.w * whole.width).toInt()
            fun black(x: Int) = (0 until 24).all { i -> whole.getPixel(x.coerceIn(0, whole.width - 1), (whole.height - 1) * i / 23).let { c -> ((c shr 16) and 255) + ((c shr 8) and 255) + (c and 255) <= 18 } }
            if (l > 4 && (0..6).all { i -> black((l - 3) * i / 6) && black(whole.width - 1 - (l - 3) * i / 6) }) box = intArrayOf(l, 0, w, whole.height)
        }
        return if (box[2] == whole.width && box[3] == whole.height) whole else Bitmap.createBitmap(whole, box[0], box[1], box[2], box[3])
    }

    /** [c] written to [to]: the very file where nothing needs taking off, else its picture anew. */
    private fun make(context: Context, c: GameCapture.Capture, to: File, wholePixels: Boolean): Boolean = runCatching {
        val whole = decode(context, c) ?: return false
        val pic = trimmed(whole, CaptureShapes.of(c))
        // (the very file, not a copy of a copy)
        if (pic === whole && (!wholePixels || wholeTimes(pic.width, pic.height) == 1))
            return context.contentResolver.openInputStream(c.uri)?.use { s -> to.outputStream().use { s.copyTo(it) } > 0L } ?: false
        val times = if (wholePixels) wholeTimes(pic.width, pic.height) else 1
        val out = if (times > 1) Bitmap.createScaledBitmap(pic, pic.width * times, pic.height * times, false) else pic
        to.outputStream().use { out.compress(Bitmap.CompressFormat.JPEG, 95, it) } && to.length() > 0L
    }.onFailure { Log.w(TAG, "not made: ${it.message}") }.getOrDefault(false)

    /** The lines a picture has at the least to fill Home; one with fewer hangs there whole ([onWall]). */
    private const val FILLS_FROM = 720

    /** Where on Home (3840 x 2160) such a picture hangs: right of the clock, over the rows. */
    private val HANGS = android.graphics.RectF(1920f, 342f, 3618f, 1074f)

    /**
     * Where a picture of [w] x [h] hangs there, and how many times its own size: whole pixels only,
     * or shrunk to fit where it is larger than the place (an old game kept from the TV's own 4K).
     */
    internal fun hangs(w: Int, h: Int, left: Float = HANGS.left, top: Float = HANGS.top, right: Float = HANGS.right, foot: Float = HANGS.bottom): FloatArray {
        val fits = min((right - left) / w.coerceAtLeast(1), (foot - top) / h.coerceAtLeast(1))
        val n = if (fits >= 1f) fits.toInt().toFloat() else fits
        val y = ((top + foot - h * n) / 2f).toInt().toFloat()
        // (on Home's own right margin)
        return floatArrayOf(right - w * n, y, right, y + h * n, n)
    }

    /**
     * Home's picture of [pic], a small one: itself, whole and in whole pixels, a screen lit in the dark
     * at the right, over the light it throws: its own colours, melted and dimmed.
     */
    private fun onWall(pic: Bitmap): Bitmap {
        val out = Bitmap.createBitmap(3840, 2160, Bitmap.Config.ARGB_8888)
        val c = android.graphics.Canvas(out)
        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG or android.graphics.Paint.FILTER_BITMAP_FLAG or android.graphics.Paint.DITHER_FLAG)
        c.drawBitmap(melted(pic), null, android.graphics.RectF(0f, 0f, 3840f, 2160f), paint)
        c.drawColor(0x8C050A1A.toInt())
        // (the clock and the rows stand in the darker part)
        paint.shader = android.graphics.LinearGradient(0f, 0f, 2500f, 0f, 0x8C050A1A.toInt(), 0x00050A1A, android.graphics.Shader.TileMode.CLAMP); c.drawRect(0f, 0f, 3840f, 2160f, paint)
        paint.shader = android.graphics.LinearGradient(0f, 1100f, 0f, 2160f, 0x00050A1A, 0xB3050A1A.toInt(), android.graphics.Shader.TileMode.CLAMP); c.drawRect(0f, 0f, 3840f, 2160f, paint)
        val at = hangs(pic.width, pic.height)
        val r = android.graphics.RectF(at[0], at[1], at[2], at[3])
        val glow = lightIn(pic.asImageBitmap())?.let { com.lumera.app.os.glowOf(it, it) }?.toArgb() ?: 0xFF6FA8FF.toInt()
        // The room it lights: widest and faintest far off, so that no edge of it is seen
        fun lit(a: Float) = glow and 0xFFFFFF or ((a * 255).toInt() shl 24)
        paint.shader = android.graphics.RadialGradient(r.centerX(), r.centerY(), 2600f, intArrayOf(lit(0.5f), lit(0.2f), lit(0f)), floatArrayOf(0f, 0.5f, 1f), android.graphics.Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, 3840f, 2160f, paint)
        paint.shader = null
        paint.style = android.graphics.Paint.Style.STROKE
        // (and close about it, falling off by the square as the OS's neon does, 60 px out at the most)
        for (i in 12 downTo 1) { paint.strokeWidth = i * 10f; paint.color = lit(0.36f * (25 - 2 * i) / 144f); c.drawRoundRect(r, 26f, 26f, paint) }
        paint.style = android.graphics.Paint.Style.FILL
        val kept = c.save()
        c.clipPath(android.graphics.Path().apply { addRoundRect(r, 26f, 26f, android.graphics.Path.Direction.CW) })
        paint.alpha = 255
        paint.isFilterBitmap = at[4] < 1f
        c.drawBitmap(pic, null, r, paint)
        c.restoreToCount(kept)
        paint.style = android.graphics.Paint.Style.STROKE
        paint.strokeWidth = 4f
        paint.color = 0x66FFFFFF
        c.drawRoundRect(r, 26f, 26f, paint)
        return out
    }

    /** [pic]'s colours alone, no shape of it left: small, blurred three times over. */
    private fun melted(pic: Bitmap): Bitmap {
        val w = 96; val h = 54; val by = 9
        val small = Bitmap.createScaledBitmap(Bitmap.createScaledBitmap(pic, w * 2, h * 2, true), w, h, true)
        var a = IntArray(w * h).also { small.getPixels(it, 0, w, 0, 0, w, h) }
        repeat(3) { for (across in listOf(true, false)) {
            val to = IntArray(w * h)
            for (y in 0 until h) for (x in 0 until w) {
                var red = 0; var green = 0; var blue = 0
                for (d in -by..by) {
                    val p = a[if (across) y * w + (x + d).coerceIn(0, w - 1) else (y + d).coerceIn(0, h - 1) * w + x]
                    red += p shr 16 and 255; green += p shr 8 and 255; blue += p and 255
                }
                val n = by * 2 + 1
                to[y * w + x] = (255 shl 24) or (red / n shl 16) or (green / n shl 8) or (blue / n)
            }
            a = to
        } }
        return Bitmap.createBitmap(a, w, h, Bitmap.Config.ARGB_8888)
    }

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
        if (l + t == 0) return intArrayOf(0, 0, w, h)
        // (a screen is lit right along its edges; where little is, the dark is the game's own: a title alone
        // in the night was cut to its letters; whole-OS round 67)
        val inX = (w - l - r - 3) / 23f
        val inY = (h - t - b - 3) / 23f
        var seen = 0
        for (i in 0 until 24) {
            if (l > 0) { if (!dark(at(l + 1, t + 1 + (inY * i).toInt()))) seen++; if (!dark(at(w - r - 2, t + 1 + (inY * i).toInt()))) seen++ }
            if (t > 0) { if (!dark(at(l + 1 + (inX * i).toInt(), t + 1))) seen++; if (!dark(at(l + 1 + (inX * i).toInt(), h - b - 2))) seen++ }
        }
        if (seen < 24 * (if (l > 0 && t > 0) 2 else 1)) return intArrayOf(0, 0, w, h)
        return intArrayOf(l, t, w - l - r, h - t - b)
    }
}

/** [pic] without the black at its sides, or as it is where there is none. Not for the main thread. */
internal fun withoutBars(pic: ImageBitmap): ImageBitmap = runCatching {
    val b = pic.asAndroidBitmap()
    CaptureUse.trimmed(if (b.config == Bitmap.Config.HARDWARE) b.copy(Bitmap.Config.ARGB_8888, false) else b).asImageBitmap()
}.getOrDefault(pic)
