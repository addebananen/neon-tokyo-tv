package com.lumera.app.jam

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** What is the player's own: a song that lets go of its help as it is learnt, and a knock of theirs. */
class JamOwnTest {
    @Test fun helpGoesOneThingAtATime() {
        val h = LetGo()
        val seen = (1..13).map { h.round(); h.stage }
        assertEquals(listOf(0, 0, 1, 1, 1, 1, 2, 2, 2, 2, 2, 3, 3), seen)
    }

    @Test fun oneMissTakesNothing() {
        val h = LetGo(12)
        h.missed(true); h.met(); h.missed(true); h.met()
        assertEquals(3, h.stage)
        assertEquals(12, h.clean)
    }

    @Test fun twoMissesBringItBackUntilTheNextWholeRound() {
        val h = LetGo(12)
        h.missed(true); h.missed(true)
        assertEquals(0, h.stage)
        // (more of them take no more: one bad evening is one step)
        h.missed(true); h.missed(true)
        assertEquals(11, h.clean)
        h.round()
        assertEquals(3, h.stage)
    }

    @Test fun listeningTakesNothing() {
        val h = LetGo(7)
        repeat(8) { h.missed(false) }
        assertEquals(7, h.clean)
        h.round()
        assertEquals(2, h.stage)
    }

    private val own = Knock.of("28:0,31:300,33:620")!!
    private fun played(vararg n: Pair<Int, Int>) = n.map { Knock.Note(it.first, it.second / 1000f) }

    @Test fun knockIsKnownAgainByHand() {
        assertTrue(own.fits(played(28 to 0, 31 to 300, 33 to 620)))
        // (never the same twice: a little late, a little faster, an octave up)
        assertTrue(own.fits(played(28 to 0, 31 to 345, 33 to 650)))
        assertTrue(own.fits(played(28 to 0, 31 to 255, 33 to 530)))
        assertTrue(own.fits(played(40 to 0, 43 to 300, 45 to 620)))
    }

    @Test fun otherNotesOrAnotherRhythmAreNot() {
        assertFalse(own.fits(played(28 to 0, 31 to 300, 34 to 620)))
        assertFalse(own.fits(played(28 to 0, 31 to 300)))
        assertFalse(own.fits(played(28 to 0, 31 to 600, 33 to 760)))
        assertFalse(own.fits(played(28 to 0, 31 to 300, 33 to 1600)))
    }

    @Test fun whatCanStillBecomeIt() {
        assertTrue(own.begins(played(28 to 0, 31 to 300)))
        assertFalse(own.begins(played(28 to 0, 30 to 300)))
        assertFalse(own.begins(played(28 to 0, 31 to 300, 33 to 620, 35 to 900)))
    }

    @Test fun oneNoteInEvenTimeIsNone() {
        assertTrue(Knock(played(28 to 0, 28 to 300, 28 to 610)).plain)
        // (a rhythm, or another note in it, is enough)
        assertFalse(Knock(played(28 to 0, 28 to 200, 28 to 700)).plain)
        assertFalse(Knock(played(28 to 0, 28 to 300, 31 to 600)).plain)
    }

    @Test fun keptAndRead() {
        assertEquals("28:0,31:300,33:620", Knock.of(own.line())?.line())
        assertNull(Knock.of(null)); assertNull(Knock.of("")); assertNull(Knock.of("28:0,31:300"))
        assertNull(Knock.of("rubbish"))
    }
}
