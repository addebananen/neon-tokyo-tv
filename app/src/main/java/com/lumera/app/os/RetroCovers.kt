package com.lumera.app.os

import android.content.Context
import android.util.Log
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.Normalizer
import java.util.concurrent.ConcurrentHashMap

/**
 * Neon Tokyo OS: a classic game's box found by itself, whatever its file is called.
 *
 * libretro keeps a box for nearly every game of every console, each under the game's catalogued
 * name ("Legend of Zelda, The - A Link to the Past (USA)"). A game RetroArch scanned has that name
 * already; a file sent to the box is called what its owner called it ("Zelda - A Link to the
 * Past.sfc", "Super Mario World (U) [!].smc", "Pokemon Emerald.gba"). So a game whose own name has
 * no box is looked up in libretro's list of the console's games ([match]), and the box of the game
 * it names is taken: the owner's region where the name says one, else USA, World, Europe, Japan.
 *
 * The pictures come from libretro's own server, and from where they are kept on GitHub when that
 * server can't be reached; the lists (one a console, kept a month) from libretro's database.
 */
object RetroCovers {
    private const val TAG = "RetroCovers"
    private const val SERVER = "https://thumbnails.libretro.com"
    private const val KEPT = "https://raw.githubusercontent.com/libretro-thumbnails"
    private const val LISTS = "https://raw.githubusercontent.com/libretro/libretro-database/master/metadat"
    private const val LIST_FRESH_MS = 30L * 24 * 3_600_000
    private const val NONE_FRESH_MS = 7L * 24 * 3_600_000
    private const val AWAY_MS = 10 * 60_000L
    /** The box had no network just then (it woke a moment ago, Wi-Fi came back): asked again soon. */
    private const val BLIP_MS = 40_000L

    /** A console's games by name, each with the [key] it is compared by. */
    internal class Names(val names: List<String>, val crcs: Map<String, String> = emptyMap()) {
        val keyed: List<Pair<String, String>> by lazy { names.map { it to key(it) } }
    }

    private val lists = ConcurrentHashMap<String, Names>()
    private val noList = ConcurrentHashMap<String, Long>()
    /** Until when each place is left alone. */
    private val away = ConcurrentHashMap<String, Long>()

    /** False while neither place the pictures are kept answered: a game not found then is asked for again later. */
    val reachable: Boolean
        get() {
            val now = System.currentTimeMillis()
            return listOf(SERVER, KEPT).any { u -> away[URL(u).host]?.let { now >= it } ?: true }
        }

    /** When it is worth asking again. */
    val againAt: Long get() = listOf(SERVER, KEPT).minOf { u -> away[URL(u).host] ?: 0L }.coerceAtLeast(System.currentTimeMillis() + 5_000L)

    /** The box kept under the very name [name], or null: one small ask, with no list of the console's games read. */
    fun byName(db: String, name: String): ByteArray? = if (db.isBlank() || name.isBlank()) null else picture(db, "Named_Boxarts", name)

