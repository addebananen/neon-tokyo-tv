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
}
