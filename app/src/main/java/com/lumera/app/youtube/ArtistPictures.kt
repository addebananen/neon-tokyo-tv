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
        val page = kotlinx.coroutines.withTimeoutOrNull(12_000) { YtMusicApi.page(artist) } ?: return null
        val url = page.banner
        if (url == null) none += artist else keep(artist, url)
        Log.i("NeonYouTube", "artist picture: ${if (url == null) "none" else "found"} for $artist")
        return url
    }
}
