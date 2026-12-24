package com.lumera.app.youtube.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class TitleWordsTest {
    @Test
    fun aLetterSpacedWordIsHeldWhole() {
        assertEquals("K\u00A0Y\u00A0O\u00A0T\u00A0O  1\u00A09\u00A08\u00A00 - city", holdSpacedLetters("K Y O T O  1 9 8 0 - city"))
        assertEquals("\uFF2B\u00A0\uFF39\u00A0\uFF2F", holdSpacedLetters("\uFF2B \uFF39 \uFF2F"))
    }

    @Test
    fun ordinaryWordsAreLeftAlone() {
        assertEquals("Take a walk", holdSpacedLetters("Take a walk"))
        assertEquals("A to B", holdSpacedLetters("A to B"))
        assertEquals("no spaces", holdSpacedLetters("no spaces"))
    }

    @Test
    fun fullwidthDigitsAreJoined() {
        val held = cjkKeepWords("\uFF11\uFF19\uFF18\uFF10")
        assertEquals("\uFF11\u2060\uFF19\u2060\uFF18\u2060\uFF10", held)
        assertFalse(held.contains(' '))
    }

    @Test
    fun aLiveTitleLosesItsOwnDotAndLive() {
        assertEquals("GOOSE GOOSE DUCK", liveTitle("\uD83D\uDD34LIVE | GOOSE GOOSE DUCK"))
        assertEquals("Robbing BANK", liveTitle("\uD83D\uDD34Robbing BANK"))
        assertEquals("Lively Jazz", liveTitle("Lively Jazz"))
        assertEquals("LIVE", liveTitle("LIVE"))
        assertEquals("City walk", liveTitle("[LIVE] City walk"))
    }
}
