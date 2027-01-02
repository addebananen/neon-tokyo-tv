package com.lumera.app.os

import com.lumera.app.os.RetroSaveFiles.quote
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Neon Tokyo OS: every classic save on the box as one file for a phone or a computer, and back again
 * (plain Kotlin, no Android). The copy beside the games survives RetroArch being cleared, not a box
 * that breaks or is set up anew: this one does.
 *
 * Putting one back never takes anything from the box ([plan]). A game the box has no saves of comes
 * whole, with where it was left. A game it has keeps all it has, and what the file has of it besides
 * stands beside it: its own save among the earlier ones ([RetroVault]), a place among the places
 * before, a slot in a free slot, somebody's who has none here as theirs. What a console keeps in
 * files of its own (a PSP's, a Dreamcast's, Dolphin's) has nowhere to stand beside: where the box has
 * another, it stays, is said ([Plan.left]), and can be changed for the file's, the box's own kept.
 */
object RetroBag {
    /** The names the persons' numbers stood for where the file was made, a line each: "2=Emma", the household's first at the top. */
    internal const val PEOPLE = "people.txt"
    /** The folder in the file of what Dolphin keeps: its memory cards and the Wii's memory. */
    const val DOLPHIN = "Dolphin"
    /** Where the box's own of something changed for the file's is kept, in a console's [RetroVault.FOLDER]. */
    const val CHANGED = "Changed"

    private const val MOST_FILES = 60_000
    /** (a library of PSP and GameCube states is many gigabytes: what stops a file is the box's own room, [ROOM]) */
    private const val MOST_BYTES = 200_000_000_000L
    /** Room always left on the box as a copy is unpacked. */
    const val ROOM = 1_000_000_000L

    private val OWN = RetroSaveFiles.OWN
    private val OWN_SED = OWN.joinToString("") { " -e 's/\\$it\$//'" }
    private val KEPT = OWN - ".rtc"
    /** What Dolphin keeps for its games, in its own folder: never the Wii's own system (title 1). */
    private const val IN_DOLPHIN = "find GC Wii/title -type f ! -path 'Wii/title/00000001/*'"

    /** A file there: what is in it, by its sum, and when it is from (seconds; 0 where it isn't asked). */
    data class Item(val sum: String, val at: Long = 0L)
    /** What stands on the box: every file by its path, and whose turn each game is ("console/game"). */
    class Box(val files: Map<String, Item>, val who: Map<String, Int>)
    data class Put(val from: String, val to: String)
    /** Something the box has another of: [puts] change it for the file's. */
    data class Other(val name: String, val console: String, val puts: List<Put>)
    /** What came of one game, as the page lists it. */
    data class Row(val name: String, val console: String, val what: String)
    data class Plan(val puts: List<Put>, val rows: List<Row>, /** Games that come whole. */ val games: Int, /** Saves set beside the box's own. */ val beside: Int, /** Here already. */ val same: Int, val left: List<Other>, val took: List<Pair<String, Int>>)
    /** What the saves are: how many games have any, their bytes, and when the newest is from (ms). */
    data class Sum(val games: Int, val bytes: Long, val newest: Long)
    /** One thing in a copy that can come back alone: a game's saves, or a folder or file a console keeps for it. [id]: [unitOf] of its files. */
    data class In(val id: String, val name: String, val console: String)

    /** Lines of "console/game" for each game in the folder the shell is in: a name stands for its memory, its states and their pictures. */
    private val GAMES = "for c in *; do [ -d \"\$c\" ] || continue; for f in \"\$c\"/*; do [ -f \"\$f\" ] && echo \"\$f\"; done; done | grep -v '\\.txt\$' | sed -e 's/\\.state.*\$//'$OWN_SED -e 's/\\.[A-D][12]\\.bin\$//' -e 's/\\.pure\\.zip\$//' -e 's/_cart\\.brm\$//' | sort -u"
    /** Lines of a folder each for what a console keeps in folders: a PSP game's save, a Wii game's. */
    private const val FOLDERS = "find . -type d \\( -path '*/SAVEDATA/*' -o -path './Wii/title/*/*' \\) ! -path './Wii/title/00000001/*' ! -path '*/SAVEDATA/*/*' ! -path './Wii/title/*/*/*' 2>/dev/null"

    /** The script that says what the saves in [copy], and Dolphin's in [dolphin], are: "sum|games|bytes|newest". */
    fun sumScript(copy: String, dolphin: String? = null): String = buildString {
        append("{ cd ${quote(copy)} 2>/dev/null && { $GAMES | sed 's/^/g /'; $FOLDERS | sed 's/^/g /'; find . -type f ! -name .new -exec stat -c 's %s %Y' {} + 2>/dev/null; }; ")
        if (dolphin != null) append("cd ${quote(dolphin)} 2>/dev/null && { $FOLDERS | sed 's/^/g /'; find GC -type f -name '*.gci' 2>/dev/null | sed 's/^/g /'; $IN_DOLPHIN -exec stat -c 's %s %Y' {} + 2>/dev/null; }; ")
        append("} | awk '\$1==\"g\" {g++; print \"game|\" substr(\$0,3)} \$1==\"s\" {b+=\$2; if (\$3>n) n=\$3} END {printf \"sum|%d|%.0f|%d\\n\", g, b, n}'")
    }

    fun sumOf(out: String?): Sum? = out?.lineSequence()?.firstOrNull { it.startsWith("sum|") }?.split('|')?.let { p ->
        Sum(p.getOrNull(1)?.trim()?.toIntOrNull() ?: return null, p.getOrNull(2)?.trim()?.toLongOrNull() ?: 0L, (p.getOrNull(3)?.trim()?.toLongOrNull() ?: 0L) * 1000L)
    }

    /** The games [sumScript] counted that stand by their own names: console and file name ("SNES", "Super Mario World (USA)"). */
    fun namesOf(out: String?): List<Pair<String, String>> = out?.lineSequence().orEmpty().filter { it.startsWith("game|") }.map { it.removePrefix("game|") }
        .filter { l -> !l.startsWith("./") && l.count { it == '/' } == 1 }.map { it.substringBefore('/') to it.substringAfter('/') }.toList()

    /** Which one thing of a copy the file at [path] is part of: its game's ("SNES/Super Mario World"), with its earlier days; null for what was set aside. */
    internal fun unitOf(path: String): String? {
        val whole = path.split('/')
        // (another's own of the same game goes with it: "Saturn/for2/Game.bkr")
        val p = if (whole.size == 3 && FOR.matches(whole[1])) listOf(whole[0], whole[2]) else whole
        return when {
            p.size < 2 || path.endsWith(".txt") -> null
            p[1] == RetroVault.FOLDER -> if (p.size < 4 || p[2] == CHANGED) null else "${p[0]}/${p[2]}"
            // (an arcade board's own memory, in its player's folder)
            p.size == 3 && p[1] == "fbneo" -> "${p[0]}/${p[2].substringBeforeLast('.')}"
            // (a Dreamcast's memory cards, a DOS game's disk, a Mega-CD's cartridge: part of their game)
            p.size == 2 && PART.containsMatchIn(p[1]) -> "${p[0]}/${p[1].replace(PART, "")}"
            p.size == 2 -> mine(p.joinToString("/"))?.game ?: path
            else -> SAVE_DIR.find(path)?.value ?: path
        }
    }

    /** What is in the copy [file], each by itself, a console's together: read from its list of names, nothing of it unpacked. */
    fun unitsIn(file: File): List<In> = ZipFile(file).use { zip ->
        // (each with whether it is a file by itself, which has an ending to leave out)
        val ids = LinkedHashMap<String, Boolean>()
        for (e in zip.entries()) if (!e.isDirectory && e.name != PEOPLE) unitOf(e.name)?.let { ids[it] = it == e.name }
        val all = ids.map { (id, alone) ->
            val console = consoleOf(id)
            val last = id.trimEnd('/').substringAfterLast('/')
            val said = if (!id.endsWith("/SAVEDATA/$last/")) null else zip.getEntry("${id}PARAM.SFO")?.let { e -> runCatching { saveName(zip.getInputStream(e).use { it.readBytes() }) }.getOrNull() }
            In(id, said?.first ?: if (console == "Wii") wiiName(last) else if (!alone) title(last) else title(last.substringBeforeLast('.', last)), console) to said?.second
        }
        // (two saves of one PSP game: each with its own word, "Chapter 4")
        val twice = all.groupingBy { it.first.console to it.first.name }.eachCount()
        all.map { (one, own) -> if (own != null && own != one.name && twice.getValue(one.console to one.name) > 1) one.copy(name = "${one.name}, $own") else one }
            .sortedWith(compareBy({ it.console }, { it.name.lowercase() }))
    }

    /** What a PSP save calls its game and itself, from its PARAM.SFO [b]; its folder's name is the disc's number. */
    internal fun saveName(b: ByteArray): Pair<String, String?>? {
        fun n(o: Int, k: Int) = (0 until k).sumOf { (b[o + it].toInt() and 255) shl (8 * it) }
        fun s(o: Int): String { var e = o; while (e < b.size && b[e] != 0.toByte()) e++; return String(b, o, e - o, Charsets.UTF_8).replace(Regex("\\s+"), " ").trim() }
        val said = (0 until n(16, 4)).associate { k -> (20 + 16 * k).let { o -> s(n(8, 4) + n(o, 2)) to n(12, 4) + n(o + 12, 4) } }
        val game = said["TITLE"]?.let(::s)?.takeIf { it.isNotEmpty() } ?: return null
        return game to said["SAVEDATA_TITLE"]?.let(::s)?.takeIf { it.isNotEmpty() }
    }
    private fun consoleOf(unit: String) = if (unit.startsWith("$DOLPHIN/GC/")) "GameCube" else if (unit.startsWith("$DOLPHIN/")) "Wii" else unit.substringBefore('/')

    /** The script that says which folders there are to take, a line "part|name" each: one console at a time, so a game can start between two. */
    fun partsScript(copy: String, dolphin: String? = null): String =
        "( cd ${quote(copy)} 2>/dev/null && for c in *; do [ -d \"\$c\" ] && echo \"part|\$c\"; done ); " +
            (if (dolphin == null) "" else "( cd ${quote(dolphin)} 2>/dev/null && [ -d GC -o -d Wii/title ] && echo 'part|$DOLPHIN' ); ") + "echo parts"

    /** The script that puts [part] of the saves at [into]/[part] (in the app's own folder [home]), for the app to read. Says "bagged", "full", "stopped" or "not". */
    fun outScript(copy: String, dolphin: String?, part: String, into: String, home: String, /** A file: once it is there, no more is copied ("stopped"). */ stop: String? = null): String = buildString {
        append("O=${quote(into)}; rm -rf \"\$O\"; mkdir -p \"\$O\"; ")
        if (part == DOLPHIN && dolphin != null) append("mkdir -p \"\$O/$DOLPHIN\"; cd ${quote(dolphin)} && $IN_DOLPHIN 2>/dev/null > \"\$O/.list\"; while IFS= read -r f; do ${stops(stop)}mkdir -p \"\$O/$DOLPHIN/\${f%/*}\" && cp -p \"\$f\" \"\$O/$DOLPHIN/\$f\" || bad=1; done < \"\$O/.list\"; rm -f \"\$O/.list\"; ")
        else if (stop == null) append("cp -rp ${quote("$copy/$part")} \"\$O/\" || bad=1; ")
        // (a file at a time: a game that starts meanwhile waits for one file, not for every state of a console)
        else append("cd ${quote(copy)} && find ${quote(part)} -type f > \"\$O/.list\"; while IFS= read -r f; do ${stops(stop)}[ -d \"\$O/\${f%/*}\" ] || mkdir -p \"\$O/\${f%/*}\"; cp -p \"\$f\" \"\$O/\$f\" || bad=1; done < \"\$O/.list\"; rm -f \"\$O/.list\"; ")
        append("if [ -n \"\$bad\" ]; then k=\$(df -k \"\$O\" | awk 'END {print \$(NF-2)}'); rm -rf \"\$O\"; [ \"\${k:-9999999}\" -lt 20000 ] && echo full || echo not; exit; fi; ")
        append("chown -R \$(stat -c %u:%g ${quote(home)}) \"\$O\"; chmod -R u+rwX \"\$O\"; chcon -R \"\$(ls -Zd ${quote(home)} | awk '{print \$1}')\" \"\$O\" 2>/dev/null; echo bagged")
    }

    private fun stops(stop: String?) = if (stop == null) "" else "[ -e ${quote(stop)} ] && { rm -rf \"\$O\"; echo stopped; exit; }; "

    /** The script that says every file in [copy] and in Dolphin's folder, "f|sum|path", and whose turn each game is, "w|console/game|person". */
    fun listScript(copy: String, dolphin: String? = null): String = buildString {
        append("( cd ${quote(copy)} 2>/dev/null || exit 0; find . -type f ! -name .new -exec md5sum {} + | sed -e 's/^\\([0-9a-f]*\\) [ *]*\\.\\//f|\\1|/'; for f in */*.state.who; do [ -f \"\$f\" ] && echo \"w|\${f%.state.who}|\$(cat \"\$f\")\"; done ); ")
        if (dolphin != null) append("( cd ${quote(dolphin)} 2>/dev/null || exit 0; $IN_DOLPHIN -exec md5sum {} + 2>/dev/null | sed -e 's/^\\([0-9a-f]*\\) [ *]*/f|\\1|$DOLPHIN\\//' ); ")
        append("echo listed")
    }

    fun boxOf(out: String?): Box? {
        val lines = out?.lines() ?: return null
        if (lines.none { it.trim() == "listed" }) return null
        return Box(
            lines.filter { it.startsWith("f|") }.associate { l -> l.split('|', limit = 3).let { it[2] to Item(it[1]) } },
            lines.filter { it.startsWith("w|") }.mapNotNull { l -> l.substringAfterLast('|').trim().toIntOrNull()?.let { l.removePrefix("w|").substringBeforeLast('|') to it } }.toMap()
        )
    }

    /** A file's place as its game's: which game, which of its persons, and what it is of theirs. */
    private data class Mine(val game: String, /** null: the one's whose turn it is. */ val by: Int?, val kind: Char, val rest: String)
    private val STATE = Regex("^(.+?)\\.state(.*)$")
    private fun mine(path: String): Mine? {
        val c = path.substringBefore('/')
        val n = path.substringAfter('/')
        STATE.find(n)?.let { m ->
            val game = "$c/${m.groupValues[1]}"
            val r = m.groupValues[2]
            BY.find(".state$r")?.takeIf { it.range.first == 0 }?.let { b ->
                val t = r.removePrefix(".by${b.groupValues[1]}")
                return Mine(game, b.groupValues[1].toInt(), if (t.startsWith(".q")) 'Q' else if (OWN.any { it == t }) 'M' else 'A', t.removePrefix(".q"))
            }
            return Mine(game, null, if (r.startsWith(".auto")) 'A' else 'Q', r.removePrefix(".auto"))
        }
        val e = OWN.firstOrNull { n.endsWith(it) && n.length > it.length } ?: return null
        return Mine("$c/${n.removeSuffix(e)}", null, 'M', e)
    }
    private fun place(game: String, by: Int?, kind: Char, rest: String): String = when {
        by == null -> when (kind) { 'A' -> "$game.state.auto$rest"; 'Q' -> "$game.state$rest"; else -> game + rest }
        kind == 'Q' -> "$game.state.by$by.q$rest"
        else -> "$game.state.by$by$rest"
    }

    /** A game's name without its file's brackets. */
    internal fun title(base: String): String = base.replace(Regex("\\s*[(\\[][^)\\]]*[)\\]]"), "").trim().ifEmpty { base }

    /**
     * What goes where when the saves [bag] (their persons' numbers already this box's) are put among [box]'s.
     * [first]: the household's first here, [bagFirst] the one of the file; [noted]: who the box itself has
     * noted for a game without a word of it in its folder; [name]: a person's.
     */
    fun plan(bag: Box, box: Box, first: Int, bagFirst: Int = first, noted: (String) -> Int? = { null }, name: (Int) -> String? = { null }): Plan {
        val puts = ArrayList<Put>()
        val rows = ArrayList<Row>()
        val took = ArrayList<Pair<String, Int>>()
        val left = ArrayList<Other>()
        var games = 0; var beside = 0; var same = 0
        val apart = setOf("PSP", "Saturn", "Dreamcast")
        val flat = bag.files.keys.filter { it.count { c -> c == '/' } == 1 && !it.endsWith(".txt") }
        val boxGames = box.files.keys.filter { it.count { c -> c == '/' } == 1 }.mapNotNull { f -> mine(f)?.let { it to f } }.groupBy { it.first.game }

        for ((game, files) in flat.mapNotNull { f -> mine(f)?.let { it to f } }.groupBy { it.first.game }) {
            val console = game.substringBefore('/')
            val base = game.substringAfter('/')
            val here = boxGames[game].orEmpty()
            val who = bag.who[game] ?: bagFirst
            if (here.isEmpty()) {
                files.forEach { (_, f) -> puts += Put(f, f) }
                games++
                if (bag.who[game] != null || who != first) took += game to who
                rows += Row(title(base), console, "Put back")
                continue
            }
            val boxWho = box.who[game] ?: noted(game) ?: first
            val sums = here.map { box.files.getValue(it.second).sum }.toHashSet()
            val earlier = box.files.filterKeys { it.startsWith("$console/${RetroVault.FOLDER}/$base/") }
            val said = LinkedHashSet<String>()
            for ((p, own) in files.groupBy { it.first.by ?: who }) {
                val by = p.takeIf { it != boxWho }
                val theirs = here.filter { it.first.by == by && it.first.rest !in NOTES }
                if (theirs.isEmpty()) {
                    // (nobody's here: all of it is theirs again)
                    own.filter { it.first.rest !in NOTES }.forEach { (m, f) -> puts += Put(f, place(game, by, m.kind, m.rest)) }
                    beside++
                    said += (name(p)?.let { "$it\u2019s place" } ?: "Another\u2019s place") + " put back"
                    continue
                }
                val taken = theirs.map { place(game, by, it.first.kind, it.first.rest) }.toHashSet()
                for ((m, f) in own) {
                    val it = bag.files.getValue(f)
                    if (m.rest in NOTES || m.rest.endsWith(".png") || it.sum in sums) continue
                    // (a place's own memory goes with the place)
                    if (m.kind == 'Q' && OWN.any { e -> m.rest.endsWith(e) }) continue
                    when (m.kind) {
                        'M' -> {
                            if (m.rest !in KEPT || earlier.any { (k, v) -> k.endsWith(m.rest) && v.sum == it.sum }) continue
                            var at = it.at.takeIf { a -> a > 0 } ?: 1L
                            while (box.files.containsKey("$console/${RetroVault.FOLDER}/$base/$at.p$p${m.rest}")) at--
                            val to = "$console/${RetroVault.FOLDER}/$base/$at.p$p"
                            puts += Put(f, to + m.rest)
                            val pic = place(game, m.by, 'A', ".png")
                            if (pic in bag.files) puts += Put(pic, "$to.png")
                            beside++; said += "An older save under Saves"
                        }
                        else -> {
                            // (where it was left: never where the game opens now, that has a newer memory in it)
                            val free = (if (m.kind == 'A' || m.rest.startsWith(".was")) listOf(".was", ".was2", ".was3") else (listOf(m.rest) + (1..9).map { n -> "$n" }))
                                .firstOrNull { r -> place(game, by, 'Q', r) !in taken }
                            if (free == null) { left += Other(title(base), console, emptyList()); continue }
                            val to = place(game, by, 'Q', free)
                            taken += to
                            puts += Put(f, to)
                            if ("$f.png" in bag.files) puts += Put("$f.png", "$to.png")
                            if (free.startsWith(".was")) for (e in OWN) {
                                val mem = if (m.kind == 'A') place(game, m.by, 'M', e) else f + e
                                if (mem in bag.files) puts += Put(mem, to + e)
                            }
                            beside++; said += "Its places under Saves"
                        }
                    }
                }
            }
            if (said.isEmpty()) same++ else rows += Row(title(base), console, said.joinToString(" \u00B7 "))
        }

        // (the earlier ones the file had of each, those the box lacks)
        for ((f, it) in bag.files) if (f.split('/').let { p -> p.size >= 4 && p[1] == RetroVault.FOLDER } && f !in box.files) {
            val dir = f.substringBeforeLast('/') + "/"
            if (f.endsWith(".png") || box.files.none { (k, v) -> v.sum == it.sum && k.startsWith(dir) }) puts += Put(f, f)
        }

        // What a console keeps in files of its own naming: a thing at a time, a PSP game's folder, a Wii game's, a file
        val deep = bag.files.keys.filter { f -> f.split('/').let { p -> p.size > 2 && p[1] != RetroVault.FOLDER } } + flat.filter { mine(it) == null }
        for ((unit, files) in deep.groupBy { f -> SAVE_DIR.find(f)?.value ?: f }) {
            fun to(f: String): String {
                val p = f.split('/')
                if (p[0] !in apart || p.size < 3) return f
                val n = FOR.find(p[1])?.groupValues?.get(1)?.toIntOrNull()
                val rest = p.drop(if (n == null) 1 else 2)
                val whose = n ?: bagFirst
                return (listOf(p[0]) + (if (whose == first) emptyList() else listOf("for$whose")) + rest).joinToString("/")
            }
            val all = files.map { Put(it, to(it)) }
            val dir = to(unit)
            val console = consoleOf(unit)
            val said = unit.trimEnd('/').substringAfterLast('/').let { u -> if (console == "Wii") wiiName(u) else title(u.substringBeforeLast('.', u)) }
            val there = box.files.keys.any { it == dir || it.startsWith(dir.trimEnd('/') + "/") }
            when {
                !there -> { puts += all; games++; rows += Row(said, console, "Put back") }
                all.all { p -> box.files[p.to]?.sum == bag.files.getValue(p.from).sum } -> same++
                else -> { left += Other(said, console, all) }
            }
        }
        return Plan(puts.distinctBy { it.to }.filter { it.to !in box.files }, rows, games, beside, same, left, took)
    }

    private val NOTES = setOf(".who", ".from", ".turn", ".turned", ".who.new")
    private val SAVE_DIR = Regex("^.*/SAVEDATA/[^/]+/|^$DOLPHIN/Wii/title/[^/]+/[^/]+/")
    /** A Wii game's folder ("524d4345") as its disc's own letters ("RMCE"). */
    private fun wiiName(hex: String): String = runCatching { hex.chunked(2).map { it.toInt(16).toChar() }.joinToString("").takeIf { n -> n.length == 4 && n.all { it.isLetterOrDigit() } } }.getOrNull() ?: hex

    private fun kept(to: String, keep: Long) = to.substringBefore('/').let { c -> "$c/${RetroVault.FOLDER}/$CHANGED/$keep/${to.substringAfter('/')}" }
    /** What changes [puts], done with [keep], back: the box's own again, from the copy's folder. */
    fun back(puts: List<Put>, keep: Long): List<Put> = puts.map { Put(kept(it.to, keep), it.to) }

    /** [puts] as the lines [putScript] reads. [keep]: where the box's own of each goes first. */
    fun lines(puts: List<Put>, keep: Long? = null): String = puts.joinToString("") { p ->
        "${p.from}\t${p.to}\t${if (keep == null) "-" else kept(p.to, keep)}\n"
    }

    /**
     * The script that puts the files named in [list] ([lines]) from [from] among those in [copy] and in
     * Dolphin's folder. What is on the box stays: nothing there is written over but what has a place to be
     * kept in, and is in it. [own]: RetroArch's own folders, where a changed one is changed too. Each comes
     * whole beside its place first, so a cut in the middle leaves no half one. Says "put|how many", with
     * "short" before it where some had no room, "busy" where [players] run ([own] alone), else "not".
     */
    fun putScript(from: String, list: String, copy: String, dolphin: String? = null, own: List<String> = emptyList(), players: List<String> = emptyList()): String = buildString {
        for (p in players) append("pidof ${quote(p)} >/dev/null 2>&1 && { echo busy; exit; }; ")
        append("B=${quote(copy)}; D=${quote(dolphin ?: "/nowhere")}; cd ${quote(from)} 2>/dev/null || { echo not; exit; }; ")
        append("h=\"\$B\"; while [ ! -d \"\$h\" ]; do h=\"\${h%/*}\"; [ -n \"\$h\" ] || { echo not; exit; }; done; bo=\$(stat -c %u:%g \"\$h\"); bc=\$(ls -Zd \"\$h\" 2>/dev/null | awk '{print \$1}'); mkdir -p \"\$B\" || { echo not; exit; }; ")
        append("n=0; bad=; dol=; t=\$(printf '\\t'); ")
        append("put() { mkdir -p \"\${2%/*}\" && cp -p \"\$1\" \"\${2%/*}/.new\" && cmp -s \"\$1\" \"\${2%/*}/.new\" && mv -f \"\${2%/*}/.new\" \"\$2\" && return 0; rm -f \"\${2%/*}/.new\"; bad=1; return 1; }; ")
        append("while IFS=\"\$t\" read -r a b k; do [ -f \"\$a\" ] || continue; case \"\$b\" in $DOLPHIN/*) [ -d \"\$D\" ] || { bad=1; continue; }; T=\"\$D/\${b#*/}\"; dol=1;; *) T=\"\$B/\$b\";; esac; ")
        append("if [ -e \"\$T\" ]; then [ \"\$k\" = - ] && continue; put \"\$T\" \"\$B/\$k\" || continue; fi; put \"\$a\" \"\$T\" || continue; n=\$((n+1)); ")
        append("[ \"\$k\" = - ] && continue; case \"\$b\" in $DOLPHIN/*) continue;; esac; ")
        for (o in own) append("N=${quote(o)}; [ -d \"\$N\" ] && put \"\$a\" \"\$N/\$b\" && { chown -R \$(stat -c %u:%g \"\$N\") \"\$N\"; chcon -R \"\$(ls -Zd \"\$N\" | awk '{print \$1}')\" \"\$N\" 2>/dev/null; }; ")
        append("done < ${quote(list)}; chown -R \"\$bo\" \"\$B\" 2>/dev/null; chmod -R u+rwX,g+rwX \"\$B\" 2>/dev/null; chcon -R \"\$bc\" \"\$B\" 2>/dev/null; ")
        append("if [ -n \"\$dol\" ]; then for d in \"\$D/GC\" \"\$D/Wii\"; do [ -d \"\$d\" ] || continue; chown -R \$(stat -c %u:%g \"\$D\") \"\$d\"; chmod -R u+rwX,g+rwX \"\$d\"; chcon -R \"\$(ls -Zd \"\$D\" | awk '{print \$1}')\" \"\$d\" 2>/dev/null; done; fi; sync; ")
        append("[ -z \"\$bad\" ] || echo short; echo \"put|\$n\"")
    }

    fun putOf(out: String?): Int? = out?.lineSequence()?.firstOrNull { it.startsWith("put|") }?.substringAfter('|')?.trim()?.toIntOrNull()
    /** Whether some of it found no room on the box ([putScript]). */
    fun short(out: String?): Boolean = out?.lineSequence()?.any { it.trim() == "short" } == true

    /** A zip of saves begun on [out], [people] (number to name, the household's first at the top) with it: a console at a time ([add]). */
    class Packer(out: OutputStream, people: List<Pair<Int, String>>) : java.io.Closeable {
        private val zip = ZipOutputStream(out.buffered(1 shl 16))
        /** When the newest in it is from (ms). */
        var newest = 0L
            private set
        init {
            // (most of a state is packed already or packs in no time: speed over the last percent)
            zip.setLevel(java.util.zip.Deflater.BEST_SPEED)
            zip.putNextEntry(ZipEntry(PEOPLE))
            zip.write(people.joinToString("\n") { "${it.first}=${it.second.replace('\n', ' ')}" }.toByteArray())
            zip.closeEntry()
            zip.flush()
        }
        fun add(dir: File) = dir.walkTopDown().filter { it.isFile && it.name != ".new" }.sortedBy { it.path }.forEach { f ->
            val e = ZipEntry(f.relativeTo(dir).path.replace(File.separatorChar, '/'))
            newest = maxOf(newest, f.lastModified())
            e.lastModifiedTime = java.nio.file.attribute.FileTime.fromMillis(f.lastModified())
            zip.putNextEntry(e)
            f.inputStream().use { it.copyTo(zip, 1 shl 16) }
            zip.closeEntry()
        }
        override fun close() = zip.close()
    }

    /** What a file of saves held, unpacked: each file with its sum, and whose turn each game was. */
    class Bag(val box: Box, /** The household's first where it was made, as numbered here; null where it didn't say. */ val first: Int?)

    /**
     * Unpacks the zip [input] to [dir], each person's files given the number [number] has for their name
     * here ([alone]: nobody else is in the file). What it held; null for a file that isn't one of ours.
     */
    fun unpack(input: InputStream, dir: File, number: (was: Int, name: String?, alone: Boolean) -> Int): Bag? {
        val zip = ZipInputStream(input.buffered(1 shl 16))
        return unpack(generateSequence { zip.nextEntry }, { zip }, dir, null, number)
    }

    /** The same of a file on the box: [only] one thing of it ([unitOf]), the rest not even read. */
    fun unpack(file: File, dir: File, only: String? = null, number: (was: Int, name: String?, alone: Boolean) -> Int): Bag? =
        try { ZipFile(file).use { zip -> unpack(zip.entries().asSequence(), zip::getInputStream, dir, only, number) } } catch (e: java.util.zip.ZipException) { null }

    private fun unpack(all: Sequence<ZipEntry>, open: (ZipEntry) -> InputStream, dir: File, only: String?, number: (was: Int, name: String?, alone: Boolean) -> Int): Bag? {
        var people: List<Pair<Int, String>>? = null
        val numbers = HashMap<Int, Int>()
        fun now(was: Int): Int = if (was <= 0) was else numbers.getOrPut(was) { number(was, people?.firstOrNull { it.first == was }?.second, people?.size == 1) }
        val files = LinkedHashMap<String, Item>()
        val who = HashMap<String, Int>()
        var n = 0
        var bytes = 0L
        val root = dir.canonicalFile
        for (e in all) {
            if (e.isDirectory) continue
            if (e.name == PEOPLE) {
                val zip = open(e)
                people = zip.readBytes().decodeToString().lines().mapNotNull { l -> l.substringBefore('=').trim().toIntOrNull()?.let { it to l.substringAfter('=').trim() } }
                continue
            }
            // (ours says who is who first of all: anything else isn't a file of saves)
            if (people == null) return null
            val parts = e.name.split('/')
            if (parts.size < 2 || parts.any { it.isBlank() || it == "." || it == ".." || it.any { c -> c < ' ' || c == '|' } } || parts[0].startsWith(".") || parts.last().startsWith("._")) continue
            if (only != null && unitOf(e.name) != only) continue
            if (++n > MOST_FILES) return null
            val path = renumbered(parts, ::now).joinToString("/")
            val to = File(root, path)
            // (two of the file's never become one here)
            if (!to.canonicalPath.startsWith(root.path + File.separator) || to.exists()) continue
            to.parentFile?.mkdirs()
            val md = java.security.MessageDigest.getInstance("MD5")
            val zip = open(e)
            to.outputStream().use { o ->
                fun write(b: ByteArray, k: Int) { o.write(b, 0, k); md.update(b, 0, k) }
                if (path.endsWith(".state.who")) {
                    val w = now(zip.readBytes().decodeToString().trim().toIntOrNull() ?: 0)
                    if (w > 0) who[path.removeSuffix(".state.who")] = w
                    "$w\n".toByteArray().let { write(it, it.size) }
                } else {
                    val buf = ByteArray(1 shl 16)
                    while (true) {
                        val r = zip.read(buf)
                        if (r < 0) break
                        bytes += r
                        if (bytes > MOST_BYTES) return null
                        if (bytes % (64L shl 20) < r && root.usableSpace < ROOM) throw java.io.IOException("full")
                        write(buf, r)
                    }
                }
            }
            val at = e.lastModifiedTime?.toMillis()?.takeIf { it > 0 }
            if (at != null) to.setLastModified(at)
            files[path] = Item(md.digest().joinToString("") { "%02x".format(it) }, (at ?: to.lastModified()) / 1000)
        }
        val said = people ?: return null
        return Bag(Box(files, who), said.firstOrNull()?.let { now(it.first) })
    }

    private val BY = Regex("\\.state\\.by(\\d+)(?=\\.|$)")
    private val DAY = Regex("^(\\d+)\\.p(\\d+)(\\.\\w+)$")
    private val FOR = Regex("^for(\\d+)$")
    /** What a player adds to its game's name for a part of its memory: Flycast's cards, DOSBox's disk, Genesis Plus GX's cartridge. */
    private val PART = Regex("(\\.[A-D][12]\\.bin|\\.pure\\.zip|_cart\\.brm)$")

    /** A save's place with each person's number changed by [now]: "Game.state.by2.png", "Earlier/Game/170….p2.srm", "PSP/for2/…". */
    internal fun renumbered(parts: List<String>, now: (Int) -> Int): List<String> {
        val last = parts.last()
        val name = if (parts.size == 4 && parts[1] == RetroVault.FOLDER) DAY.find(last)?.let { m -> "${m.groupValues[1]}.p${now(m.groupValues[2].toInt())}${m.groupValues[3]}" } ?: last
        else if (parts.size == 2) BY.find(last)?.let { m -> last.replaceRange(m.range, ".state.by${now(m.groupValues[1].toInt())}") } ?: last else last
        val own = parts.getOrNull(1)?.takeIf { parts.size > 2 }?.let { FOR.find(it) }
        return parts.dropLast(1).mapIndexed { i, p -> if (i == 1 && own != null) "for${now(own.groupValues[1].toInt())}" else p } + name
    }

    // ── A copy on a stick in the box ([RetroStick]) ──

    /** One copy on a stick, as its name says it: the [day] it is of, the [box] it was made on and how many [games] are in it. */
    internal data class Copy(val name: String, val day: String, val box: String, val games: Int, /** ms */ val at: Long, val bytes: Long)

    internal fun copyName(day: String, box: String, games: Int): String = "Saves $day (box $box, $games games).zip"
    private val COPY = Regex("^Saves (\\d{4}-\\d\\d-\\d\\d) \\(box (\\w+), (\\d+) games\\)\\.zip$")

    /** The copies in [dir]: "c|seconds|bytes|path" each, then "listed". */
    internal fun stickList(dir: String): String = "for f in ${quote(dir)}/Saves*.zip; do [ -s \"\$f\" ] && stat -c 'c|%Y|%s|%n' \"\$f\"; done; echo listed"

    /** [stickList]'s answer, the newest day first. */
    internal fun copiesOf(out: String?): List<Copy> = out?.lines().orEmpty().filter { it.startsWith("c|") }.mapNotNull { l ->
        val (_, at, bytes, path) = l.split('|', limit = 4).takeIf { it.size == 4 } ?: return@mapNotNull null
        val m = COPY.find(path.substringAfterLast('/')) ?: return@mapNotNull null
        Copy(m.value, m.groupValues[1], m.groupValues[2], m.groupValues[3].toInt(), (at.toLongOrNull() ?: 0L) * 1000L, bytes.toLongOrNull() ?: 0L)
    }.sortedWith(compareByDescending<Copy> { it.day }.thenByDescending { it.at })

    /**
     * What gives way for a copy of [games] games made on [box] on [day]: first what goes once it is there (the
     * day's earlier one, and this box's oldest over [most]), then what may go before it where there is no room,
     * the oldest first and never the newest. Another box's copies stand, and so does one with far more in it than
     * the new one: saves that were lost here would else push out the very copies that have them.
     */
    internal fun stickPlan(there: List<Copy>, box: String, day: String, games: Int, most: Int): Pair<List<String>, List<String>> {
        val own = there.filter { it.box == box && !(it.games >= 4 && it.games > games * 2) }.sortedWith(compareBy<Copy> { it.day }.thenBy { it.at })
        val (today, old) = own.partition { it.day == day }
        return (today + old.dropLast((most - 1).coerceAtLeast(1))).map { it.name } to old.dropLast(1).map { it.name }
    }

    /**
     * [zip] as [name] in [dir] on the stick at [root] (null: a plain folder): written beside, read back from the
     * stick itself and not from memory, then in its place, and [drop] after. [spare] goes before it only where
     * that makes room enough. A stick pulled out on the way is never written to where it was (that would be the
     * box's own memory, and "kept" a lie). Says "kept", "full", "gone" or "not".
     */
    internal fun stickKeep(zip: String, dir: String, name: String, drop: List<String>, spare: List<String>, root: String?, mounts: String = "/proc/mounts"): String = buildString {
        append("Z=${quote(zip)}; D=${quote(dir)}; N=${quote(name)}; ")
        append(if (root == null) "here() { true; }; " else "here() { grep -qF ${quote(" $root ")} ${quote(mounts)}; }; ")
        append("no() { rm -f \"\$D/.new\" 2>/dev/null; here && echo \"\$1\" || echo gone; exit; }; ")
        append("size() { [ -f \"\$1\" ] && stat -c %s \"\$1\" || echo 0; }; slow=; command -v ionice >/dev/null 2>&1 && slow='ionice -c 3'; ")
        append("here || no gone; [ -d \"\$D\" ] || mkdir \"\$D\" 2>/dev/null || no not; rm -f \"\$D/.new\"; ")
        append("room() { df -k \"\$D\" | awk 'END {print \$(NF-2)}'; }; need=\$(( \$(size \"\$Z\") / 1024 + 1024 )); k=\$(room); k=\${k:-0}; ")
        if (spare.isNotEmpty()) {
            val all = spare.joinToString(" ") { quote(it) }
            append("if [ \"\$k\" -lt \"\$need\" ]; then s=0; for o in $all; do s=\$(( s + \$(size \"\$D/\$o\") / 1024 )); done; [ \$(( k + s )) -ge \"\$need\" ] || no full; ")
            append("for o in $all; do [ \"\$(room)\" -ge \"\$need\" ] && break; rm -f \"\$D/\$o\"; sync; done; k=\$(room); fi; ")
        }
        append("[ \"\$k\" -ge \"\$need\" ] || no full; ")
        append("\$slow cp \"\$Z\" \"\$D/.new\" 2>/dev/null || no not; sync; ( echo 1 > /proc/sys/vm/drop_caches ) 2>/dev/null; \$slow cmp -s \"\$Z\" \"\$D/.new\" || no not; here || no gone; ")
        append("mv -f \"\$D/.new\" \"\$D/\$N\" || no not; sync; here || no gone; ")
        if (drop.any { it != name }) append("rm -f ${drop.filter { it != name }.joinToString(" ") { "\"\$D\"/" + quote(it) }}; sync; ")
        append("echo kept")
    }

    /** The copy [name] in [dir] at [to], in the app's own folder [home], for the app to read. Says "fetched", or "not". */
    internal fun stickFetch(dir: String, name: String, to: String, home: String): String =
        "cp ${quote("$dir/$name")} ${quote(to)} 2>/dev/null || { echo not; exit; }; " +
            "chown \$(stat -c %u:%g ${quote(home)}) ${quote(to)}; chmod 600 ${quote(to)}; chcon \"\$(ls -Zd ${quote(home)} | awk '{print \$1}')\" ${quote(to)} 2>/dev/null; echo fetched"
}
