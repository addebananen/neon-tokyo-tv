package com.lumera.app.ui.search

import com.lumera.app.launcher.InstalledApp
import org.junit.Assert.assertEquals
import org.junit.Test

/** The OS search's app line: which apps a few typed letters find, and in what order. */
class OsSearchAppsTest {
    private val apps = listOf(
        InstalledApp("com.spotify.tv.android", "Spotify", null),
        InstalledApp("com.google.android.youtube.tv", "YouTube", null),
        InstalledApp("com.google.android.youtube.tvmusic", "YouTube Music", null),
        InstalledApp("org.videolan.vlc", "VLC", null),
        InstalledApp("com.netflix.ninja", "Netflix", null),
        InstalledApp("com.retroarch", "RetroArch", null),
        InstalledApp("tv.twitch.android.app", "Twitch: Live Streams", null)
    )

    @Test
    fun startsOfNamesAndWordsMatch() {
        assertEquals(listOf("Spotify"), appMatches(apps, "spo").map { it.name })
        assertEquals(listOf("YouTube Music"), appMatches(apps, "mus").map { it.name })
        assertEquals(listOf("Twitch: Live Streams"), appMatches(apps, "live").map { it.name })
    }

    @Test
    fun theWholeNameFirstThenTheShorter() {
        assertEquals(listOf("YouTube", "YouTube Music"), appMatches(apps, "you").map { it.name })
    }

    @Test
    fun oneLetterOrTheMiddleOfAWordFindsNothing() {
        assertEquals(emptyList<String>(), appMatches(apps, "s").map { it.name })
        assertEquals(emptyList<String>(), appMatches(apps, "flix").map { it.name })
        assertEquals(emptyList<String>(), appMatches(apps, "  ").map { it.name })
    }
}
