package com.lumera.app.os

import android.content.Context
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.google.gson.Gson
import com.google.gson.annotations.SerializedName
import com.lumera.app.BuildConfig
import com.lumera.app.data.local.LUMERA_DB_VERSION
import com.lumera.app.launcher.Glyph
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit

/**
 * Neon Tokyo OS on the box: every earlier version, and the way back to one (Settings › System ›
 * Earlier versions). Adrian, 30 Dec 2026: if an update brings a bug or a redesign he doesn't like,
 * he goes back to the whole version before it.
 *
 * Each version is a build of its own commit in Git, published as a release (tag os-v...) that is
 * never taken down; the newest few used on this box are kept on it as well (version.sh, as root),
 * so going back works with no network and in half a minute. What is watched, the profiles and the
 * settings come along ([OsDowngrade], [OsHandover]). A version that then keeps crashing is left
 * again by itself, and the same watch stands over every update.
 *
 * Android lets no app put an older version of itself on; that takes the box's root. OS app only.
 */
object OsVersions {
    private const val TAG = "OsVersions"
    private const val STATE = "/data/adb/neon-os"
    private const val SCRIPT = "$STATE/version.sh"
    private const val PREFS = "neon_os_versions"

    /** One earlier version: kept on the box, on GitHub, or both. */
    data class Version(
        val code: Long,
        val name: String,
        /** When it was published, or last used on this box. */
        val at: Long,
        /** What it brought, for a published one. */
        val brought: String? = null,
        val kept: Boolean = false,
        /** The settings as they were when the box left it are kept too. */
        val settings: Boolean = false,
        val module: Boolean = false,
        val apk: Asset? = null,
        val zip: Asset? = null
    ) {
        val short: String get() = name.substringAfterLast('-')
    }

    data class Asset(val url: String, val size: Long, val sha256: String?)

    /** Where a change of version stands. */
    sealed class Going {
        data class Fetching(val code: Long, val part: Float) : Going()
        data class Readying(val code: Long) : Going()
        data class No(val code: Long, val why: String) : Going()
    }

    var list by mutableStateOf<List<Version>>(emptyList())
        private set
    var going by mutableStateOf<Going?>(null)
        private set
    var looking by mutableStateOf(false)
        private set
    /** Why the list isn't whole: no root, or no answer from GitHub. */
    var short by mutableStateOf<String?>(null)
        private set

    /** What GitHub said last, and when: the page asks it again after five minutes. */
    @Volatile private var last: List<Version> = emptyList()
    @Volatile private var asked = 0L
    @Volatile private var now = 0L
    @Volatile private var system = 0L
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val busy = Any()

    // ---- the list

    /** Reads what the box keeps and what GitHub has; the page asks as it opens. */
    fun look(context: Context) {
        if (!NeonOs.box || looking) return
        looking = true
        if (going is Going.No) going = null
        val app = context.applicationContext
        val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        // (the list as it was last seen, at once; the box and GitHub are asked behind it)
        if (list.isEmpty()) list = runCatching { Gson().fromJson(prefs.getString("list", null), Array<Version>::class.java).orEmpty().toList() }.getOrDefault(emptyList())
            .let { seen -> val mine = codeNow(app); seen.filter { it.code != mine } }
        scope.launch {
            try {
                now = codeNow(app)
                RootShell.askAgain()
                val rooted = ready(app)
                val kept = if (rooted) readKept(RootShell.run("sh $SCRIPT list", 10_000).orEmpty()) else emptyList()
                if (last.isEmpty()) last = list.filter { it.apk != null || it.zip != null }.map { it.copy(kept = false, settings = false, module = false) }
                list = merge(kept, last, now)
                val fresh = asked != 0L && android.os.SystemClock.elapsedRealtime() - asked < 5 * 60_000L
                val published = if (fresh) Result.success(last) else runCatching { published() }.onSuccess { last = it; asked = android.os.SystemClock.elapsedRealtime() }
                list = merge(kept, published.getOrDefault(last), now)
                short = when {
                    !rooted -> "Neon Tokyo OS needs root to go back: allow it in Magisk, under Superuser"
                    published.isFailure -> "GitHub didn\u2019t answer. The versions kept on the box are here all the same"
                    else -> null
                }
                prefs.edit().putString("list", Gson().toJson(list.take(40))).apply()
                Log.i(TAG, "list: ${kept.size} kept, ${published.getOrNull()?.size ?: "no"} published, root $rooted")
            } finally {
                looking = false
            }
        }
    }

