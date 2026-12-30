package com.lumera.app.os

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RetroCoreListTest {

    @Test
    fun eachConsoleHasItsPlayerAndTheDiscOnesInDolphinNone() {
        assertEquals("snes9x", RetroCoreList.forConsole("SNES"))
        assertEquals("mupen64plus_next_gles3", RetroCoreList.forConsole("N64"))
        assertEquals("gambatte", RetroCoreList.forConsole("GB Color"))
        assertNull(RetroCoreList.forConsole("GameCube"))
        assertNull(RetroCoreList.forConsole("Wii"))
    }

    @Test
    fun theServersAddressIsLibretrosOwn() {
        assertEquals(
            "https://buildbot.libretro.com/nightly/android/latest/arm64-v8a/snes9x_libretro_android.so.zip",
            RetroCoreList.url("arm64-v8a", "snes9x")
        )
    }

    @Test
    fun aRetroArchGetsCoresOfItsOwnKind() {
        assertEquals("arm64-v8a", RetroCoreList.abiFor("com.retroarch.aarch64", listOf("arm64-v8a", "armeabi-v7a", "armeabi")))
        assertEquals("armeabi-v7a", RetroCoreList.abiFor("com.retroarch.ra32", listOf("arm64-v8a", "armeabi-v7a")))
        assertEquals("x86_64", RetroCoreList.abiFor("com.retroarch.aarch64", listOf("x86_64", "x86")))
    }

    @Test
    fun aGlesBuildCountsAsItsCore() {
        assertTrue(RetroCoreList.isBuildOf("mupen64plus_next_gles3_libretro_android.so", "mupen64plus_next"))
        assertTrue(RetroCoreList.isBuildOf("snes9x_libretro_android.so", "snes9x"))
        // (snes9x2010 is another core, not snes9x)
        assertFalse(RetroCoreList.isBuildOf("snes9x2010_libretro_android.so", "snes9x"))
        assertFalse(RetroCoreList.isBuildOf("mesen-s_libretro_android.so", "mesen"))
    }

    @Test
    fun theCoreIsPutInRetroArchsDataAsItsOwn() {
        val s = RetroCoreList.installScript("com.retroarch.aarch64", "/data/data/com.retroarch.aarch64/neon-cores", "/data/user/0/com.neontokyo.os/cache/cores/snes9x_libretro_android.so", "snes9x_libretro_android.so")
        assertTrue(s.contains("stat -c %u '/data/data/com.retroarch.aarch64'"))
        assertTrue(s.contains("'/data/data/com.retroarch.aarch64/neon-cores/snes9x_libretro_android.so'"))
        assertTrue(s.contains("chown \$u:\$u"))
        assertTrue(s.contains("chcon"))
        assertTrue(s.trimEnd().endsWith("echo installed || echo failed"))
        assertEquals("/data/data/com.retroarch/neon-cores", RetroCoreList.ownFolder("com.retroarch"))
    }

    @Test
    fun theBuildBeforeIsKeptAndComesBack() {
        val dir = "/data/data/com.retroarch.aarch64/neon-cores"
        val file = "snes9x_libretro_android.so"
        val kept = RetroCoreList.keptName(file)
        val s = RetroCoreList.installScript("com.retroarch.aarch64", dir, "/cache/$file", file)
        assertTrue(s.contains("cp -p '$dir/$file' '$dir/$kept'"))
        // (kept before the new one is copied over it)
        assertTrue(s.indexOf("'$dir/$kept'") < s.indexOf("cp '/cache/$file'"))
        // (its name is no core's, or RetroArch's list would have the player twice)
        assertFalse(kept.endsWith(".so"))
        assertTrue(s.contains("chcon \"\$c\" '$dir/$kept'"))
        val back = RetroCoreList.backScript("com.retroarch.aarch64", dir, file)
        assertTrue(back.contains("mv '$dir/$kept' '$dir/$file'"))
        // (labelled as RetroArch's again, or RetroArch isn't let to open it)
        assertTrue(back.contains("chcon \"\$c\" '$dir/$file' '$dir/$kept'"))
    }
}
