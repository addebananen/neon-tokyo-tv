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

    @Test fun theWordGoesBackToWhoeverFolded() {
        val all = listOf(fold(1, "Sara", opened = setOf(2)))
        // (only from one who has looked, and never from the folder)
        assertEquals(all, OsFolds.answeredIn(all, "tt1", 3, "Nils", "Sad", now))
        assertEquals(all, OsFolds.answeredIn(all, "tt1", 1, "Sara", "Sad", now))
        val told = OsFolds.answeredIn(all, "tt1", 2, "Nils", "Beautiful", now)
        assertEquals("Nils called it beautiful", told.single().answer?.words)
        assertEquals("Nils fell asleep", OsFoldAnswer(2, "Nils", "Fell asleep", now).words)
        assertEquals(told, OsFolds.read(OsFolds.words(told)))
        assertEquals(fold(2, "x").colour, told.single().colour)
        assertEquals(all, OsFolds.answeredIn(told, "tt1", 2, "Nils", null, now))
    }

    @Test fun whenItWasFolded() {
        assertEquals("today", osFoldedWhen(now - 3_600_000L, now, utc))
        assertEquals("yesterday", osFoldedWhen(now - day, now, utc))
        assertEquals("on Tuesday", osFoldedWhen(now - 3 * day, now, utc))
        assertEquals("12 Dec", osFoldedWhen(now - 20 * day, now, utc))
    }
}
