package com.lumera.app.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TitleLogoTest {

    private val transparent = 0x00000000

    /** A 48x16 logo: [ink] covers [coverage] of it, [outline] another slice, the rest is clear. */
    private fun logo(ink: Int, coverage: Float, outline: Int? = null, outlineCoverage: Float = 0f): IntArray {
        val pixels = IntArray(48 * 16) { transparent }
        val inked = (pixels.size * coverage).toInt()
        val outlined = (pixels.size * outlineCoverage).toInt()
        for (i in 0 until inked) pixels[i] = ink
        if (outline != null) for (i in inked until inked + outlined) pixels[i] = outline
        return pixels
    }

    @Test
    fun blackLetteringIsDark() {
        assertTrue(isDarkLogo(logo(0xFF000000.toInt(), 0.4f)))
    }

    @Test
    fun navyLetteringIsDark() {
        assertTrue(isDarkLogo(logo(0xFF1B1F5E.toInt(), 0.35f)))
    }

    @Test
    fun whiteLetteringIsNot() {
        assertFalse(isDarkLogo(logo(0xFFFFFFFF.toInt(), 0.4f)))
    }

    @Test
    fun darkLetteringWithALightOutlineStaysAsItIs() {
        assertFalse(isDarkLogo(logo(0xFF000000.toInt(), 0.3f, 0xFFF0F0F0.toInt(), 0.15f)))
    }

    @Test
    fun aLogoOnItsOwnSolidBackgroundIsLeftAlone() {
        assertFalse(isDarkLogo(logo(0xFF050505.toInt(), 1f)))
    }

    @Test
    fun slateLetteringIsDarkOnlyInTheOs() {
        // (grey-blue lettering of mean light ~0.37: 1.3:1 on the OS's deep blue)
        val slate = logo(0xFF5A6470.toInt(), 0.4f)
        assertFalse(isDarkLogo(slate))
        assertTrue(isDarkLogo(slate, os = true))
    }

    @Test
    fun mutedSteelBlueLetteringIsLitInTheOs() {
        // (a blue-grey with a little colour, as The Odyssey's: about 1.5:1 in the hero)
        val steel = logo(0xFF6482AA.toInt(), 0.4f)
        assertFalse(isDarkLogo(steel))
        assertTrue(isDarkLogo(steel, os = true))
    }

    @Test
    fun aDimColouredLogoKeepsItsColourInTheOs() {
        // (teal lettering as dim as the slate, but with colour of its own)
        assertFalse(isDarkLogo(logo(0xFF15705F.toInt(), 0.4f), os = true))
    }

    @Test
    fun halfClearLightLetteringIsDarkOnlyInTheOs() {
        // A light grey at about 35 % reads as dim slate over the night
        val haze = logo(0x5AA0A8B0, 0.4f)
        assertFalse(isDarkLogo(haze))
        assertTrue(isDarkLogo(haze, os = true))
        assertTrue(logoAlphaGain(haze) > 2f)
    }

    @Test
    fun aSolidLogoKeepsItsOpacity() {
        assertEquals(1f, logoAlphaGain(logo(0xFF5A6470.toInt(), 0.4f)), 0f)
    }

    @Test
    fun halfClearWhiteStaysAsItIs() {
        assertFalse(isDarkLogo(logo(0x99FFFFFF.toInt(), 0.4f), os = true))
    }

    @Test
    fun anEmptyImageIsLeftAlone() {
        assertFalse(isDarkLogo(IntArray(48 * 16) { transparent }))
    }

    @Test
    fun boundsHugTheLettering() {
        val pixels = IntArray(10 * 6) { transparent }
        pixels[2 * 10 + 3] = 0xFFFFFFFF.toInt()
        pixels[4 * 10 + 7] = 0x80FFFFFF.toInt()
        assertEquals(PixelBounds(3, 2, 8, 5), visibleBounds(pixels, 10, 6))
    }

    @Test
    fun aFaintHazeAroundTheLogoIsTrimmed() {
        val pixels = IntArray(10 * 6) { 0x08FFFFFF }
        pixels[3 * 10 + 5] = 0xFF000000.toInt()
        assertEquals(PixelBounds(5, 3, 6, 4), visibleBounds(pixels, 10, 6))
    }

    @Test
    fun aLogoFillingTheImageKeepsItAll() {
        assertEquals(PixelBounds(0, 0, 4, 3), visibleBounds(IntArray(4 * 3) { 0xFF336699.toInt() }, 4, 3))
    }

    @Test
    fun anEmptyImageHasNoBounds() {
        assertNull(visibleBounds(IntArray(16) { transparent }, 4, 4))
    }

    @Test
    fun halfClearLetteringIsToldFromSoftEdges() {
        // light grey drawn at 40 %: even its most solid pixels are half clear
        assertTrue(halfClearLettering(logo(0x66D0D4DA, 0.4f)))
        // white lettering whose soft edges are half clear but whose body is whole
        assertFalse(halfClearLettering(logo(0xFFFFFFFF.toInt(), 0.3f, 0x66FFFFFF, 0.1f)))
    }

    @Test
    fun colourlessIsByOpacity() {
        assertTrue(colourless(logo(0x66D0D4DA, 0.4f)))
        assertFalse(colourless(logo(0xFFE0402A.toInt(), 0.4f)))
    }
}
