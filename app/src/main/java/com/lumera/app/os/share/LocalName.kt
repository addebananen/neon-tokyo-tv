package com.lumera.app.os.share

import android.content.Context
import android.net.wifi.WifiManager
import android.os.ParcelFileDescriptor
import android.system.Os
import android.system.OsConstants
import android.util.Log
import com.lumera.app.os.NeonOs
import com.lumera.app.remote_input.NetworkUtils
import java.net.DatagramPacket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.MulticastSocket
import java.net.SocketAddress

/**
 * Neon Tokyo OS: the box answers to [NAME] on the home network (multicast DNS, RFC 6762), so a
 * phone reaches its remote page by name, http://neontokyo.local:8765, with no address to read off
 * the TV. iPhones look .local names up this way, and so does Android from 12 on.
 *
 * Only questions for that one name's IPv4 address are answered; everything else on the port
 * (Android's own responder, AirPlay's Bonjour names) is left to its owners. The answer always
 * carries the box's address of the moment, so a new one from the router needs nothing.
 */
object LocalName {
    const val NAME = "neontokyo.local"
    private const val TAG = "LocalName"
    private const val PORT = 5353
    private const val GROUP = "224.0.0.251"
    private const val TTL_S = 120
    private const val TYPE_A = 1
    private const val TYPE_ANY = 255
    /** Linux's SO_REUSEPORT (not in OsConstants): lets the port be shared with a responder that asks for it. */
    private const val SO_REUSEPORT = 15

    @Volatile private var running = false
    @Volatile private var socket: MulticastSocket? = null
    private var lock: WifiManager.MulticastLock? = null

    /** True while the box answers to [NAME]: the connect sheet shows the name, else the address. */
    @Volatile
    var answering = false
        private set

    fun start(context: Context) {
        if (!NeonOs.active || running) return
        running = true
        runCatching {
            val wifi = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            lock = wifi?.createMulticastLock(TAG)?.apply { setReferenceCounted(false); acquire() }
        }
        Thread(::run, "NeonLocalName").apply { isDaemon = true }.start()
    }

    fun stop() {
        running = false
        answering = false
        val s = socket
        // (a goodbye, TTL 0: phones drop the name at once instead of keeping it two minutes)
        ip()?.let { ip -> runCatching { s?.send(packet(announcement(ip, ttl = 0), multicast())) } }
        runCatching { s?.close() }
        runCatching { lock?.takeIf { it.isHeld }?.release() }
    }

    private fun run() {
        val s = try {
            MulticastSocket(null as SocketAddress?).apply {
                reuseAddress = true
                runCatching {
                    ParcelFileDescriptor.fromDatagramSocket(this).use {
                        Os.setsockoptInt(it.fileDescriptor, OsConstants.SOL_SOCKET, SO_REUSEPORT, 1)
                    }
                }
                bind(InetSocketAddress(PORT))
                timeToLive = 255
                @Suppress("DEPRECATION") joinGroup(InetAddress.getByName(GROUP))
            }
        } catch (e: Exception) {
            Log.w(TAG, "can't answer for $NAME: ${e.message}")
            running = false
            return
        }
        socket = s
        answering = true
        Log.i(TAG, "answering for $NAME (${ip()?.let { InetAddress.getByAddress(it).hostAddress } ?: "no address yet"})")
        // (said twice a second apart when it starts, RFC 6762 8.3: phones that cached nothing learn it)
        repeat(2) { i ->
            ip()?.let { runCatching { s.send(packet(announcement(it), multicast())) } }
            if (i == 0) Thread.sleep(1000)
        }
        val buf = ByteArray(9000)
        while (running) {
            val p = DatagramPacket(buf, buf.size)
            try { s.receive(p) } catch (e: Exception) { if (running) Log.w(TAG, "stopped: ${e.message}"); break }
            val ip = ip() ?: continue
            val legacy = p.port != PORT
            val reply = answer(p.data, p.length, ip, legacy) ?: continue
            val to = if (reply.unicast) InetSocketAddress(p.address, p.port) else multicast()
            runCatching { s.send(packet(reply.bytes, to)) }
            Log.i(TAG, "told ${p.address.hostAddress} where $NAME is")
        }
        answering = false
        runCatching { s.close() }
    }

