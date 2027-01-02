package com.lumera.app.launcher

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.lumera.app.album.AlbumRead
import com.lumera.app.album.AlbumStore
import com.lumera.app.album.AlbumWallpaper
import com.lumera.app.album.Photo
import java.io.File
import java.util.Calendar
import java.util.Locale
import kotlin.random.Random
import org.json.JSONArray
import org.json.JSONObject

/**
 * Neon Tokyo OS: whole looks made from the person's own photos. Each reads the light of its picture
 * (the gold of an evening, the grey of a sea) and dresses the box in it: the photo behind Home, and
 * the glass, icons, clock, sounds, wake and the apps' looks that go with that light, under a name of
 * its own ("July Gold"). [MOST] of them stand among the theme picker's Looks, one photo of each light
 * before two of the same, made ahead so that OK puts one on at once. One kept by name becomes a look
 * of the person's own ([OsMyLooks]).
 */
internal object OsPhotoLooks {
    private const val PREFS = "neon_os_photo_looks"
    /** (made anew since red and magenta light have names of their own: a magenta street was "December Gold", round 66) */
    private const val MADE = "made2"
    /** What a look's key starts with, the album's photo after it. */
    const val KEY = "photo:"
    const val MOST = 3
    /** How many of the newest photos are read to find different lights among. */
    private const val READ = 24

    /** A look made of the album's photo [id], and the day the photo was taken ("July 2026", or null). */
    class Made(val id: String, val light: String, val turn: Int, val day: String?, val look: OsMyLooks.Saved)

    var list by mutableStateOf<List<Made>>(emptyList())
        private set
    @Volatile private var loaded = false
    @Volatile private var making = false

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private fun folder(context: Context) = File(context.filesDir, "looks").apply { mkdirs() }
    private fun fileOf(context: Context, id: String) = File(folder(context), "photo-$id.jpg")

    /** The pictures the looks here stand on, never swept away with the kept looks' own. */
    fun files(context: Context): List<String> {
        load(context)
        return list.mapNotNull { it.look.photo }
    }

    /** Those made last time, at once; [refresh] looks for what the album has new. */
    fun load(context: Context) {
        if (loaded) return
        loaded = true
        list = runCatching {
            val a = JSONArray(prefs(context).getString(MADE, "[]"))
            (0 until a.length()).mapNotNull { i ->
                val o = a.getJSONObject(i)
                val id = o.getString("id")
                val file = fileOf(context, id).takeIf { it.exists() } ?: return@mapNotNull null
                made(id, o.getString("light"), o.optInt("turn"), o.optString("name"), o.optString("day").ifEmpty { null }, file.path, o.optBoolean("album"))
            }
        }.getOrDefault(emptyList())
    }

    private fun store(context: Context) {
        val a = JSONArray()
        list.forEach {
            a.put(
                JSONObject().put("id", it.id).put("light", it.light).put("turn", it.turn).put("name", it.look.name).put("day", it.day.orEmpty())
                    .put("album", it.look.dream == com.lumera.app.dream.NeonDreamStyle.ALBUM)
            )
        }
        prefs(context).edit().putString(MADE, a.toString()).apply()
    }

    private fun made(id: String, light: String, turn: Int, name: String, day: String?, file: String, album: Boolean) =
        Made(id, light, turn, day, OsLookMix.round(light, name, file, id, album, Random(id.hashCode() * 31L + turn), mild = Mild.any { day?.startsWith(it) == true }))
    private val Mild = listOf("April", "May", "June", "July", "August", "September", "October")

