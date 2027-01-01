package com.lumera.app.ui.search

import org.junit.Assert.assertEquals
import org.junit.Test

class OsWishLineTest {
    @Test
    fun saysTheWholeWish() {
        assertEquals(
            "Comedy films from the 1990s, under 2 h, best known first",
            osWishLine(listOf("Comedy", "1990s", "Under 2 h", "Films"))
        )
    }

    @Test
    fun bothKindsWithNoKindChip() {
        assertEquals("Horror films and series, best known first", osWishLine(listOf("Horror")))
    }

    @Test
    fun twoGenres() {
        assertEquals(
            "Romance and comedy films from the 1980s, best known first",
            osWishLine(listOf("Romance", "Comedy", "1980s", "Films"))
        )
    }

    @Test
    fun onlyAKindLeft() {
        assertEquals("Series from the 2000s, best known first", osWishLine(listOf("2000s", "Series")))
    }

    @Test
    fun `one's own word is said as one said it`() {
        assertEquals("What you called Beautiful", osWishLine(listOf("Stamped Beautiful")))
    }

    @Test
    fun `a wish too long for the line gives its place to one that fits`() {
        assertEquals(listOf("aaaa", "cc", "bbbbbbbb"), osFitFirst(listOf("aaaa", "bbbbbbbb", "cc"), 7f) { it.length.toFloat() })
    }
}
