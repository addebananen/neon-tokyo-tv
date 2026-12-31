package com.lumera.app.launcher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class OsLookMixTest {
    private val have = listOf(
        "deepblue", "deepblue:night", "deepblue:dawn", "deepblue:golden", "deepblue:dusk", "deepblue:winter", "deepblue:sakura",
        "deepblue:holiday", "deepblue:newyear", "deepblue:moon", "deepblue:aurora", "icelake", "falls", "sakuratree", "blocksunset", "synthwave", "aurora", "neon"
    )

    @Test fun `every part of a mix is one the box has`() {
        val r = Random(7)
        repeat(500) {
            val m = OsLookMix.deal(have, emptyList(), 11, 30, r)
            assertTrue(m.theme in have)
            HomeGlass.valueOf(m.glass); IconPack.valueOf(m.icons); IconTint.valueOf(m.tint)
            com.lumera.app.os.OsSounds.Voice.valueOf(m.sound)
            m.motion?.let { GlassFocus.valueOf(it) }
            assertTrue(m.clock, QuietClock.faces.any { it.key == m.clock })
            assertTrue(m.name, m.name.length <= 18)
            assertEquals(m.glass == "Liquid", m.motion != null)
        }
    }

    @Test fun `the last wallpapers are not dealt again`() {
        val r = Random(1)
        val last = ArrayDeque<String>()
        repeat(200) {
            val m = OsLookMix.deal(have, last.toList(), 5, 1, r)
            assertFalse(m.theme in last)
            last.addLast(m.theme); if (last.size > 5) last.removeFirst()
        }
    }

    @Test fun `Christmas and New Year keep to their time`() {
        val r = Random(3)
        repeat(400) { assertFalse(OsLookMix.deal(have, emptyList(), 6, 10, r).theme in listOf("deepblue:holiday", "deepblue:newyear")) }
        assertTrue((0 until 400).any { OsLookMix.deal(have, emptyList(), 0, 1, r).theme == "deepblue:newyear" })
    }

    @Test fun `a name taken gets a number`() {
        assertEquals("Amber Drive", OsMyLooks.freeName("Amber Drive", listOf("Rose Tide")))
        assertEquals("Amber Drive 2", OsMyLooks.freeName("Amber Drive", listOf("amber drive")))
        assertNotEquals("Amber Drive 2", OsMyLooks.freeName("Amber Drive", listOf("Amber Drive", "Amber Drive 2")))
    }
}
