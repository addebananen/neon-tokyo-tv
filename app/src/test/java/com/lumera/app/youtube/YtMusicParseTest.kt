package com.lumera.app.youtube

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class YtMusicParseTest {
    private fun load(name: String) = YtMusicParse.parse(javaClass.getResource("/ytmusic/$name")!!.readText())!!

    @Test
    fun homeShelvesAndItems() {
        val root = load("home.json")
        val shelves = YtMusicParse.shelves(root)
        assertEquals(listOf("Quick picks", "Albums for you"), shelves.map { it.title })
        val song = shelves[0].items.single()
        assertEquals("Bohemian Rhapsody", song.title)
        assertEquals("fJ9rUzIMcZQ", song.videoId)
        assertEquals(YtMusicParse.Type.Song, song.type)
        assertEquals("Queen", song.artist)
        assertEquals("UCiMhD4jzUqG-IgPzUmmytRQ", song.artistId)
        assertEquals("Queen • A Night at the Opera", song.subtitle)
        assertEquals("https://lh3.googleusercontent.com/abc=w544-h544-l90-rj", song.thumb)
        // an album, a playlist played as a list (its page is VL…); a mix (RD…) has no page and is left out
        val albums = shelves[1].items
        assertEquals(2, albums.size)
        assertEquals(YtMusicParse.Type.Album, albums[0].type)
        assertEquals("MPREb_plastic", albums[0].browseId)
        assertEquals("Mariya Takeuchi", albums[0].artist)
        assertEquals("Single • Mariya Takeuchi", albums[0].subtitle)
        assertEquals("VLRDCLAK5uy_mix", albums[1].browseId)
        assertEquals(YtMusicParse.Type.Playlist, albums[1].type)
        assertEquals("CTOKEN1", YtMusicParse.continuation(root))
    }

    @Test
    fun albumPage() {
        val page = YtMusicParse.page(load("album.json"))
        assertEquals("A Night at the Opera", page.title)
        assertEquals("Album • 1975", page.subtitle)
        assertEquals("Queen", page.artist)
        assertEquals("https://lh3.googleusercontent.com/opera=w544-h544", page.thumb)
        assertEquals("The fourth studio album by Queen.", page.description)
        val tracks = page.shelves.single().items
        assertEquals(listOf("vid00000001", "fJ9rUzIMcZQ"), tracks.map { it.videoId })
        assertEquals(listOf(1, 11), tracks.map { it.index })
        assertEquals(223_000L, tracks[0].durationMs)
        assertEquals(355_000L, tracks[1].durationMs)
        // (an album's songs carry no picture of their own)
        assertNull(tracks[0].thumb)
        assertEquals("", tracks[0].artist)
    }

    @Test
    fun searchShelves() {
        val shelves = YtMusicParse.shelves(load("search.json"))
        assertEquals(listOf("Top result", "Songs", "Albums"), shelves.map { it.title })
        val top = shelves[0].items.single()
        assertEquals(YtMusicParse.Type.Artist, top.type)
        assertEquals("UCiMhD4jzUqG-IgPzUmmytRQ", top.browseId)
        val song = shelves[1].items.single()
        assertEquals("HgzGwKwLmgM", song.videoId)
        assertEquals("Queen • Jazz", song.subtitle)
        assertEquals(210_000L, song.durationMs)
        assertEquals("Queen", song.artist)
        val album = shelves[2].items.single()
        assertEquals(YtMusicParse.Type.Album, album.type)
        assertEquals("MPREb_jazz", album.browseId)
        // (no link on the singer's name: the first plain name after the kind word)
        assertEquals("Queen", album.artist)
        assertNotNull(album.subtitle)
    }

    @Test
    fun looseSearchResultsGatheredByKind() {
        // YouTube Music's real answer for "queen" (CI, December 2026, trimmed): the top result's card,
        // then every result in a section of its own, kinds mixed
        val shelves = YtMusicParse.shelves(load("search-2026.json"))
        assertEquals(listOf("Top result", "Songs", "Videos", "Albums", "Artists", "Playlists"), shelves.map { it.title })
        assertEquals(4, shelves[0].items.size)
        assertEquals("UCEPMVbUzImPl4p8k4LkGevA", shelves[0].items[0].browseId)
        assertEquals("BSTsnWoslP4", shelves[0].items[1].videoId)
        val songs = shelves[1].items
        assertEquals("b72gdhV_rXM", songs[0].videoId)
        assertTrue(songs.all { it.type == YtMusicParse.Type.Song && it.videoId != null })
        assertTrue(shelves[2].items.any { it.videoId == "fJ9rUzIMcZQ" })
        assertEquals("MPREb", shelves[3].items[0].browseId!!.take(5))
        assertEquals("Queen", shelves[3].items[0].artist)
        // (podcast episodes and people's profiles are not music)
        val all = shelves.flatMap { it.items }
        assertTrue(all.none { it.videoId == "ue7VsUtsm9M" || it.title.startsWith("Queen the gbola") })
    }

    @Test
    fun timesAndPictures() {
        assertEquals(355_000L, YtMusicParse.msOf("5:55"))
        assertEquals(3_723_000L, YtMusicParse.msOf("1:02:03"))
        assertEquals("https://lh3.googleusercontent.com/x=w544-h544-l90", YtMusicParse.sharper("//lh3.googleusercontent.com/x=w60-h60-l90"))
        assertEquals("https://i.ytimg.com/vi/a/hqdefault.jpg", YtMusicParse.sharper("https://i.ytimg.com/vi/a/hqdefault.jpg"))
        assertTrue(YtMusicParse.text(null).isEmpty())
    }

    @Test
    fun radioSongsInOrderWithoutTheirVideos() {
        val root = load("radio.json")
        val songs = YtMusicParse.queue(root)
        // the seed, then a song in a wrapper (its music video, the counterpart, left out), then a video
        assertEquals(listOf("fJ9rUzIMcZQ", "a01QQZyl-_I", "djV11Xbc914"), songs.map { it.videoId })
        val under = songs[1]
        assertEquals("Under Pressure", under.title)
        assertEquals("Queen", under.artist)
        assertEquals("UCiMhD4jzUqG-IgPzUmmytRQ", under.artistId)
        assertEquals(YtMusicParse.Type.Song, under.type)
        assertEquals(248_000L, under.durationMs)
        assertEquals("Queen • Hot Space • 1981", under.subtitle)
        assertEquals("Hot Space \u00B7 1981", under.record)
        assertEquals("https://lh3.googleusercontent.com/x=w544-h544-l90-rj", under.thumb)
        val video = songs[2]
        assertEquals(YtMusicParse.Type.Video, video.type)
        assertEquals("a-ha", video.artist)
        assertEquals("RADIO2", YtMusicParse.radioContinuation(root))
    }

    @Test
    fun aMusicVideoPlaysAsItsRecordWhenSongsAreWanted() {
        fun panel(id: String, title: String, type: String) = """{"playlistPanelVideoRenderer":{"videoId":"$id","title":{"runs":[{"text":"$title"}]},
            "longBylineText":{"runs":[{"text":"Queen"}]},"lengthText":{"runs":[{"text":"4:08"}]},
            "navigationEndpoint":{"watchEndpoint":{"videoId":"$id","watchEndpointMusicSupportedConfigs":{"watchEndpointMusicConfig":{"musicVideoType":"$type"}}}}}}"""
        val json = """{"contents":[{"playlistPanelVideoWrapperRenderer":{"primaryRenderer":${panel("VIDEO1", "Under Pressure (Official Video)", "MUSIC_VIDEO_TYPE_OMV")},
            "counterpart":[{"counterpartRenderer":${panel("SONG1", "Under Pressure", "MUSIC_VIDEO_TYPE_ATV")}}]}}]}"""
        val root = YtMusicParse.parse(json)!!
        // as it was: the video
        assertEquals(listOf("VIDEO1"), YtMusicParse.queue(root).map { it.videoId })
        // songs wanted: its record, and which video it stands for
        val swapped = HashMap<String, String>()
        val songs = YtMusicParse.queue(root, preferSongs = true, swapped = swapped)
        assertEquals(listOf("SONG1"), songs.map { it.videoId })
        assertEquals(YtMusicParse.Type.Song, songs[0].type)
        assertEquals("VIDEO1", swapped["SONG1"])
    }

    @Test
    fun theRecordIsSaidOnceAfterTheArtist() {
        assertEquals("Harbour Days  \u00B7  1984", YtMusicParse.recordLine("Harbour Days \u00B7 1984", "Paper Lanterns"))
        assertEquals("Harbour Days", YtMusicParse.recordLine("Harbour Days", "Paper Lanterns"))
        // a record named as its song says nothing, nor does its year alone
        assertEquals(null, YtMusicParse.recordLine("Paper Lanterns (Deluxe) \u00B7 1984", "Paper Lanterns"))
        assertEquals(null, YtMusicParse.recordLine("Paper Lanterns", "Paper Lanterns"))
        assertEquals(null, YtMusicParse.recordLine(null, "Paper Lanterns"))
    }

    @Test
    fun pageContinuationIsTheListsOwn() {
        // a chip's reload key comes first in the answer; the list's own key is the one that goes on
        val root = YtMusicParse.parse("""{"header":{"chipCloudRenderer":{"chips":[{"reloadContinuationData":{"continuation":"CHIP"}}]}},
            "contents":{"sectionListRenderer":{"contents":[],"continuations":[{"nextContinuationData":{"continuation":"LIST2"}}]}}}""")!!
        assertEquals("LIST2", YtMusicParse.continuation(root))
    }

    @Test
    fun relatedTabOfASong() {
        // (the tabs of a real "next" answer, 2026-12-22: Up next, Lyrics MPLYt…, Related MPTRt…)
        assertEquals("MPTRt_wUbiMNbaE6O", YtMusicParse.relatedId(load("radio-tabs-2026.json")))
        assertEquals(null, YtMusicParse.relatedId(load("radio.json")))
    }

    @Test
    fun relatedPageShelves() {
        // (a real Related page of 2026-12-22, three items a shelf: songs you might also like,
        // playlists, other performances, similar artists, the artist's own; the "About" text is no shelf)
        val shelves = YtMusicParse.shelves(load("related-2026.json"))
        val titles = shelves.map { it.title }
        assertTrue(titles.toString(), titles.containsAll(listOf("You might also like", "Recommended playlists", "Similar artists")))
        val like = shelves.first { it.title == "You might also like" }
        assertTrue(like.items.isNotEmpty() && like.items.all { it.videoId != null && it.title.isNotBlank() })
        val artists = shelves.first { it.title == "Similar artists" }
        assertTrue(artists.items.all { it.type == YtMusicParse.Type.Artist && it.browseId?.startsWith("UC") == true })
        val lists = shelves.first { it.title == "Recommended playlists" }
        assertTrue(lists.items.all { it.browseId != null })
    }

    @Test
    fun homeMoodChipsWithoutPodcasts() {
        // (YouTube Music's signed-out home of 2026-12-22: Podcasts, Relax, Workout, Energize...)
        val moods = YtMusicParse.moods(load("home-moods-2026.json"))
        assertTrue(moods.size >= 8)
        assertEquals("Relax", moods.first().name)
        assertTrue(moods.none { it.name.equals("Podcasts", ignoreCase = true) })
        assertTrue(moods.all { it.params.isNotBlank() })
    }

    private fun song(id: String) = """{"musicResponsiveListItemRenderer":{"flexColumns":[
        {"musicResponsiveListItemFlexColumnRenderer":{"text":{"runs":[{"text":"Song $id","navigationEndpoint":{"watchEndpoint":{"videoId":"$id"}}}]}}},
        {"musicResponsiveListItemFlexColumnRenderer":{"text":{"runs":[{"text":"Artist"}]}}}],
        "playlistItemData":{"videoId":"$id"}}}"""

    @Test
    fun playlistSongsContinueInBothLayouts() {
        // (2024 on: the list's last entry is a continuationItemRenderer; its answer an appendContinuationItemsAction)
        val page = YtMusicParse.parse("""{"contents":{"twoColumnBrowseResultsRenderer":{"secondaryContents":{"sectionListRenderer":{
            "contents":[{"musicPlaylistShelfRenderer":{"contents":[${song("aaaaaaaaaaa")},
              {"continuationItemRenderer":{"continuationEndpoint":{"continuationCommand":{"token":"NEXT1","request":"CONTINUATION_REQUEST_TYPE_BROWSE"}}}}]}}],
            "continuations":[{"nextContinuationData":{"continuation":"PAGE_SHELVES"}}]}}}}}""")!!
        assertEquals("NEXT1", YtMusicParse.songsContinuation(page))
        val part = YtMusicParse.parse("""{"onResponseReceivedActions":[{"appendContinuationItemsAction":{"continuationItems":[
            ${song("bbbbbbbbbbb")}, ${song("ccccccccccc")}]}}]}""")!!
        assertEquals(listOf("bbbbbbbbbbb", "ccccccccccc"), YtMusicParse.continuationSongs(part).map { it.videoId })
        assertNull(YtMusicParse.songsContinuation(part))
        // (the older layout: the shelf's own continuations, answered in musicPlaylistShelfContinuation)
        val old = YtMusicParse.parse("""{"contents":{"musicPlaylistShelfRenderer":{"contents":[${song("aaaaaaaaaaa")}],
            "continuations":[{"nextContinuationData":{"continuation":"OLD1"}}]}}}""")!!
        assertEquals("OLD1", YtMusicParse.songsContinuation(old))
        val oldPart = YtMusicParse.parse("""{"continuationContents":{"musicPlaylistShelfContinuation":{"contents":[${song("ddddddddddd")}],
            "continuations":[{"nextContinuationData":{"continuation":"OLD2"}}]}}}""")!!
        assertEquals(listOf("ddddddddddd"), YtMusicParse.continuationSongs(oldPart).map { it.videoId })
        assertEquals("OLD2", YtMusicParse.songsContinuation(oldPart))
    }

    @Test
    fun albumAndPlaylistListsFromTheButtonsOfTheNewHeader() {
        // (the 2024 header keeps the play list and the radio in its buttons: CI's raw answers, run 493)
        val album = YtMusicParse.page(load("album-header-2026.json"))
        assertTrue(album.shuffleId!!.startsWith("OLAK5uy_"))
        assertEquals("RDAMPL" + album.shuffleId, album.radioId)
        val playlist = YtMusicParse.page(load("playlist-header-2026.json"))
        assertTrue(playlist.shuffleId!!.startsWith("PL"))
        assertEquals("RDAMPL" + playlist.shuffleId, playlist.radioId)
    }

    @Test
    fun artistListsFromTheWatchEndpointsOfTheNewHeader() {
        // (the 2026 artist header's buttons carry watchEndpoint with the list: CI's raw answer, run 517)
        val artist = YtMusicParse.page(load("artist-header-2026.json"))
        assertTrue(artist.shuffleId!!.startsWith("RDAO"))
        assertTrue(artist.radioId!!.startsWith("RDEM"))
    }

    /** An artist's subscribe button names the YouTube channel to follow, and the count under the name (function critic round 19). */
    @Test
    fun artistHeaderNamesItsChannelAndAudience() {
        val json = """{"header":{"musicImmersiveHeaderRenderer":{"title":{"runs":[{"text":"Someone"}]},
            "subscriptionButton":{"subscribeButtonRenderer":{"channelId":"UCaaaaaaaaaaaaaaaaaaaaaa","subscribed":false,
            "subscriberCountText":{"runs":[{"text":"7.69M"}]},"longSubscriberCountText":{"runs":[{"text":"7.69M subscribers"}]}}}}},
            "contents":{}}""".trimIndent()
        val page = YtMusicParse.page(YtMusicParse.parse(json)!!)
        assertEquals("UCaaaaaaaaaaaaaaaaaaaaaa", page.channelId)
        assertEquals("7.69M subscribers", page.audience)
        val short = YtMusicParse.page(YtMusicParse.parse(json.replace("\"longSubscriberCountText\":{\"runs\":[{\"text\":\"7.69M subscribers\"}]}", "\"x\":1"))!!)
        assertEquals("7.69M subscribers", short.audience)
    }

    @Test
    fun aChannelsBannerFromEitherHeader() {
        // (the web client's new page header: its image banner's widest source)
        val modern = """{"header":{"pageHeaderRenderer":{"content":{"pageHeaderViewModel":{"banner":{"imageBannerViewModel":{"image":{"sources":[
            {"url":"https://yt3.googleusercontent.com/b=w1060","width":1060,"height":175},{"url":"https://yt3.googleusercontent.com/b=w2560","width":2560,"height":424}]}}}}}}}}"""
        assertEquals("https://yt3.googleusercontent.com/b=w2560", YtMusicParse.bannerOf(YtMusicParse.parse(modern)!!))
        // (the older header: its TV banner first, a protocol-relative address made whole)
        val older = """{"header":{"c4TabbedHeaderRenderer":{"banner":{"thumbnails":[{"url":"//yt3.ggpht.com/web","width":1060}]},
            "tvBanner":{"thumbnails":[{"url":"//yt3.ggpht.com/tv=w320","width":320},{"url":"//yt3.ggpht.com/tv=w2120","width":2120}]}}}}"""
        assertEquals("https://yt3.ggpht.com/tv=w2120", YtMusicParse.bannerOf(YtMusicParse.parse(older)!!))
        assertNull(YtMusicParse.bannerOf(YtMusicParse.parse("""{"header":{"pageHeaderRenderer":{}}}""")!!))
    }

    @Test
    fun anArtistsWidePictureFromYouTubeMusic() {
        val page = """{"header":{"musicImmersiveHeaderRenderer":{"title":{"runs":[{"text":"Mira Vale"}]},
            "thumbnail":{"musicThumbnailRenderer":{"thumbnail":{"thumbnails":[
            {"url":"https://lh3.googleusercontent.com/a=w540-h225","width":540,"height":225},
            {"url":"https://lh3.googleusercontent.com/a=w2880-h1200","width":2880,"height":1200}]}}}}}}"""
        assertEquals("https://lh3.googleusercontent.com/a=w2880-h1200", YtMusicParse.immersiveBannerOf(YtMusicParse.parse(page)!!))
        // (an album's or a plain channel's header has no wide picture)
        assertNull(YtMusicParse.immersiveBannerOf(YtMusicParse.parse("""{"header":{"musicVisualHeaderRenderer":{"thumbnail":{"thumbnails":[{"url":"x","width":9}]}}}}""")!!))
    }

    @Test
    fun anArtistsPageHasTheirWidePictureAndAnAlbumsHasNone() {
        fun header(name: String, pictures: String) = YtMusicParse.page(YtMusicParse.parse("""{"header":{"$name":{"title":{"runs":[{"text":"Mira Vale"}]},
            "thumbnail":{"musicThumbnailRenderer":{"thumbnail":{"thumbnails":[$pictures]}}}}}}""")!!)
        val wide = header("musicImmersiveHeaderRenderer", """{"url":"https://lh3.googleusercontent.com/a=w540-h225-p-l90-rj","width":540,"height":225},
            {"url":"//lh3.googleusercontent.com/a=w2880-h1200-p-l90-rj","width":2880,"height":1200}""")
        // (asked for at a TV page's width, whole: not the strip that cuts heads off)
        assertEquals("https://lh3.googleusercontent.com/a=w1440-l90-rj", wide.banner)
        assertNull(header("musicResponsiveHeaderRenderer", """{"url":"https://lh3.googleusercontent.com/b=w544-h544-l90-rj","width":544,"height":544}""").banner)
        assertNull(YtMusicParse.page(YtMusicParse.parse("{}")!!).banner)
    }
}
