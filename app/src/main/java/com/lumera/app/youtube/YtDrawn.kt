package com.lumera.app.youtube

/**
 * Neon Tokyo OS: the song Shuffle or Radio will begin with, drawn as the button takes the focus and its
 * streams asked for: drawn at the press it was always a cold one, and the music began with a silence
 * (critic round 80). Used once; the next press has a song of its own.
 */
internal object YtDrawn {
    private var song: YtVideo? = null
    private var at = 0L

    /** One of [songs], never one disliked, asked for ahead. */
    fun draw(songs: List<YtVideo>) {
        val nope = MusicListens.disliked()
        val s = songs.filter { it.playable && it.id !in nope }.randomOrNull() ?: return
        song = s
        at = android.os.SystemClock.elapsedRealtime()
        YtPlayback.warm(s)
    }

    /** The one drawn, when it is of [songs]. */
    fun take(songs: List<YtVideo>): YtVideo? {
        val s = song?.takeIf { android.os.SystemClock.elapsedRealtime() - at < 15 * 60_000L } ?: return null
        song = null
        return songs.firstOrNull { it.id == s.id }
    }
}
