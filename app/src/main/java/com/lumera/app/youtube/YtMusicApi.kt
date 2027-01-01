package com.lumera.app.youtube

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/**
 * Neon Tokyo OS: YouTube Music itself (music.youtube.com's web client) for what the TV client
 * has no page for: the music home's shelves (quick picks, albums, mixes, charts), an album with
 * its songs in order, a playlist, an artist's page, and search by songs, albums and artists.
 *
 * Signed out, as the web player is before signing in: these are YouTube Music's own picks for
 * the region. The account's own music (liked songs, playlists) still comes from the TV client.
 * Everything here is read into [YtVideo]s and [YtRow]s, so the cards and rows are the ones the
 * rest of YouTube uses.
 */
object YtMusicApi {
    private const val TAG = "NeonYtMusic"
    private const val BASE = "https://music.youtube.com/youtubei/v1/"
    private val JSON = "application/json".toMediaType()

    private val http by lazy {
        com.lumera.app.os.OsNet.builder().connectTimeout(8, TimeUnit.SECONDS).readTimeout(15, TimeUnit.SECONDS)
            // (Neon Tokyo OS: a whole ask ends by 12 s: the callers' own time limits can't cut a
            // blocking call short, and a party phone's search ran past its 20 s; function critic round 13)
            .apply { if (com.lumera.app.os.NeonOs.active) callTimeout(12, TimeUnit.SECONDS) }
            // (asks are queued now, not run on their caller's thread: as many at once as before,
            // not OkHttp's five a host)
            .dispatcher(okhttp3.Dispatcher().apply { maxRequests = 32; maxRequestsPerHost = 16 })
            .build()
    }

    /** The web client's version: a recent date, as the web page itself sends (a fixed old one is refused in time). */
    private val version: String
        get() = "1." + SimpleDateFormat("yyyyMMdd", Locale.US).format(Date(System.currentTimeMillis() - 4 * 86_400_000L)) + ".01.00"

    private val region: String get() = Locale.getDefault().country.takeIf { it.length == 2 } ?: "SE"

    /** What each page card leads to, by its id: kept as the cards are made, read when one is opened. */
    private val pages = kept<YtMusicParse.Type>(6_000)

