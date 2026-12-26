package com.lumera.app.youtube

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** A channel with a bell: told of once a stream, never of one on already when the bell was set. */
class YtBellsTest {
    private fun live(id: String) = YtVideo(id, "A stream", "", "Ola Berg", "UCola", null, 0L, "LIVE", 0, true, false, false, YtVideo.Kind.Video, null, -1, null)

    @Test
    fun eachStreamIsToldOfOnce() {
        val set = YtBells.Bell("UCola", "Ola Berg", null)
        // nothing on at the first look: the next stream is news
        val (none, quiet) = YtBells.heard(set, emptyList())
        assertNull(none)
        val (first, told) = YtBells.heard(quiet, listOf(live("one")))
        assertEquals("one", first?.id)
        assertNull(YtBells.heard(told, listOf(live("one"))).first)
        // (over, and another later)
        val (_, over) = YtBells.heard(told, emptyList())
        assertEquals("two", YtBells.heard(over, listOf(live("two"))).first?.id)
    }

    @Test
    fun oneOnAlreadyIsNoNews() {
        val (tell, known) = YtBells.heard(YtBells.Bell("UCola", "Ola Berg", null), listOf(live("one")))
        assertNull(tell)
        assertEquals("one", known.last)
        // (a second one beside a round-the-clock stream is news, once, and the first never is again)
        val (second, both) = YtBells.heard(known, listOf(live("one"), live("two")))
        assertEquals("two", second?.id)
        assertNull(YtBells.heard(both, listOf(live("two"), live("one"))).first)
        assertNull(YtBells.heard(both, listOf(live("one"))).first)
    }
}
