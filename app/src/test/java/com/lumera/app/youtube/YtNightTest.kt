package com.lumera.app.youtube

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** When YouTube asks "Still watching?" ([nightDue]). */
class YtNightTest {
    private val hour = 3_600_000L
    private val min = 60_000L

    @Test fun asksAtTheStartOfAVideoThatFollowedByItself() {
        assertTrue(nightDue(3 * hour, 20_000L, night = false, song = false, live = false))
        assertTrue(nightDue(95 * min, 20_000L, night = true, song = false, live = false))
        assertFalse(nightDue(95 * min, 20_000L, night = false, song = false, live = false))
    }

    @Test fun neverInTheMiddleOfAFilm() {
        assertFalse(nightDue(3 * hour + 30 * min, 70 * min, night = true, song = false, live = false))
        assertTrue(nightDue(4 * hour, 70 * min, night = false, song = false, live = false))
    }

    @Test fun aStreamIsAskedAboutAfterFourHours() {
        assertFalse(nightDue(3 * hour, 0L, night = true, song = false, live = true))
        assertTrue(nightDue(4 * hour, 0L, night = false, song = false, live = true))
    }

    @Test fun musicPlaysAllDayAndIsAskedAboutAtNight() {
        assertFalse(nightDue(9 * hour, 10_000L, night = false, song = true, live = false))
        assertTrue(nightDue(3 * hour, 10_000L, night = true, song = true, live = false))
    }

    @Test fun theNightRunsFromElevenToSix() {
        assertTrue(isNight(23)); assertTrue(isNight(0)); assertTrue(isNight(5))
        assertFalse(isNight(6)); assertFalse(isNight(22))
    }

    @Test
    fun theSleepTimerIsOfferedFromTenToFive() {
        assertTrue(isBedtime(22) && isBedtime(23) && isBedtime(0) && isBedtime(4))
        assertFalse(isBedtime(21) || isBedtime(5) || isBedtime(12))
    }
}
