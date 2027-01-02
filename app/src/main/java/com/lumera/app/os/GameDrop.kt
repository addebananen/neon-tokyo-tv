package com.lumera.app.os

import android.content.ContentValues
import android.content.Context
import android.os.Environment
import android.os.StatFs
import android.provider.MediaStore
import android.util.Log
import java.io.InputStream
import java.io.OutputStream

/**
 * Neon Tokyo OS: games sent to the box from a phone or a computer (the Games tab's "Add games"
 * page). Each file is told apart by what it is (its ending, and where that says too little, its
 * first bytes: a zip's first file, a disc's own name for its system) and kept in the box's shared
 * Download folder under "Neon Tokyo Games/<console>", where RetroArch (which has the box's
 * all-files access) can open it and the library lists it at once, its box art fetched from
 * libretro's own thumbnails by its name. A console's start-up files (a PlayStation's BIOS) go in
 * "Neon Tokyo Games/BIOS", which the OS's RetroArch settings name as its system folder.
 *
 * Kept with the OS app's own MediaStore entries: no storage permission is asked for.
 */
object GameDrop {
    private const val TAG = "GameDrop"
    const val ROOT = "Neon Tokyo Games"
    const val STORAGE = "/storage/emulated/0"
    /** Where the games go, as the box's files app and RetroArch see it. */
    const val ROOT_PATH = "$STORAGE/Download/$ROOT"
    const val BIOS_FOLDER = "BIOS"
    /** The largest file taken: a Wii disc's two layers, kept whole. */
    const val MOST_BYTES = 9L * 1024 * 1024 * 1024
    /** What [keep] says of a file it can't tell as any game (a USB stick's other files are left out on it). */
    const val NOT_A_GAME = "Not a game this box plays"
    /** What [keep] says of a .7z sent with no console said (the phone's page then asks which). */
    const val SAY_CONSOLE = "Which console is it for?"
    /** What [keep] says of a file cut off on its way (the phone's page then sends the rest). */
    const val STOPPED = "The file stopped arriving"
    /** What [keep] says when told to go on with a file it kept no part of (the page sends it whole). */
    const val PART_GONE = "The part that came before is gone"

    /** A kind of game: the folder it is kept in, and RetroArch's name for its console (its playlists' and art's). */
    data class Kind(val folder: String, val db: String)

    private val NES = Kind("NES", "Nintendo - Nintendo Entertainment System")
    private val FDS = Kind("Famicom Disk", "Nintendo - Family Computer Disk System")
    private val SNES = Kind("SNES", "Nintendo - Super Nintendo Entertainment System")
    private val N64 = Kind("N64", "Nintendo - Nintendo 64")
    private val GB = Kind("Game Boy", "Nintendo - Game Boy")
    private val GBC = Kind("Game Boy Color", "Nintendo - Game Boy Color")
    private val GBA = Kind("GBA", "Nintendo - Game Boy Advance")
    private val NDS = Kind("DS", "Nintendo - Nintendo DS")
    private val VB = Kind("Virtual Boy", "Nintendo - Virtual Boy")
    private val GC = Kind("GameCube", "Nintendo - GameCube")
    private val WII = Kind("Wii", "Nintendo - Wii")
    private val MD = Kind("Mega Drive", "Sega - Mega Drive - Genesis")
    private val SMS = Kind("Master System", "Sega - Master System - Mark III")
    private val GG = Kind("Game Gear", "Sega - Game Gear")
    private val S32X = Kind("32X", "Sega - 32X")
    private val MCD = Kind("Mega-CD", "Sega - Mega-CD - Sega CD")
    private val SATURN = Kind("Saturn", "Sega - Saturn")
    private val DC = Kind("Dreamcast", "Sega - Dreamcast")
    private val PS1 = Kind("PlayStation", "Sony - PlayStation")
    private val PSP = Kind("PSP", "Sony - PlayStation Portable")
    private val PCE = Kind("PC Engine", "NEC - PC Engine - TurboGrafx 16")
    private val NGP = Kind("Neo Geo Pocket", "SNK - Neo Geo Pocket Color")
    private val A2600 = Kind("Atari 2600", "Atari - 2600")
    private val A7800 = Kind("Atari 7800", "Atari - 7800")
    private val LYNX = Kind("Lynx", "Atari - Lynx")
    // (its player is fetched by the box, so its games can be sent too; function critic 3)
    private val WS = Kind("WonderSwan", "Bandai - WonderSwan")
    private val WSC = Kind("WonderSwan Color", "Bandai - WonderSwan Color")
    private val ARCADE = Kind("Arcade", "FBNeo - Arcade Games")
    val BIOS = Kind(BIOS_FOLDER, "")

    /** Every kind, by folder: what the library reads the folders back as. */
    val KINDS: List<Kind> = listOf(NES, FDS, SNES, N64, GB, GBC, GBA, NDS, VB, GC, WII, MD, SMS, GG, S32X, MCD, SATURN, DC, PS1, PSP, PCE, NGP, A2600, A7800, LYNX, WS, WSC, ARCADE)

    /** The folder of the games of the console called [short] in the library ("GB Color"). */
    fun folderOf(short: String): String? = KINDS.firstOrNull { RetroLibrary.consoleOf(it.db).short == short }?.folder
    /** The library's console of the games in [folder]. */
    fun consoleOf(folder: String): RetroLibrary.Console? = kindOfFolder(folder)?.let { RetroLibrary.consoleOf(it.db) }
    /** The folder a file's ending alone says, before any of it has come. */
    fun byEnding(name: String): String? = BY_ENDING[name.substringAfterLast('.', "").lowercase()]?.folder

    fun kindOfFolder(folder: String): Kind? = KINDS.firstOrNull { it.folder.equals(folder, ignoreCase = true) }

