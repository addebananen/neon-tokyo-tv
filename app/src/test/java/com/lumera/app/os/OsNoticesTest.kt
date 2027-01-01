package com.lumera.app.os

import com.lumera.app.launcher.Glyph
import org.junit.Assert.assertEquals
import org.junit.Test

class OsNoticesTest {
    private val now = 1_800_000_000_000L
    private fun n(minutesAgo: Long, title: String, glyph: Glyph = Glyph.Gamepad) =
        OsNotices.Notice(now - minutesAgo * 60_000L, glyph, title, "Connected")

    @Test
    fun `a new notice goes on top`() {
        val list = OsNotices.merge(listOf(n(10, "DualSense")), n(0, "AirPods Pro", Glyph.Earbuds), now)
        assertEquals(listOf("AirPods Pro", "DualSense"), list.map { it.title })
    }

    @Test
    fun `the same notice again within two minutes takes the first one's place`() {
        val list = OsNotices.merge(listOf(n(1, "DualSense"), n(30, "Capture kept", Glyph.Picture)), n(0, "DualSense"), now)
        assertEquals(listOf("DualSense", "Capture kept"), list.map { it.title })
        assertEquals(now, list.first().at)
    }

    @Test
    fun `the same notice later on is kept as a second one`() {
        val list = OsNotices.merge(listOf(n(5, "DualSense")), n(0, "DualSense"), now)
        assertEquals(2, list.size)
    }

    @Test
    fun `a week's worth and thirty at most are kept`() {
        val old = n(8L * 24 * 60, "Game mode")
        val many = (1..40).map { n(it.toLong() * 3, "Pad $it") } + old
        val list = OsNotices.merge(many, n(0, "New"), now)
        assertEquals(OsNotices.MAX, list.size)
        assertEquals("New", list.first().title)
        assert(list.none { it.title == "Game mode" })
    }

    @Test
    fun `one's own headphones stand behind what nobody has read`() {
        val film = n(3, "New episode", Glyph.Ticket)
        val old = n(40, "Capture kept", Glyph.Picture)
        val pods = n(0, "AirPods Pro", Glyph.Earbuds)
        assertEquals(listOf(film, pods, old), OsNotices.behind(OsNotices.merge(listOf(film, old), pods, now), pods, 1))
        assertEquals(listOf(pods, film, old), OsNotices.behind(listOf(pods, film, old), pods, 0))
        assert(!OsNotices.counts(Glyph.Earbuds) && OsNotices.counts(Glyph.Ticket))
    }

    @Test
    fun `how long ago reads as a person would say it`() {
        assertEquals("Just now", OsNotices.ago(now - 20_000L, now))
        assertEquals("4 min ago", OsNotices.ago(now - 4 * 60_000L, now))
        assertEquals("2 h ago", OsNotices.ago(now - 125 * 60_000L, now))
        assertEquals("Yesterday", OsNotices.ago(now - 30 * 3_600_000L, now))
        assertEquals("3 days ago", OsNotices.ago(now - 3 * 24 * 3_600_000L - 60_000L, now))
    }
}
