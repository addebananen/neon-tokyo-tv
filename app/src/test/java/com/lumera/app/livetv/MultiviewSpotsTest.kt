package com.lumera.app.livetv

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MultiviewSpotsTest {
    private val full = 850f
    private val tall = 484f

    private fun fits(spots: List<MultiviewSpot>) {
        for (s in spots) {
            val h = s.h + if (s.info) 42f else 0f
            assertTrue("x ${s.x} w ${s.w}", s.x >= -0.01f && s.x + s.w <= full + 0.01f)
            assertTrue("y ${s.y} h $h", s.y >= -0.01f && s.y + h <= tall + 0.01f)
        }
    }

    @Test
    fun twoSideBySideAsBefore() {
        val s = multiviewSpots(2, featured = false, framed = 0, full = full, tall = tall)
        assertEquals(418f, s[0].w, 0.01f)
        assertEquals(s[0].y, s[1].y, 0.01f)
        fits(s)
    }

    @Test
    fun theBigPictureIsTheFramedOneAndFillsTheWidth() {
        for (n in 2..4) for (framed in 0 until n) {
            val s = multiviewSpots(n, featured = true, framed = framed, full = full, tall = tall)
            val big = s[framed]
            assertTrue(s.withIndex().all { (i, o) -> i == framed || o.w < big.w })
            assertEquals(full, s.maxOf { it.x + it.w } - s.minOf { it.x }, 1f)
            fits(s)
        }
    }

    @Test
    fun twoBigPictureIsFarLargerThanTheGrid() {
        val grid = multiviewSpots(2, featured = false, framed = 0, full = full, tall = tall)
        val big = multiviewSpots(2, featured = true, framed = 1, full = full, tall = tall)
        assertTrue(big[1].w > grid[1].w * 1.3f)
    }

    @Test
    fun twoStackedStandWithinTheBigPicture() {
        for (framed in 0 until 3) {
            val s = multiviewSpots(3, featured = true, framed = framed, full = full, tall = tall)
            val big = s[framed]
            val side = s.filterIndexed { i, _ -> i != framed }
            val bigFoot = big.y + big.h
            // (top and foot level with the big picture, and the big picture as it stands with one
            // stacked beside it, so adding a channel moves nothing)
            assertEquals(big.y, side.minOf { it.y }, 0.01f)
            assertEquals(bigFoot, side.maxOf { it.y + it.h }, 0.01f)
            val one = multiviewSpots(2, featured = true, framed = 0, full = full, tall = tall)
            assertEquals(one[0].w, big.w, 0.01f)
            assertEquals(one[1].x, side[0].x, 0.01f)
            fits(s)
        }
    }

    @Test
    fun fourInASquare() {
        val s = multiviewSpots(4, featured = false, framed = 0, full = full, tall = tall)
        assertEquals(s[0].y, s[1].y, 0.01f)
        assertTrue(s[2].y > s[0].y)
        fits(s)
    }

    @Test
    fun threeKeepTheSquaresPlacesWithRoomToAdd() {
        val four = multiviewSpots(4, featured = false, framed = 0, full = full, tall = tall)
        val three = multiviewSpots(3, featured = false, framed = 0, full = full, tall = tall, addSlot = true)
        // (the third at the square's left, the fourth place left free)
        assertEquals(four[2].x, three[2].x, 0.01f)
        assertEquals(four[2].y, three[2].y, 0.01f)
        // (without the room to add, the third stands centred under the two)
        val centred = multiviewSpots(3, featured = false, framed = 0, full = full, tall = tall)
        assertTrue(centred[2].x > three[2].x)
        fits(three)
    }
}
