package com.lumera.app.youtube

/**
 * Neon Tokyo OS: which way the music's radio leans, as YouTube Music's own does on a phone (Familiar,
 * Popular, Discover): towards what one plays here, as it comes, or away from all one has heard
 * (critic of an evening with music, 26 Dec, round 2: a radio one could only skip through). Chosen in
 * Now Playing's More and kept.
 */
internal enum class YtSteer(val label: String) {
    AsItComes("As it comes"), Familiar("Familiar"), New("New to me");

    /** What it adds to the radio's own line under the queue. */
    val said: String get() = when (this) { AsItComes -> ""; Familiar -> ", what you know first"; New -> ", only songs new to you" }

    companion object {
        fun of(kept: Int): YtSteer = entries.getOrElse(kept) { AsItComes }

        /**
         * [songs], a radio as YouTube Music gave it, leaning [way]: with [heard] the songs played or liked
         * here and [artists] those one plays, by [artistOf]'s name of them. Familiar brings those
         * forward, one in four of the others left between them, or it would be a list and no radio; New
         * leaves out each song heard and lets the artists one plays come last. Too few left and it is
         * as it came.
         */
        fun lean(songs: List<YtVideo>, way: YtSteer, heard: Set<String>, artists: Set<String>, artistOf: (YtVideo) -> String): List<YtVideo> = when (way) {
            AsItComes -> songs
            Familiar -> {
                val (known, other) = songs.partition { it.id in heard || artistOf(it) in artists }
                val out = ArrayList<YtVideo>(songs.size)
                val rest = ArrayDeque(other)
                known.forEachIndexed { i, v -> out += v; if (i % 3 == 2) rest.removeFirstOrNull()?.let { out += it } }
                out + rest
            }
            New -> {
                val fresh = songs.filterNot { it.id in heard }
                val (known, other) = fresh.partition { artistOf(it) in artists }
                if (fresh.size < 3) songs else other + known
            }
        }
    }
}
