package com.lumera.app.ui.details

import com.lumera.app.data.model.stremio.MetaVideo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class SeriesWatchedTest {
    private val today = LocalDate.of(2026, 12, 22)

    private fun ep(season: Int, episode: Int, released: String? = null) =
        MetaVideo(id = "tt1:$season:$episode", season = season, episode = episode, released = released)

    @Test
    fun keepsOnlyEpisodesOutByToday() {
        val videos = listOf(
            ep(1, 2, "2026-12-01T00:00:00.000Z"),
            ep(1, 1, "2026-11-24"),
            ep(1, 3, "2026-12-22"),
            ep(1, 4, "2026-12-29T00:00:00.000Z"),
            ep(0, 1, "2020-01-01"),
            ep(2, 1, null),
            ep(1, 1, "2026-11-24")
        )
        val aired = airedEpisodes(videos, today)
        assertEquals(listOf(1 to 1, 1 to 2, 1 to 3, 2 to 1), aired.map { it.season to it.episode })
    }

    @Test
    fun allWatchedNeedsEveryAiredEpisode() {
        val videos = listOf(ep(1, 1, "2024-01-01"), ep(1, 2, "2024-01-08"))
        assertTrue(seriesAllWatched(videos) { _, _ -> true })
        assertFalse(seriesAllWatched(videos) { _, e -> e == 1 })
        assertFalse(seriesAllWatched(emptyList()) { _, _ -> true })
    }

    @Test
    fun anUnreadableDateCountsAsOut() {
        assertEquals(1, airedEpisodes(listOf(ep(1, 1, "soon")), today).size)
    }

    @Test
    fun upToHereTakesEarlierSeasonsAndThisOne() {
        val videos = listOf(ep(2, 3), ep(1, 1), ep(1, 2), ep(2, 1), ep(2, 2), ep(3, 1), ep(0, 1), ep(2, 4, "2027-03-01"))
        assertEquals(
            listOf(1 to 1, 1 to 2, 2 to 1, 2 to 2),
            episodesUpTo(videos, 2, 2, today).map { it.season to it.episode }
        )
        assertEquals(listOf(1 to 1), episodesUpTo(videos, 1, 1, today).map { it.season to it.episode })
    }
}
