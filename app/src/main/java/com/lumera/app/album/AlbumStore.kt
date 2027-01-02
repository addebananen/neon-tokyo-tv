package com.lumera.app.album

import android.content.Context
import android.graphics.Bitmap
import com.lumera.app.dream.DreamVideo
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import java.io.File
import java.security.MessageDigest
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Your own album on the box: every picture kept as the file the phone sent, byte for byte, in a
 * folder of its own that nothing else tidies. Only a list of what is known of them and a small
 * picture of each for the shelves are made beside them. Nothing of it ever leaves the box.
 */
internal object AlbumStore {
    const val MOST = 500
    private const val PREFS = "neon_album"
    private const val THUMB = 720
    private const val TAG = "Album"

    private val _photos = MutableStateFlow<List<Photo>>(emptyList())
    /** The pictures in it, the newest here first; empty until [load] has read them. */
    val photos: StateFlow<List<Photo>> = _photos

    private val _look = MutableStateFlow(AlbumSetup())
    val setup: StateFlow<AlbumSetup> = _look

    @Volatile private var loaded = false
    private val lock = Any()

    fun dir(context: Context) = File(context.filesDir, "album").apply { mkdirs() }
    private fun index(context: Context) = File(dir(context), "index.json")
    private fun thumbs(context: Context) = File(dir(context), "small").apply { mkdirs() }
    fun thumb(context: Context, photo: Photo) = File(thumbs(context), "${photo.id}.jpg")
    private fun gone(context: Context) = File(dir(context), "gone").apply { mkdirs() }

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** Whether there is anything in the album, told without reading it. */
    fun any(context: Context): Boolean = if (loaded) _photos.value.isNotEmpty() else index(context).length() > 4

    /** The list is in memory: [photos] is the album. */
    val ready: Boolean get() = loaded

    /** Reads the album if it hasn't been; for a worker, or where a few milliseconds don't matter. */
    fun load(context: Context): List<Photo> {
        if (loaded) return _photos.value
        synchronized(lock) {
            if (loaded) return _photos.value
            val folder = dir(context)
            val list = runCatching {
                val a = JSONArray(index(context).readText())
                (0 until a.length()).mapNotNull { Photo.of(a.getJSONObject(it), folder) }.filter { it.file.length() > 0L }
            }.getOrDefault(emptyList())
            _look.value = AlbumSetup.read(prefs(context), AlbumWallpaper.changesDaily(context))
            _photos.value = list
            loaded = true
            // (what was taken out last time is gone for good now, and half of a picture never finished)
            // (and its small copy: what was taken out is out, critic 8)
            runCatching { gone(context).listFiles()?.forEach { f -> if (list.none { it.id == f.nameWithoutExtension }) File(thumbs(context), "${f.nameWithoutExtension}.jpg").delete(); f.delete() } }
            runCatching { folder.listFiles { f -> f.name.endsWith(".part") && System.currentTimeMillis() - f.lastModified() > 3_600_000L }?.forEach { it.delete() } }
            lookAgain(context.applicationContext)
            return list
        }
    }

    /**
     * Each picture is gone through once more behind everything else, for who is in it without a face to be seen
     * ([AlbumFolk]); and those that came before the box could find faces as well as it can now, for those too.
     */
    private fun lookAgain(context: Context) {
        synchronized(again) {
            if (looking || _photos.value.none { it.finder < AlbumFaces.FINDER }) return
            looking = true
        }
        kotlin.concurrent.thread(name = "album-again", isDaemon = true, priority = Thread.MIN_PRIORITY) {
            var n = 0
            runCatching {
                // (what opened the album goes first, and those still on their way from the phone)
                Thread.sleep(4_000)
                val sound = context.getSystemService(android.media.AudioManager::class.java)
                val folk = AlbumFolk()
                while (true) {
                    val p = _photos.value.firstOrNull { it.finder < AlbumFaces.FINDER } ?: break
                    // (five hundred pictures through a face finder is minutes of work: never beside a game or a
                    // film, which need the box's cores for themselves; speed critic, round 31)
                    // (nor while somebody is at the remote or the album itself moves on the screen: round 32)
                    while (com.lumera.app.os.NeonOs.box && (com.lumera.app.os.OsGames.inFront != null || sound?.isMusicActive == true ||
                            com.lumera.app.os.OsAnswer.quietFor < 30_000L || com.lumera.app.os.OsAnswer.front == "AlbumActivity" || com.lumera.app.dream.NeonDreamService.up)) Thread.sleep(5_000)
                    lookInto(p, folk)
                    if (++n % 20 == 0) write(context)
                    Thread.sleep(60)
                }
                write(context)
                AlbumThreads.looked++
                // (the one on Home, were it put there meanwhile, stands again where nobody in it is hidden, unless it was put there by hand)
                AlbumWallpaper.standAgain(context)
                android.util.Log.i(TAG, "looked through $n again, ${_photos.value.count { it.faces != null }} with faces, ${_photos.value.count { it.others != null }} with others")
            }.onFailure { android.util.Log.w(TAG, "looking again stopped: ${it.message}") }
            synchronized(again) { looking = false }
            // (one that came in just as it was done)
            if (n > 0) lookAgain(context)
        }
    }
    private val again = Any()
    private var looking = false

