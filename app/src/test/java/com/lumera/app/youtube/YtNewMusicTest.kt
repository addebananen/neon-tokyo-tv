package com.lumera.app.youtube

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** What counts as new by an artist of one's own ([YtNewMusic]). */
class YtNewMusicTest {
    private fun record(id: String, line: String) = YtVideo.bare(id, id).copy(subtitle = line, kind = YtVideo.Kind.Playlist)

    private val page = listOf(
        "Album" to record("MPREharbour", "2026"), "Album" to record("MPRElanterns", "2026"), "Album" to record("MPREold", "2019"),
        "Single" to record("MPREtide", "2024")
    )

    @Test fun `the first look takes the newest of each kind, from this year`() {
        assertEquals(listOf("MPREharbour"), YtNewMusic.fresh(page, null, 2026).map { it.second.id })
        assertTrue(YtNewMusic.fresh(page, null, 2027).isEmpty())
        // (but in January, December's records are still the new ones)
        assertEquals(listOf("MPREharbour"), YtNewMusic.fresh(page, null, 2027, turn = true).map { it.second.id })
    }

    @Test fun `later only what was not there before`() {
        val was = YtNewMusic.Look(1L, setOf("MPRElanterns", "MPREold", "MPREtide"))
        // (put out in December, found in January)
        assertEquals(listOf("MPREharbour"), YtNewMusic.fresh(page, was, 2027).map { it.second.id })
        assertTrue(YtNewMusic.fresh(page, YtNewMusic.Look(1L, page.map { it.second.id }.toSet()), 2026).isEmpty())
    }

    @Test fun `an old record that comes up on the page is no news`() {
        val was = YtNewMusic.Look(1L, setOf("MPREharbour", "MPRElanterns"))
        assertTrue(YtNewMusic.fresh(page, was, 2026).isEmpty())
        // (one that says no year is taken at its word)
        assertEquals(1, YtNewMusic.fresh(listOf("Single" to record("MPREtide", "Single")), was, 2026).size)
    }

    @Test fun `a look that found nothing counts as none`() {
        assertEquals(listOf("MPREharbour"), YtNewMusic.fresh(page, YtNewMusic.Look(1L, emptySet()), 2026).map { it.second.id })
    }

    @Test fun `a page put together anew is no flood of news`() {
        val many = (1..9).map { "Album" to record("MPREnr$it", "2026") }
        assertEquals(3, YtNewMusic.fresh(many, YtNewMusic.Look(1L, setOf("MPREelse")), 2026).size)
    }
}
