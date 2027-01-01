package com.lumera.app.os

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.After
import org.junit.Test
import java.io.File

/** Each script run by a real shell, on folders of its own. */
class RetroVaultTest {
    private val root = java.nio.file.Files.createTempDirectory("vault").toFile()
    private val own = File(root, "own/SNES").apply { mkdirs() }
    private val copy = File(root, "copy").apply { mkdirs() }
    private val kept = File(copy, "SNES/Earlier/It's a Game")
    private val day = 1_700_000_000L / 86_400 * 86_400
    @After fun gone() { root.deleteRecursively() }

    private fun sh(script: String): String {
        val p = ProcessBuilder("/bin/sh", "-c", script).start()
        val out = p.inputStream.readBytes().decodeToString()
        val err = p.errorStream.readBytes().decodeToString()
        p.waitFor()
        // (chcon and fsync are the box's, not here)
        assertTrue(err, err.lines().all { it.isBlank() || "chcon" in it || "fsync" in it })
        return out.trim()
    }
    private fun sync(restore: Boolean = false) = sh(RetroStage.savesSync("p", copy.path, restore).replace("/data/data/p/neon/saves", own.parent) + "echo synced")
    private fun own(end: String, bytes: ByteArray, at: Long) = File(own, "It's a Game$end").apply { writeBytes(bytes); setLastModified(at * 1000) }
    private fun state(what: String, whole: Boolean = true) = "RASTATE".toByteArray() + byteArrayOf(1) + "MEM ".toByteArray() + what.toByteArray() + (if (whole) "END ".toByteArray() + ByteArray(4) else ByteArray(0))
    private fun File.of(end: String) = File(this, "It's a Game$end")

    @Test
    fun eachNewMemoryIsKeptOneForEachWhileAndTheLatest() {
        own(".srm", "a".toByteArray(), day + 100); sync()
        assertEquals(listOf("${day + 100}.p0.srm"), kept.list()!!.sorted())
        own(".srm", "b".toByteArray(), day + 200); sync()
        own(".srm", "c".toByteArray(), day + 300); sync()
        assertEquals(listOf("${day + 100}.p0.srm", "${day + 300}.p0.srm"), kept.list()!!.sorted())
        own(".srm", "d".toByteArray(), day + 86_400 + 5); sync()
        // (the same again is nothing new)
        own(".srm", "d".toByteArray(), day + 86_400 + 50); sync()
        assertEquals(listOf("a", "c", "d"), kept.listFiles()!!.sortedBy { it.name }.map { it.readText() })
    }

    @Test
    fun aLongEveningsSavesAreAllToFindButNotEachMinutes() {
        for (i in 0..18) { own(".srm", "v$i".toByteArray(), day + i * 600); sync() }
        val at = kept.list()!!.map { (it.substringBefore('.').toLong() - day) / 60 }.sorted()
        assertEquals(0L, at.first()); assertEquals(180L, at.last())
        assertTrue("$at", at.dropLast(1).zipWithNext().all { (a, b) -> b - a in 40..60 })
    }

    @Test
    fun aSaveInTheGameAfterWhereItWasLeftOpensAtItsTitle() {
        own(".srm", "one".toByteArray(), day); own(".state.auto", state("left"), day + 5); own(".state.auto.png", "p".toByteArray(), day + 5); own(".state.was", state("before"), day - 900); sync()
        // twenty minutes on, saved in the game, and the power goes: where it was left still has "one" in it
        own(".srm", "two".toByteArray(), day + 1200)
        assertTrue("newer SNES/It's a Game.srm" in sync(restore = true))
        assertEquals("two", own.of(".srm").readText())
        assertEquals("two", File(copy, "SNES").of(".srm").readText())
        assertTrue(!own.of(".state.auto").exists() && !File(copy, "SNES").of(".state.auto").exists())
        assertTrue(own.of(".state.was").readBytes().contentEquals(state("left")))
        assertEquals("one", own.of(".state.was.srm").readText())
        assertEquals("p", own.of(".state.was.png").readText())
        assertTrue(own.of(".state.was2").readBytes().contentEquals(state("before")))
        // (said once, and it stays so)
        assertEquals("synced", sync(restore = true))
        assertTrue(!own.of(".state.auto").exists())
    }

    @Test
    fun leftAsItShouldBeItOpensWhereItWas() {
        own(".srm", "one".toByteArray(), day); own(".state.auto", state("a"), day + 5); sync()
        own(".state.auto", state("b"), day + 900); own(".srm", "two".toByteArray(), day + 903)
        assertEquals("synced", sync(restore = true))
        assertTrue(own.of(".state.auto").readBytes().contentEquals(state("b")))
        assertTrue(File(copy, "SNES").list()!!.none { it == ".new" })
    }

