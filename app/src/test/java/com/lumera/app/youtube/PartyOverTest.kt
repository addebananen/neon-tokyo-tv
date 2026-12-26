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
}
