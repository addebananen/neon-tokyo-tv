package com.lumera.app.os

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OsGlowTest {
    private fun hue(rgb: Int) = OsGlow.hsv(rgb)[0]

    @Test
    fun aPictureWithLittleColourLendsNone() {
        assertNull(OsGlow.of(0x787880))   // grey
        assertNull(OsGlow.of(0xF0E6C8))   // a cream sleeve
        assertNull(OsGlow.of(0x0A0A12))   // near black
    }

    @Test
    fun goldAndOrangeAreSteeredToCoralNeverBrown() {
        val gold = OsGlow.of(0xE6AA23)!!
        assertTrue("gold went to ${hue(gold)}", hue(gold) < 15f || hue(gold) > 340f)
        val milkChocolate = OsGlow.of(0x624935)!!
        assertTrue(hue(milkChocolate) < 15f)
        val lime = OsGlow.of(0x8CD23C)!!
        assertTrue("lime went to ${hue(lime)}", hue(lime) in 120f..145f)
    }

    @Test
    fun coolAndPinkHuesAreKeptAndMadeClear() {
        val blue = OsGlow.of(0x285AC8)!!
        assertEquals(hue(0x285AC8), hue(blue), 2f)
        val hsv = OsGlow.hsv(OsGlow.of(0x6A5A8C)!!)
        assertTrue(hsv[1] >= 0.69f)
        assertTrue(hsv[2] in 0.59f..0.93f)
        val pink = OsGlow.of(0xFF4FA0)!!
        assertEquals(hue(0xFF4FA0), hue(pink), 2f)
    }

    @Test
    fun hsvRoundTrips() {
        for (c in listOf(0xFF0000, 0x00FF00, 0x0000FF, 0x123456, 0xABCDEF, 0x7F3F1F)) {
            assertEquals(c, OsGlow.rgbOf(OsGlow.hsv(c)))
        }
    }
}
