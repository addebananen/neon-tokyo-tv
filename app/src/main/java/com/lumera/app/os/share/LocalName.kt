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
 *
 * Another device may hold the name already (a second Neon Tokyo box, or a TV with the Neon Tokyo
 * app): the box asks first (three probes, RFC 6762 8.1) and takes neontokyo-2.local, -3 and on
 * when the name is answered from another address, and does the same when one turns up later. The
 * name it won is kept, so a phone's saved page keeps working after a restart.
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
    private const val PROBE_MS = 250L
    private const val MAX_N = 9

    @Volatile private var running = false
    @Volatile private var socket: MulticastSocket? = null
    private var lock: WifiManager.MulticastLock? = null

    /** The name the box answers to: [NAME], or neontokyo-2.local and on while another device holds that. */
    @Volatile
    var name = NAME
        private set
    private var prefs: android.content.SharedPreferences? = null

    /** True while the box answers to [name]: the connect sheet shows the name, else the address. */
    @Volatile
    var answering = false
        private set

    private val wait = RetryWait()

    /** Which start this is: a listener left from the one before ends, however soon the next came. */
    @Volatile private var turn = 0

    /** On another network, or on one at last: the name is claimed and told there. */
    private val rejoin: () -> Unit = {
        ipAt = 0L
        wait.poke()
        runCatching { socket?.close() }
    }

    @Synchronized
    fun start(context: Context) {
        if (!NeonOs.active || running) return
        running = true
        val mine = ++turn
        prefs = context.applicationContext.getSharedPreferences("neon_local_name", Context.MODE_PRIVATE)
        runCatching {
            val wifi = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            lock = wifi?.createMulticastLock(TAG)?.apply { setReferenceCounted(false); acquire() }
        }
        // (again after a failure: Home is up before the network at boot, and the join has none to
        // join on then: the name went unanswered until the next start)
        Thread({
            while (running && turn == mine) {
                // (another network closes the socket whatever the listener is doing with it: it
                // ends there and starts over on the new one)
                try { listen() } catch (e: java.io.IOException) {
                    answering = false
                    runCatching { socket?.close() }
                    if (running) Log.i(TAG, "started over: ${e.message}")
                }
                if (running && turn == mine) wait.await()
            }
        }, "NeonLocalName").apply { isDaemon = true }.start()
        NetChange.watch(context, rejoin)
    }

    @Synchronized
    fun stop() {
        running = false
        NetChange.unwatch(rejoin)
        answering = false
        val s = socket
        // (a goodbye, TTL 0: phones drop the name at once instead of keeping it two minutes)
        ip()?.let { ip -> runCatching { s?.send(packet(announcement(ip, ttl = 0), multicast())) } }
        runCatching { s?.close() }
        wait.poke()
        runCatching { lock?.takeIf { it.isHeld }?.release() }
    }

    private fun listen() {
        var made: MulticastSocket? = null
        val s = try {
            MulticastSocket(null as SocketAddress?).also { made = it }.apply {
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
            runCatching { made?.close() }
            return
        }
        socket = s
        wait.worked()
        claim(s, prefs?.getInt("n", 1) ?: 1)
        if (!running) { runCatching { s.close() }; return }
        answering = true
        Log.i(TAG, "answering for $name (${ip()?.let { InetAddress.getByAddress(it).hostAddress } ?: "no address yet"})")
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
            if (conflicts(p.data, p.length, ip, name, probing = false)) {
                // (another device answers for our name: asked again, RFC 6762 9. A device that
                // keeps it answers and the box takes the next free one; another Neon box asking
                // at the same moment loses or wins the tie, so one of the two keeps the name)
                Log.w(TAG, "${p.address.hostAddress} answers for $name too")
                answering = false
                claim(s, number(name))
                s.soTimeout = 0
                runCatching { s.send(packet(announcement(ip), multicast())) }
                answering = running
                com.lumera.app.remote_input.phone.PhoneRemote.fieldChanged()
                continue
            }
            val legacy = p.port != PORT
            val reply = answer(p.data, p.length, ip, legacy) ?: continue
            val to = if (reply.unicast) InetSocketAddress(p.address, p.port) else multicast()
            runCatching { s.send(packet(reply.bytes, to)) }
            Log.i(TAG, "told ${p.address.hostAddress} where $name is")
        }
        answering = false
        runCatching { s.close() }
    }

    /**
     * Asks three times, 250 ms apart, whether anyone else answers for the name numbered [from], and
     * goes on to the next number until one is free (after 9, back to 1). Kept in [prefs].
     */
    private fun claim(s: MulticastSocket, from: Int) {
        var n = if (from in 1..MAX_N) from else 1
        val ip = ip()
        if (ip == null) { name = nameOf(n); return } // (no address to ask with yet: the saved name)
        val buf = ByteArray(9000)
        for (tries in 1..MAX_N) {
            if (!running) return
            val asking = nameOf(n)
            var taken = false
            // (the running clock: the box's own is set in the middle of this at a boot without one)
            var next = android.os.SystemClock.elapsedRealtime()
            var sent = 0
            val until = next + 3 * PROBE_MS + PROBE_MS
            while (!taken && running && android.os.SystemClock.elapsedRealtime() < until) {
                if (sent < 3 && android.os.SystemClock.elapsedRealtime() >= next) {
                    runCatching { s.send(packet(probe(ip, asking), multicast())) }
                    sent++
                    next += PROBE_MS
                }
                val wait = ((if (sent < 3) next else until) - android.os.SystemClock.elapsedRealtime()).coerceIn(1, PROBE_MS)
                s.soTimeout = wait.toInt()
                val p = DatagramPacket(buf, buf.size)
                try { s.receive(p) } catch (t: java.net.SocketTimeoutException) { continue } catch (e: Exception) { return }
                if (conflicts(p.data, p.length, ip, asking, probing = true)) {
                    taken = true
                    Log.i(TAG, "$asking is ${p.address.hostAddress}'s on this network: trying the next name")
                }
            }
            s.soTimeout = 0
            if (!taken) {
                name = asking
                prefs?.edit()?.putInt("n", n)?.apply()
                return
            }
            n = if (n >= MAX_N) 1 else n + 1
        }
        name = nameOf(n) // (all nine answered from elsewhere: answer anyway, the newest wins on phones)
    }

    private fun multicast() = InetSocketAddress(InetAddress.getByName(GROUP), PORT)
    private fun packet(bytes: ByteArray, to: InetSocketAddress) = DatagramPacket(bytes, bytes.size, to)
    // (kept 5 s: every mDNS packet on the home network comes here, tens a second with phones,
    // speakers and Chromecasts about, and each read listed and sorted every network interface
    // before the packet was even looked at: the speed critic, round 11)
    @Volatile private var ipKept: ByteArray? = null
    @Volatile private var ipAt = 0L

    private fun ip(): ByteArray? {
        val now = android.os.SystemClock.elapsedRealtime()
        if (ipAt != 0L && now - ipAt < IP_KEPT_MS) return ipKept
        val ip = NetworkUtils.getLocalIpAddress()?.let { runCatching { InetAddress.getByName(it).address }.getOrNull() }?.takeIf { it.size == 4 }
        ipKept = ip
        ipAt = now
        return ip
    }

    private const val IP_KEPT_MS = 5_000L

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
            val (qn, end) = readName(data, length, off) ?: return null
            if (end + 4 > length) return null
            val type = u16(data, end)
            val cls = u16(data, end + 2)
            off = end + 4
            if (qn.equals(name, ignoreCase = true) && (type == TYPE_A || type == TYPE_ANY) && cls and 0x7FFF == 1) {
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

    /** The name numbered [n]: [NAME] for 1, then neontokyo-2.local and on. */
    fun nameOf(n: Int) = if (n <= 1) NAME else "neontokyo-$n.local"

    /** The number in a name from [nameOf]. */
    fun number(of: String) = Regex("""^neontokyo-(\d)\.local$""", RegexOption.IGNORE_CASE).find(of)?.groupValues?.get(1)?.toInt() ?: 1

    /** A probe for [asking]: "does anyone hold it?" (ANY), with the record it would be. */
    fun probe(ip: ByteArray, asking: String): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        fun w16(v: Int) { out.write(v shr 8 and 0xFF); out.write(v and 0xFF) }
        w16(0); w16(0); w16(1); w16(0); w16(1); w16(0)
        writeName(out, asking)
        w16(TYPE_ANY)
        // (asked to everyone, not "QU": the port is shared with Android's responder, and a reply
        // sent to the port alone could land on its socket instead of ours)
        w16(0x0001)
        out.write(aRecord(ip, TTL_S, flush = false, of = asking))
        return out.toByteArray()
    }

    /**
     * Whether the packet in [data] says another device holds [of]: an answer (any section) with an
     * IPv4 address for it that isn't [ip], or, while we are [probing] too, another box's probe for it
     * that wins the tie (its address sorts after ours, RFC 6762 8.2). A phone's remembered answers in
     * a question never count, and once the name is ours another box's probe doesn't take it.
     */
    fun conflicts(data: ByteArray, length: Int, ip: ByteArray, of: String, probing: Boolean): Boolean {
        if (length < 12 || ip.size != 4) return false
        val response = u16(data, 2) and 0x8000 != 0
        if (!response && !probing) return false
        val qd = u16(data, 4)
        val an = u16(data, 6)
        val ns = u16(data, 8)
        val ar = u16(data, 10)
        var off = 12
        repeat(qd) { val (_, end) = readName(data, length, off) ?: return false; off = end + 4 }
        for (i in 0 until an + ns + ar) {
            val (rn, end) = readName(data, length, off) ?: return false
            if (end + 10 > length) return false
            val type = u16(data, end)
            val cls = u16(data, end + 2)
            val ttl = (u16(data, end + 4).toLong() shl 16) or u16(data, end + 6).toLong()
            val len = u16(data, end + 8)
            val at = end + 10
            if (at + len > length) return false
            off = at + len
            val counts = if (response) true else i >= an && i < an + ns // (a probe's own record)
            if (!counts || type != TYPE_A || cls and 0x7FFF != 1 || len != 4 || !rn.equals(of, ignoreCase = true)) continue
            val theirs = data.copyOfRange(at, at + 4)
            if (theirs.contentEquals(ip)) continue
            if (response) { if (ttl > 0) return true; continue }
            for (k in 0 until 4) {
                val a = theirs[k].toInt() and 0xFF
                val b = ip[k].toInt() and 0xFF
                if (a != b) { if (a > b) return true; break }
            }
        }
        return false
    }

    /** One A record for [of]: the box's address, kept [ttl] seconds ([flush]: replaces any older). */
    fun aRecord(ip: ByteArray, ttl: Int = TTL_S, flush: Boolean = true, of: String = name): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        fun w16(v: Int) { out.write(v shr 8 and 0xFF); out.write(v and 0xFF) }
        writeName(out, of)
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

    private fun writeName(out: java.io.ByteArrayOutputStream, of: String = name) {
        of.split('.').forEach { label -> out.write(label.length); out.write(label.toByteArray(Charsets.US_ASCII)) }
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