    private val BY_ENDING: Map<String, Kind> = mapOf(
        "nes" to NES, "unf" to NES, "unif" to NES, "fds" to FDS,
        "sfc" to SNES, "smc" to SNES, "swc" to SNES, "fig" to SNES,
        "n64" to N64, "z64" to N64, "v64" to N64,
        "gb" to GB, "gbc" to GBC, "gba" to GBA, "nds" to NDS, "vb" to VB,
        "gcm" to GC, "wbfs" to WII,
        "md" to MD, "gen" to MD, "smd" to MD, "sms" to SMS, "gg" to GG, "32x" to S32X,
        "pbp" to PS1, "ccd" to PS1,
        "gdi" to DC, "cdi" to DC,
        "cso" to PSP,
        "pce" to PCE, "ngp" to NGP, "ngc" to NGP,
        "a26" to A2600, "a78" to A7800, "lnx" to LYNX,
        "ws" to WS, "wsc" to WSC
    )

    /** Endings that say a disc, a dump or an archive, read further by their first bytes. */
    private val LOOKED_AT = setOf("iso", "bin", "img", "cue", "chd", "m3u", "raw", "zip", "rvz", "wia", "gcz", "ciso", "wad")

    /** The consoles whose games come on discs a file's ending doesn't tell apart (.cue, .chd, .m3u). */
    private val ON_DISC = setOf(PS1, PSP, MCD, SATURN, DC, PCE)

    /** A console's start-up files by name, as RetroArch's cores look for them. */
    private val BIOS_NAMES = Regex(
        """^(scph\d+[a-z]?|psxonpsp660|ps1_rom|gba_bios|gb_bios|gbc_bios|sgb_bios|disksys|bios7|bios9|firmware|syscard\d|neogeo|bios_cd_[eju]|dc_boot|dc_flash|sega_101|mpr-\d+|7800 bios.*)\.(bin|rom|zip)$""",
        RegexOption.IGNORE_CASE
    )

    /**
     * A console's start-up file by what it is for ("scph5501.bin" is "PlayStation BIOS (SCPH-5501)"),
     * or null for a name that isn't one.
     */
    fun biosName(file: String): String? {
        val base = file.substringAfterLast('/').substringBeforeLast('.')
        val b = base.lowercase()
        return when {
            b.startsWith("scph") -> "PlayStation BIOS (${base.uppercase().replace("SCPH", "SCPH-")})"
            b == "psxonpsp660" || b == "ps1_rom" -> "PlayStation BIOS"
            b == "gba_bios" -> "Game Boy Advance BIOS"
            b == "gb_bios" -> "Game Boy BIOS"
            b == "gbc_bios" -> "Game Boy Color BIOS"
            b == "sgb_bios" -> "Super Game Boy BIOS"
            b == "disksys" -> "Famicom Disk System BIOS"
            b == "bios7" || b == "bios9" || b == "firmware" -> "Nintendo DS BIOS (${base})"
            b.startsWith("syscard") -> "PC Engine CD BIOS"
            b == "neogeo" -> "Neo Geo BIOS"
            b.startsWith("bios_cd_") -> "Mega-CD BIOS"
            b == "dc_boot" || b == "dc_flash" -> "Dreamcast BIOS"
            b == "sega_101" || b.startsWith("mpr-") -> "Saturn BIOS"
            b.startsWith("7800 bios") -> "Atari 7800 BIOS"
            else -> null
        }
    }

    /** The endings a game's page may send, for its picker (and what this box can play of them). */
    val ENDINGS: List<String> = (BY_ENDING.keys + LOOKED_AT + PackedGames.ENDING).sorted()

    /**
     * What [name] is, by its ending, else by [head] (its first 64 KB or so): a zip's first file, a
     * disc's system name, a raw CD sector, a Mega Drive's "SEGA". Null for a file the box can't play.
     * [console]: the one said for it, by the folder it came in or on the page ("Saturn"): it wins
     * where the file itself doesn't tell (a .cue, .chd or .m3u is any disc console's, a .bin nearly
     * anyone's: each was taken for a PlayStation's or a Mega Drive's; function critic 14).
     */
    fun kindOf(name: String, head: ByteArray? = null, console: String? = null): Kind? {
        val base = name.substringAfterLast('/').substringAfterLast('\\')
        if (BIOS_NAMES.matches(base)) return BIOS
        val ending = base.substringAfterLast('.', "").lowercase()
        BY_ENDING[ending]?.let { return it }
        if (ending !in LOOKED_AT) return null
        val h = head ?: ByteArray(0)
        val said = ConsoleFolders.folderFor(console)?.let { kindOfFolder(it) }
        val disc = said?.takeIf { it in ON_DISC }
        return when (ending) {
            "zip" -> {
                // A zip's first file names what it holds; a zip of chips is an arcade board
                val inner = zipFirstName(h) ?: return ARCADE
                val innerEnding = inner.substringAfterLast('.', "").lowercase()
                BY_ENDING[innerEnding] ?: if (innerEnding in setOf("iso", "bin", "cue", "img")) said ?: PS1 else ARCADE
            }
            "iso" -> when {
                ascii(h, 0x8008, 8) == "PSP GAME" -> PSP
                u32be(h, 0x1C) == GC_DISC -> GC
                u32be(h, 0x18) == WII_DISC -> WII
                ascii(h, 0, 14) == "SEGADISCSYSTEM" -> MCD
                ascii(h, 0, 15) == "SEGA SEGASATURN" -> SATURN
                else -> disc ?: PS1
            }
            // Dolphin's own packed discs say which console in their header: RVZ and WIA after the
            // file's head (1 a GameCube's, 2 a Wii's), GCZ in its second word
            "rvz", "wia" -> if (u32be(h, 0x48) == 2L) WII else GC
            "gcz" -> if (u32le(h, 4) == 1L) WII else GC
            // (a CISO's disc starts after its 32 KB map)
            "ciso" -> if (u32be(h, 0x8018) == WII_DISC) WII else GC
            // (a WiiWare title's package: its header is 0x20 long and says "Is" or "ib"; Doom's
            // WADs are not for here)
            "wad" -> if (u32be(h, 0) == 0x20L && ascii(h, 4, 2) in setOf("Is", "ib", "Bk")) WII else null
            "bin" -> when {
                isRawCdSector(h) -> disc ?: PS1
                // (a disc's audio track has no data header to tell it by: its name does, so it
                // stays with its .cue rather than becoming a Mega Drive game of its own; function critic 5)
                DISC_PART.containsMatchIn(name) -> disc ?: PS1
                // (a Dreamcast disc's tracks, as its .gdi names them)
                GDI_TRACK.matches(base) -> disc ?: DC
                said != null -> said
                ascii(h, 0x100, 4) == "SEGA" -> MD
                // (a cartridge dump with no header said: the Mega Drive's, where .bin is most common)
                else -> MD
            }
            "cue", "chd", "img", "m3u" -> disc ?: PS1
            "raw" -> if (GDI_TRACK.matches(base)) disc ?: DC else disc
            else -> null
        }
    }

