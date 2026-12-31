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
        // and back again: where it was is kept still, as the save was only looked at
        assertEquals("set", sh(RetroSaveFiles.startAtScript(d.path, n, RetroSaveFiles.WAS)).lines().last())
        assertEquals("left", d.says("$n.state.auto"))
        assertEquals("left", d.says("$n.state.was"))
        assertNull(d.says("$n.state.was2"))
        d.deleteRecursively()
    }

    @Test
    fun oneSaveTriedAfterAnotherNeverCostsTheRealPlace() {
        val d = saves("G.state.auto" to "real", "G.state.auto.png" to "real picture", "G.srm" to "real battery", "G.state" to "quick", "G.state1" to "one", "G.state2" to "two")
        for (slot in listOf(1, 2, 0, 1, 2, 0)) {
            assertEquals("set", sh(RetroSaveFiles.startAtScript(d.path, "G", slot)))
            // (looked at for a while, and left: RetroArch writes where that was)
            java.io.File(d, "G.state.auto").writeText("a look at $slot")
            java.io.File(d, "G.srm").writeText("rolled back")
        }
        assertEquals("real", d.says("G.state.was"))
        assertEquals("real battery", d.says("G.state.was.srm"))
        assertNull(d.says("G.state.was2"))
        // back to it: its picture and the game's own save as they were
        assertEquals("set", sh(RetroSaveFiles.startAtScript(d.path, "G", RetroSaveFiles.WAS)))
        assertEquals(listOf("real", "real picture", "real battery"), listOf("G.state.auto", "G.state.auto.png", "G.srm").map { d.says(it) })
        // (the game's own save it took the place of stands beside it)
        assertEquals("rolled back", d.says("G.srm.before"))
        assertEquals(emptyList<String>(), d.list()!!.filter { it.startsWith(".going") })
        d.deleteRecursively()
    }

    @Test
    fun thePlacesReallyPlayedFromMoveOneStepBackEach() {
        val d = saves("G.state" to "quick", "G.state.auto" to "place 0")
        for (k in 1..5) {
            assertEquals("set", sh(RetroSaveFiles.startAtScript(d.path, "G", 0)))
            java.io.File(d, "G.state.from").setLastModified(System.currentTimeMillis() - 4_000_000)
            java.io.File(d, "G.state.auto").writeText("place $k")
        }
        assertEquals("set", sh(RetroSaveFiles.startAtScript(d.path, "G", 0)))
        assertEquals(listOf("place 5", "place 4", "place 3"), RetroSaveFiles.PLACES.map { d.says(RetroSaveFiles.stateName("G", it)) })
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
        // twice from the beginning, the second after a minute of it: the real place stands
        java.io.File(d, "G.state.auto").writeText("a minute in")
        assertEquals("aside", sh(RetroSaveFiles.asideScript(d.path, emptyList(), "G")))
        assertEquals("left", d.says("G.state.was"))
        // one that is only in the copy is set aside there
        val only = saves("G.state.auto" to "in the copy")
        assertEquals("aside", sh(RetroSaveFiles.asideScript(d.path, listOf(only.path), "G")))
        assertEquals("in the copy", only.says("G.state.was"))
        assertEquals("left", sh(RetroSaveFiles.asideScript("/no/such/place", emptyList(), "G")))
        d.deleteRecursively(); copy.deleteRecursively(); only.deleteRecursively()
    }

    private fun java.io.File.turn(from: Int, to: Int, copies: List<String> = emptyList()) = sh(RetroSaveFiles.handOverScript(path, "Kirby's G", from, to, copies = copies)).lines().last()

    @Test
    fun everyoneComesBackToTheirOwnPlace() {
        val n = "Kirby's G"
        val d = saves("$n.state.auto" to "one's", "$n.state.auto.png" to "one's picture", "$n.srm" to "one's battery", "$n.state1" to "slot")
        // (the second one has never played it: from its title, with the battery as it stands)
        assertEquals("yours", d.turn(1, 2))
        assertNull(d.says("$n.state.auto"))
        assertNull(d.says("$n.state.auto.png"))
        assertEquals("one's battery", d.says("$n.srm"))
        assertEquals(listOf("one's", "one's picture", "one's battery"), listOf("", ".png", ".srm").map { d.says("$n.state.by1$it") })
        java.io.File(d, "$n.state.auto").writeText("two's"); java.io.File(d, "$n.state.auto.png").writeText("two's picture"); java.io.File(d, "$n.srm").writeText("two's battery")
        // back to the first, and to the second again
        assertEquals("yours", d.turn(2, 1))
        assertEquals(listOf("one's", "one's picture", "one's battery"), listOf("$n.state.auto", "$n.state.auto.png", "$n.srm").map { d.says(it) })
        assertNull(d.says("$n.state.by1"))
        assertEquals("yours", d.turn(1, 2))
        assertEquals(listOf("two's", "two's picture", "two's battery"), listOf("$n.state.auto", "$n.state.auto.png", "$n.srm").map { d.says(it) })
        assertEquals("one's", d.says("$n.state.by1"))
        // (the slots are each one's own too)
        assertNull(d.says("$n.state1"))
        assertEquals("slot", d.says("$n.state.by1.q1"))
        assertEquals("yours", d.turn(2, 1))
        assertEquals("slot", d.says("$n.state1"))
        assertEquals(emptyList<String>(), d.list()!!.filter { it.startsWith(".") || ".turn" in it })
        d.deleteRecursively()
    }

    @Test
    fun goingOnFromAnothersPlaceLeavesItTheirs() {
        val n = "Kirby's G"
        val d = saves("$n.state.auto" to "one's", "$n.srm" to "one's battery", "$n.state.by2" to "two's", "$n.state.by2.srm" to "two's battery")
        assertEquals("yours", d.turn(1, 2))
        assertEquals("set", sh(RetroSaveFiles.startAtScript(d.path, n, RetroSaveFiles.by(1))).lines().last())
        assertEquals(listOf("one's", "one's battery"), listOf("$n.state.auto", "$n.srm").map { d.says(it) })
        assertEquals(listOf("one's", "one's battery"), listOf("$n.state.by1", "$n.state.by1.srm").map { d.says(it) })
        // (and one's own stands by)
        assertEquals("two's", d.says("$n.state.was"))
        assertEquals("two's battery", d.says("$n.state.was.srm"))
        d.deleteRecursively()
    }

    private val whole = arrayOf(
        "Kirby's G.state.auto" to "a", "Kirby's G.state.auto.png" to "ap", "Kirby's G.state" to "aq", "Kirby's G.state1" to "a1", "Kirby's G.state1.png" to "a1p",
        "Kirby's G.state.was" to "aw", "Kirby's G.state.was.srm" to "aws", "Kirby's G.srm" to "as",
        "Kirby's G.state.by2" to "b", "Kirby's G.state.by2.png" to "bp", "Kirby's G.state.by2.q" to "bq", "Kirby's G.state.by2.q1" to "b1", "Kirby's G.state.by2.srm" to "bs",
        "Kirby's G.state.by12" to "z", "Kirby's G 2.state.auto" to "other"
    )
    private fun java.io.File.all() = listFiles()!!.filter { it.isFile && !it.name.endsWith(".who") }.associate { it.name to it.readText().trim() }

    @Test
    fun aTurnCutOffAnywhereCostsNobodyAnything() {
        val after = saves(*whole).let { d -> assertEquals("yours", d.turn(1, 2)); d.all().also { d.deleteRecursively() } }
        assertEquals(listOf("b", "bp", "bq", "b1", "bs"), listOf(".state.auto", ".state.auto.png", ".state", ".state1", ".srm").map { after["Kirby's G$it"] })
        assertEquals(listOf("a", "ap", "aq", "a1", "a1p", "aw", "aws", "as"), listOf("", ".png", ".q", ".q1", ".q1.png", ".q.was", ".q.was.srm", ".srm").map { after["Kirby's G.state.by1$it"] })
        assertEquals("z", after["Kirby's G.state.by12"])
        assertEquals("other", after["Kirby's G 2.state.auto"])
        // (the power gone before each move in turn, here and in the copy; then asked again, as noted or as if it had been done)
        for (cut in 0..40) for (then in listOf(2, 1)) {
            val d = saves(*whole); val c = saves(*whole)
            sh("K=0; mv() { K=\$((K+1)); [ \$K -le $cut ] || exit 9; command mv \"\$@\"; }; " + RetroSaveFiles.handOverScript(d.path, "Kirby's G", 1, 2, copies = listOf(c.path)))
            assertEquals("yours", d.turn(1, then, listOf(c.path)))
            if (then == 1) assertEquals("yours", d.turn(1, 2, listOf(c.path)))
            assertEquals("cut at $cut, then $then", after, d.all())
            assertEquals("the copy, cut at $cut, then $then", after, c.all())
            d.deleteRecursively(); c.deleteRecursively()
        }
    }

    @Test
    fun theCopiesTurnToo() {
        val n = "Kirby's G"
        val d = saves("$n.state.auto" to "one's")
        // (a place that is only in the copy is kept there, never taken away)
        val c = saves("$n.state.auto" to "older", "$n.state2" to "only here")
        assertEquals("yours", d.turn(1, 2, listOf(c.path)))
        assertEquals(mapOf("$n.state.by1" to "older", "$n.state.by1.q2" to "only here"), c.all())
        assertEquals(mapOf("$n.state.by1" to "one's"), d.all())
        // (nobody has played it: no folder yet)
        assertEquals("yours", sh(RetroSaveFiles.handOverScript(d.path + "/none", n, 1, 2)))
        d.deleteRecursively(); c.deleteRecursively()
    }

    @Test
    fun theProofSaysSoWhereTheShellDoesAsMeant() {
        val d = saves("other.state" to "x")
        assertEquals("proven", sh(RetroSaveFiles.proofScript(d.path)).lines().last())
        assertEquals("no", sh("touch() { false; }; cp() { false; }; " + RetroSaveFiles.proofScript(d.path)).lines().last())
        assertEquals(listOf("other.state"), d.list()!!.toList())
        assertEquals("later", sh(RetroSaveFiles.proofScript(d.path + "/none")))
        d.deleteRecursively()
    }

    @Test
    fun whatStandsAsideHasItsOwnNameAndIsForgottenAlone() {
        assertEquals("G.state.by3", RetroSaveFiles.stateName("G", RetroSaveFiles.aside(3, RetroSaveFiles.AUTO)))
        assertEquals(listOf("G.state.by3.q", "G.state.by3.q9", "G.state.by12.q.was2"), listOf(3 to 0, 3 to 9, 12 to -3).map { (p, s) -> RetroSaveFiles.stateName("G", RetroSaveFiles.aside(p, s)) })
        val d = saves("G.state" to "one's", "G.state.by2.q" to "two's", "G.state.by2.q.was" to "w", "G.state.by2.q.was.srm" to "ws", "G.state.by2.srm" to "battery")
        assertEquals("forgotten", sh(RetroSaveFiles.forgetScript(listOf(d.path), "G", RetroSaveFiles.ALL_SLOTS.map { RetroSaveFiles.aside(2, it) })))
        assertEquals(mapOf("G.state" to "one's", "G.state.by2.srm" to "battery"), d.all())
        d.deleteRecursively()
    }

    @Test
    fun aPersonsPlaceHasAFileOfItsOwn() {
        assertEquals("G.state.by1", RetroSaveFiles.stateName("G", RetroSaveFiles.by(1)))
        assertEquals("G.state.by98", RetroSaveFiles.stateName("G", RetroSaveFiles.by(98)))
        assertEquals(98, RetroSaveFiles.personOf(RetroSaveFiles.by(98)))
        for (s in RetroSaveFiles.ALL_SLOTS) assertNull(RetroSaveFiles.personOf(s))
        assertEquals(RetroSaveFiles.by(3), RetroSaveFiles.parse("slot|${RetroSaveFiles.by(3)}|1700000000|\ndone").single().slot)
    }
}
