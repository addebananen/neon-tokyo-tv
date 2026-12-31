package com.lumera.app.youtube

import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.takeWhile
import kotlinx.coroutines.launch

/**
 * Neon Tokyo OS: the pages opened last, as they stood, and what the cards that open pages know of
 * them. Back to an artist from one of their songs is back to where one was, not to grey shapes and
 * the page's top; an album opened again is there at once, read afresh behind it; one opened for the
 * first time begins with its card's own cover and name (gap critic 2's ninth move, 25 Dec).
 *
 * In memory only, and let go with the account ([YtModel.resetAll]).
 */
internal object YtPagesKept {
    class Kept(val at: Long, val page: Any)

    /** An artist's or an album's page is light; a channel's rows carry YouTube's own cards with them. */
    private const val MUSIC = 40
    private const val CHANNELS = 10
    private const val LISTS = 12
    private const val CARDS = 80
    /** Younger than this, a page opened again is shown as it is. */
    private const val FRESH_MS = 3 * 60_000L
    /** A list can have been changed from here a moment ago: only one read ahead just now is shown as it is. */
    private const val LIST_MS = 20_000L

    private class Last<V>(private val most: Int) : LinkedHashMap<String, V>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, V>?): Boolean = size > most
    }

    private val music = Last<Kept>(MUSIC)
    private val channels = Last<Kept>(CHANNELS)
    private val lists = Last<Kept>(LISTS)
    private val cards = Last<YtVideo>(CARDS)

    /** A channel's page: its rows, its latest uploads when they stood in for it, and the orders it can be sorted in. */
    class Channel(
        val rows: List<YtRow>, val uploads: YtRow?, val sorts: List<Pair<String, com.liskovsoft.mediaserviceinterfaces.data.MediaGroup>>,
        /** the order picked and its videos, for coming back to it */
        val pick: Int, val sorted: YtRow?
    )

    @Synchronized fun musicPage(id: String): Kept? = music[id]

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    /** The pages being read now, so one asked for while its card was rested on is not asked for twice. */
    private val going = HashMap<String, Deferred<YtMusicApi.MusicPage?>>()
    private val asked = ArrayDeque<Long>()
    /** CI hook: a page is this long in coming (ms), so what stands there meanwhile can be pictured. */
    @Volatile var holdForTest = 0L
    /** Whose pages these are: one that lands after the account changed is not kept. */
    private var turn = 0
    private var clearedAt = 0L

    /** The first hundred songs of a long playlist still being read. */
    private val firsts = HashMap<String, kotlinx.coroutines.flow.MutableStateFlow<YtMusicApi.MusicPage?>>()

    @Synchronized private fun ask(id: String): Deferred<YtMusicApi.MusicPage?> = going[id] ?: run {
        val mine = turn
        val first = kotlinx.coroutines.flow.MutableStateFlow<YtMusicApi.MusicPage?>(null)
        firsts[id] = first
        scope.async {
            try {
                val until = android.os.SystemClock.elapsedRealtime() + holdForTest
                while (holdForTest > 0L && android.os.SystemClock.elapsedRealtime() < until) kotlinx.coroutines.delay(50)
                runCatching { YtMusicApi.page(id) { first.value = it } }.getOrNull()?.also { p ->
                    // (one cut short doesn't take a longer one's place; critic round 76)
                    synchronized(this@YtPagesKept) { if (mine == turn && !(p.cut && ((music[id]?.page as? YtMusicApi.MusicPage)?.songs?.size ?: 0) > p.songs.size)) music[id] = Kept(System.currentTimeMillis(), p) }
                }
            } finally {
                synchronized(this@YtPagesKept) { if (mine == turn) { going.remove(id); firsts.remove(id) } }
            }
        }.also { going[id] = it }
    }

    // ── a channel's page and a playlist's, read while their cards are rested on (critic round 72) ──
    private val channelsGoing = HashMap<String, Coming>()

    /**
     * A channel's page on its way: what has come of it so far, and all of it. Opened meanwhile it
     * waited for the last of its sixteen rows, longer than one never read ahead (critic round 73).
     */
    class Coming(val rows: kotlinx.coroutines.flow.MutableStateFlow<List<YtRow>>, val whole: Deferred<Channel?>)
    private val listsGoing = HashMap<String, Deferred<YtRow?>>()

    /** The channel page asked for while its card was rested on, if it is still on its way. */
    @Synchronized fun channelComing(id: String): Coming? = channelsGoing[id]

    private fun askChannel(id: String): Coming = channelsGoing[id] ?: run {
        val mine = turn
        val soFar = kotlinx.coroutines.flow.MutableStateFlow<List<YtRow>>(emptyList())
        Coming(soFar, scope.async {
            try {
                val at = System.currentTimeMillis()
                val rows = ArrayList<YtRow>()
                runCatching { kotlinx.coroutines.withTimeoutOrNull(15_000) { YtEngine.channel(id).takeWhile { rows.size < 16 }.collect { rows += it; soFar.value = rows.take(16) } } }
                if (rows.isEmpty()) null
                else Channel(rows.take(16), null, emptyList(), 0, null).also { c -> synchronized(this@YtPagesKept) { if (mine == turn) channels[id] = Kept(at, c) } }
            } finally {
                synchronized(this@YtPagesKept) { if (mine == turn) channelsGoing.remove(id) }
            }
        }).also { channelsGoing[id] = it }
    }

    private fun firstOf(rows: List<YtRow>): List<YtVideo>? = rows.firstOrNull { r -> r.items.count { it.playable } >= 3 }?.items?.filter { it.playable }

    /**
     * The first row of videos on the channel [id]'s page, as it was kept or as it comes: "More from" over
     * what plays came last of its rows and moved the ones under it (critic round 73).
     */
    suspend fun channelFirst(id: String): List<YtVideo> {
        val coming = synchronized(this) {
            channels[id]?.takeIf { fresh(it, back = false) }?.let { return firstOf((it.page as Channel).rows).orEmpty() }
            askChannel(id)
        }
        return kotlinx.coroutines.withTimeoutOrNull(8_000) {
            while (firstOf(coming.rows.value) == null && !coming.whole.isCompleted) kotlinx.coroutines.delay(60)
            firstOf(coming.rows.value)
        }.orEmpty()
    }

    /** The channel [id] of what plays: its page read ahead, for "More from" and for the way to it. */
    @Synchronized fun warmChannel(id: String) {
        if (!id.startsWith("UC") || !YtPlayback.onlineNow() || id in channelsGoing || channels[id]?.let { fresh(it, back = false) } == true) return
        Log.i("NeonYouTube", "page: channel $id read ahead, its video plays")
        askChannel(id)
    }

    /** What [card]'s list is kept under. */
    fun listKey(card: YtVideo): String? = (YtLists.idOf(card) ?: card.playlistId ?: card.id).takeIf { it.isNotBlank() }

    /** The playlist behind [card], as YouTube opens it: the read under way when there is one. */
    suspend fun readList(card: YtVideo): YtRow? {
        val key = listKey(card) ?: return YtEngine.open(card)
        return askList(key, card).await()
    }

    @Synchronized private fun askList(key: String, card: YtVideo): Deferred<YtRow?> = listsGoing[key] ?: run {
        val mine = turn
        val list = YtLists.idOf(card)
        scope.async {
            try {
                val at = System.currentTimeMillis()
                runCatching { YtEngine.open(card) }.getOrNull()?.let { if (list != null) it.copy(list = list) else it }
                    ?.also { r -> if (r.items.isNotEmpty() && mine == turn) keep(key, Kept(at, r)) }
            } finally {
                synchronized(this@YtPagesKept) { if (mine == turn) listsGoing.remove(key) }
            }
        }.also { listsGoing[key] = it }
    }

    /** [card], a channel's or a playlist's of YouTube's, is rested on: its page read ahead, ten a minute at most (false: that many, ask again). */
    private fun warmYouTube(card: YtVideo): Boolean {
        val now = android.os.SystemClock.elapsedRealtime()
        while (askedYt.isNotEmpty() && now - askedYt.first() > 60_000L) askedYt.removeFirst()
        if (askedYt.size >= 10) return false
        if (card.kind == YtVideo.Kind.Channel) {
            val id = (card.channelId ?: card.id).takeIf { it.startsWith("UC") } ?: return true
            if (id in channelsGoing || channels[id]?.let { fresh(it, back = false) } == true) return true
            askedYt.addLast(now)
            Log.i("NeonYouTube", "page: channel $id read ahead, its card is rested on")
            askChannel(id)
        } else if (card.kind == YtVideo.Kind.Playlist && card.raw != null && YtLocalLists.keyOfCard(card.id) == null) {
            val key = listKey(card) ?: return true
            if (key in listsGoing || lists[key]?.let { fresh(it, back = false, list = true) } == true) return true
            askedYt.addLast(now)
            Log.i("NeonYouTube", "page: list $key read ahead, its card is rested on")
            askList(key, card)
        }
        return true
    }
    private val askedYt = ArrayDeque<Long>()

    /** An album's, a playlist's or an artist's page, kept once it comes. */
    suspend fun read(id: String): YtMusicApi.MusicPage? = ask(id).await()

    /** [read], with a long playlist's first hundred songs given to [first] as soon as they are here: the page stood empty until the last of five parts (critic round 74). */
    suspend fun read(id: String, first: (YtMusicApi.MusicPage) -> Unit): YtMusicApi.MusicPage? = kotlinx.coroutines.coroutineScope {
        val (whole, part) = synchronized(this@YtPagesKept) { ask(id) to firsts[id] }
        val watch = part?.let { launch { it.collect { p -> if (p != null) first(p) } } }
        try { whole.await() } finally { watch?.cancel() }
    }

    /** A card that opens a page of YouTube Music's is rested on: its page read ahead, ten a minute at most (false: that many, ask again). */
    @Synchronized fun warm(card: YtVideo): Boolean {
        if (!com.lumera.app.os.NeonOs.active || card.playable || !YtPlayback.onlineNow()) return true
        if (YtMusicApi.pageOf(card) == null) return warmYouTube(card)
        if (card.id in going) return true
        if (music[card.id]?.let { fresh(it, back = false, list = card.id.startsWith("VL")) } == true) return true
        val now = android.os.SystemClock.elapsedRealtime()
        while (asked.isNotEmpty() && now - asked.first() > 60_000L) asked.removeFirst()
        if (asked.size >= 10) return false
        asked.addLast(now)
        Log.i("NeonYouTube", "page: ${card.id} read ahead, its card is rested on")
        ask(card.id)
        return true
    }

    @Synchronized fun channel(id: String): Kept? = channels[id]
    /** [at]: when it was read, not when it was left. */
    @Synchronized fun keep(id: String, page: Channel, at: Long) { if (at > clearedAt) channels[id] = Kept(at, page) }

    @Synchronized fun list(id: String): Kept? = lists[id]

    /** What was just changed on the account, in the lists kept here too: a video taken out of one stood there again on the way back to it. */
    @Synchronized internal fun changed(c: YtChange) {
        lists.entries.toList().forEach { (id, k) ->
            val r = k.page as? YtRow ?: return@forEach
            val now = YtLists.after(r, c)
            if (now == null) lists.remove(id) else if (now !== r) lists[id] = Kept(k.at, now)
        }
    }
    @Synchronized fun keep(id: String, row: Kept) { if (row.at > clearedAt) lists[id] = row }

    /**
     * Whether [kept] is shown as it is: [back] to it (read afresh, a list that has grown would go
     * back to its first part under the card in focus), or opened again moments later.
     */
    fun fresh(kept: Kept, back: Boolean, list: Boolean = false): Boolean = back || System.currentTimeMillis() - kept.at in 0 until (if (list) LIST_MS else FRESH_MS)

    /** The card a page is opened from: its picture and its words. */
    @Synchronized fun saw(card: YtVideo) { cards[card.id] = card.copy(raw = null) }
    @Synchronized fun card(id: String): YtVideo? = cards[id]

    @Synchronized fun clear() { turn++; clearedAt = System.currentTimeMillis(); going.clear(); firsts.clear(); channelsGoing.clear(); listsGoing.clear(); music.clear(); channels.clear(); lists.clear(); cards.clear() }
}

