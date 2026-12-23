package com.lumera.app.os

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Neon Tokyo OS: the PCs in the house that stream games (Apollo or Sunshine, the hosts Moonlight
 * plays from). They say so on the network ("_nvstream._tcp"), and each one's own small page
 * (port 47989, /serverinfo) says its name and whether it is free or already streaming a game; no
 * pairing is needed to read it. The "Play from your PC" sheet lists them; a PC Moonlight already
 * knows is started straight from there (Moonlight's own launcher shortcut way in, with the PC and
 * the app by name), one it doesn't yet opens Moonlight to pair it once.
 */
class PcFinder(private val context: Context) {
    /** A PC found on the network. */
    data class Pc(val name: String, val address: String, val state: State, val game: String? = null, val host: String? = null, val ms: Int? = null) {
        enum class State { Ready, Playing, Seen }
    }

    val found = mutableStateListOf<Pc>()
    var looking by mutableStateOf(false)
        private set

    private val main = Handler(Looper.getMainLooper())
    private val nsd = context.applicationContext.getSystemService(NsdManager::class.java)
    private var listener: NsdManager.DiscoveryListener? = null

    fun start() {
        if (OsGames.demo) {
            found.clear()
            found += Pc("Gaming PC", "192.168.1.20", Pc.State.Ready, host = "Apollo", ms = 1)
            found += Pc("Studio PC", "192.168.1.31", Pc.State.Playing, game = "Steam Big Picture", host = "Sunshine", ms = 6)
            looking = true
            Log.i(TAG, "demo: 2 PCs")
            return
        }
        val manager = nsd ?: return
        val l = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(serviceType: String) { main.post { looking = true } }
            override fun onDiscoveryStopped(serviceType: String) { main.post { looking = false } }
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) { Log.w(TAG, "discovery failed $errorCode"); main.post { looking = false } }
            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {}
            override fun onServiceLost(service: NsdServiceInfo) {}
            override fun onServiceFound(service: NsdServiceInfo) {
                // (one resolve at a time is all older Androids take: the rest wait their turn)
                synchronized(waiting) { waiting += service }
                resolveNext()
            }
        }
        listener = l
        runCatching { manager.discoverServices(TYPE, NsdManager.PROTOCOL_DNS_SD, l) }.onFailure { Log.w(TAG, "discover: ${it.message}") }
    }

    fun stop() {
        val l = listener ?: return
        listener = null
        runCatching { nsd?.stopServiceDiscovery(l) }
    }

    private val waiting = ArrayList<NsdServiceInfo>()
    @Volatile private var resolving = false

    @Suppress("DEPRECATION")
    private fun resolveNext() {
        val manager = nsd ?: return
        val next = synchronized(waiting) {
            if (resolving || waiting.isEmpty()) return
            resolving = true
            waiting.removeAt(0)
        }
        runCatching {
            manager.resolveService(next, object : NsdManager.ResolveListener {
                override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) { resolving = false; resolveNext() }
                override fun onServiceResolved(info: NsdServiceInfo) {
                    resolving = false
                    val address = info.host?.hostAddress
                    if (address != null) kotlin.concurrent.thread(name = "pc-info") { read(info.serviceName, address) }
                    resolveNext()
                }
            })
        }.onFailure { resolving = false }
    }

    /** Reads the PC's own page and lists it (once, by address). */
    private fun read(fallbackName: String, address: String) {
        val xml = serverInfo(address)
        val pc = (if (xml == null) Pc(fallbackName, address, Pc.State.Seen) else parse(xml, fallbackName, address))
            .copy(ms = if (xml == null) null else away(address))
        Log.i(TAG, "found ${pc.name} at $address: ${pc.state}, ${pc.ms ?: "?"} ms")
        main.post {
            val i = found.indexOfFirst { it.address == address }
            if (i >= 0) found[i] = pc else found += pc
        }
    }

    companion object {
        private const val TAG = "PcFinder"
        const val TYPE = "_nvstream._tcp"
        private const val MOONLIGHT_TRAMPOLINE = "com.limelight.ShortcutTrampoline"

        /** The PC's own page: its name, its state and what it plays, without any pairing. */
        fun serverInfo(address: String): String? = runCatching {
            val c = java.net.URL("http://$address:47989/serverinfo?uniqueid=0123456789ABCDEF").openConnection() as java.net.HttpURLConnection
            c.connectTimeout = 2_500
            c.readTimeout = 3_000
            try { if (c.responseCode == 200) c.inputStream.bufferedReader().use { it.readText() } else null } finally { c.disconnect() }
        }.getOrNull()

        /**
         * How far the PC is on the network, in ms: the middle of five connections to its streaming
         * port (each one there and back). A cable says 1 or 2; Wi-Fi in the next room 5 to 15.
         */
        fun away(address: String): Int? {
            val times = (1..5).mapNotNull {
                runCatching {
                    java.net.Socket().use { s ->
                        val t0 = System.nanoTime()
                        s.connect(java.net.InetSocketAddress(address, 47989), 1_500)
                        System.nanoTime() - t0
                    }
                }.getOrNull()
            }
            return middleMs(times)
        }

        /** The middle of [nanos], in whole ms (at least 1), or null with none. */
        internal fun middleMs(nanos: List<Long>): Int? =
            nanos.sorted().getOrNull(nanos.size / 2)?.let { ((it + 500_000L) / 1_000_000L).toInt().coerceAtLeast(1) }

        /** Whether the box itself is on a cable (true), on Wi-Fi (false), or neither is known (null). */
        fun boxOnCable(context: Context): Boolean? = runCatching {
            if (OsGames.demo) return@runCatching true
            val cm = context.applicationContext.getSystemService(android.net.ConnectivityManager::class.java)
            val caps = cm?.getNetworkCapabilities(cm.activeNetwork) ?: return@runCatching null
            when {
                caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_ETHERNET) -> true
                caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI) -> false
                else -> null
            }
        }.getOrNull()

        /**
         * Whether the box's Wi-Fi is on 5 GHz or more with a link of about 400 Mbps or faster (Wi-Fi 5/6
         * near the router): enough for a 1440p stream. False on a cable or unknown.
         */
        fun fastWifi(context: Context): Boolean = runCatching {
            if (OsGames.demo) return@runCatching false
            val cm = context.applicationContext.getSystemService(android.net.ConnectivityManager::class.java)
            val caps = cm?.getNetworkCapabilities(cm.activeNetwork) ?: return@runCatching false
            if (!caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI)) return@runCatching false
            val info = (if (android.os.Build.VERSION.SDK_INT >= 29) caps.transportInfo as? android.net.wifi.WifiInfo else null)
                ?: @Suppress("DEPRECATION") context.applicationContext.getSystemService(android.net.wifi.WifiManager::class.java)?.connectionInfo
                ?: return@runCatching false
            // (with a margin either way, so a link wavering round 400 Mbps never flips the stream
            // between 1440p and 1080p, each flip a rewrite of Moonlight's settings; function critic 7)
            val fast = info.frequency >= 4_900 && if (lastFast) info.linkSpeed >= 300 else info.linkSpeed >= 450
            lastFast = fast
            fast
        }.getOrDefault(false)

        /** What [fastWifi] said last (its margin). */
        @Volatile private var lastFast = false

        /** One PC from its page's XML. */
        fun parse(xml: String, fallbackName: String, address: String): Pc {
            fun tag(t: String) = Regex("<$t>([^<]*)</$t>").find(xml)?.groupValues?.get(1)?.trim()?.takeIf { it.isNotEmpty() }
            val name = tag("hostname") ?: fallbackName
            val state = tag("state").orEmpty()
            val game = tag("currentgame")?.takeIf { it != "0" }
            val busy = state.endsWith("BUSY") || game != null
            val host = when {
                xml.contains("Apollo", ignoreCase = true) -> "Apollo"
                state.startsWith("SUNSHINE") -> "Sunshine"
                else -> null
            }
            return Pc(name, address, if (busy) Pc.State.Playing else Pc.State.Ready, if (busy) "a game" else null, host)
        }

        /** The Moonlight on the box, or null. */
        fun moonlight(context: Context): String? =
            OsGames.services.first { it.name == "Moonlight" }.packages.firstOrNull { p ->
                runCatching { context.packageManager.getPackageInfo(p, 0) }.isSuccess
            }

        /**
         * Starts [pc] in Moonlight: its PC's [app] ("Desktop", "Steam Big Picture") straight away
         * where Moonlight knows the PC (paired), else Moonlight's own list to pair it. False with
         * no Moonlight on the box.
         */
        fun play(context: Context, pc: String, app: String? = "Desktop", known: Boolean): Boolean {
            val pkg = moonlight(context) ?: return false
            val intent = if (known) Intent().apply {
                component = ComponentName(pkg, MOONLIGHT_TRAMPOLINE)
                putExtra("Name", pc)
                if (app != null) putExtra("AppName", app)
            } else context.packageManager.getLaunchIntentForPackage(pkg) ?: return false
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            // (Moonlight set up for the box first, the first time only)
            MoonlightTune.thenStart(context, pkg) {
                val ok = runCatching { context.startActivity(intent) }.isSuccess
                Log.i(TAG, "play $pc (${app ?: "its list"}) known=$known started=$ok")
            }
            return true
        }
    }
}
