package com.lumera.app.livetv

import org.junit.Assert.assertEquals
import org.junit.Test

class LiveAgainTest {
    private var clock = 0L

    @Test
    fun aStreamThatKeepsEndingWaitsLongerAndLonger() {
        val again = LiveAgain(now = { clock })
        val waits = List(8) {
            again.plays()
            clock += 3_000L
            again.waitMs()
        }
        assertEquals(listOf(1_000L, 2_000L, 4_000L, 8_000L, 16_000L, 30_000L, 30_000L, 30_000L), waits)
    }

    @Test
    fun aMinuteOfPlayStartsTheWaitsOver() {
        val again = LiveAgain(firstMs = 4_000L, now = { clock })
        assertEquals(4_000L, again.waitMs())
        assertEquals(8_000L, again.waitMs())
        again.plays()
        clock += 30_000L
        // (told again as it plays on after a moment's buffering: the first time counts)
        again.plays()
        clock += 31_000L
        assertEquals(4_000L, again.waitMs())
    }

    @Test
    fun anotherChannelStartsFresh() {
        val again = LiveAgain(now = { clock })
        repeat(4) { again.waitMs() }
        again.fresh()
        assertEquals(1_000L, again.waitMs())
    }
}
