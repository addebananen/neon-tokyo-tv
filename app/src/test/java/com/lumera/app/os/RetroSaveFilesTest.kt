package com.lumera.app.os

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RetroSaveFilesTest {

    @Test
    fun savesAreNamedAsRetroArchNamesThem() {
        val base = RetroSaveFiles.base("/storage/emulated/0/Download/Neon Tokyo Games/SNES/Super Mario World (USA).sfc")
        assertEquals("Super Mario World (USA)", base)
        assertEquals("Super Mario World (USA).state", RetroSaveFiles.stateName(base, 0))
        assertEquals("Super Mario World (USA).state2", RetroSaveFiles.stateName(base, 2))
        assertEquals("Super Mario World (USA).state.auto", RetroSaveFiles.stateName(base, RetroSaveFiles.AUTO))
        assertEquals("Where you left it", RetroSaveFiles.slotName(RetroSaveFiles.AUTO))
        assertEquals("Quick save", RetroSaveFiles.slotName(0))
    }

    @Test
    fun theScriptAsksForEverySlotAndItsPicture() {
        val s = RetroSaveFiles.script("/storage/emulated/0/Download/Neon Tokyo Games/Saves", "Kirby's Adventure (USA)")
        assertTrue(s.startsWith("d='/storage/emulated/0/Download/Neon Tokyo Games/Saves'; "))
        // (a quote in a game's name stays inside its quotes)
        assertTrue(s.contains("'Kirby'\\''s Adventure (USA).state.auto'"))
        assertTrue(s.contains("'Kirby'\\''s Adventure (USA).state3'"))
        assertTrue(s.contains("base64 -w 0"))
        assertTrue(s.endsWith("echo done"))
    }

    @Test
    fun theAnswerIsReadNewestFirst() {
        val out = "slot|0|1700000000|iVBORw0KGgo=\nslot|-1|1700000600|\nslot|2|1690000000|abc\ngarbage\ndone\n"
        val found = RetroSaveFiles.parse(out)
        assertEquals(listOf(-1, 0, 2), found.map { it.slot })
        assertEquals(1_700_000_600_000L, found[0].at)
        assertNull(found[0].picture)
        assertEquals("iVBORw0KGgo=", found[1].picture)
    }

    @Test
    fun whenASaveWasMadeIsSaidPlainly() {
        val now = 1_766_400_000_000L // a Monday, 10:40 UTC
        assertEquals("Just now", RetroSaveFiles.whenSaid(now - 20_000L, now))
        assertEquals("12 min ago", RetroSaveFiles.whenSaid(now - 12 * 60_000L, now))
        assertTrue(RetroSaveFiles.whenSaid(now - 3 * 3_600_000L, now).startsWith("Today "))
        assertTrue(RetroSaveFiles.whenSaid(now - 26 * 3_600_000L, now).startsWith("Yesterday "))
        assertEquals(3, RetroSaveFiles.whenSaid(now - 3 * 86_400_000L, now).substringBefore(' ').length)
        assertEquals("22 Nov", RetroSaveFiles.whenSaid(now - 30 * 86_400_000L, now))
    }

    @Test
    fun aSaveIsAskedAfterByItsTimeAlone() {
        val s = RetroSaveFiles.stampScript("/data/data/com.retroarch.aarch64/neon/saves", "Kirby's Adventure (USA)", 0)
        assertTrue(s.contains("'Kirby'\\''s Adventure (USA).state'"))
        assertFalse(s.contains("base64"))
        assertEquals(1_766_400_001_000L, RetroSaveFiles.parseStamp("noise\nat|1766400001\n"))
        assertEquals(0L, RetroSaveFiles.parseStamp("at|0"))
        assertNull(RetroSaveFiles.parseStamp("refused"))
    }

    @Test
    fun aSaveCountsFromTheSecondItWasAskedFor() {
        val asked = 1_766_400_001_640L
        // (the file's time keeps whole seconds: made the same second counts, the one before doesn't)
        assertTrue(RetroSaveFiles.madeSince(1_766_400_001_000L, asked))
        assertTrue(RetroSaveFiles.madeSince(1_766_400_003_000L, asked))
        assertFalse(RetroSaveFiles.madeSince(1_766_400_000_000L, asked))
        assertFalse(RetroSaveFiles.madeSince(0L, asked))
    }

    @Test
    fun theLightLookAsksForNoPictures() {
        val s = RetroSaveFiles.script("/saves", "Tetris", pictures = false)
        assertFalse(s.contains("base64"))
        assertTrue(s.endsWith("echo done"))
    }

    @Test
    fun anAnswerCutOffIsNotTheWholeAnswer() {
        assertTrue(RetroSaveFiles.whole("slot|0|1700000000|\ndone\n"))
        assertTrue(RetroSaveFiles.whole("done"))
        assertFalse(RetroSaveFiles.whole("slot|0|1700000000|iVBO"))
        assertFalse(RetroSaveFiles.whole(""))
    }

    @Test
    fun forgettingTakesTheSlotsAndLeavesTheGamesOwnSave() {
        val s = RetroSaveFiles.forgetScript(listOf("/a", "/a", "/b"), "Kirby's Adventure (USA)", listOf(RetroSaveFiles.AUTO, 2), stop = "com.retroarch")
        assertTrue(s.contains("am force-stop 'com.retroarch'; "))
        assertTrue(s.contains("rm -f '/a'/'Kirby'\\''s Adventure (USA).state.auto' '/a'/'Kirby'\\''s Adventure (USA).state.auto'.png; [ ! -e "))
        assertTrue(s.contains("'/b'/'Kirby'\\''s Adventure (USA).state2'"))
        assertEquals(4, Regex("rm -f").findAll(s).count())
        assertFalse(s.contains(".srm"))
        // (said gone only when it is)
        assertTrue(s.endsWith("&& echo forgotten || echo left"))
    }

    private fun sh(script: String): String =
        ProcessBuilder("sh", "-c", script).redirectErrorStream(false).start().let { p -> p.inputStream.bufferedReader().readText().also { p.waitFor() } }.trim()

    private fun saves(vararg files: Pair<String, String>): java.io.File = java.nio.file.Files.createTempDirectory("saves").toFile().also { d ->
        for ((name, words) in files) java.io.File(d, name).writeText(words)
    }

    private fun java.io.File.says(name: String): String? = java.io.File(this, name).takeIf { it.exists() }?.readText()

    @Test
    fun goingBackToASaveKeepsWhereItWasLeft() {
        val n = "Kirby's Adventure (USA)"
        val d = saves("$n.state.auto" to "left", "$n.state.auto.png" to "left picture", "$n.state1" to "one", "$n.state1.png" to "one picture")
        assertEquals("set", sh(RetroSaveFiles.startAtScript(d.path, n, 1)).lines().last())
        assertEquals("one", d.says("$n.state.auto"))
        assertEquals("one picture", d.says("$n.state.auto.png"))
        assertEquals("left", d.says("$n.state.was"))
        assertEquals("left picture", d.says("$n.state.was.png"))
        // (the slot itself is as it was)
        assertEquals("one", d.says("$n.state1"))
        // and back again: the two trade places
        assertEquals("set", sh(RetroSaveFiles.startAtScript(d.path, n, RetroSaveFiles.WAS)).lines().last())
        assertEquals("left", d.says("$n.state.auto"))
        assertEquals("one", d.says("$n.state.was"))
        d.deleteRecursively()
    }

    @Test
    fun aSaveThatIsNotThereChangesNothing() {
        val d = saves("G.state.auto" to "left")
        assertEquals("not", sh(RetroSaveFiles.startAtScript(d.path, "G", 3)))
        assertEquals("not", sh(RetroSaveFiles.startAtScript("/no/such/place", "G", 3)))
        assertEquals("left", d.says("G.state.auto"))
        assertEquals(1, d.list()!!.size)
        d.deleteRecursively()
    }

    @Test
    fun fromTheBeginningSetsWhereItWasLeftAside() {
        val d = saves("G.state.auto" to "left", "G.state.auto.png" to "picture", "G.state" to "quick")
        val copy = saves("G.state.auto" to "left before")
        assertEquals("aside", sh(RetroSaveFiles.asideScript(d.path, listOf(copy.path), "G")))
        assertNull(d.says("G.state.auto"))
        assertEquals("left", d.says("G.state.was"))
        assertEquals("quick", d.says("G.state"))
        assertNull(copy.says("G.state.auto"))
        assertEquals("aside", sh(RetroSaveFiles.asideScript(d.path, emptyList(), "G")))
        assertEquals("left", d.says("G.state.was"))
        d.deleteRecursively(); copy.deleteRecursively()
    }
}
