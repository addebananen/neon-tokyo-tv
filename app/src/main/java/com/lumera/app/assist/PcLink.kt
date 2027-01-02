package com.lumera.app.assist

import android.content.Context
import android.os.SystemClock
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.lumera.app.os.NeonOs
import com.lumera.app.data.SecureStore
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

/**
 * The owner's PCs, in touch by themselves: a small program there (native/neon-pc) starts with
 * Windows and calls the TV, so the TV knows that the PC is awake, what games it has, and can start
 * one. Only PCs paired here with six digits are let in, and a door is open at all only while there
 * is one, or while somebody pairs. Nothing but a game from the PC's own list can be started, and the
 * PC put to sleep.
 */
internal object PcLink {
    private const val TAG = "PcLink"
    data class Pc(val id: String, val name: String, val key: String, val mac: String?)
    data class PcGame(val id: String, val title: String, val store: String)
    class Live(val pc: Pc, val line: PcTalk.Line, val socket: Socket, @Volatile var games: List<PcGame> = emptyList(), @Volatile var streams: Boolean = false)
    /** A PC at the door with [digits] to compare. */
    class AtDoor(val name: String, val digits: String, internal val said: CompletableFuture<Boolean>)

    /** The PCs it knows, for what draws them; [awake]: the ones that are in touch now. */
    var known by mutableStateOf<List<Pc>>(emptyList())
        private set
    var awake by mutableStateOf<Set<String>>(emptySet())
        private set
    var door by mutableStateOf<AtDoor?>(null)
        private set
    /** Its pairing page is up: a PC it does not know may knock. */
    @Volatile var pairs = false
        private set

    private val live = ConcurrentHashMap<String, Live>()
    private val told = ConcurrentHashMap<String, List<PcGame>>()
    private val asks = ConcurrentHashMap<Int, CompletableDeferred<Boolean>>()
    private val n = AtomicInteger()
    private val knocking = AtomicInteger()
    /** Those that have not shown yet who they are, by address: one each, so nobody holds the door for the others. */
    private val outside = ConcurrentHashMap.newKeySet<String>()
    private val pairsNow = java.util.concurrent.atomic.AtomicBoolean()
    private var box: Context? = null
    private var server: ServerSocket? = null
    private var shout: DatagramSocket? = null
    private val main = android.os.Handler(android.os.Looper.getMainLooper())

    @Volatile private var kept: android.content.SharedPreferences? = null
    private fun store(c: Context) = kept ?: synchronized(this) { kept ?: SecureStore.open(c.applicationContext, "neon_pc_link").also { kept = it } }
    private val me: String by lazy { val s = store(box!!); s.getString("me", null) ?: PcTalk.hex(PcTalk.random(8)).also { s.edit().putString("me", it).apply() } }

    fun start(c: Context) {
        if (!NeonOs.box) return
        box = c.applicationContext
        thread(name = "pc-link") { val l = read(c); l.forEach { p -> told[p.id] = list(runCatching { JSONArray(store(c).getString("games|${p.id}", "[]")) }.getOrNull()) }; main.post { known = l; AssistLibrary.forget() }; if (l.isNotEmpty()) open() }
    }

    fun stop() { close(); box = null }

    private fun read(c: Context): List<Pc> = runCatching { val a = JSONArray(store(c).getString("pcs", "[]")); (0 until a.length()).map { a.getJSONObject(it).let { o -> Pc(o.getString("id"), o.getString("name"), o.getString("key"), o.optString("mac").ifEmpty { null }) } } }.getOrDefault(emptyList())
    private fun keep(l: List<Pc>) {
        val c = box ?: return
        store(c).edit().putString("pcs", JSONArray().apply { l.forEach { put(JSONObject().put("id", it.id).put("name", it.name).put("key", it.key).put("mac", it.mac.orEmpty())) } }.toString()).apply()
        main.post { known = l }
    }

    /** The pairing page comes and goes. */
    fun pairing(on: Boolean) {
        pairs = on
        door?.said?.complete(false)
        door = null
        thread(name = "pc-link") { if (on) open() else if (known.isEmpty()) close() }
    }
    fun answer(yes: Boolean) { door?.said?.complete(yes); door = null }

    fun forget(id: String) { box?.let { store(it).edit().remove("games|$id").apply() }; told.remove(id); keep(read(box ?: return).filter { it.id != id }); live.remove(id)?.socket?.close(); seen() }

