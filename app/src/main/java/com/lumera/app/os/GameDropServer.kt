package com.lumera.app.os

import android.content.Context
import android.os.Handler
import android.os.Looper
import com.lumera.app.R
import com.lumera.app.remote_input.DisconnectBanner
import fi.iki.elonen.NanoHTTPD
import org.json.JSONArray
import org.json.JSONObject
import java.net.BindException
import java.security.SecureRandom

/**
 * Neon Tokyo OS: the page a phone or a computer opens from the "Add games" sheet's code. Games are
 * dropped on it (a whole folder from a computer too) and sent one at a time, each as its own
 * request whose body is the file: [GameDrop.keep] tells what it is and keeps it. Every address
 * starts with a random token only the code carries, so nobody else on the network can send one.
 */
class GameDropServer(
    port: Int,
    private val context: Context,
    private val token: String,
    private val listener: Listener
) : NanoHTTPD(port) {

    interface Listener {
        /** The page was opened somewhere. */
        fun onOpened()
        /** What has arrived and is arriving changed; on the main thread. */
        fun onChanged(files: List<Arrival>)
        /** A file started or stopped arriving; on the main thread. */
        fun onReceiving(now: Boolean) {}
        /** The page asked for anything (any thread). */
        fun onRequest() {}
        /** One capture's own page was opened ([share]: its token); on the main thread. */
        fun onShareOpened(share: String) {}
        /** The saves were taken or put back from the page, in the sheet's words; "" while it is at it. On the main thread. */
        fun onSaves(said: String) {}
    }

    /** One file sent: how far it has come, and what the box made of it. */
    data class Arrival(
        val name: String,
        val total: Long,
        val got: Long = 0L,
        val console: String? = null,
        val done: Boolean = false,
        val problem: String? = null,
        /** Cut off with a part kept: waits for the page to send the rest. */
        val paused: Boolean = false
    )

    private val main = Handler(Looper.getMainLooper())
    private val base = "/$token"
    private val arrivals = ArrayList<Arrival>()

    private val page: String by lazy {
        context.assets.open("game_drop.html").bufferedReader().use { it.readText() }
            .replace("{{BASE}}", base)
            .replace("{{ENDINGS}}", GameDrop.ENDINGS.joinToString(",") { ".$it" })
    }

    override fun serve(session: IHTTPSession): Response {
        val uri = session.uri
        if (uri == "/ping") return DisconnectBanner.pingResponse()
        if (uri.startsWith("$SHARE/")) return shared(session, uri.removePrefix("$SHARE/"))
        if (uri != base && !uri.startsWith("$base/")) return plain(Response.Status.NOT_FOUND, "Not found")
        // (every ask under the token keeps the page awake, a capture being downloaded too;
        // function critic 12 found only the page itself and files counted)
        listener.onRequest()
        return when (uri.removePrefix(base)) {
            "", "/" -> if (session.method == Method.GET) {
                main.post { listener.onOpened() }
                newFixedLengthResponse(Response.Status.OK, "text/html; charset=utf-8", page).apply { addHeader("Cache-Control", "no-store") }
            } else plain(Response.Status.NOT_FOUND, "Not found")
            "/status" -> json(status())
            "/game" -> if (session.method == Method.POST) receive(session) else plain(Response.Status.NOT_FOUND, "Not found")
            // (asked by the page before it sends a file: one of the same name and size already here
            // isn't sent again, a 4 GB disc picked twice no longer crosses the network twice)
            "/have" -> json(have(session.parameters["name"]?.firstOrNull().orEmpty(), session.parameters["size"]?.firstOrNull()?.toLongOrNull() ?: -1L, session.parameters["path"]?.firstOrNull()))
            // (the box's captures and clips, to keep on the phone or the computer: function critic
            // 4 found no way to get them off the box)
            "/captures" -> json(captures())
            "/capture" -> capture(session.parameters["k"]?.firstOrNull().orEmpty(), thumb = false, range = session.headers["range"])
            "/thumb" -> capture(session.parameters["k"]?.firstOrNull().orEmpty(), thumb = true)
            // (every classic save as one file to keep, and back from it: a box that breaks loses none)
            "/saves" -> json(saves())
            "/saves.zip" -> takeSaves()
            "/change" -> if (session.method == Method.POST) change(session.parameters.containsKey("undo")) else plain(Response.Status.NOT_FOUND, "Not found")
            "/putback" -> if (session.method == Method.POST) putBack(session) else plain(Response.Status.NOT_FOUND, "Not found")
            "/skyline.webp" -> resource(R.drawable.nt_skyline, "image/webp")
            "/outfit.ttf" -> resource(R.font.outfit_medium, "font/ttf")
            else -> plain(Response.Status.NOT_FOUND, "Not found")
        }
    }

    private fun status(): String = synchronized(arrivals) {
        JSONObject().put("room", GameDrop.room()).put("files", JSONArray().apply {
            arrivals.forEach { a ->
                put(JSONObject().put("name", a.name).put("total", a.total).put("got", a.got)
                    .put("console", a.console ?: JSONObject.NULL).put("done", a.done).put("problem", a.problem ?: JSONObject.NULL))
            }
        }).toString()
    }

    private fun update(i: Int, change: (Arrival) -> Arrival) {
        val copy = synchronized(arrivals) {
            if (i in arrivals.indices) arrivals[i] = change(arrivals[i])
            arrivals.toList()
        }
        main.post { listener.onChanged(copy) }
    }

    /** The captures and clips kept here, newest first: a key each ("p" a picture's id, "v" a clip's), the game, when, and a clip's length. */
    private fun kept(): List<Pair<String, com.lumera.app.overlay.GameCapture.Capture>> =
        (com.lumera.app.overlay.GameCapture.list(context, MOST_SHOWN).map { "p${it.uri.lastPathSegment}" to it } +
            com.lumera.app.overlay.GameClips.list(context, MOST_SHOWN).map { "v${it.uri.lastPathSegment}" to it })
            .sortedByDescending { it.second.at }

    private fun captures(): String = JSONObject().put("items", JSONArray().apply {
        kept().forEach { (k, c) -> put(JSONObject().put("k", k).put("game", c.game).put("at", c.at).put("clip", c.clip).put("ms", c.videoMs)) }
    }).toString()

    /**
     * One capture's own page, from the code beside it in the viewer: the picture or the clip, and
     * the way to keep it. Its token opens that capture alone, never the Add games page, so a
     * friend who scans it gets one picture and nothing else on the box.
     */
    private fun shared(session: IHTTPSession, rest: String): Response {
        val token = rest.substringBefore('/')
        val k = shares[token] ?: return plain(Response.Status.NOT_FOUND, "This code has run out. Show it on the TV again.")
        listener.onRequest()
        return when (rest.substringAfter('/', "")) {
            "" -> {
                val c = kept().firstOrNull { it.first == k }?.second ?: return plain(Response.Status.NOT_FOUND, "It isn't on the TV any more")
                main.post { listener.onShareOpened(token) }
                val at = java.text.SimpleDateFormat("d MMMM, HH:mm", java.util.Locale.ENGLISH).format(java.util.Date(c.at))
                val page = context.assets.open("capture_share.html").bufferedReader().use { it.readText() }
                    .replace("{{BASE}}", "$SHARE/$token")
                    .replace("{{GAME}}", html(c.game))
                    .replace("{{WHEN}}", html((if (c.clip) "Clip" else "Screenshot") + " · " + at))
                    .replace("{{KIND}}", if (c.clip) "clip" else "shot")
                newFixedLengthResponse(Response.Status.OK, "text/html; charset=utf-8", page).apply { addHeader("Cache-Control", "no-store") }
            }
            "file" -> capture(k, thumb = false, range = session.headers["range"], keep = session.parameters.containsKey("keep"))
            "thumb" -> capture(k, thumb = true)
            "outfit.ttf" -> resource(R.font.outfit_medium, "font/ttf")
            else -> plain(Response.Status.NOT_FOUND, "Not found")
        }
    }

    private fun html(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

    /**
     * One capture or clip whole, as a file to keep ([keep]) or shown on the page, or its small
     * picture ([thumb]). [range]: the part of it asked for, "bytes=0-1": an iPhone plays no clip
     * from a server that can't send a part.
     */
    private fun capture(k: String, thumb: Boolean, range: String? = null, keep: Boolean = true): Response {
        val c = kept().firstOrNull { it.first == k }?.second ?: return plain(Response.Status.NOT_FOUND, "Not found")
        if (thumb) {
            val small = runCatching {
                val bmp = context.contentResolver.loadThumbnail(c.uri, android.util.Size(480, 270), null)
                java.io.ByteArrayOutputStream().also { bmp.compress(android.graphics.Bitmap.CompressFormat.JPEG, 82, it) }.toByteArray()
            }.getOrNull() ?: return plain(Response.Status.NOT_FOUND, "Not found")
            return newFixedLengthResponse(Response.Status.OK, "image/jpeg", java.io.ByteArrayInputStream(small), small.size.toLong())
                .apply { addHeader("Cache-Control", "max-age=3600") }
        }
        val input = runCatching { context.contentResolver.openInputStream(c.uri) }.getOrNull() ?: return plain(Response.Status.NOT_FOUND, "Not found")
        val size = runCatching { context.contentResolver.openAssetFileDescriptor(c.uri, "r")?.use { it.length } }.getOrNull() ?: -1L
        val at = java.text.SimpleDateFormat("yyyy-MM-dd HH.mm.ss", java.util.Locale.ROOT).format(java.util.Date(c.at))
        val name = GameDrop.safeName("${c.game} $at.${if (c.clip) "mp4" else "jpg"}")
        val mime = if (c.clip) "video/mp4" else "image/jpeg"
        val part = if (size > 0) ByteRange.of(range, size) else null
        val res = when {
            part != null -> {
                var left = part.first
                while (left > 0L) { val n = input.skip(left); if (n <= 0L) break; left -= n }
                newFixedLengthResponse(Response.Status.PARTIAL_CONTENT, mime, input, part.last - part.first + 1)
                    .apply { addHeader("Content-Range", "bytes ${part.first}-${part.last}/$size") }
            }
            size > 0 -> newFixedLengthResponse(Response.Status.OK, mime, input, size)
            else -> newChunkedResponse(Response.Status.OK, mime, input)
        }
        return res.apply {
            if (size > 0) addHeader("Accept-Ranges", "bytes")
            // (a name with letters outside ASCII said the way a browser reads it whole, RFC 6266)
            val plain = name.replace("\"", "").map { if (it.code in 32..126) it else '_' }.joinToString("")
            val whole = java.net.URLEncoder.encode(name, "UTF-8").replace("+", "%20")
            if (keep) addHeader("Content-Disposition", "attachment; filename=\"$plain\"; filename*=UTF-8''$whole")
        }
    }

    private fun saves(): String {
        val s = RetroBags.state(context) ?: return JSONObject().put("able", false).toString()
        return JSONObject().put("able", true).put("games", s.sum.games).put("bytes", s.sum.bytes).put("newest", s.sum.newest).put("taken", s.taken).put("newer", s.newer).toString()
    }

    /** Every save as one zip, sent as it is packed ([RetroBags.take]): noted as taken once its last byte has gone. */
    private fun takeSaves(): Response {
        main.post { listener.onSaves("") }
        val body = RetroBags.take(context, heard = { listener.onRequest() }) { why -> main.post { listener.onSaves(why ?: "A copy is on your phone or computer") } }
        val name = "Neon Tokyo saves ${java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.ROOT).format(java.util.Date())}.zip"
        return newChunkedResponse(Response.Status.OK, "application/zip", body).apply { addHeader("Content-Disposition", "attachment; filename=\"$name\""); addHeader("Cache-Control", "no-store") }
    }

    /** What the box had another of than the file last put back, changed for the file's, or back again. */
    private fun change(undo: Boolean): Response = awake {
        main.post { listener.onSaves("") }
        val (ok, said) = RetroBags.change(context, undo)
        main.post { listener.onSaves(said) }
        json(JSONObject().put("ok", ok).put("said", said).toString())
    }

    /** The saves in the zip sent put among the box's own ([RetroBags.putBack]). */
    private fun putBack(session: IHTTPSession): Response = awake {
        val size = session.headers["content-length"]?.toLongOrNull() ?: return@awake early(plain(Response.Status.BAD_REQUEST, "The file's size wasn't said"))
        main.post { listener.onSaves("") }
        var left = size
        // (no further than this request's own bytes: the connection goes on after them)
        val body = object : java.io.InputStream() {
            override fun read(): Int = if (left <= 0) -1 else session.inputStream.read().also { if (it >= 0) left-- }
            override fun read(b: ByteArray, off: Int, len: Int): Int = if (left <= 0) -1 else session.inputStream.read(b, off, minOf(len.toLong(), left).toInt()).also { if (it > 0) { left -= it; listener.onRequest() } }
        }
        val r = RetroBags.putBack(context, body)
        // (what wasn't read of it read first: answered over it, a phone's connection is cut before the answer)
        runCatching { val buf = ByteArray(1 shl 16); var n = 0L; while (n < 256_000_000L) { val k = body.read(buf); if (k < 0) break; n += k } }
        val said = listOfNotNull(r.plan?.let(RetroBags::words), r.problem).joinToString(" \u00B7 ")
        main.post { listener.onSaves(said) }
        fun row(name: String, console: String, what: String) = JSONObject().put("name", name).put("console", console).put("what", what)
        early(json(JSONObject().put("ok", r.plan != null).put("said", said)
            .put("rows", JSONArray().apply { r.plan?.rows?.take(200)?.forEach { put(row(it.name, it.console, it.what)) } })
            .put("others", JSONArray().apply { r.plan?.left?.filter { it.puts.isNotEmpty() }?.take(200)?.forEach { put(row(it.name, it.console, "The box has another")) } }).toString()))
    }

    private fun have(name: String, size: Long, path: String? = null): String {
        val clean = GameDrop.safeName(name)
        val same = if (clean.isBlank() || size <= 0L) null else GameDrop.list(context).firstOrNull { it.name == clean && it.bytes == size }
        // (and a file cut off before: the page goes on from the byte the box has)
        val from = if (same != null || clean.isBlank() || size <= 0L) 0L else GameDrop.partFrom(context, clean, size)
        // (a .7z: the console its folder says, else null and the page asks; the consoles it may be)
        val out = JSONObject().put("have", same != null).put("console", same?.kind?.folder ?: JSONObject.NULL).put("from", from)
        if (PackedGames.packed(clean)) {
            out.put("packed", true).put("said", ConsoleFolders.folderIn(path) ?: JSONObject.NULL)
            out.put("consoles", JSONArray(PackedGames.CARTRIDGES))
        }
        return out.toString()
    }

    /**
     * The box kept awake while a file arrives: a 4 GB disc over Wi-Fi takes minutes, and the box
     * going to sleep, or its Wi-Fi resting, under it would stop it half way.
     */
    private fun <T> awake(block: () -> T): T {
        val power = context.getSystemService(Context.POWER_SERVICE) as? android.os.PowerManager
        val wifi = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? android.net.wifi.WifiManager
        val cpu = runCatching { power?.newWakeLock(android.os.PowerManager.PARTIAL_WAKE_LOCK, "NeonTokyo:GameDrop")?.apply { setReferenceCounted(false); acquire(3 * 60 * 60_000L) } }.getOrNull()
        @Suppress("DEPRECATION")
        val net = runCatching {
            wifi?.createWifiLock(
                if (android.os.Build.VERSION.SDK_INT >= 29) android.net.wifi.WifiManager.WIFI_MODE_FULL_LOW_LATENCY else android.net.wifi.WifiManager.WIFI_MODE_FULL_HIGH_PERF,
                "NeonTokyo:GameDrop"
            )?.apply { setReferenceCounted(false); acquire() }
        }.getOrNull()
        main.post { listener.onReceiving(true) }
        try {
            return block()
        } finally {
            runCatching { if (cpu?.isHeld == true) cpu.release() }
            runCatching { if (net?.isHeld == true) net.release() }
            main.post { listener.onReceiving(false) }
        }
    }

    /**
     * One game: its name in "x-name" (encoded as a page's encodeURIComponent does), its bytes the
     * body. A file cut off before goes on with "x-from" (the byte it goes on from, as "/have" said)
     * and "x-total" (its whole size), its body the rest.
     */
    @Synchronized
    private fun receive(session: IHTTPSession): Response = awake { receiveAwake(session) }

    private fun receiveAwake(session: IHTTPSession): Response {
        val name = runCatching { java.net.URLDecoder.decode(session.headers["x-name"].orEmpty(), "UTF-8") }.getOrNull()
            ?.takeIf { it.isNotBlank() } ?: return early(plain(Response.Status.BAD_REQUEST, "The file had no name"))
        val body = session.headers["content-length"]?.toLongOrNull() ?: return early(plain(Response.Status.BAD_REQUEST, "The file's size wasn't said"))
        val from = session.headers["x-from"]?.toLongOrNull()?.coerceAtLeast(0L) ?: 0L
        val total = if (from > 0L) session.headers["x-total"]?.toLongOrNull() ?: (from + body) else body
        if (from > 0L && from + body != total) return early(plain(Response.Status.BAD_REQUEST, "The rest of the file doesn't add up"))
        val clean = GameDrop.safeName(name)
        // (a .7z's console: chosen on the page, else said by the folder it was sent from)
        val path = runCatching { java.net.URLDecoder.decode(session.headers["x-path"].orEmpty(), "UTF-8") }.getOrNull()
        val console = session.headers["x-console"]?.takeIf { it.isNotBlank() }?.let { runCatching { java.net.URLDecoder.decode(it, "UTF-8") }.getOrNull() }
            ?: ConsoleFolders.folderIn(path) ?: GameDropPage.wanted
        val i = synchronized(arrivals) {
            // (a file going on keeps its row, not one row per try)
            val was = arrivals.indexOfFirst { it.name == clean && it.total == total && !it.done }
            if (was >= 0) { arrivals[was] = arrivals[was].copy(got = from, problem = null, paused = false); was }
            else { arrivals += Arrival(clean, total, got = from, console = if (GameDrop.biosName(clean) != null) null else GameDrop.byEnding(clean) ?: console?.let(ConsoleFolders::folderFor)); arrivals.size - 1 }
        }
        update(i) { it }
        var problem: String? = null
        val kept = GameDrop.keep(
            context, name, total, session.inputStream,
            progress = { got -> update(i) { it.copy(got = got) } },
            why = { problem = it },
            resumable = true,
            from = from,
            console = console
        )
        return if (kept != null) {
            update(i) { it.copy(got = total, console = kept.kind.folder, done = true) }
            main.post { RetroLibrary.dropped(context) }
            json(JSONObject().put("ok", true).put("console", kept.kind.folder).toString())
        } else {
            // (cut off with a part kept, or told to go on from a part gone: the page tries again,
            // from where "/have" then says, and the row waits for it rather than saying it failed)
            val again = problem == GameDrop.STOPPED || problem == GameDrop.PART_GONE
            update(i) { if (again) it.copy(paused = true) else it.copy(problem = problem ?: "It didn't arrive") }
            // (what wasn't read of a refused file stays on the connection: closed with the answer)
            early(newFixedLengthResponse(Response.Status.OK, "application/json",
                JSONObject().put("ok", false).put("problem", problem ?: "It didn't arrive").put("again", again).toString()))
        }
    }

    private fun early(r: Response): Response = r.apply { addHeader("Connection", "close") }

    private fun resource(id: Int, mime: String): Response {
        val bytes = context.resources.openRawResource(id).use { it.readBytes() }
        return newFixedLengthResponse(Response.Status.OK, mime, bytes.inputStream(), bytes.size.toLong()).apply { addHeader("Cache-Control", "max-age=86400") }
    }

    private fun json(body: String): Response =
        newFixedLengthResponse(Response.Status.OK, "application/json", body).apply { addHeader("Cache-Control", "no-store") }

    private fun plain(status: Response.Status, text: String): Response = newFixedLengthResponse(status, MIME_PLAINTEXT, text)

    companion object {
        private const val PORT_START = 8094
        private const val PORT_END = 8104
        private const val READ_WAIT_MS = 30_000
        private const val TOKEN_CHARS = "abcdefghjkmnpqrstuvwxyz23456789"
        /** How many captures and clips each the page lists. */
        private const val MOST_SHOWN = 60
        private val random = SecureRandom()
        /** Where one capture's own page is, before its token. */
        private const val SHARE = "/c"
        /** The captures given out by a code, token to capture: gone with the OS app, never written down. */
        private val shares = java.util.concurrent.ConcurrentHashMap<String, String>()

        /** The token of [capture]'s own page (one each, the same as long as the box is on). */
        internal fun shareToken(capture: com.lumera.app.overlay.GameCapture.Capture): String {
            val k = (if (capture.clip) "v" else "p") + capture.uri.lastPathSegment
            shares.entries.firstOrNull { it.value == k }?.let { return it.key }
            return newToken().also { shares[it] = k }
        }

        /** The address of [token]'s page beside the page at [page]. */
        fun shareAddress(page: String, token: String): String = page.substringBeforeLast('/') + "$SHARE/$token"

        /** A new random token for a page's addresses. */
        fun newToken(): String = String(CharArray(5) { TOKEN_CHARS[random.nextInt(TOKEN_CHARS.length)] })

        /** Starts a page on the first free port; its address, or null without a network. Never on the main thread. */
        fun start(context: Context, listener: Listener, token: String = newToken()): Pair<GameDropServer, String>? {
            val ip = com.lumera.app.remote_input.NetworkUtils.getLocalIpAddress() ?: return null
            for (port in PORT_START..PORT_END) {
                try {
                    val s = GameDropServer(port, context.applicationContext, token, listener)
                    // (a read waits at most 30 s: a big disc takes minutes, but the phone sends
                    // without a pause, so a 30 s silence is a phone gone (its Wi-Fi lost, its
                    // screen dark). Before, with no limit, that read waited for ever and held
                    // every file after it; now the part that came is kept and the page goes on)
                    s.start(READ_WAIT_MS, true)
                    return s to "http://$ip:$port/$token"
                } catch (_: BindException) {
                    continue
                } catch (e: Exception) {
                    android.util.Log.w("GameDropServer", "port $port: ${e.message}")
                }
            }
            return null
        }
    }
}

/**
 * Neon Tokyo OS: the Add games page kept up between openings of its sheet. It goes on for
 * [LINGER_MS] after the sheet closes, longer while a file is still arriving, and keeps one token
 * for the box, so a computer's bookmark and a folder half sent go on when the sheet is closed or
 * opened again (function critic 10: the page died with its sheet, a new address each time).
 */
object GameDropPage {
    /** The console whose room the sheet was opened from, as its games' folder: what a file that doesn't say its own is taken for. */
    @Volatile var wanted: String? = null
    private const val LINGER_MS = 30 * 60_000L
    /** How long the page must have been quiet before it stops. */
    private const val QUIET_MS = 2 * 60_000L
    private const val PREFS = "neon_game_drop"
    private val main = Handler(Looper.getMainLooper())
    private var server: GameDropServer? = null
    private var address: String? = null
    @Volatile private var sheet: GameDropServer.Listener? = null
    @Volatile private var receiving = false
    @Volatile private var last: List<GameDropServer.Arrival> = emptyList()

    /** When the page was last asked for anything, or a file moved (uptime ms). */
    @Volatile private var lastHeard = 0L

    private fun heard() { lastHeard = android.os.SystemClock.uptimeMillis() }

    private val relay = object : GameDropServer.Listener {
        override fun onOpened() { heard(); sheet?.onOpened() }
        override fun onChanged(files: List<GameDropServer.Arrival>) { heard(); last = files; sheet?.onChanged(files) }
        override fun onReceiving(now: Boolean) { heard(); receiving = now; sheet?.onReceiving(now) }
        override fun onRequest() { heard() }
        override fun onShareOpened(share: String) { heard(); shareOpened?.invoke(share) }
        override fun onSaves(said: String) { heard(); sheet?.onSaves(said) }
    }

    /** Told as a capture's own page is opened on a phone, by its token (the viewer, while its code shows). */
    @Volatile private var shareOpened: ((String) -> Unit)? = null

    /**
     * [capture]'s own page put up and its address, or null with no network: the same server as
     * the Add games page, started if it isn't up, with a token of its own. Never on the main
     * thread. [opened] runs (on the main thread) as a phone opens it.
     */
    internal fun share(context: Context, capture: com.lumera.app.overlay.GameCapture.Capture, opened: () -> Unit): String? {
        val token = GameDropServer.shareToken(capture)
        shareOpened = { if (it == token) opened() }
        val page = synchronized(this) { up(context) } ?: return null
        heard()
        main.removeCallbacks(stopLater)
        if (sheet == null) main.postDelayed(stopLater, LINGER_MS)
        return GameDropServer.shareAddress(page, token)
    }

    /** The viewer's code is gone from the TV: the page stays up a while, for the phone still taking the file. */
    fun shareClosed() { shareOpened = null }

    private val stopLater: Runnable = object : Runnable {
        override fun run() {
            if (sheet != null) return
            // (and never between two files of a batch: only once it has been quiet a while;
            // function critic 11 found a long batch stopped between files)
            if (receiving || android.os.SystemClock.uptimeMillis() - lastHeard < QUIET_MS) { main.postDelayed(this, 60_000L); return }
            synchronized(this@GameDropPage) {
                server?.stop()
                server = null
                address = null
            }
            last = emptyList()
            android.util.Log.i("GameDrop", "page stopped (the sheet long closed)")
        }
    }

    /** The page for the sheet [listener] (its address, or null with no network); started if it isn't up. Never on the main thread. */
    @Synchronized
    fun open(context: Context, listener: GameDropServer.Listener): String? {
        main.removeCallbacks(stopLater)
        sheet = listener
        val was = server
        val page = up(context) ?: return null
        // (what came while the sheet was closed, shown again)
        val shown = last
        if (server === was && shown.isNotEmpty()) main.post { listener.onChanged(shown) }
        return page
    }

    /** The server's page address on the network the box is on now, started if it isn't up there; null with no network. */
    private fun up(context: Context): String? {
        val ip = com.lumera.app.remote_input.NetworkUtils.getLocalIpAddress() ?: return null
        val now = server
        if (now != null && now.isAlive && address?.contains("//$ip:") == true) return address
        now?.stop()
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val token = prefs.getString("token", null) ?: GameDropServer.newToken().also { prefs.edit().putString("token", it).apply() }
        val started = GameDropServer.start(context, relay, token) ?: return null
        server = started.first
        address = started.second
        last = emptyList()
        return address
    }

    /** The sheet closed: the page stays up a while for what is still on its way. */
    fun closed() {
        sheet = null
        main.removeCallbacks(stopLater)
        main.postDelayed(stopLater, LINGER_MS)
    }
}

/** The part of a file a browser asked for ("bytes=0-1", "bytes=500-", "bytes=-500"); null for the whole of it. */
internal object ByteRange {
    fun of(header: String?, size: Long): LongRange? {
        val said = header?.trim()?.takeIf { it.startsWith("bytes=") && ',' !in it }?.removePrefix("bytes=") ?: return null
        val from = said.substringBefore('-', "").trim()
        val to = said.substringAfter('-', "").trim()
        val range = when {
            from.isEmpty() -> to.toLongOrNull()?.takeIf { it > 0L }?.let { (size - it).coerceAtLeast(0L)..(size - 1) }
            else -> from.toLongOrNull()?.let { it..(to.toLongOrNull() ?: (size - 1)).coerceAtMost(size - 1) }
        } ?: return null
        return range.takeIf { !it.isEmpty() && it.first in 0L until size }
    }
}
