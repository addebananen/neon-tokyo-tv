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

    @Test
    fun smallInkDoesNotRead() {
        // a wide wordmark fills the box's width: 84 x 21 dp, half of it ink
        assertEquals(882f, osLogoInkArea(0.5f, 400, 100), 0.5f)
        // a tall one fills its height: 12.5 x 25 dp
        assertEquals(156.25f, osLogoInkArea(0.5f, 50, 100), 0.01f)
        assertEquals(0f, osLogoInkArea(0.5f, 0, 100), 0.001f)
        assertTrue(osLogoReads(0.4f, 750f))
        assertFalse(osLogoReads(0.4f, 175f))
    }
}