    /** What is read is kept while it is used, the longest untouched let go past [most]: a box runs for months. */
    private fun <V> kept(most: Int): MutableMap<String, V> = java.util.Collections.synchronizedMap(object : LinkedHashMap<String, V>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, V>?) = size > most
    })

    /** Neon Tokyo OS: the album each song read from YouTube Music is on, by the song's id (for "Go to album"). */
    private val albums = kept<String>(6_000)

    /** ... and that album's name and year, as Now Playing says them after the artist. */
    private val albumLines = kept<String>(6_000)
    fun albumLine(videoId: String): String? = albumLines[videoId]

    /** Neon Tokyo OS: the page of the record [song] is on, by its name and with its sleeve from the first frame (critic round 74: a page with no name). */
    internal fun albumDoor(song: YtVideo): YtScreen.MusicPage? {
        val id = albumOf(song.id) ?: return null
        val name = albumLine(song.id)?.substringBeforeLast(" \u00B7 ")?.trim().orEmpty()
        if (name.isNotEmpty()) YtPagesKept.saw(albumCard(song, id, name))
        return YtScreen.MusicPage(id, name)
    }

    /** [song]'s record as a card would have it: its page can be read ahead ([YtPagesKept.warm]). */
    internal fun albumCard(song: YtVideo, id: String, name: String) = song.copy(
        id = id, title = name, subtitle = "Album", thumb = CoverArt.known(song) ?: song.thumb, durationMs = 0L, badge = null, watchedPercent = 0,
        kind = YtVideo.Kind.Playlist, playlistId = null, raw = null
    )
    /** Counts up as records become known, for what shows one to look again. */
    val albumNews = kotlinx.coroutines.flow.MutableStateFlow(0)
    private val albumAsked = java.util.Collections.synchronizedSet(HashSet<String>())

    /**
     * Neon Tokyo OS: the record [v] is on, looked for once when no list has said it: a song from Home,
     * a link or a playlist named none, and Now Playing's line came and went from song to song
     * (function critic round 45).
     */
    suspend fun findAlbum(v: YtVideo) = withContext(Dispatchers.IO) {
        // (named but with no way to it, the record is looked for all the same: "Go to album" and where in
        // it one is stayed away; critic of an evening with music, round 2)
        val named = albumLines[v.id]
        if (named != null && (albums[v.id] != null || !com.lumera.app.os.NeonOs.active) || !albumAsked.also { if (it.size > 4_000) it.clear() }.add(v.id)) return@withContext
        val (who, song) = CoverRules.query(v.title, v.channel) ?: return@withContext
        // (asked again the next time when this one was cut short: the song changed, the screen left)
        val row = try { searchKind("$who $song", -1) } catch (e: kotlinx.coroutines.CancellationException) { albumAsked.remove(v.id); throw e }
            ?: run { albumAsked.remove(v.id); return@withContext }
        // (the song itself among them has told its record already, as its card was made)
        if (albumLines[v.id] == null || albums[v.id] == null) {
            val want = CoverRules.plainTitle(song)
            row.firstOrNull()?.items.orEmpty().take(6)
                .filter { s -> albumLines[s.id] != null && CoverRules.plainTitle(s.title) == want && CoverRules.sameArtist(s.channel, who) &&
                    (v.durationMs <= 0 || s.durationMs <= 0 || kotlin.math.abs(s.durationMs - v.durationMs) <= maxOf(20_000L, v.durationMs / 8)) }
                // (the earliest of the records it is on, its own rather than a collection years after:
                // function critic round 46 found a song dated nine years late)
                .let { l -> if (com.lumera.app.os.NeonOs.active) l else l.take(1) }
                // (and with its name known, that record alone)
                .filter { s -> named == null || recordName(albumLines[s.id]) == recordName(named) }
                // (and its own before a collection of the same year, or one with no year said)
                .minWithOrNull(compareBy<YtVideo>({ s -> com.lumera.app.os.NeonOs.active && COLLECTION.containsMatchIn(albumLines[s.id].orEmpty()) && recordName(albumLines[s.id]) != recordName(s.title + " \u00B7 ") }, { s -> albumLines[s.id].orEmpty().substringAfterLast(" \u00B7 ", "").toIntOrNull() ?: 9999 }))
                ?.let { hit ->
                    albumLines.putIfAbsent(v.id, albumLines[hit.id] ?: return@let)
                    albums[hit.id]?.let { page -> albums.putIfAbsent(v.id, page) }
                    // (the sleeve is that record's too: one was looked up in a catalogue of its own, and
                    // the picture and the words beside it told of two records)
                    if (com.lumera.app.os.NeonOs.active) hit.thumb?.takeIf { it.contains("googleusercontent.com") }?.let { CoverArt.given(v.id, YtMusicParse.sharper(it)) }
                }
        }
        Log.i(TAG, "album of ${v.id}: ${if (albumLines[v.id] != null) "found" else "none"}")
        albumNews.value++
    }

    /** Names a collection goes by, never a song's own record. */
    private val COLLECTION = Regex("\\b(?:greatest hits|best of|very best|the collection|ultimate collection|anthology|the essential|essentials|biggest hits|now that\u2019s|now that's|various artists|karaoke|party songs|top \\d+)\\b", RegexOption.IGNORE_CASE)

    private fun recordName(line: String?): String = line.orEmpty().substringBeforeLast(" \u00B7 ").lowercase().filter { it.isLetterOrDigit() }

    /** The album page [videoId] is on, when YouTube Music linked it. */
    fun albumOf(videoId: String): String? = albums[videoId]

    /** An album, playlist or artist card from YouTube Music (null: any other card). */
    fun pageOf(video: YtVideo): YtMusicParse.Type? = if (video.raw == null) pages[video.id] else null

    /** Neon Tokyo OS: a page opened here is known by its kind, so its own card menu offers its songs. */
    fun notePage(id: String, type: YtMusicParse.Type) { pages.putIfAbsent(id, type) }

    /** What a page id is: as its card said, else by its shape (MPRE… an album, VL… a playlist). */
    fun pageTypeOf(id: String): YtMusicParse.Type = pages[id] ?: when {
        id.startsWith("MPRE") -> YtMusicParse.Type.Album
        id.startsWith("VL") -> YtMusicParse.Type.Playlist
        else -> YtMusicParse.Type.Artist
    }

    // ── Pages ─────────────────────────────────────────────────────────────────────────

    /**
     * The music home's shelves and the next parts of it (signed out the first part holds only two
     * or three), then, while it is still short, the new albums and the charts. Empty when YouTube
     * Music doesn't answer.
     */
    /** The home's mood chips as the last home answer listed them (Neon Tokyo OS: the chips over the music tab). */
    @Volatile
    var moods: List<YtMusicParse.Mood> = emptyList()
        private set

    private const val PAGE_CHIP = "page:"
    private val PAGE_CHIPS = listOf(
        YtMusicParse.Mood("New releases", PAGE_CHIP + "FEmusic_new_releases"),
        YtMusicParse.Mood("Charts", PAGE_CHIP + "FEmusic_charts")
    )

    /** YouTube Music's home; with [mood], the home for that mood alone, as a chip on it shows. */
    suspend fun home(
        mood: YtMusicParse.Mood? = null,
        /** the first part's shelves, on the main thread, while the later parts are still asked for */
        onFirst: ((List<YtRow>) -> Unit)? = null,
        onMoods: ((List<YtMusicParse.Mood>) -> Unit)? = null
    ): List<YtRow> = withContext(Dispatchers.IO) {
        // (Neon Tokyo OS: New releases and Charts as chips of their own after the moods, their pages'
        // shelves under them: function critic round 12 found them only on a home short of shelves)
        if (mood != null && mood.params.startsWith(PAGE_CHIP)) {
            val page = post("browse", "\"browseId\":${quote(mood.params.removePrefix(PAGE_CHIP))}") ?: return@withContext emptyList()
            val all = rowsOf(YtMusicParse.shelves(page).map { if (it.title.isBlank()) it.copy(title = mood.name) else it })
                .filterNot { it.title.contains("podcast", ignoreCase = true) }
            // (a shelf of two or three, as the new releases page opens with its weekly list and mix,
            // goes after the full ones, so the page doesn't open on a thin row: looks critic round 15)
            val rows = all.filter { it.items.size >= 4 } + all.filter { it.items.size < 4 }
            Log.i(TAG, "home (${mood.name}): ${rows.size} shelves (${rows.joinToString { it.title }})")
            return@withContext rows
        }
        val first = post("browse", "\"browseId\":\"FEmusic_home\"" + (mood?.let { ",\"params\":${quote(it.params)}" } ?: "")) ?: return@withContext emptyList()
        // (the chips are handed over with the first part: the rest of the home can take a while)
        if (mood == null) YtMusicParse.moods(first).takeIf { it.isNotEmpty() }?.let { found ->
            // (New releases and Charts first, next to All: after YouTube Music's ten moods they
            // were eleven presses away; function critic round 13)
            val all = if (com.lumera.app.os.NeonOs.active) PAGE_CHIPS.filter { p -> found.none { it.name.equals(p.name, true) } } + found else found
            moods = all
            onMoods?.invoke(all)
        }
        val rows = rowsOf(YtMusicParse.shelves(first)).toMutableList()
        if (onFirst != null && rows.isNotEmpty()) { val part = rows.toList(); withContext(Dispatchers.Main) { onFirst(part) } }
        var next = YtMusicParse.continuation(first)
        var parts = 0
        while (parts < 5 && rows.size < 12) {
            val key = next ?: break
            // (the page's key, asked for as the web player does it, else in the body as newer pages want it)
            val more = post("browse?ctoken=$key&continuation=$key&type=next", null)
                ?.takeIf { YtMusicParse.shelves(it).isNotEmpty() }
                ?: post("browse", "\"continuation\":${quote(key)}")
                ?: break
            val got = rowsOf(YtMusicParse.shelves(more))
            parts++
            if (got.isEmpty()) break
            rows += got
            next = YtMusicParse.continuation(more)?.takeIf { it != key }
        }
        val own = rows.size
        // A short home is filled out with YouTube Music's new albums and charts
        // (the new releases page opens on an untitled grid, its weekly list and mix: "New releases")
        if (rows.size < 8 && mood == null) for ((extra, name) in listOf("FEmusic_new_releases" to "New releases", "FEmusic_charts" to "Charts")) {
            val page = post("browse", "\"browseId\":\"$extra\"") ?: continue
            val shelves = YtMusicParse.shelves(page).map { if (it.title.isBlank()) it.copy(title = name) else it }
            rows += rowsOf(shelves).filter { r -> rows.none { it.title == r.title } && !r.title.contains("podcast", ignoreCase = true) }.take(4)
        }
        Log.i(TAG, "home${mood?.let { " (${it.name})" } ?: ""}: ${rows.size} shelves, $own of the home's own in ${parts + 1} parts (${rows.joinToString { it.title }})")
        rows
    }

    /**
     * YouTube Music's own radio from a song ("Start radio", and a song's up next in the music app):
     * about fifty songs, as YouTube Music would play them after it. Empty when it doesn't answer.
     */
    suspend fun radio(videoId: String): List<YtVideo> = withContext(Dispatchers.IO) {
        val os = com.lumera.app.os.NeonOs.active
        // (the record in a music video's place, and which video each stands for: the song asked
        // from is never its own record next)
        val swapped = HashMap<String, String>()
        var items = radioItems(videoId, swapped) ?: return@withContext emptyList()
        var from = videoId
        // (Neon Tokyo OS: a radio asked from an official video comes back as videos, wrappers and
        // all missing: asked again from the video's own record, found by a songs search, so the
        // radio is records: function critic round 22, run 628's radio of 50 videos)
        val seed = items.firstOrNull { it.videoId == videoId }
        if (os && seed != null && seed.type != YtMusicParse.Type.Song && items.count { it.type == YtMusicParse.Type.Song } < items.size / 2) {
            val record = recordOf(videoId, seed.title, seed.artist, seed.durationMs)
            if (record != null) {
                val again = HashMap<String, String>()
                radioItems(record, again)?.takeIf { it.size >= 10 }?.let { items = it; swapped.clear(); swapped.putAll(again); swapped[record] = videoId; from = record }
            }
        }
        val kept = items.filter { it.videoId != videoId && it.videoId != from && swapped[it.videoId] != videoId }
        val records = kept.count { it.type == YtMusicParse.Type.Song }
        val songs = kept.mapNotNull { videoOf(it) }
        // (records counted by YouTube Music's own type: every item with a video id is a song card,
        // so the count of those said nothing; function critic round 22)
        Log.i(TAG, "radio from $videoId${if (from != videoId) " (its record $from)" else ""}: ${songs.size} songs, $records records (${songs.take(3).joinToString { "${it.title} / ${it.channel}" }})")
        songs
    }

    /** One radio's items from [videoId], its second part too when the first is short; null unanswered. */
    private suspend fun radioItems(videoId: String, swapped: MutableMap<String, String>): List<YtMusicParse.Item>? {
        val ask = "\"videoId\":${quote(videoId)},\"playlistId\":${quote("RDAMVM$videoId")},\"isAudioOnly\":true," +
            "\"enablePersistentPlaylistPanel\":true,\"tunerSettingValue\":\"AUTOMIX_SETTING_NORMAL\""
        val root = post("next", ask) ?: return null
        YtMusicParse.relatedId(root)?.let { relatedIds[videoId] = it }
        val videos = HashMap<String, String>()
        var items = YtMusicParse.queue(root, preferSongs = com.lumera.app.os.NeonOs.active, swapped = swapped, videos = videos)
        val key = YtMusicParse.radioContinuation(root)
        if (items.size < 40 && key != null) post("next?ctoken=$key&continuation=$key&type=next", ask)?.let { more ->
            items = (items + YtMusicParse.queue(more, preferSongs = com.lumera.app.os.NeonOs.active, swapped = swapped, videos = videos)).distinctBy { it.videoId }
        }
        if (com.lumera.app.os.NeonOs.active) videos.forEach { (song, video) ->
            if (video.isEmpty()) songVideos.putIfAbsent(song, "") else songVideos[song] = video
            // (the video in its song's place is still that song: its album and its sleeve)
            if (video.isNotEmpty()) { albums[song]?.let { albums.putIfAbsent(video, it) }; albumLines[song]?.let { albumLines.putIfAbsent(video, it) } }
        }
        return items
    }

    /** Each record's own video, as YouTube Music pairs them ("": it has none). */
    private val songVideos = kept<String>(4_000)

    /** The video of the record [id] (null: none, or not known yet). */
    fun videoOfSong(id: String): String? = songVideos[id]?.takeIf { it.isNotEmpty() && it != id }

    /** Neon Tokyo OS: every song of the artist whose page [of] is, more than the few it shows; empty: YouTube Music gives no more. */
    suspend fun allSongs(of: MusicPage): List<YtVideo> =
        of.allSongsId?.let { id -> runCatching { page(id) }.getOrNull()?.songs }?.takeIf { it.size > of.songs.size }
            ?: of.shuffleId?.let { id -> runCatching { watchList(id) }.getOrNull() }?.takeIf { it.size > of.songs.size }
            ?: emptyList()

    /** Whether the record [id] is known to have no video: its picture is the sleeve standing still. */
    fun soundOnly(id: String): Boolean = songVideos[id] == ""

    private val records = kept<String>(2_000)

    /**
     * Neon Tokyo OS: a music video's record, YouTube Music's own song of it: the first of a songs
     * search for its artist and song whose name and artist are the same and whose length is close
     * (an official video runs longer by its intro and its end). Asked once per video; null none.
     */
    suspend fun recordOf(videoId: String, title: String, artist: String, lengthMs: Long): String? {
        records[videoId]?.let { return it.ifEmpty { null } }
        val (who, song) = CoverRules.query(title, artist) ?: run { records[videoId] = ""; return null }
        // (unanswered: asked again next time, not remembered as none)
        val row = searchKind("$who $song", -1) ?: return null
        val want = CoverRules.plainTitle(song)
        val hit = row.firstOrNull()?.items.orEmpty().take(6).firstOrNull { s ->
            s.id != videoId && CoverRules.plainTitle(s.title) == want && CoverRules.sameArtist(s.channel, who) &&
                (lengthMs <= 0 || s.durationMs <= 0 || kotlin.math.abs(s.durationMs - lengthMs) <= maxOf(20_000L, lengthMs / 8))
        }
        records[videoId] = hit?.id.orEmpty()
        // (and the record's name and year the song's own; function critic round 45)
        hit?.let { h -> albumLines[h.id]?.let { line -> albumLines.putIfAbsent(videoId, line); albumNews.value++ } }
        // (kept as the song's cover wherever it shows, whichever ask found it: looks critic round 43)
        hit?.thumb?.takeIf { it.isNotBlank() }?.let { YtMusicParse.sharper(it).let { c -> recordCovers[videoId] = c; CoverArt.given(videoId, c) } }
        Log.i(TAG, "record of $videoId: ${hit?.let { "${it.id} (${it.title} / ${it.channel})" } ?: "none found"}")
        return hit?.id
    }

    private val recordCovers = kept<String>(2_000)

    /**
     * Neon Tokyo OS: the square cover of a music video's own record on YouTube Music, for Now
     * Playing when no album cover was found: the video's still, burned-in "HD" and label marks and
     * all, stood at rest and on the deck (looks and function critics round 27, m-140). Null: none.
     */
    suspend fun recordCover(v: YtVideo): String? = withContext(Dispatchers.IO) {
        recordCovers[v.id]?.let { CoverArt.given(v.id, it); return@withContext it }
        if (records[v.id] == "") return@withContext null
        runCatching { recordOf(v.id, v.title, v.channel, v.durationMs) }.getOrNull()
        // (kept as the song's cover everywhere, the queue, its menu and the cards too: Now Playing
        // showed the record's cover and those the video's still; looks critic round 42)
        recordCovers[v.id]?.also { CoverArt.given(v.id, it) }
    }

    private val relatedIds = kept<String>(500)
    /** Neon Tokyo OS: [related] has [videoId]'s already. */
    fun relatedKnown(videoId: String): Boolean = relatedRows[videoId] != null
    private val relatedRows = com.lumera.app.data.RecentCache<String, List<YtRow>>(most = 24, forMs = 6 * com.lumera.app.data.RecentCache.HOUR_MS)

    /**
     * Neon Tokyo OS: a song's Related, as YouTube Music's Now Playing has it: songs you might
     * also like, playlists with it, artists like this one. Read once per song; empty when none.
     */
    suspend fun related(videoId: String): List<YtRow> = withContext(Dispatchers.IO) {
        relatedRows[videoId]?.let { return@withContext it }
        // (asked as the radio is: a bare "next" for the song came back without its Related tab in
        // run 387, while the radio's ask with the song's own mix carries it)
        val ask = "\"videoId\":${quote(videoId)},\"playlistId\":${quote("RDAMVM$videoId")},\"isAudioOnly\":true," +
            "\"enablePersistentPlaylistPanel\":true,\"tunerSettingValue\":\"AUTOMIX_SETTING_NORMAL\""
        // (no answer at all throws, so the pane can offer to try again; an answer without the tab
        // is a song with nothing related: function critic round 5)
        val id = relatedIds[videoId] ?: (post("next", ask) ?: throw java.io.IOException("no answer")).let { YtMusicParse.relatedId(it) }
        if (id == null) { Log.i(TAG, "related for $videoId: no Related tab"); return@withContext emptyList() }
        relatedIds[videoId] = id
        val root = post("browse", "\"browseId\":${quote(id)}") ?: throw java.io.IOException("no answer")
        val rows = rowsOf(YtMusicParse.shelves(root)).map { r -> r.copy(items = r.items.filter { it.id != videoId }) }.filter { it.items.isNotEmpty() }
        Log.i(TAG, "related for $videoId: ${rows.size} shelves (${rows.joinToString { "${it.title} ${it.items.size}" }})")
        if (rows.isNotEmpty()) relatedRows[videoId] = rows
        rows
    }

    /**
     * Neon Tokyo OS: songs' lengths as YouTube Music's queue knows them (the web player's
     * "get_queue", asked when songs are added to its queue), for songs queued without one.
     */
    suspend fun lengths(ids: List<String>): Map<String, Long> = withContext(Dispatchers.IO) {
        if (ids.isEmpty()) return@withContext emptyMap()
        val root = post("music/get_queue", "\"videoIds\":[" + ids.joinToString(",") { quote(it) } + "]") ?: return@withContext emptyMap()
        YtMusicParse.queue(root).mapNotNull { i -> i.videoId?.takeIf { i.durationMs > 0 }?.let { it to i.durationMs } }.toMap()
            .also { Log.i(TAG, "lengths: ${it.size} of ${ids.size} songs") }
    }

    /**
     * The songs of a list as YouTube Music plays it (an artist's shuffle or radio, a mix): its
     * "next" answer's queue, up to about fifty. Empty when it doesn't answer.
     */
    suspend fun watchList(playlistId: String): List<YtVideo> = withContext(Dispatchers.IO) {
        val root = post("next", "\"playlistId\":${quote(playlistId)},\"isAudioOnly\":true,\"enablePersistentPlaylistPanel\":true") ?: return@withContext emptyList()
        YtMusicParse.queue(root, preferSongs = com.lumera.app.os.NeonOs.active).mapNotNull { videoOf(it) }.distinctBy { it.id }
            .also { Log.i(TAG, "list $playlistId: ${it.size} songs (${it.count { v -> v.kind == YtVideo.Kind.Music }} records)") }
    }

    /** An album, a playlist or an artist, whole: its header and its shelves. */
    suspend fun page(browseId: String, /** Neon Tokyo OS: a long playlist's first hundred, as soon as they are here */ first: ((MusicPage) -> Unit)? = null): MusicPage? = withContext(Dispatchers.IO) {
        val root = post("browse", "\"browseId\":${quote(browseId)}") ?: return@withContext null
        val page = YtMusicParse.page(root)
        val type = pageTypeOf(browseId)
        // The songs: the first shelf of things to play (an album's tracks, a playlist's, an artist's top songs)
        val songsAt = page.shelves.indexOfFirst { s -> s.items.count { it.videoId != null } >= s.items.size / 2 && s.items.first().videoId != null }
        val songs = if (songsAt >= 0) page.shelves[songsAt].items.map { item ->
            // (an album's own songs carry no picture and often no singer: the album's are theirs)
            item.copy(
                thumb = item.thumb ?: page.thumb, artist = item.artist.ifBlank { page.artist },
                // (an album's songs link neither their singer nor their album: the page's are theirs)
                artistId = item.artistId ?: page.artistId.takeIf { item.artist.isBlank() || item.artist == page.artist },
                albumId = item.albumId ?: browseId.takeIf { type == YtMusicParse.Type.Album },
                record = item.record ?: page.title.takeIf { type == YtMusicParse.Type.Album && it.isNotBlank() }
                    ?.let { n -> Regex("\\b(?:19|20)\\d{2}\\b").find(page.subtitle)?.let { y -> "$n \u00B7 ${y.value}" } ?: n }
            )
        } else emptyList()
        // (Neon Tokyo OS: a playlist longer than its first hundred songs comes whole, up to five
        // hundred: Play and Shuffle used to stop at the hundredth; function critic round 6)
        val more = mutableListOf<YtMusicParse.Item>()
        var cut = false
        if (com.lumera.app.os.NeonOs.active && first != null && type == YtMusicParse.Type.Playlist && songs.size >= 90 && YtMusicParse.songsContinuation(root) != null) first(
            MusicPage(browseId, type, page.title, page.subtitle, page.artist, page.thumb, page.description, page.shelves[songsAt].title,
                songs.mapNotNull { videoOf(it) }.distinctBy { it.id }, emptyList(), shuffleId = page.shuffleId, radioId = page.radioId, artistId = page.artistId?.takeIf { it != browseId }, comes = true)
        )
        if (com.lumera.app.os.NeonOs.active && type == YtMusicParse.Type.Playlist && songs.size >= 90) {
            var key = YtMusicParse.songsContinuation(root)
            var parts = 0
            var tries = 0
            while (key != null && parts < 4) {
                val k: String = key
                val part = post("browse?ctoken=$k&continuation=$k&type=next", null)?.takeIf { YtMusicParse.continuationSongs(it).isNotEmpty() }
                    ?: post("browse", "\"continuation\":${quote(k)}")
                // (a part that didn't come is asked for again, twice, from where the list had got to: the whole of it
                // was read anew from its first song, up to twelve times; critics round 77 to 79)
                if (part == null && tries < 2) { tries++; kotlinx.coroutines.delay(1_500L * tries); continue }
                // (no answer is not the end of the list: critic round 75)
                if (part == null) { cut = true; break }
                val got = YtMusicParse.continuationSongs(part)
                if (got.isEmpty()) break
                more += got.map { it.copy(thumb = it.thumb ?: page.thumb) }
                parts++
                key = YtMusicParse.songsContinuation(part)?.takeIf { it != k }
            }
            if (more.isNotEmpty()) Log.i(TAG, "page $browseId: ${more.size} more songs in $parts parts${if (cut) ", cut short" else ""}")
        }
        val tracks = (songs + more).mapNotNull { videoOf(it) }.distinctBy { it.id }
        val rest = rowsOf(page.shelves.filterIndexed { i, _ -> i != songsAt || type == YtMusicParse.Type.Artist })
        Log.i(TAG, "page $browseId ($type): '${page.title}', ${tracks.size} songs, ${rest.size} shelves")
        if (page.title.isBlank() && tracks.isEmpty() && rest.isEmpty()) null
        else MusicPage(browseId, type, page.title, page.subtitle, page.artist, page.thumb, page.description,
            if (songsAt >= 0) page.shelves[songsAt].title else "", tracks, rest,
            allSongsId = page.shelves.getOrNull(songsAt)?.moreId?.takeIf { type == YtMusicParse.Type.Artist && it != browseId },
            shuffleId = page.shuffleId, radioId = page.radioId,
            artistId = page.artistId?.takeIf { type != YtMusicParse.Type.Artist && it != browseId },
            channelId = page.channelId?.takeIf { type == YtMusicParse.Type.Artist }, audience = page.audience.takeIf { type == YtMusicParse.Type.Artist }.orEmpty(),
            // (Albums and Singles (MPAD…), Videos (a VL… playlist), Live performances and Playlists by
            // the artist (their channel with params); never a podcast's episodes: function critic round 24)
            more = if (type == YtMusicParse.Type.Artist) page.shelves.filter { sh ->
                val id = sh.moreId ?: return@filter false
                id.startsWith("MPAD") || id.startsWith("VL") ||
                    (id.startsWith("UC") && sh.moreParams != null && !sh.title.contains("episode", true) && !sh.title.contains("podcast", true))
            }.associate { it.title to (it.moreId!! to it.moreParams) } else emptyMap(),
            banner = page.banner?.takeIf { com.lumera.app.os.NeonOs.active && type == YtMusicParse.Type.Artist }, cut = cut)
    }

    /** Neon Tokyo OS: the artists most listened to now, as the Charts page lists them, each with their picture ([YtTastes]). */
    suspend fun chartArtists(): List<YtVideo> = withContext(Dispatchers.IO) {
        post("browse", "\"browseId\":\"FEmusic_charts\"")?.let { page -> rowsOf(YtMusicParse.shelves(page)).flatMap { it.items }.filter { it.kind == YtVideo.Kind.Channel } }.orEmpty()
    }

    /** Neon Tokyo OS: the page of the artist called just [name], found by a search of the artists. */
    suspend fun artistNamed(name: String): String? = kotlinx.coroutines.withTimeoutOrNull(8_000) { searchKind(name, -4) }.orEmpty()
        .flatMap { it.items }.firstOrNull { it.kind == YtVideo.Kind.Channel && it.title.trim().equals(name.trim(), ignoreCase = true) }?.id

    /**
     * Neon Tokyo OS: songs of the artists like [artist], from their page's "Fans might also like"
     * shelf: the top songs of three of them, taken in turn, four each. For the radios and Related
     * made without YouTube Music's own (refused), which gave one artist alone (function critic
     * round 40). Kept per artist for the session; empty when the page or the shelf doesn't come.
     */
    suspend fun similarSongs(artist: String, artistId: String?): List<YtVideo> {
        val key = artist.lowercase().filter { it.isLetterOrDigit() }.ifEmpty { artistId ?: return emptyList() }
        synchronized(similarKept) { similarKept[key] }?.let { return it }
        val out = withContext(Dispatchers.IO) {
            // (the artists on a page's shelf that is mostly artists: "Fans might also like")
            suspend fun likesOn(id: String): List<YtVideo> {
                val pg = kotlinx.coroutines.withTimeoutOrNull(8_000) { runCatching { page(id) }.getOrNull() } ?: return emptyList()
                return pg.shelves.firstOrNull { r -> r.items.size >= 2 && r.items.count { it.kind == YtVideo.Kind.Channel } * 2 >= r.items.size }
                    ?.items?.filter { it.kind == YtVideo.Kind.Channel && it.id != id }?.take(3).orEmpty()
            }
            // (a video's channel id is its uploader's, often no artist page of YouTube Music's:
            // then the artist found by name)
            var likes = artistId?.takeIf { it.startsWith("UC") }?.let { likesOn(it) }.orEmpty()
            if (likes.isEmpty()) {
                val found = artistNamed(artist)
                if (found != null && found != artistId) likes = likesOn(found)
            }
            if (likes.isEmpty()) return@withContext emptyList<YtVideo>()
            val lists = kotlinx.coroutines.coroutineScope {
                likes.map { a -> async { kotlinx.coroutines.withTimeoutOrNull(8_000) { runCatching { page(a.id) }.getOrNull() }?.songs.orEmpty().filter { it.playable }.take(4) } }.map { it.await() }
            }
            val mixed = ArrayList<YtVideo>()
            for (i in 0 until (lists.maxOfOrNull { it.size } ?: 0)) lists.forEach { l -> l.getOrNull(i)?.let(mixed::add) }
            Log.i(TAG, "similar to $artist: ${mixed.size} songs by ${likes.joinToString { it.title }}")
            mixed.distinctBy { it.id }
        }
        if (out.isNotEmpty()) synchronized(similarKept) { if (similarKept.size >= 40) similarKept.clear(); similarKept[key] = out }
        return out
    }

    private val similarKept = HashMap<String, List<YtVideo>>()

    /** Music search: YouTube Music's top result and its shelves of songs, albums, artists, videos, playlists. */
    suspend fun search(query: String): List<YtRow> = searchOrNull(query).orEmpty()

    /**
     * Neon Tokyo OS: [search], null when YouTube Music answered neither ask (an error, a refusal),
     * so a phone hears "didn't answer", not "no results" (function critic round 14).
     */
    suspend fun searchOrNull(query: String): List<YtRow>? = withContext(Dispatchers.IO) {
        kotlinx.coroutines.coroutineScope {
            // (the mixed answer holds five songs or so: the Songs filter, asked beside it, holds about twenty)
            val songsAsk = async { post("search", "\"query\":${quote(query)},\"params\":\"$SONGS_ONLY\"") }
            val root = post("search", "\"query\":${quote(query)}")
            val songsRoot = songsAsk.await()
            if (root == null && songsRoot == null) {
                Log.w(TAG, "search '$query': YouTube Music answered neither ask")
                return@coroutineScope null
            }
            val rows = root?.let { rowsOf(YtMusicParse.shelves(it)) }.orEmpty().toMutableList()
            // (Neon Tokyo OS: the top result comes in a shelf with no name as well, some of the times: a
            // band searched for by its name stood under other artists' songs; run 805, m-127)
            if (com.lumera.app.os.NeonOs.active && rows.none { it.title == TOP }) {
                val i = rows.indexOfFirst { it.title == NAMELESS && it.items.size <= 6 }
                if (i >= 0) rows.add(0, rows.removeAt(i).copy(title = TOP))
            }
            val songs = songsRoot?.let { r -> rowsOf(YtMusicParse.shelves(r)).flatMap { it.items } }.orEmpty()
                .filter { it.kind == YtVideo.Kind.Music }.distinctBy { it.id }.take(24)
            val at = rows.indexOfFirst { it.title == "Songs" }
            if (songs.size > (rows.getOrNull(at)?.items?.size ?: 0)) {
                val row = YtRow("Songs", songs, null, 0)
                if (at >= 0) rows[at] = row else rows.add(if (rows.firstOrNull()?.title == TOP) 1 else 0, row)
            }
            Log.i(TAG, "search '$query': ${rows.joinToString { r -> "${r.title} ${r.items.size}" }}")
            rows
        }
    }

    /** YouTube Music's own "Songs" chip on a search (the params its search answer gives that chip). */
    private const val SONGS_ONLY = "EgWKAQIIAWoSEAUQChAEEAkQAxAQEA4QFRAR"

    /**
     * Neon Tokyo OS: YouTube Music's search chips, by the search filter number the search screen
     * gives them (below 0: YouTube's own filters are 0 and up). The same params as its Songs chip,
     * its kind field 1 to 5: songs, videos, albums, artists, playlists.
     */
    private val KIND_PARAMS = mapOf(
        -1 to ("Songs" to SONGS_ONLY),
        -2 to ("Videos" to "EgWKAQIQAWoSEAUQChAEEAkQAxAQEA4QFRAR"),
        -3 to ("Albums" to "EgWKAQIYAWoSEAUQChAEEAkQAxAQEA4QFRAR"),
        -4 to ("Artists" to "EgWKAQIgAWoSEAUQChAEEAkQAxAQEA4QFRAR"),
        -5 to ("Playlists" to "EgWKAQIoAWoSEAUQChAEEAkQAxAQEA4QFRAR")
    )

    /**
     * Neon Tokyo OS: a music search with one of YouTube Music's chips ([filter] below 0, see
     * [KIND_PARAMS]): one row of that kind alone, as its own chip lists them (function critic
     * round 7: music searches only had YouTube's video filters).
     */
    suspend fun searchKind(query: String, filter: Int): List<YtRow>? = withContext(Dispatchers.IO) {
        val (name, params) = KIND_PARAMS[filter] ?: return@withContext emptyList()
        val root = post("search", "\"query\":${quote(query)},\"params\":\"$params\"")
        // (unanswered is not "no results": null, so the search says YouTube Music didn't answer
        // and offers to try again; function critic round 15)
        if (root == null) {
            Log.w(TAG, "search '$query' ($name): YouTube Music didn't answer")
            return@withContext null
        }
        val items = root?.let { r -> rowsOf(YtMusicParse.shelves(r)).flatMap { it.items } }.orEmpty().distinctBy { it.key }
            // (Neon Tokyo OS: an album whose line names no kind says Album, as the chip it came
            // under and its neighbours do; looks critic round 36, m-110)
            .let { list ->
                if (filter != -3 || !com.lumera.app.os.NeonOs.active) list
                else list.map { v ->
                    val first = v.subtitle.split('\u00B7', '\u2022').firstOrNull()?.trim()?.lowercase().orEmpty()
                    if (first in setOf("album", "single", "ep") || v.kind != YtVideo.Kind.Playlist) v
                    else v.copy(subtitle = if (v.subtitle.isBlank()) "Album" else "Album \u2022 ${v.subtitle}")
                }
            }
        Log.i(TAG, "search '$query' ($name): ${items.size}")
        if (items.isEmpty()) emptyList() else listOf(YtRow(name, items, null, 0))
    }

    /** A page read from YouTube Music: an album or playlist (its songs), or an artist (top songs and shelves). */
    data class MusicPage(
        val id: String,
        val type: YtMusicParse.Type,
        val title: String,
        val subtitle: String,
        val artist: String,
        val thumb: String?,
        val description: String,
        val songsTitle: String,
        val songs: List<YtVideo>,
        val shelves: List<YtRow>,
        /** Neon Tokyo OS: an artist's every song (the songs shelf's "See all"), and their header's Shuffle and Radio lists. */
        val allSongsId: String? = null,
        val shuffleId: String? = null,
        val radioId: String? = null,
        /** Neon Tokyo OS: the artist an album or playlist names in its header, for its page. */
        val artistId: String? = null,
        /** Neon Tokyo OS: an artist's YouTube channel (what Follow and Subscribe take) and their audience ("7.7M subscribers"). */
        val channelId: String? = null,
        val audience: String = "",
        /** Neon Tokyo OS: an artist's shelves that have a whole page of their own (Albums, Singles & EPs): title to browse id and params. */
        val more: Map<String, Pair<String, String?>> = emptyMap(),
        /** Neon Tokyo OS: an artist's wide picture, across the top of their page (null: none, or not a wide one). */
        val banner: String? = null,
        /** Neon Tokyo OS: only its first songs, the rest are on their way */
        val comes: Boolean = false,
        /** Neon Tokyo OS: a part of a long playlist didn't come: there is more of it than this */
        val cut: Boolean = false
    )

    /**
     * Neon Tokyo OS: an artist's whole discography of one kind (the Albums or Singles shelf's
     * page, MPAD… with its params), as one row of album cards (function critic round 23: an
     * artist's shelves stopped at their first ten).
     */
    private suspend fun discography(title: String, browseId: String, params: String?, /** told of each part as it comes */ part: (YtRow) -> Unit, /** a part of it failed: not to be taken for all of it */ cut: () -> Unit = {}): YtRow? = withContext(Dispatchers.IO) {
        val root = post("browse", "\"browseId\":${quote(browseId)}" + (params?.let { ",\"params\":${quote(it)}" } ?: "")) ?: return@withContext null
        val items = YtMusicParse.shelves(root).flatMap { it.items }.mapNotNull { videoOf(it) }.distinctBy { it.key }.toMutableList()
        // (and its further parts, where a long discography has them, up to some 200 sleeves:
        // function critic round 24 found only the first part)
        var next = YtMusicParse.continuation(root)
        var parts = 0
        if (next != null && items.isNotEmpty()) part(YtRow(title, items.toList(), null, 0))
        while (parts < 4 && items.size < 200) {
            val key = next ?: break
            val more = post("browse?ctoken=$key&continuation=$key&type=next", null)
                ?.takeIf { YtMusicParse.shelves(it).isNotEmpty() }
                ?: post("browse", "\"continuation\":${quote(key)}")
            if (more == null) { cut(); break }
            val got = YtMusicParse.shelves(more).flatMap { it.items }.mapNotNull { videoOf(it) }.filter { v -> items.none { it.key == v.key } }
            parts++
            if (got.isEmpty()) break
            items += got
            next = YtMusicParse.continuation(more)?.takeIf { it != key }
            if (next != null) part(YtRow(title, items.toList(), null, 0))
        }
        Log.i(TAG, "discography $browseId: ${items.size} for '$title' in ${parts + 1} parts")
        if (items.isEmpty()) null else YtRow(title, items, null, 0)
    }

    /** A discography being read: the page opens on its first part and grows, where it stood empty until the last (critic round 75). */
    private class Shelf { val row = kotlinx.coroutines.flow.MutableStateFlow<YtRow?>(null); var job: kotlinx.coroutines.Job? = null; var at = 0L }
    private val shelvesRead = java.util.concurrent.ConcurrentHashMap<String, Shelf>()
    private val reading by lazy { kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + Dispatchers.IO) }
    // (albums and singles may be one page asked for in two ways: Singles showed the albums again; critic round 76)
    private fun shelfOf(browseId: String, params: String?): Shelf = shelvesRead.getOrPut("$browseId|$params") {
        // (the newest two dozen of them: they were kept for as long as the box was on)
        if (shelvesRead.size >= 24) shelvesRead.entries.filter { it.value.job?.isActive != true }.sortedBy { it.value.at }.take(8).forEach { shelvesRead.remove(it.key) }
        Shelf()
    }
    fun discographyGrows(browseId: String, params: String?): kotlinx.coroutines.flow.Flow<*> = shelfOf(browseId, params).row

    suspend fun discographySoFar(title: String, browseId: String, params: String?): YtRow? {
        val s = shelfOf(browseId, params)
        val job = synchronized(s) {
            val now = System.currentTimeMillis()
            if (s.job?.isActive != true && now - s.at > 10 * 60_000L) s.job = reading.launch {
                // (what stands is only ever replaced by as much or more of it, and one with a part missing is
                // asked for again the next time; critic round 76)
                var cut = false
                val put = { r: YtRow -> if (r.items.size >= (s.row.value?.items?.size ?: 0)) s.row.value = r }
                discography(title, browseId, params, part = put, cut = { cut = true })?.let { r -> if (!cut) { s.at = System.currentTimeMillis(); s.row.value = r } else put(r) }
            }
            s.job
        }
        // (the first part, or the end of it with none)
        if (s.row.value == null && job != null) coroutineScope {
            val end = launch { job.join() }
            val first = launch { s.row.first { it != null } }
            kotlinx.coroutines.selects.select<Unit> { end.onJoin {}; first.onJoin {} }
            end.cancel(); first.cancel()
        }
        return s.row.value?.copy(title = title)
    }

    // ── Reading into the app's cards ──────────────────────────────────────────────────

    /** What a shelf that comes with no name is called, and what a search's own best answer is. */
    private const val NAMELESS = "YouTube Music"
    private const val TOP = "Top result"

    private fun rowsOf(shelves: List<YtMusicParse.Shelf>): List<YtRow> = shelves.mapNotNull { s ->
        val items = s.items.mapNotNull { videoOf(it) }.distinctBy { it.key }
        if (items.isEmpty()) null else YtRow(s.title.ifBlank { NAMELESS }, items, null, 0)
    }

    private fun videoOf(item: YtMusicParse.Item): YtVideo? {
        val id = item.videoId ?: item.browseId ?: return null
        val kind = when {
            item.videoId != null -> YtVideo.Kind.Music
            item.type == YtMusicParse.Type.Artist -> YtVideo.Kind.Channel
            item.type == YtMusicParse.Type.Album || item.type == YtMusicParse.Type.Playlist -> YtVideo.Kind.Playlist
            // (a page of some other kind: moods, a podcast; the TV app has nowhere to show it)
            else -> return null
        }
        if (item.videoId == null) pages[id] = item.type
        if (item.videoId != null && item.albumId != null) albums[item.videoId] = item.albumId
        // (the longer one kept: a radio says the year too, a search's row the name alone)
        if (item.videoId != null && item.record != null && item.record.length > albumLines[item.videoId].orEmpty().length) albumLines[item.videoId] = item.record
        // a song's square album picture is its cover: the cover lookup need not guess it
        val art = item.thumb
        if (item.videoId != null && item.type == YtMusicParse.Type.Song && art != null && art.contains("googleusercontent.com")) CoverArt.given(item.videoId, art)
        val thumb = item.thumb ?: item.videoId?.let { "https://i.ytimg.com/vi/$it/hqdefault.jpg" }
        return YtVideo(
            id = id,
            title = item.title,
            subtitle = item.subtitle,
            channel = if (kind == YtVideo.Kind.Channel) item.title else item.artist,
            channelId = if (kind == YtVideo.Kind.Channel) id else item.artistId,
            thumb = thumb,
            durationMs = item.durationMs,
            badge = null,
            watchedPercent = 0,
            isLive = false,
            isUpcoming = false,
            isShorts = false,
            kind = kind,
            playlistId = null,
            playlistIndex = -1,
            raw = null
        )
    }

    // ── The web client ────────────────────────────────────────────────────────────────

    private fun quote(s: String): String = com.google.gson.JsonPrimitive(s).toString()

    /** Neon Tokyo OS: channels' banners read this session, by channel id ("" when it has none). */
    private val banners = kept<String>(500)

    /**
     * Neon Tokyo OS: a YouTube channel's banner, the wide picture over its page on YouTube's own
     * apps (looks critic round 25 found the channel's head without it): asked of YouTube's web
     * client once per channel a session; null when it has none or YouTube didn't answer.
     */
    suspend fun channelBanner(channelId: String): String? {
        if (!channelId.startsWith("UC")) return null
        banners[channelId]?.let { return it.ifEmpty { null } }
        // (read and searched off the main thread: the channel's answer is over a megabyte, and the
        // first visit to a channel hitched; function critic round 27)
        return withContext(Dispatchers.Default) { bannerFetched(channelId) }
    }

    /** Neon Tokyo OS: channels' own round pictures read with their banners ("" when the answer had none). */
    private val avatars = kept<String>(1_000)

    /**
     * Neon Tokyo OS: a YouTube channel's own round picture, read from the same signed-out web
     * answer as its banner, so asking it leaves nothing in the account's search history (function
     * critic round 42: signed in, the player's header had no way to a creator's face).
     */
    suspend fun channelAvatar(channelId: String): String? {
        if (!channelId.startsWith("UC")) return null
        avatars[channelId]?.let { return it.ifEmpty { null } }
        withContext(Dispatchers.Default) { bannerFetched(channelId) }
        return avatars[channelId]?.ifEmpty { null }
    }

    private suspend fun bannerFetched(channelId: String): String? {
        val web = "2." + SimpleDateFormat("yyyyMMdd", Locale.US).format(Date(System.currentTimeMillis() - 4 * 86_400_000L)) + ".01.00"
        val body = "{\"context\":{\"client\":{\"clientName\":\"WEB\",\"clientVersion\":\"$web\",\"hl\":\"en\",\"gl\":\"$region\"},\"user\":{}},\"browseId\":${quote(channelId)}}"
        val request = Request.Builder().url("https://www.youtube.com/youtubei/v1/browse?prettyPrint=false")
            .post(body.toRequestBody(JSON))
            .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36")
            .header("Origin", "https://www.youtube.com")
            .header("X-YouTube-Client-Name", "1")
            .header("X-YouTube-Client-Version", web)
            .build()
        val call = http.newCall(request)
        val text = try {
            kotlinx.coroutines.suspendCancellableCoroutine<String?> { cont ->
                cont.invokeOnCancellation { call.cancel() }
                call.enqueue(object : okhttp3.Callback {
                    override fun onFailure(call: okhttp3.Call, e: java.io.IOException) { if (cont.isActive) cont.resumeWith(Result.success(null)) }
                    override fun onResponse(call: okhttp3.Call, response: okhttp3.Response) {
                        val got = runCatching { response.use { r -> if (r.isSuccessful) r.body?.string() else null } }.getOrNull()
                        if (cont.isActive) cont.resumeWith(Result.success(got))
                    }
                })
            }
        } catch (e: kotlin.coroutines.cancellation.CancellationException) { throw e } catch (e: Exception) { null } ?: return null
        val root = YtMusicParse.parse(text)
        root?.let { r -> YtMusicParse.channelAvatarOf(r) }?.let { avatars[channelId] = it }
            ?: run { if (root?.takeIf { it.isJsonObject }?.asJsonObject?.has("header") == true) avatars[channelId] = "" }
        var url = root?.let { YtMusicParse.bannerOf(it) }
        // (an artist's channel: YouTube Music's wide picture of them when YouTube's answer has no
        // banner; run 665's channel answer came with none at all)
        var fromMusic = false
        var musicAnswered = false
        if (url == null) {
            val music = runCatching { post("browse", "\"browseId\":${quote(channelId)}") }.getOrNull()
            musicAnswered = music != null
            url = music?.let { YtMusicParse.immersiveBannerOf(it) }
            fromMusic = url != null
        }
        // (kept as "none" only when the answer had a page header without one: an answer of another
        // shape is asked again next time; function critic round 26)
        // (and only when YouTube Music answered too: a failed ask is asked again; round 27)
        if (url != null || (musicAnswered && root?.takeIf { it.isJsonObject }?.asJsonObject?.has("header") == true)) banners[channelId] = url.orEmpty()
        // (what came instead, to tell a channel with none from an answer of another shape)
        val shape = if (url != null) "" else " (${text.length} chars; " + (root?.takeIf { it.isJsonObject }?.asJsonObject?.let { o ->
            o.keySet().joinToString(",") + "; header " + (o.get("header")?.takeIf { it.isJsonObject }?.asJsonObject?.keySet()?.joinToString(",") ?: "none")
        } ?: "not JSON") + "; " + listOf("imageBannerViewModel", "tvBanner", "\"banner\"").filter { text.contains(it) }.joinToString(",").ifEmpty { "no banner keys" } + ")"
        Log.i(TAG, "channel $channelId: ${if (url != null) (if (fromMusic) "banner from YouTube Music" else "banner") else "no banner$shape"}")
        return url
    }

    /**
     * Who YouTube Music takes us for: the visitor id of its first answer, sent with every later
     * request as the web player does. A page's next part belongs to the visitor it was made for:
     * asked for as a stranger, the home's continuation came back empty.
     */
    @Volatile private var visitor: String? = null
    private val REFUSALS = setOf(400, 403, 429)

    /**
     * Posts to YouTube Music's web API; [fields] goes in the body after the client. Null on any failure.
     * (Neon Tokyo OS: the call is let go when its coroutine is: a time limit round an ask, as Follow's
     * 6 s, now really ends it, where a blocking execute() ran on for its whole 12 s; function critic round 23.)
     */
    private suspend fun post(endpoint: String, fields: String?): com.google.gson.JsonElement? = try {
        val body = buildString {
            append("{\"context\":{\"client\":{\"clientName\":\"WEB_REMIX\",\"clientVersion\":\"").append(version)
            append("\",\"hl\":\"en\",\"gl\":\"").append(region).append('"')
            visitor?.let { append(",\"visitorData\":").append(quote(it)) }
            append("},\"user\":{}}")
            if (fields != null) append(',').append(fields)
            append('}')
        }
        val url = BASE + endpoint + (if (endpoint.contains('?')) "&" else "?") + "prettyPrint=false"
        val request = Request.Builder().url(url)
            .post(body.toRequestBody(JSON))
            .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36")
            .header("Origin", "https://music.youtube.com")
            .header("Referer", "https://music.youtube.com/")
            .header("X-YouTube-Client-Name", "67")
            .header("X-YouTube-Client-Version", version)
            .apply { visitor?.let { header("X-Goog-Visitor-Id", it) } }
            .build()
        val call = http.newCall(request)
        val text = kotlinx.coroutines.suspendCancellableCoroutine<String?> { cont ->
            cont.invokeOnCancellation { call.cancel() }
            call.enqueue(object : okhttp3.Callback {
                override fun onFailure(call: okhttp3.Call, e: java.io.IOException) {
                    if (cont.isActive) cont.resumeWith(Result.failure(e))
                }
                override fun onResponse(call: okhttp3.Call, response: okhttp3.Response) {
                    val got = runCatching {
                        response.use { r -> if (!r.isSuccessful) {
                            Log.w(TAG, "$endpoint: HTTP ${r.code}")
                            // (who we are taken for may be what is refused: the next answer gives a new one)
                            if (com.lumera.app.os.NeonOs.active && r.code in REFUSALS) visitor = null
                            null
                        } else r.body?.string() }
                    }
                    if (cont.isActive) cont.resumeWith(got)
                }
            })
        }
        text?.let { YtMusicParse.parse(it) }?.also { root ->
            if (visitor == null) visitor = YtMusicParse.visitorOf(root)
        }
    } catch (e: kotlin.coroutines.cancellation.CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w(TAG, "$endpoint failed: ${e.message}")
        null
    }
}