    /** A disc's track or disc number in its name ("(Track 2)", "(Disc 1)"). */
    private val DISC_PART = Regex("""\((Track|Disc|CD)\s*\d+\)""", RegexOption.IGNORE_CASE)

    /** A Dreamcast disc's track by its name ("track03.bin"). */
    private val GDI_TRACK = Regex("""track\d+\.(bin|raw|iso)""", RegexOption.IGNORE_CASE)

    /** Whether [name] is a disc's code rather than a title ("GALE01.rvz", "RMCP01.wbfs"). */
    fun idName(name: String): Boolean = Regex("^[A-Z0-9]{4,6}$").matches(name.substringBeforeLast('.').trim())

    /**
     * A GameCube or Wii disc's code and its title, from the disc's own header in its first bytes
     * [h] (where it sits for each of Dolphin's file kinds: at the start of a plain image, after a
     * WBFS's or a CISO's own head, in RVZ's and WIA's copy of it); null where the header isn't
     * there or its title isn't plain letters (a Japanese one is in its own lettering).
     */
    fun discTitle(name: String, h: ByteArray): Pair<String, String>? {
        val at = when (name.substringAfterLast('.', "").lowercase()) {
            "iso", "gcm" -> 0
            "rvz", "wia" -> 0x58
            "wbfs" -> 0x200
            "ciso" -> 0x8000
            else -> return null
        }
        if (u32be(h, at + 0x1C) != GC_DISC && u32be(h, at + 0x18) != WII_DISC) return null
        val id = ascii(h, at, 6)?.takeIf { it.all { c -> c.isLetterOrDigit() } } ?: return null
        val from = at + 0x20
        if (h.size <= from) return null
        val end = (from until minOf(h.size, from + 0x60)).firstOrNull { h[it] == 0.toByte() } ?: minOf(h.size, from + 0x60)
        val bytes = h.copyOfRange(from, end)
        if (bytes.any { it < 0x20 || it > 0x7E }) return null
        val title = String(bytes, Charsets.US_ASCII).trim()
        return if (title.isBlank()) null else id to title
    }

    /** The word every GameCube disc carries at 0x1C, and every Wii disc at 0x18. */
    private const val GC_DISC = 0xC2339F3DL
    private const val WII_DISC = 0x5D1C9EA3L

    private fun u32le(h: ByteArray, at: Int): Long? =
        if (h.size >= at + 4) (h[at].toLong() and 0xFF) or ((h[at + 1].toLong() and 0xFF) shl 8) or
            ((h[at + 2].toLong() and 0xFF) shl 16) or ((h[at + 3].toLong() and 0xFF) shl 24) else null

    private fun ascii(h: ByteArray, at: Int, n: Int): String? =
        if (h.size >= at + n) String(h, at, n, Charsets.US_ASCII) else null

    private fun u32be(h: ByteArray, at: Int): Long? =
        if (h.size >= at + 4) ((h[at].toLong() and 0xFF) shl 24) or ((h[at + 1].toLong() and 0xFF) shl 16) or
            ((h[at + 2].toLong() and 0xFF) shl 8) or (h[at + 3].toLong() and 0xFF) else null

    /** A raw CD image starts with a sector's sync: 00, ten FF, 00. */
    private fun isRawCdSector(h: ByteArray): Boolean {
        if (h.size < 12) return false
        if (h[0] != 0.toByte() || h[11] != 0.toByte()) return false
        return (1..10).all { h[it] == 0xFF.toByte() }
    }

    /** The first file's name in a zip, from its local header ("PK\u0003\u0004"). */
    fun zipFirstName(h: ByteArray): String? {
        if (h.size < 30 || h[0] != 'P'.code.toByte() || h[1] != 'K'.code.toByte() || h[2] != 3.toByte() || h[3] != 4.toByte()) return null
        val len = (h[26].toInt() and 0xFF) or ((h[27].toInt() and 0xFF) shl 8)
        if (len <= 0 || h.size < 30 + len) return null
        return String(h, 30, len, Charsets.UTF_8)
    }

    /** A name safe to keep: no folders, nothing the box's storage refuses. */
    fun safeName(name: String): String =
        name.substringAfterLast('/').substringAfterLast('\\')
            .map { if (it < ' ' || it in "\"*:<>?|") '_' else it }.joinToString("")
            .trim().trimStart('.').take(180).ifBlank { "game" }

    /** Room left in the box's shared storage, in bytes. */
    fun room(): Long = runCatching { StatFs(Environment.getExternalStorageDirectory().path).availableBytes }.getOrDefault(0L)

    /** A game kept: its name, its kind and where RetroArch opens it. */
    data class Kept(val name: String, val kind: Kind, val path: String, val bytes: Long, val at: Long)

