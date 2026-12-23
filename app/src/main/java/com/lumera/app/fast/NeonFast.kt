package com.lumera.app.fast

import android.util.Log
import java.io.InputStream
import java.nio.ByteBuffer

/**
 * Neon Tokyo's hot data paths in Rust (native/neon-jni, libneon_fast.so): the IPTV guide and
 * playlists, read as the download arrives, for the TCL TVs' 32-bit cores. A big provider's guide
 * read by Java's SAX reader made millions of short-lived strings, and the garbage collector's
 * pauses showed as stutter on Home while it ran; here the bytes the TV doesn't keep never become
 * objects at all. Where the library can't load, [ready] is false and the Kotlin readers are used.
 */
object NeonFast {
    private const val TAG = "NeonFast"
    private const val CHUNK = 64 * 1024

    val ready: Boolean by lazy {
        runCatching { System.loadLibrary("neon_fast") }
            // (runCatching round the log too: on the JVM of the unit tests android.util.Log throws)
            .onFailure { e -> runCatching { Log.w(TAG, "no native library, the Kotlin readers stay: ${e.message}") } }
            .isSuccess
    }

    // ---- the guide ----

    @JvmStatic private external fun guideOpen(wanted: String, from: Long, until: Long, detailUntil: Long, maxPer: Int, maxDesc: Int, localOffsetMs: Long): Long
    @JvmStatic private external fun guideFeed(h: Long, data: ByteArray, len: Int)
    @JvmStatic private external fun guideFinish(h: Long): ByteArray?
    @JvmStatic private external fun guideFree(h: Long)

    class GuideProgramme(val start: Long, val stop: Long, val title: String, val description: String)

    /** The wanted channels' programmes in the window, each list by start; null when not [ready]. */
    fun guide(input: InputStream, wanted: Set<String>, from: Long, until: Long, detailUntil: Long, maxPer: Int, maxDesc: Int): Map<String, List<GuideProgramme>>? {
        if (!ready) return null
        val offset = java.util.TimeZone.getDefault().getOffset(System.currentTimeMillis()).toLong()
        val h = guideOpen(wanted.joinToString("\n"), from, until, detailUntil, maxPer, maxDesc, offset)
        if (h == 0L) return null
        var done = false
        val t0 = android.os.SystemClock.elapsedRealtime()
        try {
            val buf = ByteArray(CHUNK)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                if (n > 0) guideFeed(h, buf, n)
            }
            done = true
            val bytes = guideFinish(h) ?: return null
            return readGuide(ByteBuffer.wrap(bytes)).also { g ->
                Log.i(TAG, "guide read in Rust: ${g.size} channels, ${g.values.sumOf { it.size }} programmes in ${android.os.SystemClock.elapsedRealtime() - t0} ms")
            }
        } finally {
            if (!done) guideFree(h)
        }
    }

    private fun readGuide(b: ByteBuffer): Map<String, List<GuideProgramme>> {
        val channels = b.int
        val out = HashMap<String, List<GuideProgramme>>(channels * 2)
        // (Rust kept one copy of each title; so does this side)
        val titles = HashMap<String, String>()
        repeat(channels) {
            val id = str(b)
            val n = b.int
            val list = ArrayList<GuideProgramme>(n)
            repeat(n) {
                val start = b.long
                val stop = b.long
                val title = str(b).let { t -> titles.getOrPut(t) { t } }
                list += GuideProgramme(start, stop, title, str(b))
            }
            out[id] = list
        }
        return out
    }

    // ---- the playlist ----

    @JvmStatic private external fun m3uOpen(): Long
    @JvmStatic private external fun m3uFeed(h: Long, data: ByteArray, len: Int)
    @JvmStatic private external fun m3uFinish(h: Long): ByteArray?
    @JvmStatic private external fun m3uFree(h: Long)

    /** The attributes of a playlist entry, by name ([ATTRS]), as Kotlin's reader made them. */
    class M3uEntry(val name: String, val url: String, val group: String, val attrs: Map<String, String>)
    class M3uResult(val epgUrl: String, val entries: List<M3uEntry>)

    private val ATTRS = arrayOf(
        "tvg-id", "tvg-name", "group-title", "tvg-logo", "tvg-chno", "catchup", "catchup-type",
        "catchup-source", "catchup-days", "timeshift", "tvg-rec"
    )

    /** Every live entry of the playlist (films and series left out); null when not [ready]. */
    fun m3u(input: InputStream): M3uResult? {
        if (!ready) return null
        val h = m3uOpen()
        if (h == 0L) return null
        var done = false
        val t0 = android.os.SystemClock.elapsedRealtime()
        try {
            val buf = ByteArray(CHUNK)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                if (n > 0) m3uFeed(h, buf, n)
            }
            done = true
            val bytes = m3uFinish(h) ?: return null
            val b = ByteBuffer.wrap(bytes)
            val epg = str(b)
            val count = b.int
            val list = ArrayList<M3uEntry>(count)
            repeat(count) {
                val name = str(b)
                val url = str(b)
                val group = str(b)
                var attrs: HashMap<String, String>? = null
                for (key in ATTRS) {
                    if (b.int == 1) {
                        val v = str(b)
                        (attrs ?: HashMap<String, String>(8).also { attrs = it })[key] = v
                    }
                }
                list += M3uEntry(name, url, group, attrs ?: emptyMap())
            }
            Log.i(TAG, "playlist read in Rust: ${list.size} channels in ${android.os.SystemClock.elapsedRealtime() - t0} ms")
            return M3uResult(epg, list)
        } finally {
            if (!done) m3uFree(h)
        }
    }

    private fun str(b: ByteBuffer): String {
        val n = b.int
        if (n == 0) return ""
        val s = String(b.array(), b.arrayOffset() + b.position(), n, Charsets.UTF_8)
        b.position(b.position() + n)
        return s
    }
}
