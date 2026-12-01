package com.lumera.app.control

import android.media.AudioDeviceInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EqRulesTest {
    @Test
    fun presetsHaveTenBandsAndUniqueIds() {
        EqRules.PRESETS.forEach { assertEquals(it.id, 10, it.gains.size) }
        assertEquals(EqRules.PRESETS.size, EqRules.PRESETS.map { it.id }.toSet().size)
        assertTrue(EqRules.preset("off").flat)
        assertEquals("off", EqRules.preset("nope").id)
    }

    @Test
    fun boostsStayGentleAndLeaveHeadroom() {
        EqRules.PRESETS.forEach { p ->
            assertTrue(p.id, p.gains.all { it in -7f..7f })
            assertTrue(p.id, (p.gains.maxOrNull() ?: 0f) + EqRules.headroom(p) <= 1.5f)
        }
    }

    @Test
    fun gainBetweenBandsFollowsTheCurve() {
        val bass = EqRules.preset("bass")
        assertEquals(6f, EqRules.gainAt(bass, 20f), 0.001f)
        assertEquals(1f, EqRules.gainAt(bass, 20_000f), 0.001f)
        val mid = EqRules.gainAt(bass, 44f)
        assertTrue(mid < 6f && mid > 5.5f)
    }

    @Test
    fun theOutputPluggedInBeatsTheSpeakers() {
        assertEquals(EqOutput.Tv, EqRules.output(listOf(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER)))
        assertEquals(EqOutput.Bluetooth, EqRules.output(listOf(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER, AudioDeviceInfo.TYPE_BLUETOOTH_A2DP)))
        assertEquals(EqOutput.Receiver, EqRules.output(listOf(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER, AudioDeviceInfo.TYPE_HDMI_ARC)))
        assertEquals(EqOutput.Line, EqRules.output(listOf(AudioDeviceInfo.TYPE_LINE_ANALOG)))
        assertEquals(EqOutput.Tv, EqRules.output(listOf(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER, AudioDeviceInfo.TYPE_LINE_DIGITAL)))
    }

    @Test
    fun everyNumberKeyHasOneShortcut() {
        assertEquals(10, Shortcuts.KEYS.size)
        assertEquals(Shortcut.Sound, Shortcuts.of(1))
        assertEquals(Shortcut.Equalizer, Shortcuts.of(2))
        assertEquals(CcPage.Eq, Shortcuts.page(Shortcut.Equalizer))
    }
}
