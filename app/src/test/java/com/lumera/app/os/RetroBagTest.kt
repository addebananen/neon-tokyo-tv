package com.lumera.app.os

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File

/** The saves as one file and back, each script run by a real shell. */
class RetroBagTest {
    private val root = java.nio.file.Files.createTempDirectory("bag").toFile()
    private val box = File(root, "box").apply { mkdirs() }
    private val app = File(root, "app").apply { mkdirs() }
    private val day = 1_700_000_000L
    @After fun gone() { root.deleteRecursively() }

    private fun sh(script: String): String {
        val p = ProcessBuilder("/bin/sh", "-c", script).redirectErrorStream(true).start()
        val out = p.inputStream.readBytes().decodeToString(); p.waitFor()
        return out.trim()
    }
    private fun put(path: String, what: String, at: Long = day) = File(box, path).apply { parentFile!!.mkdirs(); writeText(what); setLastModified(at * 1000) }
    private fun said(path: String) = File(box, path).takeIf { it.exists() }?.readText()
    private fun bag(people: Map<Int, String> = mapOf(1 to "Adrian", 2 to "Emma")): ByteArray {
        assertTrue("bagged" in sh(RetroBag.outScript(box.path, "${app.path}/out", app.path)))
        return ByteArrayOutputStream().also { RetroBag.pack(File(app, "out"), it, people) }.toByteArray()
    }
    private fun back(bag: ByteArray, number: (Int, String?) -> Int = { n, _ -> n }): String {
        val into = File(app, "in").apply { deleteRecursively(); mkdirs() }
        assertTrue(RetroBag.unpack(ByteArrayInputStream(bag), into, number)!! > 0)
        return sh(RetroBag.inScript(into.path, box.path))
    }

    @Test
    fun aNewBoxGetsEverythingBack() {
        put("SNES/It's a Game (USA).srm", "memory"); put("SNES/It's a Game (USA).state.auto", "left", day + 5); put("SNES/It's a Game (USA).state.auto.png", "p")
        put("SNES/It's a Game (USA).state.was.srm", "older"); put("SNES/Earlier/It's a Game (USA)/170.p0.srm", "day")
        put("PSP/PPSSPP/PSP/SAVEDATA/ULUS1/DATA.BIN", "psp"); put("N64/Kart.state1", "slot"); put("N64/Kart.txt", "no game")
        assertEquals(2, RetroBag.sumOf(sh(RetroBag.sumScript(box.path)))!!.games)
        assertEquals((day + 5) * 1000, RetroBag.sumOf(sh(RetroBag.sumScript(box.path)))!!.newest)
        val bag = bag()
        box.deleteRecursively()
        assertEquals(RetroBag.Merged(2, 0, 1, 0), RetroBag.mergedOf(back(bag)))
        assertEquals("memory", said("SNES/It's a Game (USA).srm"))
        assertEquals("older", said("SNES/It's a Game (USA).state.was.srm"))
        assertEquals("day", said("SNES/Earlier/It's a Game (USA)/170.p0.srm"))
        assertEquals("psp", said("PSP/PPSSPP/PSP/SAVEDATA/ULUS1/DATA.BIN"))
        assertEquals("slot", said("N64/Kart.state1"))
        // (when each is from stays with it: the newest wins by it later)
        assertEquals(day + 5, File(box, "SNES/It's a Game (USA).state.auto").lastModified() / 1000)
        assertTrue(box.walk().none { it.name == ".new" })
    }

    @Test
    fun nothingOnTheBoxIsWrittenOver() {
        put("SNES/Game.srm", "then", day); put("SNES/Game.state.auto", "left then", day); put("SNES/Game.state.auto.png", "pic", day); put("GBA/Same.srm", "same")
        val bag = bag()
        put("SNES/Game.srm", "now", day + 900); put("SNES/Game.state.auto", "left now", day + 900); put("SNES/Game.state2", "slot", day + 900)
        assertEquals(RetroBag.Merged(0, 1, 0, 1), RetroBag.mergedOf(back(bag)))
        assertEquals("now", said("SNES/Game.srm")); assertEquals("left now", said("SNES/Game.state.auto")); assertEquals("slot", said("SNES/Game.state2"))
        assertEquals("then", said("SNES/Earlier/Game/$day.p0.srm")); assertEquals("pic", said("SNES/Earlier/Game/$day.p0.png"))
        // (the same file again is nothing new)
        assertEquals(RetroBag.Merged(0, 0, 0, 2), RetroBag.mergedOf(back(bag)))
    }

    @Test
    fun aGameIsNeverHalfTheirsAndHalfOurs() {
        put("SNES/Game.srm", "old"); put("SNES/Game.state.auto", "left long ago")
        val bag = bag()
        File(box, "SNES/Game.state.auto").delete(); put("SNES/Game.srm", "new", day + 900)
        back(bag)
        // (the place it was left at then has the old memory in it: opening there would take the new one back)
        assertNull(said("SNES/Game.state.auto"))
        assertEquals("new", said("SNES/Game.srm"))
    }

    @Test
    fun eachPersonIsFoundByName() {
        put("SNES/Game.state.who", "2\n"); put("SNES/Game.state.auto", "Emma's"); put("SNES/Game.state.by1", "Adrian's"); put("SNES/Game.state.by1.q1.png", "p"); put("SNES/Earlier/Game/170.p2.srm", "d"); put("PSP/for2/PSP/SAVEDATA/U1/D.BIN", "s")
        val bag = bag()
        box.deleteRecursively()
        val out = back(bag) { _, name -> if (name == "Emma") 1 else 4 }
        assertEquals(listOf("SNES/Game" to 1), RetroBag.tookOf(out))
        assertEquals("1", said("SNES/Game.state.who")!!.trim())
        assertEquals("Adrian's", said("SNES/Game.state.by4")); assertEquals("p", said("SNES/Game.state.by4.q1.png"))
        assertEquals("d", said("SNES/Earlier/Game/170.p1.srm")); assertEquals("s", said("PSP/for1/PSP/SAVEDATA/U1/D.BIN"))
    }

    @Test
    fun anythingElseIsRefused() {
        val zip = ByteArrayOutputStream().also { o -> java.util.zip.ZipOutputStream(o).use { z -> z.putNextEntry(java.util.zip.ZipEntry("SNES/Game.srm")); z.write(1); z.closeEntry() } }.toByteArray()
        assertNull(RetroBag.unpack(ByteArrayInputStream(zip), File(app, "x")) { n, _ -> n })
        assertNull(RetroBag.unpack(ByteArrayInputStream("not a zip".toByteArray()), File(app, "x")) { n, _ -> n })
        val out = ByteArrayOutputStream().also { o -> java.util.zip.ZipOutputStream(o).use { z -> for ((n, t) in listOf("people.txt" to "1=A", "SNES/../../../evil" to "x", "SNES/Ok.srm" to "ok")) { z.putNextEntry(java.util.zip.ZipEntry(n)); z.write(t.toByteArray()); z.closeEntry() } } }.toByteArray()
        assertEquals(1, RetroBag.unpack(ByteArrayInputStream(out), File(app, "x")) { n, _ -> n })
        assertTrue(!File(root, "evil").exists() && !File(app, "evil").exists())
    }
}
