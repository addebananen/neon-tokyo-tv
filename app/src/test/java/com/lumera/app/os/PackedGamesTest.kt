package com.lumera.app.os

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PackedGamesTest {
    @Test
    fun aFolderSaysTheConsoleAnyWayItIsSpelt() {
        assertEquals("SNES", PackedGames.folderFor("snes"))
        assertEquals("SNES", PackedGames.folderFor("Nintendo - Super Nintendo Entertainment System"))
        assertEquals("Mega Drive", PackedGames.folderFor("genesis"))
        assertEquals("Mega Drive", PackedGames.folderFor("Mega Drive"))
        assertEquals("GBA", PackedGames.folderFor("Game Boy Advance"))
        assertEquals("Game Boy Color", PackedGames.folderFor("GBC"))
        assertNull(PackedGames.folderFor("Downloads"))
        assertNull(PackedGames.folderFor(""))
    }

    @Test
    fun theNearestFolderSpeaks() {
        assertEquals("N64", PackedGames.folderIn("roms/n64/Mario Kart 64 (USA).7z"))
        assertEquals("SNES", PackedGames.folderIn("Games/Nintendo - Super Nintendo Entertainment System/Hacks/Zelda.7z"))
        // (a file's own name is never taken as its folder)
        assertNull(PackedGames.folderIn("snes.7z"))
        assertNull(PackedGames.folderIn("Downloads/Mario.7z"))
        assertNull(PackedGames.folderIn(null))
    }

    @Test
    fun onlyCartridgesArePlayedPacked() {
        assertTrue(PackedGames.playsPacked("SNES"))
        assertTrue(PackedGames.playsPacked("GBA"))
        assertFalse(PackedGames.playsPacked("PlayStation"))
        assertFalse(PackedGames.playsPacked("GameCube"))
        assertFalse(PackedGames.playsPacked(null))
    }

    @Test
    fun aSevenZipIsKnownByItsMark() {
        assertTrue(PackedGames.isSevenZip(byteArrayOf(0x37, 0x7A, 0xBC.toByte(), 0xAF.toByte(), 0x27, 0x1C, 0, 4)))
        assertFalse(PackedGames.isSevenZip("PK\u0003\u0004zzzz".toByteArray()))
        assertTrue(PackedGames.packed("Super Mario World (USA).7Z"))
        assertFalse(PackedGames.packed("Super Mario World (USA).zip"))
    }

    @Test
    fun everyCartridgeIsAFolderTheBoxKeeps() {
        // (each console a .7z may hold is one of the box's own folders, as GameDrop names them)
        for (c in PackedGames.CARTRIDGES) assertEquals(c, PackedGames.folderFor(c))
    }
}
