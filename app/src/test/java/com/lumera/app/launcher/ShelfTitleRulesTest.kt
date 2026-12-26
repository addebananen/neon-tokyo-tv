package com.lumera.app.launcher

import org.junit.Assert.assertEquals
import org.junit.Test

class ShelfTitleRulesTest {
    @Test
    fun `a long title of two phrases stands on two lines, split at its dash`() {
        assertEquals("Tears of Steel\nBlender VFX Open Movie", ShelfTitleRules.video("Tears of Steel - Blender VFX Open Movie"))
    }

    @Test
    fun `a short one keeps one line, its hyphen set as a dash`() {
        assertEquals("Spring \u2013 Blender Open Movie", ShelfTitleRules.video("Spring - Blender Open Movie"))
    }

    @Test
    fun `a half too long for its line is left to the balanced breaks`() {
        assertEquals(
            "Big Buck Bunny 60fps 4K \u2013 Official Blender Foundation Short Film",
            ShelfTitleRules.video("Big Buck Bunny 60fps 4K - Official Blender Foundation Short Film")
        )
        assertEquals("Sintel \u2013 Third Open Movie by Blender Foundation", ShelfTitleRules.video("Sintel - Third Open Movie by Blender Foundation"))
    }

    @Test
    fun `a title without a dash is left as it is`() {
        assertEquals("Tokyo after midnight: a walk through Shinjuku in the rain", ShelfTitleRules.video("Tokyo after midnight: a walk through Shinjuku in the rain"))
    }
}
