package com.lumera.app.os

import org.junit.Assert.assertEquals
import org.junit.Test

class OsMoreCutTest {
    private val story = "Paul Atreides unites with Chani and the Fremen while on a path of revenge"

    @Test
    fun `cuts back to a space so More has room`() {
        // the line ended after "path": nine letters back is inside "on a", so the cut is the
        // space before "on"
        val end = story.indexOf(" of revenge")
        val cut = osMoreCut(story, end)
        assertEquals(' ', story[cut])
        assertEquals("Paul Atreides unites with Chani and the Fremen while", story.substring(0, cut))
    }

    @Test
    fun `a word sooner when More still ran over`() {
        val first = osMoreCut(story, story.indexOf(" of revenge"))
        assertEquals("Paul Atreides unites with Chani and the Fremen", story.substring(0, osMoreCut(story, first, room = 1)))
    }

    @Test
    fun `no space at all cuts where the room ends`() {
        assertEquals(1, osMoreCut("Supercalifragilistic", 10))
        assertEquals(0, osMoreCut("Short", 3))
    }
}
