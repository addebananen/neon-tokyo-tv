package com.lumera.app.youtube

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser

/**
 * Neon Tokyo OS: YouTube Music's own pages (music.youtube.com's web client) read into plain
 * shelves and items. Pure Kotlin over Gson, so it is tested on the JVM.
 *
 * YouTube moves its renderers around between versions, so nothing here walks a fixed path from
 * the top: the reader looks through the whole answer for the shelves it knows
 * (musicCarouselShelfRenderer, musicShelfRenderer, musicPlaylistShelfRenderer, gridRenderer,
 * musicCardShelfRenderer) and, inside each, for the items it knows (musicTwoRowItemRenderer,
 * musicResponsiveListItemRenderer), in the order they come.
 */
object YtMusicParse {

    enum class Type { Song, Video, Album, Playlist, Artist, Other }

    data class Item(
        val title: String,
        /** The line under the title as YouTube words it ("Queen • A Night at the Opera"). */
        val subtitle: String,
        val thumb: String?,
        val videoId: String?,
        val browseId: String?,
        val type: Type,
        /** Who sings it, and their page, when the item names them. */
        val artist: String,
        val artistId: String?,
        val durationMs: Long,
        /** The song's place on its album (1, 2, …), 0 when not given. */
        val index: Int = 0,
        /** The album the song is on, where the item links it (its MPRE… page). */
        val albumId: String? = null,
        /** ... and its name, with its year where the item says it ("Harbour Days · 1984"). */
        val record: String? = null
    )

    /** A shelf; [moreId] is the page its title or "See all" leads to (an artist's every song), if any. */
    data class Shelf(val title: String, val items: List<Item>, val moreId: String? = null, val moreParams: String? = null)

    data class Page(
        val title: String,
        val subtitle: String,
        /** The second line of an album's header: who made it. */
        val artist: String,
        val thumb: String?,
        val description: String,
        val shelves: List<Shelf>,
        /** The key for the next part of a long page (home, a long playlist), or null. */
        val continuation: String?,
        /** The page of the album's or playlist's artist, where the header links it. */
        val artistId: String? = null,
        /** An artist's header: the list its Shuffle plays and the list its Radio plays (watch playlist ids). */
        val shuffleId: String? = null,
        val radioId: String? = null,
        /** An artist's header: their YouTube channel (its subscribe button's), and how many follow or hear them. */
        val channelId: String? = null,
        val audience: String = "",
        /** An artist's header: their wide picture, large enough for a TV (null: none sent, or a square one). */
        val banner: String? = null
    )

    private val SHELVES = setOf(
        "musicCarouselShelfRenderer", "musicShelfRenderer", "musicPlaylistShelfRenderer",
        "gridRenderer", "musicCardShelfRenderer", "musicImmersiveCarouselShelfRenderer",
        // (a continuation of a shelf comes in a renderer of its own name)
        "musicShelfContinuation", "musicPlaylistShelfContinuation", "gridContinuation"
    )
    private val HEADERS = listOf(
        "musicResponsiveHeaderRenderer", "musicImmersiveHeaderRenderer", "musicVisualHeaderRenderer",
        "musicDetailHeaderRenderer", "musicHeaderRenderer"
    )
    private val TIME = Regex("""^(\d{1,2}:)?\d{1,2}:\d{2}$""")
    private val TYPE_WORDS = mapOf(
        "song" to Type.Song, "video" to Type.Video, "album" to Type.Album, "single" to Type.Album, "ep" to Type.Album,
        "playlist" to Type.Playlist, "artist" to Type.Artist
    )

    fun parse(text: String): JsonElement? = runCatching {
        @Suppress("DEPRECATION")
        JsonParser().parse(text)
    }.getOrNull()

