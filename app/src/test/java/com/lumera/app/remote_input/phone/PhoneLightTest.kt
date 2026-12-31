package com.lumera.app.remote_input.phone

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PhoneLightTest {
    private fun num(s: String) = s.split(',').map { it.toInt() }.let { (r, g, b) -> (r shl 16) or (g shl 8) or b }
    private fun contrast(a: Int, b: Int): Float {
        val x = PhoneLight.bright(a); val y = PhoneLight.bright(b)
        return (maxOf(x, y) + 0.05f) / (minOf(x, y) + 0.05f)
    }

    @Test
    fun `colours go there and back`() {
        for (c in listOf(0x39C4FF, 0xFF9A3C, 0x7DFFC8, 0xFF4FA3, 0x101010)) {
            val (h, s, l) = PhoneLight.hsl(c)
            val again = PhoneLight.rgb(h, s, l)
            for (shift in listOf(16, 8, 0)) assertEquals((c shr shift and 255).toFloat(), (again shr shift and 255).toFloat(), 2f)
        }
    }

    @Test
    fun `every hue reads on its own night, and dark words read on it`() {
        for (h in 0 until 360 step 6) {
            val look = PhoneLight.of(PhoneLight.rgb(h.toFloat(), 0.7f, 0.5f))
            assertTrue("hue $h on its night", contrast(num(look.lit), num(look.night)) >= 7f)
            assertTrue("dark words on hue $h", contrast(num(look.lit), 0x06121F) >= 7f)
            assertTrue("the night of $h is dark", PhoneLight.bright(num(look.deep)) < 0.05f)
        }
    }

    @Test
    fun `a grey picture is given no hue`() {
        val (_, s, _) = PhoneLight.hsl(num(PhoneLight.of(0x9A9C9E).lit))
        assertTrue(s < 0.3f)
    }
}
