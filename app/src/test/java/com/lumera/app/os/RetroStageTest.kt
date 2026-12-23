package com.lumera.app.os

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RetroStageTest {
    @Test
    fun sharedStorageIsReadUnderneathAsRoot() {
        assertEquals("/data/media/0/Download/Neon Tokyo Games/SNES/a.sfc", RetroStage.lower("/storage/emulated/0/Download/Neon Tokyo Games/SNES/a.sfc"))
        assertEquals("/data/media/0/Download/x", RetroStage.lower("/sdcard/Download/x"))
        assertEquals("/mnt/media_rw/1234/x", RetroStage.lower("/mnt/media_rw/1234/x"))
    }

    @Test
    fun gamesGoIntoRetroArchsOwnDataByConsole() {
        assertEquals("/data/data/com.retroarch.aarch64/neon/games/GB_Color/Tetris.gbc", RetroStage.gamePath("com.retroarch.aarch64", "GB Color", "Tetris.gbc"))
        assertEquals("/data/data/com.retroarch/neon/saves", RetroStage.saves("com.retroarch"))
        assertEquals("/data/data/com.retroarch/neon/system", RetroStage.system("com.retroarch"))
        assertEquals("Mega-CD", RetroStage.folderOf("Mega-CD"))
    }

    @Test
    fun aDiscSheetBringsItsTracks() {
        assertTrue(RetroStage.isSheet("/x/Crash (USA).cue"))
        assertTrue(RetroStage.isSheet("/x/Final Fantasy VII.M3U"))
        assertFalse(RetroStage.isSheet("/x/Super Mario World.sfc"))
        val s = RetroStage.script("com.retroarch.aarch64", "PlayStation", "/storage/emulated/0/Download/G/PlayStation/Crash (USA).cue", "/storage/emulated/0/Download/G/BIOS", "a = \"1\"")
        assertTrue(s.contains("for f in '/data/media/0/Download/G/PlayStation/Crash (USA)'*;"))
        assertTrue(s.endsWith("then echo staged; else echo failed; fi"))
    }

    @Test
    fun quotesInANameStayInsideItsWord() {
        val s = RetroStage.script("com.retroarch", "SNES", "/storage/emulated/0/Download/G/SNES/Kirby's Dream Land.sfc", "/storage/emulated/0/Download/G/BIOS", "x")
        assertTrue(s.contains("'/data/media/0/Download/G/SNES/Kirby'\\''s Dream Land.sfc'"))
        // the settings go as base64, so no word of them can end the script's own quotes
        assertTrue(s.contains("echo '" + java.util.Base64.getEncoder().encodeToString("x".toByteArray()) + "' | base64 -d"))
    }

    @Test
    fun aSheetBringsTheFilesItNames() {
        val s = RetroStage.script("com.retroarch", "PS1", "/storage/emulated/0/Download/G/PS1/Game.cue", "/b", "x", named = setOf("track01.bin"))
        assertTrue(s.contains("'/data/media/0/Download/G/PS1/track01.bin'"))
        assertTrue(s.contains("|'track01.bin')"))
        // (a named file missing: not staged, so the box says so instead of RetroArch's own error)
        assertTrue(s.contains("/neon/games/PS1/track01.bin'; do [ -f"))
    }
}
