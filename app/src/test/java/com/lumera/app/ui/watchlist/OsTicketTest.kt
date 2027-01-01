package com.lumera.app.ui.watchlist

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class OsTicketTest {
    private val min = 60_000L

    @Test fun `the stub says what is left`() {
        assertEquals("1 h 12" to "LEFT", OsTickets.left(48 * min, 120 * min, false))
        assertEquals("1 h" to "LEFT", OsTickets.left(60 * min, 120 * min, false))
        assertEquals("38 min" to "LEFT", OsTickets.left(82 * min, 120 * min, false))
        assertEquals("62 %" to "SEEN", OsTickets.left(62, 100, true))
        assertNull(OsTickets.left(0, 120 * min, false))
        assertNull(OsTickets.left(10, 0, false))
    }

    @Test fun `a series says its episode, a film none`() {
        assertEquals("S2 E5", OsTickets.episode("tt123:2:5"))
        assertNull(OsTickets.episode("tt123"))
        assertNull(OsTickets.episode("ci:tokyo-nights"))
    }

    @Test fun `a ticket tears the same way each time`() {
        for (i in 0..14) {
            assertEquals(OsTickets.tooth("tt1", i), OsTickets.tooth("tt1", i), 0f)
            assertTrue(OsTickets.tooth("tt1", i) in 0f..1f)
        }
    }

    @Test fun `its day and time`() {
        val zone = ZoneId.of("Europe/Stockholm")
        val now = ZonedDateTime.of(2026, 12, 24, 12, 0, 0, 0, zone).toInstant().toEpochMilli()
        val then = ZonedDateTime.of(2026, 12, 23, 12, 5, 0, 0, zone).toInstant().toEpochMilli()
        assertEquals("Yesterday  ·  12:05", osTicketWhen(then, now, zone))
    }

    @Test fun `made out to one, to two, or to one with a guest`() {
        assertEquals("ADMIT ADRIAN" to null, OsTickets.admit("Adrian", null))
        assertEquals("ADMIT ADRIAN" to null, OsTickets.admit(" Adrian ", "  "))
        assertEquals("ADMIT TWO" to "ADRIAN + VILMA", OsTickets.admit("Adrian", "Vilma"))
        assertEquals("ADMIT TWO" to "ADRIAN + 1", OsTickets.admit("Adrian", OsTickets.GUEST))
        assertEquals("ADMIT ONE" to null, OsTickets.admit("", null))
    }

    @Test
    fun `a guest's name and colour are kept as they were`() {
        assertEquals(listOf(OsTickets.Here("Sara", 1), OsTickets.Here("Anna Maria", 4)), OsTickets.guestsOf("1 Sara\n4 Anna Maria\nbroken\n3 "))
        assertEquals(emptyList<OsTickets.Here>(), OsTickets.guestsOf(null))
    }
}
