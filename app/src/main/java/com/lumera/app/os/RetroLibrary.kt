package com.lumera.app.os

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.util.Log
import android.util.LruCache
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import org.json.JSONObject
import java.io.File

/**
 * Neon Tokyo OS: the classic games on the box, each on its own, as a console lists them, rather
 * than one RetroArch card. RetroArch's own playlists are read (it writes one per console when it
 * scans a folder of games, and one of the games played last), with its box art where it has
 * fetched some, and a game is started straight in RetroArch with its core, as the well-known
 * front ends do.
 *
 * RetroArch keeps its playlists in the box's shared storage or in its own folder, where an
 * ordinary app can't read them; on the SK3 they are read as root (Magisk asks once on the TV, and
 * Adrian answers that himself), and without it the row is simply not shown. OS app only.
 */
object RetroLibrary {
    private const val TAG = "RetroLibrary"
    private const val ACTIVITY = "com.retroarch.browser.retroactivity.RetroActivityFuture"
    private const val STORAGE = "/storage/emulated/0"
    private const val PREFS = "neon_os_games"

    data class Game(
        /** RetroArch's name for it, region and all ("Super Mario World (USA)"), as its art is named. */
        val label: String,
        val path: String,
        /** The core to play it with, or null where RetroArch is left to choose. */
        val core: String?,
        /** The console's playlist name ("Nintendo - Super Nintendo Entertainment System"). */
        val db: String,
        val pkg: String
    ) {
        /** The name as shown: without the region and the dump's marks in brackets. */
        val name: String get() = shortName(label)
        val console: Console get() = consoleOf(db)
    }

    data class Console(val short: String, val name: String, val color: Color)

    data class Library(val games: List<Game>, val recent: List<Game>, val consoles: List<Console>) {
        val isEmpty get() = games.isEmpty()
    }

    /** The library as last read (the Games tab shows it at once and reads it again behind). */
    var now by mutableStateOf(Library(emptyList(), emptyList(), emptyList()))
        private set

    private val SYSTEMS = listOf(
        // (the Super Nintendo before the NES: its playlist's name has the NES's in it)
        "Super Nintendo" to Console("SNES", "Super Nintendo", Color(0xFFB58CFF)),
        "Nintendo Entertainment System" to Console("NES", "NES", Color(0xFFFF5A5A)),
        "Family Computer Disk System" to Console("Famicom Disk", "Famicom Disk System", Color(0xFFFF5A5A)),
        "Nintendo 64" to Console("N64", "Nintendo 64", Color(0xFF52D8FF)),
        "GameCube" to Console("GameCube", "GameCube", Color(0xFF8A7DFF)),
        "Nintendo - Wii" to Console("Wii", "Wii", Color(0xFF7FDCFF)),
        "Game Boy Advance" to Console("GBA", "Game Boy Advance", Color(0xFF7C6BFF)),
        "Game Boy Color" to Console("GB Color", "Game Boy Color", Color(0xFFFFC84D)),
        "Game Boy" to Console("Game Boy", "Game Boy", Color(0xFF9ED86A)),
        "Nintendo DS" to Console("DS", "Nintendo DS", Color(0xFFDDE6F0)),
        "Virtual Boy" to Console("Virtual Boy", "Virtual Boy", Color(0xFFFF4D4D)),
        "Mega Drive" to Console("Mega Drive", "Mega Drive", Color(0xFF4D8BFF)),
        "Genesis" to Console("Mega Drive", "Mega Drive", Color(0xFF4D8BFF)),
        "Master System" to Console("Master System", "Master System", Color(0xFFFF6A48)),
        "Game Gear" to Console("Game Gear", "Game Gear", Color(0xFF45CCFF)),
        "Mega-CD" to Console("Mega-CD", "Mega-CD", Color(0xFF4D8BFF)),
        "32X" to Console("32X", "32X", Color(0xFFFFB84D)),
        "Saturn" to Console("Saturn", "Saturn", Color(0xFFB0B8C8)),
        "Dreamcast" to Console("Dreamcast", "Dreamcast", Color(0xFFFF8A3D)),
        "PlayStation Portable" to Console("PSP", "PlayStation Portable", Color(0xFFB0B8C8)),
        "PlayStation 2" to Console("PS2", "PlayStation 2", Color(0xFF3E6BFF)),
        "PlayStation" to Console("PlayStation", "PlayStation", Color(0xFF8AB4FF)),
        "PC Engine" to Console("PC Engine", "PC Engine", Color(0xFFFF8AD8)),
        "Neo Geo Pocket" to Console("Neo Geo Pocket", "Neo Geo Pocket", Color(0xFFFFB84D)),
        "Neo Geo" to Console("Neo Geo", "Neo Geo", Color(0xFFFFD84D)),
        "Arcade" to Console("Arcade", "Arcade", Color(0xFFFF3D9A)),
        "MAME" to Console("Arcade", "Arcade", Color(0xFFFF3D9A)),
        "FBNeo" to Console("Arcade", "Arcade", Color(0xFFFF3D9A)),
        "Atari - 2600" to Console("Atari 2600", "Atari 2600", Color(0xFFFF8A3D)),
        "Atari - 7800" to Console("Atari 7800", "Atari 7800", Color(0xFFFF8A3D)),
        "Lynx" to Console("Lynx", "Atari Lynx", Color(0xFFFFB84D)),
        "WonderSwan" to Console("WonderSwan", "WonderSwan", Color(0xFF86FF6A)),
        "- DOS" to Console("DOS", "DOS", Color(0xFF9EB0C8))
    )

    /** The console of a playlist named [db] ("Nintendo - Game Boy.lpl"), by its well-known name. */
    /** The console called [short] ("SNES"), or null. */
    fun consoleShort(short: String): Console? = SYSTEMS.firstOrNull { it.second.short == short }?.second

    fun consoleOf(db: String): Console = consoles.getOrPut(db) { consoleNamed(db) }
    // (asked for each game of a list, many times over: thirty names looked through each time)
    private val consoles = java.util.concurrent.ConcurrentHashMap<String, Console>()

    private fun consoleNamed(db: String): Console {
        val name = db.removeSuffix(".lpl")
        SYSTEMS.firstOrNull { (key, _) -> name.contains(key, ignoreCase = true) }?.let { return it.second }
        val tail = name.substringAfterLast(" - ").ifBlank { "Classic" }
        return Console(tail, tail, Color(0xFFB58CFF))
    }

    /** "Super Mario World (USA) [!]" → "Super Mario World"; a name that is all brackets stays as it is. */
    fun shortName(label: String): String {
        val cut = label.replace(Regex("""\s*[(\[][^)\]]*[)\]]"""), "").trim()
        return cut.ifBlank { label.trim() }
    }

    private val REGIONS = setOf("USA", "Europe", "Japan", "World", "Asia", "Australia", "Brazil", "Canada", "China", "France", "Germany", "Italy", "Korea", "Netherlands", "Spain", "Sweden", "UK")

    /** Where the dump is from, as its name says ("USA", "USA, Europe"), or null. */
    fun region(label: String): String? =
        Regex("""\(([^)]*)\)""").findAll(label).map { it.groupValues[1] }
            .firstOrNull { g -> g.split(",").map { it.trim() }.all { it in REGIONS } }

    /** The art's file name: RetroArch puts an underscore for each of & * / : ` < > ? \ | in the game's name. */
    fun artName(label: String): String = label.map { if (it in "&*/:`<>?\\|") '_' else it }.joinToString("")

    // ── Reading RetroArch's files ──
    //
    // Straight from the folder where the box lets it (all-files access), else as root in as few
    // calls as can be: Magisk may say so on the TV for each one, so a whole folder is read in one.

    private fun installed(context: Context): List<String> =
        OsGames.services.first { it.name == "RetroArch" }.packages.filter { pkg ->
            runCatching { context.packageManager.getPackageInfo(pkg, 0) }.isSuccess
        }

    /** A shell script as root, `§` standing for the shell's `$`; its output, or null without root. */
    private fun sh(script: String, timeoutMs: Long = 8_000): String? =
        RootShell.run(script.replace("§", "$") + "; true", timeoutMs)

    private fun words(paths: List<String>) = paths.joinToString(" ") { RootShell.quote(it) }

    private fun keys(body: String): Map<String, String> {
        val keys = HashMap<String, String>()
        for (line in body.lineSequence()) {
            val eq = line.indexOf('=')
            if (eq > 0) keys[line.substring(0, eq).trim()] = line.substring(eq + 1).trim().trim('"')
        }
        return keys
    }

    /** RetroArch's own settings file for [pkg], where it says where its playlists and art are. */
    private fun config(pkg: String): Pair<String, Map<String, String>>? {
        val places = listOf(
            "$STORAGE/Android/data/$pkg/files/retroarch.cfg",
            "/data/data/$pkg/retroarch.cfg",
            "$STORAGE/RetroArch/retroarch.cfg"
        )
        for (place in places) {
            val f = File(place)
            runCatching { if (f.canRead()) return place to keys(f.readText()) }
        }
        val out = sh("for f in ${words(places)}; do if [ -f \"§f\" ]; then echo \"§f\"; cat \"§f\"; break; fi; done") ?: return null
        val first = out.lineSequence().firstOrNull()?.trim()?.takeIf { it.startsWith("/") } ?: return null
        return first to keys(out.substringAfter('\n', ""))
    }

    /** A folder as RetroArch writes it: "default" or empty for its own, `~` for the home folder. */
    private fun folder(value: String?, pkg: String): String? {
        if (value.isNullOrBlank() || value == "default") return null
        return when {
            value.startsWith("~/") -> STORAGE + value.substring(1)
            value.startsWith(":/") -> "/data/data/$pkg" + value.substring(1)
            else -> value
        }.trimEnd('/')
    }

    /** The first of [dirs] that holds playlists, with each playlist's text by its file name. */
    private fun playlists(dirs: List<String>): Pair<String, Map<String, String>>? {
        for (d in dirs) {
            val files = File(d).listFiles { f -> f.name.endsWith(".lpl") }
            if (!files.isNullOrEmpty()) return d to files.associate { f -> f.name to runCatching { f.readText() }.getOrDefault("") }
        }
        val out = sh(
            "for d in ${words(dirs)}; do if [ -d \"§d\" ]; then echo \"@@DIR §d\"; " +
                "for f in \"§d\"/*.lpl; do [ -f \"§f\" ] || continue; echo \"@@LPL §{f##*/}\"; cat \"§f\"; echo; done; break; fi; done",
            15_000
        ) ?: return null
        var dir: String? = null
        val bodies = LinkedHashMap<String, StringBuilder>()
        var into: StringBuilder? = null
        for (line in out.lineSequence()) {
            if (line.startsWith("@@DIR ")) {
                dir = line.removePrefix("@@DIR ").trim()
            } else if (line.startsWith("@@LPL ")) {
                val body = StringBuilder()
                bodies[line.removePrefix("@@LPL ").trim()] = body
                into = body
            } else {
                into?.appendLine(line)
            }
        }
        return (dir ?: return null) to bodies.mapValues { it.value.toString() }
    }