    /** A whole page: its header (album, playlist, artist) and its shelves in order. */
    fun page(root: JsonElement): Page {
        val header = findFirst(root) { key, _ -> key in HEADERS }
        val shelves = shelves(root)
        var title = ""
        var subtitle = ""
        var artist = ""
        var thumb: String? = null
        var description = ""
        var artistId: String? = null
        var shuffleId: String? = null
        var radioId: String? = null
        var channelId: String? = null
        var audience = ""
        var banner: String? = null
        if (header != null) {
            banner = wideOf(header["thumbnail"])
            title = text(header["title"])
            subtitle = text(header["subtitle"]).ifBlank { text(header["secondSubtitle"]) }
            artist = text(header["straplineTextOne"])
            artistId = artistOf(runs(header["straplineTextOne"])).second ?: artistOf(runs(header["subtitle"])).second
            // (an artist's 2026 header, musicImmersiveHeaderRenderer, sends a watchEndpoint with the
            // list in it, RDAO… to shuffle and RDEM… the mix, not a watchPlaylistEndpoint: without it
            // the artist's Radio began from their first song; function critic round 10)
            fun listIn(button: String) = header.obj(button)?.let { b ->
                findFirst(b) { key, _ -> key == "watchPlaylistEndpoint" }?.str("playlistId")
                    ?: findFirst(b) { key, _ -> key == "watchEndpoint" }?.str("playlistId")
            }
            shuffleId = listIn("playButton")
            radioId = listIn("startRadioButton")
            // (an artist's subscribe button names the YouTube channel their videos are on, not the
            // music page's own id; following the page's id never lit Follow on their videos, and
            // the count was never shown: function critic round 19)
            findFirst(header) { key, _ -> key == "subscribeButtonRenderer" }?.let { b ->
                channelId = b.str("channelId")?.takeIf { it.startsWith("UC") }
                val subs = text(b["longSubscriberCountText"]).ifBlank { text(b["subscriberCountText"]) }
                if (subs.isNotBlank()) audience = if (subs.any { it.isLetter() && it != 'K' && it != 'M' && it != 'B' }) subs else "$subs subscribers"
            }
            text(header["monthlyListenerCount"]).takeIf { it.isNotBlank() }?.let { audience = it }
            // (an album's or playlist's header of the 2024 layout, musicResponsiveHeaderRenderer, has
            // neither: its lists ride in its buttons, the play button's and the menu's; the radio is
            // the one named RDAMPL…. Without them an album could not be saved and its Radio began
            // from the first song: function critic round 9)
            header.arr("buttons")?.let { buttons ->
                val lists = mutableListOf<String>()
                walk(buttons) { key, value ->
                    if (key == "watchPlaylistEndpoint" && value.isJsonObject) value.asJsonObject.str("playlistId")?.let { lists += it }
                    true
                }
                if (shuffleId == null) shuffleId = lists.firstOrNull { !it.startsWith("RD") }
                if (radioId == null) radioId = lists.firstOrNull { it.startsWith("RDAMPL") }
            }
            thumb = biggestThumb(header["thumbnail"] ?: header["foregroundThumbnail"] ?: header)
            description = text(header["description"]).ifBlank {
                findFirst(header) { key, _ -> key == "musicDescriptionShelfRenderer" }?.let { text(it["description"]) }.orEmpty()
            }
        }
        // A page whose header sits apart (the 2024 playlist layout keeps it in a tab of its own)
        if (title.isBlank()) {
            findFirst(root) { key, _ -> key == "musicDescriptionShelfRenderer" }?.let { description = description.ifBlank { text(it["description"]) } }
        }
        return Page(title, subtitle, artist, thumb, description, shelves, continuation(root), artistId, shuffleId, radioId, channelId, audience, banner)
    }

    /**
     * Every shelf on the page, in order; empty ones left out. A search (since late 2026) answers
     * with each result in a section of its own and no shelves: those loose results are gathered
     * into Songs, Videos, Albums, Artists and Playlists (YouTube Music's own order), where the
     * first of them stood (episodes, podcasts and people's profiles are left out of music).
     */
    /** The "next" answer's Related tab: the browse id of the song's related page (MPTRt…), or null. */
    fun relatedId(root: JsonElement): String? {
        var found: String? = null
        walk(root) { key, value ->
            if (found != null) return@walk false
            if (key == "browseId" && value.isJsonPrimitive && value.asString.startsWith("MPTRt")) { found = value.asString; return@walk false }
            true
        }
        return found
    }

    fun shelves(root: JsonElement): List<Shelf> {
        val out = mutableListOf<Shelf>()
        val loose = mutableListOf<Item>()
        var looseAt = -1
        walk(root) { key, value ->
            if (key == "itemSectionRenderer" && value.isJsonObject) {
                val bare = value.asJsonObject.arr("contents")?.filter { it.obj()?.has("musicResponsiveListItemRenderer") == true }.orEmpty()
                if (bare.isEmpty()) return@walk true
                if (looseAt < 0) looseAt = out.size
                loose += bare.mapNotNull { item(it) }
                return@walk false
            }
            if (key !in SHELVES || !value.isJsonObject) return@walk true
            val shelf = value.asJsonObject
            val title = shelfTitle(key, shelf)
            val items = when (key) {
                "musicCardShelfRenderer" -> listOfNotNull(cardItem(shelf)) + (shelf.arr("contents")?.mapNotNull { item(it) }.orEmpty())
                "gridRenderer", "gridContinuation" -> shelf.arr("items")?.mapNotNull { item(it) }.orEmpty()
                else -> shelf.arr("contents")?.mapNotNull { item(it) }.orEmpty()
            }
            if (items.isNotEmpty()) out += Shelf(title, items, moreOf(shelf), moreParamsOf(shelf))
            false
        }
        if (loose.isNotEmpty()) {
            val kinds = loose.filter { it.type != Type.Other }.groupBy { it.type }
            out.addAll(looseAt.coerceIn(0, out.size), KIND_TITLES.mapNotNull { (type, title) -> kinds[type]?.let { Shelf(title, it) } })
        }
        return out
    }

