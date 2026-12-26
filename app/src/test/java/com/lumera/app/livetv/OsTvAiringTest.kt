package com.lumera.app.livetv

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OsTvAiringTest {

    private val utc = java.util.TimeZone.getTimeZone("UTC")

    @Test
    fun listingsWriteOneNameAlike() {
        assertEquals(osTitleKey("Dune: Part Two"), osTitleKey("DUNE - Part Two (2024)"))
        assertEquals(osTitleKey("Fast & Furious"), osTitleKey("Fast and Furious"))
    }

    @Test
    fun theFirstLetterIsNeverAFalseNo() {
        for (name in listOf("Dune: Part Two", "(2024) Dune", "\"Fast\" & Furious", "& Juliet", "...And Justice", "2 Fast 2 Furious", "Äkta människor", "  Up", "(500) Days of Summer")) {
            assertEquals(name, true, mayBegin(name, osTitleKey(name).first()))
        }
        assertEquals(false, mayBegin("News at Ten", 'd'))
        assertEquals(false, mayBegin("", 'd'))
    }

    @Test
    fun sayWhenItAirs() {
        val now = 1_766_570_400_000L // 2025-12-24 10:00 UTC, a Wednesday
        assertEquals("21:00", osAiringWhen(now + 11 * 3_600_000L, now, utc))
        assertEquals("Tomorrow 21:00", osAiringWhen(now + 35 * 3_600_000L, now, utc))
    }

    @Test
    fun findsNothingForAShortName() {
        assertNull(osTvAiring(emptyList(), emptyMap(), "Up", 0L))
    }

    @Test
    fun howLongUntilAnAiring() {
        val now = 1_000_000_000_000L
        val min = 60_000L
        assertEquals("in 38 min", osStartsIn(now + 38 * min + 20_000L, now))
        assertEquals("in 1 h 7 min", osStartsIn(now + 67 * min, now))
        assertEquals("in 3 h", osStartsIn(now + 180 * min, now))
        assertEquals("in 1 min", osStartsIn(now + 10_000L, now))
        assertNull(osStartsIn(now - min, now))
        assertNull(osStartsIn(now + 25 * 60 * min, now))
    }

    @Test
    fun countdownToTheNearestHalfHour() {
        assertEquals("2\u00BD h", osHalfHours("2 h 39 min"))
        assertEquals("3 h", osHalfHours("3 h 14 min"))
        assertEquals("3\u00BD h", osHalfHours("3 h 15 min"))
        assertEquals("2 h", osHalfHours("1 h 50 min"))
        assertNull(osHalfHours("38 min"))
        assertNull(osHalfHours("3 h"))
    }

    @Test
    fun oneCountdownInHalves() {
        val now = 1_000_000_000_000L
        val min = 60_000L
        assertEquals("in 38 min", osStartsInHalf(now + 38 * min + 20_000L, now))
        assertEquals("in 1 h", osStartsInHalf(now + 66 * min, now))
        assertEquals("in 1\u00BD h", osStartsInHalf(now + 95 * min, now))
        assertEquals("in 3 h", osStartsInHalf(now + 180 * min, now))
        assertNull(osStartsInHalf(now - min, now))
    }
}