    private class Where(val pkg: String, val config: String?, val playlists: String, val thumbnails: String, val cores: String)

    @Volatile private var places: List<Where> = emptyList()
    private val coreLists = HashMap<String, List<String>>()

    /** One playlist's games; DETECT or a missing core falls back to the playlist's own. */
    private fun playlist(body: String, db: String, pkg: String): List<Game> = runCatching {
        val json = JSONObject(body)
        val fallback = json.optString("default_core_path").takeIf { it.isNotBlank() && it != "DETECT" }
        val items = json.optJSONArray("items") ?: return@runCatching emptyList()
        (0 until items.length()).mapNotNull { i ->
            val o = items.optJSONObject(i) ?: return@mapNotNull null
            val path = o.optString("path").takeIf { p -> p.isNotBlank() } ?: return@mapNotNull null
            val label = o.optString("label").ifBlank { path.substringAfterLast('/').substringBeforeLast('.') }
            val core = o.optString("core_path").takeIf { c -> c.isNotBlank() && c != "DETECT" } ?: fallback
            val own = o.optString("db_name").takeIf { d -> d.isNotBlank() && d != "DETECT" }
            Game(label, path, core, (own ?: db).removeSuffix(".lpl"), pkg)
        }
    }.getOrElse { e -> Log.w(TAG, "playlist $db: ${e.message}"); emptyList() }

    @Volatile private var readAt = 0L
    /** Whether the last reading was of the test's made-up games: turned on or off, it is read again. */
    @Volatile private var readDemo = false
    @Volatile private var owedAsked = false

    /**
     * Reads every console's playlist and the games played last, unless read in the last
     * [freshMs]. Never on the main thread.
     */
    fun load(context: Context, freshMs: Long = 10 * 60_000L): Library {
        if (!NeonOs.active) return now
        val at = android.os.SystemClock.elapsedRealtime()
        val made = OsGames.demo
        if (readAt != 0L && at - readAt < freshMs && made == readDemo) return now
        readAt = at
        readDemo = made
        GameSeal.load(context)
        // (a copy of the saves the power or a game put off)
        if (readAt == at && !owedAsked) { owedAsked = true; RetroStick.again(context) }
        // The games sent to the box from a phone or a computer ("Add games"), RetroArch's to play
        val sent = sentGames(context)
        if (OsGames.demo && installed(context).isEmpty()) {
            val demo = demoLibrary()
            // (one that has just come, in its film)
            demo.games.firstOrNull { it.name == "Mario Kart 64" }?.let { GameSeal.demo(it.path) }
            now = if (sent.isEmpty()) demo else withSent(demo, sent)
            Log.i(TAG, "demo ${now.games.size} games, ${now.consoles.size} consoles, ${sent.size} sent")
            warm(context, lastGame(context) ?: demoPlaying())
            return now
        }
        val found = ArrayList<Where>()
        val games = ArrayList<Game>()
        val recent = ArrayList<Game>()
        for (pkg in installed(context)) {
            val cfg = config(pkg)
            val keys = cfg?.second.orEmpty()
            val dirs = listOfNotNull(
                folder(keys["playlist_directory"], pkg),
                "$STORAGE/RetroArch/playlists",
                "$STORAGE/Android/data/$pkg/files/RetroArch/playlists",
                "$STORAGE/Android/data/$pkg/files/playlists",
                "/data/data/$pkg/playlists"
            ).distinct()
            val cores = folder(keys["libretro_directory"], pkg) ?: "/data/data/$pkg/cores"
            // (no playlists yet: still where its cores are, for the games sent to the box)
            val (dir, bodies) = playlists(dirs) ?: run {
                val thumbs = folder(keys["thumbnails_directory"], pkg) ?: "$STORAGE/RetroArch/thumbnails"
                found += Where(pkg, cfg?.first, "", thumbs, cores)
                null
            } ?: continue
            val thumbs = folder(keys["thumbnails_directory"], pkg) ?: (dir.substringBeforeLast('/') + "/thumbnails")
            found += Where(pkg, cfg?.first, dir, thumbs, cores)
            for ((file, body) in bodies) {
                when (val db = file.removeSuffix(".lpl")) {
                    "content_history" -> recent += playlist(body, "", pkg).filter { it.db.isNotBlank() }
                    "content_favorites", "content_music_history", "content_video_history", "content_image_history",
                    "images_history", "music_history", "video_history" -> Unit
                    else -> games += playlist(body, db, pkg)
                }
            }
        }
        places = found
        val pkg = found.firstOrNull()?.pkg ?: installed(context).firstOrNull() ?: ""
        games += sent.map { it.copy(pkg = pkg) }
        val all = games.distinctBy { it.path }.sortedWith(compareBy({ it.console.name }, { it.name.lowercase() }))
        // (the games played last first, with the core their own playlist gives where history said none)
        val byPath = all.associateBy { it.path }
        // (RetroArch's own history names a game sent to the box by the copy put in its data,
        // [RetroStage]: the game as sent, once in the row)
        val stagedAs = all.filter { it.path.startsWith("${GameDrop.ROOT_PATH}/") && it.pkg.isNotEmpty() }
            .associate { RetroStage.gamePath(it.pkg, it.console.short, it.path.substringAfterLast('/')) to it.path }
        val last = recent.map { r -> stagedAs[r.path]?.let { r.copy(path = it) } ?: r }.distinctBy { it.path }.map { r -> byPath[r.path]?.let { g -> if (r.core != null) g.copy(core = r.core) else g } ?: r }
        val consoles = all.map { it.console }.distinctBy { it.short }
        now = Library(all, last, consoles)
        // (no RetroArch's settings read at all: root not answered yet, as while Magisk's first
        // question waits, or refused: read again at the next ask, not ten minutes on; function
        // critic 4)
        if (found.isNotEmpty() && found.all { it.config == null }) readAt = 0L
        Log.i(TAG, "read ${all.size} games, ${consoles.size} consoles, ${last.size} played last (${found.joinToString { it.pkg }})")
        warm(context, lastGame(context) ?: last.firstOrNull())
        return now
    }

    /**
     * The game played last: its box and scene into memory (and fetched, the first time) as the
     * library is read, so the Games tab's Continue card has them from its first frame (visual
     * critic 6: the card stood on its console plate first, its art kept all along).
     */
    private fun warm(context: Context, game: Game?) {
        game ?: return
        if (cachedArt(game) != null && cachedScene(game) != null) return
        Thread {
            runCatching {
                if (art(context, game) == null || scene(context, game) == null) {
                    fetchArt(context, listOf(game))
                    art(context, game); scene(context, game)
                }
            }
        }.apply { isDaemon = true; name = "RetroLibrary.warm" }.start()
    }

    /** The games sent to the box ([GameDrop]), as games of the library (their RetroArch filled in by [load]). */
    private fun sentGames(context: Context): List<Game> =
        GameDrop.playable(GameDrop.listAll(context)).map { k ->
            Game(namedAs(context)[k.path] ?: k.name.substringBeforeLast('.'), k.path, null, k.kind.db, if (OsGames.demo) DEMO_PKG else "")
        }

    private fun withSent(l: Library, sent: List<Game>): Library {
        val all = (sent + l.games).distinctBy { it.path }.sortedWith(compareBy({ it.console.name }, { it.name.lowercase() }))
        // (a game just sent comes first in the row: it is what was sent it to play)
        val recent = (sent.take(1) + l.recent).distinctBy { it.path }
        return Library(all, recent, all.map { it.console }.distinctBy { it.short })
    }

    /** How many games were sent to the box last time the library was read. */
    @Volatile private var sentSeen = -1

    /** Whether [game] is still in the lists. */
    fun has(game: Game): Boolean = now.games.any { it.path == game.path }

    /** [game] out of the lists at once, as it is asked to go ([dropped] then reads what is really there). */
    fun takenOff(game: Game) {
        val l = now
        now = Library(l.games.filter { it.path != game.path }, l.recent.filter { it.path != game.path }, l.consoles.filter { c -> l.games.any { it.path != game.path && it.console.short == c.short } })
    }

    /**
     * A game has just arrived from a phone or a computer: the library is read again behind, and the
     * new game's art fetched, so it shows on the Games tab while the page is still open.
     */
    fun dropped(context: Context) {
        val app = context.applicationContext
        // (one read 2 s after the last game of a batch, not one per file: a folder of 500 games
        // read the whole library, as root, 500 times over; function critic 3)
        synchronized(dropLane) {
            dropNext?.cancel(false)
            dropNext = dropLane.schedule(Runnable { readSent(app) }, 2, java.util.concurrent.TimeUnit.SECONDS)
        }
    }

    private val dropLane = java.util.concurrent.Executors.newSingleThreadScheduledExecutor { r -> Thread(r, "retro-sent").apply { isDaemon = true } }
    private var dropNext: java.util.concurrent.ScheduledFuture<*>? = null

    private fun readSent(app: Context) {
        run {
            // (a game sent on several discs gets its list of them first, so it reads as one game)
            GameDrop.makeDiscLists(app)
            readAt = 0L
            val l = load(app, freshMs = 0L)
            val sent = l.games.filter { it.path.startsWith(GameDrop.ROOT_PATH) }
            if (sent.size != sentSeen) {
                sentSeen = sent.size
                Log.i(TAG, "sent games now ${sent.size}")
            }
            fetchArt(app, sent.take(24))
        }
    }

    /** The games for the Games tab's row: the ones played last, then the rest, A to Z by console. */
    fun row(library: Library, most: Int = 24): List<Game> =
        (library.recent + library.games).distinctBy { it.path }.take(most)

    // ── Playing ──

    /** Cores the box has in [folder] (RetroArch [w]'s own by default), by file name, read once for a game RetroArch was left to choose for. */
    private fun cores(w: Where, folder: String = w.cores): List<String> = synchronized(coreLists) {
        coreLists.getOrPut("${w.pkg}|$folder") {
            File(folder).list()?.toList()
                ?: sh("ls -1 ${RootShell.quote(folder)} 2>/dev/null")?.lines()?.map { it.trim() }.orEmpty()
        }.filter { it.endsWith(".so") }
    }

