package com.lumera.app.os

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Neon Tokyo OS: a PC game's own art, found by its name in Steam's store, for the game view: its
 * library cover (2:3), its wide library hero (the picture behind the game in focus) and its logo
 * (the name as the game writes it). Steam's store search and its store item assets are public and
 * need no account or key; only the game's name is sent. What is found is kept small in the OS's
 * cache; a name Steam has no game for is tried again after a week. Never on the main thread.
 */
object SteamArt {
    private const val TAG = "SteamArt"
    private const val CDN = "https://shared.akamai.steamstatic.com/store_item_assets/"
    private const val RETRY_MS = 7L * 24 * 3600_000L
    /** How soon a picture that didn't come is asked for again. */
    private const val REST_MS = 10 * 60_000L

    data class Art(val cover: File?, val hero: File?, val logo: File?) {
        val isEmpty get() = cover == null && hero == null && logo == null
    }

    /** Counts art that has come, for the cards to look again. */
    var came by mutableIntStateOf(0)
        private set

    /** What is shown of a game changed here on the box ([GameFaces]): looked at again. */
    internal fun again() { came++ }

    private val tried = java.util.concurrent.ConcurrentHashMap<String, Boolean>()

    private fun dir(context: Context, title: String) = File(context.cacheDir, "steam-art/${slug(title)}")

    /** What is kept of [title]'s art so far (files that exist), or null with none. */
    fun cached(context: Context, title: String): Art? {
        val d = dir(context, title)
        fun f(n: String) = File(d, n).takeIf { it.isFile && it.length() > 0 }
        return Art(f("cover.jpg"), f("hero.jpg"), f("logo.png")).takeIf { !it.isEmpty }
    }

    /** Brings the art of [titles] into the cache, at most [most] new ones a call. */
    fun fetch(context: Context, titles: List<String>, most: Int = 40) {
        var fetched = 0
        var unanswered = 0
        for (title in titles.distinct()) {
            if (fetched >= most) break
            if (PcLibrary.frontEnd(title) || tried.putIfAbsent(title, true) != null) continue
            val d = dir(context, title)
            // (some of its pictures came and some didn't, as when the network went half way: the
            // rest are asked for again, else the game stood without its name or its cover for good;
            // the speed critic, round 18)
            val partial = File(d, "partial")
            if (partial.isFile && lately(partial, REST_MS)) { tried.remove(title); continue }
            if (cached(context, title) != null && !partial.isFile) continue
            val none = File(d, "none")
            if (none.isFile && lately(none, RETRY_MS)) continue
            fetched++
            val search = runCatching { find(title) }.onFailure { Log.w(TAG, "search $title: ${it.message}") }
            // (no network, or Steam wants a rest: asked again at the next look, and three in a row
            // end this one; it was taken as "not on Steam", kept for a week: the speed critic, round 15)
            if (search.isFailure) {
                tried.remove(title)
                if (++unanswered >= 3) return
                continue
            }
            unanswered = 0
            val id = search.getOrNull()
            d.mkdirs()
            if (id == null) {
                runCatching { none.writeText(""); partial.delete() }
                Log.i(TAG, "$title: not on Steam")
                continue
            }
            val read = runCatching { assets(id) }
            val files = read.getOrNull() ?: plain(id)
            // (sizes for a 4K screen: a cover is 512 px wide in the game view, the hero spans the
            // screen, a logo stands up to 1360 x 336)
            val cover = keep(files["cover"], File(d, "cover.jpg"), maxW = 520, maxH = 780, png = false)
            val hero = keep(files["hero"], File(d, "hero.jpg"), maxW = 1920, maxH = 720, png = false)
            // (a logo Steam's list doesn't name may still be at the old address)
            val listed = keep(files["logo"], File(d, "logo.png"), maxW = 1040, maxH = 336, png = true, trim = true)
            val logo = if (listed == true) true
                else keep(plain(id)["logo"], File(d, "logo.png"), maxW = 1040, maxH = 336, png = true, trim = true).takeIf { it == true || listed != null }
            val whole = settled(listOf(cover, hero, logo), listRead = read.isSuccess)
            runCatching {
                none.delete()
                if (whole) partial.delete() else partial.writeText("")
            }
            if (!whole) tried.remove(title)
            Log.i(TAG, "$title -> $id cover=$cover hero=$hero logo=$logo${if (whole) "" else ": asked for again later"}")
            if (cover == true || hero == true || logo == true) android.os.Handler(android.os.Looper.getMainLooper()).post { came++ }
        }
    }

