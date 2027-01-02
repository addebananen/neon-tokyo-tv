package com.lumera.app.os

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.storage.StorageManager
import android.os.storage.StorageVolume
import android.provider.DocumentsContract
import android.util.Log
import java.io.BufferedInputStream
import java.io.InputStream
import java.util.concurrent.TimeUnit

/**
 * Neon Tokyo OS: games from a USB stick, the other easy way in beside the page of "Add games".
 * The stick is walked for what looks like a game (by ending, else by its first bytes, as the
 * page's files are) and each is kept by [GameDrop.keep] into its console's folder, so the library,
 * RetroArch and the box art treat them as sent ones. Games already in Games (the same name and
 * size) are passed over, so the same stick can come back with new ones.
 *
 * The stick is opened with Android's own "Allow access" screen once per stick. Where the box has
 * no such screen, the stick is read as root instead: one call to list it and one to read the
 * games, so Magisk asks (Adrian answers) once and does not toast for every file.
 */
object GameUsb {
    private const val TAG = "GameUsb"
    private const val NOT_READ = "Couldn't be read"

    /** CI: a stick stand-in (the emulator has no USB). */
    @Volatile var demo = false

    /** The most games taken from one stick in a go, and how deep its folders are looked into. */
    const val MOST = 2000
    const val DEEP = 6

    data class Stick(val label: String, val uuid: String?, val volume: StorageVolume?)

    /** The USB sticks (and SD cards) in the box now. */
    fun sticks(context: Context): List<Stick> {
        if (demo) return listOf(Stick("SanDisk 64 GB", "DEMO-0001", null))
        val manager = context.getSystemService(StorageManager::class.java) ?: return emptyList()
        return runCatching {
            manager.storageVolumes
                .filter { it.isRemovable && it.state == Environment.MEDIA_MOUNTED }
                .map { v -> Stick(v.getDescription(context)?.takeIf { it.isNotBlank() } ?: "USB stick", v.uuid, v) }
        }.getOrDefault(emptyList())
    }

    /** A file on a stick that looks like a game: its name, its size and where it is. */
    data class Found(val name: String, val bytes: Long, val uri: Uri? = null, val path: String? = null)

    // ── What is looked at ──

    private val SKIPPED = setOf(
        "android", "lost.dir", "system volume information", "\$recycle.bin", "recycler",
        "dcim", "music", "movies", "pictures", "podcasts", "ringtones", "alarms", "notifications"
    )

    /** A folder a phone, a camera or a computer keeps for itself: never games. */
    fun skipFolder(name: String): Boolean = name.startsWith(".") || name.lowercase() in SKIPPED

    /** Whether [name] may be a game or a console's start-up file, by its name alone. */
    fun wanted(name: String): Boolean {
        // (a Mac leaves "._Game.sfc" beside every file it copies: not games)
        if (name.startsWith(".")) return false
        val ending = name.substringAfterLast('.', "").lowercase()
        return ending in GameDrop.ENDINGS || GameDrop.kindOf(name) == GameDrop.BIOS
    }

    // ── Android's "Allow access", once per stick ──

    /** Android's screen that lets this app into the whole stick, or null where the box has none. */
    fun askIntent(context: Context, stick: Stick): Intent? {
        if (Build.VERSION.SDK_INT < 29) return null
        val volume = stick.volume ?: return null
        val intent = runCatching { volume.createOpenDocumentTreeIntent() }.getOrNull() ?: return null
        return intent.takeIf { it.resolveActivity(context.packageManager) != null }
    }

    /** The stick's folder tree this app was let into before, if it was. */
    fun granted(context: Context, stick: Stick): Uri? {
        val uuid = stick.uuid ?: return null
        return runCatching {
            context.contentResolver.persistedUriPermissions.firstOrNull { p ->
                p.isReadPermission && treeVolume(p.uri).equals(uuid, ignoreCase = true)
            }?.uri
        }.getOrNull()
    }

