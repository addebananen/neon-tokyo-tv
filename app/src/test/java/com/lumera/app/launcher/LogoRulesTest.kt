package com.lumera.app.launcher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LogoRulesTest {
    @Test
    fun logosOfEveryShapeTakeAboutTheSameRoom() {
        // a 3:1 logo: about 59 x 177 dp, its ink the shelf's whole share
        val (w3, h3) = LogoRules.size(3f)!!
        assertEquals(LogoRules.AREA, w3 * h3, 1f)
        // a wide 6:1 one stands lower, not twice as wide at the same height
        val (w6, h6) = LogoRules.size(6f)!!
        assertEquals(LogoRules.AREA, w6 * h6, 1f)
        assertTrue(h6 < h3 && w6 < 2f * w3)
    }

    @Test
    fun aTallLogoStopsUnderTheButtonsAndAVeryWideOneAtTheWordsWidth() {
        assertEquals(LogoRules.MAX_H, LogoRules.size(1.2f)!!.second, 0.01f)
        val (w, h) = LogoRules.size(16f)!!
        assertEquals(LogoRules.MAX_W, w, 0.01f)
        assertTrue(h < LogoRules.MIN_H)
    }

    @Test
    fun noSizeBeforeTheLogoIsKnown() {
        assertNull(LogoRules.size(0f))
        assertNull(LogoRules.size(Float.NaN))
    }
}