    /**
     * Looks through the album and makes what isn't made yet, one after the other on the wallpaper's
     * own worker: the photo on Home now first, then the newest that fill the screen, each of another
     * light where there is one.
     */
    fun refresh(context: Context) {
        if (making || !com.lumera.app.os.NeonOs.box) return
        making = true
        val app = context.applicationContext
        AlbumWallpaper.making {
            try {
                load(app)
                val photos = AlbumStore.load(app)
                val have = list.filter { m -> photos.any { it.id == m.id } }
                val gone = list.size - have.size
                val worn = AlbumWallpaper.worn(app)
                val chosen = choose(photos, worn, have.map { it.id }) { lightOf(app, it) }
                if (gone == 0 && chosen.map { it.id } == list.map { it.id }) return@making
                val album = photos.size >= ENOUGH
                val all = ArrayList<Made>()
                for (p in chosen) {
                    val before = have.firstOrNull { it.id == p.id }
                    val m = before ?: make(app, p, lightOf(app, p), 0, all.map { it.look.name }, album) ?: continue
                    all.add(m)
                }
                put(app, all)
            } finally {
                making = false
            }
        }
    }

    /** With this many photos the screensaver of such a look is the album itself. */
    private const val ENOUGH = 4

    /**
     * Which of [photos] get a look: [worn] first, those made already kept ([made]), then the newest
     * whose light no other has, and only then a second of the same light.
     */
    internal fun choose(photos: List<Photo>, worn: String?, made: List<String>, light: (Photo) -> String): List<Photo> {
        val out = ArrayList<Photo>()
        photos.firstOrNull { it.id == worn }?.let { out.add(it) }
        made.mapNotNull { id -> photos.firstOrNull { it.id == id } }.forEach { if (it !in out && out.size < MOST) out.add(it) }
        if (out.size >= MOST) return out
        val new = photos.filter { it !in out }.sortedByDescending { it.added }
        // (those that fill the screen first, then the wide ones that don't, and an upright one only where
        // there is no other: with two that fill it there were two looks and a gap, run 1028)
        val filling = (new.filter { AlbumWallpaper.fills(it) } + new.filter { !AlbumWallpaper.fills(it) && !it.upright }).ifEmpty { new }.take(READ)
        val lights = out.map(light).toMutableSet()
        for (p in filling) if (out.size < MOST && lights.add(light(p))) out.add(p)
        for (p in filling) if (out.size < MOST && p !in out) out.add(p)
        return out
    }

    private val read = java.util.concurrent.ConcurrentHashMap<String, String>()

    /** The light of [photo], by its name among [OsLookMix]'s. Read once, from a copy of 96 px. */
    private fun lightOf(context: Context, photo: Photo): String = read.getOrPut(photo.id) {
        val small = AlbumStore.thumb(context, photo).takeIf { it.exists() }?.let { photo.kept(it) } ?: photo
        val w = 96
        val h = (96f / photo.aspect).toInt().coerceIn(24, 220)
        val b = AlbumRead.picture(small, w, h, shown = false) ?: return@getOrPut "blue"
        val px = IntArray(b.width * b.height)
        b.getPixels(px, 0, b.width, 0, 0, b.width, b.height)
        b.recycle()
        light(px)
    }

    /**
     * The light [px] (a small copy of a picture) is in: each pixel's hue weighed by how much colour
     * and how much light it has, so a grey street in an evening sun is "warm" and a snowfield "ice".
     */
    internal fun light(px: IntArray): String {
        var warm = 0f; var red = 0f; var magenta = 0f; var green = 0f; var blue = 0f; var violet = 0f; var pink = 0f; var all = 0f; var bright = 0f
        for (c in px) {
            val r = (c shr 16 and 255) / 255f; val g = (c shr 8 and 255) / 255f; val b = (c and 255) / 255f
            val hi = maxOf(r, g, b); val lo = minOf(r, g, b); val d = hi - lo
            bright += r * 0.3f + g * 0.59f + b * 0.11f
            if (hi <= 0.04f) continue
            val s = d / hi
            val w = s * d
            all += w
            if (d <= 0.02f) continue
            val hue = (when (hi) { r -> ((g - b) / d + 6f) % 6f; g -> (b - r) / d + 2f; else -> (r - g) / d + 4f }) * 60f
            when {
                // (a pale red is a blossom or a sky after sunset; a deep one a lamp or a sign)
                (hue >= 292f || hue < 12f) && s < 0.5f && hi > 0.55f -> pink += w
                hue >= 292f && hue < 350f -> magenta += w
                hue >= 350f || hue < 12f -> red += w
                hue < 62f -> warm += w
                hue < 168f -> green += w
                hue < 248f -> blue += w
                else -> violet += w
            }
        }
        val n = px.size.coerceAtLeast(1)
        val strong = all / n; bright /= n
        if (strong < 0.012f) return if (bright > 0.62f) "ice" else "silver"
        // (red is the one between: with a street of magenta signs it is theirs, beside lamplight or a low sun its own warmth)
        if (red < magenta) { magenta += red; red = 0f } else if (red < warm) { warm += red; red = 0f }
        val top = maxOf(warm, red, magenta, maxOf(green, blue, violet, pink))
        return when (top) {
            // (a cold pale sky over snow or fog)
            blue -> if (strong < 0.075f && bright > 0.5f) "ice" else "blue"
            green -> "green"
            violet -> "violet"
            pink -> "pink"
            magenta -> "magenta"
            red -> "red"
            else -> "warm"
        }
    }

