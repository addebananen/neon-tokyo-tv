package com.lumera.app.ui.watchlist

import com.lumera.app.data.model.WatchHistoryEntity
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class OsWatchedTest {
    private val zone = ZoneId.of("Europe/Stockholm")
    private fun at(y: Int, m: Int, d: Int, h: Int = 20) = ZonedDateTime.of(y, m, d, h, 0, 0, 0, zone).toInstant().toEpochMilli()
    private val now = at(2026, 12, 24, 1)

    @Test
    fun saysWhenAsACaption() {
        // (at 01:00 the evening and night are tonight's, by the TV day)
        assertEquals("Earlier tonight", osWatchedWhen(at(2026, 12, 24, 0), now, zone))
        assertEquals("Earlier tonight", osWatchedWhen(at(2026, 12, 23), now, zone))
        assertEquals("Yesterday", osWatchedWhen(at(2026, 12, 23, 12), now, zone))
        assertEquals("Yesterday", osWatchedWhen(at(2026, 12, 22), now, zone))
        assertEquals("Today", osWatchedWhen(at(2026, 12, 24, 12), at(2026, 12, 24, 15), zone))
        assertEquals("Today", osWatchedWhen(at(2026, 12, 24, 4), at(2026, 12, 24, 6), zone))
        assertEquals("Last night", osWatchedWhen(at(2026, 12, 23, 22), at(2026, 12, 24, 15), zone))
        assertEquals("Monday", osWatchedWhen(at(2026, 12, 21), now, zone))
        assertEquals("2 Dec", osWatchedWhen(at(2026, 12, 2), now, zone))
        assertEquals("20 Dec 2025", osWatchedWhen(at(2025, 12, 20), now, zone))
    }

    @Test
    fun aSeriesOnceUnderItsOwnId() {
        fun row(id: String, type: String, t: Long) = WatchHistoryEntity(id = id, title = "T", poster = null, position = 1, duration = 2, lastWatched = t, type = type)
        val list = osWatchedLately(
            listOf(
                row("tt1:1:1", "series", 10),
                row("tt2", "movie", 30),
                row("tt1:1:2", "series", 20)
            )
        )
        assertEquals(listOf("tt2", "tt1"), list.map { it.item.id })
        assertEquals(listOf("tt1:1:1", "tt1:1:2"), list[1].ids)
    }
}
