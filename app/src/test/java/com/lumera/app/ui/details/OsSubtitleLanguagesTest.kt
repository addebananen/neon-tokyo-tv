package com.lumera.app.ui.details

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OsSubtitleLanguagesTest {
    @Test fun mostOfferedFirstInWords() {
        assertEquals("Swedish, English, Danish", osSubtitleLanguages(listOf("swe", "eng", "sv", "dan", null, "")))
    }

    @Test fun atMostFour() {
        assertEquals(4, osSubtitleLanguages(listOf("sv", "en", "da", "fi", "no"))!!.split(", ").size)
    }

    @Test fun noneSaysNothing() {
        assertNull(osSubtitleLanguages(listOf(null, " ")))
    }
}
