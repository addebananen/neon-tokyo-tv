package com.lumera.app.youtube

import com.lumera.app.youtube.ui.balancedLine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

// (made-up lines only, never a real song's or film's words)
class SubtitleBalanceTest {
    @Test
    fun aLineThatFitsStaysWhole() {
        assertEquals("Paper lanterns over the bay", balancedLine("Paper lanterns over the bay", 40))
    }

    @Test
    fun aLongLineBreaksNearItsMiddle() {
        val b = balancedLine("Ola Berg kept the paper lanterns in a box under the stairs all winter", 40)
        val (a, c) = b.split('\n')
        assertTrue("two lines: $b", b.count { it == '\n' } == 1)
        assertTrue("even lines: '$a' / '$c'", kotlin.math.abs(a.length - c.length) <= 8)
    }

    @Test
    fun aBreakNearTheMiddleGoesAfterACommaOrBeforeAnAnd() {
        assertEquals(
            "Mira walked down to the harbour,\nand the lanterns were already lit",
            balancedLine("Mira walked down to the harbour, and the lanterns were already lit", 40)
        )
        assertEquals(
            "Vi gick ner till hamnen\noch lyktorna var redan tända i kvällen",
            balancedLine("Vi gick ner till hamnen och lyktorna var redan tända i kvällen", 40)
        )
    }

    @Test
    fun aLineNeverEndsOnItsArticle() {
        val b = balancedLine("we waited by the old station for the night train to come home", 40)
        val first = b.substringBefore('\n')
        assertFalse("no 'the' or 'for' at the line's end: $b", first.endsWith(" the") || first.endsWith(" for"))
        assertEquals(1, b.count { it == '\n' })
    }

    @Test
    fun linesAsSentAreKept() {
        val t = "The tide came in slowly that night\nand nobody saw it"
        assertEquals(t, balancedLine(t, 30))
    }

    @Test
    fun pastTwoLinesItMakesThreeEvenOnes() {
        val t = "alpha bravo charlie delta echo foxtrot golf hotel india juliet kilo lima"
        val b = balancedLine(t, 30)
        val lines = b.split('\n')
        assertEquals("three lines: $b", 3, lines.size)
        assertTrue("each fits: $b", lines.all { it.length <= 30 })
        assertTrue("even lines: $b", lines.maxOf { it.length } - lines.minOf { it.length } <= 10)
    }

    @Test
    fun threeLinesBreakAtTheFullStop() {
        val b = balancedLine("The river ran past the mill. Nobody in the village had seen it so high before", 34)
        assertTrue("first line ends the sentence: $b", b.substringBefore('\n').endsWith("mill."))
        assertTrue("each fits: $b", b.split('\n').all { it.length <= 34 })
    }

    @Test
    fun tooLongForThreeLinesIsLeftToTheView() {
        val t = "a ".repeat(60).trim()
        assertEquals(t, balancedLine(t, 30))
    }

    @Test
    fun aCaptionNeverLeavesALineToTheView() {
        val fits = { s: String -> s.length <= 30 }
        // as sent while each line fits; broken anew, evenly, when one doesn't
        assertEquals("Paper lanterns\nover the bay", com.lumera.app.youtube.ui.captionLines("Paper lanterns\nover the bay", fits))
        val b = com.lumera.app.youtube.ui.captionLines("Mira walked all the way down to the harbour\nand back", fits)
        assertTrue("each fits: $b", b.split('\n').all { it.length <= 30 })
        assertEquals("Mira walked all the way down to the harbour and back", b.replace('\n', ' '))
        // past three lines too, and two people's lines stay apart
        val long = "alpha bravo charlie delta ".repeat(6).trim()
        assertTrue(com.lumera.app.youtube.ui.captionLines(long, fits).split('\n').all { it.length <= 30 })
        val talk = com.lumera.app.youtube.ui.captionLines("- Did the ferry leave already this evening?\n- Yes", fits)
        assertTrue("the answer on its own line: $talk", talk.endsWith("\n- Yes"))
    }

    @Test
    fun oneLongWordIsLeftAlone() {
        val t = "x".repeat(50)
        assertEquals(t, balancedLine(t, 30))
    }
}
