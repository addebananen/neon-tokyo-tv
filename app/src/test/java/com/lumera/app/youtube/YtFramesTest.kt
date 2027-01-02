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
                // (nothing ends behind the words: critic round 80)
                if (how != com.lumera.app.youtube.ui.WallHang.Tilted) assertTrue("$how ${a.c} ${a.r} stands behind the name", a.c >= 7f || a.c + a.s <= 3f || a.r >= 1f || a.r + a.s <= 0f)
                for (b in spots.drop(i + 1)) assertTrue("$how ${a.c},${a.r} on ${b.c},${b.r}", a.c + a.s <= b.c || b.c + b.s <= a.c || a.r + a.s <= b.r || b.r + b.s <= a.r)
            }
        }
    }

    @Test fun the_last_frames_of_the_oldest_videos_go_first() {
        val times = (1..YtLastFrame.MOST + 3).associate { "v$it" to it * 1000L }
        assertEquals(setOf("v1", "v2", "v3"), YtLastFrame.over(times).toSet())
        assertTrue(YtLastFrame.over(times - listOf("v1", "v2", "v3")).isEmpty())
    }

    @Test fun names_met_in_a_run_are_told_at_a_pace_and_the_last_is_never_late() {
        var now = 10_000L
        val pace = com.lumera.app.youtube.ui.NamePace { now }
        assertEquals(90L, pace.left())
        // (run past the first card: the wait goes on from where it began, not anew for each card)
        now += 60
        assertEquals(30L, pace.left())
        now += 30
        assertEquals(0L, pace.left())
        pace.told()
        now += 20
        assertEquals(160L, pace.left())
        now += 500
        assertTrue(pace.left() <= 0)
    }
}