    /** [file] was written less than [ms] ago (never later than now: a clock set back is no reason to wait). */
    private fun lately(file: File, ms: Long): Boolean = System.currentTimeMillis() - file.lastModified() in 0L until ms

    /**
     * Nothing more to ask Steam for: each of a game's [pictures] is kept (true) or not there at all
     * (false), none only failed to come (null), and those not there were looked for by Steam's own
     * list ([listRead]), not by the old addresses because that list didn't come.
     */
    internal fun settled(pictures: List<Boolean?>, listRead: Boolean): Boolean =
        pictures.none { it == null } && (listRead || pictures.all { it == true })

    /** The Steam app id whose name is [title] (or one the title names in full), or null; throws when Steam didn't answer. */
    private fun find(title: String): Int? {
        val q = URLEncoder.encode(title, "UTF-8")
        val body = get("https://store.steampowered.com/api/storesearch/?term=$q&l=english&cc=US")
        val items = JSONObject(body).optJSONArray("items") ?: return null
        val candidates = (0 until items.length()).map { items.getJSONObject(it) }.filter { it.optString("type", "app") == "app" }
        return pick(title, candidates.map { it.optString("name") to it.optInt("id") })
    }

    /** Of Steam's hits for [title] (name to id), the one that is that game, or null. */
    internal fun pick(title: String, hits: List<Pair<String, Int>>): Int? {
        val want = norm(title)
        if (want.isEmpty()) return null
        hits.firstOrNull { norm(it.first) == want }?.let { return it.second }
        // ("Cyberpunk 2077" for "Cyberpunk 2077: Ultimate Edition"; never a sequel's number off)
        return hits.firstOrNull { (name, _) ->
            val n = norm(name)
            (n.startsWith(want) || want.startsWith(n)) && kotlin.math.abs(n.length - want.length) <= 20 &&
                !n.removePrefix(want).firstOrNull().let { it != null && it.isDigit() } &&
                !want.removePrefix(n).firstOrNull().let { it != null && it.isDigit() }
        }?.second
    }

    /** The cover, hero and logo addresses from Steam's store item assets. */
    private fun assets(id: Int): Map<String, String>? {
        val input = """{"ids":[{"appid":$id}],"context":{"language":"english","country_code":"US"},"data_request":{"include_assets":true}}"""
        val body = get("https://api.steampowered.com/IStoreBrowseService/GetItems/v1/?input_json=" + URLEncoder.encode(input, "UTF-8"))
        val a = JSONObject(body).optJSONObject("response")?.optJSONArray("store_items")?.optJSONObject(0)?.optJSONObject("assets") ?: return null
        return assetUrls(a.toMap())
    }

    /** Store item assets (`asset_url_format` and file names) to the addresses of the cover, hero and logo. */
    internal fun assetUrls(a: Map<String, String>): Map<String, String>? {
        val format = a["asset_url_format"] ?: return null
        fun url(name: String?) = name?.takeIf { it.isNotBlank() }?.let { CDN + format.replace("\${FILENAME}", it) }
        return buildMap {
            url(a["library_capsule_2x"] ?: a["library_capsule"])?.let { put("cover", it) }
            url(a["library_hero"] ?: a["library_hero_2x"])?.let { put("hero", it) }
            url(a["library_logo_2x"] ?: a["library_logo"] ?: a["logo"])?.let { put("logo", it) }
        }
    }

    private fun JSONObject.toMap(): Map<String, String> = keys().asSequence().associateWith { optString(it) }

