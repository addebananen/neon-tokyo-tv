package com.lumera.app.youtube

import com.lumera.app.youtube.ui.balancedLine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SubtitleBalanceTest {
    @Test
    fun aLineThatFitsStaysWhole() {
        assertEquals("Never gonna give you up", balancedLine("Never gonna give you up", 40))
    }

    @Test
    fun aLongLineBreaksNearItsMiddle() {
        val b = balancedLine("We're no strangers to love, you know the rules and so do I", 40)
        val (a, c) = b.split('\n')
        assertTrue("two lines: $b", b.count { it == '\n' } == 1)
        assertTrue("even lines: '$a' / '$c'", kotlin.math.abs(a.length - c.length) <= 8)
    }

    @Test
    fun linesAsSentAreKept() {
        val t = "I just wanna tell you how I'm feeling\ngotta make you"
        assertEquals(t, balancedLine(t, 30))
    }

    @Test
    fun tooLongForTwoLinesIsLeftToTheView() {
        val t = "a ".repeat(60).trim()
        assertEquals(t, balancedLine(t, 30))
    }

    @Test
    fun oneLongWordIsLeftAlone() {
        val t = "x".repeat(50)
        assertEquals(t, balancedLine(t, 30))
    }
}
