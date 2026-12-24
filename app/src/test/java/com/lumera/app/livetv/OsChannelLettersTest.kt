package com.lumera.app.livetv

import org.junit.Assert.assertEquals
import org.junit.Test

class OsChannelLettersTest {
    @Test
    fun `two words or more wear their initials`() {
        assertEquals("HL", osChannelLetters("Hockey Live"))
        assertEquals("NS", osChannelLetters("Nordic Sport"))
        assertEquals("NW", osChannelLetters("New World"))
        assertEquals("TS", osChannelLetters("Top Sport"))
    }

    @Test
    fun `one word keeps its first three, a short one whole`() {
        assertEquals("TV4", osChannelLetters("TV4"))
        assertEquals("KIDS", osChannelLetters("Kids"))
        assertEquals("SPO", osChannelLetters("Sportkanalen"))
    }

    @Test
    fun `a number in the name is kept with the first letter`() {
        assertEquals("N24", osChannelLetters("News 24"))
        assertEquals("K5", osChannelLetters("Kanal 5"))
        assertEquals("N1", osChannelLetters("Neon One"))
    }

    @Test
    fun `initials that read as a word fall back to the first word's letters`() {
        assertEquals("NEO", osChannelLetters("Neon Ok"))
        assertEquals("", osChannelLetters("  "))
    }
}
