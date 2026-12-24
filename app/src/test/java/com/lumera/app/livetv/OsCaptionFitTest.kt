package com.lumera.app.livetv

import org.junit.Assert.assertEquals
import org.junit.Test

class OsCaptionFitTest {
    private fun upTo(n: Int): (String) -> Boolean = { it.length <= n }

    @Test
    fun wholeWhenItFits() =
        assertEquals("Hockey Live  \u00B7  SHL: Luleå – Frölunda", osCaptionFit("Hockey Live", "SHL: Luleå – Frölunda", upTo(60)))

    @Test
    fun cutAtAWholeWordNeverOnTheDash() =
        assertEquals("Hockey Live  \u00B7  SHL: Luleå\u2026", osCaptionFit("Hockey Live", "SHL: Luleå – Frölunda", upTo(30)))

    @Test
    fun theChannelAloneRatherThanTwoLetters() =
        assertEquals("Hockey Live", osCaptionFit("Hockey Live", "SHL: Luleå – Frölunda", upTo(20)))

    @Test
    fun noProgrammeTheChannel() = assertEquals("Neon One", osCaptionFit("Neon One", null, upTo(5)))
}
