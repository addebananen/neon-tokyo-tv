package com.lumera.app.assist

import android.content.Context
import android.util.Log
import java.io.File
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * The ears' and the mouth's models, fetched once, the first time somebody wants to talk to the
 * box: too large for the app itself (790 MB). Each file is pinned to one version and checked
 * against its sum, and a fetch that was cut goes on where it stopped.
 */
internal object VoiceModels {
    private class Part(val url: String, val path: String, val bytes: Long, val sum: String)

    private const val EARS = "https://huggingface.co/csukuangfj/sherpa-onnx-nemo-parakeet-tdt-0.6b-v3-int8/resolve/1b9656b62082e659d631466eedad15e7fa75b2e0/"
    private const val MOUTH = "https://huggingface.co/csukuangfj2/sherpa-onnx-supertonic-3-tts-int8-2026-05-11/resolve/cca5a0e6c96e1d2c720986bf7e75fcc81dee3ae4/"
    private fun ears(n: String, bytes: Long, sum: String) = Part(EARS + n, "ears/$n", bytes, sum)
    private fun mouth(n: String, bytes: Long, sum: String) = Part(MOUTH + n, "mouth/$n", bytes, sum)
    private val parts = listOf(
        ears("tokens.txt", 93_939, "d58544679ea4bc6ac563d1f545eb7d474bd6cfa467f0a6e2c1dc1c7d37e3c35d"),
        ears("joiner.int8.onnx", 6_355_277, "cbd02f3696e9944970111fb439d9c3fd365a80374565f13f2b9c7007d253fc98"),
        ears("decoder.int8.onnx", 11_845_274, "0222a86147299d4dee90edf95b6d13827edb42ad8b7c9cf0b2582f030937c0b5"),
        ears("encoder.int8.onnx", 653_312_901, "75746d7d8c3c386eb12e4a853f97bc821c577f2635aba078777ed3466c5dfd2f"),
        mouth("voice.bin", 517_168, "67d5209b0ee8ce6c74105ffbe12fe6a7628aea3b4ba2fcb308a4a67938a93ce8"),
        mouth("unicode_indexer.bin", 262_144, "8402ca48e5189a8950138580b0fff64db6f072f24ac07cd54ba8b2fbb9883b30"),
        mouth("duration_predictor.int8.onnx", 3_700_147, "c3eb91414d5ff8a7a239b7fe9e34e7e2bf8a8140d8375ffb14718b1c639325db"),
        mouth("text_encoder.int8.onnx", 36_416_150, "c7befd5ea8c3119769e8a6c1486c4edc6a3bc8365c67621c881bbb774b9902ff"),
        mouth("vector_estimator.int8.onnx", 78_400_833, "20cd86fa5c6effedfda0e7cffe5b0569ca401c440a0c3a1d72bf39286c0db3fd"),
        mouth("vocoder.int8.onnx", 25_991_073, "e923d60f53f95eb1ce235f1dc33ec56d9c057823c96fa6f8acf98f32b0da6152")
    )
    private val total = parts.sumOf { it.bytes }

    fun dir(context: Context): File = File(context.noBackupFilesDir, "assist")

    /** All there, by size: the sums were checked as they came. */
    fun here(context: Context): Boolean = dir(context).let { d -> parts.all { File(d, it.path).length() == it.bytes } }

    /** There is room for what is still to come (what a cut fetch left is there already), and some over. */
    fun fits(context: Context): Boolean {
        val d = dir(context).apply { mkdirs() }
        val had = parts.sumOf { p -> File(d, p.path).let { f -> if (f.length() == p.bytes) p.bytes else File(f.path + ".part").length().coerceAtMost(p.bytes) } }
        return d.usableSpace >= total - had + 300_000_000L
    }

    /** The box has a network that leads somewhere. */
    private fun online(c: Context): Boolean = runCatching {
        val cm = c.getSystemService(android.net.ConnectivityManager::class.java)
        cm.getNetworkCapabilities(cm.activeNetwork)?.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true
    }.getOrDefault(true)

    /** Fetches what is missing; [at] hears how far it is, 0..1. False: no network, or no room. */
    @Synchronized
    fun fetch(context: Context, at: (Float) -> Unit): Boolean {
        val d = dir(context)
        var had = parts.filter { File(d, it.path).length() == it.bytes }.sumOf { it.bytes }
        d.mkdirs()
        if (!fits(context)) { Log.w(TAG, "no room for the voice: ${d.usableSpace / 1_000_000} MB free"); return false }
        for (p in parts) {
            val to = File(d, p.path)
            if (to.length() == p.bytes) continue
            to.parentFile?.mkdirs()
            val half = File(to.path + ".part")
            var ok = false
            // (a network that goes for a while is waited for, and the fetch goes on by itself where it
            // was; four tries that brought nothing, with the network there, are the end of it)
            var barren = 0
            var waited = 0
            while (barren < 4) {
                val before = half.length()
                ok = runCatching { get(p, half) { at((had + it).toFloat() / total) } }.onFailure { Log.w(TAG, "${p.path}: $it") }.getOrDefault(false)
                if (ok) break
                if (half.length() > before) { barren = 0; waited = 0 } else barren++
                while (!online(context) && waited < AWAY_S) { Thread.sleep(3_000L); waited += 3; barren = 0 }
                if (waited >= AWAY_S) break
                Thread.sleep(1500L * (barren + 1))
            }
            if (!ok) return false
            if (sum(half) != p.sum) { Log.w(TAG, "${p.path} is not what it should be"); half.delete(); return false }
            if (!half.renameTo(to)) return false
            had += p.bytes
        }
        at(1f)
        Log.i(TAG, "the voice is here")
        return true
    }

    private fun get(p: Part, half: File, at: (Long) -> Unit): Boolean {
        var from = half.length()
        if (from > p.bytes) { half.delete(); from = 0 }
        if (from == p.bytes) return true
        val c = URL(p.url).openConnection() as HttpURLConnection
        c.connectTimeout = 15_000
        c.readTimeout = 20_000
        if (from > 0) c.setRequestProperty("Range", "bytes=$from-")
        try {
            val code = c.responseCode
            if (code == 200) from = 0 else if (code != 206) return false
            RandomAccessFile(half, "rw").use { f ->
                f.setLength(from)
                f.seek(from)
                val b = ByteArray(1 shl 16)
                var told = 0L
                c.inputStream.use { s ->
                    while (true) {
                        val n = s.read(b)
                        if (n < 0) break
                        f.write(b, 0, n)
                        from += n
                        if (from > p.bytes) return false
                        if (from - told > 1_000_000) { told = from; at(from) }
                    }
                }
            }
            return from == p.bytes
        } finally { c.disconnect() }
    }

    private fun sum(f: File): String {
        val d = MessageDigest.getInstance("SHA-256")
        f.inputStream().use { s -> val b = ByteArray(1 shl 16); while (true) { val n = s.read(b); if (n < 0) break; d.update(b, 0, n) } }
        return d.digest().joinToString("") { "%02x".format(it) }
    }

    fun forget(context: Context) { dir(context).deleteRecursively() }

    /** So long a network may be gone before the fetch is given up, in seconds. */
    private const val AWAY_S = 15 * 60
    private const val TAG = "NeonVoice"
}
