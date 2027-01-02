package com.lumera.app.ui.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OsFoldsTest {
    private val day = 86_400_000L
    private val utc = java.time.ZoneId.of("UTC")
    // a Friday, 20:00
    private val now = java.time.ZonedDateTime.of(2027, 1, 1, 20, 0, 0, 0, utc).toInstant().toEpochMilli()
    private fun fold(by: Int, who: String, opened: Set<Int> = emptySet()) = OsFold("tt1", "movie", "Arrival", null, "2016", by, who, now - day, opened)

    @Test fun theCornerIsSmoothAgainForTheOneWhoLooked() {
        val f = fold(1, "Sara", opened = setOf(2))
        assertTrue(f.shownTo(1))
        assertFalse(f.shownTo(2))
        assertTrue(f.shownTo(3))
        assertFalse(f.shownTo(null))
    }

    @Test fun keptAndReadBack() {
        val all = listOf(fold(1, "Sara", opened = setOf(2, 5)), fold(3, "Nils").copy(poster = "https://x/y", year = null))
        assertEquals(all, OsFolds.read(OsFolds.words(all)))
        assertEquals(emptyList<OsFold>(), OsFolds.read("not json"))
    }

    @Test fun theRowSaysWho() {
        assertEquals("Sara folded this for you", OsFolds.head(listOf(fold(1, "Sara"))))
        assertEquals("Sara folded these for you", OsFolds.head(listOf(fold(1, "Sara"), fold(1, "Sara"))))
        assertEquals("Folded for you", OsFolds.head(listOf(fold(1, "Sara"), fold(3, "Nils"))))
    }

    @Test fun whenItWasFolded() {
        assertEquals("today", osFoldedWhen(now - 3_600_000L, now, utc))
        assertEquals("yesterday", osFoldedWhen(now - day, now, utc))
        assertEquals("on Tuesday", osFoldedWhen(now - 3 * day, now, utc))
        assertEquals("12 Dec", osFoldedWhen(now - 20 * day, now, utc))
    }
}
