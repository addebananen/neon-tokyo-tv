package com.lumera.app.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class AppAwayTest {
    @Test fun `only a return after a while away counts`() {
        val minute = 60_000L
        AppAway.back(now = minute)
        assertEquals(0, AppAway.returns)
        AppAway.left(now = 2 * minute)
        AppAway.back(now = 10 * minute)
        assertEquals(0, AppAway.returns)
        assertEquals(0L, AppAway.backAt)
        AppAway.left(now = 20 * minute)
        AppAway.back(now = 60 * minute)
        assertEquals(1, AppAway.returns)
        assertEquals(60 * minute, AppAway.backAt)
        // (a second start with no stop between is no return)
        AppAway.back(now = 200 * minute)
        assertEquals(1, AppAway.returns)
    }
}
