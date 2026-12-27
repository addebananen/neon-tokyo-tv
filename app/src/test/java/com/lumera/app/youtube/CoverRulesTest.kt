package com.lumera.app.youtube

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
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
    fun oneSongInTwoUploadsIsOneSong() {
        assertTrue(CoverRules.sameSong("Paper Lanterns", "Mira Vale", "Mira Vale - Paper Lanterns (Official Video)", "MiraValeVEVO"))
        assertTrue(CoverRules.sameSong("Paper Lanterns", "Mira Vale - Topic", "Mira Vale & Ola Berg - Paper Lanterns", "Harbour Records"))
        // another take of it, another's song of that name, or words nobody can place: not the same
        assertFalse(CoverRules.sameSong("Paper Lanterns", "Mira Vale", "Mira Vale - Paper Lanterns (Live in Oslo)", "MiraValeVEVO"))
        assertFalse(CoverRules.sameSong("Paper Lanterns (Night Remix)", "Mira Vale", "Paper Lanterns", "Mira Vale"))
        assertFalse(CoverRules.sameSong("Paper Lanterns", "Mira Vale", "Paper Lanterns", "Ola Berg"))
        assertFalse(CoverRules.sameSong("Paper Lanterns", "", "Paper Lanterns", ""))
        // a song with such a word for its name is itself in both
        assertTrue(CoverRules.sameSong("Live Wires", "Mira Vale", "Mira Vale - Live Wires (Official Audio)", "Mira Vale"))
    }

    @Test
    fun aDuetLooksUpItsLeadArtistOnly() {
        assertEquals("Queen" to "Under Pressure", CoverRules.query("Queen and David Bowie - Under Pressure (Official Video)", "Queen Official"))
        assertEquals("Queen", CoverRules.lead("Queen & David Bowie"))
        assertEquals("Simon", CoverRules.lead("Simon and Garfunkel"))
        // "and" before a word that is not a name stays part of the band's name
        assertEquals("Florence and the Machine", CoverRules.lead("Florence and the Machine"))
        assertEquals("Artist", CoverRules.lead("Artist x Other"))
        assertEquals("Artist", CoverRules.lead("Artist with Other"))
    }

    @Test
    fun anotherArtistInsideADuetsNameIsNotTheSongsArtist() {
        assertEquals(false, CoverRules.sameArtist("David Bowie", "Queen"))
        assertEquals(true, CoverRules.sameArtist("Queen", "Queen"))
        assertEquals(true, CoverRules.sameArtist("Simon & Garfunkel", "Simon"))
        assertEquals(false, CoverRules.sameArtist("Paul Simon", "Simon"))
    }

    @Test
    fun compilationsAndBoxSetsAreKnown() {
        assertEquals(true, CoverRules.COMPILATION.containsMatchIn("A New Career in a New Town [1977 - 1982]"))
        assertEquals(true, CoverRules.COMPILATION.containsMatchIn("Greatest Hits II"))
        assertEquals(false, CoverRules.COMPILATION.containsMatchIn("Hot Space"))
        assertEquals(false, CoverRules.COMPILATION.containsMatchIn("A Night at the Opera"))
    }

    @Test
    fun theQueryStillSplitsArtistAndSong() {
        assertEquals("Queen" to "Bohemian Rhapsody", CoverRules.query("Queen - Bohemian Rhapsody (Official Video Remastered)", "Queen Official"))
    }

    /** A duo's whole name is asked first, and a catalogue's longer name holding the lead counts (function critic round 22). */
    @Test
    fun aDuosWholeNameIsKeptForTheAsk() {
        assertEquals("Hall & Oates", CoverRules.fullArtist("Hall & Oates - Rich Girl (Official Video)", "HallAndOatesVEVO"))
        assertEquals("Hall" to "Rich Girl", CoverRules.query("Hall & Oates - Rich Girl (Official Video)", "HallAndOatesVEVO"))
        assertTrue(CoverRules.namesLead("Daryl Hall & John Oates", "Hall"))
        assertFalse(CoverRules.namesLead("David Bowie", "Queen"))
        // (every one of the duo named, never the lead's solo records: function critic round 23)
        assertTrue(CoverRules.namesAll("Daryl Hall & John Oates", "Hall & Oates"))
        assertFalse(CoverRules.namesAll("Paul Simon", "Simon & Garfunkel"))
        assertTrue(CoverRules.namesAll("Florence + the Machine", "Florence and the Machine"))
        assertEquals(CoverRules.plainTitle("Bohemian Rhapsody"), CoverRules.plainTitle("Bohemian Rhapsody (Official Video Remastered)"))
    }
}
