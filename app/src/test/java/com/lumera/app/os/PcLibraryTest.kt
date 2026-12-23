package com.lumera.app.os

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PcLibraryTest {

    @Test
    fun aPcsGameStreamListIsRead() {
        val xml = """<?xml version="1.0" encoding="utf-8"?>
            <root status_code="200">
            <App><IsHdrSupported>0</IsHdrSupported><AppTitle>Desktop</AppTitle><ID>881448767</ID></App>
            <App><IsHdrSupported>1</IsHdrSupported><AppTitle>Forza Horizon 5</AppTitle><ID>1093255277</ID></App>
            <App><IsHdrSupported>0</IsHdrSupported><AppTitle>Baldur&apos;s Gate 3 &amp; more</AppTitle><ID>42</ID></App>
            <App><AppTitle></AppTitle><ID>7</ID></App>
            </root>"""
        val apps = PcLibrary.parseApps(xml)
        assertEquals(listOf("Desktop", "Forza Horizon 5", "Baldur's Gate 3 & more"), apps.map { it.title })
        assertEquals("1093255277", apps[1].id)
        assertTrue(apps[1].hdr)
        assertFalse(apps[0].hdr)
    }

    @Test
    fun aPcsOwnWaysInGoLastAndPlayedGamesFirst() {
        fun g(t: String, id: String) = PcLibrary.Game("p", "U", "Gaming PC", id, t, null)
        val list = listOf(g("Desktop", "1"), g("Rocket League", "2"), g("Elden Ring", "3"), g("Steam Big Picture", "4"), g("Hades II", "5"))
        val sorted = PcLibrary.sorted(list, mapOf("U/5" to 100L))
        assertEquals(listOf("Hades II", "Elden Ring", "Rocket League", "Desktop", "Steam Big Picture"), sorted.map { it.title })
        assertTrue(PcLibrary.frontEnd("Steam Big Picture"))
        assertFalse(PcLibrary.frontEnd("Desktop Dungeons"))
    }
}
