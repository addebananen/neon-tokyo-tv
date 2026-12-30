package com.lumera.app.os

import android.content.Context
import android.os.Build
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.ZipInputStream

/**
 * Neon Tokyo OS: a console's player fetched by the box, so a game sent to it plays at the first
 * press. RetroArch from the Play Store comes without players (libretro cores), and on its own a
 * game of a console it has none for opens RetroArch's menu, to find one there. The box fetches the
 * one [RetroCoreList] names for the console from libretro's own build server instead, and puts it
 * in RetroArch's data as root (Magisk asks once on the TV; Adrian answers that himself). Without
 * root, or without a network, the game opens RetroArch as before. Never on the main thread.
 */
object RetroCores {
    private const val TAG = "RetroCores"
    /** Which players fetched have the one before them kept beside them. */
    private const val PREFS = "neon_os_cores"

    /** A player being fetched: for which console, how far ([done] of [total] bytes, total 0 when not known). */
    data class Getting(val console: String, val done: Long, val total: Long) {
        val fraction: Float get() = if (total > 0) (done.toFloat() / total).coerceIn(0f, 1f) else 0f
    }

    /** The player being fetched now, for the Games screens to show; null when none is. */
    var getting by mutableStateOf<Getting?>(null)
        private set

    private val main = android.os.Handler(android.os.Looper.getMainLooper())
    private val lock = Any()

    /** The players fetched this run, by RetroArch and console: never fetched twice. */
    private val tried = HashSet<String>()

    /**
     * Fetches [console]'s player for RetroArch [pkg] and puts it in RetroArch's data; its path there,
     * or null (no player named for the console, no root, no network). [onStart] runs (on this
     * thread) once a fetch really begins.
     */
    fun fetch(context: Context, console: String, pkg: String, force: Boolean = false, onStart: (String) -> Unit = {}): String? {
        synchronized(lock) { return fetchLocked(context, console, pkg, force, onStart) }
    }

    private fun fetchLocked(context: Context, console: String, pkg: String, force: Boolean, onStart: (String) -> Unit): String? {
        val core = RetroCoreList.forConsole(console) ?: return null
        val abi = RetroCoreList.abiFor(pkg, Build.SUPPORTED_ABIS.toList())
        val file = RetroCoreList.fileName(core)
        val dir = RetroCoreList.ownFolder(pkg)
        val key = "$pkg/$file"
        // ([force]: fetched again over the one there, from the game's options, should a nightly
        // build have broken it; function critic 8)
        if (force) tried -= key
        if (key in tried) return installedPath(pkg, dir, file)
        if (!RootShell.possible && !OsGames.demo) return null
        tried += key
        onStart(core)
        val cache = File(context.cacheDir, "cores").apply { mkdirs() }
        val so = File(cache, file)
        val got = runCatching { download(RetroCoreList.url(abi, core), console, so) }
            .onFailure { Log.w(TAG, "fetch $core ($abi): ${it.javaClass.simpleName} ${it.message}") }
            .getOrDefault(false)
        main.post { getting = null }
        if (!got) { tried -= key; return null }
        if (OsGames.demo) {
            // (the CI: fetched and unpacked for real; the emulator has no root to put it in RetroArch's data)
            Log.i(TAG, "fetched $core for $console ($abi, ${so.length() / 1024} KB, demo: not installed)")
            return null
        }
        val out = RootShell.run(RetroCoreList.installScript(pkg, dir, so.absolutePath, file), 20_000)
        so.delete()
        val ok = out?.contains("installed") == true
        val kept = out?.contains("kept") == true
        Log.i(TAG, "fetched $core for $console ($abi) installed=$ok" + if (kept) ", the one before it kept" else "")
        if (ok && kept) context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(key, true).apply()
        if (!ok) { tried -= key; return null }
        RetroLibrary.forgetCores(pkg)
        return "$dir/$file"
    }

