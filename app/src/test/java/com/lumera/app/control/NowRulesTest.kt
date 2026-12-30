package com.lumera.app.control

import com.lumera.app.launcher.Glyph
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NowRulesTest {
    private val skips = 16L or 32L or 512L
    private val seeks = 256L or 8L or 64L or 512L

    @Test
    fun `a song skips between songs, a film steps ten seconds`() {
        assertEquals(listOf(NowRules.Key.Previous, NowRules.Key.Play, NowRules.Key.Next), NowRules.transport(skips or 256L, 214_000L))
        assertEquals(listOf(NowRules.Key.Back, NowRules.Key.Play, NowRules.Key.Ahead), NowRules.transport(seeks or skips, 2L * 3_600_000L))
        // an app that only seeks steps, however short
        assertEquals(listOf(NowRules.Key.Back, NowRules.Key.Play, NowRules.Key.Ahead), NowRules.transport(seeks, 90_000L))
        // an app that says nothing gets what its length suggests
        assertEquals(listOf(NowRules.Key.Previous, NowRules.Key.Play, NowRules.Key.Next), NowRules.transport(0L, 200_000L))
        assertEquals(listOf(NowRules.Key.Back, NowRules.Key.Play, NowRules.Key.Ahead), NowRules.transport(0L, 45L * 60_000L))
        // only play and pause
        assertEquals(listOf(NowRules.Key.Play), NowRules.transport(512L, 200_000L))
    }

    @Test
    fun `the time line is moved to a place only where the app takes one`() {
        assertEquals(true, NowRules.seeks(seeks))
        assertEquals(true, NowRules.seeks(0L))
        // (rewind and fast forward alone: a step at a time)
        assertEquals(false, NowRules.seeks(8L or 64L or 512L))
        assertEquals(true, NowRules.scrubs(8L or 64L, 200_000L))
    }

    @Test
    fun `the page opens on play and the focus walks the buttons then the rows`() {
        val keys = NowRules.keys(skips, 200_000L)
        assertEquals(listOf(NowRules.Key.Previous, NowRules.Key.Play, NowRules.Key.Next, NowRules.Key.Open, NowRules.Key.Sound), keys)
        assertEquals(1, NowRules.first(keys))
        assertEquals(0, NowRules.move(keys, 1, Direction.Left))
        assertNull(NowRules.move(keys, 0, Direction.Left))
        assertEquals(2, NowRules.move(keys, 1, Direction.Right))
        assertNull(NowRules.move(keys, 2, Direction.Right))
        assertEquals(3, NowRules.move(keys, 0, Direction.Down))
        assertEquals(4, NowRules.move(keys, 3, Direction.Down))
        assertNull(NowRules.move(keys, 4, Direction.Down))
        assertEquals(3, NowRules.move(keys, 4, Direction.Up))
        assertEquals(1, NowRules.move(keys, 3, Direction.Up))
        assertNull(NowRules.move(keys, 1, Direction.Up))
        assertNull(NowRules.move(keys, 3, Direction.Left))
    }

    @Test
    fun `the app's own buttons flank the transport`() {
        val skips = 16L or 32L
        assertEquals(listOf(NowRules.Key.ExtraA, NowRules.Key.Previous, NowRules.Key.Play, NowRules.Key.Next, NowRules.Key.ExtraB, NowRules.Key.Open, NowRules.Key.Sound), NowRules.keys(skips, 200_000L, 2))
        // one alone stands at the right; more than two: two
        assertEquals(listOf(NowRules.Key.Previous, NowRules.Key.Play, NowRules.Key.Next, NowRules.Key.ExtraB, NowRules.Key.Open, NowRules.Key.Sound), NowRules.keys(skips, 200_000L, 1))
        assertEquals(NowRules.keys(skips, 200_000L, 2), NowRules.keys(skips, 200_000L, 5))
        assertEquals(NowRules.keys(skips, 200_000L), NowRules.keys(skips, 200_000L, 0))
        assertEquals(0, NowRules.extraAt(NowRules.Key.ExtraA, 2))
        assertEquals(1, NowRules.extraAt(NowRules.Key.ExtraB, 2))
        assertEquals(0, NowRules.extraAt(NowRules.Key.ExtraB, 1))
        assertNull(NowRules.extraAt(NowRules.Key.ExtraA, 1))
        assertNull(NowRules.extraAt(NowRules.Key.ExtraB, 0))
        assertNull(NowRules.extraAt(NowRules.Key.Play, 2))
        // the focus starts on play/pause, walks the whole row, and Down from any of it reaches Open
        val keys = NowRules.keys(skips, 200_000L, 2)
        assertEquals(2, NowRules.first(keys))
        assertEquals(4, NowRules.move(keys, 3, Direction.Right))
        assertNull(NowRules.move(keys, 4, Direction.Right))
        assertEquals(0, NowRules.move(keys, 1, Direction.Left))
        assertEquals(5, NowRules.move(keys, 0, Direction.Down))
        assertEquals(2, NowRules.move(keys, 5, Direction.Up))
    }

    @Test
    fun `a song's up next line sits between the buttons and open`() {
        val skips = 16L or 32L
        val keys = NowRules.keys(skips, 200_000L, 0, upNext = true)
        assertEquals(listOf(NowRules.Key.Previous, NowRules.Key.Play, NowRules.Key.Next, NowRules.Key.UpNext, NowRules.Key.Open, NowRules.Key.Sound), keys)
        assertEquals(3, NowRules.rowEnd(keys))
        assertEquals(3, NowRules.move(keys, 0, Direction.Down))
        assertEquals(4, NowRules.move(keys, 3, Direction.Down))
        assertEquals(1, NowRules.move(keys, 3, Direction.Up))
        assertEquals(3, NowRules.move(keys, 4, Direction.Up))
        assertNull(NowRules.move(keys, 3, Direction.Right))
        // without it, Open follows the buttons as before
        assertEquals(3, NowRules.rowEnd(NowRules.keys(skips, 200_000L)))
        assertEquals(5, NowRules.rowEnd(NowRules.keys(skips, 200_000L, 2, upNext = true)))
    }

    @Test
    fun `the time line takes the focus only where the track can be moved`() {
        // a song or a video whose app lets it seek, rewind or fast-forward, or says nothing of what it lets
        assertTrue(NowRules.scrubs(256L, 214_000L))
        assertTrue(NowRules.scrubs(8L, 214_000L))
        assertTrue(NowRules.scrubs(64L or 512L, 2L * 3_600_000L))
        assertTrue(NowRules.scrubs(0L, 90_000L))
        // only skips and play/pause: no line to move; no length known: no line at all
        assertFalse(NowRules.scrubs(16L or 32L or 512L, 214_000L))
        assertFalse(NowRules.scrubs(256L, 0L))
        assertFalse(NowRules.scrubs(256L, -1L))
    }

    @Test
    fun `clear all's undo names what it took`() {
        assertEquals("Notification cleared", NoticeRules.clearedAll(1))
        assertEquals("4 notifications cleared", NoticeRules.clearedAll(4))
        assertEquals("New episode", NoticeRules.names(listOf("New episode")))
        assertEquals("New episode and AirPods Pro", NoticeRules.names(listOf("New episode", "AirPods Pro", "New episode")))
        assertEquals("A and 2 more", NoticeRules.names(listOf("A", "B", "C")))
        assertEquals("A and 4 more", NoticeRules.names(listOf("A", "B", "C", "D", "E", " ")))
        assertEquals("", NoticeRules.names(emptyList()))
    }

    @Test
    fun `times read as a player writes them`() {
        assertEquals("3:07", NowRules.clock(187_400L))
        assertEquals("0:00", NowRules.clock(0L))
        assertEquals("1:02:03", NowRules.clock(3_723_000L))
        assertEquals("--:--", NowRules.clock(-1L))
    }

    @Test
    fun `now playing heads the control center and every button steps down under it`() {
        val base = listOf(CcCell(CcItem.Profile, 2f, -1f, 2f, 1f), CcCell(CcItem.Power, 0f, 0f, 2f, 2f), CcCell(CcItem.Wifi, 2f, 0f, 2f, 1f))
        assertEquals(base, CcLayout.withNow(base, playing = false))
        val shown = CcLayout.withNow(base, playing = true)
        assertEquals(CcCell(CcItem.NowPlaying, 0f, 0f, 4f, CcLayout.NOW_H), shown.first())
        assertEquals(-1f, shown.first { it.item == CcItem.Profile }.y)
        assertEquals(CcLayout.NOW_H, shown.first { it.item == CcItem.Power }.y)
        assertEquals(CcItem.NowPlaying, CcLayout.move(CcItem.Power, Direction.Up, shown))
        assertEquals(CcItem.NowPlaying, CcLayout.move(CcItem.Wifi, Direction.Up, shown))
        assertEquals(CcItem.Profile, CcLayout.move(CcItem.NowPlaying, Direction.Up, shown))
        assertEquals(CcItem.Power, CcLayout.move(CcItem.NowPlaying, Direction.Down, shown))
    }

    @Test
    fun `ok on a notice goes to the app or to the page about it`() {
        assertEquals(NoticeRules.To.App, NoticeRules.goesTo("com.spotify.tv.android", Glyph.Bell))
        assertEquals(NoticeRules.To.Sound, NoticeRules.goesTo(null, Glyph.Headphones))
        assertEquals(NoticeRules.To.Controllers, NoticeRules.goesTo(null, Glyph.Gamepad))
        assertEquals(NoticeRules.To.Captures, NoticeRules.goesTo(null, Glyph.Replay))
        assertEquals(NoticeRules.To.Phone, NoticeRules.goesTo(null, Glyph.Phone))
        assertEquals(NoticeRules.To.Nowhere, NoticeRules.goesTo(null, Glyph.Pulse))
        // a channel gone live: its stream, named by the notice's key
        assertEquals(NoticeRules.To.YouTube, NoticeRules.goesTo(null, Glyph.Bell, NoticeRules.LIVE + "abc123"))
        assertEquals("abc123", NoticeRules.liveVideo("yt-live:abc123"))
        assertEquals(null, NoticeRules.liveVideo("yt-live:"))
        assertEquals(NoticeRules.To.Nowhere, NoticeRules.goesTo(null, Glyph.Bell, "0|com.android.shell|2020|nt-dl|2000"))
        assertEquals("YouTube", NoticeRules.source(Glyph.Bell, "yt-live:abc123"))
    }

    @Test
    fun `a notice of the box's own names what it is about`() {
        assertEquals("Sound", NoticeRules.source(Glyph.Headphones))
        assertEquals("Controllers", NoticeRules.source(Glyph.Gamepad))
        assertEquals("Captures", NoticeRules.source(Glyph.Picture))
        assertEquals("Neon Tokyo", NoticeRules.source(Glyph.Pulse))
    }

    @Test
    fun `a like is told from a dislike by its name`() {
        assertTrue(NowRules.liking("Like"))
        assertTrue(NowRules.liking("Liked"))
        assertTrue(NowRules.liking("Add to favourites"))
        assertFalse(NowRules.liking("Dislike"))
        assertFalse(NowRules.liking("Thumbs down"))
        assertFalse(NowRules.liking("Shuffle"))
    }
}
