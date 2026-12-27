package com.lumera.app.youtube

import org.junit.Assert.assertEquals
import org.junit.Test

/** Neon Tokyo OS: what the party's last card says of the night. */
class PartyOverTest {
    @Test
    fun theNightInOneLine() {
        assertEquals("14 songs played.", partyOverLine(14, emptyList()))
        assertEquals("5 songs played. Moa added some of them.", partyOverLine(5, listOf("Moa")))
        assertEquals("9 songs played. Moa and Erik added theirs.", partyOverLine(9, listOf("Moa", "Erik")))
        assertEquals("9 songs played. Moa, Erik and 2 more added theirs.", partyOverLine(9, listOf("Moa", "Erik", "Sara", "Lea")))
    }

    @Test fun whoPickedWhatIsCountedTheMostFirst() {
        val songs = listOf("a", "b", "c", "d", "e")
        assertEquals(listOf("Moa" to 2, "Erik" to 1, "Sara" to 1), partyTally(songs, mapOf("a" to "Sara", "b" to "Moa", "c" to "Moa", "e" to "Erik", "z" to "Erik")))
        assertEquals(emptyList<Pair<String, Int>>(), partyTally(songs, mapOf("a" to "")))
    }

    @Test fun aNightsLengthIsSaidRoundly() {
        assertEquals("14 songs", partyLength(14, 0L))
        assertEquals("14 songs in 58 min", partyLength(14, 58 * 60_000L))
        assertEquals("31 songs in 2 h 10 min", partyLength(31, 128 * 60_000L))
        assertEquals("31 songs in 2 h", partyLength(31, 118 * 60_000L))
    }

    @Test fun aNightEndsWithItsLastSongNotWhenTheRoomClosed() {
        val min = 60_000L
        val t = 1_000_000_000L
        assertEquals(t to 14 * min, partySpan(listOf(t to 5 * min, t + 5 * min to 5 * min, t + 10 * min to 4 * min), t + 300 * min))
        // (ended in the middle of a song)
        assertEquals(t to 11 * min, partySpan(listOf(t to 5 * min, t + 10 * min to 4 * min), t + 11 * min))
        // (last night's room still open: tonight's beginning, and no length)
        assertEquals(t to 0L, partySpan(listOf(t - 1_200 * min to 4 * min, t to 4 * min, t + 4 * min to 4 * min), t + 9 * min))
        assertEquals(0L to 0L, partySpan(listOf(0L to 4 * min), t))
    }
}
