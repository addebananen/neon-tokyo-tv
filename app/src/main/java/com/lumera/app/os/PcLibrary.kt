package com.lumera.app.os

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.database.sqlite.SQLiteDatabase
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.File

/**
 * Neon Tokyo OS: every game the owner's PCs offer to stream, read from what Moonlight already
 * knows, so the OS can list them as its own and start one straight away.
 *
 * Moonlight keeps, for each PC it has paired with, the PC's list of games exactly as Sunshine or
 * Apollo gave it (`cache/applist/<pc uuid>`, the GameStream XML) and each game's box art
 * (`cache/boxart/<pc uuid>/<app id>.png`), and its PCs in `databases/computers4.db`. That is
 * Moonlight's own folder, so it is copied into the OS's cache in ONE root call (Magisk asks the
 * owner once; a refusal leaves the games kept as Moonlight shortcuts, see [OsShortcuts]). Each PC
 * is then asked for its games itself, as Moonlight ([PcFresh]), so the list is the PC's own now.
 *
 * A game starts through Moonlight's ShortcutTrampoline with the PC's UUID and the game's id:
 * Moonlight wakes the PC if it sleeps (Wake-on-LAN), connects, starts the game and streams it, the
 * box's controllers passed through to the PC as they are. A game added on the PC (Playnite's
 * ApolloSync puts every game there) shows at the next look while the PC is on, asked of it
 * directly; with the PC off, as Moonlight last saw it.
 */
object PcLibrary {
    private const val TAG = "PcLibrary"
    private const val TRAMPOLINE = "com.limelight.ShortcutTrampoline"
    private const val PREFS = "neon_os_pc_library"
    private const val DEMO_PKG = "demo.moonlight"

    data class Game(
        /** Moonlight's package that knows this PC. */
        val pkg: String,
        val pcUuid: String,
        val pcName: String,
        val appId: String,
        val title: String,
        /** The box art Moonlight keeps for it (Sunshine's, often the launcher's cover), or null. */
        val boxArt: File?,
        val hdr: Boolean = false
    ) {
        val key: String get() = "$pcUuid/$appId"

        /** A PC's own way in rather than a game: its desktop, or Steam's Big Picture with all of Steam in it. */
        val isFrontEnd: Boolean get() = frontEnd(title)
    }

    data class Library(val games: List<Game>, val pcs: List<String>, val at: Long) {
        val isEmpty get() = games.isEmpty()
    }

    /** The library as last read (the Games tab and the game view show it at once and read it again behind). */
    var now by mutableStateOf(Library(emptyList(), emptyList(), 0L))
        private set

    /** Whether the last read needed root and was refused or had none (then only Moonlight's shortcuts are listed). */
    var rootless by mutableStateOf(false)
        private set

    @Volatile private var lastRead = 0L

    /**
     * Read again at the next look: Moonlight came to the front, where a PC may have just been
     * paired or its games changed (a PC paired a minute ago stayed missing for ten, round 2).
     */
    fun stale() { lastRead = 0L }

    /** Whether [pkg] is a Moonlight this library reads. */
    fun isMoonlight(pkg: String): Boolean = OsGames.services.firstOrNull { it.name == "Moonlight" }?.packages?.contains(pkg) == true

    /**
     * Reads the PCs' games again where the last read is older than [freshMs]. Never on the main
     * thread. With no Moonlight there is nothing to read.
     */
    fun load(context: Context, freshMs: Long = 10 * 60_000L): Library {
        if (OsGames.demo) {
            val l = demoLibrary()
            now = l
            Log.i(TAG, "games ${l.games.size} on ${l.pcs.size} PC (demo)")
            return l
        }
        val t = System.currentTimeMillis()
        if (t - lastRead < freshMs && lastRead > 0L) return now
        lastRead = t
        val pkgs = OsGames.services.first { it.name == "Moonlight" }.packages.filter { p ->
            runCatching { context.packageManager.getPackageInfo(p, 0) }.isSuccess
        }
        if (pkgs.isEmpty()) {
            now = Library(emptyList(), emptyList(), t)
            Log.i(TAG, "no Moonlight")
            return now
        }
        val into = File(context.cacheDir, "pc-library")
        // (a copy that failed this once, root slow to answer on a busy box, leaves the last one: the
        // PCs' games were gone for ten minutes)
        val copied = copyAsRoot(context, pkgs, into) || pkgs.any { File(into, it).isDirectory }
        rootless = !copied
        val l = build(context, pkgs, into, copied, t)
        now = l
        Log.i(TAG, "games ${l.games.size} on ${l.pcs.size} PCs" + if (!copied) " (no root: Moonlight's shortcuts only)" else "")
        // Then each PC asked itself (as Moonlight, [PcFresh]), behind, on a lane of its own: a
        // game added on the PC since Moonlight was last open is listed a moment later, not after
        // the next visit to Moonlight; a PC that is off costs the list nothing
        if (copied) freshLane.execute {
            var changed = 0
            for (p in pkgs) {
                val own = File(into, p)
                if (own.isDirectory) changed += runCatching { PcFresh.refresh(p, own, File(freshDir(context), p)) }.getOrDefault(0)
            }
            if (changed > 0 && lastRead == t) {
                val fresh = build(context, pkgs, into, true, t)
                now = fresh
                Log.i(TAG, "games ${fresh.games.size} on ${fresh.pcs.size} PCs (asked of the PCs)")
            }
        }
        return l
    }

