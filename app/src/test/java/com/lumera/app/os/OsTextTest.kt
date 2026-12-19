package com.lumera.app.os

import org.junit.Assert.assertEquals
import org.junit.Test

/** The OS's prose never leaves one short word alone on its last line. */
class OsTextTest {

    @Test
    fun theLastTwoWordsOfALongLineStayTogether() {
        assertEquals(
            "The time zone the clock, the sky card and Deep Blue\u2019s light\u00A0follow",
            "The time zone the clock, the sky card and Deep Blue\u2019s light follow".noWidow()
        )
    }

    @Test
    fun shortLinesAndLongLastWordsAreLeftAlone() {
        assertEquals("Reduce motion on", "Reduce motion on".noWidow())
        assertEquals("Neon Tokyo OS", "Neon Tokyo OS".noWidow())
        assertEquals(
            "Each one dresses all of it, everything included-and-more-besides",
            "Each one dresses all of it, everything included-and-more-besides".noWidow()
        )
        assertEquals("", "".noWidow())
    }
}
