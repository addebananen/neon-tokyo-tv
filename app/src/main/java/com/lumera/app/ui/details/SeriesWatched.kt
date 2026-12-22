package com.lumera.app.ui.details

import com.lumera.app.data.model.stremio.MetaVideo

/**
 * The episodes of a series that are out by [today] (an episode with no date counts as out), one
 * per season and number, specials (season 0) left out: what "Mark series watched" marks.
 */
internal fun airedEpisodes(videos: List<MetaVideo>?, today: java.time.LocalDate = java.time.LocalDate.now()): List<MetaVideo> =
    videos.orEmpty()
        .filter { it.season > 0 && it.episode > 0 }
        .filter { ep ->
            val day = ep.released?.take(10)?.takeIf { it.length == 10 }
            val date = day?.let { runCatching { java.time.LocalDate.parse(it) }.getOrNull() }
            date == null || !date.isAfter(today)
        }
        .distinctBy { it.season to it.episode }
        .sortedWith(compareBy({ it.season }, { it.episode }))

/** True when every episode out so far is watched (and there is at least one). */
internal fun seriesAllWatched(videos: List<MetaVideo>?, watched: (season: Int, episode: Int) -> Boolean): Boolean {
    val aired = airedEpisodes(videos)
    return aired.isNotEmpty() && aired.all { watched(it.season, it.episode) }
}

/**
 * The episodes out so far up to and including [season] x [episode], in order: what "Mark watched
 * up to here" on an episode marks (hold OK on it, Neon Tokyo OS).
 */
internal fun episodesUpTo(
    videos: List<MetaVideo>?,
    season: Int,
    episode: Int,
    today: java.time.LocalDate = java.time.LocalDate.now()
): List<MetaVideo> = airedEpisodes(videos, today).filter { it.season < season || (it.season == season && it.episode <= episode) }