    /** Asking the PCs themselves, one look at a time, behind the list read from the copy. */
    private val freshLane = java.util.concurrent.Executors.newSingleThreadExecutor { r -> Thread(r, "pc-fresh").apply { isDaemon = true } }

    /** Where the lists and covers the PCs gave themselves are kept ([PcFresh]), a folder for each Moonlight. */
    private fun freshDir(context: Context) = File(context.filesDir, "pc-fresh")

    /**
     * The games in the OS's copy of each Moonlight's cache ([into]), each PC's list the one it
     * gave itself where it has ([PcFresh], kept in the OS's own files), played last first.
     */
    private fun build(context: Context, pkgs: List<String>, into: File, copied: Boolean, t: Long): Library {
        val games = ArrayList<Game>()
        val pcs = LinkedHashSet<String>()
        if (copied) for (pkg in pkgs) {
            val own = File(into, pkg)
            if (!own.isDirectory) continue
            val fresh = File(freshDir(context), pkg)
            val names = pcNames(File(own, "computers4.db"))
            // (a PC paired in Moonlight is known whether or not its list has been kept yet:
            // function critic 11 found one with no list sent to Moonlight's own pairing again)
            pairedPcs(File(own, "computers4.db")).forEach { uuid -> names[uuid]?.let { pcs += it } }
            val uuids = sortedSetOf<String>().apply {
                File(own, "applist").list()?.let { addAll(it) }
                File(fresh, "applist").list()?.let { addAll(it) }
            }
            for (uuid in uuids) {
                val pc = names[uuid] ?: continue // a PC Moonlight no longer keeps
                val list = File(fresh, "applist/$uuid").takeIf { it.isFile } ?: File(own, "applist/$uuid")
                val apps = runCatching { parseApps(list.readText()) }.getOrDefault(emptyList())
                if (apps.isNotEmpty()) pcs += pc
                for (a in apps) {
                    val art = sequenceOf(File(own, "boxart/$uuid/${a.id}.png"), File(fresh, "boxart/$uuid/${a.id}.png"))
                        .firstOrNull { it.isFile && it.length() > 0 }
                    games += Game(pkg, uuid, pc, a.id, a.title, art, a.hdr)
                }
            }
        }
        return Library(sorted(games, played(context)), pcs.toList(), t)
    }

    /**
     * Copies each Moonlight's lists, box art and PC list into [into] (the OS's own cache), made the
     * OS's own (owner and SELinux label of its cache folder), in one su call. False without root.
     */
    private fun copyAsRoot(context: Context, pkgs: List<String>, into: File): Boolean {
        if (!RootShell.possible) return false
        val cache = context.cacheDir.absolutePath
        val d = RootShell.quote(into.absolutePath)
        val script = buildString {
            // (made beside the last copy and then put in its place: the covers on screen are read from it)
            append("to=$d; d=\"\$to.new\"; rm -rf \"\$d\"; mkdir -p \"\$d\"; ")
            for (p in pkgs) {
                val s = RootShell.quote("/data/data/$p")
                append("s=$s; if [ -d \"\$s\" ]; then mkdir -p \"\$d/$p\"; ")
                append("cp -r \"\$s/cache/applist\" \"\$s/cache/boxart\" \"\$d/$p/\" 2>/dev/null; ")
                append("cp \"\$s\"/databases/computers4.db* \"\$d/$p/\" 2>/dev/null; fi; ")
            }
            append("u=\$(stat -c %u ${RootShell.quote(cache)}); chown -R \$u:\$u \"\$d\"; chmod -R u+rwX \"\$d\"; ")
            append("c=\$(ls -Zd ${RootShell.quote(cache)} | awk '{print \$1}'); chcon -R \"\$c\" \"\$d\" 2>/dev/null || restorecon -R \"\$d\" 2>/dev/null; ")
            append("rm -rf \"\$to.old\"; mv \"\$to\" \"\$to.old\" 2>/dev/null; mv \"\$d\" \"\$to\" && echo copied; rm -rf \"\$to.old\"")
        }
        val out = RootShell.run(script, 20_000) ?: return false
        return out.contains("copied") && into.canRead()
    }

    /** Moonlight's PCs, UUID to name, from its own database (read from the copy). */
    private fun pcNames(db: File): Map<String, String> {
        if (!db.isFile) return emptyMap()
        return runCatching {
            SQLiteDatabase.openDatabase(db.path, null, SQLiteDatabase.OPEN_READONLY).use { sql ->
                sql.rawQuery("SELECT UUID, ComputerName FROM Computers", null).use { c ->
                    buildMap { while (c.moveToNext()) put(c.getString(0), c.getString(1)) }
                }
            }
        }.onFailure { Log.w(TAG, "PC list: ${it.message}") }.getOrDefault(emptyMap())
    }

