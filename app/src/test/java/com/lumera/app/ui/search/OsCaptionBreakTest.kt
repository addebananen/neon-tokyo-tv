package com.lumera.app.ui.search

import org.junit.Assert.assertEquals
import org.junit.Test

class OsCaptionBreakTest {

    @Test
    fun breaksAfterTheColonWhenBothHalvesFit() {
        assertEquals("Dune:\nPart Three", osCaptionBreak("Dune: Part Three"))
        assertEquals("Dune:\nPart Two", osCaptionBreak("Dune: Part Two"))
    }

    @Test
    fun leavesLongHalvesAndShortNamesAlone() {
        assertEquals("Spider-Man: Across the Spider-Verse", osCaptionBreak("Spider-Man: Across the Spider-Verse"))
        assertEquals("Dune", osCaptionBreak("Dune"))
        assertEquals("Up: Again", osCaptionBreak("Up: Again"))
        assertEquals("The Lord of the Rings", osCaptionBreak("The Lord of the Rings"))
    }
}
