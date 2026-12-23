package com.lumera.app.os

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PcFinderTest {

    @Test
    fun theMiddleTimeIsTakenNotTheSlowest() {
        // one slow connection (the PC waking its network card) doesn't make it look far
        val ms = 1_000_000L
        assertEquals(2, PcFinder.middleMs(listOf(2 * ms, 1 * ms, 40 * ms, 2 * ms, 3 * ms)))
        assertEquals(1, PcFinder.middleMs(listOf(200_000L)))
        assertNull(PcFinder.middleMs(emptyList()))
    }

    @Test
    fun apolloAndSunshineAreToldApart() {
        val apollo = PcFinder.parse("<root><hostname>Gaming PC</hostname><state>SUNSHINE_SERVER_FREE</state><currentgame>0</currentgame><Apollo/></root>", "x", "1.2.3.4")
        assertEquals("Gaming PC", apollo.name)
        assertEquals("Apollo", apollo.host)
        assertEquals(PcFinder.Pc.State.Ready, apollo.state)
        val busy = PcFinder.parse("<root><hostname>Studio</hostname><state>SUNSHINE_SERVER_BUSY</state><currentgame>88</currentgame></root>", "x", "1.2.3.5")
        assertEquals("Sunshine", busy.host)
        assertEquals(PcFinder.Pc.State.Playing, busy.state)
    }
}
