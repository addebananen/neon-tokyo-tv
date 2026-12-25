package com.lumera.app.launcher

import org.junit.Assert.assertEquals
import org.junit.Test

class HomeTodayDefaultsTest {

    @Test
    fun theBoxStartsWithoutTheWeatherAndTheHockey() {
        // (Adrian, 2026-12-25: there to add, not there from the start)
        assertEquals(setOf(TodayCard.Music, TodayCard.Lights), HomeToday.defaults(box = true))
    }

    @Test
    fun theTvAppKeepsEveryCardOnUntilOneIsTurnedOff() {
        assertEquals(TodayCard.entries.toSet(), HomeToday.defaults(box = false))
    }
}