/**
 * Neon Tokyo OS: whose page a card's "Go to" opens, looked up as its menu comes up rather than once it is
 * pressed: up to six seconds of nothing but a line of words (critic round 73).
 */
internal object YtWhose {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    /** A video's channel, by the video's id. */
    val channel = com.lumera.app.os.OsAhead<String, String>(scope) { id ->
        kotlinx.coroutines.withTimeoutOrNull(6_000) { YtEngine.metadata(YtVideo.bare(id)) }?.channelId?.takeIf { it.isNotBlank() }
    }
    /** YouTube Music's artist of that very name, or the first of "A & B". */
    val artist = com.lumera.app.os.OsAhead<String, YtVideo>(scope) { find(it) }

    private val JOINED = Regex("\\s*(?:,|&|\u00D7|\\bfeat\\.?|\\bft\\.?|/|\\s+(?:x|and|with|vs\\.?)\\s+)\\s*", RegexOption.IGNORE_CASE)
    fun bare(who: String): String = who.substringBefore(" - Topic").trim()

    private suspend fun find(bare: String): YtVideo? = kotlinx.coroutines.coroutineScope {
        val first = bare.split(JOINED).firstOrNull { it.isNotBlank() }?.trim() ?: bare
        // (the joint name's search seldom lists the first of them: asked for both at once, 6 s at most)
        suspend fun named(name: String) = kotlinx.coroutines.withTimeoutOrNull(6_000) { runCatching { YtMusicApi.searchKind(name, -4) }.getOrNull() }.orEmpty().flatMap { it.items }
        fun List<YtVideo>.called(name: String) = firstOrNull { it.title.trim().equals(name, ignoreCase = true) && it.id.startsWith("UC") }
        val alone = if (first != bare) async { named(first) } else null
        val joint = named(bare)
        val same = joint.called(bare) ?: (if (first != bare) joint.called(first) else null) ?: alone?.await()?.called(first)
        alone?.cancel()
        same
    }

    /** The menu of [card] is up: who its "Go to" leads to is asked for. */
    fun want(card: YtVideo, who: String) {
        if (!com.lumera.app.os.NeonOs.active || com.lumera.app.os.NeonOs.lite || !card.playable || !YtPlayback.onlineNow()) return
        when (card.kind) {
            YtVideo.Kind.Video -> { val id = card.channelId?.takeIf { it.startsWith("UC") }; if (id != null) YtPagesKept.warmChannel(id) else channel.want(card.id) }
            YtVideo.Kind.Music -> if (who.isNotBlank()) artist.want(bare(who))
            else -> Unit
        }
    }
}
