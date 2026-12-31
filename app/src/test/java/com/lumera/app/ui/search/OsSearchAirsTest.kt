package com.lumera.app.ui.search

import com.lumera.app.livetv.IptvChannel
import com.lumera.app.livetv.Programme
import com.lumera.app.data.model.stremio.MetaItem
import org.junit.Assert.assertEquals
import org.junit.Test

class OsSearchAirsTest {
    private val utc = java.util.TimeZone.getTimeZone("UTC")
    private val hour = 3_600_000L
    private val now = 1_766_570_400_000L // 2025-12-24 10:00 UTC
    private val channels = listOf(IptvChannel(id = "1", name = "Cinema Blue", group = "Film", logo = "", url = "", epgId = "blue", number = 1))
    private fun film(id: String, name: String) = MetaItem(id = id, type = "movie", name = name)

    @Test
    fun aResultSaysWhenItIsOnToday() {
        val guide = mapOf("blue" to listOf(
            Programme(now - hour, now + hour, "Arrival"),
            Programme(now + 11 * hour, now + 13 * hour, "DUNE - Part Two (2024)"),
            Programme(now + 35 * hour, now + 37 * hour, "Sicario")
        ))
        val items = listOf(film("a", "Arrival"), film("d2", "Dune: Part Two"), film("s", "Sicario"), film("e", "Enemy"))
        assertEquals(mapOf("a" to "On TV now", "d2" to "On TV 21:00"), OsSearchAirs.of(items, channels, guide, now, utc))
    }

    @Test
    fun twoOfOneNameSayNothing() {
        val guide = mapOf("blue" to listOf(Programme(now + hour, now + 3 * hour, "Dune")))
        assertEquals(emptyMap<String, String>(), OsSearchAirs.of(listOf(film("a", "Dune"), film("b", "Dune")), channels, guide, now, utc))
    }

    @Test
    fun noChannelsSayNothing() {
        val items = listOf(MetaItem(id = "tt1", type = "movie", name = "Dune: Part Two"))
        assertEquals(emptyMap<String, String>(), OsSearchAirs.of(items, emptyList(), emptyMap(), 0L))
    }
}
