package com.lumera.app.domain

import com.lumera.app.data.model.stremio.MetaVideo

/**
 * Tracking ID for watch history. Always uses seriesId:season:episode format
 * so that LIKE prefix queries ("seriesId:%") reliably find episode progress
 * regardless of what format the addon uses for episode.id.
 */
fun episodePlaybackId(seriesId: String, episode: MetaVideo): String {
    return "$seriesId:${episode.season}:${episode.episode}"
}

/**
 * Stream fetch ID. Uses the addon's original episode.id for stream endpoint
 * compatibility, falling back to the constructed format if episode.id is empty.
 */
fun episodeStreamId(seriesId: String, episode: MetaVideo): String {
    return episode.id.ifBlank { "$seriesId:${episode.season}:${episode.episode}" }
}

/**
 * The series an episode's [playbackId] ("tt0944947:1:2") is kept under: the one its next episode is
 * kept under too. The page's own id ([pageId]) may be another one's ("tmdb:1399"), and with it the
 * next episode was kept as another series'. [pageId] when it isn't an episode's.
 */
fun seriesIdOf(playbackId: String, pageId: String): String {
    if (playbackId.startsWith("$pageId:")) return pageId
    val parts = playbackId.split(":")
    if (parts.size < 3 || parts.takeLast(2).any { it.toIntOrNull() == null }) return pageId
    return parts.dropLast(2).joinToString(":")
}

/**
 * The season and episode of [playbackId], kept under [seriesId] ("tt0944947:1:2", and the older
 * "tt0944947:1:2:0" with the stream's number last). Read after the series' own id, which may hold
 * numbers itself: "kitsu:7442:1:3" was taken for episode 1 of season 7442, so an anime's episodes
 * were never marked as seen.
 */
fun seasonEpisodeOf(seriesId: String, playbackId: String): Pair<Int, Int>? {
    if (!playbackId.startsWith("$seriesId:")) return null
    val rest = playbackId.substring(seriesId.length + 1).split(":")
    val season = rest.getOrNull(0)?.toIntOrNull() ?: return null
    val episode = rest.getOrNull(1)?.toIntOrNull() ?: return null
    return season to episode
}

fun episodeDisplayTitle(episode: MetaVideo): String {
    val season = episode.season.takeIf { it > 0 } ?: 1
    val number = episode.episode.takeIf { it > 0 } ?: 1
    return "S${season}:E${number} - ${episode.title}"
}

/**
 * What the app opens on when Android brings it back in a new process: not the player, where the old
 * film would start by itself, hours later and with nothing around it. Its page instead, or the menu
 * when there is none.
 */
fun viewInNewProcess(view: String, titleId: String): String = when {
    view != "player" -> view
    titleId.isNotBlank() -> "details"
    else -> "menu"
}

fun findNextEpisode(
    seriesId: String,
    currentPlaybackId: String,
    episodes: List<MetaVideo>
): MetaVideo? {
    if (episodes.isEmpty()) return null
    // Only consider regular episodes (season > 0 and episode > 0)
    val regular = episodes.filter { it.season > 0 && it.episode > 0 }
    if (regular.isEmpty()) return null
    val sorted = regular.sortedWith(
        compareBy<MetaVideo> { it.season }
            .thenBy { it.episode }
    )
    var currentIndex = sorted.indexOfFirst {
        episodePlaybackId(seriesId, it) == currentPlaybackId
    }
    // Fallback: match by season/episode numbers for old-format playback IDs
    if (currentIndex < 0) {
        val parts = currentPlaybackId.split(":")
        if (parts.size >= 3) {
            val s = parts[parts.lastIndex - 1].toIntOrNull()
            val e = parts.last().toIntOrNull()
            if (s != null && e != null) {
                currentIndex = sorted.indexOfFirst { it.season == s && it.episode == e }
            }
        }
    }
    if (currentIndex < 0 || currentIndex >= sorted.lastIndex) return null
    return sorted[currentIndex + 1]
}
