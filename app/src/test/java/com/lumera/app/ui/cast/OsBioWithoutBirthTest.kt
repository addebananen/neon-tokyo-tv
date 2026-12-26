package com.lumera.app.ui.cast

import org.junit.Assert.assertEquals
import org.junit.Test

class OsBioWithoutBirthTest {
    @Test
    fun theBirthDateLeavesTheFirstSentence() {
        assertEquals(
            "Timothée Hal Chalamet is an American actor.",
            osBioWithoutBirth("Timothée Hal Chalamet (born December 27, 1995) is an American actor.")
        )
        assertEquals(
            "Zendaya is an American actress.",
            osBioWithoutBirth("Zendaya (/ˈzɛndeɪə/; born September 1, 1996) is an American actress.")
        )
        assertEquals("No date here (or there).", osBioWithoutBirth("No date here (or there)."))
    }
}