    /** The old fixed addresses, for games whose assets weren't read. */
    private fun plain(id: Int): Map<String, String> = mapOf(
        "cover" to "${CDN}steam/apps/$id/library_600x900_2x.jpg",
        "hero" to "${CDN}steam/apps/$id/library_hero.jpg",
        "logo" to "${CDN}steam/apps/$id/logo.png"
    )

    /**
     * Downloads [url] into [to], no larger than [maxW] x [maxH]. With [trim], only its ink is kept:
     * Steam's logos float in a wide clear field, and would be drawn small with it. True when kept,
     * false when Steam has none, null when it didn't come this time.
     */
    private fun keep(url: String?, to: File, maxW: Int, maxH: Int, png: Boolean, trim: Boolean = false): Boolean? {
        if (url == null) return false
        if (to.isFile && to.length() > 0) return true
        val raw = runCatching { bytes(url) }.getOrElse { Log.w(TAG, "${to.parentFile?.name}/${to.name}: ${it.message}"); return null } ?: return false
        val whole = BitmapFactory.decodeByteArray(raw, 0, raw.size) ?: return false
        val b = if (trim && whole.hasAlpha()) {
            val px = IntArray(whole.width * whole.height)
            whole.getPixels(px, 0, whole.width, 0, 0, whole.width, whole.height)
            inkBox(whole.width, whole.height, px)?.let { (l, t, r, bt) -> Bitmap.createBitmap(whole, l, t, r - l, bt - t) } ?: whole
        } else whole
        val k = minOf(1f, maxW / b.width.toFloat(), maxH / b.height.toFloat())
        val small = if (k < 1f) Bitmap.createScaledBitmap(b, (b.width * k).toInt().coerceAtLeast(1), (b.height * k).toInt().coerceAtLeast(1), true) else b
        return runCatching {
            com.lumera.app.data.WholeFile.picture(to, small, if (png) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG, if (png) 100 else 88)
            true
        }.getOrNull()
    }

    /**
     * Where the ink of a picture of [w] x [h] [pixels] (ARGB) is: left, top, right, bottom (the
     * last two past the ink), or null when it has none or fills the picture already.
     */
    internal fun inkBox(w: Int, h: Int, pixels: IntArray, floor: Int = 24): List<Int>? {
        var l = w; var t = h; var r = -1; var b = -1
        for (y in 0 until h) {
            val row = y * w
            for (x in 0 until w) {
                if ((pixels[row + x] ushr 24) > floor) {
                    if (x < l) l = x
                    if (x > r) r = x
                    if (y < t) t = y
                    if (y > b) b = y
                }
            }
        }
        if (r < l || b < t) return null
        if (l == 0 && t == 0 && r == w - 1 && b == h - 1) return null
        return listOf(l, t, r + 1, b + 1)
    }

    private fun open(url: String): HttpURLConnection =
        (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 6_000
            readTimeout = 10_000
            instanceFollowRedirects = true
        }

    /** What Steam answers at [url]; throws when it didn't. */
    private fun get(url: String): String {
        val c = open(url)
        return try {
            if (c.responseCode != 200) throw java.io.IOException("Steam answered ${c.responseCode}")
            c.inputStream.bufferedReader().use { it.readText() }
        } finally { c.disconnect() }
    }

    /** The bytes at [url], or null when there is nothing there; throws when it only didn't come. */
    private fun bytes(url: String): ByteArray? {
        val c = open(url)
        return try {
            when (val code = c.responseCode) {
                200 -> Unit
                403, 404, 410 -> return null
                else -> throw java.io.IOException("Steam answered $code")
            }
            c.inputStream.use { s -> s.readBytes().takeIf { it.size in 1..12_000_000 } }
        } finally { c.disconnect() }
    }

    /** A name as Steam's might be written: lower case, letters and digits only, "&" as "and". */
    internal fun norm(s: String): String =
        s.lowercase().replace("&", "and").replace(Regex("[™®©]"), "").filter { it.isLetterOrDigit() }

    private fun slug(s: String): String = norm(s).take(60).ifEmpty { "x" + s.hashCode().toUInt() }
}