    private val KIND_TITLES = mapOf(
        Type.Song to "Songs", Type.Video to "Videos", Type.Album to "Albums", Type.Artist to "Artists", Type.Playlist to "Playlists"
    )
    /** Results that aren't music: a podcast's episode, a podcast, a person's own channel. */
    private val NOT_MUSIC = setOf("episode", "podcast", "profile")

    /** The params of the page [moreOf] leads to (an artist's discography: albums or singles), if any. */
    private fun moreParamsOf(shelf: JsonObject): String? {
        val title = shelf["title"] ?: shelf.obj("header")?.let { h -> findFirst(h) { _, o -> o.has("title") }?.get("title") }
        runs(title).firstNotNullOfOrNull { it.second?.obj("browseEndpoint")?.takeIf { e -> e.str("browseId") != null } }?.let { return it.str("params") }
        return shelf.obj("bottomEndpoint")?.obj("browseEndpoint")?.str("params")
    }

    /** Where a shelf's title (or its "See all" at the foot) leads: a page's browse id, or null. */
    private fun moreOf(shelf: JsonObject): String? {
        val title = shelf["title"] ?: shelf.obj("header")?.let { h -> findFirst(h) { _, o -> o.has("title") }?.get("title") }
        runs(title).firstNotNullOfOrNull { it.second?.obj("browseEndpoint")?.str("browseId") }?.let { return it }
        return shelf.obj("bottomEndpoint")?.obj("browseEndpoint")?.str("browseId")
    }

    private fun shelfTitle(key: String, shelf: JsonObject): String {
        if (key == "musicCardShelfRenderer") return text(shelf.obj("header")?.obj("musicCardShelfHeaderBasicRenderer")?.get("title")).ifBlank { "Top result" }
        val header = shelf["header"]
        if (header != null) {
            val found = findFirst(header) { _, o -> o.has("title") }
            if (found != null) text(found["title"]).takeIf { it.isNotBlank() }?.let { return it }
        }
        return text(shelf["title"])
    }

    /** One item, of either kind of row YouTube Music draws; null for anything else. */
    fun item(el: JsonElement): Item? {
        if (!el.isJsonObject) return null
        val o = el.asJsonObject
        o.obj("musicTwoRowItemRenderer")?.let { return twoRow(it) }
        o.obj("musicResponsiveListItemRenderer")?.let { return listItem(it) }
        return null
    }

    private fun twoRow(r: JsonObject): Item? {
        val title = text(r["title"])
        val runs = runs(r["subtitle"])
        val nav = r.obj("navigationEndpoint")
        val (videoId, browseId, pageType) = target(nav)
        val type = typeOf(pageType, videoId, nav, runs.firstOrNull()?.first)
        if (title.isBlank() || (videoId == null && browseId == null)) return null
        val (artist, artistId) = artistOf(runs)
        return Item(title, runs.joinToString("") { it.first }.trim(), biggestThumb(r["thumbnailRenderer"]), videoId, browseId, type, artist, artistId, 0)
    }

    private fun listItem(r: JsonObject): Item? {
        val columns = r.arr("flexColumns")?.mapNotNull { c ->
            c.obj()?.obj("musicResponsiveListItemFlexColumnRenderer")?.get("text")
        }.orEmpty()
        val title = columns.firstOrNull()?.let { text(it) }.orEmpty()
        val rest = columns.drop(1).flatMap { runs(it) }
        // a song's own id: in its playlist data, else behind its play button or its title
        var videoId = r.obj("playlistItemData")?.str("videoId")
        if (videoId == null) {
            val play = findFirst(r["overlay"] ?: JsonObject()) { key, _ -> key == "watchEndpoint" }
            videoId = play?.str("videoId")
        }
        if (videoId == null) videoId = columns.firstOrNull()?.let { col -> findFirst(col) { key, _ -> key == "watchEndpoint" }?.str("videoId") }
        val nav = r.obj("navigationEndpoint")
        val (navVideo, browseId, pageType) = target(nav)
        if (videoId == null) videoId = navVideo
        val fixed = r.arr("fixedColumns")?.firstOrNull()?.obj()?.obj("musicResponsiveListItemFixedColumnRenderer")?.get("text")?.let { text(it) }.orEmpty()
        // (search rows put the time last on the second line: "Song • Queen • A Night at the Opera • 5:55")
        val time = fixed.takeIf { TIME.matches(it.trim()) } ?: rest.map { it.first.trim() }.lastOrNull { TIME.matches(it) }
        // (each column its own part: an artist's top songs give the artist, the plays and the album
        // in columns of their own, which ran together as "Queen2.7B playsA Night At The Opera")
        val words = columns.drop(1).map { c -> runs(c).joinToString("") { it.first }.trim() }.filter { it.isNotEmpty() }.joinToString(" \u2022 ")
        val type = typeOf(pageType, videoId, nav ?: findFirst(r) { key, _ -> key == "watchEndpoint" }?.let { JsonObject().apply { add("watchEndpoint", it) } }, rest.firstOrNull()?.first)
        if (title.isBlank() || (videoId == null && browseId == null)) return null
        val (artist, artistId) = artistOf(rest)
        val index = text(r.obj("index")).trim().toIntOrNull() ?: 0
        return Item(title, cleanSubtitle(words, time), biggestThumb(r["thumbnail"]), videoId, browseId, type, artist, artistId, time?.let { msOf(it) } ?: 0L, index,
            albumId = if (videoId != null) albumOf(rest) else null, record = if (videoId != null) recordOf(rest) else null)
    }

