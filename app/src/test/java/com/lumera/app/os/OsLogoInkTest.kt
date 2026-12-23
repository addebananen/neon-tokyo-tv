package com.lumera.app.os

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OsLogoInkTest {
    @Test
    fun shareCountsOpaquePixels() {
        assertEquals(0.5f, osInkShare(intArrayOf(255, 0, 200, 10)), 0.001f)
        assertEquals(0f, osInkShare(intArrayOf()), 0.001f)
    }

    @Test
    fun thinAndSolidLogosDoNotRead() {
        assertFalse(osLogoReads(0.08f))
        assertFalse(osLogoReads(0.97f))
        assertTrue(osLogoReads(0.4f))
    }
}
