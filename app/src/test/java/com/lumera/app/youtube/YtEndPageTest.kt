package com.lumera.app.youtube

import com.lumera.app.youtube.ui.endPicks
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Neon Tokyo OS: what a video that ended is followed by on its page. */
class YtEndPageTest {
    private fun v(n: String, title: String = "Harbour Days $n") = YtVideo.bare(n.padEnd(11, '0')).copy(title = title)

    @Test
    fun theNextOneLeadsAndFiveMoreStandUnderIt() {
        val list = (1..9).map { v("v$it") }
        val (next, cards) = endPicks(null, list)
        assertEquals(list[0].id, next?.id)
        assertEquals(list.subList(1, 6).map { it.id }, cards.map { it.id })
    }

    @Test
    fun theCountedOneLeadsThoughTheListChanged() {
        val (next, cards) = endPicks(v("x"), listOf(v("a"), v("x"), v("a"), v("b")))
        assertEquals(v("x").id, next?.id)
        assertEquals(listOf(v("a").id, v("b").id), cards.map { it.id })
    }

    @Test
    fun withNothingKnownNothingLeads() {
        assertNull(endPicks(null, emptyList()).first)
        assertEquals(0, endPicks(null, emptyList()).second.size)
    }

    @Test
    fun aNamelessCardNeverStandsUnderIt() {
        assertEquals(listOf(v("b").id), endPicks(v("x"), listOf(v("a", ""), v("b"))).second.map { it.id })
    }
}
