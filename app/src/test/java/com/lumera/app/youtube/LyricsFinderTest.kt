package com.lumera.app.youtube

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** A song found by a line of its words (made-up ones). */
class LyricsFinderTest {
    private val lines = listOf("The kettle's on the harbour wall", "", "I counted nine umbrellas", "and none of them were mine")

    @Test fun aLineIsFoundHoweverItIsTyped() {
        assertEquals(0, LyricsFinder.lineWith(lines, LyricsFinder.bare("the kettles on the harbour")))
        assertEquals(2, LyricsFinder.lineWith(lines, LyricsFinder.bare("Counted nine UMBRELLAS")))
    }

    @Test fun andOneThatRunsOnIntoTheNext() {
        assertEquals(2, LyricsFinder.lineWith(lines, LyricsFinder.bare("nine umbrellas and none of them")))
        // (over the empty line of a pause as well)
        assertEquals(0, LyricsFinder.lineWith(lines, LyricsFinder.bare("harbour wall I counted")))
        assertEquals(-1, LyricsFinder.lineWith(lines, LyricsFinder.bare("nine umbrellas on the wall")))
    }

    @Test fun aNameIsNoLine() {
        assertFalse(LyricsFinder.isLine(LyricsFinder.bare("Mira Vale")))
        assertTrue(LyricsFinder.isLine(LyricsFinder.bare("nine umbrellas on the wall")))
    }
}