    /** The top result of a search: a card of its own shape. */
    private fun cardItem(r: JsonObject): Item? {
        val title = text(r["title"])
        val runs = runs(r["subtitle"])
        val nav = runs(r["title"]).firstNotNullOfOrNull { it.second } ?: r.obj("onTap") ?: findFirst(r["buttons"] ?: JsonObject()) { key, _ -> key == "watchEndpoint" }?.let { JsonObject().apply { add("watchEndpoint", it) } }
        val (videoId, browseId, pageType) = target(nav)
        if (title.isBlank() || (videoId == null && browseId == null)) return null
        val (artist, artistId) = artistOf(runs)
        val time = runs.map { it.first.trim() }.lastOrNull { TIME.matches(it) }
        return Item(title, cleanSubtitle(runs.joinToString("") { it.first }.trim(), time), biggestThumb(r["thumbnail"]), videoId, browseId,
            typeOf(pageType, videoId, nav, runs.firstOrNull()?.first), artist, artistId, time?.let { msOf(it) } ?: 0L)
    }

    /** What an item leads to: a song or video to play, or a page (album, artist, playlist) and its kind. */
    private fun target(nav: JsonObject?): Triple<String?, String?, String?> {
        nav ?: return Triple(null, null, null)
        nav.obj("watchEndpoint")?.let { w -> return Triple(w.str("videoId"), null, null) }
        nav.obj("browseEndpoint")?.let { b ->
            val type = b.obj("browseEndpointContextSupportedConfigs")?.obj("browseEndpointContextMusicConfig")?.str("pageType")
            return Triple(null, b.str("browseId"), type)
        }
        // a playlist opened by playing it (moods, charts): its page is the same list as "VL…" (a mix,
        // RD…, is made as it plays and has no page; YouTube Music's own lists, RDCLAK…, do)
        nav.obj("watchPlaylistEndpoint")?.str("playlistId")?.takeUnless { it.startsWith("RD") && !it.startsWith("RDCLAK") }?.let { return Triple(null, "VL$it", "MUSIC_PAGE_TYPE_PLAYLIST") }
        return Triple(null, null, null)
    }

    private fun typeOf(pageType: String?, videoId: String?, nav: JsonObject?, firstWord: String?): Type {
        if (firstWord?.trim()?.lowercase() in NOT_MUSIC) return Type.Other
        when (pageType) {
            "MUSIC_PAGE_TYPE_ALBUM", "MUSIC_PAGE_TYPE_AUDIOBOOK" -> return Type.Album
            "MUSIC_PAGE_TYPE_PLAYLIST" -> return Type.Playlist
            "MUSIC_PAGE_TYPE_ARTIST", "MUSIC_PAGE_TYPE_USER_CHANNEL", "MUSIC_PAGE_TYPE_LIBRARY_ARTIST" -> return Type.Artist
        }
        if (videoId != null) {
            val kind = nav?.obj("watchEndpoint")?.obj("watchEndpointMusicSupportedConfigs")?.obj("watchEndpointMusicConfig")?.str("musicVideoType")
            return when (kind) {
                "MUSIC_VIDEO_TYPE_ATV" -> Type.Song
                "MUSIC_VIDEO_TYPE_OMV", "MUSIC_VIDEO_TYPE_UGC", "MUSIC_VIDEO_TYPE_OFFICIAL_SOURCE_MUSIC" -> Type.Video
                "MUSIC_VIDEO_TYPE_PODCAST_EPISODE" -> Type.Other
                else -> TYPE_WORDS[firstWord?.trim()?.lowercase()] ?: Type.Song
            }
        }
        return TYPE_WORDS[firstWord?.trim()?.lowercase()] ?: Type.Other
    }

