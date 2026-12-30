package com.lumera.app.youtube

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Made-up names only (Mira Vale, Paper Lanterns, Lantern Show). */
class SongMatchTest {
    private val by = listOf("Mira Vale")

    @Test
    fun anotherTakeOfTheSongIsTheSameSong() {
        assertTrue(SongMatch.same("Mira Vale - Paper Lanterns (Official Video)", by, "Paper Lanterns (Live 2019)"))
        assertTrue(SongMatch.same("Paper Lanterns (2009 Remaster)", by, "Paper Lanterns"))
    }

    @Test
    fun sizesRatesAndLengthsDoNotSplitTakes() {
        assertTrue(SongMatch.same("Paper Lanterns", by, "Paper Lanterns (1080p 60fps)"))
        assertTrue(SongMatch.same("Paper Lanterns", by, "Paper Lanterns 8D Audio"))
        assertTrue(SongMatch.same("Paper Lanterns", by, "Paper Lanterns 1 Hour Loop"))
    }

    @Test
    fun episodesAndPartsOfASeriesAreNotTheSame() {
        assertFalse(SongMatch.same("Lantern Trip Day 1", by, "Lantern Trip Day 2"))
        assertFalse(SongMatch.same("Lantern Show EP10", by, "Lantern Show EP11"))
        assertFalse(SongMatch.same("Lantern Show S01E02", by, "Lantern Show S01E03"))
        assertFalse(SongMatch.same("Lantern Trip Part2", by, "Lantern Trip Part3"))
    }

    @Test
    fun episodeNumbersCountInTheirOrder() {
        assertFalse(SongMatch.same("Lantern Show S01E02", by, "Lantern Show S02E01"))
    }

    @Test
    fun codecsAndShortYearsAreNotEpisodeNumbers() {
        assertTrue(SongMatch.same("Paper Lanterns", by, "Paper Lanterns (MP3)"))
        assertTrue(SongMatch.same("Paper Lanterns '86", by, "Paper Lanterns"))
    }

    @Test
    fun numbersGluedToLettersAndLeadingZerosReadAlike() {
        assertTrue(SongMatch.same("Lantern Show S01E02", by, "Lantern Show S1E2 (HD)"))
    }

    @Test
    fun differentShortYearsAreDifferentSongsAndAShortYearAloneIsATitle() {
        assertFalse(SongMatch.same("Lantern Summer of '69", by, "Lantern Summer of '89"))
        assertTrue(SongMatch.same("Lantern Summer of '69", by, "Lantern Summer Of '69 (Official Video)"))
        assertTrue(SongMatch.same("'39", by, "'39 (2011 Remaster)"))
        assertFalse(SongMatch.same("'39", by, "Paper Lanterns"))
    }

    @Test
    fun aLiveTakeAddingItsYearIsStillTheSong() {
        assertTrue(SongMatch.same("Lantern Summer of '69", by, "Lantern Summer of '69 (Live '85)"))
        assertFalse(SongMatch.same("Lantern Summer of '69", by, "Lantern Summer of '89 (Live '91)"))
    }

    @Test
    fun aTitleOfOnlyTheChannelsNameMatchesNothing() {
        assertFalse(SongMatch.same("Mira Vale", by, "Mira Vale - Paper Lanterns"))
    }
}
