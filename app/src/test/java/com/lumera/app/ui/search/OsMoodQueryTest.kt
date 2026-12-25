package com.lumera.app.ui.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OsMoodQueryTest {

    @Test
    fun aWishIsReadWhole() {
        val m = osMoodOf("funny 90s films under two hours")!!
        assertEquals(listOf("Comedy"), m.genres)
        assertEquals("movie", m.type)
        assertEquals(1990, m.fromYear)
        assertEquals(1999, m.toYear)
        assertEquals(120, m.maxMinutes)
        assertEquals(listOf("Comedy", "1990s", "Under 2 h", "Films"), m.words)
    }

    @Test
    fun moreWaysOfSayingIt() {
        assertEquals(listOf("Romance", "Comedy"), osMoodOf("romantic comedies from the 80's")!!.genres)
        assertEquals(1980, osMoodOf("romantic comedies from the 80's")!!.fromYear)
        assertEquals("series", osMoodOf("scary series")!!.type)
        assertEquals(listOf("Science Fiction"), osMoodOf("show me sci-fi movies")!!.genres)
        assertEquals("movie", osMoodOf("show me sci-fi movies")!!.type)
        assertEquals(90, osMoodOf("a thriller under 90 minutes")!!.maxMinutes)
        assertEquals(2010, osMoodOf("2010s crime shows")!!.fromYear)
        assertEquals(listOf("Under 100 min"), osMoodOf("something short and funny")!!.words.filter { it.startsWith("Under") })
        assertEquals(listOf("1980s", "Films"), osMoodOf("eighties films")!!.words)
    }

    @Test
    fun aTitleIsNoWish() {
        assertNull(osMoodOf("dune"))
        assertNull(osMoodOf("love actually"))
        assertNull(osMoodOf("space jam"))
        assertNull(osMoodOf("the office"))
        assertNull(osMoodOf("films"))
        assertNull(osMoodOf("90s"))
        assertNull(osMoodOf("90"))
    }

    @Test
    fun aBareDecadeIsReadAsSoonAsItIsTyped() {
        assertEquals(listOf("Comedy", "1990s"), osMoodOf("funny 90")!!.words)
        assertEquals(listOf("Comedy", "1980s", "Films"), osMoodOf("funny 1980 films")!!.words)
        assertEquals(listOf("Comedy", "2000s"), osMoodOf("comedy 00")!!.words)
        // (and from its first digit, while it is typed)
        assertEquals(listOf("Comedy", "1990s"), osMoodOf("funny 9")!!.words)
        assertNull(osMoodOf("9"))
        // (a length's number being typed stays one)
        assertEquals(listOf("Comedy", "Films"), osMoodOf("funny films under 90")!!.words)
    }

    @Test
    fun aWishIsReadAsItIsTyped() {
        assertEquals(listOf("Comedy", "1990s", "Films"), osMoodOf("funny 90s films under")!!.words)
        assertEquals(listOf("Comedy", "1990s", "Films"), osMoodOf("funny 90s films under tw")!!.words)
        assertEquals(listOf("Comedy", "1990s", "Films"), osMoodOf("funny 90s films less than 9")!!.words)
        assertEquals(listOf("Comedy", "1990s"), osMoodOf("funny 90s fil")!!.words)
        assertEquals(listOf("Comedy", "1990s", "Films"), osMoodOf("funny 90s films unde")!!.words)
        assertEquals(listOf("Comedy", "1990s", "Films"), osMoodOf("funny 90s films les")!!.words)
        // (a half word after one thing alone is still a title being typed)
        assertNull(osMoodOf("horror ho"))
        assertNull(osMoodOf("funny films under the"))
        assertEquals(listOf("tense", "films"), osUnfinishedLengthOff(listOf("tense", "films", "under", "2")))
        assertEquals(listOf("under", "the", "skin"), osUnfinishedLengthOff(listOf("under", "the", "skin")))
    }

    @Test
    fun lengthWords() {
        assertEquals("Under 2 h", osLengthWord(120))
        assertEquals("Under 90 min", osLengthWord(90))
        assertEquals("Under 100 min", osLengthWord(100))
        assertEquals("Under 2 h 30 min", osLengthWord(150))
    }
}
