package com.lumera.app.os

import com.lumera.app.launcher.PadFinder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The Games tab's rules for Adrian's controllers (DualSense, 8BitDo) and the rest. */
class OsGamesTest {

    @Test
    fun controllersAreKnownByTheirMakerOrTheirName() {
        assertEquals(OsGames.PadKind.PlayStation, OsGames.kindOf("Wireless Controller", 0x054c))
        assertEquals(OsGames.PadKind.PlayStation, OsGames.kindOf("DualSense Wireless Controller", 0))
        // Sony's pad says only "Wireless Controller" over Bluetooth
        assertEquals(OsGames.PadKind.PlayStation, OsGames.kindOf("Wireless Controller", 0))
        assertEquals(OsGames.PadKind.EightBitDo, OsGames.kindOf("8BitDo Pro 2", 0))
        assertEquals(OsGames.PadKind.EightBitDo, OsGames.kindOf("Pro Controller", 0x2dc8))
        assertEquals(OsGames.PadKind.Xbox, OsGames.kindOf("Xbox Wireless Controller", 0))
        assertEquals(OsGames.PadKind.Switch, OsGames.kindOf("Pro Controller", 0))
        assertEquals(OsGames.PadKind.Other, OsGames.kindOf("USB Gamepad", 0x1234))
    }

    @Test
    fun sonysNameIsSaidPlainly() {
        assertEquals("DualSense", OsGames.shortName(OsGames.Pad(1, "Wireless Controller", OsGames.PadKind.PlayStation, 80)))
        assertEquals("DualSense", OsGames.shortName(OsGames.Pad(1, "DualSense Wireless Controller", OsGames.PadKind.PlayStation, null)))
        assertEquals("Xbox", OsGames.shortName(OsGames.Pad(1, "Xbox Wireless Controller", OsGames.PadKind.Xbox, null)))
        assertEquals("8BitDo Pro 2", OsGames.shortName(OsGames.Pad(1, "8BitDo Pro 2", OsGames.PadKind.EightBitDo, 50)))
    }

    @Test
    fun thePairingSheetFindsControllersByName() {
        assertTrue(PadFinder.isController("DualSense Wireless Controller", null))
        assertTrue(PadFinder.isController("Wireless Controller", null))
        assertTrue(PadFinder.isController("8BitDo Ultimate 2C Wireless", null))
        assertTrue(PadFinder.isController("8BitDo Pro2", null))
        assertTrue(PadFinder.isController("Xbox Wireless Controller", null))
        assertTrue(PadFinder.isController("Pro Controller", null))
        assertFalse(PadFinder.isController("AirPods Pro", null))
        assertFalse(PadFinder.isController("JBL Flip 6", null))
        assertFalse(PadFinder.isController(null, null))
    }

    @Test
    fun streamingAppsKeepTheGuideButtonForTheirOwn() {
        assertTrue(OsGames.streams("com.valvesoftware.steamlink"))
        assertTrue(OsGames.streams("com.limelight"))
        assertTrue(OsGames.streams("com.nvidia.geforcenow"))
        assertFalse(OsGames.streams("com.retroarch"))
        assertEquals("RetroArch", OsGames.serviceOf("com.retroarch.aarch64")?.name)
    }

    @Test
    fun theLightBarTurnsSmoothlyBetweenTwoLights() {
        val blue = 0xFF2A7BFF.toInt()
        val amber = 0xFFFFA838.toInt()
        assertEquals(blue, OsGames.mixLight(blue, amber, 0f))
        assertEquals(amber, OsGames.mixLight(blue, amber, 1f))
        val half = OsGames.mixLight(0xFF000000.toInt(), 0xFFFFFFFF.toInt(), 0.5f)
        assertEquals(0xFF7F7F7F.toInt(), half)
    }

    @Test
    fun aWeekOfPlayTurnsOnMondayAndNotAtNewYear() {
        val zone = java.time.ZoneId.of("Europe/Stockholm")
        fun week(day: String, hour: Int = 12) = OsGames.weekOf(java.time.LocalDate.parse(day).atTime(hour, 0).atZone(zone).toInstant().toEpochMilli(), zone)
        // Thursday 31 December 2026 and Friday 1 January 2027 are one week
        assertEquals(week("2026-12-28", 0), week("2026-12-31"))
        assertEquals(week("2026-12-31"), week("2027-01-01"))
        assertEquals(week("2027-01-01"), week("2027-01-03", 23))
        assertEquals(week("2027-01-03") + 1, week("2027-01-04", 0))
    }

    @Test
    fun aMonthOfPlayingIsCountedByDay() {
        val a = OsGames.daysWith(null, 20_000L, 12)
        val b = OsGames.daysWith(a, 20_000L, 8)
        assertEquals("20000:20", b)
        val c = OsGames.daysWith(b, 20_029L, 5)
        assertEquals(25, OsGames.monthOf(c, 20_029L))
        assertEquals(5, OsGames.monthOf(c, 20_030L))
        // (two months of them are kept, and what is not a day is left out)
        assertEquals("20061:3", OsGames.daysWith(b, 20_061L, 3))
        assertEquals(0, OsGames.monthOf("x:1,,20", 20_029L))
    }
}
