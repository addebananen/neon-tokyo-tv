package com.lumera.app.ui.watchlist

import org.junit.Assert.assertEquals
import org.junit.Test

class OsTellHereTest {
    private fun ask(play: String, profile: Int = 1) = OsTellHere.Ask(profile, "movie", play, play, "Film $play")

    @Test
    fun `asked once it waits, asked again it is taken back`() {
        val one = OsTellHere.toggled(emptyList(), ask("tt1"))
        assertEquals(listOf(ask("tt1")), one)
        assertEquals(emptyList<OsTellHere.Ask>(), OsTellHere.toggled(one, ask("tt1")))
    }

    @Test
    fun `another profile's wish is its own`() {
        val both = OsTellHere.toggled(listOf(ask("tt1")), ask("tt1", profile = 2))
        assertEquals(2, both.size)
        assertEquals(listOf(ask("tt1")), OsTellHere.toggled(both, ask("tt1", profile = 2)))
    }

    @Test
    fun `the oldest gives way when there are too many`() {
        var l = emptyList<OsTellHere.Ask>()
        repeat(OsTellHere.MOST + 1) { l = OsTellHere.toggled(l, ask("tt$it")) }
        assertEquals(OsTellHere.MOST, l.size)
        assertEquals("tt1", l.first().play)
    }

    @Test
    fun `the sources are asked every sixth hour, also after the clock was set back`() {
        assertEquals(0L, OsTellHere.wait(0L, 10 * OsTellHere.EVERY))
        assertEquals(OsTellHere.EVERY - 1_000L, OsTellHere.wait(1_000_000L, 1_001_000L))
        assertEquals(0L, OsTellHere.wait(2_000_000L, 1_000_000L))
    }

    @Test
    fun `a long name in two parts says both`() {
        assertEquals("Pirates of the Caribbean" to "The Curse of the Black Pearl", OsTellHere.parts("Pirates of the Caribbean: The Curse of the Black Pearl"))
        assertEquals("Dune: Part Two" to null, OsTellHere.parts("Dune: Part Two"))
    }
}