    /**
     * The box (else the title screen) of the game called [names] (the best name first) on the
     * console whose playlist is [db], or null. Never on the main thread.
     */
    fun find(context: Context, db: String, names: List<String>, crcs: List<String> = emptyList()): Found? {
        val own = names.firstOrNull { it.isNotBlank() } ?: return null
        if (db.isBlank()) return null
        val tried = HashSet<String>()
        fun box(n: String): Found? = if (tried.add(n)) picture(db, "Named_Boxarts", n)?.let { Found(it, n) } else null
        // The game its bytes say it is (a file sent as "smw.sfc" or "game 3.zip"): libretro's list
        // names each dump by its CRC, so that name is the game for certain
        val byBytes = if (crcs.isNotEmpty()) known(context, db) else null
        byBytes?.let { k -> crcs.firstNotNullOfOrNull { k.crcs[it.uppercase()] } }?.let { n ->
            Log.i(TAG, "$own is $n by its CRC")
            box(n)?.let { return Found(it.bytes, n, byCrc = true) }
            picture(db, "Named_Titles", n)?.let { return Found(it, n, box = false, byCrc = true) }
        }
        box(own)?.let { return it }
        // Not under its own name: the game it is in libretro's list of the console's games
        val known = byBytes ?: known(context, db)
        val like = known?.let { k -> names.firstNotNullOfOrNull { n -> match(n, k).takeIf { it.isNotEmpty() } } }.orEmpty()
        fun found(n: String): Found? = box(n)?.also { Log.i(TAG, "$own is $n") }
        like.firstOrNull()?.let { n -> found(n)?.let { return it } }
        // (a box kept under one region alone, where the list's name has more after it: "(USA,
        // Canada)" is kept as "(USA)"; with no list for the console, the game's own name with each)
        (like.firstOrNull() ?: own.takeIf { known == null })?.let { n ->
            val plain = base(n)
            val regions = (tags(n).firstOrNull()?.split(",")?.map { it.trim() }.orEmpty().filter { it in REGIONS } + REGIONS.take(3)).distinct()
            if (plain.isNotBlank()) for (r in regions) found("$plain ($r)")?.let { return it }
        }
        for (n in like.drop(1)) found(n)?.let { return it }
        // No box: its title screen
        for (n in listOfNotNull(own, like.firstOrNull()).distinct()) picture(db, "Named_Titles", n)?.let { return Found(it, n, box = false) }
        return null
    }

    /**
     * A picture found: its bytes, the name libretro keeps it under, whether it is the box (else
     * the title screen), and whether the game's own bytes said which game it is (its CRC).
     */
    class Found(val bytes: ByteArray, val name: String, val box: Boolean = true, val byCrc: Boolean = false)

    /**
     * A moment of the game called [name] in libretro's pictures (as [find] found it): a frame of
     * play, else its title screen. For the wide picture over the game in focus. Never on the
     * main thread.
     */
    fun scene(db: String, name: String): ByteArray? =
        picture(db, "Named_Snaps", name) ?: picture(db, "Named_Titles", name)

    /**
     * A moment of the game called [names] when its box came from elsewhere (RetroArch's own
     * folder, or kept before scenes were): a frame of play by its own name, else by the name it
     * has in libretro's list of the console's games, else its title screen. Never on the main thread.
     */
    fun moment(context: Context, db: String, names: List<String>): ByteArray? {
        val own = names.firstOrNull { it.isNotBlank() } ?: return null
        if (db.isBlank()) return null
        picture(db, "Named_Snaps", own)?.let { return it }
        val like = known(context, db)?.let { k -> names.firstNotNullOfOrNull { n -> match(n, k).takeIf { it.isNotEmpty() } } }.orEmpty()
        return like.firstOrNull()?.let { scene(db, it) } ?: picture(db, "Named_Titles", own)
    }

    /** The title screen kept under the first of [names] there is one for; null where there is none. */
    fun title(db: String, names: List<String>): ByteArray? =
        if (db.isBlank()) null else names.firstNotNullOfOrNull { picture(db, "Named_Titles", it) }

    // ── Which game a name is ──

    private val REGIONS = listOf("USA", "World", "Europe", "Japan")

    /** Regions as old dumps wrote them: "(U)", "(E)", "(J)", "(UE)". */
    private val SHORT = mapOf(
        "u" to "USA", "us" to "USA", "usa" to "USA", "ue" to "USA", "ju" to "USA",
        "e" to "Europe", "eu" to "Europe", "eur" to "Europe",
        "j" to "Japan", "jp" to "Japan", "jpn" to "Japan", "w" to "World"
    )

    /** Marks of a dump that isn't the game as it was sold. */
    private val NOT_THE_GAME = listOf(
        "(Beta", "(Proto", "(Demo", "(Sample", "(Pirate", "(Unl", "(Hack", "(Aftermarket", "(Kiosk", "(Debug",
        "(Competition", "(Promo", "(Program", "(Test"
    )

