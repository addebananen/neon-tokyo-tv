package com.lumera.app.os

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MoonlightSettingsTest {

    @Test
    fun aCableGets4kAndWifi1080p() {
        val cable = MoonlightSettings.wanted(cable = true, surround = 2).associate { it.key to it.value }
        assertEquals("3840x2160", cable["list_resolution"])
        assertEquals(80_000, cable["seekbar_bitrate_kbps"])
        assertEquals("2", cable["list_audio_config"])
        val wifi = MoonlightSettings.wanted(cable = false, surround = 6).associate { it.key to it.value }
        assertEquals("1920x1080", wifi["list_resolution"])
        assertEquals(30_000, wifi["seekbar_bitrate_kbps"])
        assertEquals("51", wifi["list_audio_config"])
        // (not known: as a cable, the box's usual place)
        assertEquals("3840x2160", MoonlightSettings.wanted(null, 8).first { it.key == "list_resolution" }.value)
        assertEquals("71", MoonlightSettings.wanted(null, 8).first { it.key == "list_audio_config" }.value)
    }

    @Test
    fun theSheetSaysItShort() {
        assertEquals(listOf("4K 60", "AV1 or HEVC", "80 Mbps", "HDR"), MoonlightSettings.tags(MoonlightSettings.wanted(true, 2)))
        assertEquals("1080p 60 · AV1 or HEVC · 30 Mbps · HDR · 5.1", MoonlightSettings.words(MoonlightSettings.wanted(false, 6)))
    }

    @Test
    fun aNewFileHasOnlyTheBoxsSettings() {
        val xml = MoonlightSettings.merged(null, MoonlightSettings.wanted(true, 2))
        assertTrue(xml.startsWith("<?xml"))
        assertTrue(xml.contains("<string name=\"list_resolution\">3840x2160</string>"))
        assertTrue(xml.contains("<int name=\"seekbar_bitrate_kbps\" value=\"80000\" />"))
        assertTrue(xml.contains("<boolean name=\"checkbox_enable_hdr\" value=\"true\" />"))
        assertTrue(xml.trimEnd().endsWith("</map>"))
    }

    @Test
    fun whateverElseWasSetStaysAndOldValuesGo() {
        val old = """<?xml version='1.0' encoding='utf-8' standalone='yes' ?>
<map>
    <string name="list_resolution">1280x720</string>
    <boolean name="checkbox_enable_hdr" value="false" />
    <int name="seekbar_deadzone" value="5" />
    <string name="list_languages">default</string>
    <int name="seekbar_bitrate_kbps" value="10000" />
</map>
"""
        val xml = MoonlightSettings.merged(old, MoonlightSettings.wanted(false, 2))
        assertFalse(xml.contains("1280x720"))
        assertFalse(xml.contains("value=\"10000\""))
        assertFalse(xml.contains("checkbox_enable_hdr\" value=\"false\""))
        assertTrue(xml.contains("<int name=\"seekbar_deadzone\" value=\"5\" />"))
        assertTrue(xml.contains("<string name=\"list_languages\">default</string>"))
        assertEquals(1, Regex("list_resolution").findAll(xml).count())
        assertEquals(1, Regex("<map>").findAll(xml).count())
        assertEquals(1, Regex("</map>").findAll(xml).count())
    }

    @Test
    fun anEmptyMapIsOpened() {
        val xml = MoonlightSettings.merged("<?xml version='1.0' encoding='utf-8' standalone='yes' ?>\n<map />\n", MoonlightSettings.wanted(true, 2))
        assertTrue(xml.contains("<map>"))
        assertTrue(xml.contains("list_fps"))
    }

    @Test
    fun theWriteKeepsMoonlightsOwnerAndLabel() {
        val script = MoonlightSettings.writeScript("com.limelight", "<map></map>")
        assertTrue(script.startsWith("am force-stop 'com.limelight'"))
        assertTrue(script.contains("/data/data/com.limelight/shared_prefs/com.limelight_preferences.xml"))
        assertTrue(script.contains("chown \$u:\$u"))
        assertTrue(script.contains("chcon"))
        assertTrue(script.endsWith("echo tuned || echo failed"))
    }

    @Test
    fun fastWifiStreamsAt1440p() {
        val fast = MoonlightSettings.wanted(cable = false, surround = 2, fastWifi = true).associate { it.key to it.value }
        assertEquals("2560x1440", fast["list_resolution"])
        assertEquals(50_000, fast["seekbar_bitrate_kbps"])
        assertTrue(MoonlightSettings.words(MoonlightSettings.wanted(false, 2, true)).startsWith("1440p 60"))
        // (on a cable the fast-Wi-Fi word changes nothing)
        assertEquals("3840x2160", MoonlightSettings.wanted(cable = true, surround = 2, fastWifi = true).associate { it.key to it.value }["list_resolution"])
    }
}
