package com.lumera.app.ui.search

import com.lumera.app.data.model.stremio.MetaItem

/**
 * Neon Tokyo OS: the titles a search found, films and series together. The addons answer per
 * kind, films first, so every film came before any series and "dune" filled its first row with
 * Dune Drifter and Dune Warriors while Dune: Prophecy waited below them (critic film round 23).
 * Now the first title of that very name with a poster stands first ("Breaking Bad" over El
 * Camino), then two films for each series, each list in the order its addon ranked it, the rest
 * of the longer one after. Only one: every "Dune" first put a 1989 film no one knows second, and
 * a posterless series called "Zendaya" over the actor herself (critic film round 24).
 */
internal fun osMixKinds(found: List<MetaItem>, query: String): List<MetaItem> {
    fun plain(t: String) = t.trim().lowercase().replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim()
    val q = plain(query)
    // (with a poster and an IMDb rating: a series called "Zendaya" whose poster address led
    // nowhere still stood over the actor herself, critic film round 24)
    // (and where the title that would stand first does not have the word at all, the one of that name
    // or that begins with it does, rated or not: "zen" crowned Mutiny, with Zen fifth, critic film
    // round 70. A name that is a person's is still the person's: [osPersonFirst])
    val named = found.firstOrNull { q.isNotEmpty() && plain(it.name) == q && !it.poster.isNullOrBlank() && osRated(it) } ?: run {
        val first = found.firstOrNull { it.type == "movie" } ?: found.firstOrNull()
        val shown = found.filter { !it.poster.isNullOrBlank() }
        if (q.isEmpty() || first == null || " ${plain(first.name)}".contains(" $q")) null
        else shown.firstOrNull { plain(it.name) == q } ?: shown.firstOrNull { plain(it.name).startsWith("$q ") } ?: shown.firstOrNull { plain(it.name).startsWith(q) }
    }
    val rest = if (named == null) found else found.filter { it !== named }
    val films = ArrayDeque(rest.filter { it.type == "movie" })
    val shows = ArrayDeque(rest.filter { it.type == "series" || it.type == "anime" })
    val other = rest.filter { it.type != "movie" && it.type != "series" && it.type != "anime" }
    val mixed = ArrayList<MetaItem>(found.size)
    if (named != null) mixed += named
    while (films.isNotEmpty() || shows.isNotEmpty()) {
        repeat(2) { films.removeFirstOrNull()?.let(mixed::add) }
        shows.removeFirstOrNull()?.let(mixed::add)
    }
    mixed += other
    return mixed
}

/**
 * [shown] as it stands, and after it what [found] has that is not there yet: a search's titles come
 * source by source, and none that is on the page moves for a later one.
 */
internal fun osGrown(shown: List<MetaItem>, found: List<MetaItem>): List<MetaItem> {
    if (shown.isEmpty()) return found
    fun known(m: MetaItem) = "${m.type}|${m.name.trim().lowercase()}|${m.releaseInfo?.take(4).orEmpty()}"
    val ids = shown.mapTo(HashSet()) { it.id }
    val names = shown.mapTo(HashSet()) { known(it) }
    return shown + found.filter { it.id !in ids && (it.releaseInfo.isNullOrBlank() || known(it) !in names) }
}

/** A title the world has rated: an IMDb rating that says something ("0" or "0.0" does not). */
internal fun osRated(item: MetaItem): Boolean =
    item.imdbRating?.trim()?.toDoubleOrNull()?.let { it > 0.0 } == true
