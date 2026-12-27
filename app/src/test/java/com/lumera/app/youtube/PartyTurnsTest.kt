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
    fun whoeverAddsAsTheirSongPlaysWaitsForOneOnly() {
        // S's song plays, and M has thirty waiting: S's next is second, not third
        assertEquals(1, PartyTurns.slot(listOf("M", "M", "M"), "S", playing = "S"))
        // and all night so: each time S adds as their own plays, M has had one in between
        assertEquals(1, PartyTurns.slot(listOf("M", "S", "M", "M"), "E", playing = "S"))
        assertEquals(2, PartyTurns.slot(listOf("M", "E", "M", "E"), "S", playing = "S"))
    }

    @Test
    fun aLineIsDealtAnew() {
        // thirty of M's, E's one behind them, M's playing: E's goes first
        val q = listOf("M", "M", "M", "E", "S", "E")
        val order = PartyTurns.deal(q, playing = "M")
        assertEquals(listOf("E", "S", "M", "E", "M", "M"), order.map { q[it] })
        // each keeps their own in the order they came
        assertEquals(listOf(0, 1, 2), order.filter { q[it] == "M" })
    }

    @Test
    fun aNameIsFitForTheWall() {
        assertEquals("Moa", PartyWords.clean("  M\u200Boa\u202E ", 24))
        assertEquals("", PartyWords.clean("\u200B\u2060\u3164 ", 24))
        assertEquals("Ola Berg", PartyWords.clean("Ola\n\t  Berg", 24))
        // (a name with its marks, and no tower of them)
        assertEquals("A\u0301b", PartyWords.clean("A\u0301b", 24))
        assertEquals("A\u0301\u0301b", PartyWords.clean("A\u0301\u0301\u0301\u0301\u0301b", 24))
        // (never half a picture)
        assertEquals("ab\uD83C\uDF89", PartyWords.clean("ab\uD83C\uDF89\uD83C\uDF89", 3))
        // (a picture and a thousand joiners is a picture)
        assertEquals("\uD83C\uDF89", PartyWords.clean("\uD83C\uDF89" + "\u200D".repeat(1_000), 24))
        assertEquals("\uD83D\uDC69\u200D\uD83D\uDE80", PartyWords.clean("\uD83D\uDC69\u200D\uD83D\uDE80", 24))
    }

    @Test
    fun aLongSongIsTwoTurns() {
        val quarter = PartyTurns.weight(15 * 60_000L)
        assertEquals(2, quarter)
        assertEquals(1, PartyTurns.weight(4 * 60_000L))
        assertEquals(1, PartyTurns.weight(0L))
        assertEquals(1, PartyTurns.weight(10 * 60_000L))
        // an hour's mix is an hour of the room's evening
        assertEquals(6, PartyTurns.weight(60 * 60_000L))
        assertEquals(7, PartyTurns.weight(60 * 60_000L + 1))
        assertEquals(12, PartyTurns.weight(9 * 60 * 60_000L))
        // A's quarter of an hour waits first, then A's next: B gets two in before that one
        val q = mutableListOf<String?>("A", "A")
        val w = mutableListOf(quarter, 1)
        repeat(3) { val at = PartyTurns.slot(q, "B", weights = w); q.add(at, "B"); w.add(at, 1) }
        assertEquals(listOf("A", "B", "B", "A", "B"), q)
    }

    @Test
    fun theLastRoundIsPlannedByHalfHoursThenWhole() {
        val zone = java.time.ZoneId.of("Europe/Stockholm")
        fun at(h: Int, m: Int, day: Int = 26) = java.time.ZonedDateTime.of(2026, 12, day, h, m, 0, 0, zone).toInstant().toEpochMilli()
        val now = at(21, 30)
        assertEquals(listOf(at(22, 0), at(22, 30), at(23, 0), at(23, 30), at(0, 0, 27), at(0, 30, 27), at(1, 0, 27), at(2, 0, 27), at(3, 0, 27), at(4, 0, 27), at(5, 0, 27)), PartyPlan.hours(now, zone))
        // ten to ten: ten o'clock is too near to plan for
        assertEquals(at(22, 30), PartyPlan.hours(at(21, 50), zone).first())
        // OK steps through them, then none again
        assertEquals(at(22, 0), PartyPlan.next(0L, now, zone))
        assertEquals(at(22, 30), PartyPlan.next(at(22, 0), now, zone))
        assertEquals(0L, PartyPlan.next(at(5, 0, 27), now, zone))
    }

    @Test
    fun aWordSaidBeforeIsNotHeardAgain() {
        val now = 1_798_311_600_000L
        val id = now.toString(36) + ".k3j9d"
        assertEquals(now, MessageTime.of(id))
        // a page from before the ids had a time in them
        assertEquals(0L, MessageTime.of("k3j9dx81ab"))
        assertEquals(false, MessageTime.stale(now, 0L))
        assertEquals(false, MessageTime.stale(now - 2_000L, now))
        assertEquals(true, MessageTime.stale(now - 60_000L, now))
        assertEquals(true, MessageTime.stale(0L, now))
    }

    @Test
    fun aLongSongPlayingCountsToo() {
        // A's long one plays: B has two songs before A's next
        assertEquals(1, PartyTurns.slot(listOf("B", "A"), "B", playing = "A", playingWeight = 2))
    }
}
