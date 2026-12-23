package com.lumera.app.ui.details

import com.lumera.app.data.model.stremio.MetaVideo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class OsAiringTest {
    // A Wednesday
    private val today = LocalDate.of(2026, 12, 23)
    private fun ep(s: Int, e: Int, day: String?) = MetaVideo(id = "x:$s:$e", released = day, season = s, episode = e)

    @Test fun nextThisWeekNamesTheDay() {
        val a = osNextAiring(listOf(ep(2, 4, "2026-12-18T05:00:00.000Z"), ep(2, 5, "2026-12-25T05:00:00.000Z"), ep(2, 6, "2027-01-01")), today)
        assertEquals("S2 E5 on Friday", a?.line)
        // (the day the page's "Tell me when S2 E5 is out" waits for)
        assertEquals(LocalDate.of(2026, 12, 25), a?.date)
    }

    @Test fun tomorrowAndLaterDates() {
        assertEquals("S1 E2 tomorrow", osNextAiring(listOf(ep(1, 1, "2026-12-01"), ep(1, 2, "2026-12-24")), today)?.line)
        assertEquals("S3 E1 on 13 Feb", osNextAiring(listOf(ep(3, 1, "2027-02-13")), today)?.line)
    }

    @Test fun farOffOrUndatedSaysNothing() {
        assertNull(osNextAiring(listOf(ep(4, 1, "2027-09-01")), today))
        assertNull(osNextAiring(listOf(ep(1, 1, null), ep(0, 1, "2026-12-25")), today))
        assertNull(osNextAiring(listOf(ep(1, 1, "2020-01-01")), today))
    }

    @Test fun justOutWithinTheWeek() {
        val a = osNextAiring(listOf(ep(1, 9, "2026-12-11"), ep(1, 10, "2026-12-20")), today)
        assertEquals("New episode", a?.line)
        assertTrue(a!!.justOut)
        assertEquals(10, a.episode)
    }
}