    /** The first run that leads to an artist's page, else the first plain name after a type word. */
    private fun artistOf(runs: List<Pair<String, JsonObject?>>): Pair<String, String?> {
        // (Neon Tokyo OS: two or more artists linked one after another, "A & B" or "A, B": learnt as
        // a duet led by A, so the same names written as one channel elsewhere count as A's; a band
        // with "&" in its name is one link and stays whole; function critic round 40)
        val linked = runs.mapIndexedNotNull { i, (t, nav) ->
            val b = nav?.obj("browseEndpoint") ?: return@mapIndexedNotNull null
            val type = b.obj("browseEndpointContextSupportedConfigs")?.obj("browseEndpointContextMusicConfig")?.str("pageType")
            if (type == "MUSIC_PAGE_TYPE_ARTIST" || type == "MUSIC_PAGE_TYPE_USER_CHANNEL") Triple(i, t.trim(), b.str("browseId")) else null
        }
        if (linked.size >= 2) {
            val between = runs.subList(linked.first().first, linked.last().first + 1).joinToString("") { it.first }
            if (between.length <= 120 && '\u2022' !in between) MusicListens.learnDuet(between, linked.first().second)
        }
        linked.firstOrNull()?.let { return it.second to it.third }
        val words = runs.map { it.first.trim() }.filter { it.isNotEmpty() && it != "•" && it != "&" && it != "," }
        val name = words.firstOrNull { it.lowercase() !in TYPE_WORDS && !TIME.matches(it) && !it.matches(Regex("""^\d{4}$""")) && !it.endsWith(" views") && !it.endsWith(" plays") }
        return (name ?: "") to null
    }

    /** The first run that leads to an album's page (a song's "… • A Night at the Opera • …"). */
    private fun albumOf(runs: List<Pair<String, JsonObject?>>): String? = runs.firstNotNullOfOrNull { (_, nav) ->
        val b = nav?.obj("browseEndpoint") ?: return@firstNotNullOfOrNull null
        val type = b.obj("browseEndpointContextSupportedConfigs")?.obj("browseEndpointContextMusicConfig")?.str("pageType")
        b.str("browseId")?.takeIf { type == "MUSIC_PAGE_TYPE_ALBUM" }
    }

    /** The album's name as its run says it, and the year standing after it. */
    private fun recordOf(runs: List<Pair<String, JsonObject?>>): String? {
        val at = runs.indexOfFirst { albumOf(listOf(it)) != null }
        if (at < 0) {
            // (a radio's song whose album has no page: "Mira Vale • Harbour Days • 1984")
            val parts = runs.joinToString("") { it.first }.split(" \u2022 ").map { it.trim() }.filter { it.isNotEmpty() }
            return if (parts.size >= 3 && YEAR.matches(parts.last())) "${parts[parts.size - 2]} \u00B7 ${parts.last()}" else null
        }
        val name = runs[at].first.trim().takeIf { it.isNotEmpty() } ?: return null
        val year = runs.drop(at + 1).firstNotNullOfOrNull { r -> r.first.trim().takeIf { YEAR.matches(it) } }
        return if (year == null) name else "$name \u00B7 $year"
    }
    private val YEAR = Regex("(?:19|20)\\d{2}")

    /** [record] as Now Playing says it after the artist: nothing twice where the record is named as its song. */
    fun recordLine(record: String?, title: String, yearAlone: Boolean = false): String? {
        val r = record?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val name = r.substringBeforeLast(" \u00B7 ", r)
        val year = r.substringAfterLast(" \u00B7 ", "").takeIf { YEAR.matches(it) }
        // (a record named as its song says nothing, and its year alone is as often a new pressing's
        // as the song's: function critic round 46)
        fun bare(s: String) = s.lowercase().replace(Regex("\\(.*?\\)|\\[.*?]"), "").filter { it.isLetterOrDigit() }
        return if (bare(name) == bare(title)) year.takeIf { yearAlone } else if (year != null) "$name  \u00B7  $year" else r
    }

    /** "Song • Queen • A Night at the Opera • 5:55" → "Queen • A Night at the Opera": the time shows on its own. */
    private fun cleanSubtitle(words: String, time: String?): String {
        var parts = words.split(" • ").map { it.trim() }.filter { it.isNotEmpty() }
        if (parts.size > 1 && parts.first().lowercase() == "song") parts = parts.drop(1)
        if (time != null && parts.lastOrNull() == time.trim()) parts = parts.dropLast(1)
        return parts.joinToString(" • ")
    }

