package com.lumera.app.youtube

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class YtStoryboardTest {
    // YouTube's usual storyboard: 160x90 pictures, 5 x 5 to a sheet, one every 2 s
    private val board = YtStoryboard(2_000, 5, 5, 160, 90) { n -> "sheet$n" }

    @Test
    fun theFirstPictureIsTheFirstSheetsCorner() {
        val s = board.at(0)!!
        assertEquals("sheet0", s.url)
        assertEquals(0, s.x)
        assertEquals(0, s.y)
    }

    @Test
    fun picturesRunAlongRowsThenDown() {
        // 13 s: the 7th picture (index 6): second row, second column
        val s = board.at(13_000)!!
        assertEquals("sheet0", s.url)
        assertEquals(160, s.x)
        assertEquals(90, s.y)
        // the last of the first sheet: 48 s, index 24
        val end = board.at(49_999)!!
        assertEquals("sheet0", end.url)
        assertEquals(640, end.x)
        assertEquals(360, end.y)
    }

    @Test
    fun theNextSheetStartsAfterTwentyFive() {
        val s = board.at(50_000)!!
        assertEquals("sheet1", s.url)
        assertEquals(0, s.x)
        assertEquals(0, s.y)
    }

    @Test
    fun noPicturesWhereTheBoardSaysNothing() {
        assertNull(YtStoryboard(0, 5, 5, 160, 90) { "x" }.at(1_000))
        assertNull(YtStoryboard(2_000, 5, 5, 160, 90) { null }.at(1_000))
        // (before the start counts as the start)
        assertEquals("sheet0", board.at(-500)!!.url)
    }
}
