package com.lumera.app.youtube

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** A banner that is the channel's round picture over again ([ChannelTwin]). */
class ChannelTwinTest {
    /** A made-up picture: round lights and shadows, from [seed]. */
    private fun picture(w: Int, h: Int, seed: Int): ChannelTwin.Grey {
        val r = java.util.Random(seed.toLong())
        val lights = List(maxOf(14, 7 * w / h)) { doubleArrayOf(r.nextDouble() * w, r.nextDouble() * h, h * (0.03 + 0.15 * r.nextDouble()), (r.nextDouble() - 0.4) * 250) }
        return ChannelTwin.Grey(w, h, IntArray(w * h) { i ->
            val x = i % w; val y = i / w
            60 + lights.sumOf { (lx, ly, s, l) -> l * Math.exp(-((x - lx) * (x - lx) + (y - ly) * (y - ly)) / (2 * s * s)) }.toInt().coerceIn(-60, 195)
        })
    }

    private fun part(g: ChannelTwin.Grey, x0: Int, y0: Int, w: Int, h: Int, toW: Int, toH: Int) =
        ChannelTwin.Grey(toW, toH, IntArray(toW * toH) { i -> g.at[(y0 + (i / toW) * h / toH) * g.w + x0 + (i % toW) * w / toW] })

    @Test
    fun thePhotoItselfAgainIsKnown() {
        val photo = picture(480, 240, 3)
        val face = part(photo, 200, 0, 240, 240, 48, 48)
        // the banner is a low strip of the same photo, wider and larger
        val banner = part(photo, 0, 30, 480, 120, 192, 48)
        assertTrue(ChannelTwin.same(face, banner))
    }

    @Test
    fun anotherPictureIsNot() {
        val face = picture(48, 48, 3)
        for (seed in 10..16) assertFalse("$seed", ChannelTwin.same(face, picture(290, 48, seed)))
        // (one flat tone is like nothing)
        assertFalse(ChannelTwin.same(face, ChannelTwin.Grey(290, 48, IntArray(290 * 48) { 90 })))
    }
}
