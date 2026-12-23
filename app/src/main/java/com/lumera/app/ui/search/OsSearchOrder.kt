package com.lumera.app.ui.search

import com.lumera.app.data.model.stremio.MetaItem

/**
 * Neon Tokyo OS: the titles a search found, films and series together. The addons answer per
 * kind, films first, so every film came before any series and "dune" filled its first row with
 * Dune Drifter and Dune Warriors while Dune: Prophecy waited below them (critic film round 23).
 * Now a title of that very name stands first, then two films for each series, each list in the
 * order its addon ranked it, the rest of the longer one after.
 */
internal fun osMixKinds(found: List<MetaItem>, query: String): List<MetaItem> {
    fun plain(t: String) = t.trim().lowercase().replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim()
    val q = plain(query)
    val (named, rest) = found.partition { q.isNotEmpty() && plain(it.name) == q }
    val films = ArrayDeque(rest.filter { it.type == "movie" })
    val shows = ArrayDeque(rest.filter { it.type == "series" || it.type == "anime" })
    val other = rest.filter { it.type != "movie" && it.type != "series" && it.type != "anime" }
    val mixed = ArrayList<MetaItem>(found.size)
    mixed += named
    while (films.isNotEmpty() || shows.isNotEmpty()) {
        repeat(2) { films.removeFirstOrNull()?.let(mixed::add) }
        shows.removeFirstOrNull()?.let(mixed::add)
    }
    mixed += other
    return mixed
}
