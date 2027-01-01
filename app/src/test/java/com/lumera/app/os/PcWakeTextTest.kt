package com.lumera.app.os

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PcWakeTextTest {
    @Test
    fun theCardsNumberIsReadAsMoonlightKeepsIt() {
        assertArrayEquals(byteArrayOf(0xA1.toByte(), 0xB2.toByte(), 3, 4, 5, 0xFF.toByte()), PcWakeText.mac("a1:b2:03:4:05:FF"))
        for (none in listOf(null, "", "00:00:00:00:00:00", "a1:b2:03:04:05", "zz:b2:03:04:05:06", "a1:b2:03:04:05:100")) assertNull(none, PcWakeText.mac(none))
    }

    @Test
    fun thePacketIsSixOfFFThenTheCardSixteenTimes() {
        val p = PcWakeText.packet(byteArrayOf(1, 2, 3, 4, 5, 6))
        assertEquals(102, p.size)
        assertTrue(p.take(6).all { it == (-1).toByte() })
        assertEquals(List(16) { listOf<Byte>(1, 2, 3, 4, 5, 6) }.flatten(), p.drop(6))
    }

    @Test
    fun itGoesWhereMoonlightSendsIt() {
        assertEquals(listOf(9, 47009, 47998, 47999, 48000, 48002, 48010), PcWakeText.ports(47989))
        assertEquals(listOf(9, 47009, 50009, 50010, 50011, 50013, 50021), PcWakeText.ports(50000))
    }

    @Test
    fun theWaitIsSaidInRoundNumbersAndNeverRunsOut() {
        assertEquals("about 30 s", PcWakeText.leftSaid(0, 30_000))
        assertEquals("about 15 s", PcWakeText.leftSaid(17_500, 30_000))
        assertEquals("about 5 s", PcWakeText.leftSaid(26_000, 30_000))
        assertEquals("any moment now", PcWakeText.leftSaid(29_000, 30_000))
        assertEquals("about 2 min", PcWakeText.leftSaid(0, 110_000))
        assertTrue(PcWakeText.along(0, 30_000) == 0f && PcWakeText.along(30_000, 30_000) in 0.8f..0.9f && PcWakeText.along(600_000, 30_000) < 1f)
    }
}
