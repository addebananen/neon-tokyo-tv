package com.lumera.app.ui.details

import com.lumera.app.data.model.stremio.MetaVideo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OsStoryBeforeTest {
    private fun ep(s: Int, e: Int, story: String? = "Story $s.$e") = MetaVideo(id = "x:$s:$e", overview = story, season = s, episode = e)

    @Test
    fun theThreeJustBeforeOldestFirst() {
        val videos = listOf(ep(1, 5), ep(1, 1), ep(1, 2), ep(1, 3), ep(1, 4), ep(1, 6))
        assertEquals(listOf("x:1:2", "x:1:3", "x:1:4"), osStoryBefore(videos, 1, 5).map { it.id })
    }

    @Test
    fun aNewSeasonLooksBackOnTheLastAndSkipsSpecialsAndBlankStories() {
        val videos = listOf(ep(0, 1), ep(1, 8), ep(1, 9, story = " "), ep(1, 10), ep(2, 1), ep(2, 2))
        assertEquals(listOf("x:1:8", "x:1:10", "x:2:1"), osStoryBefore(videos, 2, 2).map { it.id })
        assertEquals(listOf("x:1:8", "x:1:10"), osStoryBefore(videos, 2, 1).map { it.id })
    }

    @Test
    fun theFirstEpisodeHasNone() {
        assertTrue(osStoryBefore(listOf(ep(1, 1), ep(1, 2)), 1, 1).isEmpty())
        assertTrue(osStoryBefore(null, 1, 3).isEmpty())
    }
}
