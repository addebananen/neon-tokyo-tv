package com.lumera.app.youtube

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** What a guest's link may have the TV open: Spotify's own addresses and no others (function critic round 46). */
class PartyLinksTest {
    @Test
    fun onlySpotifysOwnAddressesAreOpened() {
        assertEquals("https://open.spotify.com/track/0123456789abcdefABCDEF", PartyLinks.spotify("Listen: https://open.spotify.com/track/0123456789abcdefABCDEF")!!.toString())
        assertEquals("https://spotify.link/abc", PartyLinks.spotify("http://spotify.link/abc")!!.toString())
        assertEquals("https://spoti.fi/abc", PartyLinks.spotify("spoti.fi/abc")!!.toString())
        // the home network, a look-alike, a name in front, another port
        assertNull(PartyLinks.spotify("http://192.168.1.1/?open.spotify.com"))
        assertNull(PartyLinks.spotify("https://open.spotify.com.example.org/track/1"))
        assertNull(PartyLinks.spotify("https://open.spotify.com@example.org/track/1"))
        assertNull(PartyLinks.spotify("https://me@open.spotify.com/track/1"))
        assertNull(PartyLinks.spotify("https://open.spotify.com:8443/track/1"))
        assertNull(PartyLinks.spotify("https://example.org/open.spotify.com/track/1"))
        assertNull(PartyLinks.spotify("just words"))
    }

    @Test
    fun anAddressSaysWhatItNames() {
        fun named(s: String) = PartyLinks.named(PartyLinks.spotify(s)!!)
        assertEquals("track" to "0123456789abcdefABCDEF", named("https://open.spotify.com/intl-sv/track/0123456789abcdefABCDEF?si=1"))
        assertEquals("album" to "0123456789abcdefABCDEF", named("https://open.spotify.com/album/0123456789abcdefABCDEF"))
        assertNull(named("https://open.spotify.com/"))
        assertNull(named("https://spotify.link/abcdefgh"))
    }
}
