package com.lumera.app.livetv

import org.junit.Assert.assertEquals
import org.junit.Test

class OsChannelLettersTest {
    @Test
    fun `a name's first three letters`() {
        assertEquals("HOC", osChannelLetters("Hockey Live"))
        assertEquals("NOR", osChannelLetters("Nordic Sport"))
        assertEquals("TV4", osChannelLetters("TV4"))
    }

    @Test
    fun `a number in the name is kept with the first letter`() {
        assertEquals("N24", osChannelLetters("News 24"))
        assertEquals("K5", osChannelLetters("Kanal 5"))
    }

    @Test
    fun `letters that read as a label become the words' initials`() {
        assertEquals("NW", osChannelLetters("New World"))
        assertEquals("TS", osChannelLetters("Top Sport"))
        assertEquals("", osChannelLetters("  "))
    }
}
