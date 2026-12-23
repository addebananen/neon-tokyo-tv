package com.lumera.app.os

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PcFreshTextTest {
    @Test
    fun addressesInTheOrderWorthTryingAtHome() {
        val json = """{"local":{"address":"192.168.1.5","port":47989},"remote":{"address":"81.2.3.4","port":47989},"manual":{"address":"pc.lan","port":48989},"ipv6":{"address":"fe80::1","port":47989}}"""
        assertEquals(
            listOf(
                PcFreshText.Address("pc.lan", 48989),
                PcFreshText.Address("192.168.1.5", 47989),
                PcFreshText.Address("fe80::1", 47989),
                PcFreshText.Address("81.2.3.4", 47989)
            ),
            PcFreshText.addresses(json)
        )
    }

    @Test
    fun addressesSkipBlankOnesAndDoubles() {
        val json = """{"local":{"port":47989,"address":"192.168.1.5"},"remote":{"address":"192.168.1.5","port":47989},"manual":{"address":"","port":47989}}"""
        assertEquals(listOf(PcFreshText.Address("192.168.1.5", 47989)), PcFreshText.addresses(json))
        assertEquals(emptyList<PcFreshText.Address>(), PcFreshText.addresses(null))
        assertEquals(emptyList<PcFreshText.Address>(), PcFreshText.addresses("{}"))
    }

    @Test
    fun serverInfoSaysItsPortAndWhichPc() {
        val info = """<?xml version="1.0" encoding="utf-8"?><root status_code="200"><hostname>Tower</hostname><uniqueid>0123ABCD-0000-0000-0000-000000000000</uniqueid><HttpsPort>48984</HttpsPort></root>"""
        assertEquals(48984, PcFreshText.httpsPort(info))
        assertTrue(PcFreshText.samePc(info, "0123abcd-0000-0000-0000-000000000000"))
        assertFalse(PcFreshText.samePc(info, "ffffffff-0000-0000-0000-000000000000"))
        assertTrue(PcFreshText.ok(info))
        assertFalse(PcFreshText.ok("""<root status_code="401" status_message="The client is not authorized"/>"""))
        assertEquals(47984, PcFreshText.httpsPort("<root/>"))
    }

    @Test
    fun hostsAndIds() {
        assertEquals("[fe80::1]", PcFreshText.urlHost("fe80::1"))
        assertEquals("192.168.1.5", PcFreshText.urlHost("192.168.1.5"))
        assertEquals("0123456789abcdef", PcFreshText.uniqueId("0123456789abcdef\n"))
        assertNull(PcFreshText.uniqueId("short"))
        assertNull(PcFreshText.uniqueId(null))
    }
}
