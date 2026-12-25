package com.lumera.app.data.trakt

import org.junit.Assert.assertEquals
import org.junit.Test

class TraktListChangesTest {
    private fun changes(local: List<String>, onTrakt: Set<String>, seen: Set<String> = emptySet(), toRemove: Set<String> = emptySet()) =
        TraktListChanges.of(local, onTrakt, seen, toRemove).run { Triple(pull, drop, send) }

    @Test fun `the first link sends the list here and takes nothing off it`() {
        assertEquals(Triple(setOf("tt3"), emptySet<String>(), setOf("tt1", "tt2")), changes(listOf("tt1", "tt2"), setOf("tt3")))
    }

    @Test fun `taken off elsewhere leaves here, added here while Trakt was away is sent`() {
        assertEquals(
            Triple(emptySet<String>(), setOf("tt1"), setOf("tt9")),
            changes(listOf("tt1", "tt2", "tt9"), setOf("tt2"), seen = setOf("tt1", "tt2"))
        )
    }

    @Test fun `taken off here stays off until Trakt knows`() {
        assertEquals(Triple(emptySet<String>(), emptySet<String>(), emptySet<String>()), changes(emptyList(), setOf("tt1"), seen = setOf("tt1"), toRemove = setOf("tt1")))
    }

    @Test fun `a title with another id is left alone`() {
        assertEquals(Triple(emptySet<String>(), emptySet<String>(), emptySet<String>()), changes(listOf("kitsu:7"), emptySet(), seen = setOf("kitsu:7")))
    }
}
