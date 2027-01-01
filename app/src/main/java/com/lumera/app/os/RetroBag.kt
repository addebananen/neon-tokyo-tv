package com.lumera.app.os

import com.lumera.app.os.RetroSaveFiles.quote
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Neon Tokyo OS: every classic save on the box as one file for a phone or a computer, and back again
 * (plain Kotlin, no Android). The copy beside the games survives RetroArch being cleared, not a box
 * that breaks or is set up anew: this one does.
 *
 * Putting one back never takes anything from the box. A game the box has no saves of comes whole,
 * with where it was left. A game it has keeps all it has, and the file's own save of it, where it is
 * another, goes among the earlier ones ([RetroVault]) to start from under Saves.
 */
object RetroBag {
    /** The names the persons' numbers stood for where the file was made, a line each: "2=Emma". */
    internal const val PEOPLE = "people.txt"

    private const val MOST_FILES = 60_000
    private const val MOST_BYTES = 4_000_000_000L

    /** What the box made of a file put back: [games] that came whole, [earlier] saves set among the earlier ones, [folders] of a console's own memory, and [same] that were here already. */
    data class Merged(val games: Int, val earlier: Int, val folders: Int, val same: Int) {
        val any: Boolean get() = games + earlier + folders > 0
    }

    /** What the saves are: how many games have any, their bytes, and when the newest is from (ms). */
    data class Sum(val games: Int, val bytes: Long, val newest: Long)

    private val OWN = RetroSaveFiles.OWN
    private val OWN_SED = OWN.joinToString("") { " -e 's/\\$it\$//'" }
    private val KEPT = OWN - ".rtc"

    /** Lines of "console/game" for each game in the folder the shell is in: a name stands for its memory, its states and their pictures. */
    private val GAMES = "for c in *; do [ -d \"\$c\" ] || continue; for f in \"\$c\"/*; do [ -f \"\$f\" ] && echo \"\$f\"; done; done | grep -v '\\.txt\$' | sed -e 's/\\.state.*\$//'$OWN_SED | sort -u"

    /** The script that says what the saves in [copy] are: "sum|games|bytes|newest". */
    fun sumScript(copy: String): String =
        "cd ${quote(copy)} 2>/dev/null || { echo 'sum|0|0|0'; exit; }; g=\$($GAMES | wc -l); " +
            "find . -type f ! -name .new -exec stat -c '%s %Y' {} + 2>/dev/null | awk -v g=\"\$g\" '{b+=\$1; if (\$2>n) n=\$2} END {printf \"sum|%d|%.0f|%d\\n\", g, b, n}'"

    fun sumOf(out: String?): Sum? = out?.lineSequence()?.firstOrNull { it.startsWith("sum|") }?.split('|')?.let { p ->
        Sum(p.getOrNull(1)?.trim()?.toIntOrNull() ?: return null, p.getOrNull(2)?.trim()?.toLongOrNull() ?: 0L, (p.getOrNull(3)?.trim()?.toLongOrNull() ?: 0L) * 1000L)
    }

    /** The script that puts a copy of [copy] at [into] (in the app's own folder [home]), for the app to read. Says "bagged". */
    fun outScript(copy: String, into: String, home: String): String =
        "rm -rf ${quote(into)}; cp -rp ${quote(copy)} ${quote(into)} || { rm -rf ${quote(into)}; echo not; exit; }; " +
            "chown -R \$(stat -c %u:%g ${quote(home)}) ${quote(into)}; chmod -R u+rwX ${quote(into)}; chcon -R \"\$(ls -Zd ${quote(home)} | awk '{print \$1}')\" ${quote(into)} 2>/dev/null; echo bagged"

