package com.lumera.app.youtube

import android.util.Log
import kotlinx.coroutines.async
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

    private companion object {
        /** The fewest videos its lists can be told apart with. */
        const val ENOUGH = 24
        /** What the last one was made of, for the next where no search answers. */
        @Volatile var before = emptyList<YtVideo>()
    }

    private class Listed(var title: String, val own: Boolean, val items: MutableList<YtVideo>)
    private val lists = LinkedHashMap<String, Listed>()
    private val seen = ArrayList<YtVideo>()
    private val channels = ArrayList<YtVideo>()
    private val fresh = HashSet<String>()
    private val faces = java.util.concurrent.ConcurrentHashMap<String, String>()
    private val news = ArrayList<YtVideo>()
    @Volatile private var everything = emptyList<YtVideo>()

    /** Reads what it is made of, [atHand] filling out what the searches bring. False: too little of both. */
    suspend fun fill(atHand: List<YtVideo>): Boolean {
        Log.i("NeonYouTube", "stand-in account: being made")
        // (the emulator's network can come up after the app does, run 985: nothing was found in 20 ms and the
        // signed-in evening was never walked)
        val online = kotlinx.coroutines.withTimeoutOrNull(35_000) {
            while (kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { runCatching { java.net.InetAddress.getByName("www.youtube.com") }.isFailure }) kotlinx.coroutines.delay(700)
            true
        }
        if (online == null) Log.w("NeonYouTube", "stand-in account: no network yet")
        // (at once, each with its own half minute: one after the other a slow one could hold them all, and ten
        // seconds were too few beside Home still filling; the account never came in runs 799-831)
        val found = LinkedHashMap<String, YtVideo>()
        kotlinx.coroutines.coroutineScope {
            listOf("city pop mix", "cabin build", "space documentary", "tokyo walk").map { q ->
                async {
                    val mine = LinkedHashMap<String, YtVideo>()
                    kotlinx.coroutines.withTimeoutOrNull(30_000) {
                        runCatching {
                            YtEngine.search(q).catch { e -> Log.w("NeonYouTube", "stand-in account: '$q' failed: $e") }.takeWhile { mine.size < 30 }.collect { rows ->
                                rows.flatMap { it.items }.filter { it.playable && !it.isShorts && !it.isLive && !it.isUpcoming && it.durationMs > 200_000 }.forEach { v -> mine.putIfAbsent(v.id, v.copy(raw = null, watchedPercent = 0, playlistId = null)) }
                            }
                        }
                    } ?: Log.w("NeonYouTube", "stand-in account: '$q' not through in time, ${mine.size} found")
                    // (YouTube answers some of the test's machines nothing at all, run 851: then the videos
                    // YouTube Music knows, which every one of them has been given)
                    // (its songs where its videos bring nothing either, run 853)
                    for (kind in listOf(-2, -1)) if (mine.size < 8) {
                        val rows = kotlinx.coroutines.withTimeoutOrNull(12_000) { runCatching { YtMusicApi.searchKind(q, kind) }.onFailure { e -> Log.w("NeonYouTube", "stand-in account: '$q' of YouTube Music failed: $e") }.getOrNull() }
                        rows.orEmpty().flatMap { it.items }.filter { it.id.length == 11 && !it.isShorts }.forEach { v -> mine.putIfAbsent(v.id, v.copy(kind = YtVideo.Kind.Video, raw = null, watchedPercent = 0)) }
                        Log.i("NeonYouTube", "stand-in account: '$q' of YouTube Music: ${rows?.sumOf { it.items.size } ?: "no answer"}, ${mine.size} kept")
                    }
                    mine
                }
            }.forEach { found.putAll(it.await()) }
        }
        Log.i("NeonYouTube", "stand-in account: ${found.size} videos found")
        // (no search answered at all in runs 853 and 855, music's neither, though its pages stood full)
        if (found.size < ENOUGH) {
            (atHand + before).filter { it.id.length == 11 && it.title.isNotBlank() && !it.isShorts && !it.isLive && !it.isUpcoming }.take(60)
                .forEach { v -> found.putIfAbsent(v.id, v.copy(kind = YtVideo.Kind.Video, raw = null, watchedPercent = 0, playlistId = null)) }
            Log.i("NeonYouTube", "stand-in account: ${found.size} with what was at hand")
        }
        // (a signed-out search says whose a video is by its name alone: asked for, ten of them, so
        // there are channels to follow; run 776 had none)
        val whose = kotlinx.coroutines.coroutineScope {
            found.values.filter { it.channel.isNotBlank() && it.channelId?.startsWith("UC") != true }.distinctBy { it.channel }.take(10)
                .map { v -> async { v.channel to kotlinx.coroutines.withTimeoutOrNull(8_000) { runCatching { YtEngine.metadata(v) }.getOrNull() } } }.map { it.await() }
        }.mapNotNull { (name, m) -> m?.channelId?.takeIf { it.startsWith("UC") }?.let { id -> m?.authorImageUrl?.let { faces[id] = it }; name to id } }.toMap()
        val all = found.values.map { v -> whose[v.channel]?.let { v.copy(channelId = it) } ?: v }
        everything = all
        if (all.size >= ENOUGH) before = all
        if (all.size < ENOUGH) { Log.w("NeonYouTube", "stand-in account: only ${all.size} videos found"); return false }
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
                channels += channel(v)
                if (i < 3) fresh += v.channelId!!
            }
            news += all.filter { v -> channels.any { it.id == v.channelId } }.take(30)
            // (and one of them has put up five since this morning: their one card, [YtWhen.fold])
            channels.firstOrNull()?.let { busy ->
                val more = all.filter { v -> v.playable && !v.isShorts && !v.isLive && news.none { it.id == v.id } }.take(5).mapIndexed { i, v -> v.copy(channel = busy.title, channelId = busy.id, subtitle = "${i + 2} hours ago", watchedPercent = 0) }
                news.addAll(0, more)
            }
        }
        Log.i("NeonYouTube", "stand-in account: ${all.size} videos, ${channels.size} channels, ${lists.size} playlists")
        return true
    }

    private fun channel(of: YtVideo) = YtVideo(of.channelId!!, of.channel, "", of.channel, of.channelId, faces[of.channelId!!] ?: of.thumb, 0, null, 0, false, false, false, YtVideo.Kind.Channel, null, -1, null)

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
    private fun known(id: String): YtVideo = (seen + news + lists.values.flatMap { it.items } + everything).firstOrNull { it.id == id } ?: YtVideo.bare(id)

    fun keepIn(list: String, id: String, on: Boolean) = takes { lists[list]?.items?.let { l -> l.removeAll { it.id == id }; if (on) l.add(0, known(id)) } }
    fun like(v: YtVideo, on: Boolean) = takes { lists[YtLists.LIKES]?.items?.let { l -> l.removeAll { it.id == v.id }; if (on) l.add(0, v) } }
    fun subscribe(id: String, on: Boolean) = takes {
        channels.removeAll { it.id == id }
        if (!on) news.removeAll { it.channelId == id } else everything.firstOrNull { it.channelId == id }?.let { channels.add(0, channel(it)) }
    }
    fun save(card: YtVideo) = takes { YtLists.idOf(card)?.let { lists[it] = Listed(card.title, false, ArrayList()) } }

    /** Saved on this TV as if before the sign-in, of videos the account has nothing to do with: what [YtMoveIn] is to move. */
    fun leaveOnThisTv() {
        val free = everything.filter { v -> synchronized(this) { seen.none { it.id == v.id } && lists.values.none { l -> l.items.any { it.id == v.id } } } }
        free.take(4).forEach { YtLocalLists.set(YtLocalLists.WATCH_LATER, it, true) }
        free.drop(4).take(3).forEach { YtLocalLists.set(YtLocalLists.LIKED, it, true) }
        free.drop(7).take(3).let { if (it.isNotEmpty()) YtLocalLists.newListOf("Slow evenings", it) }
        free.filter { v -> v.channelId?.startsWith("UC") == true && channels.none { it.id == v.channelId } }.distinctBy { it.channelId }.take(2).forEach { if (!YtFollows.isFollowed(it.channelId)) YtFollows.toggle(it.channelId!!, it.channel, it.thumb) }
    }
    fun forget(id: String) = takes { seen.removeAll { it.id == id } }
    fun pauses() = takes { }
    fun clearHistory() = takes { seen.clear() }
    fun rename(list: String, name: String) = takes { lists[list]?.title = name }
    fun drop(list: String) = takes { lists.remove(list) }
    fun make(name: String, first: String) = takes { lists["PLstandin${System.nanoTime()}"] = Listed(name, true, arrayListOf(known(first))) }
}
