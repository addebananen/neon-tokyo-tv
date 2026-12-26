package com.lumera.app.youtube.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StillBarsTest {
    /** Stripes, so something is on it. */
    private fun busy(x: Int, y: Int) = if ((x / 20 + y / 20) % 2 == 0) 60 else 180

    @Test
    fun aWholePictureHasNoBars() = assertEquals(0 to 0, stillBars(640, 360, ::busy))

    @Test
    fun anOldFilmsBarsAreFound() {
        assertEquals(80 to 0, stillBars(640, 360) { x, y -> if (x < 80 || x >= 560) 4 else busy(x, y) })
        assertEquals(0 to 45, stillBars(640, 360) { x, y -> if (y < 45 || y >= 315) 4 else busy(x, y) })
    }

    @Test
    fun aPlainPlateIsNoMoment() {
        assertNull(stillBars(640, 360) { x, y -> 70 + (x + y) / 60 })
        // (nor one between bars)
        assertNull(stillBars(640, 360) { x, _ -> if (x < 80 || x >= 560) 0 else 80 })
        assertNull(stillBars(640, 360) { _, _ -> 3 })
    }

    @Test
    fun aDarkSideAloneIsThePicturesOwn() = assertEquals(0 to 0, stillBars(640, 360) { x, y -> if (x < 90) 5 else busy(x, y) })
}
