package com.lumera.app.os

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SentLinkTest {

    @Test
    fun youtubeLinksOfEveryShapeGiveTheVideo() {
        val v = SentLink.YouTube("dQw4w9WgXcQ")
        assertEquals(v, SentLink.of("https://www.youtube.com/watch?v=dQw4w9WgXcQ"))
        assertEquals(v, SentLink.of("https://youtube.com/watch?feature=share&v=dQw4w9WgXcQ&t=42s"))
        assertEquals(v, SentLink.of("https://m.youtube.com/watch?v=dQw4w9WgXcQ"))
        assertEquals(v, SentLink.of("https://youtu.be/dQw4w9WgXcQ?si=abcDEF123"))
        assertEquals(v, SentLink.of("https://www.youtube.com/shorts/dQw4w9WgXcQ"))
        assertEquals(v, SentLink.of("https://www.youtube.com/live/dQw4w9WgXcQ?si=x"))
        assertEquals(v, SentLink.of("https://www.youtube-nocookie.com/embed/dQw4w9WgXcQ"))
    }

    @Test
    fun aLinkWithWordsRoundItIsFound() {
        assertEquals(SentLink.YouTube("dQw4w9WgXcQ"), SentLink.of("Kolla den här! https://youtu.be/dQw4w9WgXcQ."))
    }

    @Test
    fun youtubeMusicPlaysAsMusic() {
        assertEquals(SentLink.YouTubeMusic("dQw4w9WgXcQ"), SentLink.of("https://music.youtube.com/watch?v=dQw4w9WgXcQ&list=RDAMVM"))
    }

    @Test
    fun spotifyLinksAreKeptForSpotify() {
        assertEquals(SentLink.Spotify("https://open.spotify.com/track/4uLU6hMCjMI75M1A2tKUQC"), SentLink.of("https://open.spotify.com/track/4uLU6hMCjMI75M1A2tKUQC?si=1a2b"))
        assertEquals(SentLink.Spotify("https://open.spotify.com/album/1ATL5GLyefJaxhQzSPVrLX"), SentLink.of("https://open.spotify.com/intl-sv/album/1ATL5GLyefJaxhQzSPVrLX"))
        assertEquals(SentLink.Spotify("spotify:playlist:37i9dQZF1DXcBWIGoYBM5M"), SentLink.of("spotify:playlist:37i9dQZF1DXcBWIGoYBM5M"))
    }

    @Test
    fun wordsAndOtherLinksAreNoLink() {
        assertNull(SentLink.of("city pop"))
        assertNull(SentLink.of("open YouTube"))
        assertNull(SentLink.of("https://www.youtube.com/@channel"))
        assertNull(SentLink.of("https://example.com/watch?v=dQw4w9WgXcQ"))
        assertNull(SentLink.of("https://www.imdb.com/title/tt0111161/"))
    }
}
