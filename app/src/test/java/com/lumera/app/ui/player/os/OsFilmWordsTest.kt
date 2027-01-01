package com.lumera.app.ui.player.os

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OsFilmWordsTest {
    @Test
    fun `words rise clear of the title, and stand still with nothing under them`() {
        // (1080 high, the film whole, 8 % kept free: the words' foot at 993.6)
        assertEquals(993.6f - 780f, OsFilmWords.lift(1080f, 1f, 0.08f, top = 800f, air = 20f), 0.1f)
        assertEquals(0f, OsFilmWords.lift(1080f, 1f, 0.08f, top = 1080f, air = 20f), 0f)
        assertEquals(0f, OsFilmWords.lift(0f, 1f, 0.08f, top = 800f, air = 20f), 0f)
    }

    @Test
    fun `a wide film's words begin higher and rise less`() {
        assertTrue(OsFilmWords.lift(1080f, 0.75f, 0.08f, 800f, 20f) < OsFilmWords.lift(1080f, 1f, 0.08f, 800f, 20f))
    }

    @Test
    fun `the room under them follows the setting`() {
        assertEquals(0.08f, OsFilmWords.foot(0), 0.0001f)
        assertTrue(OsFilmWords.foot(10) > OsFilmWords.foot(0))
        assertTrue(OsFilmWords.foot(-50) >= 0f)
    }
}
