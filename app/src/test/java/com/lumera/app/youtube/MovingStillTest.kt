package com.lumera.app.youtube

import com.lumera.app.youtube.ui.mayPreview
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Neon Tokyo OS: when a card rested on may move. */
class MovingStillTest {
    private val url = "https://i.ytimg.com/an_webp/aaaaaaaaaaa/mqdefault_6s.webp?du=3000"

    @Test
    fun aCardWithAPreviewMoves() = assertTrue(mayPreview(url, on = true, still = false, filmPlays = false))

    @Test
    fun neverBesideAFilmNorWithMotionReducedNorTurnedOff() {
        assertFalse(mayPreview(url, on = true, still = false, filmPlays = true))
        assertFalse(mayPreview(url, on = true, still = true, filmPlays = false))
        assertFalse(mayPreview(url, on = false, still = false, filmPlays = false))
    }

    @Test
    fun onlyYouTubesOwn() {
        assertFalse(mayPreview(null, on = true, still = false, filmPlays = false))
        assertFalse(mayPreview("https://example.com/a.webp", on = true, still = false, filmPlays = false))
    }
}
