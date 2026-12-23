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
        assertEquals("Long W\u2026", osCutTitle("The Long Winter", 6))
        assertEquals("Hour\u2026", osCutTitle("An Hour Before", 4))
    }

    @Test
    fun moreThanTheArticleKeepsIt() {
        assertEquals("The Lon\u2026", osCutTitle("The Long Winter", 7))
    }
}
