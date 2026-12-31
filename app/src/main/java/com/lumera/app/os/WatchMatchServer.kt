package com.lumera.app.os

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import com.lumera.app.R
import com.lumera.app.remote_input.DisconnectBanner
import fi.iki.elonen.NanoHTTPD
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.BindException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.SecureRandom
import java.util.concurrent.Executors

/**
 * Neon Tokyo OS: the page each phone opens from "What should we watch?"'s code. The phone joins
 * with a name, swipes the room's pile of films (yes to the right, no to the left) and hears of a
 * match as the TV does. The pile is Cinemeta's most watched films or series, the posters come
 * through the box (so a phone on a network that can't reach the poster host still sees them), and
 * every address starts with a random token only the code carries.
 */
class WatchMatchServer(
    port: Int,
    private val context: Context,
    private val token: String,
    listener: Listener?
) : NanoHTTPD(port) {

    interface Listener {
        /** The room changed (a phone joined, swiped, a match); on the main thread. */
        fun onChanged()
        /** A phone asked to open the match on the TV; on the main thread. */
        fun onOpen(title: WatchMatch.Title)
    }

    /** The TV's sheet, once there is one (a room the phone asked for starts before it). */
    @Volatile var listener: Listener? = listener
        private set

    val room = WatchMatch()
    @Volatile var kind = "movie"
        private set
    /** The pile's mood, a Cinemeta genre ([WatchMatch.MOODS]); null is any. */
    @Volatile var mood: String? = null
        private set
    @Volatile var loading = true
        private set
    /** Why there is no pile, when there is none. */
    @Volatile var problem: String? = null
        private set

    private val main = Handler(Looper.getMainLooper())
    private val base = "/$token"
    private val work = Executors.newSingleThreadExecutor()
    private val posters = Executors.newFixedThreadPool(3)
    private val seed = SecureRandom().nextLong()
    private val pages = HashMap<String, Int>()
    private val folder by lazy { File(context.cacheDir, "watch-match").apply { mkdirs() } }
    @Volatile private var moreAsked = false
    @Volatile private var directPosters: Boolean? = null
    private val changed = Runnable { listener?.onChanged() }

    private val page: String by lazy {
        context.assets.open("watch_match.html").bufferedReader().use { it.readText() }
            .replace("{{BASE}}", base)
            // (the room is lit as the Home on the TV is, like the phone's remote)
            .let { p -> com.lumera.app.remote_input.phone.PhoneLook.now(context)?.let { p.replace("/*{{LIGHT}}*/", it.room()) } ?: p }
    }

    override fun stop() {
        if (ahead?.first === this) ahead = null
        address = null
        // (the phone remote's "a room is open" goes)
        com.lumera.app.remote_input.phone.PhoneRemote.fieldChanged()
        super.stop()
        work.shutdownNow()
        posters.shutdownNow()
    }

    /** A new pile: "movie", "series" or "both", of a mood or any. The phones stay in the room. */
    fun choose(what: String, genre: String? = mood) {
        kind = what
        mood = genre
        loading = true
        problem = null
        tell()
        work.execute { load(what, genre) }
    }

    override fun serve(session: IHTTPSession): Response {
        val uri = session.uri
        if (uri == "/ping") return DisconnectBanner.pingResponse()
        if (uri != base && !uri.startsWith("$base/")) return plain(Response.Status.NOT_FOUND, "Not found")
        val now = SystemClock.elapsedRealtime()
        val path = uri.removePrefix(base)
        return when {
            path == "" || path == "/" -> if (session.method == Method.GET) {
                android.util.Log.i(TAG, "page opened")
                newFixedLengthResponse(Response.Status.OK, "text/html; charset=utf-8", page).apply { addHeader("Cache-Control", "no-store") }
            } else plain(Response.Status.NOT_FOUND, "Not found")
            path == "/join" && session.method == Method.POST -> {
                val body = body(session) ?: return plain(Response.Status.BAD_REQUEST, "No body")
                val id = body.optString("id").takeIf { ID.matches(it) } ?: return plain(Response.Status.BAD_REQUEST, "No id")
                val player = room.join(id, body.optString("name"), now)
                android.util.Log.i(TAG, "${player.name} joined (${room.inRoom(now)} in the room)")
                tell()
                json(state(id, now).put("you", player.name).put("deck", deck(id)))
            }
            path == "/state" -> {
                val id = session.parameters["p"]?.firstOrNull().orEmpty()
                val known = room.seen(id, now)
                if (known) tell()
                json(state(id, now).put("known", known))
            }
            path == "/deck" -> json(JSONObject().put("v", room.version).put("deck", deck(session.parameters["p"]?.firstOrNull().orEmpty())))
            path == "/vote" && session.method == Method.POST -> {
                val body = body(session) ?: return plain(Response.Status.BAD_REQUEST, "No body")
                val id = body.optString("id")
                val made = room.vote(id, body.optString("title"), body.optBoolean("like"), now)
                if (made != null) android.util.Log.i(TAG, "match: ${made.name} (${made.id})")
                tell()
                json(state(id, now))
            }
            path == "/undo" && session.method == Method.POST -> {
                val body = body(session) ?: return plain(Response.Status.BAD_REQUEST, "No body")
                val id = body.optString("id")
                val back = room.undo(id, now)
                if (back != null) android.util.Log.i(TAG, "a swipe taken back")
                tell()
                json(state(id, now).apply { if (back != null) put("back", title(back)) })
            }
            path == "/more" && session.method == Method.POST -> {
                more()
                json(JSONObject().put("ok", true))
            }
            path == "/again" && session.method == Method.POST -> {
                room.keepGoing(now)
                android.util.Log.i(TAG, "keep swiping")
                tell()
                json(state(session.parameters["p"]?.firstOrNull().orEmpty(), now))
            }
            path == "/solo" && session.method == Method.POST -> {
                room.goSolo(now)
                android.util.Log.i(TAG, "just me" + (room.match?.let { ": ${it.name}" } ?: ""))
                tell()
                json(state(session.parameters["p"]?.firstOrNull().orEmpty(), now))
            }
            path == "/open" && session.method == Method.POST -> {
                val match = room.match
                if (match != null) main.post { listener?.onOpen(match) }
                json(JSONObject().put("ok", match != null))
            }
            // A phone chooses the pile, as the TV's chips do: Films, Series or Both, and a mood (the
            // room no longer needs the TV's remote for it, function critic)
            path == "/pile" && session.method == Method.POST -> {
                val body = body(session) ?: return plain(Response.Status.BAD_REQUEST, "No body")
                val what = body.optString("kind").takeIf { it in setOf("movie", "series", "both") } ?: kind
                val genre = if (body.isNull("mood")) null else body.optString("mood").takeIf { m -> WatchMatch.MOODS.any { it == m } }
                if (what != kind || genre != mood) {
                    choose(what, genre)
                    android.util.Log.i(TAG, "pile from a phone: $what, ${WatchMatch.moodLabel(genre)}")
                }
                json(state(session.parameters["p"]?.firstOrNull().orEmpty(), now))
            }
            path == "/leave" && session.method == Method.POST -> {
                room.leave(body(session)?.optString("id").orEmpty(), now)
                tell()
                json(JSONObject().put("ok", true))
            }
            // (this room's code, for a phone with no share sheet on the plain http page: another
            // phone's camera joins from it, as from the TV's)
            path == "/qr.svg" -> address?.let { com.lumera.app.remote_input.phone.QrSvg.of(it) }
                ?.let { newFixedLengthResponse(Response.Status.OK, "image/svg+xml", it).apply { addHeader("Cache-Control", "no-store") } }
                ?: plain(Response.Status.NOT_FOUND, "Not found")
            path.startsWith("/poster/") -> poster(path.removePrefix("/poster/"))
            path == "/outfit.ttf" -> resource(R.font.outfit_medium, "font/ttf")
            else -> plain(Response.Status.NOT_FOUND, "Not found")
        }
    }

    private fun tell() {
        main.removeCallbacks(changed)
        main.post(changed)
    }

    private fun state(id: String, now: Long): JSONObject = JSONObject()
        .put("v", room.version)
        .put("kind", kind)
        .put("mood", mood ?: JSONObject.NULL)
        .put("loading", loading)
        .put("problem", problem ?: JSONObject.NULL)
        .put("inRoom", room.inRoom(now))
        .put("solo", room.solo)
        .put("players", JSONArray().apply {
            room.players(now).forEach { p ->
                put(JSONObject().put("name", p.name).put("seat", p.seat).put("swiped", p.swiped).put("away", p.away).put("you", p.id == id))
            }
        })
        .put("match", room.match?.let { title(it) } ?: JSONObject.NULL)

    private fun deck(id: String): JSONArray = JSONArray().apply { room.left(id).forEach { put(title(it)) } }

    private fun title(t: WatchMatch.Title) = JSONObject()
        .put("id", t.id).put("type", t.type).put("name", t.name).put("year", t.year)
        .put("genres", JSONArray(t.genres.take(3))).put("rating", t.rating).put("about", t.about)
        .put("poster", "$base/poster/${t.id}")
        .put("mine", t.mine)
        .put("from", t.from)

    // ---- The pile, from Cinemeta ----

    private fun load(what: String, genre: String?) {
        val titles = runCatching {
            // (the rows of the film app's Home asked for beside Cinemeta; the pile is dealt without
            // them and they are woven in when they come, a slow row never holds the room, fc5)
            val rows = java.util.concurrent.CompletableFuture.supplyAsync { shelves(what, genre) }
            val top = when (what) {
                "series" -> WatchMatch.mix(fetch("series", 2, genre), seed)
                "both" -> WatchMatch.weave(WatchMatch.mix(fetch("movie", 1, genre), seed), WatchMatch.mix(fetch("series", 1, genre), seed + 1))
                else -> WatchMatch.mix(fetch("movie", 2, genre), seed)
            }
            // (what is in hand already: a row as quick as Cinemeta joins the first deal)
            val early = rows.getNow(null).orEmpty()
            val pile = WatchMatch.fromHome(top, WatchMatch.mix(early, seed + 7))
            val (listed, seen, going) = profileSay(what)
            // (the profile's list joins a mood's pile only with what is of that mood)
            val wanted = listed.filter { WatchMatch.fits(it, genre) }
            val started = going.filter { WatchMatch.fits(it, genre) && it.id !in seen }
            if (wanted.isNotEmpty() || seen.isNotEmpty() || started.isNotEmpty()) android.util.Log.i(TAG, "from the profile: ${wanted.size} on its list, ${started.size} started, ${seen.size} watched")
            if (early.isEmpty()) rows.thenAccept { home ->
                if (kind != what || mood != genre || home.isNullOrEmpty()) return@thenAccept
                val added = room.weaveIn(WatchMatch.mix(home.filter { it.id !in seen && it.id !in started.map { s -> s.id } }, seed + 7))
                android.util.Log.i(TAG, "from the film app's Home rows: ${home.size}, $added new in the pile")
                tell()
            } else android.util.Log.i(TAG, "from the film app's Home rows: ${early.size}")
            WatchMatch.withGoing(WatchMatch.personal(pile, wanted, seen), started)
        }.onFailure { android.util.Log.w(TAG, "no pile: ${it.message}") }.getOrNull().orEmpty()
        if (kind != what || mood != genre) return
        room.setDeck(titles)
        loading = false
        problem = if (titles.isEmpty()) osTv("The box couldn't get the films. Is it online?") else null
        android.util.Log.i(TAG, "pile: ${titles.size} ($what${genre?.let { ", $it" } ?: ""})")
        titles.take(8).forEach { t -> posters.execute { runCatching { posterFile(t.id) } } }
        tell()
    }

    private fun more() {
        if (moreAsked || loading) return
        moreAsked = true
        val what = kind
        val genre = mood
        work.execute {
            try {
                val fresh = when (what) {
                    "both" -> WatchMatch.weave(fetch("movie", 1, genre), fetch("series", 1, genre))
                    else -> fetch(what, 1, genre)
                }
                if (kind == what && mood == genre) {
                    val added = room.addToDeck(WatchMatch.mix(fresh, seed + room.version))
                    android.util.Log.i(TAG, "more: $added")
                    tell()
                }
            } catch (e: Exception) {
                android.util.Log.w(TAG, "no more: ${e.message}")
            } finally {
                moreAsked = false
            }
        }
    }

    /**
     * The watching profile's list (of the kind asked for, newest first, with Cinemeta's facts) and
     * what it has watched to the end, from Neon Tokyo's own database.
     */
    private fun profileSay(what: String): Triple<List<WatchMatch.Title>, Set<String>, List<WatchMatch.Title>> = runCatching {
        val dao = dagger.hilt.android.EntryPointAccessors.fromApplication(context, com.lumera.app.launcher.HomeWatchingEntryPoint::class.java).dao()
        kotlinx.coroutines.runBlocking {
            val profile = dao.getActiveProfileId()
            val history = if (profile == null) emptyList() else dao.getHistoryOf(profile)
            val seen = history.filter { h ->
                h.watched || (!h.isShare && h.duration > 0 && h.position >= h.duration * 0.9)
            }.mapTo(HashSet()) { it.id }
            // (started and not finished, newest first: a film or a series by its own id)
            val going = history.filter { h ->
                !h.watched && !h.isShare && h.id.matches(Regex("tt\\d+")) && h.id !in seen && (what == "both" || h.type == what) &&
                    h.duration > 0 && h.position >= h.duration * 0.03
            }.sortedByDescending { it.lastWatched }.take(4).mapNotNull { h ->
                (runCatching { meta(h.type, h.id) }.getOrNull()
                    ?: WatchMatch.Title(h.id, if (h.type == "series") "series" else "movie", h.title, poster = h.poster.orEmpty()).takeIf { h.poster != null })
                    ?.copy(from = "Continue watching")
            }
            val list = dao.getWatchlistOnce().filter { it.id.startsWith("tt") && (what == "both" || it.type == what) }.take(12)
            val wanted = list.mapNotNull { w ->
                runCatching { meta(w.type, w.id) }.getOrNull()
                    ?: WatchMatch.Title(w.id, if (w.type == "series") "series" else "movie", w.title, poster = w.poster.orEmpty())
            }
            Triple(wanted, seen, going)
        }
    }.onFailure { android.util.Log.w(TAG, "no word from the profile: ${it.message}") }.getOrDefault(Triple(emptyList(), emptySet(), emptyList()))

    /**
     * A page of each row the film app's Home, Films or Series tab shows from the box's own addons
     * (Cinemeta's left out: its most watched are the pile already), of [what]'s kind, the first
     * [SHELVES] in their order. A streaming service's row marks its cards ("On Netflix"), so the
     * room weighs what the home can play tonight. A mood asks a row that takes a genre for it, and
     * keeps only that mood's titles from one that doesn't.
     */
    private fun shelves(what: String, genre: String?): List<WatchMatch.Title> = runCatching {
        val dao = dagger.hilt.android.EntryPointAccessors.fromApplication(context, com.lumera.app.launcher.HomeWatchingEntryPoint::class.java).dao()
        val kinds = if (what == "both") setOf("movie", "series") else setOf(what)
        val gson = com.google.gson.Gson()
        kotlinx.coroutines.runBlocking {
            val addons = dao.getAllAddons().first().filter { it.isEnabled && it.transportUrl.trimEnd('/') != CINEMETA }.associateBy { it.transportUrl }
            val manifests = addons.mapValues { (_, a) ->
                runCatching { gson.fromJson(a.catalogsJson, Array<com.lumera.app.data.model.stremio.CatalogManifest>::class.java)?.toList() }.getOrNull().orEmpty()
            }
            val rows = dao.getAllCatalogConfigs().first()
                .filter { (it.showInHome || it.showInMovies || it.showInSeries) && it.catalogType in kinds && it.transportUrl in addons }
                .mapNotNull { c -> manifests[c.transportUrl]?.firstOrNull { it.type == c.catalogType && it.id == c.catalogId }?.takeIf { !it.needsExtraToBrowse() }?.let { c to it } }
                .sortedBy { (c, _) -> minOf(c.homeOrder, if (c.catalogType == "series") c.seriesOrder else c.moviesOrder) }
                .take(SHELVES)
            rows.map { (c, m) ->
                async(kotlinx.coroutines.Dispatchers.IO) {
                    runCatching {
                        val byGenre = genre != null && m.extra.orEmpty().any { e -> e.name == "genre" && (e.options.isNullOrEmpty() || e.options.any { it.equals(genre, true) }) }
                        val extras = listOfNotNull(c.extraArgs?.takeIf { it.isNotBlank() }, genre?.takeIf { byGenre }?.let { com.lumera.app.data.repository.CatalogUrls.genreExtra(it) }).joinToString("&")
                        val metas = JSONObject(get(com.lumera.app.data.repository.CatalogUrls.catalog(c.transportUrl, c.catalogType, c.catalogId, extras))).optJSONArray("metas") ?: JSONArray()
                        val service = com.lumera.app.data.profile.NeonTokyoStarterPack.serviceOf(c.catalogId).orEmpty()
                        (0 until minOf(metas.length(), PER_SHELF)).mapNotNull { i -> metas.optJSONObject(i)?.let { titleOf(it, c.catalogType) } }
                            .filter { byGenre || WatchMatch.fits(it, genre) }
                            .map { it.copy(from = if (service.isEmpty()) "" else "On $service") }
                    }.onFailure { android.util.Log.w(TAG, "no row ${c.catalogId}: ${it.message}") }.getOrDefault(emptyList())
                }
            }.awaitAll().flatten().distinctBy { it.id }
        }
    }.onFailure { android.util.Log.w(TAG, "no Home rows: ${it.message}") }.getOrDefault(emptyList())

    private fun meta(type: String, id: String): WatchMatch.Title? {
        val m = JSONObject(get("$CINEMETA/meta/$type/$id.json")).optJSONObject("meta") ?: return null
        return titleOf(m, type)
    }

    private fun titleOf(m: JSONObject, type: String): WatchMatch.Title? {
        val id = m.optString("imdb_id").ifBlank { m.optString("id") }
        val name = m.optString("name")
        if (!id.startsWith("tt") || name.isBlank() || m.optString("poster").isBlank()) return null
        val genres = (m.optJSONArray("genres") ?: m.optJSONArray("genre"))?.let { g -> (0 until g.length()).map { g.optString(it) } }.orEmpty()
        return WatchMatch.Title(
            id = id,
            type = if (type == "series") "series" else "movie",
            name = name,
            year = m.optString("releaseInfo").ifBlank { m.optString("year") }.replace("-", "–").trimEnd('–', ' ').let { if (type == "series" && it.length == 4) "$it–" else it },
            genres = genres.filter { it.isNotBlank() },
            rating = m.optString("imdbRating"),
            about = m.optString("description").take(320),
            poster = m.optString("poster"),
            background = m.optString("background")
        )
    }

    /** The next [count] pages of Cinemeta's most watched of [type], of [genre] when one is asked. */
    private fun fetch(type: String, count: Int, genre: String? = null): List<WatchMatch.Title> {
        val out = ArrayList<WatchMatch.Title>()
        val key = "$type|${genre.orEmpty()}"
        val top = com.lumera.app.data.repository.CatalogUrls.catalog(
            CINEMETA, type, "top", genre?.let { com.lumera.app.data.repository.CatalogUrls.genreExtra(it) }
        )
        repeat(count) {
            val skip = pages[key] ?: 0
            val url = com.lumera.app.data.repository.CatalogUrls.withSkip(top, skip)
            val metas = JSONObject(get(url)).optJSONArray("metas") ?: JSONArray()
            pages[key] = skip + metas.length()
            for (i in 0 until metas.length()) {
                titleOf(metas.optJSONObject(i) ?: continue, type)?.let { out += it }
            }
            if (metas.length() == 0) return out
        }
        return out
    }

    private fun get(url: String): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 6000
        c.readTimeout = 8000
        try {
            if (c.responseCode != 200) throw IOException("$url: ${c.responseCode}")
            return c.inputStream.bufferedReader().use { it.readText() }
        } finally {
            c.disconnect()
        }
    }

    // ---- Posters, through the box ----

    private fun poster(id: String): Response {
        if (!ID_TT.matches(id)) return plain(Response.Status.NOT_FOUND, "Not found")
        val file = runCatching { posterFile(id) }.getOrNull() ?: return plain(Response.Status.NOT_FOUND, "No poster")
        return newFixedLengthResponse(Response.Status.OK, "image/jpeg", file.inputStream(), file.length()).apply {
            addHeader("Cache-Control", "max-age=86400")
        }
    }

    @Synchronized
    private fun claim(id: String): Any = locks.getOrPut(id) { Any() }
    private val locks = HashMap<String, Any>()

    // (metahub first; on a network that can't reach it, the wsrv.nl image cache, as the app's own posters do)
    private fun posterFile(id: String): File? {
        synchronized(claim(id)) {
            val file = File(folder, "$id.jpg")
            if (file.length() > 0) return file
            val direct = "https://images.metahub.space/poster/large/$id/img"
            val bytes = (if (directPosters != false) runCatching { bytes(direct, 3500) }.onFailure { if (it !is FileNotFoundException404) directPosters = false }.getOrNull() else null)
                ?: runCatching { bytes("https://wsrv.nl/?url=" + URLEncoder.encode(direct.substringAfter("://"), "UTF-8") + "&w=600&output=jpg", 8000) }.getOrNull()
                ?: return null
            if (directPosters == null) directPosters = true
            val part = File(folder, "$id.part")
            part.writeBytes(bytes)
            part.renameTo(file)
            return file
        }
    }

    private class FileNotFoundException404 : IOException("not there")

    private fun bytes(url: String, timeout: Int): ByteArray {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = timeout
        c.readTimeout = timeout + 2000
        try {
            if (c.responseCode == 404) throw FileNotFoundException404()
            if (c.responseCode != 200) throw IOException("$url: ${c.responseCode}")
            return c.inputStream.use { it.readBytes() }.also { if (it.size < 512) throw IOException("$url: too small") }
        } finally {
            c.disconnect()
        }
    }

    // ---- Plumbing ----

    private fun body(session: IHTTPSession): JSONObject? {
        val length = session.headers["content-length"]?.toIntOrNull() ?: return null
        if (length <= 0 || length > 4096) return null
        val bytes = ByteArray(length)
        var read = 0
        while (read < length) {
            val n = session.inputStream.read(bytes, read, length - read)
            if (n <= 0) break
            read += n
        }
        return runCatching { JSONObject(String(bytes, 0, read, Charsets.UTF_8)) }.getOrNull()
    }

    private fun resource(id: Int, mime: String): Response {
        val bytes = context.resources.openRawResource(id).use { it.readBytes() }
        return newFixedLengthResponse(Response.Status.OK, mime, bytes.inputStream(), bytes.size.toLong()).apply { addHeader("Cache-Control", "max-age=86400") }
    }

    private fun json(body: JSONObject): Response =
        newFixedLengthResponse(Response.Status.OK, "application/json", body.toString()).apply { addHeader("Cache-Control", "no-store") }

    private fun plain(status: Response.Status, text: String): Response = newFixedLengthResponse(status, MIME_PLAINTEXT, text)

    companion object {
        private const val TAG = "WatchMatch"
        private const val CINEMETA = "https://v3-cinemeta.strem.io"
        /** Rows of the film app's Home that join the pile, and titles from each. */
        private const val SHELVES = 4
        private const val PER_SHELF = 20
        private const val PORT_START = 8111
        private const val PORT_END = 8120
        private const val TOKEN_CHARS = "abcdefghjkmnpqrstuvwxyz23456789"
        private val ID = Regex("[a-z0-9]{6,24}")
        private val ID_TT = Regex("tt[0-9]{4,10}")
        private val random = SecureRandom()

        /** The open room's address, for the phone remote's "What should we watch?". */
        @Volatile var address: String? = null
            private set

        /**
         * A room the phone remote asked for, started before the TV's sheet comes up to take it
         * ([adopt]): the phone gets the room's address at once instead of waiting on the TV
         * (the 4K test emulator took over 20 s to draw the sheet, and the phone was told no room).
         */
        @Volatile private var ahead: Pair<WatchMatchServer, String>? = null
        private val mainHandler by lazy { Handler(Looper.getMainLooper()) }
        private const val AHEAD_WAIT_MS = 120_000L
        private val dropAhead = object : Runnable {
            override fun run() {
                val (s, _) = ahead ?: return
                // (no sheet came for it: kept while phones are still in it, else let go)
                if (s.room.inRoom(SystemClock.elapsedRealtime()) > 0) {
                    mainHandler.postDelayed(this, AHEAD_WAIT_MS)
                } else {
                    android.util.Log.i(TAG, "room from the phone: no sheet took it, closed")
                    s.stop()
                }
            }
        }

        /** Starts a room for the phone remote ahead of the TV's sheet; its address, or null. Not on the main thread. */
        @Synchronized
        fun startAhead(context: Context): String? {
            address?.let { return it }
            val started = start(context, null) ?: return null
            ahead = started
            mainHandler.removeCallbacks(dropAhead)
            mainHandler.postDelayed(dropAhead, AHEAD_WAIT_MS)
            android.util.Log.i(TAG, "room from the phone: open ${started.second}")
            return started.second
        }

        /** The sheet takes the room the phone started, if one waits: it and its address. */
        fun adopt(listener: Listener): Pair<WatchMatchServer, String>? {
            val waiting = ahead ?: return null
            ahead = null
            mainHandler.removeCallbacks(dropAhead)
            waiting.first.listener = listener
            return waiting
        }

        /** Starts the page on the first free port, the films loading; it and its address, or null without a network. Not on the main thread. */
        fun start(context: Context, listener: Listener?): Pair<WatchMatchServer, String>? {
            val ip = com.lumera.app.remote_input.NetworkUtils.getLocalIpAddress() ?: return null
            val token = String(CharArray(5) { TOKEN_CHARS[random.nextInt(TOKEN_CHARS.length)] })
            for (port in PORT_START..PORT_END) {
                var s: WatchMatchServer? = null
                try {
                    s = WatchMatchServer(port, context.applicationContext, token, listener)
                    s.start(NanoHTTPD.SOCKET_READ_TIMEOUT, true)
                    s.choose("movie")
                    address = "http://$ip:$port/$token"
                    com.lumera.app.remote_input.phone.PhoneRemote.fieldChanged()
                    return s to "http://$ip:$port/$token"
                } catch (_: BindException) {
                    continue
                } catch (e: Exception) {
                    android.util.Log.w(TAG, "port $port: ${e.message}")
                    // (one that started and then failed is not left listening)
                    runCatching { s?.stop() }
                }
            }
            return null
        }
    }
}