    private fun multicast() = InetSocketAddress(InetAddress.getByName(GROUP), PORT)
    private fun packet(bytes: ByteArray, to: InetSocketAddress) = DatagramPacket(bytes, bytes.size, to)
    private fun ip(): ByteArray? = NetworkUtils.getLocalIpAddress()?.let { runCatching { InetAddress.getByName(it).address }.getOrNull() }?.takeIf { it.size == 4 }

    // ── The packets (pure, tested in LocalNameTest) ──

    class Reply(val bytes: ByteArray, val unicast: Boolean)

    /**
     * The answer to a query in [data] for the box at [ip], or null when it asks nothing about [NAME]'s
     * IPv4 address. [legacy]: it came from a plain resolver (not port 5353), which wants its id and
     * question back, a short TTL and the answer sent to it alone.
     */
    fun answer(data: ByteArray, length: Int, ip: ByteArray, legacy: Boolean): Reply? {
        if (length < 12 || ip.size != 4) return null
        val flags = u16(data, 2)
        if (flags and 0x8000 != 0) return null // a response, not a question
        if ((flags shr 11) and 0xF != 0) return null // not a standard query
        val questions = u16(data, 4)
        var off = 12
        var asked = false
        var unicast = legacy
        repeat(questions) {
            val (name, end) = readName(data, length, off) ?: return null
            if (end + 4 > length) return null
            val type = u16(data, end)
            val cls = u16(data, end + 2)
            off = end + 4
            if (name.equals(NAME, ignoreCase = true) && (type == TYPE_A || type == TYPE_ANY) && cls and 0x7FFF == 1) {
                asked = true
                if (cls and 0x8000 != 0) unicast = true // "QU": the asker wants it to itself
            }
        }
        if (!asked) return null
        val out = java.io.ByteArrayOutputStream()
        fun w16(v: Int) { out.write(v shr 8 and 0xFF); out.write(v and 0xFF) }
        w16(if (legacy) u16(data, 0) else 0)
        w16(0x8400) // a response, with authority
        w16(if (legacy) 1 else 0)
        w16(1)
        w16(0); w16(0)
        if (legacy) { writeName(out); w16(TYPE_A); w16(1) }
        out.write(aRecord(ip, ttl = if (legacy) 10 else TTL_S, flush = !legacy))
        return Reply(out.toByteArray(), unicast)
    }

    /** One A record for [NAME]: the box's address, kept [ttl] seconds ([flush]: replaces any older). */
    fun aRecord(ip: ByteArray, ttl: Int = TTL_S, flush: Boolean = true): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        fun w16(v: Int) { out.write(v shr 8 and 0xFF); out.write(v and 0xFF) }
        writeName(out)
        w16(TYPE_A)
        w16(if (flush) 0x8001 else 0x0001)
        w16(ttl ushr 16); w16(ttl and 0xFFFF)
        w16(4)
        out.write(ip)
        return out.toByteArray()
    }

    /** The record with a response's header, unasked: said at the start, and with TTL 0 at the end. */
    fun announcement(ip: ByteArray, ttl: Int = TTL_S): ByteArray =
        byteArrayOf(0, 0, 0x84.toByte(), 0, 0, 0, 0, 1, 0, 0, 0, 0) + aRecord(ip, ttl)

    private fun writeName(out: java.io.ByteArrayOutputStream) {
        NAME.split('.').forEach { label -> out.write(label.length); out.write(label.toByteArray(Charsets.US_ASCII)) }
        out.write(0)
    }

    private fun u16(b: ByteArray, i: Int) = (b[i].toInt() and 0xFF shl 8) or (b[i + 1].toInt() and 0xFF)

    /** A name at [start] (labels, or a pointer back into the packet), and where the bytes after it begin. */
    internal fun readName(b: ByteArray, length: Int, start: Int): Pair<String, Int>? {
        val labels = ArrayList<String>()
        var i = start
        var end = -1
        var jumps = 0
        while (true) {
            if (i >= length) return null
            val n = b[i].toInt() and 0xFF
            when {
                n == 0 -> { if (end < 0) end = i + 1; break }
                n and 0xC0 == 0xC0 -> {
                    if (i + 1 >= length || ++jumps > 16) return null
                    if (end < 0) end = i + 2
                    i = ((n and 0x3F) shl 8) or (b[i + 1].toInt() and 0xFF)
                }
                n and 0xC0 != 0 -> return null
                else -> {
                    if (i + 1 + n > length) return null
                    labels += String(b, i + 1, n, Charsets.UTF_8)
                    i += 1 + n
                }
            }
        }
        return labels.joinToString(".") to end
    }
}
