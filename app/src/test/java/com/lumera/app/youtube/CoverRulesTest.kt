package com.lumera.app.youtube

import org.junit.Assert.assertEquals
import org.junit.Test

class CoverRulesTest {
    @Test
    fun aSongKeepsItsNameOverTheUploadsLongerTitle() {
        assertEquals("Bohemian Rhapsody", CoverRules.keepSong("Bohemian Rhapsody", "Queen – Bohemian Rhapsody (Official Video Remastered)"))
        assertEquals("Queen", CoverRules.keepSong("Queen", "Queen Official"))
        assertEquals("Queen", CoverRules.keepSong("Queen", "QueenVEVO"))
    }

    @Test
    fun anotherNameOrNoneTakesTheAnswer() {
        // Nothing known yet, or a different song: YouTube's answer
        assertEquals("Under Pressure", CoverRules.keepSong("", "Under Pressure"))
        assertEquals("Under Pressure", CoverRules.keepSong("Bohemian Rhapsody", "Under Pressure"))
        // No answer: what was known
        assertEquals("Bohemian Rhapsody", CoverRules.keepSong("Bohemian Rhapsody", null))
        assertEquals("Bohemian Rhapsody", CoverRules.keepSong("Bohemian Rhapsody", "  "))
    }

    @Test
    fun theQueryStillSplitsArtistAndSong() {
        assertEquals("Queen" to "Bohemian Rhapsody", CoverRules.query("Queen - Bohemian Rhapsody (Official Video Remastered)", "Queen Official"))
    }
}
