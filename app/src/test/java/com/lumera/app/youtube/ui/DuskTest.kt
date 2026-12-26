package com.lumera.app.youtube.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** A sleeve's colours as light on its album's page: [duskOf]. */
class DuskTest {
    private fun r(p: Int) = p shr 16 and 255
    private fun g(p: Int) = p shr 8 and 255
    private fun b(p: Int) = p and 255
    private fun light(p: Int) = (r(p) * 3 + g(p) * 6 + b(p)) / 10

    @Test
    fun `a white sleeve lights the page blue and low`() {
        val p = duskOf(0xFFFFFFFF.toInt())
        assertTrue(light(p) < 80)
        assertTrue(b(p) > r(p) * 2)
    }

    @Test
    fun `a dark colour of its own stays as it is`() {
        assertEquals(0xFF601020.toInt(), duskOf(0xFF601020.toInt()))
    }

    @Test
    fun `a bright colour keeps its hue and loses its glare`() {
        val p = duskOf(0xFFFFC800.toInt())
        assertTrue(light(p) <= 104)
        assertEquals(200f / 255f, g(p) / r(p).toFloat(), 0.03f)
        assertEquals(0, b(p))
    }
}
