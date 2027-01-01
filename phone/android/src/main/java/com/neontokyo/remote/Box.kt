package com.neontokyo.remote

import android.content.Context
import android.util.Log
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.URL
import java.security.SecureRandom
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import org.json.JSONObject

/**
 * The TV this phone is paired with: its key, its name on the network and its last address, and the
 * few calls the card makes to it (the box's side is PhoneRemoteServer and PhoneCard in the OS).
 *
 * The phone's key is never said to an address until the box there has proved that it knows it too:
 * 192.168.1.20 is somebody else's device on another Wi-Fi.
 */
class Box(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("box", Context.MODE_PRIVATE)

    var key: String
        get() = prefs.getString("key", "").orEmpty()
        set(v) = prefs.edit().putString("key", v).apply()
    /** host:port it was last reached at. */
    var at: String
        get() = prefs.getString("at", "").orEmpty()
        set(v) = prefs.edit().putString("at", v).apply()
    /** neontokyo.local:8765, which outlives the router's next address. */
    var named: String
        get() = prefs.getString("named", "").orEmpty().ifEmpty { NAME }
        set(v) = prefs.edit().putString("named", v).apply()
    var name: String
        get() = prefs.getString("name", "").orEmpty().ifEmpty { "TV" }
        set(v) = prefs.edit().putString("name", v).apply()
    /** Whether what the TV plays stands on the lock screen. */
    var card: Boolean
        get() = prefs.getBoolean("card", true)
        set(v) = prefs.edit().putBoolean("card", v).apply()

    var askedBattery: Boolean
        get() = prefs.getBoolean("battery", false)
        set(v) = prefs.edit().putBoolean("battery", v).apply()

    val paired get() = key.isNotEmpty()

    fun page(open: String? = null): String = "http://$at/#k=$key&app=android" + (open?.let { "&open=$it" } ?: "")

    /** Where the box is now, proved, or null when it isn't on this network. Its address is kept. */
    fun find(): String? {
        if (!paired) return null
        for (host in listOf(at, named).filter { it.isNotEmpty() }.distinct()) {
            val there = if (host.substringBefore(':').endsWith(".local")) resolve(host) ?: continue else host
            if (proved(there)) { if (at != there) at = there; return there }
        }
        return null
    }

    private fun proved(host: String): Boolean = try {
        val word = ByteArray(16).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }
        val hello = JSONObject(String(call(host, "hello?ask=$word", key = null, timeout = 2_500)))
        val mac = Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(key.toByteArray(), "HmacSHA256")) }
        val due = mac.doFinal("neon-card:$word".toByteArray()).joinToString("") { "%02x".format(it) }
        (hello.optString("proof") == due).also {
            if (it) {
                hello.optString("name").takeIf { n -> n.isNotEmpty() && n != name }?.let { n -> name = n }
                hello.optString("local").takeIf { n -> n.isNotEmpty() && n != named }?.let { n -> named = n }
            } else Log.i(TAG, "$host is not our TV")
        }
    } catch (e: Exception) { false }

    /** A press on the card. Blocks. */
    fun press(name: String): Boolean = post("key", JSONObject().put("key", name))
    fun seek(to: Long): Boolean = post("seek", JSONObject().put("to", to))
    /** A link for the TV to open, from the phone's share menu. */
    fun send(link: String): Boolean = runCatching { call(at, "send", key, JSONObject().put("url", link).toString(), 9_000) }.isSuccess

    private fun post(path: String, body: JSONObject, timeout: Int = 3_500): Boolean = try {
        JSONObject(String(call(at, path, key, body.toString(), timeout))).optString("result") == "ok"
    } catch (e: Exception) { Log.i(TAG, "$path: ${e.message}"); false }

    fun art(id: String): ByteArray? = try { call(at, "art?id=$id", key, timeout = 9_000) } catch (e: Exception) { Log.i(TAG, "picture: ${e.message}"); null }

    /** The box's thin line of what plays; the caller reads it and lets it go. */
    fun line(host: String): HttpURLConnection = open(host, "card", key, 65_000).also {
        if (it.responseCode != 200) { it.disconnect(); throw IOException("the TV said ${it.responseCode}") }
    }

    private fun open(host: String, path: String, key: String?, timeout: Int): HttpURLConnection =
        // (over the Wi-Fi, also where it has no internet and the phone would rather use its mobile data)
        URL("http://$host/api/$path").let { u -> (over?.openConnection(u) ?: u.openConnection()) as HttpURLConnection }.apply {
            connectTimeout = 2_500
            readTimeout = timeout
            useCaches = false
            instanceFollowRedirects = false
            if (key != null) setRequestProperty("X-Neon-Key", key)
        }

    private fun call(host: String, path: String, key: String?, body: String? = null, timeout: Int = 3_500): ByteArray {
        val c = open(host, path, key, timeout)
        try {
            if (body != null) {
                c.requestMethod = "POST"
                c.doOutput = true
                c.setRequestProperty("Content-Type", "application/json")
                c.outputStream.use { it.write(body.toByteArray()) }
            }
            if (c.responseCode != 200) throw IOException("the TV said ${c.responseCode}")
            val out = ByteArrayOutputStream()
            c.inputStream.use { s ->
                val buf = ByteArray(16_384)
                while (true) { val n = s.read(buf); if (n < 0) break; out.write(buf, 0, n); if (out.size() > 4_000_000) throw IOException("too much") }
            }
            return out.toByteArray()
        } finally { c.disconnect() }
    }

    companion object {
        private const val TAG = "NeonRemote"
        /** The home Wi-Fi, while the card's service knows it. */
        @Volatile var over: android.net.Network? = null
        const val NAME = "neontokyo.local:8765"

        /** The box at its name, address and port, for a phone that isn't paired yet. */
        fun look(): String? = resolve(NAME)?.takeIf { host ->
            runCatching { (URL("http://$host/api/hello").openConnection() as HttpURLConnection).run { connectTimeout = 2_000; readTimeout = 2_500; responseCode == 200 } }.getOrDefault(false)
        }

        /** [host]'s .local name as an address: Android's own way first, then asked for on the network. */
        fun resolve(host: String): String? {
            val name = host.substringBefore(':'); val port = host.substringAfter(':', "8765")
            val ip = runCatching { InetAddress.getByName(name).hostAddress }.getOrNull() ?: ask(name) ?: return null
            return "$ip:$port"
        }

        /** One question on multicast DNS for [name]'s IPv4 address (older Androids don't ask by themselves). */
        private fun ask(name: String): String? = runCatching {
            DatagramSocket().use { s ->
                s.soTimeout = 700
                val q = ByteArrayOutputStream().apply {
                    write(byteArrayOf(0, 7, 0, 0, 0, 1, 0, 0, 0, 0, 0, 0))
                    name.split('.').forEach { write(it.length); write(it.toByteArray()) }
                    write(byteArrayOf(0, 0, 1, 0x80.toByte(), 1))
                }.toByteArray()
                repeat(2) {
                    s.send(DatagramPacket(q, q.size, InetAddress.getByName("224.0.0.251"), 5353))
                    val p = DatagramPacket(ByteArray(1500), 1500)
                    runCatching { s.receive(p) }.onSuccess { address(p.data, p.length)?.let { return it } }
                }
                null
            }
        }.getOrNull()

        /** The first A record of a DNS answer. */
        internal fun address(b: ByteArray, len: Int): String? {
            fun u16(i: Int) = (b[i].toInt() and 255 shl 8) or (b[i + 1].toInt() and 255)
            if (len < 12) return null
            var i = 12
            fun skip() { while (i < len) { val n = b[i].toInt() and 255; if (n == 0) { i++; return }; if (n >= 192) { i += 2; return }; i += n + 1 } }
            repeat(u16(4)) { skip(); i += 4 }
            repeat(u16(6)) {
                skip()
                if (i + 10 > len) return null
                val type = u16(i); val size = u16(i + 8); i += 10
                if (type == 1 && size == 4 && i + 4 <= len) return (0..3).joinToString(".") { (b[i + it].toInt() and 255).toString() }
                i += size
            }
            return null
        }
    }
}