    @Test
    fun whatAConsoleKeepsInFoldersOfItsOwnIsCopiedAndPutBack() {
        val psp = File(own.parentFile, "PSP/for2/PSP/SAVEDATA/ULES 1/DATA.BIN").apply { parentFile!!.mkdirs(); writeText("her's"); setLastModified(day * 1000) }
        sync()
        val c = File(copy, "PSP/for2/PSP/SAVEDATA/ULES 1/DATA.BIN")
        assertEquals("her's", c.readText())
        // cut off: the copy stands, and comes back where it is gone
        psp.writeText(""); psp.setLastModified((day + 9) * 1000); sync()
        assertEquals("her's", c.readText())
        File(own.parentFile, "PSP").deleteRecursively(); sync(restore = true)
        assertEquals("her's", psp.readText())
        // (and the days kept beside the copies never go into RetroArch's own folder)
        own(".srm", "a".toByteArray(), day); sync(); sync(restore = true)
        assertTrue(!File(own, "Earlier").exists())
    }

    @Test
    fun theLastOfEachDayIsWorthARowAndAllOfTheLatest() {
        val d = 86_400_000L; val now = 100 * d + 1000
        assertEquals(listOf(100 * d + 5, 100 * d + 2, 99 * d + 7, 99 * d, 97 * d + 9, 90 * d), RetroVault.worth(listOf(100 * d + 5, 100 * d + 2, 99 * d + 7, 99 * d, 97 * d + 9, 97 * d + 1, 90 * d), now))
    }

    @Test
    fun aMemoryFromBeforeThereWereAnyIsKeptAsTheFirst() {
        File(copy, "SNES").mkdirs()
        File(copy, "SNES/It's a Game.srm").apply { writeText("old"); setLastModified((day + 1) * 1000) }
        own(".srm", "new".toByteArray(), day + 90_000); sync()
        assertEquals(listOf("old", "new"), kept.listFiles()!!.sortedBy { it.name }.map { it.readText() })
    }

    @Test
    fun onlySoManyAreKeptEachPersonsApart() {
        own(".state.who", "2".toByteArray(), day)
        for (i in 0 until RetroVault.MOST + 5) { own(".srm", "v$i".toByteArray(), day + i * 86_400); sync() }
        assertEquals(RetroVault.MOST, kept.list()!!.size)
        assertTrue(kept.list()!!.all { it.endsWith(".p2.srm") })
        assertEquals("v5", kept.listFiles()!!.minByOrNull { it.name }!!.readText())
        own(".state.who", "1".toByteArray(), day); own(".srm", "mine".toByteArray(), day + 90 * 86_400); sync()
        assertEquals(RetroVault.MOST + 1, kept.list()!!.size)
    }

    @Test
    fun theScreenItWasLeftAtGoesWithItNotOneFromLongBefore() {
        own(".state.auto.png", "png".toByteArray(), day + 90); own(".srm", "a".toByteArray(), day + 100); sync()
        assertEquals("png", File(kept, "${day + 100}.p0.png").readText())
        own(".srm", "b".toByteArray(), day + 90_000); sync()
        assertTrue(!File(kept, "${day + 90_000}.p0.png").exists())
        val out = sh(RetroVault.script(own.path, File(copy, "SNES").path, "It's a Game", "It's a Game", listOf(1, 0), pictures = true))
        val found = RetroSaveFiles.parse(out)
        assertTrue(RetroSaveFiles.whole(out))
        // (what the game has in it now is no earlier one)
        assertEquals(listOf(RetroVault.slot(day + 100)), found.map { it.slot })
        assertEquals("png", java.util.Base64.getDecoder().decode(found.single().picture).decodeToString())
        assertEquals(day + 100, RetroVault.secondsOf(found.single().slot))
    }

