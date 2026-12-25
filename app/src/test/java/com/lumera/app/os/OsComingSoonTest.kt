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
}
