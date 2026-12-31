package com.lumera.app.os

import java.io.File
import java.io.RandomAccessFile

/**
 * Neon Tokyo OS: how finely one GameCube or Wii game is drawn in Dolphin (plain Kotlin, no Android).
 * Every game starts at the console's own resolution, which the box's GPU holds in all of them; a light
 * one (Mario Kart Wii) has room for twice as many lines, which a big TV shows. Kept in Dolphin's own
 * settings for that one game, "GameSettings/<its id>.ini", so nothing else is touched.
 */
object DolphinLook {
    /** The disc's six letters and digits ("RMCP01"), as every kind of file it is kept in has them; null where they can't be read. */
    fun idOf(file: File): String? = runCatching {
        RandomAccessFile(file, "r").use { f ->
            fun at(pos: Long, n: Int) = ByteArray(n).also { f.seek(pos); f.readFully(it) }
            val head = at(0, 32)
            fun begins(vararg b: Int) = b.withIndex().all { (i, v) -> head[i].toInt() and 255 == v }
            // (a .gcz: its first block, packed with zlib, begins as the disc does)
            if (begins(0x01, 0xC0, 0x0B, 0xB1)) {
                fun le(b: ByteArray, from: Int, n: Int) = (n - 1 downTo 0).fold(0L) { v, i -> (v shl 8) or (b[from + i].toLong() and 255) }
                val at = le(at(32, 8), 0, 8)
                val from = 32 + le(head, 28, 4) * 12 + (at and Long.MAX_VALUE)
                val raw = at(from, minOf(4096L, f.length() - from).toInt())
                val id = if (at < 0) raw.copyOf(6) else ByteArray(6).also { java.util.zip.Inflater().run { setInput(raw); inflate(it); end() } }
                return String(id, Charsets.US_ASCII).takeIf { s -> s.all { it in 'A'..'Z' || it in '0'..'9' } }
            }
            val pos = when {
                begins('W'.code, 'B'.code, 'F'.code, 'S'.code) -> 1L shl (head[8].toInt() and 31)
                begins('C'.code, 'I'.code, 'S'.code, 'O'.code) -> 0x8000L
                begins('R'.code, 'V'.code, 'Z'.code, 1) || begins('W'.code, 'I'.code, 'A'.code, 1) -> 0x58L
                // (a plain image says so itself: the Wii's mark at 0x18, the GameCube's at 0x1C)
                head.copyOfRange(0x18, 0x1C).contentEquals(WII) || head.copyOfRange(0x1C, 0x20).contentEquals(CUBE) -> 0L
                else -> return null
            }
            String(at(pos, 6), Charsets.US_ASCII).takeIf { id -> id.all { it in 'A'..'Z' || it in '0'..'9' } }
        }
    }.getOrNull()

    /** Whether [path] is a disc whose letters can be read at all: a program on its own has none. */
    fun knows(path: String): Boolean = path.substringAfterLast('.').lowercase() in setOf("iso", "gcm", "wbfs", "ciso", "gcz", "rvz", "wia")

    private val WII = byteArrayOf(0x5D, 0x1C, 0x9E.toByte(), 0xA3.toByte())
    private val CUBE = byteArrayOf(0xC2.toByte(), 0x33, 0x9F.toByte(), 0x3D)

    /**
     * Root's lines that have Dolphin (its folder [files]) draw the game [id] at [times] the console's
     * resolution, or as it draws every other one ([times] 1: the line taken out again). Says "look".
     */
    fun script(files: String, id: String, times: Int): String = buildString {
        val d = quote("$files/GameSettings")
        val f = quote("$files/GameSettings/$id.ini")
        append("if [ -d ${quote(files)} ]; then ")
        if (times <= 1) append("[ -f $f ] || { echo look; exit; }; ")
        append("mkdir -p $d; [ -f $f ] || : > $f; ")
        // (its own section alone, whatever else the file says; one there already is not made twice)
        append("awk -v n=$times '/^\\[/{s=(\$0 ~ /^\\[Video_Settings\\]/)} s && /^InternalResolution[ =]/{next} {print} s && /^\\[Video_Settings\\]/ && n>1 {print \"InternalResolution = \" n; d=1} END{if (n>1 && !d) print \"[Video_Settings]\\nInternalResolution = \" n}' $f > $f.neon && cat $f.neon > $f; rm -f $f.neon; ")
        append("o=\$(stat -c %u:%g ${quote(files)}); chown \"\$o\" $d $f; chmod 771 $d; chmod 660 $f; ")
        append("c=\$(ls -Zd ${quote(files)} | awk '{print \$1}'); chcon \"\$c\" $d $f 2>/dev/null; echo look; fi")
    }

    private fun quote(s: String): String = "'" + s.replace("'", "'\\''") + "'"
}