    private fun readKept(text: String): List<Version> {
        text.lineSequence().firstOrNull { it.startsWith("now|") }?.split('|')?.let { system = it.getOrNull(3)?.trim()?.toLongOrNull() ?: 0L }
        return kept(text)
    }

    /** version.sh's list, read. */
    internal fun kept(text: String): List<Version> = text.lineSequence().mapNotNull { line ->
        val p = line.trim().split('|')
        if (p.size < 6 || p[0] != "kept") return@mapNotNull null
        Version(p[1].toLongOrNull() ?: return@mapNotNull null, p[2], (p[3].toLongOrNull() ?: 0L) * 1000L, kept = true, settings = p[4] == "1", module = p[5] == "1")
    }.toList()

    /** What is on the box and what is published as one list, newest first, without the one in use. */
    internal fun merge(kept: List<Version>, published: List<Version>, now: Long): List<Version> {
        val here = kept.associateBy { it.code }
        val out = published.map { p -> here[p.code]?.let { k -> p.copy(kept = true, settings = k.settings, module = k.module) } ?: p } +
            kept.filter { k -> published.none { it.code == k.code } }
        return out.filter { it.code != now }.distinctBy { it.code }.sortedByDescending { it.code }
    }

    /** The version code of a version's name: the build's number and a nought (nt.913 is 9130). */
    internal fun codeOf(name: String): Long? = Regex("""nt\.(\d+)$""").find(name.trim())?.groupValues?.get(1)?.toLongOrNull()?.times(10)

    private class Release(
        @SerializedName("tag_name") val tag: String?,
        @SerializedName("body") val body: String?,
        @SerializedName("published_at") val at: String?,
        @SerializedName("draft") val draft: Boolean = false,
        @SerializedName("assets") val assets: List<File>?
    ) {
        class File(@SerializedName("name") val name: String?, @SerializedName("browser_download_url") val url: String?, @SerializedName("size") val size: Long, @SerializedName("digest") val digest: String?)
    }

