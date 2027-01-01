package com.lumera.app.launcher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ShelfLineRulesTest {
    @Test
    fun `a video part way says whose it is and how long is left`() {
        assertEquals("Blender" to "12 min left", ShelfLineRules.line("Continue watching · Blender", null, new = false, bar = true, left = "12 min left"))
    }

    @Test
    fun `an episode part way needs no word for going on`() {
        assertEquals("S3 E7" to "24 min left", ShelfLineRules.line(null, "S3 E7", new = false, bar = true, left = "24 min left"))
        assertEquals("New episode · S3 E8" to null, ShelfLineRules.line(null, "S3 E8", new = true, bar = false, left = null))
    }

    @Test
    fun `with nothing else to say it still says why it is here`() {
        assertEquals("Continue watching" to null, ShelfLineRules.line(null, null, new = false, bar = false, left = null))
        assertEquals("Continue watching · Blender" to null, ShelfLineRules.line("Continue watching · Blender", null, new = false, bar = false, left = null))
        assertEquals(null to "1 h left", ShelfLineRules.line(null, null, new = false, bar = true, left = "1 h left"))
    }

    @Test
    fun `a song's time left is told in whole minutes and its last one as such`() {
        assertEquals("2 min left", MusicShelfRules.left(112_000L))
        assertEquals("2 min left", MusicShelfRules.left(91_000L))
        assertEquals("1 min left", MusicShelfRules.left(60_000L))
        assertEquals("Last minute", MusicShelfRules.left(15_000L))
    }

    @Test
    fun `a dark picture asks for no more night under the words and a white one for all of it`() {
        assertEquals(0f, PictureLightRules.depth(0.2f), 0.001f)
        assertEquals(1f, PictureLightRules.depth(0.95f), 0.001f)
        assertEquals(PictureLight(0f, 0f, 0f), PictureLightRules.of { _, _ -> 0.1f })
        val sky = PictureLightRules.of { _, y -> if (y < 20) 0.9f else 0.1f }
        assertEquals(1f, sky.clock, 0.001f)
        assertEquals(1f, sky.buttons, 0.001f)
        assertEquals(0f, sky.rows, 0.001f)
    }

    @Test
    fun `a photo's night is its own shadows' colour, deep and never a colour of its own`() {
        // a warm room under a pale window: the night is brown, not the sea's blue
        val warm = PictureLightRules.nightOf(IntArray(100) { if (it < 60) 0x5A3018 else 0xE8F0FF })
        assertTrue((warm shr 16 and 255) > (warm and 255))
        assertTrue((warm shr 16 and 255) <= 34)
        assertTrue((warm and 255) >= 11)
        val grey = PictureLightRules.nightOf(IntArray(10) { 0x202020 })
        assertEquals(grey shr 16 and 255, grey and 255)
        assertEquals(0x0A1430, PictureLightRules.nightOf(IntArray(0)))
    }

    @Test
    fun `a golden sky's night goes redder, a green hill's does not`() {
        val gold = PictureLightRules.nightOf(IntArray(100) { if (it < 55) 0x4A3A20 else 0xF0C85A })
        assertTrue((gold shr 16 and 255) > 1.7f * (gold shr 8 and 255))
        val hill = PictureLightRules.nightOf(IntArray(100) { if (it < 55) 0x283E22 else 0x96B050 })
        assertTrue((hill shr 8 and 255) > (hill shr 16 and 255))
    }

    @Test
    fun `the line between two looks goes to the screen's very edges and no further`() {
        assertEquals(0.55f, LookLine.moved(LookLine.MIDDLE, 0.05f), 0.0001f)
        assertEquals(0f, LookLine.moved(0.02f, -0.05f), 0f)
        assertEquals(1f, LookLine.moved(0.98f, 0.05f), 0f)
    }

    @Test
    fun `one bright spark doesn't make a picture bright, a cloud behind the words does`() {
        assertTrue(PictureLightRules.bright(FloatArray(100) { if (it < 5) 1f else 0.1f }) < 0.2f)
        assertTrue(PictureLightRules.bright(FloatArray(100) { if (it < 40) 0.9f else 0.1f }) > 0.8f)
    }

    @Test
    fun `a card tucked away on the left keeps its icon in the strip that shows`() {
        assertTrue(SwitcherRules.toStrip(-1f) > SwitcherRules.toStrip(1f))
        assertEquals(0f, SwitcherRules.stripShrink(0f), 0.001f)
        // (the icon is about a quarter of the card's width: whole within the strip beside the front card)
        val width = 0.25f * (1f - SwitcherRules.stripShrink(-1f))
        assertTrue("$width", 0.5f - SwitcherRules.toStrip(-1f) + width / 2 < 0.13f)
    }
}
