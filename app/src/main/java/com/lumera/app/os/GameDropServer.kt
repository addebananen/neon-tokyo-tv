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
            "/capture" -> capture(session.parameters["k"]?.firstOrNull().orEmpty(), thumb = false)
            "/thumb" -> capture(session.parameters["k"]?.firstOrNull().orEmpty(), thumb = true)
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

    /** One capture or clip whole, as a file to keep, or its small picture ([thumb]). */
    private fun capture(k: String, thumb: Boolean): Response {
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
        val res = if (size > 0) newFixedLengthResponse(Response.Status.OK, mime, input, size) else newChunkedResponse(Response.Status.OK, mime, input)
        return res.apply { addHeader("Content-Disposition", "attachment; filename=\"${name.replace("\"", "")}\"") }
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
            ?: ConsoleFolders.folderIn(path)
        val i = synchronized(arrivals) {
            // (a file going on keeps its row, not one row per try)
            val was = arrivals.indexOfFirst { it.name == clean && it.total == total && !it.done }
            if (was >= 0) { arrivals[was] = arrivals[was].copy(got = from, problem = null, paused = false); was }
            else { arrivals += Arrival(clean, total, got = from); arrivals.size - 1 }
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
    }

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
        val ip = com.lumera.app.remote_input.NetworkUtils.getLocalIpAddress() ?: return null
        val up = server
        if (up != null && up.isAlive && address?.contains("//$ip:") == true) {
            // (what came while the sheet was closed, shown again)
            val shown = last
            if (shown.isNotEmpty()) main.post { listener.onChanged(shown) }
            return address
        }
        up?.stop()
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