    @Test
    fun whatAPowerCutLeftHalfWrittenIsTakenFromTheCopy() {
        own(".srm", "good".toByteArray(), day); own(".state", state("one"), day); own(".state.auto", state("left"), day + 5); sync()
        // cut off: the memory is all empty bytes, the quick save ends in the middle, the auto one is empty
        own(".srm", ByteArray(512) { if (it % 2 == 0) 0 else -1 }, day + 50); own(".state", state("two", whole = false), day + 50); own(".state.auto", ByteArray(0), day + 50)
        assertEquals("synced", sync())
        assertEquals("good", File(copy, "SNES").of(".srm").readText())
        assertTrue(File(copy, "SNES").of(".state").readBytes().contentEquals(state("one")))
        val said = sync(restore = true)
        assertTrue(said, "healed SNES/It's a Game.srm" in said)
        assertEquals("good", own.of(".srm").readText())
        assertTrue(own.of(".state").readBytes().contentEquals(state("one")))
        assertTrue(own.of(".state.auto").readBytes().contentEquals(state("left")))
        assertEquals(listOf("$day.p0.srm"), kept.list()!!.toList())
    }

    @Test
    fun aMomentOlderThanTheGamesOwnSaveNeverTakesThatBack() {
        own(".srm", "one".toByteArray(), day); own(".state.auto", state("left"), day + 5); sync()
        own(".srm", "two".toByteArray(), day + 400); own(".state.auto", state("cut", whole = false), day + 410)
        sync(restore = true); sync(restore = true)
        assertEquals("two", own.of(".srm").readText())
        assertTrue(!own.of(".state.auto").exists())
        assertTrue(own.of(".state.was").readBytes().contentEquals(state("left")))
    }

    @Test
    fun whatIsWholeIsNeverTakenForBroken() {
        for ((end, bytes) in listOf(".srm" to ByteArray(64).also { it[63] = 0x21 }, ".state" to "#RZIPv1#x".toByteArray(), ".state1" to "an old one".toByteArray(), ".state.who" to "2\n".toByteArray(), ".sav" to "ds".toByteArray())) {
            own(end, "before".toByteArray(), day); sync()
            own(end, bytes, day + 10); sync(restore = true)
            assertTrue(end, own.of(end).readBytes().contentEquals(bytes) && File(copy, "SNES").of(end).readBytes().contentEquals(bytes))
        }
    }

    @Test
    fun startingFromAnEarlierDayLosesNeitherWhereItWasNorItsMemory() {
        own(".srm", "mon".toByteArray(), day); sync()
        own(".srm", "tue".toByteArray(), day + 86_400); own(".state.auto", state("tue"), day + 86_400); own(".state.auto.png", "p".toByteArray(), day + 86_400); sync()
        own(".srm", "wed".toByteArray(), day + 2 * 86_400)
        val c = File(copy, "SNES")
        assertEquals("not", sh(RetroVault.startScript(own.path, c.path, "It's a Game", RetroVault.slot(day + 7), listOf(1, 0))))
        assertEquals("wed", own.of(".srm").readText())
        // (another's isn't one's own)
        assertEquals("not", sh(RetroVault.startScript(own.path, c.path, "It's a Game", RetroVault.slot(day), listOf(2))))
        assertEquals("set", sh(RetroVault.startScript(own.path, c.path, "It's a Game", RetroVault.slot(day), listOf(1, 0))))
        assertEquals("mon", own.of(".srm").readText())
        assertEquals("wed", own.of(".state.was.srm").readText())
        assertTrue(!own.of(".state.auto").exists() && !c.of(".state.auto").exists())
        assertEquals(listOf("mon", "tue", "wed"), kept.listFiles()!!.filter { it.extension == "srm" }.sortedBy { it.name }.map { it.readText() })
        // and it is the one RetroArch opens next time too
        sync(restore = true)
        assertEquals("mon", own.of(".srm").readText())
        assertTrue(!own.of(".state.auto").exists())
        assertEquals("mon", c.of(".srm").readText())
        // back to where it was, as it was
        assertEquals("set", sh(RetroSaveFiles.startAtScript(own.path, "It's a Game", RetroSaveFiles.WAS)))
        assertEquals("wed", own.of(".srm").readText())
        assertTrue(own.listFiles()!!.none { it.name.startsWith(".mem") || it.name.startsWith(".going") })
    }

    @Test
    fun aDsGamesOwnFileGoesWithItsPerson() {
        own(".sav", "mine".toByteArray(), day); own(".state.auto", state("a"), day)
        assertEquals("yours", sh(RetroSaveFiles.handOverScript(own.path, "It's a Game", 1, 2)))
        assertEquals("mine", own.of(".state.by1.sav").readText())
        own(".sav", "hers".toByteArray(), day + 5)
        assertEquals("yours", sh(RetroSaveFiles.handOverScript(own.path, "It's a Game", 2, 1)))
        assertEquals("mine", own.of(".sav").readText())
        assertEquals("hers", own.of(".state.by2.sav").readText())
        assertNull(own.of(".state.by1.sav").takeIf { it.exists() })
    }
}
