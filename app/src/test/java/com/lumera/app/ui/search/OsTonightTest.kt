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
        assertEquals("Thursday night", OsTonight.head(at(17, 21)))
        assertEquals("Thursday evening", OsTonight.head(at(17, 18)))
        // (one in the morning of a Friday is still Thursday's night)
        assertEquals("Thursday night", OsTonight.head(at(11, 1)))
    }

    @Test fun theLastEveningOfTheYearHasItsOwnName() {
        assertEquals("New Year\u2019s Eve", OsTonight.head(at(31, 21)))
        assertEquals("New Year\u2019s Eve", OsTonight.head(at(31, 23).plusHours(2)))
        assertEquals("Christmas Eve", OsTonight.head(at(24, 18)))
        assertEquals("Thursday morning", OsTonight.head(at(31, 9)))
        assertEquals(OsTonightWish("By midnight", "films under 140 minutes"), OsTonight.wishes(at(31, 21, 30), emptyList()).first())
        assertNotNull(osMoodOf("films under 140 minutes"))
    }

    @Test fun theFirstDayOfTheYearToo() {
        val day = ZonedDateTime.of(2027, 1, 1, 10, 0, 0, 0, ZoneId.of("Europe/Stockholm"))
        assertEquals("New Year\u2019s Day", OsTonight.head(day))
        // (one in the morning it is still the evening before)
        assertEquals("New Year\u2019s Eve", OsTonight.head(day.withHour(1)))
        assertTrue(OsTonight.wishes(day, emptyList()).any { it.said == "Start the year laughing" })
        assertTrue(OsTonight.wishes(day, listOf("Comedy")).let { all -> all.map { it.query }.distinct().size == all.size })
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

    @Test fun onesOwnWordComesBackAsAWish() {
        assertEquals(null, OsCalled.offered(listOf("Funny", "Funny", "Beautiful")))
        val day = 24L * 60 * 60_000L
        assertEquals("Seen 16 Dec", OsCalled.seen("16 Dec 2026", 0L, 16 * day))
        assertEquals("Seen in 2025", OsCalled.seen("3 Jan 2025", 0L, 363 * day))
        assertEquals("Seen last night", OsCalled.seen("Last night", 0L, day))
        assertEquals("Seen Monday", OsCalled.seen("Monday", 0L, 3 * day))
        assertEquals("Beautiful", OsCalled.offered(listOf("Beautiful", "Funny", "Beautiful", "Beautiful")))
        assertEquals(null, OsCalled.offered(List(4) { "Fell asleep" }))
        assertEquals("Beautiful", OsCalled.of(OsCalled.query("Beautiful")))
        assertEquals("Too long", OsCalled.of("films I called too long"))
        assertEquals(null, OsCalled.of("the ones who walk away"))
        val all = OsTonight.wishes(at(30, 21, 25), emptyList(), "Beautiful")
        assertEquals(OsTonightWish("You called it Beautiful", "the ones I called beautiful"), all[1])
    }
}
