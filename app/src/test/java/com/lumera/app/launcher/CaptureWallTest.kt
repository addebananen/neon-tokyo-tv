package com.lumera.app.launcher

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CaptureWallTest {
    @Test
    fun everyPictureHangsOnce() {
        for (n in 0..60) {
            val bands = wallBands(n, from = 5)
            assertEquals(n, bands.sumOf { it.count })
            var at = 5
            for (b in bands) { assertEquals(at, b.from); assertEquals(b.hang.count, b.count); at += b.count }
        }
    }

    @Test
    fun aLoneOneAcrossOnlyWhereThereIsNoOther() {
        for (n in 2..60) assertTrue("$n", wallBands(n).none { it.hang == Hang.One })
        assertEquals(listOf(Hang.One), wallBands(1).map { it.hang })
        assertEquals(listOf(Hang.Two, Hang.Two), wallBands(4).map { it.hang })
        assertEquals(listOf(Hang.LargeLeft, Hang.Two), wallBands(5).map { it.hang })
        assertEquals(listOf(Hang.LargeLeft, Hang.Three, Hang.LargeRight), wallBands(9).map { it.hang })
        assertEquals(Hang.LargeRight, wallBands(3, flip = true).single().hang)
    }

    private fun picture(w: Int, h: Int, x: IntRange, y: IntRange): (Int, Int) -> Int = { px, py -> if (px in x && py in y) 0xFF3060A0.toInt() else 0xFF000000.toInt() }

    @Test
    fun blackAtTheSidesOfAnOldConsolesPictureIsNotPartOfIt() {
        assertArrayEquals(intArrayOf(240, 0, 1440, 1080), CaptureUse.lit(1920, 1080, picture(1920, 1080, 240..1679, 0..1079)))
        assertArrayEquals(intArrayOf(0, 130, 1920, 820), CaptureUse.lit(1920, 1080, picture(1920, 1080, 0..1919, 130..949)))
        // black at one side only, or all of it, is the game's own
        assertArrayEquals(intArrayOf(0, 0, 1920, 1080), CaptureUse.lit(1920, 1080, picture(1920, 1080, 300..1919, 0..1079)))
        assertArrayEquals(intArrayOf(0, 0, 1920, 1080), CaptureUse.lit(1920, 1080) { _, _ -> 0xFF000000.toInt() })
    }

    @Test
    fun anOldPictureIsDrawnUpInWholePixelsOnly() {
        assertEquals(2, CaptureUse.wholeTimes(1440, 1080))
        assertEquals(1, CaptureUse.wholeTimes(2880, 2160))
        assertEquals(1, CaptureUse.wholeTimes(3840, 2160))
    }
}