    /** Marks of a later release of the same game (its box is the first release's, where there is one). */
    private val LATER = listOf("Virtual Console", "Switch Online", "Collection", "Classic Mini")

    private val ARTICLE = Regex("^(.*?), (The|A|An|Die|Der|Das|Le|La|Les)\\b(.*)$", RegexOption.IGNORE_CASE)
    private val TAG_START = Regex("\\s*[(\\[]")
    private val TAGS = Regex("[(\\[]([^)\\]]*)[)\\]]")
    private val WORD = Regex("[a-z0-9]+")
    private val MARKS = Regex("\\p{Mn}+")

    /** A name before its first mark in brackets: "Super Mario World (USA) [!]" → "Super Mario World". */
    internal fun base(s: String): String = (TAG_START.find(s)?.let { s.substring(0, it.range.first) } ?: s).trim()

    /**
     * What a name is compared by: its [base] in lower case, letters and digits only, an article
     * moved back to the front ("Legend of Zelda, The" is "The Legend of Zelda"), without accents,
     * "the" and "version" ("Pokémon Emerald" is "Pokemon - Emerald Version").
     */
    internal fun key(s: String): String {
        val b = base(s).split(" - ").joinToString(" ") { part ->
            ARTICLE.replace(part) { m -> "${m.groupValues[2]} ${m.groupValues[1]}${m.groupValues[3]}" }
        }
        val plain = MARKS.replace(Normalizer.normalize(b, Normalizer.Form.NFD), "")
        return WORD.findAll(plain.lowercase().replace("&", "and"))
            .map { it.value }
            .filter { it != "the" && it != "version" }
            .joinToString("")
    }

    private fun tags(s: String): List<String> = TAGS.findAll(s).map { it.groupValues[1] }.toList()

    /** The regions a name asks for itself, in its own order. */
    private fun wanted(title: String): List<String> =
        tags(title).flatMap { it.split(",") }.map { it.trim() }.filter { it.isNotEmpty() }.map { SHORT[it.lowercase()] ?: it }

    /** How well the catalogued [name] suits: the region asked for, then the usual ones, the game as sold. */
    private fun score(name: String, want: List<String>): Double {
        val t = tags(name)
        val regions = t.firstOrNull()?.split(",")?.map { it.trim() }.orEmpty()
        var s = 0.0
        val asked = want.indexOfFirst { it in regions }
        // (the region asked for; only with none asked or met, the usual order)
        if (asked >= 0) s += 100 - asked else REGIONS.indexOfFirst { it in regions }.takeIf { it >= 0 }?.let { s += 40 - 8 * it }
        if (NOT_THE_GAME.any { it in name }) s -= 60
        if ("(Rev" in name) s -= 2
        if (LATER.any { it in name }) s -= 6
        return s - t.size * 0.5
    }

    /** [match] over a plain list of names. */
    internal fun match(title: String, names: List<String>, most: Int = 3): List<String> = match(title, Names(names), most)

    /**
     * The catalogued names [title] may be, the likeliest first, at most [most]: the games of the
     * same name; else the one game it names without its subtitle ("Donkey Kong Country 2"); else
     * the one game whose name it ends ("Zelda - A Link to the Past"). None when it could be several.
     */
    internal fun match(title: String, known: Names, most: Int = 3): List<String> {
        val k = key(title)
        if (k.isEmpty()) return emptyList()
        var same = known.keyed.filter { it.second == k }.map { it.first }
        if (same.isEmpty()) {
            val led = known.names.filter { n -> base(n).let { b -> " - " in b && key(b.substringBefore(" - ")) == k } }
            if (led.map { key(it) }.distinct().size == 1) same = led
        }
        if (same.isEmpty() && k.length >= 8) {
            val ends = known.keyed.filter { (_, kn) -> kn.length >= 8 && (kn.endsWith(k) || k.endsWith(kn)) }
            if (ends.map { it.second }.distinct().size == 1) same = ends.map { it.first }
        }
        val want = wanted(title)
        return same.distinct().sortedWith(compareBy<String>({ -score(it, want) }, { it.length }, { it })).take(most)
    }

