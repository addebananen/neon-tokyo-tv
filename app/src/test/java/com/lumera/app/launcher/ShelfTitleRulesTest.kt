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
            "Big Buck Bunny 60fps 4K" to "Official Blender Foundation Short Film",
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
}
