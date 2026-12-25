package com.lumera.app.livetv

import android.content.Context
import com.lumera.app.data.tmdb.TmdbMetadataService
import com.lumera.app.data.tmdb.TmdbTitleHit
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent

/** TMDB for Live TV, which Hilt does not build: a programme's own film or series page. */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface OsTitleLookupEntryPoint {
    fun tmdb(): TmdbMetadataService
}

/**
 * Neon Tokyo OS: the film or series a guide programme is, so the channel menu can open its page
 * (the guide joined to the catalog both ways, as Google TV and Plex do: the title page already
 * said "On TV Fri 21:00", critic film round 34).
 */
internal suspend fun osFindTitle(context: Context, name: String): TmdbTitleHit? = runCatching {
    EntryPointAccessors.fromApplication(context.applicationContext, OsTitleLookupEntryPoint::class.java).tmdb().findTitle(name)
}.getOrNull()

/**
 * The page opened from a Live TV airing ("About the film" in the channel menu): its On TV button
 * takes the first focus, not Play, so its hint offers the airing (record or remind) the viewer
 * came from, not a film's sources (critic film round 53). Read once by the page, then cleared.
 */
internal object OsTitleEntry {
    @Volatile
    var fromLive: String? = null
}
