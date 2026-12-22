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
    }

    /** One file sent: how far it has come, and what the box made of it. */
    data class Arrival(
        val name: String,
        val total: Long,
        val got: Long = 0L,
        val console: String? = null,
        val done: Boolean = false,
        val problem: String? = null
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
        return when (uri.removePrefix(base)) {
            "", "/" -> if (session.method == Method.GET) {
                main.post { listener.onOpened() }
                newFixedLengthResponse(Response.Status.OK, "text/html; charset=utf-8", page).apply { addHeader("Cache-Control", "no-store") }
            } else plain(Response.Status.NOT_FOUND, "Not found")
            "/status" -> json(status())
            "/game" -> if (session.method == Method.POST) receive(session) else plain(Response.Status.NOT_FOUND, "Not found")
            // (asked by the page before it sends a file: one of the same name and size already here
            // isn't sent again, a 4 GB disc picked twice no longer crosses the network twice)
            "/have" -> json(have(session.parameters["name"]?.firstOrNull().orEmpty(), session.parameters["size"]?.firstOrNull()?.toLongOrNull() ?: -1L))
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

    private fun have(name: String, size: Long): String {
        val clean = GameDrop.safeName(name)
        val same = if (clean.isBlank() || size <= 0L) null else GameDrop.list(context).firstOrNull { it.name == clean && it.bytes == size }
        return JSONObject().put("have", same != null).put("console", same?.kind?.folder ?: JSONObject.NULL).toString()
    }

    /**
     * The box kept awake while a file arrives: a 4 GB disc over Wi-Fi takes minutes, and the box
     * going to sleep, or its Wi-Fi resting, under it would stop it half way.
     */
    private fun <T> awake(block: () -> T): T {
        val power = context.getSystemService(Context.POWER_SERVICE) as? android.os.PowerManager
        val wifi = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? android.net.wifi.WifiManager
        val cpu = runCatching { power?.newWakeLock(android.os.PowerManager.PARTIAL_WAKE_LOCK, "NeonTokyo:GameDrop")?.apply { setReferenceCounted(false); acquire(30 * 60_000L) } }.getOrNull()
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

    /** One game: its name in "x-name" (encoded as a page's encodeURIComponent does), its bytes the body. */
    @Synchronized
    private fun receive(session: IHTTPSession): Response = awake { receiveAwake(session) }

    private fun receiveAwake(session: IHTTPSession): Response {
        val name = runCatching { java.net.URLDecoder.decode(session.headers["x-name"].orEmpty(), "UTF-8") }.getOrNull()
            ?.takeIf { it.isNotBlank() } ?: return early(plain(Response.Status.BAD_REQUEST, "The file had no name"))
        val total = session.headers["content-length"]?.toLongOrNull() ?: return early(plain(Response.Status.BAD_REQUEST, "The file's size wasn't said"))
        val i = synchronized(arrivals) { arrivals += Arrival(GameDrop.safeName(name), total); arrivals.size - 1 }
        update(i) { it }
        var problem: String? = null
        val kept = GameDrop.keep(
            context, name, total, session.inputStream,
            progress = { got -> update(i) { it.copy(got = got) } },
            why = { problem = it }
        )
        return if (kept != null) {
            update(i) { it.copy(got = total, console = kept.kind.folder, done = true) }
            main.post { RetroLibrary.dropped(context) }
            json(JSONObject().put("ok", true).put("console", kept.kind.folder).toString())
        } else {
            update(i) { it.copy(problem = problem ?: "It didn't arrive") }
            // (what wasn't read of a refused file stays on the connection: closed with the answer)
            early(newFixedLengthResponse(Response.Status.OK, "application/json", JSONObject().put("ok", false).put("problem", problem ?: "It didn't arrive").toString()))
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
        private const val TOKEN_CHARS = "abcdefghjkmnpqrstuvwxyz23456789"
        private val random = SecureRandom()

        /** Starts a page on the first free port; its address, or null without a network. Never on the main thread. */
        fun start(context: Context, listener: Listener): Pair<GameDropServer, String>? {
            val ip = com.lumera.app.remote_input.NetworkUtils.getLocalIpAddress() ?: return null
            val token = String(CharArray(5) { TOKEN_CHARS[random.nextInt(TOKEN_CHARS.length)] })
            for (port in PORT_START..PORT_END) {
                try {
                    val s = GameDropServer(port, context.applicationContext, token, listener)
                    // (no read timeout: a big disc may take minutes, and the phone sends without a pause)
                    s.start(0, true)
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
