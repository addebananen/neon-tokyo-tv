package com.lumera.app.os

import org.junit.Assert.assertEquals
import org.junit.Test

class GameEveningsTest {
    private val hour = 3_600_000L
    // (Wednesday 15 November 2023, midnight)
    private val wed = 19_676L * 24 * hour

    @Test
    fun theLastEveningIsTheThreeLatestOfOneSitting() {
        assertEquals(emptyList<Int>(), GameEvenings.last(emptyList()))
        assertEquals(listOf(0), GameEvenings.last(listOf(wed)))
        assertEquals(listOf(2, 0, 3), GameEvenings.last(listOf(wed + 2 * hour, wed - 30 * hour, wed + hour, wed + 3 * hour, wed)))
        assertEquals(listOf(1), GameEvenings.last(listOf(wed, wed + 20 * hour)))
    }

    @Test
    fun itIsSaidAsOneWouldSayIt() {
        val now = wed + 21 * hour
        assertEquals("This evening", GameEvenings.said(wed + 19 * hour, now))
        assertEquals("This morning", GameEvenings.said(wed + 9 * hour, now))
        assertEquals("Yesterday evening", GameEvenings.said(wed - 3 * hour, now))
        // (one in the night is of the evening before)
        assertEquals("Yesterday evening", GameEvenings.said(wed + 1 * hour, now))
        assertEquals("Sunday afternoon", GameEvenings.said(wed - 3 * 24 * hour + 14 * hour, now))
        assertEquals("1 Nov", GameEvenings.said(wed - 14 * 24 * hour + 14 * hour, now))
        assertEquals("This evening", GameEvenings.said(wed + 18 * hour, now, 2 * hour))
    }
}
