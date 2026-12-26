package com.lumera.app.youtube

import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async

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

    /** An album's, a playlist's or an artist's page, kept once it comes. */
    suspend fun read(id: String): YtMusicApi.MusicPage? = ask(id).await()

    /** A card that opens a page of YouTube Music's is rested on: its page read ahead, ten a minute at most. */
    @Synchronized fun warm(card: YtVideo) {
        if (!com.lumera.app.os.NeonOs.active || card.playable || YtMusicApi.pageOf(card) == null || card.id in going || !YtPlayback.onlineNow()) return
        if (music[card.id]?.let { fresh(it, back = false, list = card.id.startsWith("VL")) } == true) return
        val now = android.os.SystemClock.elapsedRealtime()
        while (asked.isNotEmpty() && now - asked.first() > 60_000L) asked.removeFirst()
        if (asked.size >= 10) return
        asked.addLast(now)
        Log.i("NeonYouTube", "page: ${card.id} read ahead, its card is rested on")
        ask(card.id)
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

    @Synchronized fun clear() { turn++; clearedAt = System.currentTimeMillis(); going.clear(); music.clear(); channels.clear(); lists.clear(); cards.clear() }
}
