package com.lumera.app.youtube

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

/** What Home showed and no one opened, and what can be watched when a video can't (gap critic, 25 Dec). */
class YtPassedTest {
    private val zone = TimeZone.getTimeZone("Europe/Stockholm")
    private fun at(day: Int, h: Int): Long = Calendar.getInstance(zone).apply { clear(); set(2026, 11, day, h, 0) }.timeInMillis

    @Test
    fun anEveningEndsAtFive() {
        val a = YtPassed.evening(at(11, 20), zone)
        assertEquals(a, YtPassed.evening(at(12, 2), zone))
        assertEquals(a + 1, YtPassed.evening(at(12, 5), zone))
        assertEquals(a - 1, YtPassed.evening(at(11, 4), zone))
    }

    @Test
    fun threeEveningsPassedOverAndItGoesLast() {
        var s = YtPassed.after(null, 10)
        assertEquals(s, YtPassed.after(s, 10))
        s = YtPassed.after(s, 11)
        s = YtPassed.after(s, 12)
        // (nothing moves within the third evening itself)
        assertFalse(YtPassed.over(s, 12))
        assertTrue(YtPassed.over(s, 13))
        assertTrue(YtPassed.over(s, 12 + YtPassed.DAYS))
        assertFalse(YtPassed.over(s, 13 + YtPassed.DAYS))
        assertFalse(YtPassed.over(null, 13))
        // (then from the start again)
        assertEquals(YtPassed.Seen(0, 40), YtPassed.after(s, 40))
        assertFalse(YtPassed.over(YtPassed.after(YtPassed.after(null, 10), 11), 12))
    }

    @Test
    fun othersEachEvening() {
        val all = (1..12).toList()
        assertEquals(all, (0..2).flatMap { YtPassed.turn(all, 4, it) })
        assertEquals(YtPassed.turn(all, 4, 1), YtPassed.turn(all, 4, 4))
        assertEquals(4, YtPassed.turn(all, 4, -7).size)
    }

    private fun v(id: String, title: String = "A walk $id", min: Int = 12, channel: String = "Ola Berg") =
        YtVideo(id.padEnd(11, '0'), title, "", channel, "UC$channel", null, min * 60_000L, null, 0, false, false, false, YtVideo.Kind.Video, null, 0, null)

    @Test
    fun theSameFilmFromSomeoneElseComesFirst() {
        val gone = v("gone", "Harbour Days", 50)
        val copy = v("copy", "Harbour Days", 51, "Mira Vale")
        val short = v("short", "Harbour Days", 3, "Mira Vale")
        val next = listOf(v("n1"), v("n2"), gone)
        val got = YtInstead.pick(gone, gone.title, gone.channel, listOf(gone, short, copy), next) { false }
        assertEquals(listOf(copy.id, next[0].id, next[1].id, short.id), got.map { it.id })
        // (a longer cut of it goes before what is only next)
        val cut = v("cut", "Harbour Days", 70, "Mira Vale")
        assertEquals(listOf(copy.id, cut.id, next[0].id, next[1].id), YtInstead.pick(gone, gone.title, gone.channel, listOf(gone, short, cut, copy), next) { false }.map { it.id })
        // (those seen already come after the others)
        assertEquals(listOf(next[1].id, next[0].id), YtInstead.pick(gone, gone.title, gone.channel, emptyList(), next) { it == next[0].id }.map { it.id })
        assertTrue(YtInstead.asLong(3_000_000L, 3_100_000L))
        assertFalse(YtInstead.asLong(3_000_000L, 0L))
    }
}
