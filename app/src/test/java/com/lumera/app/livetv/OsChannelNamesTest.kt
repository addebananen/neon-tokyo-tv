package com.lumera.app.livetv

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OsChannelNamesTest {
    private fun channel(name: String) = IptvChannel(id = name, name = name, group = "", logo = "", url = "", epgId = "", number = 1)

    @Test
    fun `the country in front goes, a name of its own stays`() {
        for (n in listOf("SE: TV4 HD", "SE | TV4 HD", "[SE] TV4 HD", "|SE| TV4 HD", "SWE - TV4 HD", "SE:TV4 HD")) assertEquals(n, "TV4 HD", OsChannelNames.plain(n))
        for (n in listOf("TV4 HD", "US Open Live", "CSI: Miami", "BBC - One", "SE", "SE: ", "IT-kanalen")) assertEquals(n, OsChannelNames.plain(n))
        assertNull(OsChannelNames.lead(""))
    }

    @Test
    fun `another country stands beside the name, the box's own nowhere`() {
        val said = OsChannelNames.atHome(listOf(channel("SE: Discovery"), channel("NO: Discovery")), home = "SE")
        assertEquals(listOf("Discovery", "Discovery"), said.map { it.name })
        assertEquals(listOf(null, "NO"), said.map { it.country })
        assertEquals(listOf("Discovery", "Discovery  \u00B7  NO"), said.map { it.said })
        assertEquals(listOf("SE: Discovery", "NO: Discovery"), said.map { it.id })
        assertEquals("SE", OsChannelNames.home("Europe/Stockholm", "US"))
        assertEquals("US", OsChannelNames.home("GMT", "us"))
    }

    @Test
    fun `a list of one country needs none said`() {
        assertTrue(OsChannelNames.oneCountry(listOf(channel("DK: DR1"), channel("DK: TV 2"), channel("Kanal 5"))))
        assertFalse(OsChannelNames.oneCountry(listOf(channel("DK: DR1"), channel("NO: NRK1"))))
        assertTrue(OsChannelNames.oneCountry(OsChannelNames.atHome(listOf(channel("DK: DR1"), channel("DK: TV 2")), home = "SE")))
        assertFalse(OsChannelNames.oneCountry(listOf(channel("DR1"), channel("TV 2"), channel("NO: NRK1"))))
    }
}
