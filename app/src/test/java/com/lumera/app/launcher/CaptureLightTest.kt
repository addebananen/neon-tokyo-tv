package com.lumera.app.launcher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CaptureLightTest {
    @Test
    fun oneColourStaysItself() {
        val px = IntArray(96 * 54) { 0xFF3A7BC8.toInt() }
        softened(px, 96, 54, 3, 3)
        assertTrue(px.all { it == 0xFF3A7BC8.toInt() })
    }

    @Test
    fun aBrightPointSpreadsEvenlyAndLosesNothingButItsEdge() {
        val w = 33
        val px = IntArray(w * w) { 0xFF000000.toInt() }
        for (y in 14..18) for (x in 14..18) px[y * w + x] = 0xFFFFFFFF.toInt()
        softened(px, w, w, 2, 2)
        fun red(x: Int, y: Int) = px[y * w + x] shr 16 and 255
        assertEquals(red(10, 16), red(22, 16))
        assertEquals(red(16, 10), red(16, 22))
        assertTrue(red(16, 16) in 1..254)
        assertTrue(red(16, 16) > red(12, 16))
        assertEquals(0, red(2, 2))
    }
}
