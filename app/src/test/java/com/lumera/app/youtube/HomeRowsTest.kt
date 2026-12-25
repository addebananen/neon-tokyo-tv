package com.lumera.app.youtube

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeRowsTest {
    private fun v(id: String, pct: Int = 0, shorts: Boolean = false, title: String = id, kind: YtVideo.Kind = YtVideo.Kind.Video, playlist: String? = null) =
        YtVideo(id, title, "", "", null, null, 0, null, pct, false, false, shorts, kind, playlist, -1, null)

    private fun row(title: String, vararg items: YtVideo) = YtRow(title, items.toList(), null, 0)

    @Test
    fun shortsSitAFewRowsDownAndResumeFirst() {
        val feed = listOf(row("Rekommenderat", v("a")), row("Shorts", v("s1", shorts = true)), row("Mixar", v("b")), row("Nytt", v("c")), row("Mer", v("d")))
        val resume = row("Fortsätt titta", v("r", 40))
        val out = HomeRows.arrange(feed, HomeExtras(resume = resume))
        assertEquals(listOf("Fortsätt titta", "Rekommenderat", "Mixar", "Nytt", "Shorts", "Mer"), out.map { it.title })
    }

    @Test
    fun shortsFetchedApartWhenTheFeedHasNone() {
        val feed = listOf(row("A", v("a")), row("B", v("b")))
        val out = HomeRows.arrange(feed, HomeExtras(shorts = row("Shorts från YouTube", v("s", shorts = true))))
        assertEquals(listOf("A", "B", "Shorts"), out.map { it.title })
    }

    @Test
    fun aGrownRowStaysGrownWhileTheFeedLoads() {
        val grown = row("Mixar", v("a"), v("b"), v("c"))
        val fresh = listOf(row("Mixar", v("a")), row("Nytt", v("n")))
        val out = HomeRows.keepGrown(listOf(grown), fresh)
        assertEquals(3, out[0].items.size)
        assertEquals("Nytt", out[1].title)
        assertEquals(1, HomeRows.keepGrown(listOf(row("Mixar", v("x"), v("y"))), fresh)[0].items.size)
    }

    @Test
    fun cardLineNamesTheChannelOnce() {
        assertEquals("Taylor Swift • 2M views", HomeRows.cardLine("Taylor Swift", "Taylor Swift • @TaylorSwift • Taylor Swift • 2M views"))
        assertEquals("SVT • 203K views • 9 months ago", HomeRows.cardLine("SVT", "203K views • 9 months ago"))
        assertEquals("Riks", HomeRows.cardLine("", "Riks"))
        assertEquals("Shakira", HomeRows.cardLine("Shakira • @Shakira • Shakira", ""))
        assertEquals("Shakira" to "Dai Dai", CoverRules.query("Dai Dai", "Shakira • @Shakira • Shakira"))
    }

    @Test
    fun resumeKeepsOnlyStartedVideos() {
        val history = row("History", v("done", 99), v("half", 50), v("new", 0), v("start", 5))
        assertEquals(listOf("half", "start"), HomeRows.resume(history)!!.items.map { it.id })
        assertNull(HomeRows.resume(row("History", v("x", 0))))
    }

    /** Songs and minute-long clips are nothing to go on with, a long video is (gap critic, 25 Dec). */
    @Test
    fun songsStayOutOfContinueWatching() {
        if (!com.lumera.app.os.NeonOs.active) return
        fun long(id: String, title: String, ms: Long, kind: YtVideo.Kind = YtVideo.Kind.Video) = v(id, 50, title = title, kind = kind).copy(durationMs = ms)
        val history = row("History",
            long("song", "Mira Vale - Paper Lanterns (Official Video)", 220_000),
            long("clip", "A cat on a bus", 95_000),
            long("film", "Mira Vale - a day in the studio", 1_500_000),
            long("talk", "How bread rises", 700_000))
        assertEquals(listOf("film", "talk"), HomeRows.resume(history)!!.items.map { it.id })
    }

    @Test
    fun likedMusicIsFoundAmongPlaylists() {
        val lists = row("Playlists", v("PL1", title = "Roadtrip", kind = YtVideo.Kind.Playlist), v("LL", title = "Liked videos", kind = YtVideo.Kind.Playlist), v("LM", title = "Liked music", kind = YtVideo.Kind.Playlist))
        assertEquals("LM", HomeRows.liked(lists)!!.id)
        assertTrue(HomeRows.isShorts(row("x", v("1", shorts = true), v("2", shorts = true), v("3"))))
    }

    @Test
    fun songTitlesTurnIntoArtistAndTrack() {
        assertEquals("The Weeknd" to "Blinding Lights", CoverRules.query("The Weeknd - Blinding Lights (Official Video)", "TheWeekndVEVO"))
        assertEquals("Mariya Takeuchi" to "Plastic Love", CoverRules.query("Plastic Love", "Mariya Takeuchi - Topic"))
        assertEquals("Max Richter" to "On the Nature of Daylight", CoverRules.query("Max Richter - On the Nature of Daylight [Official Audio]", "Max Richter"))
        assertEquals("Shakira" to "Dai Dai", CoverRules.query("Shakira - Dai Dai ft. Burna Boy", "Shakira"))
    }

    @Test
    fun agesComeShort() {
        assertEquals("2y", HomeRows.shortAge("2 years ago"))
        assertEquals("5mo", HomeRows.shortAge("5 months ago"))
        assertEquals("1w", HomeRows.shortAge("1 week ago"))
        assertEquals("3h", HomeRows.shortAge("Streamed 3 hours ago"))
        assertEquals("12 min", HomeRows.shortAge("12 minutes ago"))
        assertEquals("1.8M views", HomeRows.shortAge("1.8M views"))
        assertEquals("Red Arcade", HomeRows.shortAge("Red Arcade"))
    }

    private fun liked(title: String, channel: String, ms: Long, shorts: Boolean = false, kind: YtVideo.Kind = YtVideo.Kind.Video) =
        YtVideo("v" + title.length, title, "", channel, null, null, ms, null, 0, false, false, shorts, kind, null, -1, null)

    @Test
    fun onlyLikedMusicGoesOnTheMusicTab() {
        // (songs: a Topic channel's, an official video, an artist's own "Artist - Song", a YouTube Music song)
        assertTrue(HomeRows.looksLikeMusic(liked("Paper Lanterns", "Mira Vale - Topic", 214_000)))
        assertTrue(HomeRows.looksLikeMusic(liked("Mira Vale - Paper Lanterns (Official Video)", "Some Label", 230_000)))
        assertTrue(HomeRows.looksLikeMusic(liked("Mira Vale - Paper Lanterns", "Mira Vale", 230_000)))
        assertTrue(HomeRows.looksLikeMusic(liked("Paper Lanterns", "Mira Vale", 0, kind = YtVideo.Kind.Music)))
        // (not songs: memes, pranks, Shorts, a short clip, a long talk, a plain video)
        assertTrue(!HomeRows.looksLikeMusic(liked("Tasty wrap recipe #memes", "Chef Ola", 130_000)))
        assertTrue(!HomeRows.looksLikeMusic(liked("Office prank gone wrong", "Ola Berg", 37_000)))
        assertTrue(!HomeRows.looksLikeMusic(liked("Mira Vale - Paper Lanterns", "Mira Vale", 40_000, shorts = true)))
        assertTrue(!HomeRows.looksLikeMusic(liked("Which piano sounds best?", "Key Corner", 509_000)))
        assertTrue(!HomeRows.looksLikeMusic(liked("Mira Vale - the long interview", "Mira Vale", 3_600_000)))
        // (talk about music: reacting, a Q&A on the artist's own channel, a lyrics compilation)
        assertTrue(!HomeRows.looksLikeMusic(liked("Reacting to Paper Lanterns (Official Video)", "Ola Berg", 600_000)))
        assertTrue(!HomeRows.looksLikeMusic(liked("Mira Vale - Q&A with fans", "Mira Vale", 500_000)))
        assertTrue(!HomeRows.looksLikeMusic(liked("Best lyrics compilation", "Mix Hub", 700_000)))
        // (but a song may be named with such a word: on the artist's VEVO or Topic channel it stays)
        assertTrue(HomeRows.looksLikeMusic(liked("Mira Vale - Chain Reaction (Official Video)", "MiraValeVEVO", 240_000)))
        assertTrue(HomeRows.looksLikeMusic(liked("How to Fall", "Ola Berg - Topic", 200_000)))
        assertTrue(HomeRows.looksLikeMusic(liked("Ola Berg - Review the Night", "Ola Berg", 230_000)))
        // (a Topic channel's short interlude is a song too; Japanese and Korean uploads in their own
        // forms are music, a motorbike called MV or a trip's "day 3" are not: function critic round 27)
        assertTrue(HomeRows.looksLikeMusic(liked("Interlude", "Mira Vale - Topic", 48_000)))
        assertTrue(HomeRows.looksLikeMusic(liked("\u3010MV\u3011Paper Lanterns", "Some Label", 230_000)))
        assertTrue(HomeRows.looksLikeMusic(liked("Mira Vale\u300CPaper Lanterns\u300D", "Mira Vale", 230_000)))
        assertTrue(HomeRows.looksLikeMusic(liked("Mira Vale / Paper Lanterns", "Mira Vale Official", 230_000)))
        assertTrue(HomeRows.looksLikeMusic(liked("Paper Lanterns MV", "Some Label", 230_000)))
        assertTrue(!HomeRows.looksLikeMusic(liked("MV Agusta ride on the coast", "Moto Ola", 600_000)))
        assertTrue(!HomeRows.looksLikeMusic(liked("Our trip / day 3", "Ola Berg", 600_000)))
        assertTrue(HomeRows.isMusicTitle("Liked music") && !HomeRows.isMusicTitle("Liked videos"))
    }
}
