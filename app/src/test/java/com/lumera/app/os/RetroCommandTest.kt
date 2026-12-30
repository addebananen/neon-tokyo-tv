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
    fun theOsKeysComeBeforeRetroArchsOwnFileSoTheyWin() {
        val text = RetroCommand.settingsText("/data/data/com.retroarch.aarch64/retroarch.cfg")
        val lines = text.lines()
        val include = lines.indexOfFirst { it.startsWith("#include") }
        assertTrue(include >= 0)
        // (the first key read wins in RetroArch's settings files: RetroArch's own file goes last)
        assertTrue(lines.indexOfFirst { it.startsWith("network_cmd_enable") } in 0 until include)
        assertTrue(lines.drop(include + 1).none { it.contains('=') })
        assertTrue("config_save_on_exit = \"false\"" in lines)
        assertTrue("input_autodetect_enable = \"true\"" in lines)
        assertTrue(lines.any { it.startsWith("system_directory") && it.contains("Neon Tokyo Games/BIOS") })
    }

    @Test
    fun theLightConsolesRunAFrameAheadAndTheHeavyOnesDont() {
        val snes = RetroCommand.settingsText(null, "SNES").lines()
        assertTrue("preemptive_frames_enable = \"true\"" in snes)
        assertTrue("run_ahead_enabled = \"false\"" in snes)
        assertTrue("video_frame_delay_auto = \"true\"" in snes)
        val n64 = RetroCommand.settingsText(null, "N64").lines()
        assertTrue("preemptive_frames_enable = \"false\"" in n64)
        // (no console known: nothing run ahead)
        assertTrue("run_ahead_enabled = \"false\"" in RetroCommand.settingsText(null).lines())
    }

    @Test
    fun handheldsScaleByWholeStepsAndSavesSitBesideTheGames() {
        assertTrue("video_scale_integer = \"true\"" in RetroCommand.settingsText(null, "GBA").lines())
        assertTrue("audio_latency = \"48\"" in RetroCommand.settingsText(null, "GBA").lines())
        assertTrue("audio_latency = \"48\"" in RetroCommand.settingsText(null).lines())
        assertTrue("audio_latency = \"64\"" in RetroCommand.settingsText(null, "N64").lines())
        assertTrue("video_max_swapchain_images = \"2\"" in RetroCommand.settingsText(null, "SNES").lines())
        assertTrue("video_max_swapchain_images = \"3\"" in RetroCommand.settingsText(null, "N64").lines())
        assertTrue("video_font_enable = \"false\"" in RetroCommand.settingsText(null).lines())
        // (2D TV consoles by whole steps too, RetroArch's smart pick; 3D ones fill the screen)
        assertTrue("video_scale_integer = \"true\"" in RetroCommand.settingsText(null, "SNES").lines())
        assertTrue("video_scale_integer_scaling = \"2\"" in RetroCommand.settingsText(null, "SNES").lines())
        assertTrue("video_scale_integer = \"false\"" in RetroCommand.settingsText(null, "N64").lines())
        // the DS's two screens side by side fill the width (whole steps left a band); the light
        // consoles wait for each frame on GL too
        assertTrue("video_scale_integer = \"false\"" in RetroCommand.settingsText(null, "DS").lines())
        assertTrue("video_hard_sync = \"true\"" in RetroCommand.settingsText(null, "SNES").lines())
        assertTrue("video_hard_sync = \"false\"" in RetroCommand.settingsText(null, "N64").lines())
        // (the GBA isn't run twice over: too heavy for the box's cores)
        assertTrue("run_ahead_enabled = \"false\"" in RetroCommand.settingsText(null, "GBA").lines())
        // (an older RetroArch's quit asks no second press either, and the game's own saves are written every 10 s)
        assertTrue("quit_press_twice = \"false\"" in RetroCommand.settingsText(null, "SNES").lines())
        assertTrue("autosave_interval = \"10\"" in RetroCommand.settingsText(null, "SNES").lines())
        val lines = RetroCommand.settingsText(null, "NES").lines()
        assertTrue(lines.any { it.startsWith("savestate_directory") && it.contains("Neon Tokyo Games/Saves") })
        assertTrue("sort_savestates_enable = \"false\"" in lines)
        assertTrue("video_smooth = \"false\"" in lines)
    }

    @Test
    fun theLightConsolesKeepSecondsToRewind() {
        assertTrue("rewind_enable = \"true\"" in RetroCommand.settingsText(null, "SNES").lines())
        assertTrue("rewind_enable = \"false\"" in RetroCommand.settingsText(null, "N64").lines())
        assertTrue(RetroCommand.rewinds("NES"))
        assertTrue(!RetroCommand.rewinds("PS1"))
    }

    @Test
    fun theSlotIsFoundFromRetroArchsFloor() {
        val keys = RetroCommand.slotKeys(2)
        assertEquals(12, keys.count { it == "STATE_SLOT_MINUS" })
        assertEquals(3, keys.count { it == "STATE_SLOT_PLUS" })
        // (all the way down first, then up: never up before down)
        assertEquals(List(12) { "STATE_SLOT_MINUS" }, keys.take(12))
        assertEquals(List(1) { "STATE_SLOT_PLUS" }, RetroCommand.slotKeys(0).drop(12))
    }

    @Test
    fun retroArchsOwnSettingsNeverMoveTheSlots() {
        val lines = RetroCommand.settingsText(null, "SNES").lines()
        assertTrue("savestate_auto_index = \"false\"" in lines)
        assertTrue("savestate_max_keep = \"0\"" in lines)
    }

    @Test
    fun aGamesNameKeepsItsOwnCommas() {
        assertEquals(
            "Legend of Zelda, The - A Link to the Past (USA)",
            RetroCommand.parse("GET_STATUS PLAYING super_nes,Legend of Zelda, The - A Link to the Past (USA),crc32=777aac2f")?.game
        )
    }

    @Test
    fun theConsoleTellsTwoGamesWithOneNameApart() {
        assertEquals("game_boy", RetroCommand.parse("GET_STATUS PLAYING game_boy,Tetris,crc32=0")?.system)
        assertEquals(true, RetroCommand.playedOn("Game Boy", "game_boy"))
        assertEquals(false, RetroCommand.playedOn("NES", "game_boy"))
        // (with no info file RetroArch says the player's own name)
        assertEquals(true, RetroCommand.playedOn("SNES", "Snes9x"))
        assertEquals(false, RetroCommand.playedOn("NES", "Snes9x"))
        assertEquals(false, RetroCommand.playedOn("NES", null))
    }

    @Test
    fun aSequelIsAnotherGame() {
        assertEquals(true, RetroCommand.sameName(listOf("Super Mario World"), "Super Mario World (USA)"))
        assertEquals(true, RetroCommand.sameName(listOf("Zelda"), "Zelda - The Wind Waker"))
        assertEquals(false, RetroCommand.sameName(listOf("Super Mario World"), "Super Mario World 2"))
        assertEquals(false, RetroCommand.sameName(listOf("Mega Man"), "Mega Man X"))
    }
}