    /** Keeps the way in to a stick let in just now, for the next time it is plugged in. */
    fun keepGrant(context: Context, tree: Uri) {
        runCatching { context.contentResolver.takePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            .onFailure { Log.w(TAG, "keep grant: ${it.message}") }
    }

    /** "1234-ABCD" of a tree's "1234-ABCD:Games". */
    internal fun treeVolume(tree: Uri): String? =
        runCatching { DocumentsContract.getTreeDocumentId(tree).substringBefore(':') }.getOrNull()

    /** The games on a stick let in as [tree], folder by folder. Never on the main thread. */
    fun scan(context: Context, tree: Uri): List<Found> {
        val out = ArrayList<Found>()
        val resolver = context.contentResolver
        val top = runCatching { DocumentsContract.getTreeDocumentId(tree) }.getOrNull() ?: return out
        val columns = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE
        )
        val folders = ArrayDeque<Pair<String, Int>>().apply { add(top to 0) }
        var looked = 0
        while (folders.isNotEmpty() && out.size < MOST && looked < 40_000) {
            val (id, depth) = folders.removeFirst()
            runCatching {
                resolver.query(DocumentsContract.buildChildDocumentsUriUsingTree(tree, id), columns, null, null, null)?.use { c ->
                    while (c.moveToNext() && out.size < MOST) {
                        looked++
                        val child = c.getString(0) ?: continue
                        val name = c.getString(1) ?: continue
                        if (c.getString(2) == DocumentsContract.Document.MIME_TYPE_DIR) {
                            if (depth < DEEP && !skipFolder(name)) folders.add(child to depth + 1)
                        } else if (wanted(name)) {
                            // (the stick's own path, "roms/snes/Mario.7z", in the document's id: a .7z's folder says its console)
                            out += Found(name, c.getLong(3), uri = DocumentsContract.buildDocumentUriUsingTree(tree, child), path = child.substringAfter(':', "").ifBlank { null })
                        }
                    }
                }
            }.onFailure { Log.w(TAG, "scan: ${it.message}") }
        }
        Log.i(TAG, "scan: ${out.size} found")
        return out
    }

    // ── As root, where the box has no "Allow access" screen ──

    /** The games on every stick, listed as root in one call. Null without root. */
    fun scanAsRoot(): List<Found>? {
        val list = listScript("/mnt/media_rw")
        // (in the box's own mount space, where the sticks are: root in the app's own may see an
        // empty /mnt/media_rw, Magisk's default; function critic 7)
        val text = RootShell.run(inGlobal(list) + "; echo end", timeoutMs = 120_000) ?: return null
        return parseRootList(text).also { Log.i(TAG, "scan as root: ${it.size} found") }
    }

    /**
     * The shell's list of what may be games on every stick in [root], "size|path" a line. Only the
     * folders and endings that count, and their sizes asked for many at a time: one process for
     * every file on a disk of photos took longer than the box waited, and it "couldn't open it"
     * (the speed critic, round 17).
     */
    internal fun listScript(root: String): String {
        val skipped = (listOf(".*") + SKIPPED).joinToString(" -o ") { "-iname '$it'" }
        val games = (GameDrop.ENDINGS + "rom").distinct().joinToString(" -o ") { "-iname '*.$it'" }
        return "for d in $root/*; do [ -d \"\$d\" ] && " +
            "find \"\$d\" -maxdepth ${DEEP + 1} \\( $skipped \\) -prune -o -type f \\( $games \\) -exec stat -c '%s|%n' {} + 2>/dev/null; done"
    }

    /** [script] run in the box's own mount space where root can step into it, else where it is. */
    internal fun inGlobal(script: String): String = "${IN_GLOBAL}l=${RootShell.quote(script)}; if [ -n \"\$g\" ]; then nsenter -t 1 -m -- sh -c \"\$l\"; else sh -c \"\$l\"; fi"

    /** Sets g when root can step into the box's own mount space (init's), else leaves it empty. */
    private const val IN_GLOBAL = "g=; nsenter -t 1 -m -- true 2>/dev/null && g=1; "

