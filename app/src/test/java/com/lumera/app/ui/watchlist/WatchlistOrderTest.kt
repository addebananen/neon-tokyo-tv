package com.lumera.app.ui.watchlist

import com.lumera.app.data.model.stremio.MetaItem
import org.junit.Assert.assertEquals
import org.junit.Test

class WatchlistOrderTest {
    private fun m(id: String, released: String? = null, year: String? = null) = MetaItem(id = id, name = id, released = released, releaseInfo = year)

    @Test
    fun newestReleaseFirstTheDayOrTheYearAndUnknownLast() {
        val saved = listOf(m("a", year = "2019"), m("b", released = "2024-03-01T00:00:00.000Z"), m("c"), m("d", year = "2021–2023"))
        assertEquals(listOf("b", "d", "a", "c"), WatchlistOrder.NEWEST.apply(saved, emptySet()).map { it.id })
    }

    @Test
    fun leftAndRightStepRoundTheOrders() {
        assertEquals(WatchlistOrder.OLDEST, WatchlistOrder.RECENT.previous())
        assertEquals(WatchlistOrder.RECENT, WatchlistOrder.OLDEST.next())
        assertEquals(WatchlistOrder.NEWEST, WatchlistOrder.UNWATCHED.next())
    }
}