    /** The neon a photo's [light] is written in. */
    fun tubeOf(light: String): androidx.compose.ui.graphics.Color = androidx.compose.ui.graphics.Color(when (light) {
        "warm" -> 0xFFFFB65C; "ice" -> 0xFF9CE8FF; "violet" -> 0xFFB08CFF; "pink" -> 0xFFFF8FC4; "magenta" -> 0xFFFF4FC0; "red" -> 0xFFFF5A54; "green" -> 0xFF7BF0A8; "silver" -> 0xFFD6E2F5; else -> 0xFF62B4FF
    })

    /** What the look of a photo is called: the month it was taken in, or its light's own words, and its colour. */
    internal fun nameOf(taken: Long, light: String, taken2: List<String>, random: Random): String {
        // (three words for each: a second photo of the same month was "December Gold 2")
        val colours = when (light) {
            "warm" -> listOf("Gold", "Amber", "Honey"); "ice" -> listOf("Frost", "Ice", "Mist"); "violet" -> listOf("Violet", "Dusk", "Lilac")
            "pink" -> listOf("Rose", "Blush", "Blossom"); "magenta" -> listOf("Magenta", "Fuchsia", "Neon"); "red" -> listOf("Crimson", "Ruby", "Scarlet")
            "green" -> listOf("Green", "Moss", "Fern"); "silver" -> listOf("Silver", "Pearl", "Ash")
            else -> listOf("Blue", "Tide", "Indigo")
        }
        val month = if (taken <= 0L) null else java.text.SimpleDateFormat("MMMM", Locale.ENGLISH).format(taken)
        // (frost is a winter's word: a grey summer hike is mist)
        val cold = month in setOf("November", "December", "January", "February", "March")
        val name = if (month != null) (if (light == "ice" && !cold) colours.reversed() else colours).map { "$month $it" }.let { all -> all.firstOrNull { n -> taken2.none { it.equals(n, ignoreCase = true) } } ?: all.first() } else OsLookMix.word(light, random) + " Days"
        return OsMyLooks.freeName(name, taken2)
    }

    private fun make(app: Context, photo: Photo, light: String, turn: Int, names: List<String>, album: Boolean): Made? {
        val at = android.os.SystemClock.uptimeMillis()
        val file = fileOf(app, photo.id)
        if (!file.exists()) {
            val whole = AlbumWallpaper.compose(photo, place = AlbumWallpaper.placeOf(app, photo)) { p, w, h -> AlbumRead.picture(p, w, h, shown = false) } ?: return null
            val part = File(file.path + ".part")
            val ok = runCatching { part.outputStream().use { whole.compress(android.graphics.Bitmap.CompressFormat.JPEG, 96, it) } && part.renameTo(file) }.getOrDefault(false)
            whole.recycle()
            if (!ok) { part.delete(); return null }
        }
        val random = Random(photo.id.hashCode() * 17L + turn)
        val name = nameOf(if (photo.shot) photo.taken else 0L, light, names, random)
        val day = if (!photo.shot || photo.taken <= 0L) null else java.text.SimpleDateFormat("MMMM yyyy", Locale.ENGLISH).format(photo.taken)
        Log.i("OsPhotoLooks", "made $name ($light) of ${photo.w}x${photo.h} in ${android.os.SystemClock.uptimeMillis() - at} ms")
        return made(photo.id, light, turn, name, day, file.path, album)
    }

