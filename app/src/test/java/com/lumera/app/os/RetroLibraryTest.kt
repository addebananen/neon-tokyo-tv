package com.lumera.app.os

import org.junit.Assert.assertEquals
import org.junit.Test

/** The classic games' names and consoles, as read from RetroArch's playlists. */
class RetroLibraryTest {
    @Test
    fun namesLoseTheirRegionAndMarks() {
        assertEquals("Super Mario World", RetroLibrary.shortName("Super Mario World (USA)"))
        assertEquals("Sonic the Hedgehog 2", RetroLibrary.shortName("Sonic the Hedgehog 2 (World) (Rev A) [!]"))
        // (a name that is all brackets stays as it is)
        assertEquals("(Demo)", RetroLibrary.shortName("(Demo)"))
    }

    @Test
    fun regionsAreReadFromTheName() {
        assertEquals("USA", RetroLibrary.region("Super Mario World (USA)"))
        assertEquals("USA, Europe", RetroLibrary.region("Tetris (USA, Europe) (Rev A)"))
        assertEquals("Japan", RetroLibrary.region("Ys I & II (Proto) (Japan)"))
        assertEquals(null, RetroLibrary.region("Super Boss Gaiden"))
        assertEquals(null, RetroLibrary.region("Micro Mages (Demo)"))
    }

    @Test
    fun artIsNamedAsRetroArchNamesIt() {
        assertEquals("Q_bert's Qubes (USA)", RetroLibrary.artName("Q*bert's Qubes (USA)"))
        assertEquals("Ys I _ II (Japan)", RetroLibrary.artName("Ys I & II (Japan)"))
    }

    @Test
    fun consolesByTheirPlaylists() {
        assertEquals("SNES", RetroLibrary.consoleOf("Nintendo - Super Nintendo Entertainment System.lpl").short)
        assertEquals("NES", RetroLibrary.consoleOf("Nintendo - Nintendo Entertainment System").short)
        assertEquals("GB Color", RetroLibrary.consoleOf("Nintendo - Game Boy Color").short)
        assertEquals("Game Boy", RetroLibrary.consoleOf("Nintendo - Game Boy").short)
        assertEquals("GBA", RetroLibrary.consoleOf("Nintendo - Game Boy Advance").short)
        assertEquals("GameCube", RetroLibrary.consoleOf("Nintendo - GameCube").short)
        assertEquals("Wii", RetroLibrary.consoleOf("Nintendo - Wii").short)
        assertEquals("Mega Drive", RetroLibrary.consoleOf("Sega - Mega Drive - Genesis").short)
        assertEquals("PSP", RetroLibrary.consoleOf("Sony - PlayStation Portable").short)
        assertEquals("PlayStation", RetroLibrary.consoleOf("Sony - PlayStation").short)
        assertEquals("Neo Geo Pocket", RetroLibrary.consoleOf("SNK - Neo Geo Pocket Color").short)
        // (one it doesn't know by name: the playlist's last part)
        assertEquals("Vectrex", RetroLibrary.consoleOf("GCE - Vectrex").short)
    }
}
