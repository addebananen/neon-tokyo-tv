package com.lumera.app.os

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OsBackupTest {
    @Test
    fun keepsTheBoxSettings() {
        assertTrue(OsBackup.keeps("neon_os_access", "still"))
        assertTrue(OsBackup.keeps("neon_os_games", "mode:org.libretro.retroarch"))
        assertTrue(OsBackup.keeps("neon_home_today", "place_name"))
        assertTrue(OsBackup.keeps("neon_os_my_looks", "looks"))
        assertTrue(OsBackup.keeps("neon_dream", "style"))
        assertTrue(OsBackup.keeps("neon_os_rest", "quiet_s"))
    }

    @Test
    fun neverKeepsSecrets() {
        assertFalse(OsBackup.keeps("neon_home_today", "ha_token"))
        assertFalse(OsBackup.keeps("neon_home", "trakt_access_token"))
        assertFalse(OsBackup.keeps("neon_home", "iptv_password"))
        assertFalse(OsBackup.keeps("neon_home", "tmdb_api_key"))
        assertFalse(OsBackup.keeps("neon_home", "apiKey"))
    }

    @Test
    fun leavesOtherFilesOut() {
        assertFalse(OsBackup.keeps("neon_os_notices", "list"))
        assertFalse(OsBackup.keeps("neon_home_bluetooth", "devices"))
        // (a new box has yet to make the screensaver ours)
        assertFalse(OsBackup.keeps("neon_os_rest", "dream_taken"))
    }

    @Test
    fun namesTheFileByDay() {
        val name = OsBackup.fileName(0L)
        assertTrue(name.startsWith("neon-tokyo-os-19"))
        assertTrue(name.endsWith(".json"))
    }
}