    /** The PCs Moonlight has paired with (their certificate kept), by UUID; none if it can't be read. */
    private fun pairedPcs(db: File): Set<String> {
        if (!db.isFile) return emptySet()
        return runCatching {
            SQLiteDatabase.openDatabase(db.path, null, SQLiteDatabase.OPEN_READONLY).use { sql ->
                sql.rawQuery("SELECT UUID FROM Computers WHERE ServerCert IS NOT NULL AND length(ServerCert) > 0", null).use { c ->
                    buildSet { while (c.moveToNext()) add(c.getString(0)) }
                }
            }
        }.getOrDefault(emptySet())
    }

    internal data class App(val title: String, val id: String, val hdr: Boolean)

    /** The games in a PC's GameStream list (`<App><AppTitle>…</AppTitle><ID>…</ID>…</App>`). */
    internal fun parseApps(xml: String): List<App> =
        Regex("<App>(.*?)</App>", RegexOption.DOT_MATCHES_ALL).findAll(xml).mapNotNull { m ->
            val body = m.groupValues[1]
            fun tag(t: String) = Regex("<$t>([^<]*)</$t>").find(body)?.groupValues?.get(1)?.trim()
            val title = tag("AppTitle")?.let(::unescape)?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            val id = tag("ID")?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            App(title, id, tag("IsHdrSupported") == "1")
        }.distinctBy { it.id }.toList()

    private fun unescape(s: String) = s
        .replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&apos;", "'").replace("&#39;", "'").replace("&amp;", "&")

    internal fun frontEnd(title: String): Boolean {
        val t = title.lowercase().trim()
        return t == "desktop" || t == "steam big picture" || t == "big picture" || t == "virtual desktop" || t == "playnite"
    }

    /** Played last first, then by name; a PC's desktop and Big Picture at the end. */
    internal fun sorted(games: List<Game>, played: Map<String, Long>): List<Game> =
        games.sortedWith(
            compareBy<Game> { it.isFrontEnd }
                .thenByDescending { played[it.key] ?: 0L }
                .thenBy { it.title.lowercase() }
        )

    private fun played(context: Context): Map<String, Long> =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).all.mapNotNull { (k, v) -> (v as? Long)?.let { k to it } }.toMap()

    /** When [game] was last started from the OS, or 0. */
    fun playedAt(context: Context, game: Game): Long =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getLong(game.key, 0L)

    /**
     * Starts [game] on its PC through Moonlight: it wakes the PC, connects and streams the game.
     * False where Moonlight could not be started.
     */
    fun play(context: Context, game: Game): Boolean {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putLong(game.key, System.currentTimeMillis()).apply()
        started = game.pkg to game.title
        if (game.pkg != DEMO_PKG) OsGames.played(context, game.pkg)
        // (first in its row from now on)
        now = now.copy(games = sorted(now.games, played(context)))
        if (game.pkg == DEMO_PKG) {
            Log.i(TAG, "play ${game.title} on ${game.pcName} (demo)")
            return true
        }
        val intent = Intent().apply {
            component = ComponentName(game.pkg, TRAMPOLINE)
            putExtra("UUID", game.pcUuid)
            putExtra("Name", game.pcName)
            putExtra("AppId", game.appId)
            putExtra("AppName", game.title)
            if (game.hdr) putExtra("HDR", true)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        // (Moonlight set up for the box first: 4K 60, HDR, the pads' motion, the first time only)
        MoonlightTune.thenStart(context, game.pkg) {
            val ok = runCatching { context.startActivity(intent) }.isSuccess
            refused = !ok
            Log.i(TAG, "play ${game.title} on ${game.pcName} started=$ok")
        }
        return true
    }

    /** Android wouldn't open Moonlight at all the last time it was asked. */
    @Volatile var refused = false
        private set

    @Volatile private var started: Pair<String, String>? = null

    /** The PC game last started from the OS in [pkg] (Moonlight), by name, for the game bar and captures. */
    fun playingIn(pkg: String): String? = started?.takeIf { it.first == pkg }?.second

    /** The CI's stand-ins (`--es games demo`): one PC with games of the kind a Steam library has, and its ways in. */
    private fun demoLibrary(): Library {
        val pc = "Gaming PC"
        val titles = listOf(
            "Forza Horizon 5", "Elden Ring", "Hades II", "Cyberpunk 2077", "It Takes Two",
            "Rocket League", "Hollow Knight", "Baldur's Gate 3", "Desktop", "Steam Big Picture"
        )
        val hdr = setOf("Forza Horizon 5", "Cyberpunk 2077", "Elden Ring")
        val games = titles.mapIndexed { i, t -> Game(DEMO_PKG, "DEMO-PC-UUID", pc, (1000 + i).toString(), t, null, t in hdr) }
        return Library(sorted(games, emptyMap()), listOf(pc), System.currentTimeMillis())
    }
}