    /** "size|/mnt/media_rw/<stick>/path" lines, as [scanAsRoot]'s script writes them. */
    internal fun parseRootList(text: String): List<Found> = text.lineSequence().mapNotNull { line ->
        val bar = line.indexOf('|')
        if (bar <= 0) return@mapNotNull null
        val size = line.substring(0, bar).trim().toLongOrNull() ?: return@mapNotNull null
        val path = line.substring(bar + 1).trimEnd('\r')
        val parts = path.removePrefix("/mnt/media_rw/").split('/')
        if (parts.size < 2) return@mapNotNull null
        // (the folders between the stick and the file: a phone's or a hidden one isn't games)
        if (parts.subList(1, parts.size - 1).any { skipFolder(it) }) return@mapNotNull null
        val name = parts.last()
        if (wanted(name)) Found(name, size, path = path) else null
    }.take(MOST).toList()

    // ── Keeping them ──

    /**
     * Keeps [found] one at a time, as the page's games are kept; [changed] hears the rows to show
     * (on this thread), one for each game as soon as it is told what it is. Games already in
     * Games are passed over, and files that turn out not to be games are left out of the rows.
     * Returns how many were kept, and how many were already here. Never on the main thread.
     */
    fun import(context: Context, found: List<Found>, changed: (List<GameDropServer.Arrival>) -> Unit): Pair<Int, Int> {
        val have = GameDrop.list(context).map { it.name.lowercase() to it.bytes }.toSet()
        val todo = found.filter { (GameDrop.safeName(it.name).lowercase() to it.bytes) !in have }
        val already = found.size - todo.size
        val rows = ArrayList<GameDropServer.Arrival>()
        var kept = 0
        fun one(f: Found, input: InputStream) {
            var at = -1
            var problem: String? = null
            fun row(change: (GameDropServer.Arrival) -> GameDropServer.Arrival) {
                if (at < 0) { rows += GameDropServer.Arrival(GameDrop.safeName(f.name), f.bytes); at = rows.size - 1 }
                rows[at] = change(rows[at])
                changed(rows.toList())
            }
            val k = runCatching {
                GameDrop.keep(context, f.name, f.bytes, input, progress = { got -> row { it.copy(got = got) } }, why = { problem = it },
                    console = ConsoleFolders.folderIn(f.path))
            }.getOrElse { e -> Log.w(TAG, "read ${f.name}: ${e.message}"); problem = NOT_READ; null }
            if (k != null) {
                kept++
                row { it.copy(got = f.bytes, console = k.kind.folder, done = true) }
            } else if (problem != null && problem != GameDrop.NOT_A_GAME) {
                row { it.copy(problem = problem) }
            }
        }
        val byRoot = todo.filter { it.uri == null && it.path != null }
        todo.filter { it.uri != null }.forEach { f ->
            runCatching { context.contentResolver.openInputStream(f.uri!!)?.use { one(f, it) } }
                .onFailure { Log.w(TAG, "read ${f.name}: ${it.message}") }
        }
        if (byRoot.isNotEmpty()) readAsRoot(byRoot) { f, body -> one(f, body) }
        Log.i(TAG, "import: $kept kept, $already already in Games, ${todo.size - kept} left")
        return kept to already
    }

    /**
     * Reads [files] as root, all in one call for as long as each comes whole. One that stops half
     * way (a bad spot on the stick) leaves the stream out of step: what is left is asked for in a
     * call of its own, where before the bytes of the next games filled up the broken one, and it
     * was kept as whole (the speed critic, round 18).
     */
    private fun readAsRoot(files: List<Found>, each: (Found, InputStream) -> Unit) {
        if (!RootShell.possible) return
        var from = 0
        while (from < files.size) {
            val through = readOnce(files.subList(from, files.size), each)
            if (through == 0) return
            from += through
            if (from < files.size) Log.i(TAG, "${files[from - 1].name} stopped half way: ${files.size - from} more asked for again")
        }
    }

