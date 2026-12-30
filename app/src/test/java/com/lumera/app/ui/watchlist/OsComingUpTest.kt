package com.lumera.app.ui.watchlist

import com.lumera.app.livetv.LiveRecordings
import com.lumera.app.livetv.LiveReminders
import com.lumera.app.os.OsComingSoon
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.ZoneId

class OsComingUpTest {
    private val zone = ZoneId.of("Europe/Stockholm")
    // 2026-12-24 14:00 CET
    private val now = java.time.ZonedDateTime.of(2026, 12, 24, 14, 0, 0, 0, zone).toInstant().toEpochMilli()
    private val hour = 3_600_000L

    private fun rec(title: String, start: Long, state: String = LiveRecordings.SCHEDULED) =
        LiveRecordings.Recording("c@$start", "cinema", "Cinema Blue", title, start, start + 2 * hour, "", "", state = state)

    @Test fun soonestFirstAndAReminderOnARecordingSaidOnce() {
        val dune = rec("Dune: Part Two", now + hour)
        val list = osUpcoming(
            listOf(dune),
            listOf(
                LiveReminders.Reminder("cinema", "Cinema Blue", "Dune: Part Two", now + hour),
                LiveReminders.Reminder("hockey", "Hockey Live", "SHL: Luleå – Frölunda", now + 3 * hour)
            ),
            listOf(OsComingSoon.Wait("tt1", "movie", "Avatar: Fire and Ash", "2026-12-26")),
            now, zone
        )
        assertEquals(listOf("Dune: Part Two", "SHL: Luleå – Frölunda", "Avatar: Fire and Ash"), list.map { it.title })
        assertEquals(OsUpcoming.Kind.RECORD, list[0].kind)
    }

    @Test fun overAndPastAreLeftOut() {
        val list = osUpcoming(
            listOf(rec("Old", now - 5 * hour), rec("Kept", now - 3 * hour, LiveRecordings.DONE)),
            listOf(LiveReminders.Reminder("news", "News 24", "Gone", now - hour)),
            listOf(OsComingSoon.Wait("tt2", "movie", "Was out", "2026-12-01")),
            now, zone
        )
        assertEquals(emptyList<String>(), list.map { it.title })
    }

    @Test fun whenWords() {
        val today = OsUpcoming("a", OsUpcoming.Kind.REMIND, "x", now + hour, "News 24")
        assertEquals("Today 15:00", osUpcomingWhen(today, now, zone))
        val tomorrow = today.copy(at = now + 24 * hour)
        assertEquals("Tomorrow 14:00", osUpcomingWhen(tomorrow, now, zone))
        // (from 17:00 today it is "Tonight", as the Recordings list says it)
        assertEquals("Tonight 20:00", osUpcomingWhen(today.copy(at = now + 6 * hour), now, zone))
        val out = OsUpcoming("b", OsUpcoming.Kind.OUT, "y", java.time.LocalDate.of(2027, 1, 8).atStartOfDay(zone).toInstant().toEpochMilli(), "Out")
        assertEquals("Fri 8 Jan", osUpcomingWhen(out, now, zone))
        assertEquals("Recording now", osUpcomingWhen(today.copy(kind = OsUpcoming.Kind.RECORDING), now, zone))
        // (an airing that knows its end says it as a range)
        assertEquals("Today 15:00 \u2013 16:30", osUpcomingWhen(today.copy(stop = today.at + 90 * 60_000L), now, zone))
    }
}
