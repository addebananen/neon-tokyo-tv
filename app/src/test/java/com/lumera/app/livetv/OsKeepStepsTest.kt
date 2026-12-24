package com.lumera.app.livetv

import org.junit.Assert.assertEquals
import org.junit.Test

class OsKeepStepsTest {
    @Test
    fun everyOneThenTenFiveThreeTheNewestAndRoundAgain() {
        var keep = 0
        val seen = mutableListOf<Int>()
        repeat(5) { keep = osKeepAfter(keep); seen += keep }
        assertEquals(listOf(10, 5, 3, 1, 0), seen)
    }

    @Test
    fun aNumberFromBeforeStepsToTheNextSmaller() {
        assertEquals(3, osKeepAfter(4))
        assertEquals(10, osKeepAfter(20))
        assertEquals(0, osKeepAfter(-2))
    }

    @Test
    fun leftStepsBackTheWayRightCame() {
        var keep = 0
        val seen = mutableListOf<Int>()
        repeat(5) { keep = osKeepBefore(keep); seen += keep }
        assertEquals(listOf(1, 3, 5, 10, 0), seen)
        assertEquals(5, osKeepBefore(4))
        assertEquals(0, osKeepBefore(20))
    }

    @Test
    fun saidInWords() {
        assertEquals("every one", osKeepWords(0))
        assertEquals("only the newest", osKeepWords(1))
        assertEquals("the last 5", osKeepWords(5))
    }
}