    /** One call's worth of [readAsRoot]: each as its size on a line, its bytes, then a mark; how many it got through. */
    private fun readOnce(files: List<Found>, each: (Found, InputStream) -> Unit): Int {
        val mark = "\n" + java.util.UUID.randomUUID() + "\n"
        val p = runCatching { ProcessBuilder("su").start() }.getOrNull() ?: return 0
        Thread {
            runCatching {
                p.outputStream.bufferedWriter().use { w ->
                    // (the rest read in the box's own mount space, where the sticks are)
                    w.write("command -v nsenter >/dev/null && nsenter -t 1 -m -- true 2>/dev/null && exec nsenter -t 1 -m -- sh\n")
                    files.forEach { f ->
                        val q = RootShell.quote(f.path!!)
                        w.write("s=\$(stat -c %s $q 2>/dev/null) || s=0; echo \"\$s\"; [ \"\$s\" -gt 0 ] && cat $q 2>/dev/null; echo; echo ${mark.trim()}\n")
                    }
                    w.write("exit\n")
                }
            }
        }.apply { isDaemon = true; start() }
        var i = 0
        val whole = runCatching {
            frames(BufferedInputStream(p.inputStream, 256 * 1024), mark) { size, body ->
                val f = files.getOrNull(i++) ?: return@frames
                if (size > 0) each(f.copy(bytes = size), body)
            }
        }.onFailure { Log.w(TAG, "read as root: ${it.message}") }.isSuccess
        // (out of step, the rest of it is of no use: ended, not waited out)
        runCatching { if (!whole || !p.waitFor(5, TimeUnit.SECONDS)) p.destroy() }
        return i
    }

    /**
     * The frames of a stream written as "size\n", that many bytes and [mark], one after another:
     * [each] gets every one's body, and whatever it leaves unread is passed over before the next.
     * A body that ended early has no [mark] where it should be: reading its last bytes throws, and
     * so does this, for nothing after it can be told apart.
     */
    internal fun frames(input: InputStream, mark: String, each: (Long, InputStream) -> Unit) {
        while (true) {
            val line = readLine(input) ?: return
            val size = line.trim().toLongOrNull() ?: return
            val body = Bounded(input, size, mark.toByteArray())
            each(size, body)
            body.drain()
            if (body.broken) throw java.io.IOException("the file ended early")
        }
    }

    private fun readLine(input: InputStream): String? {
        val sb = StringBuilder()
        while (true) {
            val b = input.read()
            if (b < 0) return if (sb.isEmpty()) null else sb.toString()
            if (b == '\n'.code) return sb.toString()
            sb.append(b.toChar())
            if (sb.length > 40) return null
        }
    }

    /**
     * [left] bytes of [input] and no more, with [mark] right after them; closing it leaves [input]
     * open for the next file. Without the mark there the bytes were not all this file's: reading
     * the last of them throws, and it is [broken] from then on.
     */
    internal class Bounded(private val input: InputStream, private var left: Long, private val mark: ByteArray) : InputStream() {
        var broken = false
            private set
        private var checked = false

        override fun read(): Int {
            val one = ByteArray(1)
            return if (read(one, 0, 1) < 1) -1 else one[0].toInt() and 0xff
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (broken) throw java.io.IOException("the file ended early")
            if (left <= 0) { check(); return -1 }
            val n = input.read(b, off, minOf(len.toLong(), left).toInt())
            if (n > 0) left -= n
            if (n < 0 || left == 0L) check(ended = n < 0)
            return n
        }

        private fun check(ended: Boolean = false) {
            if (checked) return
            checked = true
            if (!ended && mark.all { it.toInt() and 0xff == input.read() }) return
            broken = true
            throw java.io.IOException("the file ended early")
        }

        /** What nobody read is passed over, the mark too. */
        fun drain() {
            if (broken) return
            val buffer = ByteArray(64 * 1024)
            runCatching { while (read(buffer, 0, buffer.size) >= 0) Unit }
        }

        override fun close() {}
    }
}