    private val one = Any()

    private fun lookInto(p: Photo, folk: AlbumFolk) = synchronized(one) {
        // (one at a time, and never the same one twice: somebody may be asking for it by hand meanwhile)
        if (p.finder >= AlbumFaces.FINDER) return@synchronized
        // (one that can't be read is not asked again until the finder is another)
        runCatching {
            if (p.finder < AlbumFaces.FACES) AlbumRead.look(p.id, p.file, p.added)?.let { p.seen(it) }
            AlbumRead.folk(p, folk)
        }.onFailure { android.util.Log.w(TAG, "couldn't look into ${p.id}: ${it.message}") }
        p.finder = AlbumFaces.FINDER
    }

    /** All there is to know of [photo] is known after this, before it is put somewhere. Not for the main thread. */
    fun know(photo: Photo) { if (photo.finder < AlbumFaces.FINDER) lookInto(photo, AlbumFolk()) }

    /** Where On This Day goes on, and whether an evening has opened on it today. */
    fun dayAt(context: Context): Pair<Int, Boolean> = prefs(context).let { p -> p.getInt("day_at", 0).coerceAtLeast(0) to (p.getLong("day_on", -1L) == dayNow()) }
    fun keepDay(context: Context, at: Int, seen: Boolean) = prefs(context).edit().putInt("day_at", at).apply { if (seen) putLong("day_on", dayNow()) }.apply()
    private fun dayNow() = java.util.Calendar.getInstance().let { it.get(java.util.Calendar.YEAR) * 400L + it.get(java.util.Calendar.DAY_OF_YEAR) }

    fun set(context: Context, change: (AlbumSetup) -> AlbumSetup) {
        load(context)
        val now = AlbumWallpaper.changesDaily(context)
        val next = change(_look.value.copy(daily = now))
        if (next.daily != now) AlbumWallpaper.changeDaily(context, next.daily)
        if (next == _look.value) return
        _look.value = next
        next.write(prefs(context))
        android.util.Log.i(TAG, "setup $next")
    }

    /** What is one profile's own among what is set is that of the one there now. */
    fun settled(context: Context) { load(context); _look.value = _look.value.copy(daily = AlbumWallpaper.changesDaily(context)) }

    /** Where a picture lands while it arrives. */
    fun partial(context: Context): File = File.createTempFile("incoming", ".part", dir(context))

    /** Room for [bytes] more, the box's own caches emptied first if that is what it takes. */
    fun roomFor(context: Context, bytes: Long): Boolean = DreamVideo.makeRoom(context, bytes + SPARE)

    sealed class Added {
        class In(val photo: Photo) : Added()
        class Twice(val photo: Photo) : Added()
        data object NotAPicture : Added()
        data object Full : Added()
    }

