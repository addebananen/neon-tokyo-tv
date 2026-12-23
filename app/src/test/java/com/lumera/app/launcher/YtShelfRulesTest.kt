package com.lumera.app.launcher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class YtShelfRulesTest {
    @Test
    fun `a video left part way continues, one barely begun or all but done does not`() {
        assertTrue(YtShelfRules.partway(42))
        assertFalse(YtShelfRules.partway(1))
        assertFalse(YtShelfRules.partway(98))
    }

    @Test
    fun `the line under a title says who made it and how long it is`() {
        assertEquals("Continue watching \u00b7 Blender", YtShelfRules.line(true, "Blender", 635_000L, false))
        assertEquals("Blender \u00b7 11 min", YtShelfRules.line(false, "Blender", 635_000L, false))
        assertEquals("Blender \u00b7 1 h 4 min", YtShelfRules.line(false, "Blender", 3_840_000L, false))
        assertEquals("Blender \u00b7 2 h", YtShelfRules.line(false, "Blender", 7_200_000L, false))
        assertEquals("Lofi Girl \u00b7 Live", YtShelfRules.line(false, "Lofi Girl", 0L, true))
        assertEquals("On YouTube", YtShelfRules.line(false, " ", 0L, false))
    }
}
