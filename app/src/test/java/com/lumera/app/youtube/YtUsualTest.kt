package com.lumera.app.youtube

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class YtUsualTest {
    private val zone = TimeZone.getTimeZone("Europe/Stockholm")
    private fun at(day: Int, hour: Int, month: Int = 11): Long = Calendar.getInstance(zone).apply { clear(); set(2026, month, day, hour, 15) }.timeInMillis
    private fun min(n: Int) = n * 60_000L

    @Test fun `six evenings are needed, and a glance is not one`() {
        val five = (10..14).map { at(it, 21) to min(40) }
        assertNull(YtUsual.of(five + (at(15, 21) to min(3)), at(17, 20), zone))
        assertEquals(40, YtUsual.of(five + (at(15, 21) to min(41)), at(17, 20), zone)!!.minutes)
    }

    @Test fun `its own day counts once there are three of it`() {
        // 17 December 2026 is a Thursday: long Thursdays among short evenings
        val thursdays = listOf(at(26, 21, 10), at(3, 21), at(10, 21)).map { it to min(95) }
        val others = (11..16).map { at(it, 21) to min(30) }
        assertEquals("Thursday, about 1\u00BD h", YtUsual.of(thursdays + others, at(17, 20), zone)!!.word)
        assertEquals(30, YtUsual.of(thursdays.drop(1) + others, at(17, 20), zone)!!.minutes)
    }

    @Test fun `the night after belongs to the evening before, and tonight does not count itself`() {
        val seen = (10..15).flatMap { listOf(at(it, 23) to min(20), at(it + 1, 1) to min(20)) }
        val e = YtUsual.of(seen + (at(17, 18) to min(200)), at(18, 1), zone)!!
        assertEquals("Thursday", e.day)
        assertEquals(40, e.minutes)
    }

    @Test fun `by day nothing is said`() = assertNull(YtUsual.of((10..16).map { at(it, 21) to min(40) }, at(17, 11), zone))

    @Test fun `what fits fills a third of it and hardly runs over`() {
        fun v(m: Int) = YtVideo.bare("x").copy(durationMs = min(m))
        val e = YtUsual.Evening("Thursday", 40)
        assertTrue(e.fits(v(14))); assertTrue(e.fits(v(44)))
        assertFalse(e.fits(v(10))); assertFalse(e.fits(v(50)))
    }
}
