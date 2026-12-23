package com.lumera.app.os

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PackedGamesTest {
    @Test
    fun aFolderSaysTheConsoleAnyWayItIsSpelt() {
        assertEquals("SNES", ConsoleFolders.folderFor("snes"))
        assertEquals("SNES", ConsoleFolders.folderFor("Nintendo - Super Nintendo Entertainment System"))
        assertEquals("Mega Drive", ConsoleFolders.folderFor("genesis"))
        assertEquals("Mega Drive", ConsoleFolders.folderFor("Mega Drive"))
        assertEquals("GBA", ConsoleFolders.folderFor("Game Boy Advance"))
        assertEquals("Game Boy Color", ConsoleFolders.folderFor("GBC"))
        assertNull(ConsoleFolders.folderFor("Downloads"))
        assertNull(ConsoleFolders.folderFor(""))
    }

    @Test
    fun theNearestFolderSpeaks() {
        assertEquals("N64", ConsoleFolders.folderIn("roms/n64/Mario Kart 64 (USA).7z"))
        assertEquals("SNES", ConsoleFolders.folderIn("Games/Nintendo - Super Nintendo Entertainment System/Hacks/Zelda.7z"))
        // (a file's own name is never taken as its folder)
        assertNull(ConsoleFolders.folderIn("snes.7z"))
        assertNull(ConsoleFolders.folderIn("Downloads/Mario.7z"))
        assertNull(ConsoleFolders.folderIn(null))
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
        for (c in PackedGames.CARTRIDGES) assertEquals(c, ConsoleFolders.folderFor(c))
    }
}