    // ── libretro's list of a console's games ──

    private val GAME = Regex("^game \\(\\s*\\n\\s*name \"([^\"]+)\"", RegexOption.MULTILINE)

    /** The games' names in one of libretro's database files (clrmamepro's form). */
    internal fun listNames(dat: String): List<String> = GAME.findAll(dat).map { it.groupValues[1] }.distinct().toList()

    private val CRC = Regex("\\bcrc ([0-9A-Fa-f]{8})\\b")

    /**
     * Each dump's CRC (upper case) in one of libretro's database files, to the name of its game:
     * a game's rom lines all name it (NES dumps with and without their header both).
     */
    internal fun listCrcs(dat: String): Map<String, String> {
        val out = HashMap<String, String>()
        var game: String? = null
        var inGame = false
        for (line in dat.lineSequence()) {
            val t = line.trim()
            when {
                t.startsWith("game (") -> { inGame = true; game = null }
                t == ")" -> { inGame = false; game = null }
                inGame && game == null && t.startsWith("name \"") -> game = t.removePrefix("name \"").substringBefore('"')
                inGame && t.startsWith("rom (") -> game?.let { g -> CRC.find(t)?.let { out.putIfAbsent(it.groupValues[1].uppercase(), g) } }
            }
        }
        return out
    }

    /** The names of the games of the console whose playlist is [db]: kept a month, read once a run. */
    private fun known(context: Context, db: String): Names? {
        lists[db]?.let { return it }
        val now = System.currentTimeMillis()
        noList[db]?.let { if (now - it < AWAY_MS) return null }
        val dir = File(context.cacheDir, "retro-names")
        val slug = db.filter { it.isLetterOrDigit() }.take(80).ifEmpty { "x" }
        val kept = File(dir, "$slug.txt")
        val keptCrcs = File(dir, "$slug.crc")
        val none = File(dir, "$slug.none")
        // (a list kept before CRCs were is read again, once, for them)
        if (kept.isFile && keptCrcs.isFile && now - kept.lastModified() < LIST_FRESH_MS) {
            runCatching { kept.readLines().filter { it.isNotBlank() } }.getOrNull()?.takeIf { it.isNotEmpty() }?.let { n ->
                val crcs = runCatching {
                    keptCrcs.readLines().mapNotNull { l -> l.indexOf('\t').takeIf { it == 8 }?.let { l.substring(0, 8) to l.substring(9) } }.toMap()
                }.getOrDefault(emptyMap())
                return Names(n, crcs).also { lists[db] = it }
            }
        }
        if (none.isFile && now - none.lastModified() < NONE_FRESH_MS) { noList[db] = now; return null }
        // (cartridge consoles are in no-intro's lists, disc consoles in redump's)
        var answered = false
        for (set in listOf("no-intro", "redump")) {
            val got = get("$LISTS/$set/${enc(db)}.dat", 24_000_000)
            if (got.bytes == null) { answered = answered || got.notThere; if (got.notThere) continue else break }
            val text = String(got.bytes, Charsets.UTF_8)
            val names = listNames(text)
            if (names.isEmpty()) continue
            val crcs = listCrcs(text)
            runCatching {
                com.lumera.app.data.WholeFile.text(keptCrcs, crcs.entries.joinToString("\n") { "${it.key}\t${it.value}" })
                com.lumera.app.data.WholeFile.text(kept, names.joinToString("\n"))
                none.delete()
            }
            Log.i(TAG, "$db: ${names.size} games, ${crcs.size} dumps in libretro's list")
            return Names(names, crcs).also { lists[db] = it }
        }
        noList[db] = if (answered) now else now - AWAY_MS + BLIP_MS
        // (no list of this console anywhere: not asked for again this week; one that couldn't be
        // reached is asked for again in a moment)
        if (answered) runCatching { dir.mkdirs(); none.writeText("") }
        return null
    }

