package com.lumera.app.launcher

import org.junit.Assert.assertEquals
import org.junit.Test

class ShelfTitleRulesTest {
    @Test
    fun `a long title of two phrases stands as a title and its subtitle, split at its dash`() {
        assertEquals("Tears of Steel" to "Blender VFX Open Movie", ShelfTitleRules.lines("Tears of Steel - Blender VFX Open Movie"))
        assertEquals("Tears of Steel\nBlender VFX Open Movie", ShelfTitleRules.video("Tears of Steel - Blender VFX Open Movie"))
    }

    @Test
    fun `a short one keeps one line, its hyphen set as a dash`() {
        assertEquals("Spring \u2013 Blender Open Movie" to null, ShelfTitleRules.lines("Spring - Blender Open Movie"))
    }

    @Test
    fun `a second phrase too long for one line of the title takes the subtitle's smaller line`() {
        assertEquals(
            "Big Buck Bunny" to "Official Blender Foundation Short Film",
            ShelfTitleRules.lines("Big Buck Bunny 60fps 4K - Official Blender Foundation Short Film")
        )
        assertEquals("Sintel" to "Third Open Movie by Blender Foundation", ShelfTitleRules.lines("Sintel - Third Open Movie by Blender Foundation"))
    }

    @Test
    fun `a subtitle too long even for its smaller line is left to the balanced breaks`() {
        val long = "Night walk - an hour through Shinjuku, Shibuya and Harajuku in the rain"
        assertEquals("Night walk \u2013 an hour through Shinjuku, Shibuya and Harajuku in the rain" to null, ShelfTitleRules.lines(long))
    }

    @Test
    fun `a title without a dash is left as it is`() {
        assertEquals("Tokyo after midnight: a walk through Shinjuku in the rain" to null, ShelfTitleRules.lines("Tokyo after midnight: a walk through Shinjuku in the rain"))
    }

    @Test
    fun `what was put in a title to be searched for is left out`() {
        assertEquals("Mariya Takeuchi - Plastic Love", ShelfTitleRules.tidy("Mariya Takeuchi - Plastic Love (Official Music Video) [4K]"))
        assertEquals("Driving in Tokyo at night", ShelfTitleRules.tidy("Driving in Tokyo at night 4K 60fps | Rambalac #tokyo #japan"))
        assertEquals("Rain on the window", ShelfTitleRules.tidy("\uD83C\uDF27\uFE0F Rain on the window \uD83D\uDE34"))
        assertEquals("The (second) life of Anna", ShelfTitleRules.tidy("The (second) life of Anna"))
        assertEquals("4K", ShelfTitleRules.tidy("4K"))
        assertEquals("#1", ShelfTitleRules.tidy("#1"))
    }
}
