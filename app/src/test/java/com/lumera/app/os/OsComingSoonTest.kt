package com.lumera.app.os

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class OsComingSoonTest {
    private val today = LocalDate.of(2026, 12, 23) // a Wednesday

    @Test
    fun outLineSaysTheDayAsCloseAsItIs() {
        assertEquals("Out tomorrow", OsComingSoon.outLine(today.plusDays(1), today))
        assertEquals("Out on Saturday", OsComingSoon.outLine(today.plusDays(3), today))
        assertEquals("Out 13 Feb", OsComingSoon.outLine(LocalDate.of(2027, 2, 13), today))
        assertEquals("Out 30 Dec", OsComingSoon.outLine(LocalDate.of(2026, 12, 30), today))
        assertEquals("Out 2 Oct 2027", OsComingSoon.outLine(LocalDate.of(2027, 10, 2), today))
        assertEquals("Out now", OsComingSoon.outLine(today, today))
    }

    @Test
    fun badgeIsShort() {
        assertEquals("Tomorrow", OsComingSoon.badge(today.plusDays(1), today))
        assertEquals("Friday", OsComingSoon.badge(today.plusDays(2), today))
        assertEquals("13 Feb", OsComingSoon.badge(LocalDate.of(2027, 2, 13), today))
    }

    @Test
    fun comingDayOnlyWhenStillAhead() {
        assertEquals(LocalDate.of(2027, 2, 13), OsComingSoon.comingDay("2027-02-13T00:00:00.000Z", today))
        assertEquals(LocalDate.of(2027, 2, 13), OsComingSoon.comingDay("2027-02-13", today))
        assertNull(OsComingSoon.comingDay("2026-12-23T00:00:00.000Z", today))
        assertNull(OsComingSoon.comingDay("2024", today))
        assertNull(OsComingSoon.comingDay(null, today))
    }

    @Test
    fun aCinemaDayIsSaidAsOne() {
        assertEquals("In cinemas tomorrow", OsComingSoon.outLine(today.plusDays(1), today, cinema = true))
        assertEquals("In cinemas on Saturday", OsComingSoon.outLine(today.plusDays(3), today, cinema = true))
        assertEquals("In cinemas 13 Feb", OsComingSoon.outLine(LocalDate.of(2027, 2, 13), today, cinema = true))
        assertEquals("Cinemas Thu", OsComingSoon.badge(today.plusDays(1), today, cinema = true))
        assertEquals("Cinemas Fri", OsComingSoon.badge(today.plusDays(2), today, cinema = true))
    }

    @Test
    fun theDayToStreamIsSwedensThenTheUnitedStates() {
        val days = mapOf(
            "US" to listOf(3 to "2027-01-10T00:00:00.000Z", 4 to "2027-03-02T00:00:00.000Z"),
            "SE" to listOf(3 to "2027-01-12T00:00:00.000Z", 4 to "2027-03-09T00:00:00.000Z"),
            "GB" to listOf(4 to "2027-02-20T00:00:00.000Z")
        )
        assertEquals(LocalDate.of(2027, 3, 9), OsComingSoon.streamDay(days))
        assertEquals(LocalDate.of(2027, 3, 2), OsComingSoon.streamDay(days - "SE"))
        assertEquals(LocalDate.of(2027, 2, 20), OsComingSoon.streamDay(mapOf("GB" to days["GB"]!!, "SE" to listOf(3 to "2027-01-12"))))
        assertNull(OsComingSoon.streamDay(mapOf("SE" to listOf(3 to "2027-01-12"))))
    }

    @Test
    fun aTitleRowsPosterSaysWhenItIsNotOutAtHome() {
        assertEquals("Cinemas 8 Jan", OsComingSoon.rowChip("2027-01-08", film = true, today = today))
        assertEquals("Cinemas Fri", OsComingSoon.rowChip("2026-12-25", film = true, today = today))
        assertEquals("In cinemas", OsComingSoon.rowChip("2026-12-18", film = true, today = today))
        assertNull(OsComingSoon.rowChip("2026-10-01", film = true, today = today))
        assertEquals("13 Feb", OsComingSoon.rowChip("2027-02-13", film = false, today = today))
        assertNull(OsComingSoon.rowChip("2026-12-18", film = false, today = today))
        assertNull(OsComingSoon.rowChip(null, film = true, today = today))
    }

    @Test
    fun theRemindButtonSaysTheDay() {
        assertEquals("Tomorrow", OsComingSoon.dayShort(today.plusDays(1), today))
        assertEquals("Fri", OsComingSoon.dayShort(today.plusDays(2), today))
        assertEquals("8 Jan", OsComingSoon.dayShort(LocalDate.of(2027, 1, 8), today))
        assertEquals("Fri 8 Jan", OsComingSoon.dayLong(LocalDate.of(2027, 1, 8), today))
        assertEquals("Sat 2 Oct 2027", OsComingSoon.dayLong(LocalDate.of(2027, 10, 2), today))
    }
}
