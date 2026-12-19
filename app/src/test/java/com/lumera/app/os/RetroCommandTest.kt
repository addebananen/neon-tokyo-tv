package com.lumera.app.os

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RetroCommandTest {
    @Test
    fun aPlayingGameIsRead() {
        val s = RetroCommand.parse("GET_STATUS PLAYING super_nes,Super Mario World,crc32=b19ed489")
        assertEquals(false, s?.paused)
        assertEquals("Super Mario World", s?.game)
    }

    @Test
    fun aPausedGameIsRead() {
        assertEquals(true, RetroCommand.parse("GET_STATUS PAUSED game_boy,Tetris,crc32=0")?.paused)
    }

    @Test
    fun nothingLoadedIsNoGame() {
        assertNull(RetroCommand.parse("GET_STATUS CONTENTLESS"))
        assertNull(RetroCommand.parse(""))
    }

    @Test
    fun theSettingsReadRetroArchsOwnFirstAndTurnTheCommandsOn() {
        val text = RetroCommand.settingsText("/data/data/com.retroarch.aarch64/retroarch.cfg")
        val lines = text.lines()
        val include = lines.indexOfFirst { it.startsWith("#include") }
        assertTrue(include >= 0)
        assertTrue(lines.indexOfFirst { it.startsWith("network_cmd_enable") } > include)
        assertTrue("config_save_on_exit = \"false\"" in lines)
        assertTrue("input_autodetect_enable = \"true\"" in lines)
        assertTrue(lines.any { it.startsWith("system_directory") && it.contains("Neon Tokyo Games/BIOS") })
    }
}
