package com.lumera.app.ui.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OsMoodWithoutTest {

    private val wish = osMoodOf("funny 90s films under two hours")!!

    @Test
    fun aDecadeLeftOutTakesBothYears() {
        val m = wish.without(setOf("1990s"))
        assertNull(m.fromYear)
        assertNull(m.toYear)
        assertEquals(listOf("Comedy", "Under 2 h", "Films"), m.words)
        assertEquals(listOf("Comedy"), m.genres)
    }

    @Test
    fun theKindAndLengthCanGo() {
        val m = wish.without(setOf("Films", "Under 2 h"))
        assertNull(m.type)
        assertNull(m.maxMinutes)
        assertEquals(listOf("Comedy", "1990s"), m.words)
    }

    @Test
    fun aGenreCanGo() {
        val m = osMoodOf("show me sci-fi movies")!!.without(setOf("Sci-fi"))
        assertEquals(emptyList<String>(), m.genres)
        assertEquals("movie", m.type)
    }

    @Test
    fun neverWithNothingLeft() {
        val m = osMoodOf("eighties films")!!
        assertEquals(m, m.without(setOf("1980s", "Films")))
    }
}
