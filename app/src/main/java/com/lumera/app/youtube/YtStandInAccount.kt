package com.lumera.app.youtube

import android.util.Log
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.takeWhile

/**
 * Neon Tokyo OS, tests only: an account that isn't one. The CI has none to sign in with, so the
 * pages of a signed-in evening, the followed channels, the history, Watch later and the playlists
 * with all that can be done to them, were never seen (critic of the signed-in evening, 25 Dec). This
 * one is made of what a signed-out search finds, keeps everything in memory and answers each change
 * as YouTube would, or refuses it. Started by a test hook on a box marked for tests, never else.
 */
internal class YtStandInAccount(name: String, @Volatile var refuses: Boolean = false) {
    val account = YtAccount(name, "", null)

    private class Listed(var title: String, val own: Boolean, val items: MutableList<YtVideo>)
    private val lists = LinkedHashMap<String, Listed>()
    private val seen = ArrayList<YtVideo>()
    private val channels = ArrayList<YtVideo>()
    private val fresh = HashSet<String>()
    private val news = ArrayList<YtVideo>()

    /** Reads what it is made of. False: the searches brought too little. */
    suspend fun fill(): Boolean {
        val found = LinkedHashMap<String, YtVideo>()
        for (q in listOf("city pop mix", "cabin build", "space documentary", "tokyo walk")) runCatching {
            YtEngine.search(q).catch { }.takeWhile { found.size < 90 }.collect { rows ->
                rows.flatMap { it.items }.filter { it.playable && !it.isShorts && !it.isLive && !it.isUpcoming && it.durationMs > 200_000 }.forEach { v -> found.putIfAbsent(v.id, v.copy(raw = null, watchedPercent = 0, playlistId = null)) }
            }
        }
        val all = found.values.toList()
        if (all.size < 24) { Log.w("NeonYouTube", "stand-in account: only ${all.size} videos found"); return false }
        // (every fourth of them for each, so no two rows are the same)
        fun every(n: Int, max: Int) = all.filterIndexed { i, _ -> i % 4 == n }.take(max).toMutableList()
        val percents = listOf(34, 100, 72, 8, 100, 51, 95, 20)
        synchronized(this) {
            seen += every(0, 16).mapIndexed { i, v -> v.copy(watchedPercent = percents[i % percents.size]) }
            lists[YtLists.LATER] = Listed("Watch later", true, every(1, 12).mapIndexedTo(ArrayList()) { i, v -> if (i % 4 == 2) v.copy(watchedPercent = 100) else v })
            lists[YtLists.LIKES] = Listed("Liked videos", true, every(2, 14))
            lists["PLstandin0harbourdays"] = Listed("Harbour Days", true, every(3, 9))
            lists["PLstandin0paperlanterns"] = Listed("Paper Lanterns", false, every(0, 7).asReversed().toMutableList())
            all.filter { it.channelId?.startsWith("UC") == true && it.channel.isNotBlank() }.distinctBy { it.channelId }.take(12).forEachIndexed { i, v ->
                channels += YtVideo(v.channelId!!, v.channel, "", v.channel, v.channelId, v.thumb, 0, null, 0, false, false, false, YtVideo.Kind.Channel, null, -1, null)
                if (i < 3) fresh += v.channelId
            }
            news += all.filter { v -> channels.any { it.id == v.channelId } }.take(30)
        }
        Log.i("NeonYouTube", "stand-in account: ${all.size} videos, ${channels.size} channels, ${lists.size} playlists")
        return true
    }

    fun hasNews(channel: String): Boolean = channel in fresh

    private fun row(title: String, items: List<YtVideo>, list: String? = null): YtRow? = if (items.isEmpty()) null else YtRow(title, items.toList(), null, 0, list = list)

    private fun card(id: String, l: Listed) = YtVideo(id, l.title, "${l.items.size} videos", if (l.own) account.name else "Ola Berg", null, l.items.firstOrNull()?.thumb, 0, null, 0,
        false, false, false, YtVideo.Kind.Playlist, id, -1, null)

    @Synchronized fun history(): YtRow? = row("History", seen, YtLists.HISTORY)
    @Synchronized fun subscriptions(): YtRow? = row("Subscriptions", news)
    @Synchronized fun subscribedChannels(): YtRow? = row("Channels", channels)
    @Synchronized fun playlists(): YtRow? = row("Playlists", lists.map { (id, l) -> card(id, l) })
    fun playlistRows(): Flow<List<YtRow>> = flow { emit(synchronized(this@YtStandInAccount) { lists.mapNotNull { (id, l) -> row(l.title, l.items, id) } }) }
    @Synchronized fun open(card: YtVideo): YtRow? = YtLists.idOf(card)?.let { id -> lists[id]?.let { row(it.title, it.items, id) } }
    @Synchronized fun slots(video: String): List<YtPlaylistSlot> = lists.filter { it.value.own && it.key != YtLists.LIKES }.map { (id, l) -> YtPlaylistSlot(id, l.title, l.items.any { it.id == video }) }

    private inline fun takes(does: () -> Unit): Boolean { if (!refuses) synchronized(this) { does() }; return !refuses }
    private fun known(id: String): YtVideo = (seen + news + lists.values.flatMap { it.items }).firstOrNull { it.id == id } ?: YtVideo.bare(id)

    fun keepIn(list: String, id: String, on: Boolean) = takes { lists[list]?.items?.let { l -> l.removeAll { it.id == id }; if (on) l.add(0, known(id)) } }
    fun like(v: YtVideo, on: Boolean) = takes { lists[YtLists.LIKES]?.items?.let { l -> l.removeAll { it.id == v.id }; if (on) l.add(0, v) } }
    fun subscribe(id: String, on: Boolean) = takes { if (!on) { channels.removeAll { it.id == id }; news.removeAll { it.channelId == id } } }
    fun forget(id: String) = takes { seen.removeAll { it.id == id } }
    fun rename(list: String, name: String) = takes { lists[list]?.title = name }
    fun drop(list: String) = takes { lists.remove(list) }
    fun make(name: String, first: String) = takes { lists["PLstandin${System.nanoTime()}"] = Listed(name, true, arrayListOf(known(first))) }
}
