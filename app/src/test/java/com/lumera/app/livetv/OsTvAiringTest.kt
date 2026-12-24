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
    fun sayWhenItAirs() {
        val now = 1_766_570_400_000L // 2025-12-24 10:00 UTC, a Wednesday
        assertEquals("21:00", osAiringWhen(now + 11 * 3_600_000L, now, utc))
        assertEquals("Tomorrow 21:00", osAiringWhen(now + 35 * 3_600_000L, now, utc))
    }

    @Test
    fun findsNothingForAShortName() {
        assertNull(osTvAiring(emptyList(), emptyMap(), "Up", 0L))
    }
}