    /**
     * The songs of a radio or a queue (the "next" answer's playlist panel), in order. A song's
     * wrapper may carry its music video as a counterpart: that one is the same song, left out.
     */
    /** [videos]: each song's own video as YouTube Music pairs them ("" for a song with none). */
    fun queue(root: JsonElement, preferSongs: Boolean = false, swapped: MutableMap<String, String>? = null, videos: MutableMap<String, String>? = null): List<Item> {
        val out = mutableListOf<Item>()
        walk(root) { key, value ->
            when {
                key == "counterpart" -> false
                // (Neon Tokyo OS: [preferSongs], a music video whose song is beside it as its
                // counterpart plays as that song, the record, as YouTube Music's Song mode does:
                // function critic round 21 found a radio of official videos, their intros skipped
                // as "non-music", covers guessed and lyrics timed to the record)
                preferSongs && key == "playlistPanelVideoWrapperRenderer" && value.isJsonObject -> {
                    val w = value.asJsonObject
                    val primary = w.obj("primaryRenderer")?.obj("playlistPanelVideoRenderer")?.let { panelItem(it) }
                    val song = w.arr("counterpart")?.firstNotNullOfOrNull { c -> c.obj()?.obj("counterpartRenderer")?.obj("playlistPanelVideoRenderer")?.let { panelItem(it) } }
                        ?.takeIf { it.type == Type.Song }
                    if (videos != null) {
                        val other = w.arr("counterpart")?.firstNotNullOfOrNull { c -> c.obj()?.obj("counterpartRenderer")?.obj("playlistPanelVideoRenderer")?.let { panelItem(it) } }?.takeIf { it.type != Type.Song }
                        val (record, video) = if (primary?.type == Type.Song) primary to other else song to primary
                        record?.videoId?.let { id -> videos[id] = video?.videoId.orEmpty() }
                    }
                    if (primary != null && primary.type != Type.Song && song != null) {
                        out += song.copy(albumId = song.albumId ?: primary.albumId, record = song.record ?: primary.record)
                        if (song.videoId != null && primary.videoId != null) swapped?.put(song.videoId, primary.videoId)
                    } else primary?.let { out += it }
                    false
                }
                key == "playlistPanelVideoRenderer" && value.isJsonObject -> {
                    panelItem(value.asJsonObject)?.let { out += it; if (it.type == Type.Song && it.videoId != null) videos?.putIfAbsent(it.videoId, "") }
                    false
                }
                else -> true
            }
        }
        return out.distinctBy { it.videoId }
    }

    /** The key for a radio's next songs, where YouTube gives one. */
    fun radioContinuation(root: JsonElement): String? =
        findFirst(root) { key, _ -> key == "nextRadioContinuationData" }?.str("continuation")
            ?: findFirst(root) { key, _ -> key == "playlistPanelRenderer" || key == "playlistPanelContinuation" }?.let { p ->
                findFirst(p.arr("continuations") ?: JsonArray()) { key, _ -> key == "nextContinuationData" }?.str("continuation")
            }

    private fun panelItem(r: JsonObject): Item? {
        val nav = r.obj("navigationEndpoint")
        val videoId = r.str("videoId") ?: nav?.obj("watchEndpoint")?.str("videoId") ?: return null
        val title = text(r["title"])
        if (title.isBlank()) return null
        // "Queen • A Night at the Opera • 1975" (a video: "Queen • 1.2B views")
        val runs = runs(r["longBylineText"]).ifEmpty { runs(r["shortBylineText"]) }
        val (artist, artistId) = artistOf(runs)
        val time = text(r["lengthText"]).trim().takeIf { TIME.matches(it) }
        return Item(title, cleanSubtitle(runs.joinToString("") { it.first }.trim(), time), biggestThumb(r["thumbnail"]), videoId, null,
            typeOf(null, videoId, nav, null), artist.ifBlank { text(r["shortBylineText"]).trim() }, artistId, time?.let { msOf(it) } ?: 0L,
            albumId = albumOf(runs), record = recordOf(runs))
    }

    /**
     * Neon Tokyo OS: a playlist's songs list past its first hundred: the key of the list's next
     * part (the song shelf's own, never the page's further shelves), from a page or from a part.
     */
    fun songsContinuation(root: JsonElement): String? {
        val list = findFirst(root) { key, _ -> key == "musicPlaylistShelfRenderer" || key == "musicPlaylistShelfContinuation" || key == "appendContinuationItemsAction" }
            ?: return null
        list.arr("continuations")?.let { c -> findFirst(c) { key, _ -> key == "nextContinuationData" }?.str("continuation") }?.let { return it }
        val items = list.arr("contents") ?: list.arr("continuationItems") ?: return null
        return items.lastOrNull()?.obj()?.obj("continuationItemRenderer")?.let { findFirst(it) { key, _ -> key == "continuationCommand" }?.str("token") }
    }

    /** Neon Tokyo OS: the songs of a playlist's next part ([songsContinuation]'s answer). */
    fun continuationSongs(root: JsonElement): List<Item> {
        val list = findFirst(root) { key, _ -> key == "musicPlaylistShelfContinuation" || key == "appendContinuationItemsAction" } ?: return emptyList()
        return (list.arr("contents") ?: list.arr("continuationItems"))?.mapNotNull { item(it) }?.filter { it.videoId != null }.orEmpty()
    }

