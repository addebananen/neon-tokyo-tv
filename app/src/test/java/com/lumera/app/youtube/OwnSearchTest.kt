package com.lumera.app.youtube

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.TimeZone

/** What the search finds among what was watched here ([OwnSearch]) and how it says when. */
class OwnSearchTest {
    @Test fun findsByTheStartsOfWords() {
        assertEquals(3, OwnSearch.finds("paper lan", "Paper Lanterns (Live)", "Mira Vale"))
        assertEquals(2, OwnSearch.finds("lanterns", "Paper Lanterns (Live)", "Mira Vale"))
        assertEquals(1, OwnSearch.finds("mira paper", "Paper Lanterns (Live)", "Mira Vale"))
        assertEquals(0, OwnSearch.finds("antern", "Paper Lanterns (Live)", "Mira Vale"))
        assertEquals(0, OwnSearch.finds("paper boats", "Paper Lanterns (Live)", "Mira Vale"))
    }

    @Test fun marksAndSignsDontMatter() {
        assertTrue(OwnSearch.finds("sodra bjorn", "Södra Björn: Hamnen", "Ola Berg") > 0)
        assertTrue(OwnSearch.finds("södra", "Sodra - hamnen", "Ola Berg") > 0)
    }

    @Test fun twoLettersSayTooLittle() {
        assertEquals(0, OwnSearch.finds("pa", "Paper Lanterns", "Mira Vale"))
        assertTrue(OwnSearch.finds("\u6771\u4EAC", "\u65E5\u672C\u6771\u4EAC", "") > 0)
    }

    @Test fun saysTheDay() {
        val zone = TimeZone.getTimeZone("UTC")
        val now = 1_767_225_600_000L - 6 * 3_600_000L // 31 Dec 2025, 18:00
        val day = 24 * 3_600_000L
        assertEquals("today", KeptPages.dayWas(now - 3_600_000L, now, zone))
        assertEquals("yesterday", KeptPages.dayWas(now - day, now, zone))
        assertEquals("Sunday", KeptPages.dayWas(now - 3 * day, now, zone))
        assertEquals("21 Dec", KeptPages.dayWas(now - 10 * day, now, zone))
        assertEquals("26 Nov 2024", KeptPages.dayWas(now - 400 * day, now, zone))
    }
}
