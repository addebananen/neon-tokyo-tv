package com.lumera.app.ui.details

import com.lumera.app.data.model.stremio.MetaVideo
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class OsShufflePoolTest {
    private val today = LocalDate.of(2026, 12, 23)
    private fun ep(s: Int, e: Int, day: String?) = MetaVideo(id = "x:$s:$e", released = day, season = s, episode = e)

    @Test
    fun onlyEpisodesOutAndNotSeen() {
        val videos = listOf(ep(1, 1, "2026-01-01"), ep(1, 2, "2026-01-08"), ep(1, 3, "2027-01-15"), ep(0, 1, "2025-01-01"))
        val pool = osShufflePool(videos, today) { s, e -> s == 1 && e == 1 }
        assertEquals(listOf("x:1:2"), pool.map { it.id })
    }

    @Test
    fun everyOneSeenGivesAllThatAreOut() {
        val videos = listOf(ep(1, 1, "2026-01-01"), ep(1, 2, null), ep(2, 1, "2027-03-01"))
        val pool = osShufflePool(videos, today) { _, _ -> true }
        assertEquals(listOf("x:1:1", "x:1:2"), pool.map { it.id })
    }
}
