package com.lumera.app.youtube

import android.util.Log
import com.lumera.app.youtube.ui.ChannelPictures
import java.util.concurrent.ConcurrentHashMap

/**
 * Neon Tokyo OS: the artists' wide pictures from YouTube Music, for the resting screen behind their
 * song. Asked for once an artist, by their page, and remembered with the channels' faces.
 */
internal object ArtistPictures {
    /** Those whose page has none, this session: not asked again. */
    private val none: MutableSet<String> = ConcurrentHashMap.newKeySet()

    private fun key(artist: String) = "whole:$artist"

    /** [artist]'s wide picture where it is known already. */
    fun known(artist: String): String? = ChannelPictures.of(key(artist))

    fun keep(artist: String, url: String) = ChannelPictures.keep(key(artist), url)

    /** [artist]'s wide picture, asked for if need be (null: they have none, or no answer). */
    suspend fun of(artist: String): String? {
        known(artist)?.let { return it }
        if (!artist.startsWith("UC") || artist in none) return null
        val page = kotlinx.coroutines.withTimeoutOrNull(12_000) { YtPagesKept.read(artist) } ?: return null
        val url = page.banner
        if (url == null) none += artist else keep(artist, url)
        Log.i("NeonYouTube", "artist picture: ${if (url == null) "none" else "found"} for $artist")
        return url
    }

    /** The artists found by name this session ("" for one not found), for songs that name no page of theirs. */
    private val named = ConcurrentHashMap<String, String>()

    /** [known], for a song's own [artist] or the artist called [name]. */
    fun known(artist: String?, name: String): String? =
        artist?.let { known(it) } ?: named[name.trim().lowercase()]?.takeIf { it.isNotEmpty() }?.let { known(it) } ?: known(name.trim().lowercase())

    /**
     * [of], for a song's own [artist], or the artist called [name] when the song came without one
     * (a queue made elsewhere) or with a channel that is no artist's page (a video's uploader).
     */
    suspend fun of(artist: String?, name: String): String? {
        artist?.let { of(it) }?.let { return it }
        val key = name.trim().lowercase()
        if (key.isEmpty()) return null
        val id = named[key] ?: runCatching { YtMusicApi.artistNamed(name) }.getOrElse { if (it is kotlinx.coroutines.CancellationException) throw it else null }.orEmpty()
            // (not found for want of a network is no answer)
            .also { if (it.isNotEmpty() || YtPlayback.onlineNow()) named[key] = it }
        return if (id.isEmpty() || id == artist) null else of(id)?.also { keep(key, it) }
    }
}
