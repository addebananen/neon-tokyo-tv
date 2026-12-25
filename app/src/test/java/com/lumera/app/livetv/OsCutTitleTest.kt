package com.lumera.app.livetv

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OsCutTitleTest {

    @Test
    fun aTitleThatFitsIsLeftAlone() {
        assertNull(osCutTitle("Overtime", 8))
    }

    @Test
    fun theDotsComeRightAfterTheLastLetter() {
        assertEquals("Paper\u2026", osCutTitle("Paper Moon Nights", 6))
    }

    @Test
    fun aLeadingArticleAloneGivesWayToTheRest() {
        assertEquals("Long\u2026", osCutTitle("The Long Winter", 4))
        assertEquals("Long\u2026", osCutTitle("The Long Winter", 6))
        assertEquals("Hour\u2026", osCutTitle("An Hour Before", 4))
    }

    @Test
    fun theArticleAloneAsAWholeWordGivesWayToo() {
        assertEquals("Long\u2026", osCutTitle("The Long Winter", 7))
    }

    @Test
    fun cutAtAWholeWord() {
        // (critic film round 43: "Ocean D…", "Dune: Pa…", "Football Tonig…")
        assertEquals("Ocean\u2026", osCutTitle("Ocean Deep", 7))
        assertEquals("Dune: Part\u2026", osCutTitle("Dune: Part Two", 12))
        assertEquals("Dune\u2026", osCutTitle("Dune: Part Two", 8))
        assertEquals("Football\u2026", osCutTitle("Football Tonight", 14))
        // (one long word is cut inside it, not left blank)
        assertEquals("Overt\u2026", osCutTitle("Overtime", 5))
    }
}
