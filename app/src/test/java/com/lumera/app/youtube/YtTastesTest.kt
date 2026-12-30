package com.lumera.app.youtube

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** "Who do you like?": three of them make the mix, and one can be taken back before that. */
class YtTastesTest {
    private val asked = YtTastes.Asked(emptyList())

    @Test
    fun theThirdBeginsTheMix() {
        val two = YtTastes.choosing(YtTastes.choosing(asked, "UCa"), "UCb")
        assertEquals(listOf("UCa", "UCb"), two.chosen)
        assertFalse(two.making)
        assertTrue(YtTastes.choosing(two, "UCc").making)
    }

    @Test
    fun oneChosenIsTakenBackWithAnotherPress() {
        val one = YtTastes.choosing(asked, "UCa")
        assertEquals(emptyList<String>(), YtTastes.choosing(one, "UCa").chosen)
        assertFalse(YtTastes.choosing(YtTastes.choosing(YtTastes.choosing(one, "UCb"), "UCa"), "UCc").making)
    }
}
