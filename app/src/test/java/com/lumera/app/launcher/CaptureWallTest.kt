package com.lumera.app.launcher

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CaptureWallTest {
    private fun wide(rows: List<WallRow>, aspects: List<Float>, from: Int = 0) = rows.map { r -> r.high * aspects.subList(r.from - from, r.from - from + r.count).sum() + 10f * (r.count - 1) }

    @Test
    fun everyPictureHangsOnceInRowsAsWideAsTheWall() {
        val shapes = listOf(4f / 3f, 16f / 9f, 10f / 9f, 2.35f, 1.14f)
        for (n in 0..60) for (one in shapes) for (mix in listOf(false, true)) {
            val aspects = List(n) { if (mix) shapes[(it * 7 + n) % shapes.size] else one }
            val rows = wallRows(aspects, 632f, 10f, from = 5)
            assertEquals(n, rows.sumOf { it.count })
            var at = 5
            for (r in rows) { assertEquals(at, r.from); at += r.count; assertTrue("$n $one: ${r.high}", r.high in 84f..WALL_MOST) }
            for ((r, w) in rows.zip(wide(rows, aspects, 5))) {
                assertTrue("$n $one: $w", w < 632.1f)
                if (r.high < WALL_MOST) assertEquals(632f, w, 0.1f)
            }
        }
    }

    @Test
    fun aLoneOneNeverFillsTheWholeWall() {
        assertEquals(listOf(WallRow(0, 1, WALL_MOST)), wallRows(listOf(4f / 3f), 632f, 10f))
        // and with others there is none alone, nor three rows alike after each other in a long one
        for (n in 2..40) assertTrue("$n", wallRows(List(n) { 4f / 3f }, 632f, 10f).none { it.count == 1 })
        val rows = wallRows(List(24) { 4f / 3f }, 632f, 10f)
        assertTrue(rows.map { it.count }.toString(), rows.windowed(3).none { (a, b, c) -> a.count == b.count && b.count == c.count })
    }

    @Test
    fun gamesWithOnePictureShareTheirRows() {
        assertEquals(listOf(8, 6, 2), wallRuns(listOf(8, 1, 5, 2)))
        assertEquals(listOf(3, 3, 4), wallRuns(listOf(3, 1, 1, 1, 4)))
        assertEquals(listOf(5), wallRuns(listOf(4, 1)))
        assertEquals(listOf(1), wallRuns(listOf(1)))
        assertEquals(emptyList<Int>(), wallRuns(emptyList()))
    }

    @Test
    fun theWallsCardShowsWholePicturesRightAcross() {
        for (one in listOf(4f / 3f, 16f / 9f, 10f / 9f)) {
            val rows = smallRows(List(6) { one }, 234f, 132f, 3f)
            assertEquals("$one", 2, rows.size)
            assertTrue("$one $rows", rows[0].high + rows[1].high + 3f in 118f..176f)
        }
        assertEquals(1, smallRows(listOf(1.5f), 234f, 132f, 3f).size)
        assertEquals(0, smallRows(emptyList(), 234f, 132f, 3f).size)
    }

    @Test
    fun thePlaceOfAnOldScreenIsFoundAndATitleInTheDarkIsNot() {
        val old = CaptureShapes.shapeIn(480, 270, picture(480, 270, 60..419, 0..269))!!
        assertEquals(4f / 3f, old.aspect, 0.02f)
        assertTrue(old.x > 0.12f && old.x < 0.13f)
        assertEquals(16f / 9f, CaptureShapes.shapeIn(480, 270, picture(480, 270, 0..479, 0..269))!!.aspect, 0.01f)
        assertEquals(2.35f, CaptureShapes.shapeIn(480, 270, picture(480, 270, 0..479, 33..236))!!.aspect, 0.05f)
        // a word in the middle of a black screen
        assertEquals(null, CaptureShapes.shapeIn(480, 270, picture(480, 270, 180..299, 100..160)))
        assertEquals(null, CaptureShapes.shapeIn(480, 270) { _, _ -> 0xFF000000.toInt() })
    }

    @Test
    fun aLargeTitleInTheGamesOwnDarkIsNotCutToItsLetters() {
        // two lines of letters and one under them, as wide and tall as a screen could be: lit here and there along their edges only
        val title: (Int, Int) -> Int = { x, y ->
            val line = (y in 30..89 && x in 60..419) || (y in 120..179 && x in 75..419) || (y in 215..239 && x in 90..390)
            if (line && (x / 9) % 2 == 0) 0xFF40C0E0.toInt() else 0xFF000000.toInt()
        }
        assertArrayEquals(intArrayOf(0, 0, 480, 270), CaptureUse.lit(480, 270, title))
        assertEquals(null, CaptureShapes.shapeIn(480, 270, title))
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

    @Test
    fun aSmallCaptureHangsOnHomeInWholePixelsAtTheRightMargin() {
        fun at(w: Int, h: Int) = CaptureUse.hangs(w, h, 1920f, 342f, 3618f, 1074f)
        // (a Super Nintendo's: three times, in the middle of its place's height)
        assertEquals(listOf(2850f, 372f, 3618f, 1044f, 3f), at(256, 224).toList())
        // (kept from the TV's own 4K: shrunk to fit, its shape kept)
        at(2880, 2160).let { assertEquals(1074f - 342f, it[3] - it[1], 1f); assertEquals(4f / 3f, (it[2] - it[0]) / (it[3] - it[1]), 0.01f) }
    }

    @Test
    fun theLightIsAColourThePictureHas() {
        val orange = 0xFFFF7A1A.toInt(); val blue = 0xFF2A6CFF.toInt(); val black = 0xFF000000.toInt()
        // (more blue than orange: blue, never the magenta between them)
        assertEquals(221f, strongestHue(IntArray(100) { if (it < 35) orange else if (it < 95) blue else black })!![0], 3f)
        assertEquals(25f, strongestHue(IntArray(100) { if (it < 60) orange else blue })!![0], 3f)
        // (red on both sides of nought)
        strongestHue(IntArray(100) { if (it % 2 == 0) 0xFFFF1010.toInt() else 0xFFFF0A20.toInt() })!![0].let { assertEquals(true, it > 350f || it < 10f) }
        assertEquals(null, strongestHue(IntArray(100) { 0xFF808080.toInt() }))
    }
}