    private fun put(app: Context, all: List<Made>) {
        Handler(Looper.getMainLooper()).post {
            list = all
            store(app)
            sweep(app)
        }
    }

    /** Pictures of looks no longer here go, but one Home still wears. */
    private fun sweep(app: Context) {
        val kept = list.mapNotNull { it.look.photo }.toSet() + HomeProfiles.get(app).profiles.value.mapNotNull { it.background } + OsMyLooks.list.mapNotNull { it.photo }
        AlbumWallpaper.making { folder(app).listFiles { f -> f.name.startsWith("photo-") && kept.none { f.path.startsWith(it) } }?.forEach { it.delete() } }
    }

    /** The look [key] with the rest of it chosen anew round the same photo, at once. */
    fun recolour(context: Context, key: String): OsMyLooks.Saved? {
        val old = list.firstOrNull { it.look.key == key } ?: return null
        // (told apart at a glance: other icons or another glass)
        var next = old
        for (i in 1..12) {
            next = made(old.id, old.light, old.turn + i, old.look.name, old.day, old.look.photo ?: return null, old.look.dream == com.lumera.app.dream.NeonDreamStyle.ALBUM)
            if (next.look.tint != old.look.tint || next.look.icons != old.look.icons || next.look.glass != old.look.glass) break
        }
        list = list.map { if (it.look.key == key) next else it }
        store(context)
        return next.look
    }

    /** Another photo of the album in the place of the look [key]; [done] hears the new one, or null where the album has no more. */
    fun another(context: Context, key: String, done: (OsMyLooks.Saved?) -> Unit) {
        val app = context.applicationContext
        val said = Handler(Looper.getMainLooper())
        AlbumWallpaper.making {
            val photos = AlbumStore.load(app)
            val old = list.firstOrNull { it.look.key == key }
            val here = list.map { it.id }
            val seen = shown.getOrPut(here.indexOf(old?.id)) { HashSet() }.apply { old?.let { add(it.id) } }
            val free = photos.filter { it.id !in here }.let { f -> f.filter { AlbumWallpaper.fills(it) }.ifEmpty { f } }
            val next = free.filter { it.id !in seen }.ifEmpty { seen.clear(); free }.maxByOrNull { it.added }
            val m = if (old == null || next == null) null else make(app, next, lightOf(app, next), 0, list.filter { it !== old }.map { it.look.name }, photos.size >= ENOUGH)
            said.post {
                if (m != null) { list = list.map { if (it.look.key == key) m else it }; store(app); sweep(app) }
                done(m?.look)
            }
        }
    }
    private val shown = HashMap<Int, HashSet<String>>()

    /**
     * For the album's own page, "Make a look of this": the whole box dressed round [photo], put on
     * the profile that is home. [done] hears the look's name on the main thread once Home wears it,
     * or null when the picture couldn't be read. It then stands first among the picker's photo looks.
     */
    fun wear(context: Context, photo: Photo, done: (String?) -> Unit = {}) {
        val app = context.applicationContext
        AlbumWallpaper.making {
            load(app)
            // (placed by hand since it was made: its picture is made again)
            fileOf(app, photo.id).takeIf { f -> HomeProfiles.get(app).active().background != f.path }?.delete()
            val others = list.filter { it.id != photo.id }.take(MOST - 1)
            val m = make(app, photo, lightOf(app, photo), 0, others.map { it.look.name }, AlbumStore.load(app).size >= ENOUGH)
            Handler(Looper.getMainLooper()).post {
                if (m == null) { done(null); return@post }
                list = listOf(m) + others
                store(app)
                putOnLook(app, m.look)
                sweep(app)
                done(m.look.name)
            }
        }
    }
}