    /**
     * The script that puts the saves unpacked at [from] among those in [copy]. Says
     * "merged|games|earlier|folders|same", else "not". A "took|console/game|person" line for each
     * game that came whole with somebody's place in it.
     */
    fun inScript(from: String, copy: String): String = buildString {
        append("I=${quote(from)}; B=${quote(copy)}; cd \"\$I\" 2>/dev/null || { echo not; exit; }; ")
        append("new=; [ -d \"\$B\" ] || { mkdir -p \"\$B\" && new=1; }; h=\"\$B\"; [ -z \"\$new\" ] || h=\"\${B%/*}\"; bo=\$(stat -c %u:%g \"\$h\") || { echo not; exit; }; bc=\$(ls -Zd \"\$h\" 2>/dev/null | awk '{print \$1}'); ")
        append("n=0; k=0; d=0; s=0; bad=; ")
        // (whole beside it first, then moved: a cut in the middle leaves no half file)
        append("put() { mkdir -p \"\${2%/*}\" && cp -p \"\$1\" \"\${2%/*}/.new\" && cmp -s \"\$1\" \"\${2%/*}/.new\" && mv -f \"\${2%/*}/.new\" \"\$2\" && return 0; rm -f \"\${2%/*}/.new\"; bad=1; return 1; }; ")
        append("L=\"\$I/.games\"; $GAMES > \"\$L\"; ")
        append("while IFS= read -r r; do [ -n \"\$r\" ] || continue; c=\"\${r%%/*}\"; g=\"\${r#*/}\"; has=; ")
        append("for f in \"\$B/\$r\".state* ${OWN.joinToString(" ") { "\"\$B/\$r\"$it" }}; do [ -f \"\$f\" ] && has=1 && break; done; ")
        append("w=\$(cat \"\$r.state.who\" 2>/dev/null); case \"\$w\" in ''|*[!0-9]*) w=0;; esac; ")
        append("if [ -z \"\$has\" ]; then z=; for f in \"\$r\".state* ${OWN.joinToString(" ") { "\"\$r\"$it" }}; do [ -f \"\$f\" ] || continue; put \"\$f\" \"\$B/\$f\" && z=1; done; ")
        append("[ -n \"\$z\" ] && n=\$((n+1)); [ \$w -gt 0 ] && echo \"took|\$r|\$w\"; ")
        append("else same=1; for e in ${KEPT.joinToString(" ")}; do f=\"\$r\$e\"; [ -s \"\$f\" ] || continue; cmp -s \"\$f\" \"\$B/\$f\" && continue; ")
        append("o=\"\$B/\$c/${RetroVault.FOLDER}/\$g\"; there=; for x in \"\$o\"/*\"\$e\"; do [ -f \"\$x\" ] && cmp -s \"\$f\" \"\$x\" && there=1 && break; done; [ -z \"\$there\" ] || continue; ")
        append("y=\$(stat -c %Y \"\$f\"); while [ -e \"\$o/\$y.p\$w\$e\" ]; do y=\$((y-1)); done; same=; ")
        append("put \"\$f\" \"\$o/\$y.p\$w\$e\" && k=\$((k+1)) && a=\"\$r.state.auto.png\" && [ -f \"\$a\" ] && put \"\$a\" \"\$o/\$y.p\$w.png\"; done; [ -n \"\$same\" ] && s=\$((s+1)); fi; done < \"\$L\"; rm -f \"\$L\"; ")
        // (the earlier ones it had of each, those the box lacks)
        append("for f in */${RetroVault.FOLDER}/*/*; do [ -f \"\$f\" ] || continue; [ -e \"\$B/\$f\" ] || put \"\$f\" \"\$B/\$f\"; done; ")
        // (a PSP's memory stick, a Saturn's memory: a folder the box lacks comes whole, one it has stays as it is)
        append("find . -mindepth 3 -type d ! -path '*/${RetroVault.FOLDER}' ! -path '*/${RetroVault.FOLDER}/*' > .dirs; find . -mindepth 2 -maxdepth 2 -type d ! -name ${RetroVault.FOLDER} >> .dirs; ")
        append("while IFS= read -r r; do [ -d \"\$B/\$r\" ] || echo \"\$r\"; done < .dirs > .lack; ")
        append("while IFS= read -r r; do z=; for f in \"\$r\"/*; do [ -f \"\$f\" ] || continue; put \"\$f\" \"\$B/\$f\" && z=1; done; [ -n \"\$z\" ] && d=\$((d+1)); done < .lack; rm -f .dirs .lack; ")
        append("chown -R \"\$bo\" \"\$B\" 2>/dev/null; chmod -R u+rwX,g+rwX \"\$B\" 2>/dev/null; chcon -R \"\$bc\" \"\$B\" 2>/dev/null; sync; ")
        append("[ -z \"\$bad\" ] || echo short; echo \"merged|\$n|\$k|\$d|\$s\"")
    }

    fun mergedOf(out: String?): Merged? = out?.lineSequence()?.firstOrNull { it.startsWith("merged|") }?.split('|')?.mapNotNull { it.trim().toIntOrNull() }
        ?.takeIf { it.size == 4 }?.let { Merged(it[0], it[1], it[2], it[3]) }

    /** Whether some of it found no room on the box ([inScript]). */
    fun short(out: String?): Boolean = out?.lineSequence()?.any { it.trim() == "short" } == true

    /** Each game that came whole with somebody's place in it, "console/game", and whose ([inScript]). */
    fun tookOf(out: String?): List<Pair<String, Int>> = out.orEmpty().lines().filter { it.startsWith("took|") }
        .mapNotNull { l -> l.substringAfterLast('|').trim().toIntOrNull()?.let { l.removePrefix("took|").substringBeforeLast('|') to it } }

    /** Writes every save under [dir] to [out] as one zip, [people] (number to name) with them. */
    fun pack(dir: File, out: OutputStream, people: Map<Int, String>) {
        ZipOutputStream(out.buffered(1 shl 16)).use { zip ->
            // (most of a state is packed already or packs in no time: speed over the last percent)
            zip.setLevel(java.util.zip.Deflater.BEST_SPEED)
            zip.putNextEntry(ZipEntry(PEOPLE))
            zip.write(people.entries.joinToString("\n") { "${it.key}=${it.value.replace('\n', ' ')}" }.toByteArray())
            zip.closeEntry()
            dir.walkTopDown().filter { it.isFile && it.name != ".new" }.sortedBy { it.path }.forEach { f ->
                val e = ZipEntry(f.relativeTo(dir).path.replace(File.separatorChar, '/'))
                e.lastModifiedTime = java.nio.file.attribute.FileTime.fromMillis(f.lastModified())
                zip.putNextEntry(e)
                f.inputStream().use { it.copyTo(zip, 1 shl 16) }
                zip.closeEntry()
            }
        }
    }

    /**
     * Unpacks the zip [input] to [dir], each person's files given the number [number] has for their name
     * here. How many saves there were; null for a file that isn't one of ours.
     */
    fun unpack(input: InputStream, dir: File, number: (was: Int, name: String?) -> Int): Int? {
        val zip = ZipInputStream(input.buffered(1 shl 16))
        var people: Map<Int, String>? = null
        val numbers = HashMap<Int, Int>()
        fun now(was: Int): Int = if (was <= 0) was else numbers.getOrPut(was) { number(was, people?.get(was)) }
        var n = 0
        var bytes = 0L
        val root = dir.canonicalFile
        while (true) {
            val e = zip.nextEntry ?: break
            if (e.isDirectory) continue
            if (e.name == PEOPLE) {
                people = zip.readBytes().decodeToString().lines().mapNotNull { l -> l.substringBefore('=').trim().toIntOrNull()?.let { it to l.substringAfter('=').trim() } }.toMap()
                continue
            }
            // (ours says who is who first of all: anything else isn't a file of saves)
            if (people == null) return null
            val parts = e.name.split('/')
            if (parts.size < 2 || parts.any { it.isBlank() || it == "." || it == ".." || '\u0000' in it || '\n' in it || '|' in it } || parts[0].startsWith(".")) continue
            if (++n > MOST_FILES) return null
            val to = File(root, renumbered(parts, ::now).joinToString("/"))
            if (!to.canonicalPath.startsWith(root.path + File.separator)) continue
            to.parentFile?.mkdirs()
            val who = to.name.endsWith(".state.who")
            to.outputStream().use { o ->
                if (who) o.write("${now(zip.readBytes().decodeToString().trim().toIntOrNull() ?: 0)}\n".toByteArray())
                else {
                    val buf = ByteArray(1 shl 16)
                    while (true) {
                        val r = zip.read(buf)
                        if (r < 0) break
                        bytes += r
                        if (bytes > MOST_BYTES) return null
                        o.write(buf, 0, r)
                    }
                }
            }
            e.lastModifiedTime?.toMillis()?.takeIf { it > 0 }?.let { to.setLastModified(it) }
        }
        return n.takeIf { people != null }
    }

    private val BY = Regex("\\.state\\.by(\\d+)(?=\\.|$)")
    private val DAY = Regex("^(\\d+)\\.p(\\d+)(\\.\\w+)$")
    private val FOR = Regex("^for(\\d+)$")

    /** A save's place with each person's number changed by [now]: "Game.state.by2.png", "Earlier/Game/170….p2.srm", "PSP/for2/…". */
    internal fun renumbered(parts: List<String>, now: (Int) -> Int): List<String> {
        val last = parts.last()
        val name = if (parts.size == 4 && parts[1] == RetroVault.FOLDER) DAY.find(last)?.let { m -> "${m.groupValues[1]}.p${now(m.groupValues[2].toInt())}${m.groupValues[3]}" } ?: last
        else if (parts.size == 2) BY.find(last)?.let { m -> last.replaceRange(m.range, ".state.by${now(m.groupValues[1].toInt())}") } ?: last else last
        val own = parts.getOrNull(1)?.takeIf { parts.size > 2 }?.let { FOR.find(it) }
        return parts.dropLast(1).mapIndexed { i, p -> if (i == 1 && own != null) "for${now(own.groupValues[1].toInt())}" else p } + name
    }
}
