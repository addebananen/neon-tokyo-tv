package com.lumera.app.ui.player.os

import com.lumera.app.data.model.stremio.MetaItem
import com.lumera.app.data.tmdb.TmdbMetaPreview
import com.lumera.app.ui.watchlist.OsWatched
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OsWhoIsItTest {
    private val now = java.time.Instant.parse("2027-01-02T12:00:00Z").toEpochMilli()
    private fun credit(id: Int, name: String, votes: Int, type: String = "movie", year: String = "2014", role: String? = null) =
        TmdbMetaPreview(tmdbId = id, type = type, name = name, poster = "p$id", backdrop = null, description = null, releaseInfo = year, rating = 8.0, votes = votes, billing = 1, role = role)
    private fun seen(id: String, name: String, at: Long, type: String = "movie") =
        OsWatched(MetaItem(id = id, type = type, name = name), at, listOf(id), done = true)
    private fun from(credits: List<TmdbMetaPreview>, watched: List<OsWatched> = emptyList(), not: String = "Tokyo Nights") =
        OsWhoIsIt.from(credits, watched, not, now) { "day $it" }

    @Test fun `what this house has seen comes first, last seen first, with its day`() {
        val credits = listOf(credit(1, "Inception", 37_000), credit(2, "Dune: Part Two", 7_000), credit(3, "Arrival", 18_000), credit(4, "Her", 14_000), credit(5, "Small One", 10))
        val got = from(credits, listOf(seen("tt9", "Arrival", 100L), seen("tt2", "Dune - Part Two", 200L)))
        assertEquals(listOf("Dune: Part Two", "Arrival"), got.take(2).map { it.name })
        assertEquals(listOf("day 200", "day 100"), got.take(2).map { it.seen })
        assertEquals(OsWhoIsIt.MOST, got.size)
        assertTrue(got.drop(2).all { it.seen == null })
        assertEquals("WHERE YOU KNOW THEM FROM", OsWhoIsIt.heading(got))
    }

    @Test fun `never the film on now, a talk show or one not out`() {
        val got = from(listOf(
            credit(1, "Tokyo Nights", 90_000), credit(2, "The Late Show", 80_000, "tv", role = "Self - Guest"),
            credit(3, "Next Year's", 70_000, year = "2029"), credit(4, "Her", 14_000)
        ))
        assertEquals(listOf("Her"), got.map { it.name })
        assertEquals("BEST KNOWN FOR", OsWhoIsIt.heading(got))
    }

    @Test fun `a series and a film of one name are two`() {
        val got = from(listOf(credit(1, "Fargo", 9_000), credit(2, "Fargo", 2_000, "tv")), listOf(seen("tt1", "Fargo", 5L, "series")))
        assertEquals(listOf("day 5", null), got.map { it.seen })
    }

    @Test fun `known by its TMDB number even under another name`() {
        val got = from(listOf(credit(7, "Spirited Away", 16_000)), listOf(seen("tmdb:7", "Sen to Chihiro", 5L)))
        assertEquals("day 5", got.single().seen)
        assertEquals("WHERE YOU HAVE SEEN THEM", OsWhoIsIt.heading(got))
    }

    @Test fun `what is on the Watchlist is marked, a film never for a series of its name`() {
        val kept = setOf(OsWhoIsIt.key("series", "Fargo"), OsWhoIsIt.key("movie", "Dune - Part Two"))
        val got = OsWhoIsIt.from(listOf(credit(1, "Fargo", 9_000), credit(2, "Fargo", 8_000, "tv"), credit(3, "Dune: Part Two", 7_000)), emptyList(), "Tokyo Nights", now, kept) { "" }
        assertEquals(setOf(2, 3), got.filter { it.kept }.map { it.tmdbId }.toSet())
    }

    @Test fun `letters and figures alone`() = assertEquals("amelie2", OsWhoIsIt.plain("Amélie: 2!"))
}
