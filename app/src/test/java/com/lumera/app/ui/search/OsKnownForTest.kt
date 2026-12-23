package com.lumera.app.ui.search

import com.lumera.app.data.tmdb.TmdbMetaPreview
import org.junit.Assert.assertEquals
import org.junit.Test

class OsKnownForTest {
    private fun work(id: Int, type: String, name: String, year: String?, votes: Int, role: String?, poster: String? = "p.jpg") =
        TmdbMetaPreview(
            tmdbId = id, type = type, name = name, poster = poster, backdrop = null,
            description = null, releaseInfo = year, rating = null, votes = votes, role = role
        )

    @Test
    fun `the most rated work that is out comes first`() {
        val credits = listOf(
            work(1, "movie", "Small Film", "2015", 300, "Girl"),
            work(2, "movie", "Dune: Part Two", "2024", 6000, "Chani"),
            work(3, "tv", "Euphoria", "2019", 9000, "Rue"),
            work(4, "movie", "Spider-Man: Homecoming", "2017-07-05", 20000, "Michelle")
        )
        val known = osKnownForWork(credits, 2026)
        assertEquals(listOf("Spider-Man: Homecoming", "Euphoria", "Dune: Part Two", "Small Film"), known.map { it.name })
    }

    @Test
    fun `talk shows as themselves, work not out yet, and work with no poster are left out`() {
        val credits = listOf(
            work(1, "tv", "The Late Show", "2015", 50000, null),
            work(2, "movie", "Dune: Part Three", "2027", 0, "Chani"),
            work(3, "movie", "No Poster", "2018", 4000, "Lead", poster = null),
            work(4, "movie", "The Greatest Showman", "2017", 9000, "Anne Wheeler")
        )
        assertEquals(listOf("The Greatest Showman"), osKnownForWork(credits, 2026).map { it.name })
    }

    @Test
    fun `one row at most, each title once`() {
        val credits = (1..9).map { work(it, "movie", "Film $it", "2010", 100 * it, "Part") } +
            work(9, "movie", "Film 9", "2010", 900, "Part")
        val known = osKnownForWork(credits, 2026)
        assertEquals(OS_COLUMNS, known.size)
        assertEquals(known.map { it.tmdbId }.distinct(), known.map { it.tmdbId })
    }
}