    /** GitHub's answer to "which releases", the OS's own ones read. */
    internal fun releases(json: String): List<Version> = Gson().fromJson(json, Array<Release>::class.java).orEmpty().mapNotNull { r ->
        val tag = r.tag?.takeIf { it.startsWith("os-v") && !r.draft } ?: return@mapNotNull null
        val name = tag.removePrefix("os-v")
        fun asset(f: Release.File?): Asset? = f?.url?.takeIf { trusted(it) }?.let { Asset(it, f.size, f.digest?.removePrefix("sha256:")?.takeIf { d -> d.length == 64 }) }
        val apk = asset(r.assets?.firstOrNull { it.name?.startsWith("neon-tokyo-os") == true && it.name.endsWith(".apk") })
        val zip = asset(r.assets?.firstOrNull { it.name?.startsWith("neon-tokyo-os-magisk") == true && it.name.endsWith(".zip") })
        if (apk == null && zip == null) return@mapNotNull null
        val at = runCatching {
            SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.ENGLISH).apply { timeZone = TimeZone.getTimeZone("UTC") }.parse(r.at.orEmpty())?.time
        }.getOrNull() ?: 0L
        Version(codeOf(name) ?: return@mapNotNull null, name, at, brought(r.body), apk = apk, zip = zip)
    }

    /** A release's notes as a line for the page: its first points, without the checksum. */
    internal fun brought(body: String?): String? = body.orEmpty().lineSequence()
        .map { it.trim().trimStart('-', '*', '#', ' ') }
        .filter { it.isNotEmpty() && !it.startsWith("SHA-256") && !it.startsWith("Commit ") && !it.startsWith("Neon Tokyo OS ") }
        .take(3).joinToString(". ") { it.trimEnd('.') }
        .let { if (it.length > 190) it.take(188).substringBeforeLast(' ') + "\u2026" else it }
        .ifEmpty { null }

    private fun trusted(url: String): Boolean = runCatching { java.net.URI(url) }.getOrNull()?.let { it.scheme == "https" && it.host == "github.com" } == true

    private val http by lazy { OkHttpClient.Builder().connectTimeout(15, TimeUnit.SECONDS).readTimeout(30, TimeUnit.SECONDS).build() }

    private fun published(): List<Version> {
        val out = mutableListOf<Version>()
        // (the Google TV app's releases share the list: a second page before the OS's older ones are out of sight)
        for (page in 1..3) {
            val url = "https://api.github.com/repos/${BuildConfig.GITHUB_OWNER}/${BuildConfig.GITHUB_REPO}/releases?per_page=100&page=$page"
            val text = http.newCall(Request.Builder().url(url).header("Accept", "application/vnd.github+json").build()).execute().use { r ->
                if (!r.isSuccessful) throw java.io.IOException("GitHub answered ${r.code}")
                r.body?.string().orEmpty()
            }
            out += releases(text)
            if (Regex("\"tag_name\"").findAll(text).count() < 100) break
        }
        return out
    }

    // ---- going back

    /** Goes back to [v]; [asThen] with Home and the settings as they were when the box left it. */
    fun back(context: Context, v: Version, asThen: Boolean) {
        val app = context.applicationContext
        synchronized(busy) {
            if (going is Going.Fetching || going is Going.Readying) return
            if (com.lumera.app.livetv.LiveRecordings.busy()) { going = Going.No(v.code, "A recording is under way. Go back when it is done"); return }
            going = Going.Readying(v.code)
        }
        Log.i(TAG, "back to ${v.name} (${v.code}), as then $asThen")
        scope.launch {
            val no = runCatching { change(app, v, asThen) }.getOrElse { Log.w(TAG, "not gone back", it); it.message ?: "It didn\u2019t go through" }
            if (no != null) {
                runCatching { OsHandover.dir(app.filesDir).deleteRecursively() }
                Log.w(TAG, "no: $no")
                going = Going.No(v.code, no)
            }
        }
    }

    /** Null when the box is on its way (this process ends within seconds), or why not. */
    private fun change(app: Context, v: Version, asThen: Boolean): String? {
        RootShell.askAgain()
        if (!ready(app)) return "Neon Tokyo OS needs root for this: allow it in Magisk, under Superuser"
        readKept(RootShell.run("sh $SCRIPT list", 10_000).orEmpty())
        // (a version older than the module on the box needs its own module, or the next start undoes it)
        val whole = v.code < system
        if (!v.kept || (whole && !v.module)) {
            val asset = if (whole) v.zip else v.apk ?: v.zip
            if (asset == null) return "This version can\u2019t be put on this box any more"
            fetch(app, v, asset, if (asset == v.zip) "zip" else "apk")?.let { return it }
        }
        going = Going.Readying(v.code)
        leave(app)
        // What the version finds: the database in its form, and its settings
        val files = app.filesDir
        val hand = OsHandover.begin(files)
        val schema = DbSchema.read(RootShell.run("sh $SCRIPT schema ${v.code}"))?.database
        if (schema != null && schema.version < LUMERA_DB_VERSION) {
            val copy = File(app.cacheDir, "versions-db")
            copyDatabase(app, copy)
            try { OsDowngrade.write(copy, schema, File(hand, "lumera_db")) } finally { copy.delete() }
        }
        if (asThen && v.settings) {
            val to = File(hand, "prefs")
            RootShell.run("sh $SCRIPT prefs ${v.code} ${RootShell.quote(to.path)}") ?: return "The settings from then couldn\u2019t be read"
            // (the box's looks and Home, never what one is signed in to: that stays as it is now)
            to.listFiles()?.forEach { if (it.name.removeSuffix(".xml") !in OsBackup.FILES) it.delete() }
        }
        OsHandover.seal(files, now.takeIf { it > 0 } ?: codeNow(app), v.code)
        // On its own from here: putting the version on ends this process and its root shell
        RootShell.run("setsid sh $SCRIPT go ${v.code} > /dev/null 2>&1 < /dev/null &") ?: return "The box didn\u2019t take the version"
        return null
    }

    private fun fetch(app: Context, v: Version, asset: Asset, end: String): String? {
        val dir = File(app.cacheDir, "versions").apply { deleteRecursively(); mkdirs() }
        val file = File(dir, "version.$end")
        try {
            // (the file, the box's own copy of it, Android's, and the app it makes)
            val room = dir.usableSpace
            if (room in 1 until asset.size * 4) return "The box needs ${(asset.size * 4 - room) / 1_000_000 + 1} MB more free room"
            going = Going.Fetching(v.code, 0f)
            val digest = MessageDigest.getInstance("SHA-256")
            http.newCall(Request.Builder().url(asset.url).build()).execute().use { r ->
                if (!r.isSuccessful) return "GitHub answered ${r.code}. Try again in a while"
                val body = r.body ?: return "GitHub sent nothing. Try again in a while"
                val total = body.contentLength().takeIf { it > 0 } ?: asset.size
                var got = 0L
                var told = 0L
                file.outputStream().use { out ->
                    val buffer = ByteArray(128 * 1024)
                    val input = body.byteStream()
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        out.write(buffer, 0, n); digest.update(buffer, 0, n); got += n
                        if (got - told > total / 100) { told = got; going = Going.Fetching(v.code, (got.toFloat() / total).coerceIn(0f, 1f)) }
                    }
                }
                if (got < total) return "The download was cut short. Try again"
            }
            val sha = digest.digest().joinToString("") { "%02x".format(it) }
            if (asset.sha256 != null && !sha.equals(asset.sha256, ignoreCase = true)) return "The file isn\u2019t the one that was published, so it was thrown away"
            if (end == "apk") PrivappGuard.problem(app, file)?.let { return it }
            RootShell.run("sh $SCRIPT put ${v.code} ${RootShell.quote(v.name)} ${RootShell.quote(file.path)}", 120_000) ?: return "The box couldn\u2019t keep the version"
            return null
        } catch (e: java.io.IOException) {
            return "The download stopped: ${e.message}"
        } finally {
            dir.deleteRecursively()
        }
    }

    // ---- standing by

    /**
     * An update is about to be put on: this version and the box's data are kept first, and the
     * update stands on trial, so the box comes back here by itself if it can't start.
     */
    fun beforeUpdate(context: Context) {
        if (!NeonOs.box) return
        runCatching {
            if (!ready(context)) return
            leave(context)
            RootShell.run("sh $SCRIPT trial; setsid sh $SCRIPT watch > /dev/null 2>&1 < /dev/null &")
        }.onFailure { Log.w(TAG, "the update has no way back: ${it.message}") }
    }

    /** The update was turned down, or Android wouldn't have it. */
    fun stayed() {
        if (NeonOs.box && RootShell.granted) scope.launch { RootShell.run("[ -f $SCRIPT ] && sh $SCRIPT stayed") }
    }

    /**
     * As Home starts: says that a version was gone back to, and, where root is already granted,
     * keeps the version in use a while later, so there is a way back whichever way the next one comes.
     */
    fun start(context: Context) {
        if (!NeonOs.box) return
        val app = context.applicationContext
        now = codeNow(app)
        arrived(app)
        if (keeping) return
        keeping = true
        Thread.sleep(75_000L)
        if (RootShell.granted && ready(app)) RootShell.run("sh $SCRIPT keep", 120_000)
    }
    @Volatile private var keeping = false

    /** version.sh's note for the version that starts next: "back 9130 9100". */
    internal class Note(val why: String, val from: Long, val to: Long) {
        companion object {
            fun read(text: String?): Note? = text?.trim()?.split(' ')?.takeIf { it.size == 3 }?.let { (w, f, t) -> Note(w, f.toLongOrNull() ?: return null, t.toLongOrNull() ?: return null) }
        }
    }

    internal fun nameOf(code: Long) = "nt.${code / 10}"

    private fun arrived(app: Context) {
        val file = File(app.filesDir, "version-note")
        val n = Note.read(runCatching { file.takeIf { it.exists() }?.readText() }.getOrNull()) ?: return
        file.delete()
        Log.i(TAG, "arrived: ${n.why} ${n.from} -> ${n.to} on $now")
        if (n.why == "failed" || now != n.to) {
            OsNotices.add(app, Glyph.Update, "Still on ${nameOf(now)}", "The box couldn\u2019t go to ${nameOf(n.to)}. Nothing has changed", key = "version")
            return
        }
        // (the version left isn't offered again at every start, only what comes after it)
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putLong("left", maxOf(n.from, n.to)).apply()
        val (title, words) = if (n.why == "auto") "Back on ${nameOf(n.to)} by itself" to "${nameOf(n.from)} didn\u2019t start as it should. Everything is as it was"
        else "Back on ${nameOf(n.to)}" to "Your profiles, history and settings came along"
        OsNotices.add(app, Glyph.Restart, title, words, key = "version")
        // (said on the screen too, once Home is up and the overlay it is drawn on is there)
        Thread.sleep(4_000L)
        for (i in 1..20) { if (com.lumera.app.overlay.NeonOverlayService.versionBanner(title, words)) break; Thread.sleep(1_000L) }
    }

    /** [name] was tried and left: it stays in the list, and is not put forward by itself. */
    fun wasLeft(context: Context, name: String): Boolean =
        NeonOs.box && (codeOf(name) ?: Long.MAX_VALUE) <= context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getLong("left", 0L)

    /** version.sh is in its place, as this version has it. Asks for root where it hasn't been. */
    private fun ready(context: Context): Boolean {
        if (scriptSet) return true
        val text = context.assets.open("os/version.sh").use { it.readBytes().decodeToString() }
        scriptSet = RootShell.run("mkdir -p $STATE && printf %s ${RootShell.quote(text)} > $SCRIPT.new && mv $SCRIPT.new $SCRIPT && chmod 755 $SCRIPT", 10_000) != null
        return scriptSet
    }
    @Volatile private var scriptSet = false

    /** The version in use, its settings and a whole copy of its database kept. */
    private fun leave(context: Context) {
        val dir = File(context.filesDir, "leaving").apply { deleteRecursively(); mkdirs() }
        runCatching { copyDatabase(context, File(dir, "lumera_db")) }.onFailure { Log.w(TAG, "no copy of the database: ${it.message}") }
        RootShell.run("sh $SCRIPT leave", 120_000) ?: throw IllegalStateException("This version couldn\u2019t be kept first, so nothing was changed")
    }

    /** The database in use written whole to [out], the last seconds' changes with it. */
    private fun copyDatabase(context: Context, out: File) {
        val db = context.getDatabasePath("lumera_db")
        if (!db.exists()) return
        out.delete()
        // (opened in the mode Room has it in: anything else tries to change it under the film app)
        val flags = android.database.sqlite.SQLiteDatabase.OPEN_READWRITE or android.database.sqlite.SQLiteDatabase.ENABLE_WRITE_AHEAD_LOGGING
        android.database.sqlite.SQLiteDatabase.openDatabase(db.path, null, flags).use {
            it.execSQL("VACUUM INTO ?", arrayOf(out.path))
        }
    }

    private fun codeNow(context: Context): Long = androidx.core.content.pm.PackageInfoCompat.getLongVersionCode(context.packageManager.getPackageInfo(context.packageName, 0))
}