    /** [file], just arrived whole, put in the album; [file] itself is moved or deleted. Not for the main thread. */
    fun add(context: Context, file: File, name: String = "", /** When the phone says it was saved, for one that doesn't say itself. */ saved: Long = 0L, /** What it was kept out of: a film, a video, a game. */ from: String? = null): Added {
        load(context)
        val id = md5(file)
        _photos.value.firstOrNull { it.id == id }?.let { file.delete(); if (it.from == null && from != null) { it.from = told(from); write(context) }; return Added.Twice(it) }
        if (_photos.value.size >= MOST) { file.delete(); return Added.Full }
        val looked = AlbumRead.look(id, file, System.currentTimeMillis(), saved)
        if (looked == null) { file.delete(); android.util.Log.w(TAG, "not a picture: $name"); return Added.NotAPicture }
        val ext = name.substringAfterLast('.', "jpg").lowercase().filter { it.isLetterOrDigit() }.take(5).ifEmpty { "jpg" }
        val kept = File(dir(context), "$id.$ext")
        val photo = looked.kept(kept).also { it.from = from?.let(::told) }
        // (its small picture before it is in the list: a shelf never waits for one)
        makeThumb(context, looked)
        if (!file.renameTo(kept)) { file.delete(); return Added.NotAPicture }
        synchronized(lock) {
            if (_photos.value.none { it.id == id }) _photos.value = listOf(photo) + _photos.value
        }
        write(context)
        lookAgain(context.applicationContext)
        android.util.Log.i(TAG, "in: ${photo.w}x${photo.h}, ${kept.length() / 1024} kB, taken ${photo.taken}, ${_photos.value.size} in the album")
        return Added.In(photo)
    }

    /** As long as a line of one's own may be: what the white edge of a print has room for. */
    const val WORDS = 40
    /** Counts up as words are written on a picture: the list of them is the same one. */
    val written = kotlinx.coroutines.flow.MutableStateFlow(0)

    /** [words] written on [photo], or taken off it with none. Seen at once, in the file a moment later. */
    fun write(context: Context, photo: Photo, words: String) {
        val said = words.replace(Regex("\\s+"), " ").trim().take(WORDS).trim().ifEmpty { null }
        if (photo.words == said) return
        photo.words = said
        written.value++
        later { write(context) }
        android.util.Log.i(TAG, "words on ${photo.id.take(8)}: ${said?.length ?: 0} letters")
    }

    /** A title as it is told under a clock: a video's is often a whole sentence. */
    private fun told(from: String): String? = from.trim().ifEmpty { null }?.let { t -> if (t.length <= 44) t else t.take(43).substringBeforeLast(' ').trimEnd(',', ':', '-', '|', ' ') + "\u2026" }

