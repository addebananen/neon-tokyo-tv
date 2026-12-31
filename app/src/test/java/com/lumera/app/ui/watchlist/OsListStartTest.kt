package com.lumera.app.ui.watchlist

import com.lumera.app.data.model.WatchHistoryEntity
import com.lumera.app.data.model.stremio.MetaItem
import com.lumera.app.domain.CategoryRow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class OsListStartTest {

    private fun film(id: String, poster: String? = "http://x/$id.jpg", type: String = "movie") = MetaItem(id = id, type = type, name = id, poster = poster)
    private fun row(id: String, vararg items: MetaItem) = CategoryRow(id, id, 0, items.toList())

    @Test
    fun ideasComeFromEachRowInTurn() {
        val rows = listOf(row("a", film("a1"), film("a2"), film("a3")), row("b", film("b1", type = "series"), film("a1"), film("b3")))
        assertEquals(listOf("a1", "b1", "a2", "a3", "b3"), osListIdeas(rows, emptySet()).map { it.id })
        assertEquals(listOf("a1", "b1"), osListIdeas(rows, emptySet(), max = 2).map { it.id })
    }

    @Test
    fun ideasLeaveOutTheSeenAndTheFaceless() {
        val rows = listOf(row("a", film("a1"), film("a2", poster = null), film("a3")), row("b", film("c1", type = "channel")))
        assertEquals(listOf("a3"), osListIdeas(rows, setOf("a1")).map { it.id })
        assertEquals(emptyList<MetaItem>(), osListIdeas(emptyList(), emptySet()))
    }

    private val zone = ZoneId.of("Europe/Stockholm")
    private fun at(day: Int, hour: Int, min: Int = 0) = ZonedDateTime.of(2026, 12, day, hour, min, 0, 0, zone).toInstant().toEpochMilli()
    private fun seen(id: String, at: Long, watched: Boolean = true, position: Long = 7_000_000L) =
        WatchHistoryEntity(id = id, title = id, poster = null, position = position, duration = 7_200_000L, lastWatched = at, type = "movie", watched = watched)

    @Test
    fun theTicketIsLastNightsAndOnlyInTheMorning() {
        val rows = listOf(seen("early", at(30, 14)), seen("first", at(30, 20)), seen("last", at(31, 0, 40)), seen("half", at(31, 1), watched = false), seen("marked", at(31, 2), position = 0L))
        assertEquals("last", OsMorningStub.pick(rows, at(31, 8), zone)?.id)
        assertNull(OsMorningStub.pick(rows, at(31, 13), zone))
        assertNull(OsMorningStub.pick(rows, at(31, 3), zone))
        assertNull(OsMorningStub.pick(listOf(seen("early", at(30, 14))), at(31, 8), zone))
        // (this morning's own film is not last night's)
        assertNull(OsMorningStub.pick(listOf(seen("now", at(31, 7))), at(31, 8), zone))
    }

    @Test
    fun theTicketIsLookedForAgainAtFiveAndNoon() {
        fun h(hour: Int, min: Int) = OsMorningStub.untilTurn(ZonedDateTime.of(2026, 12, 31, hour, min, 0, 0, zone)) / 60_000L
        assertEquals(60L, h(4, 0))
        assertEquals(240L, h(8, 0))
        assertEquals(14 * 60L, h(15, 0))
    }
}
