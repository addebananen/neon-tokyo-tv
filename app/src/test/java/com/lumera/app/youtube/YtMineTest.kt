package com.lumera.app.youtube

import com.lumera.app.youtube.ui.refrains
import com.lumera.app.youtube.ui.wallHung
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** One's own order of the rows, the wall one hangs, and the refrain that lights the room. */
class YtMineTest {
    private fun row(title: String) = title.lowercase() to YtRow(title, listOf(YtVideo.bare("v$title")), null, 0)
    private val page = listOf("Continue watching", "Fresh", "Shorts", "Because you watched Harbour Days", "News").map(::row)
    private fun titles(l: List<Pair<String, YtRow>>) = l.map { it.second.title }

    @Test fun `nothing arranged leaves the page as it came`() = assertEquals(page, YtMine.arranged(page, YtMine.Page()))

    @Test fun `a row carried stays where it was put, whatever comes round it`() {
        val order = listOf("shorts", "continue watching", "fresh", "because you watched", "news")
        val p = YtMine.placed(YtMine.Page(), "shorts", order)
        assertEquals("Shorts", titles(YtMine.arranged(page, p)).first())
        assertEquals(listOf("Shorts", "New today", "Continue watching"), titles(YtMine.arranged(listOf(row("New today")) + page, p)).take(3))
        // (and is no gap on an evening without it)
        assertEquals(4, YtMine.arranged(page.filterNot { it.first == "shorts" }, p).size)
    }

    @Test fun `the ones carried before keep the places they are seen in`() {
        var p = YtMine.placed(YtMine.Page(), "news", listOf("news", "continue watching", "fresh", "shorts", "because you watched"))
        p = YtMine.placed(p, "shorts", listOf("shorts", "news", "continue watching", "fresh", "because you watched"))
        assertEquals(mapOf("shorts" to 0, "news" to 1), p.places)
        assertEquals(listOf("Shorts", "News"), titles(YtMine.arranged(page, p)).take(2))
    }

    @Test fun `a row of what goes with a video is one row, whichever video it was`() {
        val p = YtMine.Page(out = mapOf("because you watched" to "Because you watched"))
        assertTrue(titles(YtMine.arranged(page + row("Because you watched Paper Lanterns"), p)).none { it.startsWith("Because") })
    }

    @Test fun `a card carried along one's own row stops at its ends`() {
        val row = listOf("a", "b", "c")
        assertEquals(listOf("b", "a", "c"), YtMine.stepped(row, "a", 1))
        assertEquals(listOf("a", "c", "b"), YtMine.stepped(row, "c", -1))
        assertEquals(null, YtMine.stepped(row, "c", 1))
        assertEquals(null, YtMine.stepped(row, "x", 1))
        // (one of them leads Home and isn't seen in the row: a step goes past it)
        assertEquals(listOf("b", "c", "a"), YtMine.stepped(row, "a", 1, listOf("a", "c")))
        assertEquals(null, YtMine.stepped(row, "c", 1, listOf("a", "c")))
    }

    @Test fun `what is hung by hand stays put and nothing else takes its place`() {
        val stays = listOf(4, 9)
        val h = wallHung(20, 30, stays)
        assertEquals(0, h[4]); assertEquals(1, h[9])
        assertEquals(20, h.distinct().size)
        assertTrue(wallHung(36, 3, listOf(0, 1, 2)).all { it in 0..2 })
    }

    @Test fun `a refrain is two lines that come again, three times at most`() {
        fun l(at: Int, t: String) = YtLyrics.Line(at * 1000L, t)
        val verse = { at: Int, n: Int -> listOf(l(at, "first words number $n"), l(at + 5, "second words number $n")) }
        val chorus = { at: Int -> listOf(l(at, "this comes again"), l(at + 5, "and so does this")) }
        val song = verse(0, 1) + chorus(20) + verse(40, 2) + chorus(80) + chorus(130) + verse(150, 3) + chorus(190)
        assertEquals(listOf(20_000L, 80_000L, 130_000L), refrains(YtLyrics(song, true, "test")).map { it.first })
        assertTrue(refrains(YtLyrics(verse(0, 1) + verse(20, 2), true, "test")).isEmpty())
    }
}
