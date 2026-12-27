package com.lumera.app.youtube.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** A search that names an episode by its number brings that episode first. */
class EpisodeAskedTest {
    @Test
    fun theEpisodeByItsNumberAndItsShow() {
        val asked = episodeAsked("harbour days part 7")!!
        assertTrue(isEpisode("Harbour Days - Part 7: The Boat", asked))
        assertTrue(isEpisode("Harbour Days, del 7", asked))
        assertFalse(isEpisode("Harbour Days - Part 17", asked))
        assertFalse(isEpisode("Paper Lanterns - Part 7", asked))
        assertFalse(isEpisode("Harbour Days, all of it", asked))
    }

    @Test
    fun theSeasonCountsOnceItIsSaid() {
        assertTrue(isEpisode("Paper Lanterns S2E5 The Bridge", episodeAsked("paper lanterns s2e5")!!))
        assertFalse(isEpisode("Paper Lanterns S1E5 The Bridge", episodeAsked("paper lanterns s2e5")!!))
        assertTrue(isEpisode("Paper Lanterns S1E5 The Bridge", episodeAsked("paper lanterns episode 5")!!))
    }

    @Test
    fun wordsWithoutANumberAskForNoEpisode() {
        assertNull(episodeAsked("harbour days"))
        assertNull(episodeAsked("part 7"))
        assertNotNull(episodeAsked("harbour days episode 3"))
    }

    @Test
    fun theNumberMayComeFirst() {
        assertTrue(isEpisode("Harbour Days - Part 7: The Boat", episodeAsked("part 7 of harbour days")!!))
        assertTrue(isEpisode("Harbour Days, del 7", episodeAsked("del 7 av harbour days")!!))
        assertFalse(isEpisode("Harbour Days - Part 17", episodeAsked("part 7 of harbour days")!!))
        assertNull(episodeAsked("7 ways to tie a knot"))
    }

    @Test
    fun aLineIsWholeBeforeARowOfItsOwn() {
        assertEquals(3, afterLines(listOf(1, 1, 1, 1, 1), 1))
        // (a wide one takes a line, and what is left of the one before it)
        assertEquals(4, afterLines(listOf(3, 1, 1, 1, 1), 2))
        assertEquals(2, afterLines(listOf(1, 1), 3))
    }
}
