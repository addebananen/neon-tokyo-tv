package com.lumera.app.launcher

import androidx.compose.ui.graphics.Color
import com.lumera.app.os.RetroLibrary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CartridgeTagTest {
    private fun tag(short: String) = cartridgeTag(RetroLibrary.Console(short, short, Color.White))

    @Test
    fun shortNamesStayAsTheyAre() {
        assertEquals("SNES", tag("SNES"))
        assertEquals("N64", tag("N64"))
        assertEquals("ARCADE", tag("Arcade"))
    }

    @Test
    fun longNamesTakeTheMarkPlayersKnow() {
        assertEquals("MD", tag("Mega Drive"))
        assertEquals("GBC", tag("GB Color"))
        assertEquals("PS1", tag("PlayStation"))
        assertEquals("2600", tag("Atari 2600"))
    }

    @Test
    fun everyTagIsOneShortLine() {
        val all = listOf(
            "SNES", "NES", "Famicom Disk", "N64", "GameCube", "GBA", "GB Color", "Game Boy", "DS",
            "Virtual Boy", "Mega Drive", "Master System", "Game Gear", "Mega-CD", "32X", "Saturn",
            "Dreamcast", "PSP", "PS2", "PlayStation", "PC Engine", "Neo Geo Pocket", "Neo Geo",
            "Arcade", "Atari 2600", "Atari 7800", "Lynx", "Wonder Swan Color"
        )
        for (s in all) {
            val t = tag(s)
            assertTrue("$s -> $t", t.length <= 6 && ' ' !in t)
        }
    }
}