    // ── The pictures ──

    private class Got(val bytes: ByteArray?, val notThere: Boolean)

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8").replace("+", "%20")

    private fun isPng(b: ByteArray) = b.size > 8 && b[0] == 0x89.toByte() && b[1] == 'P'.code.toByte() && b[2] == 'N'.code.toByte() && b[3] == 'G'.code.toByte()

    /** libretro's server has sent a picture: its "not there" can be believed. */
    @Volatile private var serverAnswered = false
    /** It said "not there" for a picture GitHub's copy had: it isn't asked any more. */
    @Volatile private var serverLies = false
    /** The last name it said "not there" for, before it had sent any picture. */
    @Volatile private var serverDenied: String? = null

    /** The picture of [kind] ("Named_Boxarts") kept under [name] for the console [db], or null. */
    private fun picture(db: String, kind: String, name: String): ByteArray? {
        val file = enc(RetroLibrary.artName(name))
        val places = listOf(
            "$SERVER/${enc(db)}/$kind/$file.png",
            "$KEPT/${enc(db.replace(' ', '_'))}/master/$kind/$file.png"
        )
        for ((i, url) in places.withIndex()) {
            val first = i == 0
            // (libretro's server once caught saying "not there" for boxes it has: from then on
            // only the copy on GitHub is asked)
            if (first && serverLies) continue
            val got = get(url, 8_000_000)
            if (got.notThere) {
                // Both keep the same pictures, so one the server has answered for before isn't in
                // the copy either. Until it has, its "not there" is checked once on GitHub: the
                // CI's emulator got nothing but 404s from it, for Super Mario World too
                if (first && !serverAnswered) { serverDenied = name; continue }
                return null
            }
            // (only a picture says it answers for what it has: away or timed out, it has said nothing)
            if (first) { if (got.bytes != null) serverAnswered = true }
            else if (got.bytes != null) serverDenied?.takeIf { it == name }?.let {
                serverLies = true
                Log.w(TAG, "${URL(SERVER).host} said not there for $name, which GitHub has: GitHub alone from now on")
            }
            var bytes = got.bytes ?: continue
            if (!isPng(bytes) && bytes.size < 400) {
                // On GitHub a game with another's box is a link: its words are the other's file
                val to = String(bytes, Charsets.UTF_8).trim()
                if (!to.endsWith(".png") || '\n' in to) return null
                val there = runCatching { URL(URL(url), to.split('/').joinToString("/") { if (it == "..") it else enc(it) }).toString() }.getOrNull() ?: return null
                bytes = get(there, 8_000_000).bytes ?: return null
            }
            if (bytes.size > 64) return bytes
        }
        return null
    }

    /**
     * What [url] holds, no more than [most] bytes. A place that doesn't answer (or answers with
     * anything but the file or "not there") is left alone for ten minutes (less where no answer came at all: one slow picture took the whole library's with it), and said once.
     */
    private fun get(url: String, most: Int): Got {
        val host = runCatching { URL(url).host }.getOrNull() ?: return Got(null, false)
        val now = System.currentTimeMillis()
        away[host]?.let { if (now < it) return Got(null, false) }
        fun left(why: String, ms: Long = AWAY_MS): Got {
            away[host] = System.currentTimeMillis() + ms
            Log.w(TAG, "$host $why: left for ${ms / 1000} s")
            return Got(null, false)
        }
        return try {
            val c = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 5_000
                readTimeout = 12_000
                instanceFollowRedirects = true
            }
            try {
                when (val code = c.responseCode) {
                    200 -> if (c.contentLengthLong > most) Got(null, true) else Got(c.inputStream.use { it.readBytes() }.takeIf { it.size <= most }, false)
                    404 -> Got(null, true)
                    else -> left("answered $code")
                }
            } finally { c.disconnect() }
        } catch (e: Exception) {
            left("didn't answer (${e.javaClass.simpleName}: ${e.message})", BLIP_MS)
        }
    }
}