    @Synchronized private fun open() {
        if (server != null || box == null) return
        val s = runCatching { ServerSocket().apply { reuseAddress = true; bind(InetSocketAddress(PcTalk.PORT), 8) } }.onFailure { Log.w(TAG, "no door: ${it.message}") }.getOrNull() ?: return
        val u = runCatching { DatagramSocket(null).apply { reuseAddress = true; broadcast = true; bind(InetSocketAddress(PcTalk.PORT)) } }.getOrNull()
        server = s; shout = u
        thread(name = "pc-link-door") { while (!s.isClosed) { val g = runCatching { s.accept() }.getOrNull() ?: break; if (knocking.get() >= 8 || !outside.add(g.inetAddress?.hostAddress.orEmpty())) g.close() else thread(name = "pc-link-call") { take(g) } } }
        if (u != null) thread(name = "pc-link-ear") {
            val b = ByteArray(128)
            while (!u.isClosed) runCatching {
                val p = DatagramPacket(b, b.size); u.receive(p)
                val w = String(p.data, 0, p.length, Charsets.US_ASCII).split(' ')
                // (a PC it does not know hears nothing, unless somebody here is pairing)
                if (w.size == 3 && w[0] == "NEONTOKYO?" && w[1] == "1" && (pairs || known.any { it.id == w[2] })) { val a = "NEONTOKYO! 1 $me ${PcTalk.PORT} ${if (pairs) 1 else 0}".toByteArray(); u.send(DatagramPacket(a, a.size, p.socketAddress)) }
            }
        }
        Log.i(TAG, "the door is open: ${known.size} known")
    }

    @Synchronized private fun close() {
        runCatching { server?.close() }; runCatching { shout?.close() }
        server = null; shout = null
        live.values.forEach { runCatching { it.socket.close() } }
        live.clear(); seen()
    }

    private fun seen() { val a = live.keys.toSet(); main.post { awake = a }; AssistLibrary.forget() }

    private fun take(s: Socket) {
        var counted = true; knocking.incrementAndGet()
        val from = s.inetAddress?.hostAddress.orEmpty()
        // (eight seconds to say who it is, all in all: not eight for every byte)
        val late = Runnable { runCatching { s.close() } }
        main.postDelayed(late, 8_000)
        fun through() { main.removeCallbacks(late); if (counted) { counted = false; outside.remove(from); knocking.decrementAndGet() } }
        try {
            s.tcpNoDelay = true; s.soTimeout = 8_000
            val i = s.getInputStream().buffered(); val o = s.getOutputStream()
            val g = PcTalk.guest(i)
            if (g.pairs) {
                if (!pairs || g.id.isEmpty() || !pairsNow.compareAndSet(false, true)) { PcTalk.no(o); return }
                main.removeCallbacks(late)
                s.soTimeout = 130_000
                try {
                val key = PcTalk.pair(i, o, g, me) { digits -> val f = CompletableFuture<Boolean>(); main.post { door = AtDoor(g.name, digits, f) }; runCatching { f.get(120, TimeUnit.SECONDS) }.getOrDefault(false) }
                if (key != null) { keep(read(box ?: return).filter { it.id != g.id } + Pc(g.id, g.name, PcTalk.hex(key), null)); Log.i(TAG, "a PC is paired") }
                } finally { pairsNow.set(false); main.post { door = null } }
                return
            }
            val pc = known.firstOrNull { it.id == g.id } ?: return PcTalk.no(o)
            val line = PcTalk.meet(i, o, g, me, PcTalk.unhex(pc.key))
            through()
            // (it says something every 25 seconds: three missed, and it is asleep)
            s.soTimeout = 75_000
            val l = Live(pc, line, s)
            live.put(pc.id, l)?.socket?.close()
            seen()
            Log.i(TAG, "a PC is in touch")
            while (true) hear(l, line.hear())
        } catch (e: Exception) { Log.i(TAG, "a call ended: ${e.message}") } finally {
            through()
            runCatching { s.close() }
            if (live.values.removeIf { it.socket === s }) seen()
        }
    }

    private fun list(a: JSONArray?): List<PcGame> = if (a == null) emptyList() else (0 until minOf(a.length(), 2_000)).mapNotNull { a.optJSONObject(it)?.let { o -> PcGame(o.optString("id"), o.optString("title").take(90), o.optString("store")) } }.filter { it.id.isNotEmpty() && it.title.isNotBlank() }

