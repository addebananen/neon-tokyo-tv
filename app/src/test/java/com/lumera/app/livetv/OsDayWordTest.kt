package com.lumera.app.livetv

import org.junit.Assert.assertEquals
import org.junit.Test
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

class OsDayWordTest {
    private val zone = TimeZone.getTimeZone("Europe/Stockholm")
    private val far = SimpleDateFormat("EEE d MMM", Locale.ENGLISH)
    private fun t(s: String) = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.ENGLISH).apply { timeZone = zone }.parse(s)!!.time
    private val now = t("2026-12-24 01:17")

    @Test fun theSmallHoursAreTonightsTillFive() {
        // (one TV day, 05:00 to 05:00: at 01:17 the night is still tonight, critic film round 42)
        assertEquals("Tonight", osDayWord(t("2026-12-24 02:40"), now, far, zone))
    }

    @Test fun aheadOfTheSmallHoursTheCalendarsDay() {
        // (at 04:26 "Tomorrow 05:04" stood beside "Starts in 38 min", critic film round 46)
        assertEquals("This morning", osDayWord(t("2026-12-24 05:13"), now, far, zone))
        assertEquals("Today", osDayWord(t("2026-12-24 13:00"), now, far, zone))
        assertEquals("This evening", osDayWord(t("2026-12-24 21:00"), now, far, zone))
        assertEquals("Tomorrow", osDayWord(t("2026-12-25 07:00"), now, far, zone))
        assertEquals(null, osGuideDayWord(t("2026-12-24 05:04"), t("2026-12-24 04:26"), zone))
        assertEquals("Tomorrow", osGuideDayWord(t("2026-12-25 06:00"), t("2026-12-24 04:26"), zone))
    }

    @Test fun pastMidnightTheEveningIsEarlierTonight() {
        val late = t("2026-12-25 00:02")
        assertEquals("Earlier tonight", osDayWord(t("2026-12-24 22:53"), late, far, zone))
        assertEquals("Tonight", osDayWord(t("2026-12-25 01:08"), late, far, zone))
        assertEquals("Yesterday", osDayWord(t("2026-12-24 14:00"), late, far, zone))
    }

    @Test fun anEveningAlreadyPastIsToday() {
        val evening = t("2026-12-24 20:15")
        assertEquals("Today", osDayWord(t("2026-12-24 19:07"), evening, far, zone))
        assertEquals("Tonight", osDayWord(t("2026-12-24 21:22"), evening, far, zone))
    }

    @Test fun tomorrowsSmallHoursAreTonight() {
        val evening = t("2026-12-24 21:30")
        assertEquals("Tonight", osDayWord(t("2026-12-25 00:17"), evening, far, zone))
        assertEquals("Tomorrow", osDayWord(t("2026-12-25 06:00"), evening, far, zone))
        // (the guide past midnight still says the day it moved to)
        assertEquals("Tomorrow", osOtherDayWord(t("2026-12-25 00:17"), evening, zone))
    }

    @Test fun theGuideCallsTheSmallHoursTonight() {
        val evening = t("2026-12-24 21:30")
        assertEquals("Tonight", osGuideDayWord(t("2026-12-25 00:00"), evening, zone))
        assertEquals("Tomorrow", osGuideDayWord(t("2026-12-25 05:00"), evening, zone))
        assertEquals(null, osGuideDayWord(t("2026-12-24 23:00"), evening, zone))
        assertEquals("Tonight", osGuideDayWord(t("2026-12-25 01:30"), t("2026-12-25 00:30"), zone))
    }

    private val noon = t("2026-12-24 14:00")

    @Test fun dayTimeIsToday() = assertEquals("Today", osDayWord(t("2026-12-24 12:00"), noon, far, zone))

    @Test fun neighbours() {
        assertEquals("Tomorrow", osDayWord(t("2026-12-25 20:00"), noon, far, zone))
        assertEquals("Last night", osDayWord(t("2026-12-23 23:40"), noon, far, zone))
        assertEquals("Yesterday", osDayWord(t("2026-12-23 12:00"), noon, far, zone))
        // (looking back from past 05:00, the calendar's day: a match on air since 04:36 is
        // today's, critic film round 47)
        assertEquals("Today", osDayWord(t("2026-12-25 04:36"), t("2026-12-25 05:52"), far, zone))
        assertEquals("Last night", osDayWord(t("2026-12-24 22:10"), t("2026-12-25 05:52"), far, zone))
    }

    @Test fun anotherDayOnlyWhenItIsOne() {
        assertEquals(null, osOtherDayWord(t("2026-12-24 22:00"), now, zone))
        assertEquals("Tomorrow", osOtherDayWord(t("2026-12-25 01:00"), now, zone))
    }

    @Test fun withinTheWeekTheWeekday() = assertEquals("Mon", osDayWord(t("2026-12-28 20:00"), now, far, zone))

    @Test fun furtherTheDate() = assertEquals("Fri 8 Jan", osDayWord(t("2027-01-08 20:00"), now, far, zone))

    @Test fun aPlaceAsAClock() {
        assertEquals("12:30", clockOf(750_000L))
        assertEquals("1:02:30", clockOf(3_750_000L))
        assertEquals("0:05", clockOf(5_000L))
    }
}
