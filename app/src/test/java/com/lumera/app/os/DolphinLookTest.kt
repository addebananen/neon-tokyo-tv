package com.lumera.app.os

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File

class DolphinLookTest {
    private fun disc(fill: (ByteArray) -> Unit): File = File.createTempFile("disc", ".bin").apply { deleteOnExit(); writeBytes(ByteArray(0x9000).also(fill)) }
    private fun ByteArray.put(at: Int, s: String) = s.toByteArray(Charsets.ISO_8859_1).copyInto(this, at)

    @Test
    fun theDiscSaysWhichGameItIsInEveryKindOfFile() {
        assertEquals("RMCP01", DolphinLook.idOf(disc { it.put(0, "RMCP01"); it.put(0x18, "\u005D\u001C\u009E\u00A3") }))
        assertEquals("GZLE01", DolphinLook.idOf(disc { it.put(0, "GZLE01"); it.put(0x1C, "\u00C2\u0033\u009F\u003D") }))
        assertEquals("RMCP01", DolphinLook.idOf(disc { it.put(0, "WBFS"); it[8] = 9; it.put(512, "RMCP01") }))
        assertEquals("RMCP01", DolphinLook.idOf(disc { it.put(0, "RVZ\u0001"); it.put(0x58, "RMCP01") }))
        assertEquals("RMCP01", DolphinLook.idOf(disc { it.put(0, "CISO"); it.put(0x8000, "RMCP01") }))
        assertEquals("GZLE01", DolphinLook.idOf(disc { b ->
            // (two blocks; the first packed)
            byteArrayOf(0x01, 0xC0.toByte(), 0x0B, 0xB1.toByte()).copyInto(b); b[28] = 2
            java.util.zip.Deflater().run { setInput(ByteArray(2048).also { it.put(0, "GZLE01") }); finish(); deflate(b, 32 + 24, 2000) }
        }))
        // (no disc of theirs, or one packed so its name can't be read)
        assertNull(DolphinLook.idOf(disc { it.put(0, "PK\u0003\u0004") }))
        assertNull(DolphinLook.idOf(File("/nowhere")))
    }

    private fun sh(s: String) = ProcessBuilder("sh", "-c", s).start().let { p -> p.inputStream.bufferedReader().readText().also { p.waitFor() } }.trim()

    @Test
    fun oneGameIsDrawnFinerAndEverythingElseInItsFileStands() {
        val d = java.nio.file.Files.createTempDirectory("dolphin").toFile()
        val f = File(d, "GameSettings/RMCP01.ini")
        assertEquals("look", sh(DolphinLook.script(d.path, "RMCP01", 1)))
        assertEquals(false, f.exists())
        assertEquals("look", sh(DolphinLook.script(d.path, "RMCP01", 2)))
        assertEquals("[Video_Settings]\nInternalResolution = 2\n", f.readText())
        f.writeText("[Core]\nInternalResolution = 7\n[Video_Settings]\nMSAA = 1\nInternalResolution = 3\n[Controls]\nPadType0 = 6\n")
        assertEquals("look", sh(DolphinLook.script(d.path, "RMCP01", 2)))
        assertEquals("[Core]\nInternalResolution = 7\n[Video_Settings]\nInternalResolution = 2\nMSAA = 1\n[Controls]\nPadType0 = 6\n", f.readText())
        assertEquals("look", sh(DolphinLook.script(d.path, "RMCP01", 1)))
        assertEquals("[Core]\nInternalResolution = 7\n[Video_Settings]\nMSAA = 1\n[Controls]\nPadType0 = 6\n", f.readText())
        d.deleteRecursively()
    }
}
