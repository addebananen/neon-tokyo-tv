package com.lumera.app.os

import org.junit.Assert.assertEquals
import org.junit.Test

/** The names on the Games tab's PC row, as read from the streaming apps' shortcut labels. */
class OsShortcutsTest {
    @Test
    fun moonlightsLabelSplitsIntoGameAndPc() {
        assertEquals("Cyberpunk 2077" to "Gaming PC", OsShortcuts.split("Cyberpunk 2077 (Gaming PC)"))
        assertEquals("Desktop" to "DESKTOP-4F2A", OsShortcuts.split("Desktop (DESKTOP-4F2A)"))
    }

    @Test
    fun aLabelWithoutAPcStaysWhole() {
        assertEquals("Gaming PC" to null, OsShortcuts.split("Gaming PC"))
        assertEquals("Steam Big Picture" to null, OsShortcuts.split("  Steam Big Picture "))
        // (brackets inside a name, not at its end, are the name's own)
        assertEquals("Halo (2003) Remaster" to null, OsShortcuts.split("Halo (2003) Remaster"))
    }

    @Test
    fun onlyTheLastBracketsNameThePc() {
        assertEquals("Ys (I & II)" to "Gaming PC", OsShortcuts.split("Ys (I & II) (Gaming PC)"))
    }
}
