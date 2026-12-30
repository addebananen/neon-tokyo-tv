package com.lumera.app.launcher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NightFrameTest {
    private fun picture(vararg subject: IntRange): FloatArray = FloatArray(32) { x -> if (subject.any { x in it }) 10f else 0.1f }

    @Test
    fun `a subject under the words steps to the left, one already clear stays`() {
        // a face at 60 to 72 % of the width, where the shelf's words begin
        val step = ShelfAim.step(picture(19..22))
        assertTrue("step $step", step > 0.08f)
        // one between the clock and the words needs no step
        assertEquals(0f, ShelfAim.step(picture(12..15)), 0.021f)
        assertTrue(ShelfAim.step(picture(26..31)) <= ShelfAim.MOST)
    }

    @Test
    fun `a picture with nothing to tell of steps half way`() {
        assertEquals(ShelfAim.MOST / 2f, ShelfAim.step(FloatArray(32)), 0.001f)
        assertEquals(ShelfAim.MOST / 2f, ShelfAim.step(FloatArray(0)), 0.001f)
    }

    @Test
    fun `an app's street is its own and the same every time`() {
        val a = NightStreet.of("Play Store")
        val b = NightStreet.of("Play Store")
        assertEquals(a.map { it.h }, b.map { it.h })
        assertEquals(a.map { it.lit }, b.map { it.lit })
        assertNotEquals(a.map { it.h }, NightStreet.of("Settings").map { it.h })
        // across the whole card, none above its half
        assertTrue(a.last().x + a.last().w >= 0.99f)
        assertTrue(a.all { it.h in 0.05f..0.4f })
        assertEquals(NightStreet.sign("Demo"), NightStreet.sign("demo"))
    }

    @Test
    fun `the light on the water fades downwards and stays near its tile`() {
        val s = NeonWater.strokes
        assertTrue(s.first().light > s.last().light * 5f)
        assertTrue(s.zipWithNext().all { (a, b) -> b.y > a.y })
        assertTrue(s.indices.all { i -> kotlin.math.abs(s[i].aside + NeonWater.sway(i, 1.3f)) + s[i].wide / 2f < 0.75f })
    }
}
