package com.lumera.app.youtube

import com.lumera.app.youtube.ui.lightsOf
import com.lumera.app.youtube.ui.mayPreview
import com.lumera.app.youtube.ui.samePicture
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
    fun aFrameThatIsTheCardsOwnPictureIsKnown() {
        // one picture: small and wide on the card, larger and in black bars as a "frame" (4:3), a little off from the packing
        val card = lightsOf(320, 180) { x, y -> (x / 40 * 37 + y / 45 * 61) % 256 }
        val frame = lightsOf(640, 480) { x, y -> if (y < 60 || y >= 420) 0 else ((x / 80 * 37 + (y - 60) / 90 * 61) % 256 + (x * 7 + y) % 9 - 4).coerceIn(0, 255) }
        assertTrue(samePicture(card, frame))
        // and a frame of the film itself is another
        val film = lightsOf(640, 480) { x, y -> if (y < 60 || y >= 420) 0 else ((640 - x) / 64 * 53 + y / 30 * 17) % 256 }
        assertFalse(samePicture(card, film))
    }

    @Test
    fun onlyYouTubesOwn() {
        assertFalse(mayPreview(null, on = true, still = false, filmPlays = false))
        assertFalse(mayPreview("https://example.com/a.webp", on = true, still = false, filmPlays = false))
    }
}
