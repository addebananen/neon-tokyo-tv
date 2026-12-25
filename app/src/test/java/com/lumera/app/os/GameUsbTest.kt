package com.lumera.app.os

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

class GameUsbTest {

    @Test
    fun gamesAreToldByNameAndHiddenFilesAreNot() {
        assertTrue(GameUsb.wanted("Super Metroid (USA).sfc"))
        assertTrue(GameUsb.wanted("Crash Bandicoot (Europe).cue"))
        assertTrue(GameUsb.wanted("scph5501.bin"))
        assertFalse(GameUsb.wanted("._Super Metroid (USA).sfc"))
        assertFalse(GameUsb.wanted("holiday.jpg"))
        assertFalse(GameUsb.wanted("notes.txt"))
    }

    @Test
    fun phoneAndHiddenFoldersAreSkipped() {
        assertTrue(GameUsb.skipFolder("Android"))
        assertTrue(GameUsb.skipFolder("LOST.DIR"))
        assertTrue(GameUsb.skipFolder(".Trashes"))
        assertTrue(GameUsb.skipFolder("System Volume Information"))
        assertFalse(GameUsb.skipFolder("Roms"))
        assertFalse(GameUsb.skipFolder("SNES"))
    }

    @Test
    fun rootListKeepsGamesOutsideHiddenFolders() {
        val text = listOf(
            "524288|/mnt/media_rw/1234-ABCD/Roms/SNES/Super Metroid (USA).sfc",
            "4096|/mnt/media_rw/1234-ABCD/.Spotlight-V100/Store.db",
            "1024|/mnt/media_rw/1234-ABCD/Roms/SNES/._Super Metroid (USA).sfc",
            "2048|/mnt/media_rw/1234-ABCD/Android/data/x/y.gba",
            "524288|/mnt/media_rw/1234-ABCD/scph5501.bin",
            "garbage line",
            "12|/mnt/media_rw/1234-ABCD/photo.jpg"
        ).joinToString("\n")
        val found = GameUsb.parseRootList(text)
        assertEquals(listOf("Super Metroid (USA).sfc", "scph5501.bin"), found.map { it.name })
        assertEquals(524288L, found[0].bytes)
        assertEquals("/mnt/media_rw/1234-ABCD/Roms/SNES/Super Metroid (USA).sfc", found[0].path)
    }

    @Test
    fun theShellsListIsTheGamesAloneWithTheirSizes() {
        val root = java.nio.file.Files.createTempDirectory("sticks").toFile()
        try {
            fun put(path: String, size: Int) = java.io.File(root, path).apply { parentFile?.mkdirs(); writeBytes(ByteArray(size)) }
            put("1234-ABCD/Roms/SNES/Super Metroid (USA).sfc", 700)
            put("1234-ABCD/Roms/It's a \$5 game.GBA", 30)
            put("1234-ABCD/scph5501.bin", 12)
            put("1234-ABCD/DCIM/holiday.zip", 5)
            put("1234-ABCD/Android/data/x/y.gba", 5)
            put("1234-ABCD/\$RECYCLE.BIN/old.gba", 5)
            put("1234-ABCD/.Trashes/a.nes", 5)
            put("1234-ABCD/Roms/._Super Metroid (USA).sfc", 5)
            repeat(300) { put("1234-ABCD/Photos/$it.jpg", 1) }
            val shell = ProcessBuilder("sh", "-c", GameUsb.listScript(root.path)).redirectErrorStream(true).start()
            val lines = shell.inputStream.bufferedReader().readLines().sorted()
            shell.waitFor()
            assertEquals(
                listOf(
                    "12|${root.path}/1234-ABCD/scph5501.bin",
                    "30|${root.path}/1234-ABCD/Roms/It's a \$5 game.GBA",
                    "700|${root.path}/1234-ABCD/Roms/SNES/Super Metroid (USA).sfc"
                ),
                lines
            )
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun framesAreReadOneAfterAnotherWhateverIsLeftUnread() {
        val out = ByteArrayOutputStream()
        fun frame(bytes: ByteArray) { out.write("${bytes.size}\n".toByteArray()); out.write(bytes) }
        frame(ByteArray(10) { 1 })
        frame(ByteArray(0))
        frame(ByteArray(70_000) { 3 })
        frame(ByteArray(5) { 4 })
        val seen = ArrayList<Pair<Long, Int>>()
        GameUsb.frames(ByteArrayInputStream(out.toByteArray())) { size, body ->
            // the first is read whole, the third only in part (as a refused file is): the rest is passed over
            val read = if (size == 70_000L) body.read(ByteArray(100)) else body.readBytes().size
            seen += size to read
        }
        assertEquals(listOf(10L to 10, 0L to 0, 70_000L to 100, 5L to 5), seen)
    }
}