    private fun hear(l: Live, m: JSONObject) {
        when (m.optString("t")) {
            "hi" -> {
                l.streams = m.optBoolean("streams")
                val name = m.optString("name").take(40).ifBlank { l.pc.name }; val mac = m.optString("mac").takeIf { MAC.matches(it) } ?: l.pc.mac
                if (name != l.pc.name || mac != l.pc.mac) box?.let { c -> keep(read(c).map { if (it.id == l.pc.id) it.copy(name = name, mac = mac) else it }) }
            }
            "games" -> { val a = m.optJSONArray("games") ?: return; val before = told[l.pc.id]; l.games = list(a); told[l.pc.id] = l.games; if (before != l.games) Assist.learnSoon(); box?.let { store(it).edit().putString("games|${l.pc.id}", a.toString()).apply() }; Log.i(TAG, "${l.games.size} games on the PC"); AssistLibrary.forget() }
            "did" -> asks.remove(m.optInt("q"))?.complete(m.optBoolean("ok"))
            "beat" -> l.line.say(JSONObject().put("t", "beat"))
        }
    }

    /** Every game on the PCs it knows: a PC that sleeps has the ones it told of last, and is woken for them. */
    val games: List<Pair<Pc, PcGame>> get() = known.flatMap { p -> (live[p.id]?.games?.takeIf { it.isNotEmpty() } ?: told[p.id].orEmpty()).map { p to it } }
    /** The game by its key; of several PCs that have it, one that is awake. */
    fun find(key: String): Pair<Pc, PcGame>? { val all = games; val it = all.firstOrNull { (p, g) -> key(p, g) == key } ?: return null; return if (awake(it.first)) it else all.firstOrNull { (p, g) -> awake(p) && g.title.equals(it.second.title, true) } ?: it }
    fun key(p: Pc, g: PcGame) = "link:${p.id}:${g.id}"
    fun awake(p: Pc) = live.containsKey(p.id)
    fun streams(pc: Pc) = live[pc.id]?.streams == true

    private suspend fun ask(id: String, m: JSONObject): Boolean {
        val l = live[id] ?: return false
        val q = n.incrementAndGet(); val d = CompletableDeferred<Boolean>()
        asks[q] = d
        return try {
            val said = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { runCatching { l.line.say(m.put("q", q)) }.isSuccess }
            val a = if (said) withTimeoutOrNull(if (m.optString("t") == "ping") 2_500L else 6_000L) { d.await() } else null
            // (no answer at all: it sleeps, whatever the line says)
            if (a == null) gone(l)
            a == true
        } finally { asks.remove(q) }
    }
    private fun gone(l: Live) { kotlin.concurrent.thread(name = "pc-link-gone") { runCatching { l.socket.close() } }; if (live.remove(l.pc.id, l)) seen() }

    /** It answers now: a PC put to sleep by its own button keeps its line open a while. */
    suspend fun answers(pc: Pc) = ask(pc.id, JSONObject().put("t", "ping"))
    suspend fun play(pc: Pc, g: PcGame) = ask(pc.id, JSONObject().put("t", "start").put("id", g.id))
    suspend fun sleep(pc: Pc): Boolean { val l = live[pc.id]; return ask(pc.id, JSONObject().put("t", "sleep")).also { if (it && l != null) gone(l) } }

    /** Wakes [pc] and waits until it has called, [forMs] at most. */
    suspend fun wake(pc: Pc, forMs: Long = 90_000L): Boolean {
        val mac = pc.mac ?: return live.containsKey(pc.id)
        val from = SystemClock.elapsedRealtime(); var sent = -9_999L
        while (!live.containsKey(pc.id)) {
            val t = SystemClock.elapsedRealtime() - from
            if (t > forMs) return false
            if (t - sent > 3_000) { sent = t; kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { com.lumera.app.os.PcWake.send(com.lumera.app.os.PcWake.Known(pc.id, pc.name, emptyList(), com.lumera.app.os.PcWakeText.mac(mac))) } }
            kotlinx.coroutines.delay(400)
        }
        return true
    }

    private val MAC = Regex("(?:[0-9A-Fa-f]{2}:){5}[0-9A-Fa-f]{2}")

    /** For the pictures. */
    internal fun pretend(digits: String?) { door = digits?.let { AtDoor("Spelrummet", it, CompletableFuture()) }; if (digits == null) { known = listOf(Pc("x", "Spelrummet", "", null)); awake = setOf("x"); told["x"] = listOf("Hades", "Forza Horizon 5", "Celeste").map { PcGame("steam:$it", it, "Steam") } } }
}
