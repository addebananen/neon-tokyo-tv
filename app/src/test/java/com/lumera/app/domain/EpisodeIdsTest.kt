package com.lumera.app.domain

import com.lumera.app.data.model.stremio.MetaVideo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class EpisodeIdsTest {
    private fun ep(season: Int, episode: Int) = MetaVideo(id = "", season = season, episode = episode)

    @Test
    fun readsSeasonAndEpisodeAfterTheSeriesOwnId() {
        assertEquals(1 to 2, seasonEpisodeOf("tt0944947", "tt0944947:1:2"))
        // (kept with the stream's number last, as older versions did)
        assertEquals(1 to 2, seasonEpisodeOf("tt0944947", "tt0944947:1:2:0"))
        // (ids that hold numbers themselves)
        assertEquals(1 to 3, seasonEpisodeOf("kitsu:7442", "kitsu:7442:1:3"))
        assertEquals(2 to 5, seasonEpisodeOf("tmdb:1399", "tmdb:1399:2:5"))
        assertNull(seasonEpisodeOf("tt0944947", "tt09449471:1:2"))
        assertNull(seasonEpisodeOf("tt0944947", "tt0944947"))
    }

    @Test
    fun theNextEpisodeIsKeptUnderTheSameSeries() {
        assertEquals("tt0944947", seriesIdOf("tt0944947:1:2", "tmdb:1399"))
        assertEquals("kitsu:7442", seriesIdOf("kitsu:7442:1:3", "kitsu:7442"))
        assertEquals("tt1", seriesIdOf("tt1:1:2:0", "tt1"))
        // (a film, or a clip: the page's own)
        assertEquals("tt0111161", seriesIdOf("tt0111161", "tt0111161"))
        val list = listOf(ep(1, 1), ep(1, 2), ep(2, 1))
        val playing = "tt0944947:1:2"
        val next = findNextEpisode(seriesIdOf(playing, "tmdb:1399"), playing, list)!!
        assertEquals("tt0944947:2:1", episodePlaybackId(seriesIdOf(playing, "tmdb:1399"), next))
    }

    @Test
    fun aNewProcessNeverOpensOnThePlayer() {
        assertEquals("details", viewInNewProcess("player", "tt1"))
        assertEquals("menu", viewInNewProcess("player", ""))
        assertEquals("grid", viewInNewProcess("grid", ""))
        assertEquals("details", viewInNewProcess("details", "tt1"))
    }
}
