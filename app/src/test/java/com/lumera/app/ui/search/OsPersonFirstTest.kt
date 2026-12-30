package com.lumera.app.ui.search

import com.lumera.app.data.tmdb.TmdbPersonHit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OsPersonFirstTest {
    private val zendaya = TmdbPersonHit(505710, "Zendaya", null, "Acting", "Dune")
    private val hanks = TmdbPersonHit(31, "Tom Hanks", null, "Acting", "Forrest Gump")
    private val penelope = TmdbPersonHit(955, "Penélope Cruz", null, "Acting", "Vanilla Sky")

    @Test fun wholeNameIsThePerson() {
        assertEquals(zendaya, osPersonFirst("zendaya", listOf(zendaya), "Becoming Zendaya"))
        assertEquals(hanks, osPersonFirst("Tom  Hanks ", listOf(hanks), "Forrest Gump"))
        assertEquals(penelope, osPersonFirst("penelope cruz", listOf(penelope), null))
    }

    @Test fun twoWordsAlmostWhole() {
        assertEquals(hanks, osPersonFirst("tom hank", listOf(hanks), null))
    }

    @Test fun aFewLettersOrATitleStayTitles() {
        assertNull(osPersonFirst("tom", listOf(hanks), null))
        assertNull(osPersonFirst("zend", listOf(zendaya), null))
        assertNull(osPersonFirst("zendaya", listOf(zendaya), "Zendaya"))
        assertNull(osPersonFirst("dune", emptyList(), "Dune"))
    }

    @Test fun someoneKnownStandsOverATitleOfTheirName() {
        val known = TmdbPersonHit(505710, "Zendaya", "photo", "Acting", "Dune", listOf("Spider-Man", "Dune", "Euphoria"))
        assertEquals(known, osPersonFirst("zendaya", listOf(known), "Zendaya"))
    }
}
