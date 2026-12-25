package com.lumera.app.youtube

/**
 * Neon Tokyo OS, signed in: which of the account's playlists a card or a row of the Library stands
 * for, so what is in it can be taken out of it where it is seen, and a list's own card can play,
 * shuffle or let go of it (critic of the signed-in evening, 25 Dec: a video kept in Watch later from
 * the TV had no way out of it on the TV).
 */
internal object YtLists {
    const val LATER = "WL"
    const val LIKES = "LL"
    /** What was watched: no playlist of YouTube's, but a list a card can leave all the same. */
    const val HISTORY = "history"
    /** A page of every channel followed ([YtModel.allChannels]), by its row's type. */
    const val CHANNELS_TYPE = 9_098_000

    /** [channels] from A to Z as they are read, big and small letters and accents alike, on one page. */
    fun aToZ(channels: List<YtVideo>): YtRow {
        val by = java.text.Collator.getInstance().apply { strength = java.text.Collator.PRIMARY }
        return YtRow("All channels", channels.distinctBy { it.channelId ?: it.id.ifEmpty { it.key } }.sortedWith(compareBy(by) { v: YtVideo -> v.title.trim() }), null, CHANNELS_TYPE)
    }

    /** Past this much of it, a video counts as watched ("Clear watched"). */
    const val WATCHED = 90

    /** The id of the playlist [card] stands for ("PL…", "WL"), however YouTube wrote it on the card; null: none. */
    fun idOf(card: YtVideo): String? =
        if (card.kind != YtVideo.Kind.Playlist) null
        else sequenceOf(card.playlistId, card.channelId, card.id).mapNotNull { plain(it) }.firstOrNull()

    /** "VLPLx…" as "PLx…"; null for what is no playlist's id. */
    fun plain(id: String?): String? = id?.trim()?.removePrefix("VL")?.takeIf { it == LATER || it == LIKES || (it.length > 12 && (it.startsWith("PL") || it.startsWith("FL") || it.startsWith("OLAK5uy_"))) }

    /** Whether [list] is one of YouTube's own two, which can be emptied but not renamed or deleted. */
    fun fixed(list: String): Boolean = list == LATER || list == LIKES || list == HISTORY

    /**
     * The Library's [rows], each told which playlist it shows: by the list its videos say they are
     * in, else by the one card of [cards] with its name. Two lists of one name are told apart by the
     * first alone: a video is never taken out of a list that is only a guess.
     */
    fun named(rows: List<YtRow>, cards: List<YtVideo>): List<YtRow> {
        val byName = cards.mapNotNull { c -> idOf(c)?.let { c.title.trim() to it } }.groupBy({ it.first }, { it.second }).mapValues { it.value.distinct().singleOrNull() }
        return rows.map { r ->
            if (r.list != null || r.items.isEmpty()) return@map r
            val said = r.items.map { plain(it.playlistId) }.distinct().singleOrNull()
            val id = said ?: byName[r.title.trim()] ?: return@map r
            r.copy(list = id)
        }
    }

    /** Whether [card] of the account's history can be taken out of it: with the key YouTube sent for that. */
    fun canForget(card: YtVideo): Boolean = card.raw?.feedbackToken != null || YtEngine.standIn != null

    /**
     * [s] with [more] of the list that plays queued behind it; [mixed]: among what is still to come,
     * but for the next one, which may be in the player already, and what was queued by [hand].
     */
    fun withMore(s: YtNowPlaying, more: List<YtVideo>, mixed: Boolean, hand: Set<String>): YtNowPlaying {
        val own = s.upNext.take(s.queued)
        val there = own.mapTo(HashSet()) { it.id }.also { ids -> s.video?.let { ids += it.id } }
        val new = more.filter { it.id !in there }
        if (new.isEmpty()) return s
        val lead = if (mixed) (own.indexOfLast { it.id in hand } + 1).coerceAtLeast(1).coerceAtMost(own.size) else own.size
        val list = own.take(lead) + if (mixed) (own.drop(lead) + new).shuffled() else new
        val ids = new.mapTo(HashSet()) { it.id }
        return s.copy(upNext = list + s.upNext.drop(s.queued).filterNot { it.id in ids }, queued = list.size)
    }

    /** [row] once [c] is done: without what was taken out of it; null when it is the list that went. The same row when it isn't its. */
    fun after(row: YtRow, c: YtChange): YtRow? {
        fun without(id: String) = if (row.items.none { it.id == id }) row else row.copy(items = row.items.filterNot { it.id == id })
        return when (c) {
            is YtChange.Listed -> if (row.list == c.list && !c.on) without(c.videoId) else row
            is YtChange.Liked -> if (row.list == LIKES && !c.on) without(c.video.id) else row
            is YtChange.Dropped -> if (row.list == c.list) null else row
            is YtChange.Subscribed -> if (row.type == CHANNELS_TYPE && !c.on && row.items.any { (it.channelId ?: it.id) == c.channelId }) row.copy(items = row.items.filterNot { (it.channelId ?: it.id) == c.channelId }) else row
            YtChange.Lists -> row
        }
    }

    /** What of [row] has been seen to its end. */
    fun watched(row: YtRow?): List<YtVideo> = row?.items.orEmpty().filter { it.playable && it.watchedPercent >= WATCHED }
}

/** Neon Tokyo OS, signed in: the followed channels with something new, as YouTube's own list marks them. */
internal object YtChannelNews {
    /** Whether the followed channel of [card] has something new since it was last opened, as YouTube says it. */
    fun hasNews(card: YtVideo): Boolean = opened[card.key] != true && (card.raw?.hasNewContent() == true || YtEngine.standIn?.hasNews(card.id) == true)

    /** The followed channels opened from their cards here since YouTube said they had something new, by their cards' keys. */
    val opened = androidx.compose.runtime.mutableStateMapOf<String, Boolean>()
}
