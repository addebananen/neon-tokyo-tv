package com.lumera.app.ui.player.os

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class SideSubtitlesTest {
    @Test
    fun `an old Windows file is read with its own letters`() {
        val old = byteArrayOf('f'.code.toByte(), 0xF6.toByte(), 'r'.code.toByte())
        assertEquals("f\u00f6r", String(SideSubtitles.readable(old), Charsets.UTF_8))
    }

    @Test
    fun `a file in order is left as it is`() {
        val new = "f\u00f6r".toByteArray(Charsets.UTF_8)
        assertSame(new, SideSubtitles.readable(new))
        val wide = byteArrayOf(0xFF.toByte(), 0xFE.toByte(), 0x66, 0, 0xF6.toByte(), 0)
        assertSame(wide, SideSubtitles.readable(wide))
    }

    @Test
    fun `lines stand from their start until their end and two at once both stand`() {
        val a = SideSubtitles.Line(1_000, 5_000, emptyList())
        val b = SideSubtitles.Line(4_000, 6_000, emptyList())
        assertEquals(emptyList<Any>(), SideSubtitles.linesAt(listOf(a, b), 999))
        assertEquals(listOf(a), SideSubtitles.linesAt(listOf(a, b), 1_000))
        assertEquals(listOf(a, b), SideSubtitles.linesAt(listOf(a, b), 4_500))
        assertEquals(listOf(b), SideSubtitles.linesAt(listOf(a, b), 5_000))
    }
}
