package com.lumera.app.ui.player.os

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OsFilmColoursTest {
    private val n = OsFilmColours.STRIPES

    @Test fun `each moment has its stripe`() {
        val film = 120 * 60_000L
        assertEquals(0, OsFilmColours.stripe(0, film))
        assertEquals(1, OsFilmColours.stripe(60_000L, film))
        assertEquals(n - 1, OsFilmColours.stripe(film, film))
        assertEquals(n - 1, OsFilmColours.stripe(film + 5_000L, film))
        assertEquals(-1, OsFilmColours.stripe(10, 0))
    }

    @Test fun `kept and read back, near enough the same`() {
        val c = IntArray(n)
        c[0] = 0xFFFF8040.toInt(); c[7] = 0xFF102030.toInt(); c[n - 1] = 0xFFFFFFFF.toInt()
        val back = OsFilmColours.read(OsFilmColours.words(c))
        assertNotNull(back)
        for (i in 0 until n) if (c[i] == 0) assertEquals(0, back!![i]) else for (at in listOf(16, 8, 0)) {
            assertEquals(((c[i] shr at) and 255).toFloat(), ((back!![i] shr at) and 255).toFloat(), 9f)
        }
        assertNull(OsFilmColours.read("abc"))
        assertNull(OsFilmColours.read(null))
    }

    @Test fun `a tenth of it seen is enough to show`() {
        assertFalse(OsFilmColours.enough(null))
        assertFalse(OsFilmColours.enough(IntArray(n)))
        assertTrue(OsFilmColours.enough(IntArray(n) { if (it < n / 10) -1 else 0 }))
    }

    @Test fun `a look a minute at most`() {
        assertEquals(60_000L, OsFilmColours.everyMs(120 * 60_000L))
        assertEquals(60_000L, OsFilmColours.everyMs(240 * 60_000L))
        assertEquals(1_000L, OsFilmColours.everyMs(60_000L))
    }

    @Test fun `what was jumped over is filled, what is left stays blank`() {
        val c = IntArray(n)
        c[2] = 0xFF000000.toInt(); c[6] = 0xFF808080.toInt()
        val f = OsFilmColours.filled(c)
        assertEquals(c[2], f[0]); assertEquals(c[2], f[2]); assertEquals(c[6], f[6])
        assertEquals(0xFF404040.toInt(), f[4])
        assertTrue(f.drop(7).all { it == 0 })
        assertEquals(0, c[4])
    }
}