    private val PREFERRED = mapOf(
        "NES" to listOf("fceumm", "nestopia", "mesen"),
        "Famicom Disk" to listOf("fceumm", "mesen", "nestopia"),
        "SNES" to listOf("snes9x", "bsnes", "mesen-s"),
        "N64" to listOf("mupen64plus_next", "parallel_n64"),
        "GameCube" to listOf("dolphin"),
        "Wii" to listOf("dolphin"),
        "Game Boy" to listOf("gambatte", "sameboy", "mgba"),
        "GB Color" to listOf("gambatte", "sameboy", "mgba"),
        "GBA" to listOf("mgba", "vba_next", "gpsp"),
        "DS" to listOf("melonds", "desmume"),
        "Mega Drive" to listOf("genesis_plus_gx", "picodrive"),
        "Master System" to listOf("genesis_plus_gx", "picodrive"),
        "Game Gear" to listOf("genesis_plus_gx"),
        "Mega-CD" to listOf("genesis_plus_gx", "picodrive"),
        "PlayStation" to listOf("swanstation", "pcsx_rearmed", "mednafen_psx_hw", "mednafen_psx"),
        "PSP" to listOf("ppsspp"),
        "PC Engine" to listOf("mednafen_pce_fast", "mednafen_pce"),
        "Arcade" to listOf("fbneo", "mame2003_plus", "mame"),
        "Neo Geo" to listOf("fbneo"),
        "Dreamcast" to listOf("flycast"),
        "Saturn" to listOf("yabasanshiro", "mednafen_saturn"),
        "Atari 2600" to listOf("stella"),
        "Atari 7800" to listOf("prosystem"),
        "Lynx" to listOf("handy", "mednafen_lynx"),
        "Virtual Boy" to listOf("mednafen_vb"),
        "32X" to listOf("picodrive"),
        "Neo Geo Pocket" to listOf("mednafen_ngp", "race"),
        "WonderSwan" to listOf("mednafen_wswan"),
        "DOS" to listOf("dosbox_pure")
    )

    private fun coreFor(context: Context, game: Game, w: Where): String? {
        // (a player fetched again from the game's options comes first, over RetroArch's own and
        // its playlist's: the mend asked for is the one that plays; function critic 9)
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(againKey(w.pkg, game.console.short), null)?.let { again ->
            if (again.substringAfterLast('/') in cores(w, again.substringBeforeLast('/'))) return again
        }
        game.core?.let { return it }
        return coreOf(game.console.short, w)
    }

    private fun againKey(pkg: String, console: String) = "core_again_${pkg}_$console"
    private fun beforeKey(pkg: String, console: String) = "core_before_${pkg}_$console"

    /**
     * The player RetroArch [w] has for [console]: in its own cores folder (what its menu fetched),
     * else in the one the box fetches into ([RetroCores]); a GLES build counts as its core's own
     * (Mupen64Plus-Next comes as mupen64plus_next_gles3).
     */
    private fun coreOf(console: String, w: Where): String? {
        val wanted = (PREFERRED[console].orEmpty() + listOfNotNull(RetroCoreList.forConsole(console))).distinct()
        for (folder in listOf(w.cores, RetroCoreList.ownFolder(w.pkg))) {
            val have = cores(w, folder)
            val file = wanted.firstNotNullOfOrNull { want -> have.firstOrNull { RetroCoreList.isBuildOf(it, want) } }
            if (file != null) return "$folder/$file"
        }
        return null
    }

    /** Forgets the cores read for RetroArch [pkg] (one was just put there). */
    internal fun forgetCores(pkg: String) = synchronized(coreLists) { coreLists.keys.removeAll { it.startsWith("$pkg|") } }

    /**
     * Fetches behind the players RetroArch has none for, for the consoles in the library (quiet: the
     * first press on a game sent to the box then plays it). Never on the main thread.
     */
    fun prefetchCores(context: Context, library: Library = now) {
        if (OsGames.demo) return
        val w = places.firstOrNull() ?: return
        RetroCores.prefetch(context, library.consoles.map { it.short }.filter { ownEngine(it) == null }, w.pkg) { c -> coreOf(c, w) != null }
    }

    /**
     * A console's own emulator, where one plays it far better than a RetroArch core on a box
     * like this: the GameCube and the Wii in Dolphin. A game of theirs starts in it when it is
     * installed, straight into the game as RetroArch's do.
     */
    internal const val DOLPHIN = "org.dolphinemu.dolphinemu"
    private val OWN_ENGINE = mapOf("GameCube" to DOLPHIN, "Wii" to DOLPHIN)

    /** The emulator of its own that [console] plays in, if it has one. */
    internal fun ownEngine(console: String): String? = OWN_ENGINE[console]

    /**
     * [game]'s player (its console's libretro core) fetched again over the one RetroArch has, as
     * the game's options ask: a nightly build that broke a console is mended in one press
     * (function critic 8). Whether it was. Never on the main thread.
     */
    fun playerAgain(context: Context, game: Game): Boolean {
        if (ownEngine(game.console.short) != null) return false
        val was = places.firstOrNull { it.pkg == game.pkg }?.let { coreFor(context, game, it) }
        val path = RetroCores.fetch(context, game.console.short, game.pkg, force = true)
        val ok = path != null
        if (path != null) context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().apply {
            putString(againKey(game.pkg, game.console.short), path)
            // (what it played in before, to go back to: RetroArch's own player where that was it,
            // else the build kept beside the new one)
            if (was != null && was != path) putString(beforeKey(game.pkg, game.console.short), was)
            else if (RetroCores.hasBefore(context, game.console.short, game.pkg)) remove(beforeKey(game.pkg, game.console.short))
        }.apply()
        forgetCores(game.pkg)
        Log.i(TAG, "player for ${game.console.short} fetched again: $ok")
        return ok
    }

