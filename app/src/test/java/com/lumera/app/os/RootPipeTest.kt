package com.lumera.app.os

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The kept-open root shell, run against a plain sh (what Magisk's su gives once it said yes). */
class RootPipeTest {
    private val pipes = mutableListOf<RootPipe>()

    private fun pipe(cmd: List<String> = listOf("sh")) = RootPipe(ProcessBuilder(cmd).start()).also { pipes += it }

    @After
    fun close() = pipes.forEach { it.close() }

    private fun done(a: RootAnswer): RootAnswer.Done {
        assertTrue("expected an answer, got $a", a is RootAnswer.Done)
        return a as RootAnswer.Done
    }

    @Test
    fun manyCommandsGoThroughOneShell() {
        val p = pipe()
        repeat(5) { i ->
            val a = done(p.exec("echo game $i", 5_000))
            assertEquals(0, a.code)
            assertEquals("game $i\n", a.out)
        }
        assertTrue(p.alive())
    }

    @Test
    fun outputKeepsItsLinesAsSuDashCGaveThem() {
        val p = pipe()
        assertEquals("abc\n", done(p.exec("printf abc", 5_000)).out)
        assertEquals("a\n\n", done(p.exec("printf 'a\\n\\n'", 5_000)).out)
        assertEquals("", done(p.exec("true", 5_000)).out)
        assertEquals("", done(p.exec("printf '\\n'", 5_000)).out.trim())
        assertEquals("it's \"quoted\" \$HOME\n", done(p.exec("printf '%s\\n' \"it's \\\"quoted\\\" \\\$HOME\"", 5_000)).out)
    }

    @Test
    fun aFailedCommandGivesItsCodeAndLeavesTheShellUsable() {
        val p = pipe()
        val a = done(p.exec("echo half; echo oops >&2; exit 3", 5_000))
        assertEquals(3, a.code)
        assertEquals("half\n", a.out)
        // exit and cd in one command touch nothing of the next
        done(p.exec("cd /; exit 0", 5_000))
        assertEquals("ok\n", done(p.exec("echo ok", 5_000)).out)
    }

    @Test
    fun aCommandCannotReadTheNextOne() {
        val p = pipe()
        // cat on the shell's own input would swallow what comes after; it reads /dev/null instead
        assertEquals(0, done(p.exec("cat", 5_000)).code)
        assertEquals("next\n", done(p.exec("echo next", 5_000)).out)
    }

    @Test
    fun muchOnStderrDoesNotStallTheShell() {
        val p = pipe()
        val a = done(p.exec("i=0; while [ \$i -lt 3000 ]; do echo 'line of noise on stderr' >&2; i=\$((i+1)); done; echo end", 15_000))
        assertEquals("end\n", a.out)
        assertEquals("after\n", done(p.exec("echo after", 5_000)).out)
    }

    @Test
    fun aSlowCommandRunsOutOfTime() {
        val p = pipe()
        assertTrue(p.exec("sleep 5", 300) is RootAnswer.Late)
    }

    @Test
    fun suSayingNoEndsThePipeWithItsWords() {
        val p = pipe(listOf("sh", "-c", "echo 'su: uid 10123 not allowed to su' >&2; exit 1"))
        // (gone before the command was written, or while it waited: either way with su's words)
        val err = when (val a = p.exec("echo hi", 5_000)) {
            is RootAnswer.Gone -> a.err
            is RootAnswer.Unsent -> a.err
            else -> "answered: $a"
        }
        assertTrue(err, err.contains("not allowed"))
    }

    @Test
    fun aClosedShellIsNotUsedAgain() {
        val p = pipe()
        p.close()
        assertFalse(p.alive())
        val a = p.exec("echo hi", 2_000)
        assertTrue("expected unsent or gone, got $a", a is RootAnswer.Unsent || a is RootAnswer.Gone)
    }
}
