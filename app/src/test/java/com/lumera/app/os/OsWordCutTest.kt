package com.lumera.app.os

import org.junit.Assert.assertEquals
import org.junit.Test

class OsWordCutTest {
    @Test
    fun cutsOnAWholeWord() {
        // the layout ran out after "three": that word goes so the dots fit
        assertEquals("one two\u2026", osWordCut("one two three four", 13))
        // ran out inside a word: the part shown goes with it
        assertEquals("one two\u2026", osWordCut("one two three four", 10))
    }

    @Test
    fun dropsPunctuationBeforeTheDots() {
        assertEquals("Paul learns\u2026", osWordCut("Paul learns, then he flees", 17))
    }

    @Test
    fun keepsTextThatFits() {
        assertEquals("short", osWordCut("short", 5))
        assertEquals("short", osWordCut("short", 9))
    }
}
