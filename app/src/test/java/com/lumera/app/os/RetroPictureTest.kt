package com.lumera.app.os

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RetroPictureTest {
    @Test
    fun aLookPutsItsPresetBesideTheSettingsAsRetroArchsGlobalOne() {
        val script = RetroPicture.script("/data/data/com.retroarch.aarch64/neon", RetroPicture.Look.Lines)
        assertTrue("> '/data/data/com.retroarch.aarch64/neon'/global.glslp" in script)
        assertTrue("> '/data/data/com.retroarch.aarch64/neon'/shaders/neon-lines.glsl" in script)
        assertTrue("> '/data/data/com.retroarch.aarch64/neon'/shaders/neon-pass.glsl" in script)
    }

    @Test
    fun sharpTakesThePresetAway() {
        val script = RetroPicture.script("/data/data/com.retroarch/neon", RetroPicture.Look.Sharp)
        assertEquals("rm -f '/data/data/com.retroarch/neon'/global.glslp; ", script)
    }

    @Test
    fun thePresetShadesAtSixTimesTheGameThenSmoothsToTheScreen() {
        val preset = RetroPicture.preset(RetroPicture.Look.Grid).lines()
        assertTrue("shaders = \"2\"" in preset)
        assertTrue("shader0 = \"shaders/neon-grid.glsl\"" in preset)
        assertTrue("scale_type0 = \"source\"" in preset)
        assertTrue("scale0 = \"6.000000\"" in preset)
        assertTrue("filter_linear1 = \"true\"" in preset)
        assertTrue("scale_type1 = \"viewport\"" in preset)
    }

    @Test
    fun everyShaderHasBothPartsAndNoDollarSign() {
        for (look in RetroPicture.Look.entries) {
            val text = RetroPicture.shader(look)
            assertTrue("#if defined(VERTEX)" in text)
            assertTrue("#elif defined(FRAGMENT)" in text)
            assertTrue(text.trimEnd().endsWith("#endif"))
            assertFalse('$' in text)
        }
    }

    @Test
    fun okStepsThroughTheLooksAndAnUnknownOneIsSharp() {
        assertEquals(RetroPicture.Look.Lines, RetroPicture.Look.Sharp.next())
        assertEquals(RetroPicture.Look.Sharp, RetroPicture.Look.Grid.next())
        assertEquals(RetroPicture.Look.Sharp, RetroPicture.of("crt-royale"))
    }

    @Test
    fun aLookIsOfferedForTheTwoDConsolesOnly() {
        assertTrue(RetroPicture.offered("SNES"))
        assertTrue(RetroPicture.offered("GBA"))
        // (six times an N64's or a PlayStation's picture is more than the box draws each frame)
        assertFalse(RetroPicture.offered("N64"))
        assertFalse(RetroPicture.offered("PlayStation"))
        assertFalse(RetroPicture.offered("GameCube"))
        assertFalse(RetroPicture.offered(null))
    }
}
