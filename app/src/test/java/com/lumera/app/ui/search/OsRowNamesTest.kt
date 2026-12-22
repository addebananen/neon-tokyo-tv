package com.lumera.app.ui.search

import org.junit.Assert.assertEquals
import org.junit.Test

class OsRowNamesTest {
    @Test
    fun `a prefix two titles share is left off`() {
        assertEquals(
            listOf("Homecoming", "No Way Home", "Far From Home", "Dune", "Euphoria"),
            osRowNames(listOf("Spider-Man: Homecoming", "Spider-Man: No Way Home", "Spider-Man: Far From Home", "Dune", "Euphoria"))
        )
    }

    @Test
    fun `a prefix only one title has stays`() {
        assertEquals(
            listOf("Dune: Part Two", "Spider-Man: No Way Home", "Euphoria"),
            osRowNames(listOf("Dune: Part Two", "Spider-Man: No Way Home", "Euphoria"))
        )
    }

    @Test
    fun `a name that is all prefix stays whole`() {
        assertEquals(
            listOf("Alien:", "Romulus", "Covenant"),
            osRowNames(listOf("Alien:", "Alien: Romulus", "Alien: Covenant"))
        )
    }
}
