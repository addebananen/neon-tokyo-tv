package com.lumera.app.overlay

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OwnDigitsTest {
    @Test fun `the digits are a screen's own only while it is in front and wants them`() {
        var film = false
        val player = { film }
        val live = { true }
        assertFalse(OwnDigits.wanted)
        OwnDigits.take(player)
        // (a trailer, or a film whose length isn't known yet)
        assertFalse(OwnDigits.wanted)
        film = true
        assertTrue(OwnDigits.wanted)
        // one of two screens gone leaves the other's
        OwnDigits.take(live)
        OwnDigits.let(player)
        assertTrue(OwnDigits.wanted)
        OwnDigits.let(live)
        assertFalse(OwnDigits.wanted)
    }
}