    /** Whether [game]'s console has the player it had before the newest fetched, to go back to. */
    fun hasPlayerBefore(context: Context, game: Game): Boolean =
        ownEngine(game.console.short) == null && (RetroCores.hasBefore(context, game.console.short, game.pkg) ||
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).contains(beforeKey(game.pkg, game.console.short)))

    /**
     * [game]'s player as it was before the newest was fetched, the two changing places: libretro's
     * newest is a nightly build, and one that broke a console had no way back (function critic 13).
     * Whether it was. Never on the main thread.
     */
    fun playerBefore(context: Context, game: Game): Boolean {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val before = prefs.getString(beforeKey(game.pkg, game.console.short), null)
        val ok = if (before != null) {
            val latest = prefs.getString(againKey(game.pkg, game.console.short), null)
            prefs.edit().putString(againKey(game.pkg, game.console.short), before)
                .apply { if (latest != null) putString(beforeKey(game.pkg, game.console.short), latest) else remove(beforeKey(game.pkg, game.console.short)) }
                .apply()
            true
        } else RetroCores.back(game.console.short, game.pkg)
        forgetCores(game.pkg)
        Log.i(TAG, "player for ${game.console.short} as it was before: $ok")
        return ok
    }

    /**
     * [game] from its beginning: the moment it was left at is set aside first (its slots and its
     * own battery save stay, and its channel can go back to where it was), then it starts. Where the box can't take it off, the game starts
     * there and is started over at once.
     */
    fun playFromStart(context: Context, game: Game) {
        val app = context.applicationContext
        // (one start like any other: counted as under way while the save is taken off, and called off with it)
        starting {
            var clean = true
            justBefore.set {
                clean = RetroSaves.setAside(app, game)
                Log.i(TAG, "play ${game.name} from its beginning (${if (clean) "where it was left stands by" else "started over once it runs"})")
                true
            }
            try { play(app, game) } finally { justBefore.remove() }
            if (!clean && opened) kotlin.concurrent.thread(name = "retro-from-start") {
                repeat(50) {
                    Thread.sleep(500L)
                    val s = RetroCommand.status() ?: return@repeat
                    if (s.game != null && !s.paused) {
                        Thread.sleep(500L)
                        RetroCommand.send("RESET")
                        return@thread
                    }
                }
            }
            opened
        }
    }

    /**
     * [game] at another of its moments ([RetroSaveFiles.MOMENTS]): that one is made where it opens,
     * and where it was left stands by, so going back loses nothing. Where the box can't, the game
     * starts and is taken there once it runs.
     *
     * With the very same game paused behind Home it needn't start over: [bringBack] has it come to the
     * front as it is, and it goes to that save there ([backAtOnce]).
     */
    fun playAt(context: Context, game: Game, slot: Int, bringBack: (() -> Unit)? = null) {
        val app = context.applicationContext
        starting {
            Log.i(TAG, "play ${game.name} at slot $slot")
            if (bringBack != null && backAtOnce(app, game, slot, bringBack)) return@starting true
            if (calledOff()) return@starting false
            var set = true
            justBefore.set {
                set = RetroSaves.startAt(app, game, slot)
                // (as root it can only be a full box: never started somewhere else than was asked for)
                if (!set && (RootShell.possible || slot < 0)) {
                    cannot(app, game, "Couldn't go back to that save", "The box may be out of room \u00B7 free some and try again", glyph = com.lumera.app.launcher.Glyph.Bin)
                    false
                } else true
            }
            try { play(app, game) } finally { justBefore.remove() }
            if (!set && opened && slot >= 0) kotlin.concurrent.thread(name = "retro-play-at") {
                repeat(50) {
                    Thread.sleep(500L)
                    val s = RetroCommand.status() ?: return@repeat
                    if (s.game != null && !s.paused) {
                        Thread.sleep(500L)
                        RetroCommand.send("LOAD_STATE_SLOT $slot")
                        return@thread
                    }
                }
            }
            opened
        }
    }

    /**
     * [game] taken to [slot] in the RetroArch that has it paused behind Home: a second, not a start. Only for
     * a quick save or a slot, whose file holds all of it; a place from before, another's or an earlier day
     * brings the game's own save too, which a running RetroArch would write over. Where it stood is set
     * aside first, as for any other start. False, with that RetroArch ended, where it didn't answer: it starts then.
     */
    private fun backAtOnce(app: Context, game: Game, slot: Int, bringBack: () -> Unit): Boolean {
        if (slot !in 0..9 || game.pkg.isEmpty() || OsGames.demo || !RootShell.possible) return false
        if (!RetroPeople.mine(app, game) || playing(app, game.pkg)?.path != game.path) return false
        if (RootShell.run("pidof ${RootShell.quote(game.pkg)} >/dev/null && echo up || echo down", 3_000)?.contains("up") != true) return false
        if (!RetroSaves.startAt(app, game, slot, stop = false)) return false
        synchronized(gate) { if (calledOff()) return true; launched = true }
        android.os.Handler(android.os.Looper.getMainLooper()).post(bringBack)
        // (it answers once it is in front; the game's name is asked again, or a game changed in its own menu would be taken there)
        repeat(25) {
            Thread.sleep(120L)
            // (twice: its picture may still be on its way back at the first answer, and a load then is lost)
            RetroCommand.status(300) ?: return@repeat
            Thread.sleep(200L)
            val s = RetroCommand.status(300) ?: return@repeat
            val said = s.game
            if (said != null && RetroCommand.sameName(listOf(game.name, game.label, game.path.substringAfterLast('/').substringBeforeLast('.')), said)) {
                RetroCommand.send("LOAD_STATE_SLOT $slot")
                Log.i(TAG, "${game.name}: at slot $slot at once")
                return true
            }
        }
        Log.i(TAG, "${game.name}: RetroArch behind didn't answer, started over")
        RootShell.run("am force-stop ${RootShell.quote(game.pkg)}; echo ok", 4_000)
        launched = false
        return false
    }

    /**
     * What is left to do the very moment before a game opens (its saves set as asked for): not sooner,
     * or a start called off while a disc was copied had already moved where it was left. False: it doesn't open.
     */
    private val justBefore = ThreadLocal<() -> Boolean>()

    private fun has(context: Context, pkg: String): Boolean =
        runCatching { context.packageManager.getPackageInfo(pkg, 0) }.isSuccess

    private fun store(context: Context, pkg: String) {
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse("market://details?id=$pkg")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    /**
     * Starts [game] in RetroArch with its core, as front ends do; without a core it opens
     * RetroArch on its own for the game to be chosen there. The core is looked for behind the
     * main thread (as root where RetroArch's folder is its own). A GameCube or Wii game starts
     * in Dolphin where the box has it.
     */
    fun play(context: Context, game: Game) {
        val app = context.applicationContext
        if (game.pkg == DEMO_PKG) {
            Log.i(TAG, "play ${game.name} (${game.console.short}, demo)")
            remember(app, game)
            return
        }
        // (Play pressed: a no to root given before is asked once more, since the owner may have
        // allowed the OS in Magisk since; never on a timer, so the prompt only comes with a press)
        if (!RootShell.possible) RootShell.askAgain()
        val own = ownEngine(game.console.short)
        if (own != null && has(app, own)) {
            starting { startOwn(app, game, own) }
            return
        }
        if (game.pkg.isEmpty()) {
            // (sent to the box before its emulator was on it: that one's page in the store first)
            val wanted = own ?: "com.retroarch.aarch64"
            Log.i(TAG, "play ${game.name}: nothing to play it in yet, to the store page of $wanted")
            why = "${if (own != null) "Dolphin" else "RetroArch"} plays it, and it isn\u2019t on the box yet"
            store(app, wanted)
            return
        }
        starting { start(app, game) }
    }

    /** One start on its way, until its game has been asked for; [off]: the owner thought better of it. */
    private class Way { @Volatile var off = false }
    private val gate = Any()
    private var way: Way? = null
    private var next: (() -> Boolean)? = null
    private val mine = ThreadLocal<Way>()

    /** A game is on its way: its disc copied, its player fetched, Magisk asking (minutes at the worst). */
    val underWay: Boolean get() = synchronized(gate) { way?.off == false || next != null }

    /** How the last start went: false where no game was opened (a banner has said why). */
    @Volatile var opened = true
        private set

    /** Why the last start came to nothing, in a line, for the channel it was started from; null: not known. */
    @Volatile var why: String? = null
        private set

    /** A game's channel is on the screen and says itself why its game didn't open: no banner over it as well. */
    @Volatile var saidThere = false

    private fun cannot(context: Context, game: Game, title: String, line: String, glyph: com.lumera.app.launcher.Glyph) {
        why = "$title. ${line.replace(" \u00B7 ", ", ")}"
        if (!saidThere) gettingReady(context, game, title, line, holdMs = 8_000L, glyph = glyph)
    }

    /** Whether the last start got as far as asking Android for the game: nothing takes it back then. */
    @Volatile var launched = false
        private set

    /** Back, or Home, while a game is on its way: it doesn't open later over something else (function critic 16). */
    fun cancelStart() = synchronized(gate) {
        next = null
        way?.let { if (!launched) { it.off = true; Log.i(TAG, "the start was called off") } }
        Unit
    }

    private fun calledOff() = mine.get()?.off == true

    /**
     * One start at a time: a second press while a disc is still copied began it all again, and
     * restarted the game the first had just opened (function critic 15). One called off lets the
     * next in as soon as it has let go.
     */
    private fun starting(work: () -> Boolean) {
        // (asked by a continue, or by a start from the beginning, already under way: part of it)
        if (mine.get() != null) { opened = !calledOff() && runCatching(work).getOrDefault(false); return }
        val my = synchronized(gate) {
            val w = way
            if (w != null) { if (w.off) next = work else Log.i(TAG, "a game is on its way already"); return }
            Way().also { way = it; launched = false; why = null }
        }
        kotlin.concurrent.thread(name = "retro-play") { carry(my) { opened = runCatching(work).onFailure { Log.w(TAG, "start: ${it.message}") }.getOrDefault(false) } }
    }

    private fun continuing(work: () -> Unit) {
        val my = synchronized(gate) {
            if (way != null) { Log.i(TAG, "a game is on its way already"); return }
            Way().also { way = it; launched = false; why = null }
        }
        opened = true
        kotlin.concurrent.thread(name = "retro-continue") { carry(my) { runCatching(work).onFailure { Log.w(TAG, "continue: ${it.message}") } } }
    }

    private fun carry(my: Way, work: () -> Unit) {
        mine.set(my)
        try { work() } finally {
            mine.remove()
            val then = synchronized(gate) { way = null; next.also { next = null } }
            if (then != null) starting(then)
        }
    }

    /**
     * Back into [game], the classic game left last: RetroArch brought to the front by [bringBack]
     * while it still has a game in play (it answers on the box, paused where the game menu left
     * it, and carries on as it comes back), else [game] started again (where it was left, its
     * auto save).
     */
    fun continueGame(context: Context, game: Game, bringBack: () -> Unit) {
        val app = context.applicationContext
        if (game.pkg == DEMO_PKG) { play(app, game); return }
        val engine = ownEngine(game.console.short)
        // (left by somebody else: never on in their game; one's own place, or its beginning)
        if (engine == null && !RetroPeople.mine(app, game)) { play(app, game); return }
        if (engine != null) {
            // (Dolphin: to the front while it runs, as a fresh start would end the game in it
            // unsaved; else the game started)
            // (function critic 3: Dolphin's launcher entry is not the intent its game was started
            // with, so Android put a new game list on top of the running game; the same intent
            // again, without clearing the task, brings that task forward as it is, and where
            // Dolphin isn't running it starts the game, so it needs no root to tell)
            continuing {
                val down = RootShell.possible && RootShell.run("pidof ${RootShell.quote(engine)} >/dev/null && echo up || echo down", 3_000)?.contains("down") == true
                if (down) play(app, game)
                else {
                    if (calledOff()) return@continuing
                    launched = true
                    val ok = runCatching { app.startActivity(ownIntent(app, game, engine, fresh = false)) }.isSuccess
                    Log.i(TAG, "continue ${game.name}: $engine to the front ($ok)")
                    if (!ok) play(app, game)
                }
            }
            return
        }
        continuing {
            val status = RetroCommand.status()
            // (RetroArch left in the background stops its loop and answers no command: still
            // running, it is brought back as it is, never started over; function critic 4)
            val running = status != null || (RootShell.possible && game.pkg.isNotEmpty() &&
                RootShell.run("pidof ${RootShell.quote(game.pkg)} >/dev/null && echo up || echo down", 3_000)?.contains("up") == true)
            Log.i(TAG, "continue ${game.name}: RetroArch ${if (status != null) "has ${status.game ?: "a game"}, to the front" else if (running) "runs behind, to the front" else "has none, start it"}")
            if (calledOff()) return@continuing
            if (running) { launched = true; android.os.Handler(android.os.Looper.getMainLooper()).post(bringBack) }
            else play(app, game)
        }
    }

    /**
     * Starts [game] in its console's own emulator [engine] (Dolphin): the game's own address on
     * the box, which the emulator is let read (scoped storage gives it no other way to a file it
     * didn't make), and its path as well for a build that reads paths.
     */
    private fun startOwn(context: Context, game: Game, engine: String, again: Boolean = false): Boolean {
        // (the controller in hand set up in Dolphin first: it maps nothing by itself on Android)
        val ready = runCatching { DolphinTune.ensure(context, engine, game.console.short) }
            .onFailure { Log.w(TAG, "pads for $engine: ${it.message}") }.getOrDefault(true)
        runCatching { DolphinTune.look(context, engine, game.path) }
        val uri = GameDrop.uriOf(context, game.path)
        val intent = ownIntent(context, game, engine, fresh = true, uri = uri)
        if (calledOff()) { Log.i(TAG, "play ${game.name}: called off"); return false }
        launched = true
        val started = runCatching { context.startActivity(intent) }.isSuccess
        Log.i(TAG, "play ${game.name} (${game.console.short}) in $engine by ${if (uri != null) "its address" else "its path"} started=$started")
        if (started) remember(context, game, engine)
        if (started && !ready && !again) firstRun(context, game, engine)
        return started
    }

    /**
     * The intent [game] starts with in [engine]: its front door, the game's own address (let read)
     * and its path. [fresh]: a new start (it reads the game handed over only as it is created);
     * else the same intent bringing a running game's task forward as it is.
     */
    private fun ownIntent(context: Context, game: Game, engine: String, fresh: Boolean, uri: android.net.Uri? = GameDrop.uriOf(context, game.path)): Intent {
        val pm = context.packageManager
        // (the TV's own front door where the box is a TV to Android, else the phone's: both start
        // a game handed to them)
        val door = (if (pm.hasSystemFeature(android.content.pm.PackageManager.FEATURE_LEANBACK)) pm.getLeanbackLaunchIntentForPackage(engine) else null)?.component
            ?: pm.getLaunchIntentForPackage(engine)?.component
            ?: ComponentName(engine, "$engine.ui.main.MainActivity")
        return Intent(Intent.ACTION_MAIN).apply {
            component = door
            if (uri != null) {
                data = uri
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            putExtra("AutoStartFile", game.path)
            addFlags(if (fresh) Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP else Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    /**
     * Dolphin's very first start: its folder isn't there to write the controller into until it has
     * run, and it reads the controller only as a game boots. So once its folder appears the pad is
     * written and the game started again, once, with a banner that says why (function critic
     * round 2: the first GameCube game played with nothing mapped).
     */
    private fun firstRun(context: Context, game: Game, engine: String) {
        kotlin.concurrent.thread(name = "dolphin-first-run") {
            // (a few looks, not one a second: each is a root call)
            Thread.sleep(5_000L)
            repeat(10) {
                if (DolphinTune.hasRun(engine)) {
                    // (its own files written first: its Dolphin.ini there and nothing in its folder
                    // changed for 3 s, looked at every second for at most 20 s; function critic 9:
                    // a fixed 2.5 s could stop it mid copy of its Sys files)
                    var waited = 0
                    while (waited < 20 && !DolphinTune.settled(engine)) { Thread.sleep(1_000L); waited++ }
                    Log.i(TAG, "Dolphin ran for the first time (its files settled after ${waited} s): the controller set up, ${game.name} again")
                    gettingReady(
                        context, game,
                        title = "Setting up your controller in Dolphin",
                        line = "Once · ${game.name} starts again",
                        holdMs = 9_000L,
                        glyph = com.lumera.app.launcher.Glyph.Gamepad
                    )
                    RootShell.run("am force-stop ${RootShell.quote(engine)}; echo stopped", 6_000)
                    Thread.sleep(700L)
                    startOwn(context, game, engine, again = true)
                    return@thread
                }
                Thread.sleep(3_000L)
            }
            Log.w(TAG, "Dolphin made no folder of its own in 35 s: ${game.name} plays as Dolphin has it")
        }
    }

    private fun start(context: Context, game: Game): Boolean {
        val w = places.firstOrNull { it.pkg == game.pkg }
        val own = ownEngine(game.console.short)
        // (no player for the console yet: the box fetches it, once, and the game starts after;
        // RetroArch's menu only where it can't)
        val core = w?.let { coreFor(context, game, it) } ?: game.core
            ?: if (own == null && w != null) RetroCores.fetch(context, game.console.short, w.pkg) { fetching ->
                Log.i(TAG, "play ${game.name}: fetching $fetching first")
                gettingReady(context, game)
            } else null
        // (a GameCube or Wii game with neither Dolphin nor a core for it: Dolphin's page in the
        // store, not RetroArch's empty menu)
        if (core == null && own != null) {
            Log.i(TAG, "play ${game.name}: no core for it, to the store page of $own")
            why = "Dolphin plays it, and it isn\u2019t on the box yet"
            store(context, own)
            return false
        }
        // The OS's settings on top of RetroArch's own: pads set up by themselves, the game saved
        // as it is left, the game bar's commands ([RetroCommand])
        val ownCfg = w?.config ?: "$STORAGE/Android/data/${game.pkg}/files/retroarch.cfg"
        // (a game sent to the box first goes where RetroArch can read it: the Play Store's
        // RetroArch has no storage permission at all, [RetroStage])
        val staged = if (core != null) stage(context, game, ownCfg) else null
        // (a sent game the box couldn't put in RetroArch's data, for a RetroArch that can't read
        // shared storage itself: said, never "Failed to load content" and RetroArch's menu)
        if (core != null && staged == null && game.path.startsWith("${GameDrop.ROOT_PATH}/") && !readsSharedStorage(context, game.pkg)) {
            Log.i(TAG, "play ${game.name}: not staged, and ${game.pkg} can't read shared storage")
            if (RootShell.possible) cannot(context, game, "Couldn't get ${game.name} ready", "The box may be out of room · free some and play again", glyph = com.lumera.app.launcher.Glyph.Bin)
            // (root was turned down: Magisk keeps that answer and won't ask again by itself, so the
            // banner says where to change it; function critic 3)
            else cannot(context, game, "Allow Neon Tokyo OS in Magisk", "Magisk › Superuser · then play again", glyph = com.lumera.app.launcher.Glyph.Lock)
            return false
        }
        // (a game RetroArch reads itself, not one the box staged: the box's settings in its own data
        // where it can't read the Download folder, so the game menu's commands and the box's keys
        // hold for it too; function critic 5)
        val ownData = core != null && staged == null && RootShell.possible && !readsSharedStorage(context, game.pkg) &&
            RetroStage.memory(game.pkg, game.console.short, RetroPeople.apart(context)).let { memory ->
                RootShell.run(RetroStage.settingsScript(game.pkg, game.console.short, RetroCommand.settingsText(ownCfg, game.console.short, RetroStage.saves(game.pkg, game.console.short), RetroStage.system(game.pkg), RetroStage.coreOptions(game.pkg), picture(context, game), memory), picture(context, game), memory), 10_000)
            }?.contains("set") == true
        // (its saves then go into RetroArch's own data too: the game menu reads its slots there;
        // function critic 9 found them looked for beside the games until a staged game had run)
        if (ownData) context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("saves_in_${game.pkg}", RetroStage.saves(game.pkg)).apply()
        val intent = Intent(Intent.ACTION_MAIN).apply {
            component = ComponentName(game.pkg, ACTIVITY)
            putExtra("ROM", staged ?: game.path)
            if (core != null) putExtra("LIBRETRO", core)
            putExtra("CONFIGFILE", if (staged != null || ownData) RetroStage.settings(game.pkg) else RetroCommand.settings(context, ownCfg, game.console.short) ?: ownCfg)
            android.provider.Settings.Secure.getString(context.contentResolver, android.provider.Settings.Secure.DEFAULT_INPUT_METHOD)
                ?.let { putExtra("IME", it) }
            putExtra("DATADIR", "/data/data/${game.pkg}")
            putExtra("SDCARD", STORAGE)
            // (a European release of a TV console at its own 50 Hz: RetroArch's window asks for the
            // rate, so a PAL game scrolls without the judder of 50 frames on a 60 Hz picture;
            // only where frame-rate matching is on in the Control Center)
            if (DisplayPrefs.matchRate(context)) RetroRegion.refreshFor(game.console.short, game.label, game.path.substringAfterLast('/'))?.let {
                putExtra("REFRESH", it)
                Log.i(TAG, "play ${game.name}: a PAL release, at $it Hz")
            }
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        if (core == null) {
            Log.i(TAG, "play ${game.name} (${game.console.short}): no core")
            if (RetroCoreList.forConsole(game.console.short) == null) {
                // (a console the box has no player of its own for)
                cannot(context, game, "No ${game.console.short} player on the box yet", "Add one in RetroArch: Load Core › Download a Core", glyph = com.lumera.app.launcher.Glyph.Arcade)
                return false
            }
            if (RootShell.possible) {
                // (the box fetches the console's player itself; it couldn't now: said, and nothing
                // else opens, never RetroArch's own menu)
                cannot(context, game, "Couldn't get the ${game.console.short} player", "Check the box's network, then play again", glyph = com.lumera.app.launcher.Glyph.Offline)
                return false
            }
            // (the OS's root refused in Magisk: where to allow it, as for a game it couldn't
            // copy; the box fetches the player itself once it may; function critic 4)
            if (NeonOs.active) {
                cannot(context, game, "Allow Neon Tokyo OS in Magisk", "Magisk › Superuser · then play again", glyph = com.lumera.app.launcher.Glyph.Lock)
                return false
            }
            // (a box without root can't put a player in RetroArch: RetroArch's own downloader,
            // once, said how)
            gettingReady(context, game, "Get the ${game.console.short} player once", "In RetroArch: Load Core › Download a Core", holdMs = 9_000L, glyph = com.lumera.app.launcher.Glyph.Download)
            context.packageManager.getLaunchIntentForPackage(game.pkg)?.let { open ->
                runCatching { context.startActivity(open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            }
            return false
        }
        if (calledOff()) { Log.i(TAG, "play ${game.name}: called off"); return false }
        // (somebody else left it last: their place put aside and one's own brought, [RetroPeople])
        if (!RetroPeople.handOver(context, game)) {
            cannot(context, game, "Couldn\u2019t put ${RetroPeople.nameOf(context, RetroSaveFiles.by(RetroPeople.owner(context, game) ?: 0)) ?: "the last player"}\u2019s place aside", "The box may be out of room \u00B7 free some and play again", glyph = com.lumera.app.launcher.Glyph.Bin)
            return false
        }
        if (justBefore.get()?.invoke() == false) return false
        // (Back pressed while the saves were set: it never opens over what is there now)
        synchronized(gate) { if (calledOff()) { Log.i(TAG, "play ${game.name}: called off at the last"); return false }; launched = true }
        val started = runCatching { context.startActivity(intent) }.isSuccess
        Log.i(TAG, "play ${game.name} (${game.console.short}) core=${core.substringAfterLast('/')} staged=${staged != null} started=$started")
        if (started) remember(context, game)
        return started
    }

    /**
     * Puts [game] (sent to the box, in shared storage) into RetroArch's own data with the OS's
     * settings and the BIOS files, as root ([RetroStage]); the path RetroArch is to open, or null
     * where it couldn't (no root: the game's own path, for a RetroArch with all-files access).
     * Once per game: after that only a changed file is copied again.
     */
    private fun stage(context: Context, game: Game, ownCfg: String): String? {
        if (!game.path.startsWith("${GameDrop.ROOT_PATH}/") || !RootShell.possible) return null
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val size = runCatching { File(game.path).length() }.getOrDefault(0L)
        val key = "staged_${game.pkg}_${game.path.hashCode().toUInt()}"
        // (a big disc copied for the first time takes a few seconds: said on the screen)
        if (size > 48L * 1024 * 1024 && prefs.getLong(key, -1L) != size) gettingReady(context, game, "Getting ${game.name} ready", "Once · then it starts")
        val look = picture(context, game)
        // (a PSP's, a Saturn's and a Dreamcast's games save in files of their players' own naming: a folder each)
        val memory = RetroStage.memory(game.pkg, game.console.short, RetroPeople.apart(context))
        val text = RetroCommand.settingsText(ownCfg, game.console.short, RetroStage.saves(game.pkg, game.console.short), RetroStage.system(game.pkg), RetroStage.coreOptions(game.pkg), look, memory)
        // (the saves' copy beside the games: made by the box itself, so it is the box's to fill)
        RetroCommand.savesFolder(context)
        // (a disc sheet's own named files, whatever they are called: a .cue's "track01.bin")
        val named = if (!RetroStage.isSheet(game.path)) emptySet() else GameDrop.sheetNames(
            game.path.substringAfterLast('/'),
            runCatching { File(game.path).readText() }.getOrNull() ?: RootShell.run("head -c 65536 ${RootShell.quote(RetroStage.lower(game.path))}; echo", 4_000)
        )
        val script = RetroStage.script(game.pkg, game.console.short, game.path, "${GameDrop.ROOT_PATH}/${GameDrop.BIOS_FOLDER}", text, backup = SAVES_COPY, named = named, picture = look, memory = memory)
        val out = synchronized(RetroPeople.files) { RootShell.run(script, 180_000) }
        val ok = out?.contains("staged") == true
        told(context, game, out.orEmpty())
        Log.i(TAG, "staged ${game.name} for ${game.pkg}: $ok")
        if (!ok) return null
        prefs.edit().putLong(key, size).putString("saves_in_${game.pkg}", RetroStage.saves(game.pkg)).apply()
        return RetroStage.gamePath(game.pkg, game.console.short, RetroStage.lower(game.path).substringAfterLast('/'))
    }

    /**
     * What the saves had to be mended of as [game] was made ready ([RetroStage.savesSync]), said over the game as
     * it opens: a place that is older than the one remembered never comes without its reason.
     */
    private fun told(context: Context, game: Game, out: String) {
        val mine = "${RetroStage.folderOf(game.console.short)}/${RetroSaveFiles.base(game.path)}."
        val lines = out.lines().map { it.trim() }.filter { it.startsWith("healed ") || it.startsWith("newer ") }
        lines.forEach { Log.w(TAG, "saves: $it") }
        val own = lines.filter { it.substringAfter(' ').startsWith(mine) }
        when {
            own.any { it.startsWith("newer ") } -> gettingReady(context, game, "The power went while you played", "Opens at its title with your newest save \u00B7 the place before is under Saves", holdMs = 10_000L, glyph = com.lumera.app.launcher.Glyph.Replay)
            own.isNotEmpty() -> gettingReady(context, game, "The power went during a save", "Put back as it was the time before", holdMs = 10_000L, glyph = com.lumera.app.launcher.Glyph.Replay)
        }
    }

    /** Where a copy of the saves is kept beside the games (RetroArch's own data is lost with RetroArch). */
    private val SAVES_COPY = "${GameDrop.ROOT_PATH}/${RetroCommand.SAVES_FOLDER}"

    /**
     * Copies the saves RetroArch [pkg] made in its own data beside the games, as root, as a game
     * in it is left (newer files only). Not on the main thread; nothing without root or where the
     * box never put a game in RetroArch's data.
     */
    fun backupSaves(context: Context, pkg: String) {
        if (!NeonOs.active || OsGames.demo || !RootShell.possible) return
        if (context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("saves_in_$pkg", null) == null) return
        kotlin.concurrent.thread(name = "retro-saves-copy") {
            // (after RetroArch has written them: as it closes, or within its 10 s autosave where
            // the game was only left paused; function critic 3 found the copy one session behind)
            Thread.sleep(12_000L)
            val ok = synchronized(RetroPeople.files) { RootShell.run(RetroStage.savesSync(pkg, SAVES_COPY, restore = false) + "echo synced", 90_000) }?.contains("synced") == true
            Log.i(TAG, "saves of $pkg copied beside the games: $ok")
            if (ok) RetroStick.soon(context)
        }
    }

    /** Whether the box keeps RetroArch [pkg]'s saves in its own data. */
    fun savesAreIn(context: Context, pkg: String): Boolean = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("saves_in_$pkg", null) != null

    /** The folder [game]'s saves and save states are in: RetroArch's own data where the box put games there, else beside the games. */
    fun savesFolder(context: Context, game: Game): String =
        (context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("saves_in_${game.pkg}", null) ?: SAVES_COPY) +
            "/" + RetroStage.folderOf(game.console.short)

    /** The folder the copies of [game]'s saves are in, beside the games. */
    fun savesCopy(game: Game): String = "$SAVES_COPY/${RetroStage.folderOf(game.console.short)}"

    /**
     * Whether RetroArch [pkg] reads shared storage by a path itself (a build with all-files access
     * granted); the Play Store's builds can't (no storage permission at all).
     */
    private fun readsSharedStorage(context: Context, pkg: String): Boolean = runCatching {
        val info = context.packageManager.getApplicationInfo(pkg, 0)
        val ops = context.getSystemService(android.app.AppOpsManager::class.java)
        if (android.os.Build.VERSION.SDK_INT < 30) return@runCatching true
        ops.unsafeCheckOpNoThrow("android:manage_external_storage", info.uid, pkg) == android.app.AppOpsManager.MODE_ALLOWED
    }.getOrDefault(false)

    /** Says on the screen that [game]'s console is being made ready (its player fetched), once. */
    private fun gettingReady(
        context: Context,
        game: Game,
        title: String = "Getting ${game.console.short} games ready",
        line: String = "Once · then ${game.name} starts",
        holdMs: Long = 12_000L,
        glyph: com.lumera.app.launcher.Glyph = com.lumera.app.launcher.Glyph.Arcade
    ) {
        android.os.Handler(android.os.Looper.getMainLooper()).post {
            com.lumera.app.overlay.NeonOverlayService.current?.showBanner(
                com.lumera.app.overlay.BannerNote(glyph, title, line),
                holdMs = holdMs
            )
        }
    }

    /** The classic game last started from Home and the RetroArch it runs in, while nothing else was started there since. */
    @Volatile private var started: Pair<String, String>? = null

    /**
     * The name of the classic game playing in [pkg] (RetroArch), when it was started from Home:
     * the game bar says it, and captures and clips are kept under it, as a console's would be.
     */
    fun playingIn(pkg: String): String? = inside?.takeIf { it.pkg == pkg }?.let { it.game?.name ?: it.said } ?: started?.takeIf { it.first == pkg }?.second

    /**
     * The game RetroArch itself said it plays, where it isn't the one started from Home (another
     * opened in RetroArch's own menu): the library's, or null in the pair for one it doesn't have.
     * Its saves, its name and its play time are its own then, never the other's (function critic 13).
     */
    @Volatile private var inside: Inside? = null

    /** A game opened inside RetroArch [pkg]: [said] RetroArch's name for it, [game] the library's (null: not in it). */
    private data class Inside(val pkg: String, val said: String, val game: Game?)

    /**
     * RetroArch says it plays the game called [said] (its file's name) on [system] (its name for
     * the console, or the player's): what the library has for it. Of two consoles' games with one
     * name, the one [system] plays; of two it can't tell apart, [knew] (the one known to play).
     */
    fun found(said: String, system: String?, knew: Game?): Game? =
        (listOfNotNull(knew) + now.games + now.recent).distinctBy { it.path }
            .filter { RetroSaveFiles.base(it.path).equals(said, ignoreCase = true) }
            .let { same -> same.firstOrNull { RetroCommand.playedOn(it.console.short, system) } ?: same.firstOrNull() }

    /** From now on [pkg] plays [game] (null: one the library doesn't have, called [said]), until the next start from Home. */
    fun turnedTo(pkg: String, said: String, game: Game?) { inside = Inside(pkg, said, game) }

    /**
     * RetroArch [pkg] was asked what it plays and said [said] on [system]: whether that is another
     * game than the box took it for, which it is from now on. [before]: run just before the turn,
     * while the game before is still the one known (its play time is put down to it).
     */
    fun heard(context: Context, pkg: String, said: String, system: String?, before: () -> Unit = {}): Boolean {
        val knew = playing(context, pkg)
        val real = found(said, system, knew)
        if (if (real != null) real.path == knew?.path else inside?.let { it.pkg == pkg && it.said == said } == true || (knew != null && RetroCommand.sameName(listOf(knew.name, RetroSaveFiles.base(knew.path)), said))) return false
        Log.i(TAG, "RetroArch plays $said, not ${knew?.name ?: "a game from Home"}")
        before()
        turnedTo(pkg, said, real)
        return true
    }

    /** The classic game [pkg]'s play time is added to: the one it plays now, as far as the box knows. */
    fun timed(context: Context, pkg: String): Game? = inside?.let { if (it.pkg == pkg) return it.game else null } ?: lastIn(context, pkg)

    /** [inPkg]: the app it plays in, where that is not RetroArch (a console's own emulator). */
    /** The classic game last started from Home itself (see [playing]). */
    @Volatile private var startedGame: Game? = null

    /** The picture look chosen for [game] in its options ([RetroPicture]), Sharp until one is. */
    fun picture(context: Context, game: Game): RetroPicture.Look =
        if (!RetroPicture.offered(game.console.short)) RetroPicture.Look.Sharp
        else RetroPicture.of(context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("picture_${game.path.hashCode().toUInt()}", null))

    /** Keeps [look] as [game]'s picture, from its next start. */
    fun setPicture(context: Context, game: Game, look: RetroPicture.Look) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("picture_${game.path.hashCode().toUInt()}", look.key).apply()
        Log.i(TAG, "picture for ${game.name}: ${look.key}")
    }

    /** The classic game playing in [pkg] (started from Home, nothing else started there since), or null. */
    fun playing(pkg: String): Game? = inside?.let { if (it.pkg == pkg) return it.game else null } ?: startedGame?.takeIf { started?.first == pkg }

    /**
     * As [playing], and after the OS app itself started again (the game still in RetroArch): the
     * game started last in [pkg] from Home, within the last few hours, where the library has it.
     */
    fun playing(context: Context, pkg: String): Game? = playing(pkg) ?: run {
        if (inside?.pkg == pkg) return@run null
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (prefs.getString("retro_last_pkg", null) != pkg) return@run null
        if (System.currentTimeMillis() - prefs.getLong("retro_last_at", 0L) > 8 * 3_600_000L) return@run null
        lastGame(context, "")
    }

    /** The CI's stand-in for a classic game in play (no RetroArch there): Super Mario World. */
    internal fun demoPlaying(): Game = demoLibrary().games.first { it.name == "Super Mario World" }

    private fun remember(context: Context, game: Game, inPkg: String = game.pkg) {
        RetroPeople.took(context, game)
        // (it did start: its film is off for good, once the channel has torn it; one called off or that had nothing to play it in keeps it)
        if (GameSeal.sealed(game.path)) android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ GameSeal.opened(context, game.path) }, if (com.lumera.app.launcher.HomeGamesHook.filmAt != null) 25_000L else 3_000L)
        startedGame = game
        inside = null
        started = (if (game.pkg == DEMO_PKG) OsGames.DEMO_GAME else inPkg) to game.name
        // (the box's last, which is what plays now, and that of the one at the TV, which is theirs to go on with)
        val edit = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
        for (p in listOf("", "@${RetroPeople.me(context)}")) edit
            .putString("retro_last$p", game.path)
            .putString("retro_last_name$p", game.name)
            // (enough to know the game again before the library has been read: the Continue card
            // in the first seconds after the OS app started; function critic 3)
            .putString("retro_last_label$p", game.label)
            .putString("retro_last_db$p", game.db)
            .putString("retro_last_in$p", game.pkg)
            .putString("retro_last_core$p", game.core)
            .putLong("retro_last_at$p", System.currentTimeMillis())
            .putLong("retro_at$p:${game.path}", System.currentTimeMillis())
        edit.putString("retro_last_pkg", started?.first).apply()
        OsGames.played(context, if (game.pkg == DEMO_PKG) OsGames.DEMO_GAME else inPkg)
        // (first in the row from now on, as RetroArch's own history will say once it has run)
        val l = now
        now = l.copy(recent = (listOf(game) + l.recent).distinctBy { it.path })
    }

    /** Whose last game counts: that of the one at the TV; the box's own until the household's first has one. */
    private fun whose(context: Context): String = "@${RetroPeople.me(context)}".let { p ->
        if (!context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).contains("retro_last$p") && RetroPeople.isFirst(context)) "" else p
    }

    /** When the classic game the one at the TV started last was started, or 0. */
    fun lastAt(context: Context): Long =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getLong("retro_last_at${whose(context)}", 0L)

    /** When [path] was started last by the one at the TV, or 0 where nobody knows. */
    fun playedAt(context: Context, path: String): Long = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getLong("retro_at${whose(context)}:$path", 0L)

    /** When the classic game that plays now was started, whoever did, or 0. */
    fun startedAt(context: Context): Long =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getLong("retro_last_at", 0L)

    /** The classic game started last from Home, by name, for the "Continue playing" card. */
    fun lastName(context: Context): String? =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("retro_last_name${whose(context)}", null)

    /** The classic game started last from Home, where the library as read has it. */
    /**
     * The classic game started last in [pkg], a console's own emulator such as Dolphin, whenever
     * that was: the Continue card goes back into it, never into the emulator's own menu.
     */
    fun lastIn(context: Context, pkg: String): Game? {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (prefs.getString("retro_last_pkg", null) != pkg) return null
        return lastGame(context, "")
    }

    fun lastGame(context: Context): Game? = lastGame(context, whose(context))

    /** Whether [path] is there, asked of the disk once in ten minutes: Home's card asks as it is drawn. */
    private fun there(path: String): Boolean {
        val t = android.os.SystemClock.elapsedRealtime()
        seen?.let { if (it.first == path && t - it.third < 600_000L) return it.second }
        return File(path).exists().also { seen = Triple(path, it, t) }
    }
    @Volatile private var seen: Triple<String, Boolean, Long>? = null

    private fun lastGame(context: Context, p: String): Game? {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val path = prefs.getString("retro_last$p", null) ?: return null
        return now.games.firstOrNull { it.path == path } ?: now.recent.firstOrNull { it.path == path }
            // (the library not read yet: the game as it was kept when it was started, if the file is still there)
            ?: run {
                if (now.games.isNotEmpty()) return@run null
                val label = prefs.getString("retro_last_label$p", null) ?: return@run null
                val db = prefs.getString("retro_last_db$p", null) ?: return@run null
                val pkg = prefs.getString("retro_last_in$p", null) ?: return@run null
                if (!path.startsWith("${GameDrop.ROOT_PATH}/") && !there(path)) return@run null
                Game(label, path, prefs.getString("retro_last_core$p", null), db, pkg)
            }
    }

    /** When the last classic game was started ("Started today"), else where it plays. */
    fun lastLine(context: Context, at: Long = System.currentTimeMillis()): String {
        val started = lastAt(context)
        val days = if (started > 0L) ((at - started) / 86_400_000L).toInt() else -1
        // (in the words the game view and a game's channel use, not the engine's name)
        return when {
            started <= 0L -> "Plays here on the box"
            days <= 0 -> "Started today"
            days == 1 -> "Started yesterday"
            days < 7 -> "Started $days days ago"
            else -> "Plays here on the box"
        }
    }

    // ── Box art ──

    private val arts by lazy {
        object : LruCache<String, ImageBitmap>(32 shl 20) {
            override fun sizeOf(key: String, value: ImageBitmap) = value.width * value.height * 4
        }.also { OsMemory.keep(it) }
    }
    private val missing = java.util.Collections.newSetFromMap(java.util.concurrent.ConcurrentHashMap<String, Boolean>())

    /** Games whose art couldn't be asked for (no network): when each is asked for again. */
    private val later = java.util.concurrent.ConcurrentHashMap<String, Long>()

    /** Bumped as more art comes in, for the cards waiting on it. */
    var artCame by mutableStateOf(0)
        private set

    private const val ART_PX = 480

    private fun artFile(context: Context, game: Game) = File(context.cacheDir, "retro-art/${game.path.hashCode().toUInt()}.png")

    fun cachedArt(game: Game): ImageBitmap? = arts.get(game.path)

    // A moment of the game (a frame of play, else its title screen), kept at its own size: the
    // pictures of these consoles are a few hundred pixels across, drawn up with their pixels sharp
    private val scenes by lazy {
        object : LruCache<String, ImageBitmap>(8 shl 20) {
            override fun sizeOf(key: String, value: ImageBitmap) = value.width * value.height * 4
        }.also { OsMemory.keep(it) }
    }

    private fun sceneFile(context: Context, game: Game) = File(context.cacheDir, "retro-art/${game.path.hashCode().toUInt()}-scene.png")

    private fun keepScene(context: Context, game: Game, raw: ByteArray) {
        val small = scaled(raw, 720) ?: return
        runCatching {
            com.lumera.app.data.WholeFile.picture(sceneFile(context, game), small, android.graphics.Bitmap.CompressFormat.PNG)
        }
        scenes.put(game.path, small.asImageBitmap())
        Log.i(TAG, "scene for ${game.name} (${small.width}x${small.height})")
    }

    fun cachedScene(game: Game): ImageBitmap? = scenes.get(game.path)

    /**
     * [game]'s own title screen, which is where it opens from its beginning (its scene is a frame of
     * play, somewhere in the middle; whole-OS round 65): from libretro's pictures, kept on the box.
     * Null where there is none. Never on the main thread.
     */
    // (one at a time for a game: the second to ask waits for the first and has it too)
    fun titleScreen(context: Context, game: Game): ImageBitmap? = synchronized(titleHeld.computeIfAbsent(game.path) { Any() }) { titleNow(context, game) }
    private val titleHeld = java.util.concurrent.ConcurrentHashMap<String, Any>()

    private fun titleNow(context: Context, game: Game): ImageBitmap? {
        val key = "title|${game.path}"
        scenes.get(key)?.let { return it }
        val f = File(context.cacheDir, "retro-art/${game.path.hashCode().toUInt()}-title.png")
        if (!f.exists() && titlesAsked.add(game.path)) {
            val raw = runCatching { RetroCovers.title(game.db, regions(game.label)) }.getOrNull()
            // (asked for again another day, should the network have been away)
            if (raw == null) { if (!RetroCovers.reachable) titlesAsked.remove(game.path) }
            else scaled(raw, 720)?.let { small -> runCatching { com.lumera.app.data.WholeFile.picture(f, small, android.graphics.Bitmap.CompressFormat.PNG) }; Log.i(TAG, "title screen for ${game.name} (${small.width}x${small.height})") }
        }
        if (!f.exists()) return null
        return runCatching { BitmapFactory.decodeFile(f.path) }.onSuccess { if (it == null) f.delete() }.getOrNull()?.asImageBitmap()?.also { scenes.put(key, it) }
    }
    /** [label] as libretro may have it: itself where it says its region, else with each of the usual ones too. */
    private fun regions(label: String): List<String> =
        if ('(' in label) listOf(label) else listOf(label) + listOf("USA", "USA, Europe", "World", "Europe", "Japan, USA").map { "$label ($it)" }
    private val titlesAsked = java.util.Collections.synchronizedSet(HashSet<String>())

    /**
     * Forgets [game]'s box and scene and looks them up again (a game's options: "Find its cover
     * again", for a box that came wrong or never came). Never on the main thread.
     */
    fun findArtAgain(context: Context, game: Game) {
        runCatching { artFile(context, game).delete() }
        runCatching { sceneFile(context, game).delete() }
        arts.remove(game.path)
        scenes.remove(game.path)
        missing.remove(game.path)
        later.remove(game.path)
        sceneAsked.remove(game.path)
        Log.i(TAG, "finding the art again for ${game.name}")
        fetchArt(context, listOf(game))
        android.os.Handler(android.os.Looper.getMainLooper()).post { artCame++ }
    }

    /** [name]'s pictures changed ([GameFaces]): read again here, so those shown change once, straight to the new ones. */
    internal fun faceChanged(context: Context, name: String) {
        for (g in now.games.filter { it.name.equals(name, ignoreCase = true) }) {
            scenes.remove(g.path); arts.remove(g.path)
            scene(context, g); art(context, g)
        }
    }

    internal fun artAgain() { artCame++ }

    /** What was found for [game], whatever it wears now: its scene ([wide]) or its box. Never on the main thread. */
    internal fun found(context: Context, game: Game, wide: Boolean): ImageBitmap? =
        (if (wide) sceneFile(context, game) else artFile(context, game)).takeIf { it.exists() }?.let { f -> runCatching { BitmapFactory.decodeFile(f.path) }.getOrNull()?.asImageBitmap() }

    /** What [game] plays in, as a person says it: "Dolphin", else "RetroArch · Snes9x". */
    fun engineName(game: Game): String {
        if (ownEngine(game.console.short) != null) return "Dolphin"
        val core = game.core?.substringAfterLast('/')?.substringBefore("_libretro")?.takeIf { it.isNotBlank() }
            ?: return "RetroArch"
        val nice = when (core.lowercase()) {
            "snes9x" -> "Snes9x"; "mesen" -> "Mesen"; "nestopia" -> "Nestopia"; "fceumm" -> "FCEUmm"
            "mupen64plus_next" -> "Mupen64Plus"; "parallel_n64" -> "ParaLLEl N64"; "gambatte" -> "Gambatte"
            "mgba" -> "mGBA"; "melonds" -> "melonDS"; "desmume" -> "DeSmuME"; "genesis_plus_gx" -> "Genesis Plus GX"
            "picodrive" -> "PicoDrive"; "swanstation" -> "SwanStation"; "pcsx_rearmed" -> "PCSX ReARMed"
            "ppsspp" -> "PPSSPP"; "flycast" -> "Flycast"; "dolphin" -> "Dolphin"; "bsnes" -> "bsnes"
            else -> core.replace('_', ' ')
        }
        return "RetroArch · $nice"
    }

    /** A moment of [game] as kept by [fetchArt], or null. Never on the main thread. */
    fun scene(context: Context, game: Game): ImageBitmap? {
        scenes.get(game.path)?.let { return it }
        // (one chosen for it stands before the one that was found)
        GameFaces.read(context, game.name, GameFaces.Slot.Picture)?.let { scenes.put(game.path, it); return it }
        val f = sceneFile(context, game)
        if (!f.exists()) return null
        // (a file no picture comes out of, cut by a power cut: fetched again)
        val image = runCatching { BitmapFactory.decodeFile(f.path) }.onSuccess { if (it == null) f.delete() }.getOrNull()?.asImageBitmap() ?: return null
        scenes.put(game.path, image)
        return image
    }

    /**
     * [game]'s box art as kept in the app's own cache by [fetchArt], or null (the card draws the
     * console's mark instead). Never on the main thread.
     */
    fun art(context: Context, game: Game): ImageBitmap? {
        arts.get(game.path)?.let { return it }
        GameFaces.read(context, game.name, GameFaces.Slot.Cover)?.let { arts.put(game.path, it); return it }
        val own = artFile(context, game)
        if (!own.exists()) return null
        val image = runCatching { BitmapFactory.decodeFile(own.path) }.onSuccess { if (it == null) own.delete() }.getOrNull()?.asImageBitmap() ?: return null
        arts.put(game.path, image)
        return image
    }

    /**
     * Whether [game]'s kept box lies wide (a Super Nintendo or Nintendo 64 box: wider than tall),
     * read from the picture kept in memory or the file's own header; null while none is kept.
     * Never on the main thread.
     */
    fun isWide(context: Context, game: Game): Boolean? {
        arts.get(game.path)?.let { return it.width > it.height * 1.1f }
        val own = GameFaces.file(context, game.name, GameFaces.Slot.Cover) ?: artFile(context, game)
        if (!own.exists()) return null
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        runCatching { BitmapFactory.decodeFile(own.path, o) }
        if (o.outWidth <= 0 || o.outHeight <= 0) return null
        return o.outWidth > o.outHeight * 1.1f
    }

    /** Where [game]'s art may be: its box, else its title screen, else a moment from it; by each name RetroArch tries. */
    private fun artPlaces(w: Where, game: Game): List<String> {
        val names = listOf(artName(game.label), artName(game.name), artName(game.path.substringAfterLast('/').substringBeforeLast('.'))).distinct()
        return listOf("Named_Boxarts", "Named_Titles", "Named_Snaps").flatMap { kind -> names.map { n -> "${w.thumbnails}/${game.db}/$kind/$n.png" } }
    }

    /**
     * Brings [games]' art into the app's own cache, small, so RetroArch's folder is read once for
     * each: straight where the box lets it, else as root six games to a call. Never on the main thread.
     */
    fun fetchArt(context: Context, games: List<Game>) {
        // (the CI's stand-ins too: they have no RetroArch folder, so theirs come from libretro by name)
        val time = System.currentTimeMillis()
        val wanted = games.filter { g -> (g.path !in missing || later[g.path]?.let { time >= it } == true) && !artFile(context, g).exists() }
        if (wanted.isEmpty()) { fetchScenes(context, games); return }
        var came = 0
        fun keep(game: Game, raw: ByteArray?) {
            val small = raw?.let { scaled(it, ART_PX) }
            if (small == null) { missing += game.path; return }
            runCatching { com.lumera.app.data.WholeFile.picture(artFile(context, game), small, android.graphics.Bitmap.CompressFormat.PNG) }
            arts.put(game.path, small.asImageBitmap())
            came++
        }
        val rooted = ArrayList<Pair<Game, List<String>>>()
        for (g in wanted) {
            val w = places.firstOrNull { it.pkg == g.pkg }
            if (w == null) { missing += g.path; continue }
            val where = artPlaces(w, g)
            val direct = where.firstNotNullOfOrNull { p -> runCatching { File(p).takeIf { it.canRead() }?.readBytes() }.getOrNull() }
            if (direct != null) keep(g, direct) else rooted += g to where
        }
        if (rooted.isNotEmpty() && RootShell.possible) {
            rooted.chunked(6).forEach { batch ->
                val script = batch.mapIndexed { i, (_, where) ->
                    "for f in ${words(where)}; do if [ -f \"§f\" ]; then echo \"@@ART $i\"; base64 \"§f\" | tr -d '\\n'; echo; break; fi; done"
                }.joinToString("; ")
                val out = sh(script, 15_000)
                val got = HashMap<Int, String>()
                var at = -1
                for (line in out?.lineSequence().orEmpty()) {
                    if (line.startsWith("@@ART ")) {
                        at = line.removePrefix("@@ART ").trim().toIntOrNull() ?: -1
                    } else if (at >= 0 && line.isNotBlank()) {
                        got[at] = line.trim()
                        at = -1
                    }
                }
                batch.forEachIndexed { i, (g, _) ->
                    keep(g, got[i]?.let { runCatching { android.util.Base64.decode(it, android.util.Base64.DEFAULT) }.getOrNull() })
                }
            }
        } else rooted.forEach { (g, _) -> missing += g.path }
        // Not on the box: libretro's own boxes, by the game's name or the game it is in libretro's
        // list of its console (a file sent to the box is called what its owner called it), see
        // [RetroCovers]. Each shows as it comes
        val absent = wanted.filter { g -> g.path in missing && g.db.isNotBlank() }
        val online = absent.take(48)
        // (those past them haven't been asked for: at the next look, not after a restart)
        absent.drop(online.size).forEach { missing -= it.path }
        val main = android.os.Handler(android.os.Looper.getMainLooper())
        var named = false
        // First every game kept under the very name it has, four at a time: most are, and one box
        // is a moment's download. Only then the ones to be looked up in libretro's list of their
        // console, megabytes long to read: Mario Kart 64's box waited minutes behind three
        // consoles' lists for home-made games
        val quick = java.util.Collections.synchronizedSet(HashSet<String>())
        fun quickly(g: Game) {
            // (a file named without its region: libretro's names always say it, and most games' are one of these)
            val names = regions(g.label)
            val (name, bytes) = names.firstNotNullOfOrNull { n -> runCatching { RetroCovers.byName(g.db, n) }.getOrNull()?.let { n to it } } ?: return
            synchronized(quick) { missing -= g.path; later.remove(g.path); keep(g, bytes); quick += g.path }
            main.post { artCame++ }
            runCatching { RetroCovers.scene(g.db, name) }.getOrNull()?.let { keepScene(context, g, it); main.post { artCame++ } }
        }
        // (the first alone: it settles which of libretro's two places answers)
        online.firstOrNull()?.let(::quickly)
        if (online.size > 1) {
            val hands = java.util.concurrent.Executors.newFixedThreadPool(4) { r -> Thread(r, "retro-covers").apply { isDaemon = true; priority = Thread.MIN_PRIORITY + 1 } }
            online.drop(1).map { g -> hands.submit { quickly(g) } }.forEach { runCatching { it.get(60, java.util.concurrent.TimeUnit.SECONDS) } }
            hands.shutdown()
        }
        // (nowhere to ask just now: said at once, not after every console's list has been waited for)
        if (!RetroCovers.reachable) online.forEach { g -> if (g.path !in quick) later[g.path] = RetroCovers.againAt }
        Log.i(TAG, "boxes by their own names: ${quick.size} of ${online.size}")
        for (g in online) {
            if (g.path in quick) continue
            // (a game sent to the box is called what its owner called it: its bytes say which it is)
            val crcs = if (g.path.startsWith(GameDrop.ROOT_PATH + "/")) GameDrop.crcsOf(context, g.path) else emptyList()
            val found = RetroCovers.find(context, g.db, listOf(g.label, g.name, g.path.substringAfterLast('/').substringBeforeLast('.')).distinct(), crcs)
            if (found == null) {
                // (nowhere to ask just now: asked again in a while, not given up on)
                if (!RetroCovers.reachable) later[g.path] = RetroCovers.againAt
                continue
            }
            missing -= g.path
            later.remove(g.path)
            val before = came
            keep(g, found.bytes)
            // and, known by its bytes, it is called by its name from then on ("smw" is Super Mario World (USA))
            if (found.byCrc && found.name != g.label) { nameAs(context, g.path, found.name); named = true }
            // and a moment of it, for the wide picture over the game in focus
            val scene = if (found.box) RetroCovers.scene(g.db, found.name) else found.bytes
            if (scene != null) keepScene(context, g, scene)
            if (came > before) main.post { artCame++ }
        }
        Log.i(TAG, "art for $came of ${wanted.size}")
        if (came > 0) main.post { artCame++ }
        if (named) main.post { now = renamed(now, context) }
        fetchScenes(context, games)
    }

    // ── Sent games known by their bytes ──

    private fun namesFile(context: Context) = File(context.filesDir, "retro-names.txt")
    @Volatile private var namedAs: Map<String, String>? = null

    /** What each sent game was found to be by its CRC (its path to libretro's name for it). */
    private fun namedAs(context: Context): Map<String, String> = namedAs ?: runCatching {
        namesFile(context).takeIf { it.isFile }?.readLines()?.mapNotNull { l ->
            val tab = l.indexOf('\t')
            if (tab > 0) l.substring(0, tab) to l.substring(tab + 1) else null
        }?.toMap()
    }.getOrNull().orEmpty().also { namedAs = it }

    /** A sent game called [name] from now on (a disc's title read from its header as it arrived). */
    fun nameSent(context: Context, path: String, name: String) = nameAs(context, path, name)

    @Synchronized
    private fun nameAs(context: Context, path: String, name: String) {
        val all = namedAs(context) + (path to name)
        namedAs = all
        runCatching { com.lumera.app.data.WholeFile.text(namesFile(context), all.entries.joinToString("\n") { "${it.key}\t${it.value}" }) }
        Log.i(TAG, "${path.substringAfterLast('/')} is called $name")
    }

    /** [l] with each sent game called what its bytes said it is. */
    private fun renamed(l: Library, context: Context): Library {
        val names = namedAs(context)
        if (names.isEmpty()) return l
        fun Game.named() = names[path]?.let { copy(label = it) } ?: this
        return l.copy(games = l.games.map { it.named() }.sortedWith(compareBy({ it.console.name }, { it.name.lowercase() })), recent = l.recent.map { it.named() })
    }

    // Games whose moment was asked for in this run of the app (found or not: asked once)
    private val sceneAsked = java.util.Collections.synchronizedSet(HashSet<String>())

    /**
     * A moment for each of [games] whose box is kept but no moment yet (a box from RetroArch's
     * own folder, or one kept before moments were): RetroArch's own Named_Snaps where it has
     * them, else libretro's by name. Twelve to a call. Never on the main thread.
     */
    private fun fetchScenes(context: Context, games: List<Game>) {
        val due = games.filter { g -> g.db.isNotBlank() && artFile(context, g).exists() && !sceneFile(context, g).exists() && g.path !in sceneAsked }.take(12)
            .filter { sceneAsked.add(it.path) }
        if (due.isEmpty()) return
        var kept = 0
        for (g in due) {
            val w = places.firstOrNull { it.pkg == g.pkg }
            val local = w?.let { artPlaces(it, g).filter { p -> "/Named_Snaps/" in p } }.orEmpty()
                .firstNotNullOfOrNull { p -> runCatching { File(p).takeIf { it.canRead() }?.readBytes() }.getOrNull() }
            val raw = local ?: RetroCovers.moment(context, g.db, listOf(g.label, g.name, g.path.substringAfterLast('/').substringBeforeLast('.')).distinct())
            if (raw == null) {
                if (!RetroCovers.reachable) sceneAsked.remove(g.path)
                continue
            }
            keepScene(context, g, raw)
            kept++
        }
        if (kept > 0) android.os.Handler(android.os.Looper.getMainLooper()).post { artCame++ }
    }

    private fun scaled(raw: ByteArray, heightPx: Int): android.graphics.Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(raw, 0, raw.size, bounds)
        if (bounds.outHeight <= 0) return null
        var sample = 1
        while (bounds.outHeight / (sample * 2) >= heightPx) sample *= 2
        val bitmap = BitmapFactory.decodeByteArray(raw, 0, raw.size, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
        if (bitmap.height <= heightPx) return bitmap
        val w = (bitmap.width * heightPx.toFloat() / bitmap.height).toInt().coerceAtLeast(1)
        return android.graphics.Bitmap.createScaledBitmap(bitmap, w, heightPx, true)
    }

    // ── The CI's stand-in ──

    private const val DEMO_PKG = "demo.retro"

    /**
     * The CI's stand-ins (`--es games demo`), where RetroArch isn't installed: free home-made
     * games, and a few made-up names for the consoles that have none here.
     */
    private fun demoLibrary(): Library {
        fun g(label: String, db: String) = Game(label, "/demo/${label.hashCode()}", null, db, DEMO_PKG)
        val games = listOf(
            // (the owner's own example: his library is mostly Nintendo's)
            g("Super Mario World (USA)", "Nintendo - Super Nintendo Entertainment System"),
            g("Mario Kart 64 (USA)", "Nintendo - Nintendo 64"),
            g("Tobu Tobu Girl (World)", "Nintendo - Game Boy Color"),
            g("uCity (World)", "Nintendo - Game Boy Color"),
            g("Nova the Squirrel (World)", "Nintendo - Nintendo Entertainment System"),
            g("Alter Ego (World)", "Nintendo - Nintendo Entertainment System"),
            g("Blade Buster (Japan)", "Nintendo - Nintendo Entertainment System"),
            g("Super Boss Gaiden (World)", "Nintendo - Super Nintendo Entertainment System"),
            g("Starlight Arcade (World)", "Nintendo - Super Nintendo Entertainment System"),
            g("Midnight Expressway (Europe)", "Sega - Mega Drive - Genesis"),
            g("Harbor Lights (Japan)", "Sony - PlayStation"),
            g("Sky Garden 64 (USA)", "Nintendo - Nintendo 64")
        ).sortedWith(compareBy({ it.console.name }, { it.name.lowercase() }))
        val recent = listOf(games.first { it.name == "Super Mario World" }, games.first { it.name == "Super Boss Gaiden" }, games.first { it.name == "Tobu Tobu Girl" })
        return Library(games, recent, games.map { it.console }.distinctBy { it.short })
    }
}
