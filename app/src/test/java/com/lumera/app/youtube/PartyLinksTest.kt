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
    fun aListsPageGivesItsSongs() {
        val page = "<html><script id=\"__NEXT_DATA__\" type=\"application/json\">{\"props\":{\"pageProps\":{\"state\":{\"data\":{\"entity\":{\"type\":\"playlist\",\"name\":\"Harbour Days\"," +
            "\"trackList\":[{\"uri\":\"spotify:track:1\",\"title\":\"Paper Lanterns\",\"subtitle\":\"Mira Vale,\u00A0Ola Berg\",\"duration\":201000}," +
            "{\"uri\":\"spotify:episode:2\",\"title\":\"A talk\",\"subtitle\":\"Somebody\",\"duration\":1}," +
            "{\"uri\":\"spotify:track:3\",\"title\":\"Long Way Round\",\"subtitle\":\"Ola Berg\"}]}}}}}}</script></html>"
        val (name, songs) = PartyLinks.songs(page)!!
        assertEquals("Harbour Days", name)
        assertEquals(listOf(PartyLinks.Track("Paper Lanterns", "Mira Vale", 201_000L), PartyLinks.Track("Long Way Round", "Ola Berg", 0L)), songs)
        assertNull(PartyLinks.songs("<html><title>Something else</title></html>"))
        assertNull(PartyLinks.songs("<script id=\"__NEXT_DATA__\">{\"props\":[1,2</script>"))
        assertEquals("https://open.spotify.com/embed/playlist/0123456789abcdefABCDEF", PartyLinks.embed("playlist" to "0123456789abcdefABCDEF").toString())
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