    /** The key for the page's next part, where YouTube gives one. */
    fun continuation(root: JsonElement): String? {
        // (the page's own list first: a shelf or a chip may carry a key of its own that only reloads itself)
        findFirst(root) { key, _ -> key == "sectionListRenderer" || key == "sectionListContinuation" }?.let { list ->
            list.arr("continuations")?.let { c -> findFirst(c) { key, _ -> key == "nextContinuationData" }?.str("continuation") }?.let { return it }
            list.arr("contents")?.lastOrNull()?.let { last -> findFirst(last) { key, _ -> key == "continuationCommand" }?.str("token") }?.let { return it }
        }
        val found = findFirst(root) { key, _ -> key == "nextContinuationData" || key == "reloadContinuationData" }
        if (found != null) return found.str("continuation")
        // (newer pages: a continuation item at the end of a list)
        return findFirst(root) { key, _ -> key == "continuationCommand" }?.str("token")
    }

    /** A mood of YouTube Music's home ("Relax", "Workout"): its name and the home's params for it. */
    data class Mood(val name: String, val params: String)

    /**
     * The home's mood chips, in YouTube Music's order (the chip cloud over its shelves); Podcasts,
     * a kind of page the TV has nowhere to show, is left out.
     */
    fun moods(root: JsonElement): List<Mood> {
        val out = mutableListOf<Mood>()
        walk(root) { key, value ->
            if (key == "chipCloudChipRenderer" && value.isJsonObject) {
                val chip = value.asJsonObject
                val name = text(chip.get("text")).trim()
                val browse = chip.obj("navigationEndpoint")?.obj("browseEndpoint")
                val params = browse?.str("params")
                if (name.isNotEmpty() && params != null && browse.str("browseId") == "FEmusic_home" && !name.equals("Podcasts", ignoreCase = true)) out += Mood(name, params)
                false
            } else true
        }
        return out.distinctBy { it.name }
    }

    // ── JSON helpers ─────────────────────────────────────────────────────────────────

    /** The words of a text object: its runs joined, or its simple text. */
    /** The visitor id YouTube gave this answer (responseContext.visitorData), or null. */
    fun visitorOf(root: JsonElement): String? =
        root.obj()?.obj("responseContext")?.str("visitorData")?.takeIf { it.isNotBlank() }

    fun text(el: JsonElement?): String {
        val o = el?.obj() ?: return ""
        o.str("simpleText")?.let { return it }
        return o.arr("runs")?.joinToString("") { it.obj()?.str("text").orEmpty() }.orEmpty()
    }

    private fun runs(el: JsonElement?): List<Pair<String, JsonObject?>> =
        el?.obj()?.arr("runs")?.mapNotNull { r -> r.obj()?.let { it.str("text").orEmpty() to it.obj("navigationEndpoint") } }.orEmpty()

    /** The largest picture under [el] (YouTube lists them small to large), made big enough for a TV. */
    fun biggestThumb(el: JsonElement?): String? {
        el ?: return null
        var best: String? = null
        var bestW = -1
        walk(el) { key, value ->
            if (key == "thumbnails" && value.isJsonArray) {
                for (t in value.asJsonArray) {
                    val o = t.obj() ?: continue
                    val url = o.str("url") ?: continue
                    val w = o.get("width")?.takeIf { it.isJsonPrimitive }?.asInt ?: 0
                    if (best == null || w >= bestW) { best = url; bestW = w }
                }
                false
            } else true
        }
        return best?.let { sharper(it) }
    }

    /**
     * Neon Tokyo OS: an artist's wide picture on YouTube Music, its immersive header's, for the
     * channel page's banner when YouTube's own answer has none (run 665's had no banner at all).
     * The widest one, at its own size.
     */
    fun immersiveBannerOf(root: JsonElement): String? {
        val header = findFirst(root) { key, _ -> key == "musicImmersiveHeaderRenderer" } ?: return null
        return widest(header.get("thumbnail"))?.first?.takeIf { it.isNotBlank() }?.let { if (it.startsWith("//")) "https:$it" else it }
    }

    /**
     * Neon Tokyo OS: a header's wide picture across a TV's page: the widest sent, asked for 1,440 px
     * wide where Google's picture link takes a size, and in the picture's own shape: YouTube Music's
     * strip of it, 2.4 to 1, cuts heads off at the top (looks critic round 45). Null for a picture that isn't wide (an album's
     * sleeve, an artist with a square one).
     */
    internal fun wideOf(pictures: JsonElement?): String? {
        val (url, w, h) = widest(pictures) ?: return null
        if (url.isBlank() || h <= 0 || w < h * 1.5f) return null
        val u = if (url.startsWith("//")) "https:$url" else url
        return if (u.contains("googleusercontent.com") || u.contains("ggpht.com")) u.replace(Regex("""=w\d+-h\d+(-p)?(?=-|$)"""), "=w1440") else u
    }