    /**
     * Keeps a game arriving on [input] ([total] bytes, [name] as sent): its first bytes are read
     * to tell what it is, then the whole file is written into its console's folder. [progress] is
     * told the bytes so far. Null with [why] said, for a file the box can't play or has no room for.
     */
    fun keep(
        context: Context,
        name: String,
        total: Long,
        input: InputStream,
        progress: (Long) -> Unit,
        why: (String) -> Unit,
        resumable: Boolean = false,
        from: Long = 0L,
        /** The console said for a file the box can't look into (a .7z): by its folder or the player's choice. */
        console: String? = null
    ): Kept? {
        val clean = safeName(name)
        if (total <= 0L) { why("Nothing arrived"); return null }
        if (total > MOST_BYTES) { why("Over 9 GB, too big for the games here"); return null }
        if (from > 0L) return goOn(context, clean, total, from, input, progress, why)
        if (room() < total + 200L * 1024 * 1024) { why("Not enough room on the box"); return null }
        // The first bytes, to tell a disc or a zip by
        val head = ByteArray(minOf(total, 64L * 1024).toInt())
        var got = 0
        while (got < head.size) {
            val n = input.read(head, got, head.size - got)
            if (n < 0) break
            got += n
        }
        if (got < head.size) { why("The file stopped arriving"); return null }
        val kind = kindOf(clean, head, console) ?: if (PackedGames.packed(clean) && PackedGames.isSevenZip(head)) {
            // (a .7z: kept as it is for RetroArch to open, in the console said for it; function critic 8)
            val folder = ConsoleFolders.folderFor(console)
            when {
                folder == null -> { why(SAY_CONSOLE); return null }
                !PackedGames.playsPacked(folder) -> { why("A $folder game can't be played packed: unpack the .7z and send what's in it"); return null }
                else -> kindOfFolder(folder) ?: run { why(NOT_A_GAME); return null }
            }
        } else run { why(NOT_A_GAME); return null }
        val resolver = context.contentResolver
        val relative = "${Environment.DIRECTORY_DOWNLOADS}/$ROOT/${kind.folder}/"
        // (one of the same name sent again takes the place of a part of it kept; the whole one from
        // before goes first once this is in, [finish]: a phone that left the Wi-Fi half way took
        // the game with it)
        forgetPart(context, clean)
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, clean)
            put(MediaStore.Downloads.RELATIVE_PATH, relative)
            put(MediaStore.Downloads.MIME_TYPE, "application/octet-stream")
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val uri = runCatching { resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) }.getOrNull()
            ?: run { why("The box couldn't make room for it"); return null }
        // (its whole size noted as it starts, so a part cut off, even by the box itself stopping,
        // is known again when the phone sends the file a second time)
        if (resumable) parts(context).edit().putLong(partKey(kind.folder, clean), total).apply()
        val copy = Copy(got.toLong())
        val ok = runCatching {
            resolver.openOutputStream(uri)?.use { out: OutputStream ->
                out.write(head, 0, got)
                progress(copy.written)
                copy.rest(input, out, total, progress)
            } ?: error("no stream")
            copy.written == total
        }.getOrElse { e -> Log.w(TAG, "keep $clean: ${e.message}"); false }
        if (!ok) {
            if (resumable && DropResume.worthKeeping(copy.written, total, copy.cutOff)) {
                Log.i(TAG, "kept ${copy.written / 1024} KB of $clean to go on from")
            } else {
                runCatching { resolver.delete(uri, null, null) }
                parts(context).edit().remove(partKey(kind.folder, clean)).apply()
            }
            why(STOPPED)
            return null
        }
        return finish(context, uri, clean, kind, total, head, progress)
    }

    /** A file's bytes copied from the network: how many are in, and whether the network let them down (not the box). */
    private class Copy(var written: Long) {
        var cutOff = false

        fun rest(input: InputStream, out: OutputStream, total: Long, progress: (Long) -> Unit) {
            val buffer = ByteArray(256 * 1024)
            var last = written
            while (written < total) {
                val n = try {
                    input.read(buffer, 0, minOf(buffer.size.toLong(), total - written).toInt())
                } catch (e: java.io.IOException) {
                    cutOff = true
                    throw e
                }
                if (n < 0) { cutOff = true; break }
                out.write(buffer, 0, n)
                written += n
                if (written - last >= 1_000_000L) { last = written; progress(written) }
            }
        }
    }

    /**
     * The rest of a file cut off before: [from] on, into the part kept of it. Its first bytes are
     * read back from the part, for the disc's own title.
     */
    private fun goOn(
        context: Context,
        clean: String,
        total: Long,
        from: Long,
        input: InputStream,
        progress: (Long) -> Unit,
        why: (String) -> Unit
    ): Kept? {
        val part = part(context, clean)
        if (part == null || !DropResume.fits(from, total - from, part.total, part.bytes)) {
            Log.i(TAG, "no part of $clean to go on from at ${from / 1024} KB (${part?.bytes?.div(1024)} KB of ${part?.total?.div(1024)} kept)")
            why(PART_GONE)
            return null
        }
        if (room() < total - from + 200L * 1024 * 1024) { why("Not enough room on the box"); return null }
        val resolver = context.contentResolver
        val head = runCatching {
            resolver.openInputStream(part.uri)?.use { s ->
                val h = ByteArray(minOf(from, 64L * 1024).toInt())
                var n = 0
                while (n < h.size) { val r = s.read(h, n, h.size - n); if (r < 0) break; n += r }
                h.copyOf(n)
            }
        }.getOrNull() ?: ByteArray(0)
        Log.i(TAG, "going on with ${part.folder}/$clean from ${from / 1024} KB of ${total / 1024} KB")
        val copy = Copy(from)
        val ok = runCatching {
            val fd = resolver.openFileDescriptor(part.uri, "rw") ?: error("no file")
            android.os.ParcelFileDescriptor.AutoCloseOutputStream(fd).use { out ->
                // (anything past the byte it goes on from, a write the network cut in two, is let go)
                out.channel.truncate(from)
                out.channel.position(from)
                progress(copy.written)
                copy.rest(input, out, total, progress)
            }
            copy.written == total
        }.getOrElse { e -> Log.w(TAG, "go on with $clean: ${e.message}"); false }
        if (!ok) {
            if (!DropResume.worthKeeping(copy.written, total, copy.cutOff)) {
                runCatching { resolver.delete(part.uri, null, null) }
                parts(context).edit().remove(partKey(part.folder, clean)).apply()
            }
            why(STOPPED)
            return null
        }
        return finish(context, part.uri, clean, part.kind, total, head, progress)
    }

    /** A file in whole: no longer pending, no longer a part, and a disc named by its code called by its title. */
    private fun finish(context: Context, uri: android.net.Uri, clean: String, kind: Kind, total: Long, head: ByteArray, progress: (Long) -> Unit): Kept {
        // (one of the same name from before gives it its place now; the name said once more, as
        // Android may have called this one "Mario (1).sfc" while the first was there)
        forget(context, kind.folder, clean, but = uri)
        context.contentResolver.update(uri, ContentValues().apply {
            put(MediaStore.Downloads.IS_PENDING, 0)
            put(MediaStore.Downloads.DISPLAY_NAME, clean)
        }, null, null)
        parts(context).edit().remove(partKey(kind.folder, clean)).apply()
        progress(total)
        val path = "$ROOT_PATH/${kind.folder}/$clean"
        Log.i(TAG, "kept $clean as ${kind.folder} (${total / 1024} KB)")
        // (a GameCube or Wii disc named by its code, "GALE01.rvz", is called by the title its
        // disc carries, so it shows by name and finds its box; function critic 4)
        if ((kind == GC || kind == WII) && idName(clean)) discTitle(clean, head)?.let { (id, title) ->
            Log.i(TAG, "$clean is $id, $title")
            RetroLibrary.nameSent(context, path, title)
        }
        GameSeal.arrived(context, clean)
        return Kept(clean, kind, path, total, System.currentTimeMillis())
    }

    /** Takes away a game of this name in [folder] that was sent before, never [but]. */
    private fun forget(context: Context, folder: String, name: String, but: android.net.Uri) {
        runCatching {
            context.contentResolver.delete(
                MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                "${MediaStore.Downloads.RELATIVE_PATH} = ? AND ${MediaStore.Downloads.DISPLAY_NAME} = ? AND ${MediaStore.Downloads._ID} != ?",
                arrayOf("${Environment.DIRECTORY_DOWNLOADS}/$ROOT/$folder/", name, android.content.ContentUris.parseId(but).toString())
            )
        }
    }

    /** A part kept of a file cut off: where it is, its console, the whole file's size and the bytes in. */
    private data class Part(val uri: android.net.Uri, val kind: Kind, val folder: String, val total: Long, val bytes: Long)

    private fun parts(context: Context) = context.getSharedPreferences("neon_os_drop", Context.MODE_PRIVATE)

    private fun partKey(folder: String, name: String) = "part:$folder/$name"

    /**
     * The part kept of [clean], if any: a pending file of the OS app's own (Android shows those to
     * no one else, and takes them away itself after a week). Android 11 on, where pending files can
     * be asked for.
     */
    private fun part(context: Context, clean: String): Part? {
        if (android.os.Build.VERSION.SDK_INT < 30) return null
        val args = android.os.Bundle().apply {
            putString(
                android.content.ContentResolver.QUERY_ARG_SQL_SELECTION,
                "${MediaStore.Downloads.RELATIVE_PATH} LIKE ? AND ${MediaStore.Downloads.DISPLAY_NAME} = ? AND ${MediaStore.Downloads.IS_PENDING} = 1"
            )
            putStringArray(android.content.ContentResolver.QUERY_ARG_SQL_SELECTION_ARGS, arrayOf("${Environment.DIRECTORY_DOWNLOADS}/$ROOT/%", clean))
            putInt(MediaStore.QUERY_ARG_MATCH_PENDING, MediaStore.MATCH_INCLUDE)
        }
        return runCatching {
            context.contentResolver.query(
                MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                arrayOf(MediaStore.Downloads._ID, MediaStore.Downloads.RELATIVE_PATH),
                args, null
            )?.use { c ->
                var found: Part? = null
                while (found == null && c.moveToNext()) {
                    val uri = android.content.ContentUris.withAppendedId(MediaStore.Downloads.EXTERNAL_CONTENT_URI, c.getLong(0))
                    val folder = c.getString(1)?.trimEnd('/')?.substringAfterLast('/') ?: continue
                    val kind = (if (folder == BIOS_FOLDER) BIOS else kindOfFolder(folder)) ?: continue
                    val bytes = context.contentResolver.openFileDescriptor(uri, "r")?.use { it.statSize } ?: continue
                    found = Part(uri, kind, folder, parts(context).getLong(partKey(folder, clean), -1L), bytes)
                }
                found
            }
        }.getOrNull()
    }

    /** Where a file of this name and [size] goes on from, when sent again: the bytes kept of it, else 0. */
    fun partFrom(context: Context, name: String, size: Long): Long {
        val p = part(context, safeName(name)) ?: return 0L
        return DropResume.from(size, p.total.takeIf { it > 0L }, p.bytes)
    }

    /** Takes away a part kept of this name (the file sent again from its start). */
    private fun forgetPart(context: Context, clean: String) {
        val p = part(context, clean) ?: return
        runCatching { context.contentResolver.delete(p.uri, null, null) }
        parts(context).edit().remove(partKey(p.folder, clean)).apply()
    }

    /** Every game sent to the box, newest first (the OS app's own files: no permission needed). */
    fun list(context: Context): List<Kept> {
        val out = ArrayList<Kept>()
        runCatching {
            context.contentResolver.query(
                MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                arrayOf(MediaStore.Downloads.DISPLAY_NAME, MediaStore.Downloads.RELATIVE_PATH, MediaStore.Downloads.SIZE, MediaStore.Downloads.DATE_ADDED),
                "${MediaStore.Downloads.RELATIVE_PATH} LIKE ?",
                arrayOf("${Environment.DIRECTORY_DOWNLOADS}/$ROOT/%"),
                "${MediaStore.Downloads.DATE_ADDED} DESC"
            )?.use { c ->
                while (c.moveToNext()) {
                    val name = c.getString(0) ?: continue
                    val folder = c.getString(1)?.trimEnd('/')?.substringAfterLast('/') ?: continue
                    val kind = if (folder == BIOS_FOLDER) BIOS else kindOfFolder(folder) ?: continue
                    out += Kept(name, kind, "$ROOT_PATH/$folder/$name", c.getLong(2), c.getLong(3) * 1000L)
                }
            }
        }.onFailure { Log.w(TAG, "list: ${it.message}") }
        return out
    }

    /**
     * Every game in the games' folder: the box's own (as [list]) and, where root works, every other
     * file put there another way (copied from a computer over USB, a file manager, or kept before
     * the OS app was put on again, when Android no longer counts them as the app's own). One root
     * call; a file in a console's folder is that console's, one loose in the folder is told by
     * its ending (function critic 3: the library saw only the files the OS app had added).
     */
    fun listAll(context: Context): List<Kept> {
        val own = list(context)
        if (!RootShell.possible || OsGames.demo) return own
        val dir = RetroStage.lower(ROOT_PATH)
        // (three folders deep, as a collection copied from a computer is often laid out:
        // "Nintendo/SNES/…"; function critic 4: one level only)
        val out = RootShell.run(
            // (in a subshell: root's shell is kept between calls, and its folder with it)
            "( cd ${RootShell.quote(dir)} 2>/dev/null && find . -maxdepth 4 -type f -exec stat -c '%s %Y|%n' {} + 2>/dev/null | head -n 4000 ); echo end",
            12_000
        ) ?: return own
        val seen = own.map { it.path }.toSet()
        class Found(val rel: String, val name: String, val size: Long, val at: Long, val kind: Kind?)
        val found = out.lineSequence().mapNotNull { line ->
            val bar = line.indexOf('|').takeIf { it > 0 } ?: return@mapNotNull null
            val (size, at) = line.substring(0, bar).split(' ').let { it.getOrNull(0)?.toLongOrNull() to it.getOrNull(1)?.toLongOrNull() }
            val rel = line.substring(bar + 1).removePrefix("./")
            val name = rel.substringAfterLast('/')
            if (name.startsWith(".") || name.endsWith(".neon") || size == null) return@mapNotNull null
            val folders = rel.split('/').dropLast(1)
            if (folders.firstOrNull()?.let { it == RetroCommand.SAVES_FOLDER || it == "Settings" } == true) return@mapNotNull null
            // (only what can be a game or a start-up file: a manual or a picture beside the games
            // is left where it is)
            val ending = name.substringAfterLast('.', "").lowercase()
            // (a .7z too, where its folder names a cartridge console: RetroArch opens it packed,
            // [PackedGames])
            if (ending !in BY_ENDING && ending !in LOOKED_AT && ending != PackedGames.ENDING && !BIOS_NAMES.matches(name)) return@mapNotNull null
            if ("$ROOT_PATH/$rel" in seen) return@mapNotNull null
            // (the nearest folder that names a console, by the OS's names or the ones other front
            // ends use, "snes", "gbc", "nds", "gc"; else the file's own ending)
            val byFolder = folders.asReversed().firstNotNullOfOrNull { folderKind(it) }
            if (ending == PackedGames.ENDING && !PackedGames.playsPacked(byFolder?.folder)) return@mapNotNull null
            Found(rel, name, size, (at ?: 0L) * 1000L, if (BIOS_NAMES.matches(name)) BIOS else byFolder ?: BY_ENDING[ending])
        }.toList()
        // A loose disc or zip is told by its first bytes, as one sent is (one root call, at most 24
        // of them: a .zip read as an arcade board, an .iso as a PlayStation disc, otherwise)
        val looked = found.filter { it.kind == null && it.name.substringAfterLast('.', "").lowercase() in LOOKED_AT }.take(24)
        val heads = HashMap<String, ByteArray>()
        if (looked.isNotEmpty()) {
            val script = "( cd ${RootShell.quote(dir)} && " + looked.joinToString(" ") { f ->
                "echo ${RootShell.quote("@@" + f.rel)}; head -c $HEAD_BYTES ${RootShell.quote(f.rel)} | base64 -w 0; echo;"
            } + " ); echo end"
            RootShell.run(script, 15_000)?.lines()?.let { lines ->
                var i = 0
                while (i < lines.size - 1) {
                    val l = lines[i]
                    if (l.startsWith("@@")) runCatching { heads[l.removePrefix("@@")] = java.util.Base64.getDecoder().decode(lines[i + 1].trim()) }
                    i++
                }
            }
        }
        val more = found.mapNotNull { f ->
            val kind = f.kind ?: kindOf(f.name, heads[f.rel]) ?: return@mapNotNull null
            Kept(f.name, kind, "$ROOT_PATH/${f.rel}", f.size, f.at)
        }
        if (more.isNotEmpty()) Log.i(TAG, "${more.size} more in the games' folder, put there another way")
        return own + more
    }

    /** How much of a file's head tells its kind (a CISO's disc word sits at 0x8018). */
    private const val HEAD_BYTES = 0x8100

    /** The console a folder names: the OS's own folder names, or the short ones other front ends and collections use. */
    fun folderKind(folder: String): Kind? {
        kindOfFolder(folder)?.let { return it }
        if (folder.equals(BIOS_FOLDER, ignoreCase = true) || folder.equals("system", ignoreCase = true)) return BIOS
        // (the names other front ends and RetroArch give the folders: one list, [ConsoleFolders])
        return ConsoleFolders.folderFor(folder)?.let { kindOfFolder(it) }
    }


    /**
     * A game sent to the box taken off it: its file (a disc's sheet with every file whose name
     * starts as the sheet's, as [RetroStage] brings them along) and RetroArch's copies of it; its
     * saves stay. The box's own files go through Android's list of them, the rest as root.
     * True when the game's file is gone (games critic round 2: a classic game had no Remove).
     */
    fun remove(context: Context, path: String): Boolean {
        if (!path.startsWith("$ROOT_PATH/")) return false
        val folder = path.removePrefix("$ROOT_PATH/").substringBeforeLast('/', "")
        val name = path.substringAfterLast('/')
        val sheet = RetroStage.isSheet(path)
        // (a sheet's own files only: the ones it names, and its tracks or discs by name; never
        // "X (USA) (Rev 1)" beside "X (USA)")
        val named = if (!sheet) emptySet() else sheetNames(name, runCatching { java.io.File(path).readText() }.getOrNull()
            ?: if (RootShell.possible && !OsGames.demo) RootShell.run("head -c 65536 ${RootShell.quote(RetroStage.lower(path))}; echo", 4_000) else null)
        fun goes(n: String) = if (sheet) partOfSheet(name, n, named) else n == name
        runCatching {
            val where = if (folder.isEmpty()) "${Environment.DIRECTORY_DOWNLOADS}/$ROOT/" else "${Environment.DIRECTORY_DOWNLOADS}/$ROOT/$folder/"
            val ids = ArrayList<Long>()
            context.contentResolver.query(
                MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                arrayOf(MediaStore.Downloads._ID, MediaStore.Downloads.DISPLAY_NAME),
                "${MediaStore.Downloads.RELATIVE_PATH} = ?", arrayOf(where), null
            )?.use { c -> while (c.moveToNext()) if (goes(c.getString(1) ?: "")) ids += c.getLong(0) }
            for (id in ids) context.contentResolver.delete(android.content.ContentUris.withAppendedId(MediaStore.Downloads.EXTERNAL_CONTENT_URI, id), null, null)
        }.onFailure { Log.w(TAG, "remove: ${it.message}") }
        if (RootShell.possible && !OsGames.demo) {
            val dir = RetroStage.lower(path.substringBeforeLast('/'))
            val stores = listOf(RootShell.quote(dir)) + OsGames.services.firstOrNull { it.name == "RetroArch" }?.packages.orEmpty()
                .map { pkg -> RootShell.quote("${RetroStage.dir(pkg)}/games") + "/*" }
            // (each file looked at by name in its folder and in RetroArch's own copies)
            val script = "for d in ${stores.joinToString(" ")}; do [ -d \"\$d\" ] || continue; " +
                "for f in \"\$d\"/*; do [ -f \"\$f\" ] || continue; case \"\$(basename \"\$f\")\" in " +
                (if (sheet) (listOf("${RootShell.quote(name.substringBeforeLast('.'))}*") + named.map { RootShell.quote(it) }).joinToString("|")
                else RootShell.quote(name)) +
                ") echo \"\$f\";; esac; done; done; echo end"
            val doomed = RootShell.run(script, 8_000)?.lines().orEmpty()
                .filter { it.startsWith("/") && goes(it.substringAfterLast('/')) }
            if (doomed.isNotEmpty()) RootShell.run("rm -f ${doomed.joinToString(" ") { RootShell.quote(it) }} 2>/dev/null; echo done", 8_000)
        }
        val gone = !java.io.File(path).exists()
        Log.i(TAG, "removed $name: $gone")
        return gone
    }

    /**
     * The files a disc's sheet [sheet] names in its [text] ("FILE "x.bin" BINARY" in a cue, the
     * fifth field of a gdi line, an m3u's lines; a ccd's img/sub and an mds's mdf share its name).
     */
    internal fun sheetNames(sheet: String, text: String?): Set<String> {
        val base = sheet.substringBeforeLast('.')
        val out = HashSet<String>()
        when (sheet.substringAfterLast('.').lowercase()) {
            "ccd" -> out += listOf("$base.img", "$base.sub")
            "mds" -> out += "$base.mdf"
        }
        for (raw in text.orEmpty().lineSequence().take(400)) {
            val line = raw.trim()
            if (line.isEmpty() || line.startsWith("#")) continue
            val named = when (sheet.substringAfterLast('.').lowercase()) {
                "cue" -> CUE_FILE.find(line)?.let { it.groupValues[1].ifEmpty { it.groupValues[2] } }
                "gdi" -> GDI_LINE.find(line)?.let { it.groupValues[1].ifEmpty { it.groupValues[2] } }
                "m3u" -> line
                else -> null
            } ?: continue
            out += named.replace('\\', '/').substringAfterLast('/')
        }
        return out
    }

    /**
     * Whether file [n] goes with disc sheet [sheet]: the sheet itself, a file it names ([named]),
     * or one of its by name: "X (USA).bin", "X (USA) (Track 2).bin", and for a disc list
     * "X (USA) (Disc 1).cue" with its tracks; never "X (USA) (Rev 1).cue", another game.
     */
    internal fun partOfSheet(sheet: String, n: String, named: Set<String>): Boolean {
        if (n == sheet || n in named) return true
        val base = sheet.substringBeforeLast('.')
        if (!n.startsWith(base)) return false
        val rest = n.substring(base.length)
        if (rest.startsWith(".") && rest.count { it == '.' } == 1) return true
        val list = sheet.substringAfterLast('.').equals("m3u", ignoreCase = true)
        return rest.startsWith(" (Track", ignoreCase = true) || (list && DISC.find(rest)?.range?.first == 0)
    }

    private val CUE_FILE = Regex("""^FILE\s+(?:"([^"]+)"|(\S+))""", RegexOption.IGNORE_CASE)
    private val GDI_LINE = Regex("""^\d+\s+\d+\s+\d+\s+\d+\s+(?:"([^"]+)"|(\S+))""")

    /**
     * The box's own address for a game kept here at [path] (a content URI another app can be let
     * read, as an emulator of its own needs under Android's scoped storage); null for any other file.
     */
    fun uriOf(context: Context, path: String): android.net.Uri? {
        if (!path.startsWith("$ROOT_PATH/")) return null
        val folder = path.removePrefix("$ROOT_PATH/").substringBeforeLast('/', "")
        val name = path.substringAfterLast('/')
        if (folder.isEmpty() || name.isEmpty()) return null
        return runCatching {
            context.contentResolver.query(
                MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                arrayOf(MediaStore.Downloads._ID),
                "${MediaStore.Downloads.RELATIVE_PATH} = ? AND ${MediaStore.Downloads.DISPLAY_NAME} = ?",
                arrayOf("${Environment.DIRECTORY_DOWNLOADS}/$ROOT/$folder/", name),
                null
            )?.use { c ->
                if (c.moveToFirst()) android.content.ContentUris.withAppendedId(MediaStore.Downloads.EXTERNAL_CONTENT_URI, c.getLong(0)) else null
            }
        }.getOrNull()
    }

    // ── Which game a cartridge is, by its bytes ──

    /** Endings of discs and their sheets: no single CRC names them in libretro's lists. */
    private val NO_CRC = setOf("iso", "bin", "cue", "chd", "rvz", "wbfs", "gcz", "ciso", "wia", "cso", "pbp", "m3u", "gcm", "wad", "img", "ccd", "mds", "7z", "rar")
    /** Words in a zip that are not the game (a scene release's notes and pictures). */
    private val NOT_A_ROM = setOf("txt", "nfo", "diz", "jpg", "jpeg", "png", "url", "htm", "html", "pdf")
    private const val MOST_CRC_BYTES = 64L shl 20

    /**
     * The CRC32s (eight hex digits, upper case) a cartridge game sent to the box may be listed
     * under in libretro's lists: of the whole file, and without an iNES or copier header; for a
     * zip, of the game inside it. Empty for discs, files over 64 MB and what can't be read.
     * Never on the main thread.
     */
    fun crcsOf(context: Context, path: String): List<String> {
        val ending = path.substringAfterLast('.', "").lowercase()
        if (ending in NO_CRC) return emptyList()
        val uri = uriOf(context, path) ?: return emptyList()
        return runCatching {
            context.contentResolver.openInputStream(uri)?.use { input ->
                if (ending != "zip") return@use upTo(input, MOST_CRC_BYTES)?.let { crcsOfBytes(it) }.orEmpty()
                val zip = java.util.zip.ZipInputStream(input.buffered())
                while (true) {
                    val e = zip.nextEntry ?: break
                    if (e.isDirectory || e.name.substringAfterLast('.', "").lowercase() in NOT_A_ROM) continue
                    return@use upTo(zip, MOST_CRC_BYTES)?.let { crcsOfBytes(it) }.orEmpty()
                }
                emptyList()
            }
        }.getOrNull().orEmpty()
    }

    /** [input] whole, or null past [most] bytes. */
    private fun upTo(input: InputStream, most: Long): ByteArray? {
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(64 * 1024)
        var total = 0L
        while (true) {
            val n = input.read(buf)
            if (n < 0) break
            total += n
            if (total > most) return null
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }

    /**
     * The CRC32s [rom] may be listed under: the whole of it; without its 16-byte iNES header (a
     * NES dump); without a 512-byte copier header (a Super Nintendo dump whose size is 512 over
     * a whole kilobyte).
     */
    internal fun crcsOfBytes(rom: ByteArray): List<String> {
        fun crc(from: Int) = java.util.zip.CRC32().apply { update(rom, from, rom.size - from) }.value.let { "%08X".format(it) }
        val out = mutableListOf(crc(0))
        if (rom.size > 16 && rom[0] == 'N'.code.toByte() && rom[1] == 'E'.code.toByte() && rom[2] == 'S'.code.toByte() && rom[3] == 0x1A.toByte()) out += crc(16)
        if (rom.size > 512 && rom.size % 1024 == 512) out += crc(512)
        return out.distinct()
    }

    /**
     * The games to list, one for each game: a disc's .cue or .m3u stands for its tracks, so a
     * PlayStation game sent as a .cue and its .bin is one game, not two.
     */
    fun playable(kept: List<Kept>): List<Kept> {
        val games = kept.filter { it.kind != BIOS }
        val sheets = games.filter { it.name.endsWith(".cue", true) || it.name.endsWith(".m3u", true) }
        val covered = sheets.map { it.name.substringBeforeLast('.').lowercase() }.toSet()
        // (a game on several discs is one game, its list of discs: function critic 4 found each
        // disc a game of its own)
        val lists = games.filter { it.name.endsWith(".m3u", true) }.map { it.name.substringBeforeLast('.').lowercase() }.toSet()
        return games.filter { g ->
            val ending = g.name.substringAfterLast('.', "").lowercase()
            !(ending == "bin" && g.kind == PS1 && covered.any { c -> g.name.lowercase().startsWith(c) }) &&
                !(ending != "m3u" && discOf(g.name) != null && discBase(g.name).lowercase() in lists)
        }
    }

    /** "(Disc 2)", "(Disc 2 of 3)", "(CD2)" in a name. */
    private val DISC = Regex("""\s*\((?:Disc|Disk|CD)\s*(\d+)(?:\s*of\s*\d+)?\)""", RegexOption.IGNORE_CASE)

    /** Which disc of its game [name] is, or null for a game on one. */
    fun discOf(name: String): Int? = DISC.find(name)?.groupValues?.get(1)?.toIntOrNull()

    /** [name] without its disc and its ending: "Final Fantasy VII (USA) (Disc 2).cue" is "Final Fantasy VII (USA)". */
    fun discBase(name: String): String = name.substringBeforeLast('.').replace(DISC, "").trim()

    /**
     * The disc lists a folder of [names] wants: for each game on two discs or more (by their
     * sheets or single-file discs), its list's name and the discs in order. A game that has its
     * list already is left out.
     */
    fun discLists(names: List<String>): Map<String, List<String>> {
        val have = names.filter { it.endsWith(".m3u", true) }.map { it.substringBeforeLast('.').lowercase() }.toSet()
        val discs = names.filter { n -> discOf(n) != null && n.substringAfterLast('.', "").lowercase() in DISC_FILES }
        return discs.groupBy { discBase(it) }
            .filter { (base, list) -> list.mapNotNull { discOf(it) }.distinct().size >= 2 && base.lowercase() !in have }
            .mapKeys { "${it.key}.m3u" }
            .mapValues { (_, list) -> list.sortedBy { discOf(it) }.distinctBy { discOf(it) } }
    }

    /** What a disc is opened by: its sheet, or a disc in one file. */
    private val DISC_FILES = setOf("cue", "chd", "pbp", "iso", "ccd")

    /**
     * Writes the disc list each game on several discs among the box's own PlayStation games
     * lacks, beside its discs, so it is one game that changes disc in play. The names written.
     */
    fun makeDiscLists(context: Context): List<String> {
        val ps1 = list(context).filter { it.kind == PS1 }
        val wanted = discLists(ps1.map { it.name })
        for ((name, discs) in wanted) runCatching {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, name)
                put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/$ROOT/${PS1.folder}/")
                put(MediaStore.Downloads.MIME_TYPE, "application/octet-stream")
            }
            val uri = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: error("no room")
            context.contentResolver.openOutputStream(uri)?.use { it.write((discs.joinToString("\n") + "\n").toByteArray()) }
            Log.i(TAG, "disc list $name: ${discs.size} discs")
        }.onFailure { Log.w(TAG, "disc list $name: ${it.message}") }
        return wanted.keys.toList()
    }
}