    private fun makeThumb(context: Context, photo: Photo) = runCatching {
        val k = min(1f, THUMB.toFloat() / max(photo.w, photo.h))
        val small = AlbumRead.picture(photo, (photo.w * k).roundToInt().coerceAtLeast(1), (photo.h * k).roundToInt().coerceAtLeast(1), shown = false) ?: return@runCatching
        thumb(context, photo).outputStream().use { small.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        small.recycle()
    }

    /** What was last taken out, and where it stood. */
    private var last: Pair<Int, Photo>? = null

    /** [photo] out of the album; [putBack] brings it back until the album is opened again. */
    fun remove(context: Context, photo: Photo) {
        synchronized(lock) {
            val at = _photos.value.indexOfFirst { it.id == photo.id }
            if (at < 0) return
            _photos.value = _photos.value - photo
            last = at to photo
        }
        later {
            synchronized(lock) { if (_photos.value.none { it.id == photo.id }) photo.file.renameTo(File(gone(context), photo.file.name)) }
            write(context)
        }
        android.util.Log.i(TAG, "out: ${photo.id}, ${_photos.value.size} left")
    }

    fun putBack(context: Context, then: () -> Unit) {
        val (at, photo) = last ?: return
        // (in the list at once: the press is answered, its file comes back behind it)
        synchronized(lock) {
            last = null
            if (_photos.value.none { it.id == photo.id }) _photos.value = _photos.value.toMutableList().apply { add(at.coerceIn(0, size), photo) }
        }
        later {
            synchronized(lock) {
                val away = File(gone(context), photo.file.name)
                if (away.exists()) away.renameTo(photo.file)
                if (!photo.file.exists()) _photos.value = _photos.value.filter { it.id != photo.id }
            }
            write(context)
            then()
        }
    }

    private val pen = Any()

    /** The list as it is now, in its file. Never under [lock]: Remove and Undo ask for that on the main thread. */
    private fun write(context: Context) = synchronized(pen) {
        val out = index(context)
        val part = File(out.path + ".new")
        runCatching {
            part.writeText(JSONArray().apply { _photos.value.forEach { put(it.toJson()) } }.toString())
            part.renameTo(out)
        }.onFailure { android.util.Log.w(TAG, "the album's list wasn't written: ${it.message}") }
    }

    private val worker = java.util.concurrent.Executors.newSingleThreadExecutor { r -> Thread(r, "album-store").apply { isDaemon = true; priority = Thread.NORM_PRIORITY - 1 } }
    fun later(work: () -> Unit) { worker.execute { runCatching(work).onFailure { android.util.Log.w(TAG, "album work failed", it) } } }

    private fun md5(file: File): String {
        val d = MessageDigest.getInstance("MD5")
        file.inputStream().use { input ->
            val buffer = ByteArray(256 * 1024)
            while (true) { val n = input.read(buffer); if (n < 0) break; d.update(buffer, 0, n) }
        }
        return d.digest().joinToString("") { "%02x".format(it) }
    }

    /** Left free besides what a picture itself needs. */
    private const val SPARE = 512L * 1024 * 1024
}

/** How the album is shown, as chosen on its page. */
internal data class AlbumSetup(
    val view: AlbumView = AlbumView.Mix,
    val pace: AlbumPace = AlbumPace.Normal,
    val clock: Boolean = true,
    val dates: Boolean = true,
    val order: AlbumOrder = AlbumOrder.Moments,
    /** Home takes another picture of the album each day: for the profile there now ([AlbumWallpaper.changesDaily]). */
    val daily: Boolean = false,
    /** How many pictures stand together in a collage. */
    val many: AlbumMany = AlbumMany.Some,
    val frames: AlbumFrames = AlbumFrames.Mixed,
    val mix: AlbumMix = AlbumMix.All
) {
    fun look(still: Boolean) = AlbumLook(clock, dates, pace.k, still, many.k, frames, mix)

    fun write(p: android.content.SharedPreferences) = p.edit().putString("view", view.key).putString("pace", pace.key).putBoolean("clock", clock)
        .putBoolean("dates", dates).putString("order", order.key).putString("many", many.key).putString("frames", frames.key).putString("mix", mix.key).apply()

    companion object {
        fun read(p: android.content.SharedPreferences, daily: Boolean) = AlbumSetup(
            AlbumView.of(p.getString("view", null)), AlbumPace.of(p.getString("pace", null)), p.getBoolean("clock", true),
            p.getBoolean("dates", true), AlbumOrder.of(p.getString("order", null)), daily,
            AlbumMany.entries.firstOrNull { it.key == p.getString("many", null) } ?: AlbumMany.Some,
            AlbumFrames.entries.firstOrNull { it.key == p.getString("frames", null) } ?: AlbumFrames.Mixed,
            AlbumMix.entries.firstOrNull { it.key == p.getString("mix", null) } ?: AlbumMix.All
        )
    }
}

internal enum class AlbumMany(val key: String, val title: String, val k: Int) { Few("few", "A few, large", -1), Some("some", "Some", 0), Many("many", "Many, small", 1) }

/** What the frames on the gallery's wall are of: the wood, and the card round the picture. */
internal enum class AlbumFrames(val key: String, val title: String, val woods: IntArray, val card: Int) {
    Mixed("mixed", "Mixed", intArrayOf(0xFFB99B74.toInt(), 0xFF14151A.toInt(), 0xFF6B4A36.toInt(), 0xFF14151A.toInt()), 0xFFF1EEE6.toInt()),
    Black("black", "Black", intArrayOf(0xFF14151A.toInt()), 0xFFF1EEE6.toInt()),
    Oak("oak", "Oak", intArrayOf(0xFFB99B74.toInt()), 0xFFF3EFE5.toInt()),
    White("white", "White", intArrayOf(0xFFE9E7E1.toInt()), 0xFFF6F4EE.toInt()),
    /** Narrow brass round black card: small pictures glow in it. */
    Brass("brass", "Brass", intArrayOf(0xFFB08D4C.toInt()), 0xFF17181D.toInt())
}

internal enum class AlbumPace(val key: String, val title: String, val k: Float) {
    Calm("calm", "Calm", 1.7f), Normal("normal", "Easy", 1f), Lively("lively", "Lively", 0.6f);

    companion object { fun of(key: String?) = entries.firstOrNull { it.key == key } ?: Normal }
}
