package com.lumera.app.youtube

import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.takeWhile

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

    @Synchronized private fun ask(id: String): Deferred<YtMusicApi.MusicPage?> = going[id] ?: run {
        val mine = turn
        scope.async {
            try {
                val until = android.os.SystemClock.elapsedRealtime() + holdForTest
                while (holdForTest > 0L && android.os.SystemClock.elapsedRealtime() < until) kotlinx.coroutines.delay(50)
                runCatching { YtMusicApi.page(id) }.getOrNull()?.also { p ->
                    synchronized(this@YtPagesKept) { if (mine == turn) music[id] = Kept(System.currentTimeMillis(), p) }
                }
            } finally {
                synchronized(this@YtPagesKept) { if (mine == turn) going.remove(id) }
            }
        }.also { going[id] = it }
    }

    // ── a channel's page and a playlist's, read while their cards are rested on (critic round 72) ──
    private val channelsGoing = HashMap<String, Deferred<Channel?>>()
    private val listsGoing = HashMap<String, Deferred<YtRow?>>()

    /** The channel page asked for while its card was rested on, if it is still on its way. */
    @Synchronized fun channelComing(id: String): Deferred<Channel?>? = channelsGoing[id]

    private fun askChannel(id: String): Deferred<Channel?> = channelsGoing[id] ?: run {
        val mine = turn
        scope.async {
            try {
                val at = System.currentTimeMillis()
                val rows = ArrayList<YtRow>()
                runCatching { kotlinx.coroutines.withTimeoutOrNull(15_000) { YtEngine.channel(id).takeWhile { rows.size < 16 }.collect { rows += it } } }
                if (rows.isEmpty()) null
                else Channel(rows.take(16), null, emptyList(), 0, null).also { c -> synchronized(this@YtPagesKept) { if (mine == turn) channels[id] = Kept(at, c) } }
            } finally {
                synchronized(this@YtPagesKept) { if (mine == turn) channelsGoing.remove(id) }
            }
        }.also { channelsGoing[id] = it }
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

    @Synchronized fun clear() { turn++; clearedAt = System.currentTimeMillis(); going.clear(); channelsGoing.clear(); listsGoing.clear(); music.clear(); channels.clear(); lists.clear(); cards.clear() }
}
