package com.lumera.app.launcher

import org.junit.Assert.assertTrue
import org.junit.Test

class MeterBarsTest {
    @Test
    fun theMiddleBarStandsClearOfTheOthersAtEveryMoment() {
        var t = 0f
        while (t < 120f) {
            val (a, b, c) = MeterBars.levels(t).toList()
            assertTrue("bars inside the meter at $t", listOf(a, b, c).all { it in 0.15f..1f })
            assertTrue("middle tallest at $t: $a $b $c", b - maxOf(a, c) >= 0.19f)
            t += 0.013f
        }
    }
}
