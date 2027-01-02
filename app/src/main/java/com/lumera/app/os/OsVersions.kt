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
        /** When it was published, or, for one never published, last used on this box. */
        val at: Long,
        /** What it brought, for a published one. */
        val brought: String? = null,
        val kept: Boolean = false,
        /** The settings as they were when the box left it are kept too. */
        val settings: Boolean = false,
        val module: Boolean = false,
        val apk: Asset? = null,
        val zip: Asset? = null,
        /** When this box last left it; 0 for one it hasn't been on. */
        val used: Long = 0L,
        /** Home as it looks on it, for a published one. */
        val picture: Asset? = null
    ) {
        val short: String get() = name.substringAfterLast('-')
    }

    data class Asset(val url: String, val size: Long, val sha256: String?)

    /** Where a change of version stands. */
    sealed class Going {
        data class Fetching(val code: Long, val part: Float) : Going()
        data class Readying(val code: Long, val doing: String? = null) : Going()
        data class No(val code: Long, val why: String) : Going()
    }

    var list by mutableStateOf<List<Version>>(emptyList())
        private set
    var going by mutableStateOf<Going?>(null)
        private set
    var looking by mutableStateOf(false)
        private set
    /** Magisk hasn't let Neon Tokyo OS have root: nothing can be gone back to until it does. */
    var noRoot by mutableStateOf(false)
        private set
    /** GitHub didn't answer: only the versions kept on the box can be gone to. */
    var offline by mutableStateOf(false)
        private set

    /** What GitHub said last, and when: the page asks it again after five minutes. */
    @Volatile private var last: List<Version> = emptyList()
    @Volatile private var asked = 0L
    @Volatile private var now = 0L
    @Volatile private var system = 0L
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val busy = Any()
    /** Counts the goings and their stops: a fetch whose number has passed is over, whatever it still finds. */
    @Volatile private var run = 0
    @Volatile private var fetching: okhttp3.Call? = null
    private fun prefs(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    // ---- the list

    /** How many there were to go back to when the page last looked (nothing is asked for it). */
    fun seen(context: Context): Int = if (list.isNotEmpty()) list.size else runCatching {
        val mine = codeNow(context)
        Gson().fromJson(prefs(context).getString("list", null), Array<Version>::class.java).orEmpty().count { it.code != mine }
    }.getOrDefault(0)

    /** Reads what the box keeps and what GitHub has; the page asks as it opens. */
    fun look(context: Context) {
        if (!NeonOs.box || looking) return
        looking = true
        if (going is Going.No) going = null
        val app = context.applicationContext
        val prefs = prefs(app)
        // (the list as it was last seen, at once; the box and GitHub are asked behind it)
        if (list.isEmpty()) list = runCatching { Gson().fromJson(prefs.getString("list", null), Array<Version>::class.java).orEmpty().toList() }.getOrDefault(emptyList())
            .let { seen -> val mine = codeNow(app); seen.filter { it.code != mine } }
        scope.launch {
            try {
                now = codeNow(app)
                RootShell.askAgain()
                val rooted = ready(app)
                noRoot = !rooted
                val left = prefs.getLong("left", 0L)
                val kept = if (rooted) readKept(RootShell.run("sh $SCRIPT list; sh $SCRIPT pictures ${RootShell.quote(pictures(app).path)}", 10_000).orEmpty()) else emptyList()
                if (last.isEmpty()) last = list.filter { it.apk != null || it.zip != null }.map { it.copy(kept = false, settings = false, module = false, used = 0L) }
                list = merge(kept, last, now, left)
                val fresh = asked != 0L && android.os.SystemClock.elapsedRealtime() - asked < 5 * 60_000L
                val published = if (fresh) Result.success(last) else runCatching { published() }.onSuccess { last = it; asked = android.os.SystemClock.elapsedRealtime() }
                list = merge(kept, published.getOrDefault(last), now, left)
                offline = published.isFailure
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
        Version(p[1].toLongOrNull() ?: return@mapNotNull null, p[2], (p[3].toLongOrNull() ?: 0L) * 1000L, kept = true, settings = p[4] == "1", module = p[5] == "1", used = (p[3].toLongOrNull() ?: 0L) * 1000L)
    }.toList()

    /**
     * What is on the box and what is published as one list, newest first, without the one in use.
     * One newer than it is there when the box has it or has [left] it: a new one is Updates' to offer.
     */
    internal fun merge(kept: List<Version>, published: List<Version>, now: Long, left: Long = 0L): List<Version> {
        val here = kept.associateBy { it.code }
        val out = published.map { p -> here[p.code]?.let { k -> p.copy(kept = true, settings = k.settings, module = k.module, used = k.used) } ?: p } +
            kept.filter { k -> published.none { it.code == k.code } }
        return out.filter { it.code != now && (it.code < now || it.kept || it.code <= left) }.distinctBy { it.code }.sortedByDescending { it.code }
    }

    /** The version in use, as the list says the others. */
    fun current(context: Context): Version = remember ?: runCatching {
        val i = context.packageManager.getPackageInfo(context.packageName, 0)
        Version(androidx.core.content.pm.PackageInfoCompat.getLongVersionCode(i), i.versionName ?: BuildConfig.VERSION_NAME, 0L).also { remember = it }
    }.getOrElse { Version(0L, BuildConfig.VERSION_NAME, 0L) }
    @Volatile private var remember: Version? = null

    /** A day as it is said: "Today, 11:32", "Yesterday, 21:10", "Tue 29 Dec, 21:10". */
    internal fun day(at: Long, now: Long = System.currentTimeMillis()): String {
        fun f(p: String, t: Long) = SimpleDateFormat(p, Locale.ENGLISH).format(Date(t))
        val clock = f("HH:mm", at)
        return when {
            f("yyyyMMdd", at) == f("yyyyMMdd", now) -> "Today, $clock"
            f("yyyyMMdd", at) == f("yyyyMMdd", now - 24 * 3_600_000L) -> "Yesterday, $clock"
            now - at > 300L * 24 * 3_600_000L -> f("d MMM yyyy", at)
            else -> "${f("EEE d MMM", at)}, $clock"
        }
    }

    /** The same in the middle of a sentence: "today at 11:32", "Friday 25 December". */
    internal fun moment(at: Long, now: Long = System.currentTimeMillis()): String {
        fun f(p: String, t: Long) = SimpleDateFormat(p, Locale.ENGLISH).format(Date(t))
        return when {
            f("yyyyMMdd", at) == f("yyyyMMdd", now) -> "today at ${f("HH:mm", at)}"
            f("yyyyMMdd", at) == f("yyyyMMdd", now - 24 * 3_600_000L) -> "yesterday at ${f("HH:mm", at)}"
            now - at > 300L * 24 * 3_600_000L -> f("d MMMM yyyy", at)
            else -> f("EEEE d MMMM", at)
        }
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
        val home = asset(r.assets?.firstOrNull { it.name?.startsWith("neon-home") == true })
        val zip = asset(r.assets?.firstOrNull { it.name?.startsWith("neon-tokyo-os-magisk") == true && it.name.endsWith(".zip") })
        if (apk == null && zip == null) return@mapNotNull null
        val at = runCatching {
            SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.ENGLISH).apply { timeZone = TimeZone.getTimeZone("UTC") }.parse(r.at.orEmpty())?.time
        }.getOrNull() ?: 0L
        Version(codeOf(name) ?: return@mapNotNull null, name, at, brought(r.body, codeOf(name)), apk = apk, zip = zip, picture = home)
    }

    /**
     * A release's notes as a line for the page: what [OsNews] says of it, else which parts of the box
     * they speak of ("Games: ..."), for the rest is written to who builds it; without any, its first points.
     */
    internal fun brought(body: String?, code: Long? = null): String? {
        val lines = body.orEmpty().lineSequence()
            .map { it.trim().trimStart('-', '*', '#', ' ') }
            .filter { it.isNotEmpty() && !it.startsWith("SHA-256") && !it.startsWith("Commit ") && !it.startsWith("Neon Tokyo OS ") }
            .toList()
        OsNews.of(code, lines)?.let { return "New in it: $it" }
        val parts = lines.map { it.substringBefore(": ", "") }
            .filter { it.length in 3..28 && it[0].isUpperCase() && it.none(Char::isDigit) }.distinct().take(4)
        if (parts.isNotEmpty()) return "New in it: " + if (parts.size == 1) parts[0] else parts.dropLast(1).joinToString(", ") + " and " + parts.last()
        return lines.take(3).joinToString(". ") { it.trimEnd('.') }
            .let { if (it.length > 190) it.take(188).substringBeforeLast(' ') + "\u2026" else it }
            .ifEmpty { null }
    }

    private fun trusted(url: String): Boolean = runCatching { java.net.URI(url) }.getOrNull()?.let { it.scheme == "https" && it.host == "github.com" } == true

    private val http by lazy { OsNet.builder().connectTimeout(15, TimeUnit.SECONDS).readTimeout(30, TimeUnit.SECONDS).build() }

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
            run++
            going = Going.Readying(v.code)
        }
        val mine = run
        Log.i(TAG, "back to ${v.name} (${v.code}), as then $asThen")
        scope.launch {
            val no = try { change(app, v, asThen, mine) } catch (e: No) { e.message } catch (e: Exception) {
                Log.w(TAG, "not gone back", e)
                "It didn\u2019t go through, and nothing has changed. Try again"
            }
            // (stopped: said at the press already, and another version may be on its way)
            if (run != mine) { Log.i(TAG, "stopped"); return@launch }
            runCatching { OsHandover.dir(app.filesDir).deleteRecursively() }
            Log.w(TAG, "no: $no")
            going = no?.let { Going.No(v.code, it) }
        }
    }

    /** Stops fetching a version; nothing has been changed until it is here whole. */
    fun stop() {
        synchronized(busy) {
            if (going !is Going.Fetching) return
            run++
            going = null
        }
        fetching?.let { c -> kotlin.concurrent.thread(name = "versions-stop") { runCatching { c.cancel() } } }
    }

    /** Whether going to [v] restarts the whole box (it is older than the module, whose own copy goes back too). */
    fun restarts(v: Version): Boolean = system != 0L && v.code < system

    /** A reason in the owner's words. */
    private class No(why: String) : Exception(why)

    /**
     * Doesn't come back when the box goes (this process ends with it). Gives why it didn't, or null
     * when there is nothing to say: the owner stopped it, or it waits for a better moment.
     */
    private fun change(app: Context, v: Version, asThen: Boolean, mine: Int): String? {
        RootShell.askAgain()
        if (!ready(app)) return "Neon Tokyo OS needs root for this: allow it in Magisk, under Superuser"
        readKept(RootShell.run("sh $SCRIPT list", 10_000).orEmpty())
        // (a version older than the module on the box needs its own module, or the next start undoes it)
        val whole = v.code < system
        if (!v.kept || (whole && !v.module)) {
            val asset = if (whole) v.zip else v.apk ?: v.zip
            if (asset == null) return "This version can\u2019t be put on this box any more"
            fetch(app, v, asset, if (asset == v.zip) "zip" else "apk", mine)?.let { return it }
            if (run != mine) return null
            // (a film or a game begun while it was fetched is not ended by it)
            if (com.lumera.app.livetv.LiveRecordings.busy() || runCatching { com.lumera.app.launcher.homeUpdates(app).watching() }.getOrDefault(false)) {
                Log.i(TAG, "fetched, kept until the owner asks again: something is on")
                OsNotices.add(app, Glyph.Restart, "${v.short} is ready", "Go to it from Settings, System, Earlier versions when it suits you", key = "version")
                going = null
                looking = false
                look(app)
                return null
            }
        }
        synchronized(busy) { if (run != mine) return null; going = Going.Readying(v.code) }
        fun doing(what: String) = synchronized(busy) { if (run == mine) going = Going.Readying(v.code, what) }
        doing("Packing your profiles\u2026")
        leave(app)
        // What the version finds: the database in its form, and its settings
        val files = app.filesDir
        val hand = OsHandover.begin(files)
        val schema = DbSchema.read(RootShell.run("sh $SCRIPT schema ${v.code}"))?.database
        if (schema != null && schema.version < LUMERA_DB_VERSION) {
            val copy = File(app.cacheDir, "versions-db")
            copyDatabase(app, copy)
            try { OsDowngrade.write(copy, schema, File(hand, "lumera_db")) } finally { copy.delete() }
        } else if (schema != null && schema.version > LUMERA_DB_VERSION) {
            // (forward to one that knew more: what only it knows is in the database it left behind.
            // Should that not go together, the version takes this one's up by itself, as in an update)
            val copy = File(app.cacheDir, "versions-db")
            runCatching {
                RootShell.run("sh $SCRIPT db ${v.code} ${RootShell.quote(hand.path)}") ?: return@runCatching
                copyDatabase(app, copy)
                OsDowngrade.bringUp(File(hand, "lumera_db"), copy, schema)
            }.onFailure { Log.w(TAG, "its own database left out: ${it.message}"); File(hand, "lumera_db").delete() }
            copy.delete()
        }
        if (asThen && v.settings) {
            doing("Finding Home as it was\u2026")
            val to = File(hand, "prefs")
            RootShell.run("sh $SCRIPT prefs ${v.code} ${RootShell.quote(to.path)}") ?: return "The settings from then couldn\u2019t be read"
            // (the box's looks and Home, never what one is signed in to: that stays as it is now)
            to.listFiles()?.forEach { if (it.name.removeSuffix(".xml") !in OsBackup.FILES) it.delete() }
        }
        OsHandover.seal(files, now.takeIf { it > 0 } ?: codeNow(app), v.code)
        val note = File(files, "version-note").apply { delete() }
        doing("Putting it on\u2026")
        // On its own from here: putting the version on ends this process and its root shell
        RootShell.run("setsid sh $SCRIPT go ${v.code} > /dev/null 2>&1 < /dev/null &") ?: return "The box didn\u2019t take the version"
        // (still here after that: Android, or Magisk, wouldn't have it)
        val from = android.os.SystemClock.elapsedRealtime()
        while (android.os.SystemClock.elapsedRealtime() - from < 4 * 60_000L) {
            Thread.sleep(500L)
            if (Note.read(runCatching { note.readText() }.getOrNull())?.why == "failed") {
                note.delete()
                return "The box wouldn\u2019t take ${v.short}. Nothing has changed"
            }
        }
        return "The box didn\u2019t answer. Restart it, then try again"
    }

    private fun fetch(app: Context, v: Version, asset: Asset, end: String, mine: Int): String? {
        // (a folder of its own: one just stopped clears up only after itself)
        val dir = File(app.cacheDir, "versions").apply { deleteRecursively() }.let { File(it, "$mine") }.apply { mkdirs() }
        val file = File(dir, "version.$end")
        try {
            // (the file, the box's own copy of it, Android's, and the app it makes)
            val room = dir.usableSpace
            if (room in 1 until asset.size * 4) return "The box needs ${(asset.size * 4 - room) / 1_000_000 + 1} MB more free room"
            synchronized(busy) { if (run != mine) return null; going = Going.Fetching(v.code, 0f) }
            val digest = MessageDigest.getInstance("SHA-256")
            http.newCall(Request.Builder().url(asset.url).build()).also { fetching = it }.execute().use { r ->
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
                        if (run != mine) return null
                        out.write(buffer, 0, n); digest.update(buffer, 0, n); got += n
                        if (got - told > total / 100) { told = got; synchronized(busy) { if (run == mine) going = Going.Fetching(v.code, (got.toFloat() / total).coerceIn(0f, 1f)) } }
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
            Log.w(TAG, "the download stopped", e)
            return "The internet went away while it was fetched. Nothing has changed, try again"
        } finally {
            dir.deleteRecursively()
        }
    }

    // ---- standing by

    /**
     * An update is about to be put on: this version and the box's data are kept first, and the
     * update stands on trial, so the box comes back here by itself if it can't start. Gives what to
     * ask the owner first when the box has no room for that, unless they know ([anyway]).
     */
    fun beforeUpdate(context: Context, anyway: Boolean = false): String? {
        if (!NeonOs.box) return null
        runCatching {
            if (!ready(context)) return null
            val lacks = lacks()
            if (lacks > 0) return if (anyway) null else "The box lacks $lacks MB to keep this version, so there would be no way back to it. Make room first, or press Install now to go on without one."
            leave(context)
            prefs(context).edit().putLong("updating", codeNow(context)).apply()
            RootShell.run("sh $SCRIPT trial; setsid sh $SCRIPT watch > /dev/null 2>&1 < /dev/null &")
        }.onFailure { Log.w(TAG, "the update has no way back: ${it.message}") }
        return null
    }

    private fun lacks(): Long = RootShell.run("sh $SCRIPT lacks")?.trim()?.toLongOrNull() ?: 0L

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
        updated(app)
        arrived(app)
        if (keeping) return
        keeping = true
        // (on a thread of its own: it never ends, and the caller's holds the Home that started it,
        // found by the health run's heap, run 894)
        kotlin.concurrent.thread(name = "os-versions", isDaemon = true) { keepOn(app) }
    }

    private fun keepOn(app: Context) {
        Thread.sleep(75_000L)
        runCatching { if (RootShell.granted && ready(app)) RootShell.run("sh $SCRIPT keep", 120_000) }
        // Home's picture with it, so the list shows what each version looked like: taken when Home
        // stands clear, and again twice a day, as Home is changed
        while (true) Thread.sleep(if (RootShell.granted && homeClear && homeBare && picture(app)) 12 * 3_600_000L else 60_000L)
    }
    @Volatile private var keeping = false

    /** Home is on the screen with nothing over it (Home says so). */
    @Volatile var homeClear = false
    /** And nothing of its own is up: no switcher, no panel, not the quiet clock. */
    @Volatile var homeBare = false

    private fun pictures(c: Context) = File(c.filesDir, "versions-home")

    private fun picture(app: Context): Boolean = runCatching {
        val shot = File(app.cacheDir, "home-now.png")
        val small = File(app.cacheDir, "home-now.webp")
        try {
            RootShell.run("sh $SCRIPT snap ${RootShell.quote(shot.path)}", 20_000) ?: return false
            // (something came over it meanwhile)
            if (!homeClear || !homeBare) return false
            val o = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
            android.graphics.BitmapFactory.decodeFile(shot.path, o)
            o.inJustDecodeBounds = false
            o.inSampleSize = (o.outWidth / 960).coerceAtLeast(1)
            val b = android.graphics.BitmapFactory.decodeFile(shot.path, o) ?: return false
            @Suppress("DEPRECATION") val webp = android.graphics.Bitmap.CompressFormat.WEBP
            small.outputStream().use { b.compress(webp, 84, it) }
            b.recycle()
            RootShell.run("sh $SCRIPT picture ${RootShell.quote(small.path)}") ?: return false
            pictures(app).mkdirs()
            small.copyTo(File(pictures(app), "${codeNow(app)}.webp"), overwrite = true)
            Log.i(TAG, "home's picture kept")
            true
        } finally { shot.delete(); small.delete() }
    }.getOrDefault(false)

    /** Home as it looked on [v], or null. Reads files, and GitHub once for one only published. */
    fun pictureOf(context: Context, v: Version): android.graphics.Bitmap? = runCatching {
        val dir = pictures(context)
        val own = File(dir, "${v.code}.webp")
        val theirs = File(dir, "${v.code}.jpg")
        if (!own.exists() && !theirs.exists() && v.picture != null) {
            dir.mkdirs()
            val part = File(dir, "${v.code}.part")
            http.newCall(Request.Builder().url(v.picture.url).build()).execute().use { r -> if (r.isSuccessful) r.body?.byteStream()?.use { i -> part.outputStream().use { i.copyTo(it) } } }
            part.renameTo(theirs)
        }
        android.graphics.BitmapFactory.decodeFile((if (own.exists()) own else theirs).path)
    }.getOrNull()

    /** When the box took on the update it is on, for a day after; 0 otherwise. The way back stands first in Settings then. */
    fun updatedAt(context: Context): Long =
        if (!NeonOs.box) 0L else prefs(context).getLong("updated", 0L).takeIf { System.currentTimeMillis() - it in 0..24 * 3_600_000L } ?: 0L

    private fun updated(app: Context) {
        val p = prefs(app)
        val from = p.getLong("updating", 0L)
        if (from == 0L || now == from) return
        p.edit().remove("updating").putLong("updated", if (now > from) System.currentTimeMillis() else 0L).apply()
    }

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
        prefs(app).edit().remove("updated").apply()
        Log.i(TAG, "arrived: ${n.why} ${n.from} -> ${n.to} on $now")
        if (n.why == "failed" || now != n.to) {
            OsNotices.add(app, Glyph.Update, "Still on ${nameOf(now)}", "The box couldn\u2019t go to ${nameOf(n.to)}. Nothing has changed", key = "version")
            return
        }
        // (the version left isn't offered again at every start, only what comes after it)
        prefs(app).edit().putLong("left", maxOf(n.from, n.to)).apply()
        val (title, words) = when {
            n.why == "auto" -> "Back on the version before" to "The new one didn\u2019t start, so the box went back by itself. Nothing is lost"
            OsHandover.tookSettings -> "Back on ${nameOf(n.to)}" to "Home and settings are as they were then. Your profiles and history came along"
            else -> "${if (n.to > n.from) "Now" else "Back"} on ${nameOf(n.to)}" to "Your profiles, history and settings came along"
        }
        OsNotices.add(app, Glyph.Restart, title, words, key = "version")
        // (said on the screen too, once Home is up and the overlay it is drawn on is there)
        Thread.sleep(4_000L)
        for (i in 1..20) { if (com.lumera.app.overlay.NeonOverlayService.versionBanner(title, words, holdMs = if (n.why == "auto") 12_000L else 7_000L)) break; Thread.sleep(1_000L) }
    }

    /** [name] was tried and left: it stays in the list, and is not put forward by itself. */
    fun wasLeft(context: Context, name: String): Boolean =
        NeonOs.box && (codeOf(name) ?: Long.MAX_VALUE) <= prefs(context).getLong("left", 0L)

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
        lacks().takeIf { it > 0 }?.let { throw No("The box lacks $it MB to keep this version first, so nothing was changed. Make room and try again") }
        val dir = File(context.filesDir, "leaving").apply { deleteRecursively(); mkdirs() }
        runCatching { copyDatabase(context, File(dir, "lumera_db")) }.onFailure { Log.w(TAG, "no copy of the database: ${it.message}") }
        RootShell.run("sh $SCRIPT leave", 120_000) ?: throw No("This version couldn\u2019t be kept first, so nothing was changed")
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
