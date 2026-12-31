package com.lumera.app.ui.search

import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OsTonightTest {
    private fun at(day: Int, hour: Int, minute: Int = 0) = ZonedDateTime.of(2026, 12, day, hour, minute, 0, 0, ZoneId.of("Europe/Stockholm"))

    @Test fun saysTheEveningAsOneDoes() {
        assertEquals("Thursday night", OsTonight.head(at(31, 21)))
        assertEquals("Thursday evening", OsTonight.head(at(31, 18)))
        // (one in the morning of a Friday is still Thursday's night)
        assertEquals("Thursday night", OsTonight.head(at(11, 1)))
    }

    @Test fun everyWishIsOneTheSearchUnderstands() {
        val genres = com.lumera.app.domain.SmartHome.ROW_GENRES
        for (day in 1..14) for (hour in 0..23) for (g in genres) {
            val all = OsTonight.wishes(at(day, hour, 10), listOf(g))
            assertTrue(all.size in 3..4)
            assertEquals(all.map { it.query }.distinct(), all.map { it.query })
            all.forEach { assertNotNull(it.query, osMoodOf(it.query)) }
        }
    }

    @Test fun aFilmOverByBedtimeOnlyWhereOneFits() {
        assertEquals(OsTonightWish("Over by 23:30", "films under 120 minutes"), OsTonight.wishes(at(30, 21, 25), emptyList()).first())
        assertEquals(120, osMoodOf("films under 120 minutes")?.maxMinutes)
        assertTrue(OsTonight.wishes(at(30, 22, 40), emptyList()).none { it.said.startsWith("Over by") })
        assertTrue(OsTonight.wishes(at(30, 18, 0), emptyList()).none { it.said.startsWith("Over by") })
        assertEquals("Over by 01:00", OsTonight.wishes(at(25, 23, 0), emptyList()).first().said)
    }
}