    /** Whether the player before the newest one fetched for [console] is still there, to go back to. */
    fun hasBefore(context: Context, console: String, pkg: String): Boolean {
        val core = RetroCoreList.forConsole(console) ?: return false
        return OsGames.demo || context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("$pkg/${RetroCoreList.fileName(core)}", false)
    }

    /** The player before the newest back in its place for [console], the two changing places; whether it was. Never on the main thread. */
    fun back(console: String, pkg: String): Boolean {
        val core = RetroCoreList.forConsole(console) ?: return false
        if (OsGames.demo) return true
        val out = synchronized(lock) { RootShell.run(RetroCoreList.backScript(pkg, RetroCoreList.ownFolder(pkg), RetroCoreList.fileName(core)), 8_000) }
        val ok = out?.trim()?.endsWith("back") == true
        Log.i(TAG, "the player before for $console: back=$ok")
        return ok
    }

    private fun installedPath(pkg: String, dir: String, file: String): String? =
        RootShell.run("if [ -f ${RootShell.quote("$dir/$file")} ]; then echo yes; else echo no; fi", 3_000)?.takeIf { it.contains("yes") }?.let { "$dir/$file" }

    /** Downloads the zipped core at [url] and keeps its .so as [to]; the progress in [getting]. */
    private fun download(url: String, console: String, to: File): Boolean {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 8_000
        c.readTimeout = 20_000
        try {
            if (c.responseCode != 200) { Log.w(TAG, "$url: HTTP ${c.responseCode}"); return false }
            val total = c.contentLengthLong.coerceAtLeast(0L)
            var done = 0L
            var told = 0L
            main.post { getting = Getting(console, 0L, total) }
            val counting = object : java.io.FilterInputStream(c.inputStream) {
                override fun read(b: ByteArray, off: Int, len: Int): Int {
                    val n = super.read(b, off, len)
                    if (n > 0) {
                        done += n
                        if (done - told > 64 * 1024) { told = done; val d = done; main.post { getting = Getting(console, d, total) } }
                    }
                    return n
                }
            }
            ZipInputStream(counting.buffered()).use { zip ->
                while (true) {
                    val e = zip.nextEntry ?: break
                    if (e.isDirectory || !e.name.endsWith(".so")) continue
                    to.outputStream().use { zip.copyTo(it) }
                    // (a whole Android library, not a cut-off or an error page: ELF's mark first)
                    val mark = runCatching { to.inputStream().use { s -> ByteArray(4).also { s.read(it) } } }.getOrNull()
                    val elf = mark != null && mark[0] == 0x7F.toByte() && mark[1] == 'E'.code.toByte() && mark[2] == 'L'.code.toByte() && mark[3] == 'F'.code.toByte()
                    if (!elf) Log.w(TAG, "$url: not a library")
                    return elf && to.length() > 64 * 1024
                }
            }
            return false
        } finally {
            c.disconnect()
        }
    }

    @Volatile private var ciFetched = false

    /** The CI (`--es games demo`): one player fetched for real from libretro's server and unpacked, once (log "fetched snes9x"). */
    fun ciFetchOnce(context: Context) {
        if (ciFetched || !OsGames.demo) return
        ciFetched = true
        fetch(context.applicationContext, "SNES", "com.retroarch.aarch64")
    }

    /**
     * Fetches, one after another behind, the players of the consoles in [library] that RetroArch has
     * none for, so the first press on a game sent to the box plays it. Quiet: no banner.
     */
    fun prefetch(context: Context, consoles: List<String>, pkg: String, has: (String) -> Boolean) {
        val app = context.applicationContext
        val wanted = consoles.distinct().filter { RetroCoreList.forConsole(it) != null && !has(it) }
        if (wanted.isEmpty()) return
        kotlin.concurrent.thread(name = "retro-cores") {
            for (console in wanted) fetch(app, console, pkg)
        }
    }
}
