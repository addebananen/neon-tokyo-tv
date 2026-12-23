package com.lumera.app.os

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SentLinkTest {

    @Test
    fun youtubeLinksOfEveryShapeGiveTheVideo() {
        val v = SentLink.YouTube("dQw4w9WgXcQ")
        assertEquals(v, SentLink.of("https://www.youtube.com/watch?v=dQw4w9WgXcQ"))
        assertEquals(v.copy(startS = 42), SentLink.of("https://youtube.com/watch?feature=share&v=dQw4w9WgXcQ&t=42s"))
        assertEquals(v, SentLink.of("https://m.youtube.com/watch?v=dQw4w9WgXcQ"))
        assertEquals(v, SentLink.of("https://youtu.be/dQw4w9WgXcQ?si=abcDEF123"))
        assertEquals(v, SentLink.of("https://www.youtube.com/shorts/dQw4w9WgXcQ"))
        assertEquals(v, SentLink.of("https://www.youtube.com/live/dQw4w9WgXcQ?si=x"))
        assertEquals(v, SentLink.of("https://www.youtube-nocookie.com/embed/dQw4w9WgXcQ"))
    }

    @Test
    fun aLinksStartTimeIsKept() {
        assertEquals(95, (SentLink.of("https://youtu.be/dQw4w9WgXcQ?t=95") as SentLink.YouTube).startS)
        assertEquals(95, (SentLink.of("https://www.youtube.com/watch?v=dQw4w9WgXcQ&t=1m35s") as SentLink.YouTube).startS)
        assertEquals(3723, (SentLink.of("https://www.youtube.com/watch?v=dQw4w9WgXcQ&t=1h2m3s") as SentLink.YouTube).startS)
        assertEquals(30, (SentLink.of("https://www.youtube.com/embed/dQw4w9WgXcQ?start=30") as SentLink.YouTube).startS)
        assertEquals(12, (SentLink.of("https://www.youtube.com/watch?v=dQw4w9WgXcQ#t=12") as SentLink.YouTube).startS)
        assertEquals(0, (SentLink.of("https://www.youtube.com/watch?v=dQw4w9WgXcQ&t=soon") as SentLink.YouTube).startS)
        assertEquals(0, SentLink.seconds(null))
        assertEquals(24 * 3600, SentLink.seconds("99h"))
    }

    @Test
    fun aVideoInAPlaylistPlaysOnInIt() {
        val v = SentLink.of("https://www.youtube.com/watch?v=dQw4w9WgXcQ&list=PLx0sYbCqOb8TBPRdmBHs5Iftvv9TPboYG&index=3") as SentLink.YouTube
        assertEquals("PLx0sYbCqOb8TBPRdmBHs5Iftvv9TPboYG", v.list)
        assertEquals(2, v.index)
        // (a list id that isn't one is dropped, the video still plays)
        assertEquals(null, (SentLink.of("https://youtu.be/dQw4w9WgXcQ?list=x") as SentLink.YouTube).list)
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
        assertNull(SentLink.of("https://www.youtube.com/results?search_query=city+pop"))
        // (another site's ?v= is no YouTube video: a page of its own)
        assertEquals(SentLink.Web("https://example.com/watch?v=dQw4w9WgXcQ", "example.com"), SentLink.of("https://example.com/watch?v=dQw4w9WgXcQ"))
        assertNull(SentLink.of("https://www.imdb.com/name/nm0000151/"))
        assertNull(SentLink.of("https://www.imdb.com/title/abc/"))
    }

    @Test
    fun filmLinksOpenTheTitle() {
        val shawshank = SentLink.Film("tt0111161", null)
        assertEquals(shawshank, SentLink.of("https://www.imdb.com/title/tt0111161/"))
        assertEquals(shawshank, SentLink.of("https://m.imdb.com/title/tt0111161/?ref_=ext_shr_lnk"))
        assertEquals(shawshank, SentLink.of("Kolla: https://imdb.com/title/tt0111161"))
        assertEquals(SentLink.Film("tt0903747", "series"), SentLink.of("https://web.stremio.com/#/detail/series/tt0903747"))
        assertEquals(SentLink.Film("tt0111161", "movie"), SentLink.of("stremio:///detail/movie/tt0111161"))
        assertEquals(SentLink.Film("tt0903747", "series"), SentLink.of("stremio:///detail/series/tt0903747/tt0903747%3A1%3A1"))
    }

    @Test
    fun `a video file or stream plays in the box's own player`() {
        assertEquals(SentLink.Media("https://cdn.example.org/films/night.mp4"), SentLink.of("https://cdn.example.org/films/night.mp4"))
        assertEquals(SentLink.Media("https://live.example.org/hls/master.m3u8?token=1"), SentLink.of("Watch: https://live.example.org/hls/master.m3u8?token=1"))
        assertEquals(SentLink.Media("http://192.168.1.20:8080/Clip.MKV"), SentLink.of("http://192.168.1.20:8080/Clip.MKV"))
    }

    @Test
    fun `any other page is a page, with its host`() {
        assertEquals(SentLink.Web("https://www.netflix.com/title/80057281", "netflix.com"), SentLink.of("https://www.netflix.com/title/80057281"))
        assertEquals(SentLink.Web("https://www.svtplay.se/video/abc/rapport", "svtplay.se"), SentLink.of("Kolla https://www.svtplay.se/video/abc/rapport."))
        // (a known site's link that the box can't place stays words to search for)
        assertNull(SentLink.of("https://open.spotify.com/user/someone"))
        assertNull(SentLink.of("https://localhost/x"))
    }

    @Test
    fun `a playlist on its own and a channel by id or by handle`() {
        assertEquals(SentLink.YouTubePlaylist("PLrAXtmErZgOeiKm4sgNOknGvNjby9efdf"), SentLink.of("https://www.youtube.com/playlist?list=PLrAXtmErZgOeiKm4sgNOknGvNjby9efdf&si=abc"))
        assertEquals(SentLink.YouTubeChannel("UCBR8-60-B28hp2BmDPdntcQ", null), SentLink.of("https://www.youtube.com/channel/UCBR8-60-B28hp2BmDPdntcQ"))
        assertEquals(SentLink.YouTubeChannel(null, "@LinusTechTips"), SentLink.of("Check https://youtube.com/@LinusTechTips?si=x"))
        assertEquals(SentLink.YouTubeChannel(null, "@mkbhd"), SentLink.of("https://m.youtube.com/@mkbhd/videos"))
        assertEquals(SentLink.YouTubeChannel(null, "c/SomeName"), SentLink.of("https://www.youtube.com/c/SomeName"))
        // (a watch link with a list is still the video, played on in its list)
        assertTrue(SentLink.of("https://www.youtube.com/watch?v=dQw4w9WgXcQ&list=PLrAXtmErZgOeiKm4sgNOknGvNjby9efdf") is SentLink.YouTube)
        assertNull(SentLink.of("https://www.youtube.com/playlist?list=x"))
        assertNull(SentLink.of("https://www.youtube.com/channel/notanid"))
        assertNull(SentLink.of("https://www.youtube.com/feed/subscriptions"))
    }
}
