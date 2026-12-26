package com.lumera.app.os.share

import android.content.Context
import android.net.wifi.WifiManager
import android.os.Build
import android.util.Log
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.MulticastSocket
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder

/**
 * Neon Tokyo OS: a small DIAL server (dial-multiscreen.org), so the box shows up under Cast in the
 * YouTube app on any phone on the same Wi-Fi, the way smart TVs do, with nothing to install.
 *
 * The phone looks for TVs with an SSDP search for [DIAL_ST], reads our device description (its
 * Application-URL header says where apps live) and the state of the "YouTube" app, then launches it
 * with `POST /apps/YouTube` and a body of `pairingCode=...&theme=cl&...`. [onLaunch] gets that code;
 * YtCast registers it with YouTube for the box's lounge, and from then on the phone drives the box
 * through that lounge (open a video, pause, seek, volume) as with "Link with TV code".
 *
 * Ported from SmartTube's DialServer (yuliskov/SmartTube, MIT licence, Copyright (c) 2020-present
 * yuliskov), in Kotlin, on its own port so it never meets the phone remote's 8765.
 */
class DialServer(
    context: Context,
    private val udn: String,
    private val friendlyName: () -> String,
    private val onLaunch: (pairingCode: String) -> Unit,
) {
    private val app = context.applicationContext
    private var lock: WifiManager.MulticastLock? = null
    @Volatile private var ssdp: MulticastSocket? = null
    @Volatile private var http: ServerSocket? = null
    @Volatile private var running = false
    @Volatile private var appRunning = false
    private val ssdpWait = RetryWait()
    private val httpWait = RetryWait()

    /** On another network, or on one at last: the searches are listened for there. */
    private val rejoin: () -> Unit = {
        ssdpWait.poke()
        httpWait.poke()
        runCatching { ssdp?.close() }
    }

    fun start() {
        if (running) return
        running = true
        // Wi-Fi drops multicast to save power unless someone holds this (a cable needs none)
        runCatching {
            val wifi = app.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            lock = wifi?.createMulticastLock(TAG)?.apply { setReferenceCounted(false); acquire() }
        }.onFailure { Log.w(TAG, "No multicast lock: ${it.message}") }
        Thread(::runHttp, "DialHttp").apply { isDaemon = true }.start()
        Thread(::runSsdp, "DialSsdp").apply { isDaemon = true }.start()
        NetChange.watch(app, rejoin)
    }

    fun stop() {
        running = false
        NetChange.unwatch(rejoin)
        ssdpWait.poke()
        httpWait.poke()
        runCatching { ssdp?.close() }
        runCatching { http?.close() }
        runCatching { lock?.takeIf { it.isHeld }?.release() }
        appRunning = false
    }

    /** The phone's YouTube app left (it stops the app it started): next time it asks, we're free again. */
    fun appStopped() { appRunning = false }

    // SSDP: answer searches for a DIAL device (and "everything")

    // (again after a failure: Home is up before the network at boot, and the join has none to join
    // on then. The box was missing from the phone's Cast list until its next start)
    private fun runSsdp() {
        while (running) {
            listenForSearches()
            if (running) ssdpWait.await()
        }
    }

    private fun listenForSearches() {
        var made: MulticastSocket? = null
        try {
            val socket = MulticastSocket(null).also { made = it }.apply {
                reuseAddress = true
                bind(InetSocketAddress(SSDP_PORT))
                @Suppress("DEPRECATION") joinGroup(InetAddress.getByName(SSDP_ADDRESS))
            }
            ssdp = socket
            ssdpWait.worked()
            Log.i(TAG, "SSDP listening as ${friendlyName()}")
            val buffer = ByteArray(2048)
            while (running) {
                val packet = DatagramPacket(buffer, buffer.size)
                socket.receive(packet)
                val request = String(packet.data, 0, packet.length, Charsets.UTF_8)
                if (!request.startsWith("M-SEARCH")) continue
                val st = header(request, "ST")
                if (st != DIAL_ST && st != "ssdp:all") continue
                answer(packet.address, packet.port)
            }
        } catch (e: Exception) {
            if (running) Log.w(TAG, "SSDP stopped: ${e.message}")
        } finally {
            runCatching { made?.close() }
        }
    }

    private fun answer(to: InetAddress, port: Int) {
        val ip = localIp() ?: return
        val reply = "HTTP/1.1 200 OK\r\n" +
            "CACHE-CONTROL: max-age=1800\r\n" +
            "EXT:\r\n" +
            "LOCATION: http://$ip:$PORT/dd.xml\r\n" +
            "SERVER: Linux/${Build.VERSION.RELEASE} UPnP/1.0 NeonTokyo/1.0\r\n" +
            "ST: $DIAL_ST\r\n" +
            "USN: uuid:$udn::$DIAL_ST\r\n" +
            "BOOTID.UPNP.ORG: 1\r\n\r\n"
        val data = reply.toByteArray(Charsets.UTF_8)
        runCatching { DatagramSocket().use { it.send(DatagramPacket(data, data.size, to, port)) } }
            .onFailure { Log.w(TAG, "SSDP reply failed: ${it.message}") }
    }

    // HTTP: the device description, the YouTube app's state, launching it

    private fun runHttp() {
        while (running) {
            serve()
            if (running) httpWait.await()
        }
    }

    private fun serve() {
        var made: ServerSocket? = null
        try {
            val server = ServerSocket().also { made = it }.apply { reuseAddress = true; bind(InetSocketAddress(PORT)) }
            http = server
            httpWait.worked()
            Log.i(TAG, "HTTP listening on $PORT")
            while (running) {
                val client = server.accept()
                Thread({ handle(client) }, "DialClient").apply { isDaemon = true }.start()
            }
        } catch (e: Exception) {
            if (running) Log.w(TAG, "HTTP stopped: ${e.message}")
        } finally {
            runCatching { made?.close() }
        }
    }

    private fun handle(client: Socket) {
        runCatching {
            client.use { socket ->
                socket.soTimeout = 10_000
                val reader = BufferedReader(InputStreamReader(socket.getInputStream(), Charsets.UTF_8))
                val parts = reader.readLine()?.split(" ") ?: return
                if (parts.size < 2) return
                val method = parts[0]
                val path = parts[1]
                var length = 0
                while (true) {
                    val line = reader.readLine() ?: break
                    if (line.isEmpty()) break
                    val colon = line.indexOf(':')
                    if (colon > 0 && line.substring(0, colon).trim().equals("Content-Length", ignoreCase = true)) {
                        length = line.substring(colon + 1).trim().toIntOrNull() ?: 0
                    }
                }
                val body = if (length in 1..MAX_BODY) {
                    val chars = CharArray(length)
                    var read = 0
                    while (read < length) {
                        val n = reader.read(chars, read, length - read)
                        if (n < 0) break
                        read += n
                    }
                    String(chars, 0, read)
                } else ""

                val out = socket.getOutputStream()
                val base = "http://${localIp() ?: "127.0.0.1"}:$PORT"
                val appPath = "/apps/$APP"
                when {
                    method == "GET" && path.startsWith("/dd.xml") ->
                        respond(out, "200 OK", "text/xml; charset=utf-8", description(), mapOf("Application-URL" to "$base/apps/"))
                    method == "GET" && bare(path) == appPath ->
                        respond(out, "200 OK", "text/xml; charset=utf-8", appState(), emptyMap())
                    method == "POST" && bare(path) == appPath -> {
                        val code = form(body)["pairingCode"]
                        appRunning = true
                        respond(out, "201 Created", null, null, mapOf("Location" to "$base$appPath/run"))
                        Log.i(TAG, "YouTube launched from a phone, pairing code ${if (code.isNullOrBlank()) "missing" else "sent"}")
                        if (!code.isNullOrBlank()) onLaunch(code)
                    }
                    method == "DELETE" && path.startsWith(appPath) -> {
                        appRunning = false
                        respond(out, "200 OK", null, null, emptyMap())
                    }
                    else -> respond(out, "404 Not Found", null, null, emptyMap())
                }
            }
        }.onFailure { Log.d(TAG, "Client: ${it.message}") }
    }

    private fun description() = """<?xml version="1.0"?>
<root xmlns="urn:schemas-upnp-org:device-1-0">
  <specVersion><major>1</major><minor>0</minor></specVersion>
  <device>
    <deviceType>urn:dial-multiscreen-org:device:dial:1</deviceType>
    <friendlyName>${xml(friendlyName())}</friendlyName>
    <manufacturer>Neon Tokyo</manufacturer>
    <modelName>${xml(Build.MODEL)}</modelName>
    <UDN>uuid:$udn</UDN>
  </device>
</root>"""

    private fun appState() = """<?xml version="1.0" encoding="UTF-8"?>
<service xmlns="urn:dial-multiscreen-org:schemas:dial" dialVer="1.7">
  <name>$APP</name>
  <options allowStop="false"/>
  <state>${if (appRunning) "running" else "stopped"}</state>
</service>"""

    private fun respond(out: OutputStream, status: String, type: String?, body: String?, headers: Map<String, String>) {
        val data = body?.toByteArray(Charsets.UTF_8) ?: ByteArray(0)
        val head = StringBuilder("HTTP/1.1 ").append(status).append("\r\n")
        headers.forEach { (k, v) -> head.append(k).append(": ").append(v).append("\r\n") }
        if (type != null) head.append("Content-Type: ").append(type).append("\r\n")
        head.append("Access-Control-Allow-Origin: *\r\n")
        head.append("Content-Length: ").append(data.size).append("\r\n")
        head.append("Connection: close\r\n\r\n")
        out.write(head.toString().toByteArray(Charsets.UTF_8))
        out.write(data)
        out.flush()
    }

    companion object {
        private const val TAG = "DialServer"
        private const val SSDP_ADDRESS = "239.255.255.250"
        private const val SSDP_PORT = 1900
        const val DIAL_ST = "urn:dial-multiscreen-org:service:dial:1"
        private const val APP = "YouTube"
        /** Our own port (the phone remote has 8765, AirPlay 7000+). */
        const val PORT = 56790
        private const val MAX_BODY = 16 * 1024

        internal fun header(message: String, name: String): String? = message.split("\r\n").firstNotNullOfOrNull { line ->
            val colon = line.indexOf(':')
            if (colon > 0 && line.substring(0, colon).trim().equals(name, ignoreCase = true)) line.substring(colon + 1).trim() else null
        }

        internal fun form(body: String): Map<String, String> = body.split("&").mapNotNull { pair ->
            val eq = pair.indexOf('=')
            if (eq <= 0) null
            else runCatching { URLDecoder.decode(pair.substring(0, eq), "UTF-8") to URLDecoder.decode(pair.substring(eq + 1), "UTF-8") }.getOrNull()
        }.toMap()

        internal fun bare(path: String): String = path.substringBefore('?').trimEnd('/')

        internal fun xml(value: String?): String =
            value.orEmpty().replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

        /** The box's address on the home network (cable or Wi-Fi). */
        fun localIp(): String? = runCatching {
            NetworkInterface.getNetworkInterfaces().toList()
                .filter { it.isUp && !it.isLoopback && !it.isVirtual }
                .sortedBy { if (it.name.startsWith("eth")) 0 else 1 }
                .filter { it.name.startsWith("wlan") || it.name.startsWith("eth") }
                .firstNotNullOfOrNull { nic -> nic.inetAddresses.toList().firstOrNull { it is Inet4Address && !it.isLoopbackAddress }?.hostAddress }
        }.getOrNull()
    }
}
