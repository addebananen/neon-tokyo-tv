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
    private fun bag(people: List<Pair<Int, String>> = listOf(1 to "Adrian", 2 to "Emma"), dolphin: String? = null): ByteArray {
        val o = ByteArrayOutputStream()
        RetroBag.Packer(o, people).use { p ->
            for (part in sh(RetroBag.partsScript(box.path, dolphin)).lines().filter { it.startsWith("part|") }.map { it.removePrefix("part|") }) {
                assertEquals("bagged", sh(RetroBag.outScript(box.path, dolphin, part, "${app.path}/out", app.path)))
                p.add(File(app, "out"))
            }
        }
        return o.toByteArray()
    }
    private var bagged: RetroBag.Bag? = null
    private fun back(bag: ByteArray, first: Int = 1, dolphin: String? = null, only: String? = null, number: (Int, String?, Boolean) -> Int = { n, _, _ -> n }): RetroBag.Plan {
        val into = File(app, "in").apply { deleteRecursively(); mkdirs() }
        val b = (if (only == null) RetroBag.unpack(ByteArrayInputStream(bag), into, number) else RetroBag.unpack(onBox(bag), into, only, number))!!.also { bagged = it }
        val plan = RetroBag.plan(b.box, RetroBag.boxOf(sh(RetroBag.listScript(box.path, dolphin)))!!, first, b.first ?: first)
        val list = File(app, "list").apply { writeText(RetroBag.lines(plan.puts)) }
        assertEquals(plan.puts.size, RetroBag.putOf(sh(RetroBag.putScript(into.path, list.path, box.path, dolphin))))
        return plan
    }
    private fun onBox(bag: ByteArray) = File(app, "back.zip").apply { writeBytes(bag) }
    private fun counts(p: RetroBag.Plan) = listOf(p.games, p.beside, p.same, p.left.size)

    @Test
    fun aNewBoxGetsEverythingBack() {
        put("SNES/It's a Game (USA).srm", "memory"); put("SNES/It's a Game (USA).state.auto", "left", day + 5); put("SNES/It's a Game (USA).state.auto.png", "p")
        put("SNES/It's a Game (USA).state.was.srm", "older"); put("SNES/Earlier/It's a Game (USA)/170.p0.srm", "day")
        put("PSP/PSP/SAVEDATA/ULUS1/DATA.BIN", "psp"); put("N64/Kart.state1", "slot"); put("N64/Kart.txt", "no game")
        put("Dreamcast/Crazy.A1.bin", "vmu"); put("DOS/Doom.pure.zip", "dos"); put("Arcade/fbneo/kof.fs", "fs")
        val sum = RetroBag.sumOf(sh(RetroBag.sumScript(box.path)))!!
        assertEquals((day + 5) * 1000, sum.newest); assertEquals(5, sum.games)
        val bag = bag()
        val was = box.walk().filter { it.isFile && it.extension != "txt" }.map { it.relativeTo(box).path to it.readText() }.toMap()
        box.deleteRecursively()
        assertEquals(listOf(6, 0, 0, 0), counts(back(bag)))
        assertEquals(was, box.walk().filter { it.isFile }.map { it.relativeTo(box).path to it.readText() }.toMap())
        // (when each is from stays with it: the newest wins by it later)
        assertEquals(day + 5, File(box, "SNES/It's a Game (USA).state.auto").lastModified() / 1000)
        assertEquals(listOf(0, 0, 6, 0), counts(back(bag)))
    }

    @Test
    fun nothingOnTheBoxIsWrittenOver() {
        put("SNES/Game.srm", "then", day); put("SNES/Game.state.auto", "left then", day); put("SNES/Game.state.auto.png", "pic", day); put("SNES/Game.state2", "slot then"); put("SNES/Game.state3", "third"); put("GBA/Same.srm", "same")
        val bag = bag()
        put("SNES/Game.srm", "now", day + 900); put("SNES/Game.state.auto", "left now", day + 900); put("SNES/Game.state2", "slot", day + 900); File(box, "SNES/Game.state3").delete()
        assertEquals(listOf(0, 4, 1, 0), counts(back(bag)))
        assertEquals("now", said("SNES/Game.srm")); assertEquals("left now", said("SNES/Game.state.auto")); assertEquals("slot", said("SNES/Game.state2"))
        assertEquals("then", said("SNES/Earlier/Game/$day.p1.srm")); assertEquals("pic", said("SNES/Earlier/Game/$day.p1.png"))
        // (where it was left then, with the memory it had; its slot in a free one)
        assertEquals("left then", said("SNES/Game.state.was")); assertEquals("then", said("SNES/Game.state.was.srm")); assertEquals("pic", said("SNES/Game.state.was.png"))
        assertEquals("third", said("SNES/Game.state3")); assertEquals("slot then", said("SNES/Game.state1"))
        // (the same file again is nothing new)
        assertEquals(listOf(0, 0, 2, 0), counts(back(bag)))
    }

    @Test
    fun aGameIsNeverOpenedAtAnOlderPlaceByIt() {
        put("SNES/Game.srm", "old"); put("SNES/Game.state.auto", "left long ago")
        val bag = bag()
        File(box, "SNES/Game.state.auto").delete(); put("SNES/Game.srm", "new", day + 900)
        back(bag)
        assertNull(said("SNES/Game.state.auto")); assertEquals("new", said("SNES/Game.srm")); assertEquals("left long ago", said("SNES/Game.state.was"))
    }

    @Test
    fun eachPersonIsFoundByName() {
        put("SNES/Game.state.who", "2\n"); put("SNES/Game.state.auto", "Emma's"); put("SNES/Game.state.by1", "Adrian's"); put("SNES/Game.state.by1.q1.png", "p"); put("SNES/Earlier/Game/170.p2.srm", "d")
        put("PSP/for2/PSP/SAVEDATA/U1/D.BIN", "Emma's"); put("PSP/PSP/SAVEDATA/U1/D.BIN", "Adrian's"); put("N64/Kart.srm", "k")
        val bag = bag()
        box.deleteRecursively()
        // (here Emma is the first, and Adrian the fourth)
        val plan = back(bag) { _, name, _ -> if (name == "Emma") 1 else 4 }
        assertEquals(listOf("N64/Kart" to 4, "SNES/Game" to 1), plan.took.sortedBy { it.first })
        assertEquals("1", said("SNES/Game.state.who")!!.trim())
        assertEquals("Adrian's", said("SNES/Game.state.by4")); assertEquals("p", said("SNES/Game.state.by4.q1.png")); assertEquals("d", said("SNES/Earlier/Game/170.p1.srm"))
        assertEquals("Emma's", said("PSP/PSP/SAVEDATA/U1/D.BIN")); assertEquals("Adrian's", said("PSP/for4/PSP/SAVEDATA/U1/D.BIN"))
    }

    @Test
    fun somebodysPlaceComesBackBesideAnothers() {
        put("SNES/Game.state.who", "2\n"); put("SNES/Game.state.auto", "Emma's"); put("SNES/Game.state", "Emma's quick"); put("SNES/Game.srm", "Emma's memory")
        val bag = bag()
        box.deleteRecursively()
        put("SNES/Game.state.who", "1\n"); put("SNES/Game.state.auto", "Adrian's"); put("SNES/Game.srm", "Adrian's memory")
        back(bag)
        assertEquals("Adrian's", said("SNES/Game.state.auto")); assertEquals("Adrian's memory", said("SNES/Game.srm")); assertEquals("1", said("SNES/Game.state.who")!!.trim())
        assertEquals("Emma's", said("SNES/Game.state.by2")); assertEquals("Emma's quick", said("SNES/Game.state.by2.q")); assertEquals("Emma's memory", said("SNES/Game.state.by2.srm"))
    }

    @Test
    fun whatHasNowhereToStandIsSaidAndCanBeChanged() {
        val dol = File(root, "dolphin").apply { mkdirs() }
        fun dol(path: String, what: String) = File(dol, path).apply { parentFile!!.mkdirs(); writeText(what) }
        dol("Wii/title/00010004/524d4345/data/rksys.dat", "60 hours"); dol("Wii/title/00000001/x", "system"); dol("GC/EUR/Card A/melee.gci", "gc"); put("PSP/PSP/SAVEDATA/U1/D.BIN", "long"); put("PSP/PSP/SAVEDATA/U2/D.BIN", "two")
        assertEquals(4, RetroBag.sumOf(sh(RetroBag.sumScript(box.path, dol.path)))!!.games)
        val bag = bag(dolphin = dol.path)
        dol("Wii/title/00010004/524d4345/data/rksys.dat", "new"); File(dol, "GC").deleteRecursively(); put("PSP/PSP/SAVEDATA/U1/D.BIN", "short"); File(box, "PSP/PSP/SAVEDATA/U2").deleteRecursively()
        val plan = back(bag, dolphin = dol.path)
        assertEquals(listOf(2, 0, 0, 2), counts(plan)); assertEquals(setOf("RMCE", "U1"), plan.left.map { it.name }.toSet())
        assertEquals("new", File(dol, "Wii/title/00010004/524d4345/data/rksys.dat").readText()); assertEquals("short", said("PSP/PSP/SAVEDATA/U1/D.BIN"))
        assertEquals("gc", File(dol, "GC/EUR/Card A/melee.gci").readText()); assertEquals("two", said("PSP/PSP/SAVEDATA/U2/D.BIN"))
        // (the file's instead, in RetroArch's own folder too; the box's own kept)
        val own = File(root, "own").apply { mkdirs() }
        val list = File(app, "list").apply { writeText(RetroBag.lines(plan.left.flatMap { it.puts }, keep = 77L)) }
        assertEquals(2, RetroBag.putOf(sh(RetroBag.putScript(File(app, "in").path, list.path, box.path, dol.path, own = listOf(own.path)))))
        assertEquals("long", said("PSP/PSP/SAVEDATA/U1/D.BIN")); assertEquals("long", File(own, "PSP/PSP/SAVEDATA/U1/D.BIN").readText()); assertEquals("short", said("PSP/Earlier/Changed/77/PSP/SAVEDATA/U1/D.BIN"))
        assertEquals("60 hours", File(dol, "Wii/title/00010004/524d4345/data/rksys.dat").readText()); assertEquals("new", said("Dolphin/Earlier/Changed/77/Wii/title/00010004/524d4345/data/rksys.dat"))
    }

    @Test
    fun anythingElseIsRefused() {
        val zip = ByteArrayOutputStream().also { o -> java.util.zip.ZipOutputStream(o).use { z -> z.putNextEntry(java.util.zip.ZipEntry("SNES/Game.srm")); z.write(1); z.closeEntry() } }.toByteArray()
        assertNull(RetroBag.unpack(ByteArrayInputStream(zip), File(app, "x")) { n, _, _ -> n })
        assertNull(RetroBag.unpack(ByteArrayInputStream("not a zip".toByteArray()), File(app, "x")) { n, _, _ -> n })
        val out = ByteArrayOutputStream().also { o -> java.util.zip.ZipOutputStream(o).use { z -> for ((n, t) in listOf("people.txt" to "1=A", "SNES/../../../evil" to "x", "SNES/Ok.srm" to "ok")) { z.putNextEntry(java.util.zip.ZipEntry(n)); z.write(t.toByteArray()); z.closeEntry() } } }.toByteArray()
        assertEquals(setOf("SNES/Ok.srm"), RetroBag.unpack(ByteArrayInputStream(out), File(app, "x")) { n, _, _ -> n }!!.box.files.keys)
        assertTrue(!File(root, "evil").exists() && !File(app, "evil").exists())
    }

    /** What the stick's scripts do, run as they are: a copy a day, the last ones kept, a cut-off one never counted. */
    @Test
    fun theStickKeepsTheLastDaysAndGivesAnyOfThemBack() {
        val stick = File(box.parentFile, "It's a stick/Neon Tokyo saves").apply { parentFile!!.mkdirs() }
        val zip = File(box.parentFile, "stick.zip")
        fun there() = RetroBag.copiesOf(sh(RetroBag.stickList(stick.path)))
        fun keep(day: Int, games: Int, what: String, from: String = "a3f1", root: String? = null, mounts: String = "/proc/mounts"): String {
            zip.writeText(what)
            val (drop, spare) = RetroBag.stickPlan(there(), from, "2027-01-0$day", games, 3)
            return sh(RetroBag.stickKeep(zip.path, stick.path, RetroBag.copyName("2027-01-0$day", from, games), drop, spare, root, mounts)).trim()
        }
        for (d in 1..5) assertEquals("kept", keep(d, 40 + d, "day $d"))
        assertEquals(listOf(5, 4, 3), there().map { it.day.takeLast(1).toInt() })
        assertEquals("kept", keep(5, 46, "the same day again"))
        assertEquals(listOf(46, 44, 43), there().map { it.games })
        // (a box started over, and the same one with its saves gone: what was there stands)
        assertEquals("kept", keep(6, 1, "new box", from = "bbbb")); assertEquals("kept", keep(6, 2, "all gone"))
        assertEquals(listOf(46, 44, 43), there().filter { it.games > 2 }.map { it.games })
        File(stick, ".new").writeText("half")
        File(stick, "holiday.zip").writeText("somebody's own")
        val back = File(box.parentFile, "back.zip")
        assertEquals("fetched", sh(RetroBag.stickFetch(stick.path, there().first { it.games == 46 }.name, back.path, box.path)).trim().lines().last())
        assertEquals("the same day again", back.readText())
        assertEquals("not", sh(RetroBag.stickFetch(box.path, "Saves.zip", back.path, box.path)).trim())
        // (no room, and none to be made: nothing is lost for a copy that can't come)
        val full = "df() { echo 'a b'; echo '/dev/x 9 9 5 99% /'; }; " + RetroBag.stickKeep(zip.path, stick.path, "Saves 2027-01-07 (box a3f1, 47 games).zip", emptyList(), there().map { it.name }, null)
        val before = there().size
        assertEquals("full", sh(full).trim()); assertEquals(before, there().size)
        // (pulled out: nothing is written where it stood)
        val mounts = File(app, "mounts").apply { writeText("/dev/x /mnt/other vfat rw 0 0\n") }
        val was = stick.list()!!.toSet() - ".new"
        assertEquals("gone", keep(7, 50, "nowhere", root = "/mnt/media_rw/AB-12", mounts = mounts.path)); assertEquals(was, stick.list()!!.toSet() - ".new")
        mounts.appendText("/dev/y /mnt/media_rw/AB-12 vfat rw 0 0\n")
        assertEquals("kept", keep(7, 50, "there", root = "/mnt/media_rw/AB-12", mounts = mounts.path))
    }

    /** A game starts while a console is being copied: no more of it is, and nothing half is left. */
    @Test
    fun aCopyMakesWayForAGame() {
        put("PSP/PSP/SAVEDATA/U1/D.BIN", "long"); put("PSP/A game.state", "s")
        val out = File(app, "out"); val stop = File(app, "stop")
        assertTrue(sh(RetroBag.outScript(box.path, null, "PSP", out.path, app.path, stop.path)).trim().endsWith("bagged"))
        assertEquals("long", File(out, "PSP/PSP/SAVEDATA/U1/D.BIN").readText()); assertEquals("s", File(out, "PSP/A game.state").readText()); assertTrue(!File(out, ".list").exists())
        stop.writeText("")
        assertEquals("stopped", sh(RetroBag.outScript(box.path, null, "PSP", out.path, app.path, stop.path)).trim()); assertTrue(!out.exists())
    }

    @Test
    fun oneGameComesBackAlone() {
        put("SNES/Mario (USA).srm", "memory"); put("SNES/Mario (USA).state.auto", "left"); put("SNES/Mario (USA).state.who", "2"); put("SNES/Earlier/Mario (USA)/170.p0.srm", "day")
        put("SNES/Mario 2 (USA).srm", "two"); put("PSP/for2/PSP/SAVEDATA/ULUS1/DATA.BIN", "psp"); put("Dreamcast/Crazy.A1.bin", "vmu"); put("Dreamcast/Crazy.state.auto", "left"); put("Dreamcast/for2/Crazy.B1.bin", "vmu2")
        File(box, "PSP/for2/PSP/SAVEDATA/ULUS1/PARAM.SFO").writeBytes(sfo("TITLE" to "God of War", "SAVEDATA_TITLE" to "Chapter 4"))
        put("SNES/Earlier/Changed/9/Mario (USA).srm", "aside")
        assertEquals(setOf("SNES" to "Mario (USA)", "SNES" to "Mario 2 (USA)", "Dreamcast" to "Crazy"), RetroBag.namesOf(sh(RetroBag.sumScript(box.path))).toSet())
        val bag = bag()
        val units = RetroBag.unitsIn(onBox(bag))
        assertEquals(listOf("Dreamcast: Crazy", "PSP: God of War", "SNES: Mario", "SNES: Mario 2"), units.map { "${it.console}: ${it.name}" })
        box.deleteRecursively(); box.mkdirs()
        val plan = back(bag, only = units.first { it.name == "Mario" }.id)
        assertEquals(1, plan.games)
        assertEquals(setOf("SNES/Mario (USA).srm", "SNES/Mario (USA).state.auto", "SNES/Mario (USA).state.who", "SNES/Earlier/Mario (USA)/170.p0.srm"), box.walk().filter { it.isFile }.map { it.relativeTo(box).path }.toSet())
        back(bag, only = units.first { it.console == "PSP" }.id)
        assertEquals("psp", said("PSP/for2/PSP/SAVEDATA/ULUS1/DATA.BIN")); assertNull(said("SNES/Mario 2 (USA).srm"))
        back(bag, only = units.first { it.console == "Dreamcast" }.id)
        assertEquals(listOf("vmu", "left", "vmu2"), listOf("Crazy.A1.bin", "Crazy.state.auto", "for2/Crazy.B1.bin").map { said("Dreamcast/$it") })
    }

    /** A PSP save's PARAM.SFO with these words in it. */
    private fun sfo(vararg said: Pair<String, String>): ByteArray {
        val keys = said.joinToString("") { it.first + "\u0000" }.toByteArray(); val words = said.joinToString("") { it.second + "\u0000" }.toByteArray()
        val at = 20 + 16 * said.size
        val b = java.nio.ByteBuffer.allocate(at + keys.size + words.size).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        b.putInt(0x46535000).putInt(0x101).putInt(at).putInt(at + keys.size).putInt(said.size)
        var k = 0; var w = 0
        for ((key, word) in said) { b.putShort(k.toShort()).putShort(0x0204).putInt(word.length + 1).putInt(word.length + 1).putInt(w); k += key.length + 1; w += word.length + 1 }
        return b.put(keys).put(words).array()
    }
}
