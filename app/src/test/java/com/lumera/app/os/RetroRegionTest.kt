package com.lumera.app.os

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RetroRegionTest {
    @Test
    fun aEuropeanReleaseOfATvConsoleIsFiftyHertz() {
        assertTrue(RetroRegion.isPal("SNES", "Super Mario World (Europe)"))
        assertTrue(RetroRegion.isPal("N64", "Super Mario 64 (Europe) (En,Fr,De)"))
        assertTrue(RetroRegion.isPal("Mega Drive", "Sonic the Hedgehog 2 (Europe, Australia)"))
        assertTrue(RetroRegion.isPal("NES", "Mr. Gimmick (Scandinavia)"))
        assertEquals("50", RetroRegion.refreshFor("PlayStation", "Crash Bandicoot (Europe) (EDC)"))
    }

    @Test
    fun aReleaseAlsoForTheUsaJapanOrTheWorldStaysAtSixty() {
        assertFalse(RetroRegion.isPal("Mega Drive", "Sonic the Hedgehog (USA, Europe)"))
        assertFalse(RetroRegion.isPal("SNES", "Super Mario World (USA)"))
        assertFalse(RetroRegion.isPal("SNES", "Tetris Attack (World)"))
        assertFalse(RetroRegion.isPal("NES", "Kirby's Adventure"))
        assertEquals(null, RetroRegion.refreshFor("SNES", "Zelda (Japan)"))
    }

    @Test
    fun handheldsAreNeverSwitchedAndTheFileNameIsReadWhenTheLabelSaysNothing() {
        assertFalse(RetroRegion.isPal("GBA", "Pokemon - Emerald Version (Europe)"))
        assertFalse(RetroRegion.isPal("Game Boy", "Tetris (Europe)"))
        assertTrue(RetroRegion.isPal("SNES", "Super Metroid", "Super Metroid (E) [!].sfc"))
        assertTrue(RetroRegion.isPal("N64", "GoldenEye 007", "GoldenEye 007 (PAL).z64"))
        // (a language list in the first bracket is not a region: the next bracket is read)
        assertFalse(RetroRegion.isPal("SNES", "Chrono Trigger (En) (USA)"))
    }
}
