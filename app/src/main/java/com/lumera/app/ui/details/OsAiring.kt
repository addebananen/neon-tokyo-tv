package com.lumera.app.ui.details

import com.lumera.app.data.model.stremio.MetaVideo
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.util.Locale

/**
 * Neon Tokyo OS: a series' next episode to come out, or one just out, from its own episode list,
 * for the facts line of its page and of Home's hero ("S2 E5 on Friday", "New episode"; critic
 * film round 21: nothing said when a running series goes on).
 */
internal data class OsAiring(val season: Int, val episode: Int, val line: String, val justOut: Boolean, val date: LocalDate? = null)

internal fun osNextAiring(videos: List<MetaVideo>?, today: LocalDate = LocalDate.now()): OsAiring? {
    val dated = videos.orEmpty().filter { it.season > 0 && it.episode > 0 }.mapNotNull { v ->
        val day = v.released?.trim()?.take(10)?.takeIf { it.length == 10 } ?: return@mapNotNull null
        runCatching { LocalDate.parse(day) }.getOrNull()?.let { v to it }
    }
    if (dated.isEmpty()) return null
    val next = dated.filter { it.second.isAfter(today) }.minWithOrNull(compareBy({ it.second }, { it.first.season }, { it.first.episode }))
    if (next != null) {
        val (v, date) = next
        val days = ChronoUnit.DAYS.between(today, date)
        // (a date far off is a guess the catalogs make: said only within four months)
        if (days > 120) return null
        val words = when {
            days == 1L -> "tomorrow"
            days < 7 -> "on " + date.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.ENGLISH)
            else -> "on " + date.format(DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH))
        }
        return OsAiring(v.season, v.episode, "S${v.season} E${v.episode} $words", justOut = false, date = date)
    }
    val recent = dated
        .filter { ChronoUnit.DAYS.between(it.second, today) in 0..6 }
        .maxWithOrNull(compareBy({ it.second }, { it.first.season }, { it.first.episode }))
        ?: return null
    return OsAiring(recent.first.season, recent.first.episode, "New episode", justOut = true)
}

/**
 * The episodes a random pick is made from (Neon Tokyo OS, a series page's "Play a random
 * episode"): those out by [today] not yet seen, or, every one seen, all of them out. An episode
 * with no date counts as out; specials (season 0) never count.
 */
internal fun osShufflePool(videos: List<MetaVideo>?, today: LocalDate = LocalDate.now(), seen: (Int, Int) -> Boolean): List<MetaVideo> {
    val out = videos.orEmpty().filter { v ->
        v.season > 0 && v.episode > 0 && (v.released?.trim()?.take(10)?.takeIf { it.length == 10 }
            ?.let { d -> runCatching { !LocalDate.parse(d).isAfter(today) }.getOrDefault(true) } ?: true)
    }
    return out.filterNot { seen(it.season, it.episode) }.ifEmpty { out }
}

/**
 * The episodes just before [season] [episode] that have a story, oldest first, at most [most]:
 * "Story so far" for coming back to a series after a while (critic film round 29, as Apple TV
 * and Prime Video recap). Specials (season 0) are left out; a first episode of a later season
 * looks back on the last of the season before.
 */
internal fun osStoryBefore(videos: List<MetaVideo>?, season: Int, episode: Int, most: Int = 3): List<MetaVideo> =
    videos.orEmpty()
        .filter { v ->
            v.season > 0 && v.episode > 0 && !v.overview.isNullOrBlank() &&
                (v.season < season || (v.season == season && v.episode < episode))
        }
        .distinctBy { it.season to it.episode }
        .sortedWith(compareBy({ it.season }, { it.episode }))
        .takeLast(most)
