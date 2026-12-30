package com.lumera.app.data.trakt

/**
 * What a sync of the watchlist does, told from the titles [of] it finds here, on Trakt now, and on
 * Trakt at the sync before (three lists, so "taken off there" is not mistaken for "never came there").
 */
internal class TraktListChanges(
    /** On Trakt, not here: to be put on the list here. */
    val pull: Set<String>,
    /** Here, and taken off on Trakt since the last sync: to leave the list here. */
    val drop: Set<String>,
    /** Here, and never seen on Trakt: to be sent there. */
    val send: Set<String>
) {
    companion object {
        /** [toRemove]: taken off here, and Trakt not told yet. Only IMDb ids can be matched with Trakt's. */
        fun of(local: List<String>, onTrakt: Set<String>, seen: Set<String>, toRemove: Set<String>): TraktListChanges {
            val here = local.toSet()
            val missing = here.filterTo(LinkedHashSet()) { it.startsWith("tt") && it !in onTrakt }
            return TraktListChanges(
                pull = onTrakt.filterTo(LinkedHashSet()) { it !in here && it !in toRemove },
                drop = missing.filterTo(LinkedHashSet()) { it in seen },
                send = missing.filterTo(LinkedHashSet()) { it !in seen }
            )
        }
    }
}
