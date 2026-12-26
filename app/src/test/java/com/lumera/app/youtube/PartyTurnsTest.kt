package com.lumera.app.youtube

import org.junit.Assert.assertEquals
import org.junit.Test

class PartyTurnsTest {
    /** Adds [name]'s song where the turns put it, the way the party does. */
    private fun MutableList<String?>.then(name: String): MutableList<String?> { add(PartyTurns.slot(this, name), name); return this }

    @Test
    fun oneGuestKeepsTheirOrder() {
        val q = mutableListOf<String?>().then("A").then("A").then("A")
        assertEquals(listOf("A", "A", "A"), q)
    }

    @Test
    fun aLateGuestWaitsForOneSongNotAll() {
        val q = mutableListOf<String?>().then("A").then("A").then("A").then("B")
        assertEquals(listOf("A", "B", "A", "A"), q)
    }

    @Test
    fun roundsStayRounds() {
        val q = mutableListOf<String?>().then("A").then("A").then("A").then("B").then("C").then("B").then("A")
        assertEquals(listOf("A", "B", "C", "A", "B", "A", "A"), q)
    }

    @Test
    fun theHostCountsAsOneOfThem() {
        val q = mutableListOf<String?>(null, null).then("A")
        assertEquals(listOf(null, "A", null), q)
    }

    @Test
    fun whoeverPlaysHasHadTheirTurn() {
        // A's song plays and one more of A's waits: B, who has heard nothing yet, goes before it
        assertEquals(0, PartyTurns.slot(listOf("A"), "B", playing = "A"))
        // and A's next goes after B's first
        assertEquals(2, PartyTurns.slot(listOf("B", "A"), "A", playing = "A"))
        // the TV's own song is nobody's turn
        assertEquals(1, PartyTurns.slot(listOf("A"), "B", playing = null))
    }

    @Test
    fun aLongSongIsTwoTurns() {
        val quarter = PartyTurns.weight(15 * 60_000L)
        assertEquals(2, quarter)
        assertEquals(1, PartyTurns.weight(4 * 60_000L))
        assertEquals(1, PartyTurns.weight(0L))
        // A's quarter of an hour waits first, then A's next: B gets two in before that one
        val q = mutableListOf<String?>("A", "A")
        val w = mutableListOf(quarter, 1)
        repeat(3) { val at = PartyTurns.slot(q, "B", weights = w); q.add(at, "B"); w.add(at, 1) }
        assertEquals(listOf("A", "B", "B", "A", "B"), q)
    }

    @Test
    fun aLongSongPlayingCountsToo() {
        // A's long one plays: B has two songs before A's next
        assertEquals(1, PartyTurns.slot(listOf("B", "A"), "B", playing = "A", playingWeight = 2))
    }
}
