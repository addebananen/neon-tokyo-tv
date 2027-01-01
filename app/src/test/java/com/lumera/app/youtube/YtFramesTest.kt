package com.lumera.app.youtube

import com.lumera.app.youtube.ui.WallHang
import com.lumera.app.youtube.ui.wallSpots
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class YtFramesTest {
    private val gap = 8f
    private fun across(shapes: List<Float>, l: YtFrames.Line) = shapes.subList(l.from, l.from + l.count).sumOf { (it * l.height).toDouble() }.toFloat() + gap * (l.count - 1)

    @Test fun every_frame_hangs_once_and_lines_end_at_the_edge() {
        val shapes = listOf(16f / 9, 2.39f, 16f / 9, 4f / 3, 1.85f, 16f / 9, 9f / 16, 16f / 9, 2.39f, 16f / 9, 4f / 3, 1f, 16f / 9)
        val lines = YtFrames.hung(shapes, 850f, 236f, gap)
        assertEquals(shapes.indices.toList(), lines.flatMap { l -> (l.from until l.from + l.count).toList() })
        lines.dropLast(1).forEach { assertEquals(850f, across(shapes, it), 1f) }
        lines.forEach { assertTrue("${it.height}", across(shapes, it) <= 851f && it.height in 60f..400f) }
        assertTrue("lines of one height are a grid", lines.map { it.height.toInt() }.distinct().size > 1)
    }

    @Test fun one_frame_is_not_blown_up() {
        val one = YtFrames.hung(listOf(9f / 16), 850f, 236f, gap).single()
        assertTrue(one.height <= 236f * 1.25f)
        assertTrue(YtFrames.hung(emptyList(), 850f, 236f, gap).isEmpty())
    }

    @Test fun a_second_reads_as_a_clock() {
        assertEquals("4:02", YtFrames.clock(242_900))
        assertEquals("1:00:05", YtFrames.clock(3_605_000))
    }

    @Test fun no_sleeve_hangs_on_another_nor_over_the_one_that_plays() {
        for (how in WallHang.entries) {
            val spots = wallSpots(how)
            for ((i, a) in spots.withIndex()) {
                assertTrue("$how ${a.c} ${a.r}", a.c + a.s <= 0f || a.c >= 3f || a.r + a.s <= 0f || a.r >= 3f)
                for (b in spots.drop(i + 1)) assertTrue("$how ${a.c},${a.r} on ${b.c},${b.r}", a.c + a.s <= b.c || b.c + b.s <= a.c || a.r + a.s <= b.r || b.r + b.s <= a.r)
            }
        }
    }
}
