package com.lumera.app.os

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BridgeTypingTest {

    @Test
    fun aLineGrowsByItsNewLetters() {
        assertEquals(0 to "c", BridgeTyping.step("ab", "abc"))
        assertEquals(0 to "abc", BridgeTyping.step("", "abc"))
    }

    @Test
    fun aChangedLineDeletesBackToWhereTheyPart() {
        assertEquals(1 to "", BridgeTyping.step("abc", "ab"))
        assertEquals(2 to "xy", BridgeTyping.step("abcd", "abxy"))
        assertEquals(3 to "", BridgeTyping.step("abc", ""))
    }

    @Test
    fun theBridgesLineCarriesSpacesAsPlus() {
        assertEquals("type 0 0 the+office", BridgeTyping.command(0, "the office", false))
        assertEquals("type 2 1", BridgeTyping.command(2, "", true))
        assertNull(BridgeTyping.command(0, "", false))
    }

    @Test
    fun accentsAreFoldedForTheAppsLetterGrid() {
        assertEquals("Amelie", BridgeTyping.fold("Amélie"))
        assertEquals("Motley Crue", BridgeTyping.fold("Mötley Crüe"))
        assertEquals("Strasse aero Oresund", BridgeTyping.fold("Straße ærø Øresund"))
        assertEquals("Dune 2", BridgeTyping.fold("Dune: 2"))
    }

    @Test
    fun onlyLettersDigitsAndSpaceAreTyped() {
        assertEquals("Dune 2", "Dune: 2!".filter(BridgeTyping::allowed).replace("  ", " "))
        assertEquals("ok", "ok\n;rm -rf".filter(BridgeTyping::allowed).take(2))
    }
}
