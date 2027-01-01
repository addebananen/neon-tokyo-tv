package com.lumera.app.ui.watchlist

import com.lumera.app.data.model.WatchHistoryEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class OsYearTest {
    private val zone = ZoneId.of("Europe/Stockholm")
    private fun at(y: Int, m: Int, d: Int, h: Int = 21, min: Int = 0) = ZonedDateTime.of(y, m, d, h, min, 0, 0, zone).toInstant().toEpochMilli()
    private fun row(id: String, type: String, at: Long, watched: Boolean = true, share: Float = 1f) =
        WatchHistoryEntity(id = id, title = id.substringBefore(':'), poster = null, position = (3_600_000L * share).toLong(), duration = 3_600_000L, lastWatched = at, type = type, watched = watched)

    private val now = at(2026, 12, 30)

    @Test fun `films and episodes stand in their months`() {
        val y = osYearOf(listOf(
            row("a", "movie", at(2026, 3, 2)), row("b", "movie", at(2026, 3, 9)), row("old", "movie", at(2025, 3, 9)),
            row("s:1:1", "series", at(2026, 5, 1)), row("s:1:2", "series", at(2026, 5, 2)), row("s:1:3", "series", at(2026, 5, 3, 2, 41)),
            row("left", "movie", at(2026, 6, 1), watched = false, share = 0.1f)
        ), now, zone)!!
        assertEquals(2026, y.year)
        assertEquals(2, y.films)
        assertEquals(3, y.episodes)
        assertEquals(5, y.hours)
        assertEquals(2, y.months[2].films)
        assertEquals(3, y.months[4].titles.single().things)
        assertEquals(4, y.busiest)
        assertEquals("s" to 3, y.most)
        // (a night past midnight is the evening before's, and the latest of all)
        assertEquals("02:41", y.latest)
    }

    @Test fun `too little is no year, and January looks back`() {
        assertNull(osYearOf(listOf(row("a", "movie", at(2026, 3, 2))), now, zone))
        assertEquals(2026, osYearNow(at(2027, 1, 9), zone))
        assertEquals(2027, osYearNow(at(2027, 2, 1), zone))
        assertTrue(osYearLeads(now, zone))
        assertTrue(!osYearLeads(at(2026, 7, 1), zone))
    }

    @Test fun `every window is lit once and a month never outgrows the city`() {
        for (n in listOf(0, 1, 9, 21, 400)) assertTrue(OsYearCity.floors(n) in 2..OsYearCity.MOST_ROWS)
        val order = OsYearCity.order(3, 7)
        assertEquals((0 until 7 * OsYearCity.ACROSS).toList(), order.sorted())
        assertEquals(order, OsYearCity.order(3, 7))
        // (room for each thing in its own window, as long as the tower can grow)
        for (n in 1..60) if (OsYearCity.floors(n) < OsYearCity.MOST_ROWS) assertTrue(OsYearCity.floors(n) * OsYearCity.ACROSS >= n)
    }

    @Test fun `each window is one of the month's titles`() {
        val y = osYearOf(listOf(
            row("a", "movie", at(2026, 3, 2)), row("b", "movie", at(2026, 3, 9)),
            row("s:1:1", "series", at(2026, 3, 11)), row("s:1:2", "series", at(2026, 3, 12)), row("s:1:3", "series", at(2026, 3, 13))
        ), now, zone)!!
        val march = y.months[2]
        assertEquals("s", march.titles[0].item.id)
        assertEquals(listOf(0, 0, 0), osYearWindowTitles(march, film = false))
        assertEquals(listOf(1, 2), osYearWindowTitles(march, film = true))
    }

    @Test fun `its words`() {
        assertEquals("1 film and 52 episodes", osYearWords(1, 52))
        assertEquals("3 films", osYearWords(3, 0))
    }

    @Test fun `in January the new year has a plot of its own`() {
        val seen = (1..5).map { row("f$it", "movie", at(2026, 3, it)) }
        assertEquals(0, osYearOf(seen, at(2027, 1, 1), zone)!!.next!!.things)
        assertEquals(1, osYearOf(seen + row("new", "movie", at(2027, 1, 1)), at(2027, 1, 2), zone)!!.next!!.films)
        assertNull(osYearOf(seen, now, zone)!!.next)
    }
}