    /** The widest of [pictures], and its width and height as told. */
    private fun widest(pictures: JsonElement?): Triple<String, Int, Int>? {
        var best: Triple<String, Int, Int>? = null
        walk(pictures ?: return null) { key, value ->
            if (key == "thumbnails" && value.isJsonArray) {
                for (t in value.asJsonArray) {
                    val o = t.obj() ?: continue
                    val url = o.str("url") ?: continue
                    fun side(name: String) = o.get(name)?.takeIf { it.isJsonPrimitive }?.asInt ?: 0
                    val w = side("width")
                    if (w >= (best?.second ?: -1)) best = Triple(url, w, side("height"))
                }
                false
            } else true
        }
        return best
    }

    /** Google's picture links carry their size ("=w120-h120-…"): asked again at 544, a TV card's size. */
    fun sharper(url: String): String {
        val u = if (url.startsWith("//")) "https:$url" else url
        return if (u.contains("googleusercontent.com") || u.contains("ggpht.com")) u.replace(Regex("""=w\d+-h\d+"""), "=w544-h544") else u
    }

    fun msOf(time: String): Long {
        val parts = time.trim().split(':').mapNotNull { it.toLongOrNull() }
        if (parts.isEmpty()) return 0
        return parts.fold(0L) { acc, p -> acc * 60 + p } * 1000
    }

    /** Depth-first over every object field; [visit] returns false to keep out of that value. */
    private fun walk(el: JsonElement, visit: (String, JsonElement) -> Boolean) {
        when {
            el.isJsonObject -> for ((k, v) in el.asJsonObject.entrySet()) { if (visit(k, v)) walk(v, visit) }
            el.isJsonArray -> for (v in el.asJsonArray) walk(v, visit)
        }
    }

    /**
     * Neon Tokyo OS: a YouTube channel page's banner from the web client's browse answer: the new
     * page header's image banner, else the older header's TV banner or banner; the widest picture.
     */
    fun bannerOf(root: JsonElement): String? {
        // (the header first; else anywhere in the answer, where a page header moved)
        val header = root.obj()?.obj("header") ?: root.obj() ?: return null
        val widest = { a: JsonArray? -> a?.mapNotNull { it.obj() }?.maxByOrNull { o -> o.get("width")?.takeIf { it.isJsonPrimitive }?.asInt ?: 0 }?.str("url") }
        val url = widest(findFirst(header) { key, _ -> key == "imageBannerViewModel" }?.obj("image")?.arr("sources"))
            ?: widest(findFirst(header) { key, _ -> key == "tvBanner" }?.arr("thumbnails"))
            ?: widest(findFirst(header) { key, _ -> key == "banner" }?.arr("thumbnails"))
            ?: widest(findFirst(root) { key, _ -> key == "imageBannerViewModel" }?.obj("image")?.arr("sources"))
        return url?.takeIf { it.isNotBlank() }?.let { if (it.startsWith("//")) "https:$it" else it }
    }

    /**
     * Neon Tokyo OS: a channel page's own round picture from YouTube's web answer: the page
     * header's avatar (its new view model or the older tabbed header's), the largest one.
     */
    fun channelAvatarOf(root: JsonElement): String? {
        val header = root.obj()?.obj("header") ?: return null
        val widest = { a: JsonArray? -> a?.mapNotNull { it.obj() }?.maxByOrNull { o -> o.get("width")?.takeIf { it.isJsonPrimitive }?.asInt ?: 0 }?.str("url") }
        val url = widest(findFirst(header) { key, _ -> key == "avatarViewModel" }?.obj("image")?.arr("sources"))
            ?: widest(findFirst(header) { key, _ -> key == "c4TabbedHeaderRenderer" }?.obj("avatar")?.arr("thumbnails"))
        return url?.takeIf { it.isNotBlank() }?.let { if (it.startsWith("//")) "https:$it" else it }
    }

    /** The first object found (depth first) whose key and value pass [test]. */
    private fun findFirst(el: JsonElement, test: (String, JsonObject) -> Boolean): JsonObject? {
        var found: JsonObject? = null
        walk(el) { key, value ->
            if (found != null) return@walk false
            if (value.isJsonObject && test(key, value.asJsonObject)) { found = value.asJsonObject; false } else true
        }
        return found
    }

    private fun JsonElement.obj(): JsonObject? = if (isJsonObject) asJsonObject else null
    private fun JsonObject.obj(key: String): JsonObject? = get(key)?.obj()
    private fun JsonObject.arr(key: String): JsonArray? = get(key)?.let { if (it.isJsonArray) it.asJsonArray else null }
    private fun JsonObject.str(key: String): String? = get(key)?.let { if (it.isJsonPrimitive) it.asString else null }
}
