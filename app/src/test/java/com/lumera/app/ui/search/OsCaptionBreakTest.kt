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

    @Test
    fun cutsALongCaptionInItsMiddle() {
        assertEquals("Home Alone 2:\n\u2026 New York", osMiddleCut("Home Alone 2:", "Lost in New York", 10))
        assertEquals("Back to the\n\u2026 Part III", osMiddleCut("Back to the", "Future Part III", 10))
        assertEquals("Spider-Man:\n\u2026 New Day", osMiddleCut("Spider-Man:", "Brand New Day", 9))
    }

    @Test
    fun leavesTheEndCutWhereTheMiddleCanNotGo() {
        assertEquals(null, osMiddleCut("Mary Poppins", "Supercalifragilistic", 9))
        assertEquals(null, osMiddleCut("A", "Longestwordever Twowordsatleast", 9))
        // (an end too short to tell anything: the end cut keeps "The Empire S…")
        assertEquals(null, osMiddleCut("Star Wars:", "The Empire Strikes Back", 12))
        // (never a typed word cut out: "funny 90" found it by "Funny")
        assertEquals("The '90s:\n\u2026 and Loud", osMiddleCut("The '90s:", "Funny and Loud", 10))
        assertEquals(null, osMiddleCut("The '90s:", "Funny and Loud", 10, typed = "funny 90"))
        assertEquals("Home Alone 2:\n\u2026 New York", osMiddleCut("Home Alone 2:", "Lost in New York", 10, typed = "funny 90s films under two hours"))
    }
}
