package com.lumera.app.ui.player.os

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class OsRunUpTest {
    private val zone = ZoneId.of("Europe/Stockholm")
    private fun at(y: Int, m: Int, d: Int, h: Int, min: Int = 0) = LocalDateTime.of(y, m, d, h, min).atZone(zone).toInstant().toEpochMilli()
    private val now = at(2027, 1, 2, 20)
    private val hour = 60 * 60_000L

    @Test fun `only a film left days ago, and well begun, takes a run-up`() {
        assertNull("yesterday's is remembered", OsRunUp.of(40 * 60_000L, now - 24 * hour, now))
        assertNull("never left", OsRunUp.of(40 * 60_000L, 0L, now))
        assertNull("hardly begun", OsRunUp.of(2 * 60_000L, now - 200 * hour, now))
        val up = OsRunUp.of(40 * 60_000L, now - 100 * hour, now)
        assertNotNull(up)
        assertEquals(40 * 60_000L, up!!.upTo)
    }

    @Test fun `its day is said as one would say it`() {
        assertEquals("Last Monday", OsRunUp.said(at(2026, 12, 28, 21), now, zone))
        assertEquals("a night's film belongs to its evening", "Last Monday", OsRunUp.said(at(2026, 12, 29, 1, 30), now, zone))
        assertEquals("Last time, 12 December", OsRunUp.said(at(2026, 12, 12, 21), now, zone))
        assertEquals("Last time, in December 2025", OsRunUp.said(at(2025, 12, 12, 21), now, zone))
    }
}
