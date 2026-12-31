package com.lumera.app.os

import java.util.Calendar
import org.junit.Assert.assertEquals
import org.junit.Test

/** The one greeting the wake and the welcome share. */
class OsGreetingTest {

    private fun at(month: Int, day: Int, hour: Int, minute: Int = 0): Calendar =
        Calendar.getInstance().apply { clear(); set(2026, month, day, hour, minute) }

    /** A December sun: down at half past three. */
    private val winterSet = { 15.5 }

    @Test
    fun theHourSaysIt() {
        assertEquals("Good morning", OsGreeting.now(at(Calendar.MARCH, 3, 5), winterSet))
        assertEquals("Good morning", OsGreeting.now(at(Calendar.MARCH, 3, 11, 59), winterSet))
        assertEquals("Good afternoon", OsGreeting.now(at(Calendar.MARCH, 3, 12), winterSet))
        assertEquals("Good evening", OsGreeting.now(at(Calendar.MARCH, 3, 18), winterSet))
    }

    @Test
    fun fromElevenToFiveItIsLate() {
        assertEquals("Good evening", OsGreeting.now(at(Calendar.MARCH, 3, 22, 59), winterSet))
        assertEquals("Up late", OsGreeting.now(at(Calendar.MARCH, 3, 23), winterSet))
        assertEquals("Up late", OsGreeting.now(at(Calendar.MARCH, 3, 2, 38), winterSet))
        assertEquals("Up late", OsGreeting.now(at(Calendar.MARCH, 3, 4, 58), winterSet))
    }

    @Test
    fun aWinterAfternoonAfterSunsetIsAnEvening() {
        assertEquals("Good evening", OsGreeting.now(at(Calendar.MARCH, 3, 16, 10), winterSet))
        // A summer sun still up at five
        assertEquals("Good afternoon", OsGreeting.now(at(Calendar.MARCH, 3, 17, 0)) { 21.0 })
        // A look held for a test has no sunset
        assertEquals("Good afternoon", OsGreeting.now(at(Calendar.MARCH, 3, 16, 10)) { 0.0 })
        assertEquals("Good afternoon", OsGreeting.now(at(Calendar.MARCH, 3, 16, 10)) { error("no sun") })
    }

    @Test
    fun aFewDaysGreetTheDayItself() {
        assertEquals("Merry Christmas", OsGreeting.now(at(Calendar.DECEMBER, 24, 9), winterSet))
        assertEquals("New Year\u2019s Eve", OsGreeting.now(at(Calendar.DECEMBER, 31, 20), winterSet))
        assertEquals("Good afternoon", OsGreeting.now(at(Calendar.DECEMBER, 31, 13), winterSet))
        assertEquals("Happy New Year", OsGreeting.now(at(Calendar.JANUARY, 1, 2), winterSet))
        // Midsummer Eve 2026 is Friday 19 June; the Saturday after is an ordinary day
        assertEquals("Happy Midsummer", OsGreeting.now(at(Calendar.JUNE, 19, 15), winterSet))
        assertEquals("Good afternoon", OsGreeting.now(at(Calendar.JUNE, 20, 15)) { 22.0 })
    }
}
