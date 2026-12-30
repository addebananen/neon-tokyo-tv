package com.lumera.app.youtube


/**
 * Neon Tokyo OS: the record a song is on, whole: what Now Playing says of it ("5 of 12"), the way to
 * it from Related, and whether the song playing is its last (critic of an evening with music, 26 Dec:
 * a record played from its page said nothing of where in it one was, nor that it was about to end).
 */
internal object YtRecord {
    /** [at]: which of its songs, from 1 (0: not found among them). */
    class Of(val id: String, val page: YtMusicApi.MusicPage, val at: Int) {
        val songs get() = page.songs.size
        val last get() = at > 0 && at == songs
    }

    private fun of(id: String, page: YtMusicApi.MusicPage, song: YtVideo): Of {
        val i = page.songs.indexOfFirst { it.id == song.id }.takeIf { it >= 0 }
            // (the same song under another id: its video, or the take a radio gave)
            ?: page.songs.indexOfFirst { SongMatch.same(it.title, listOf(it.channel.ifBlank { page.artist }), song.title) }
        return Of(id, page, i + 1)
    }

    /** What is known of [song]'s record now, asking nothing. */
    fun known(song: YtVideo): Of? {
        val id = YtMusicApi.albumOf(song.id) ?: return null
        val page = YtPagesKept.musicPage(id)?.page as? YtMusicApi.MusicPage ?: return null
        return of(id, page, song)
    }

    /** [song]'s record, its page read when it isn't kept. */
    suspend fun find(song: YtVideo): Of? {
        known(song)?.let { return it }
        val id = YtMusicApi.albumOf(song.id) ?: return null
        val page = YtPagesKept.read(id) ?: return null
        // (told, as the album's own line is: what is drawn from [known] is drawn again)
        YtMusicApi.albumNews.value++
        return of(id, page, song)
    }

    /** Whether the record itself is what plays: the song before or after is on it too. */
    fun playing(s: YtNowPlaying): Boolean {
        val id = s.video?.let { YtMusicApi.albumOf(it.id) } ?: return false
        return s.upNext.firstOrNull()?.let { YtMusicApi.albumOf(it.id) } == id || s.history.firstOrNull()?.let { YtMusicApi.albumOf(it.id) } == id
    }
}
