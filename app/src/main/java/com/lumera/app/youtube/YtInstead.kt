package com.lumera.app.youtube

import android.util.Log
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Neon Tokyo OS: what to watch when a video can't play: the same thing uploaded by someone else, if
 * there is one of its length, then what goes with it (gap critic, 25 Dec: a page that said only
 * "can't play" and left one to find the next thing alone).
 */
internal object YtInstead {
    const val MANY = 4

    /** Two lengths that can be one film's: within a twentieth of each other. */
    internal fun asLong(a: Long, b: Long): Boolean = a > 0 && b > 0 && kotlin.math.abs(a - b) <= maxOf(a, b) / 20

    /** ... and two that can be takes of one song or cuts of one film: neither twice the other. */
    private fun akin(a: Long, b: Long): Boolean = a <= 0 || b <= 0 || maxOf(a, b) < 2 * minOf(a, b)

    /**
     * The [MANY] to offer for [video] (called [title], by [channel]): of what a search [found], another
     * upload of the same length and name first, then two of its name near enough in length (a remaster,
     * a live take, a longer cut; never a trailer), then of [next] and what else was found.
     */
    fun pick(video: YtVideo, title: String, channel: String, found: List<YtVideo>, next: List<YtVideo>, seen: (String) -> Boolean): List<YtVideo> {
        fun ok(v: YtVideo) = v.id != video.id && v.playable && v.kind == YtVideo.Kind.Video && !v.isShorts && !v.isUpcoming && v.title.isNotBlank()
        val all = found.filter(::ok)
        val named = all.filter { SongMatch.same(title, listOf(channel, it.channel), it.title) }
        val same = named.filter { asLong(it.durationMs, video.durationMs) }.take(2).let { l -> l + named.filter { it !in l && akin(it.durationMs, video.durationMs) }.take(2) }
        val rest = next.filter(::ok).sortedBy { seen(it.id) } + all.filterNot { seen(it.id) }
        return (same + rest).distinctBy { it.id }.take(MANY)
    }

    /** [pick] asked of YouTube, by the name of what couldn't play. */
    suspend fun find(video: YtVideo, title: String, channel: String): List<YtVideo> = coroutineScope {
        val name = title.ifBlank { video.title }.ifBlank { return@coroutineScope emptyList<YtVideo>() }
        val hits = async {
            withTimeoutOrNull(9_000) { runCatching { YtEngine.search("$name ${bylineName(channel)}".trim().take(120)).firstOrNull { l -> l.any { it.items.isNotEmpty() } } }.getOrNull() }
                .orEmpty().flatMap { it.items }.take(30)
        }
        val found = YtLocalLists.without(listOf(YtRow("", hits.await(), null, 0))).flatMap { it.items }
        val s = YtPlayback.state.value
        val next = if (s.video?.id == video.id) s.upNext else emptyList()
        // (its length as the player or the search knows it)
        val whole = if (video.durationMs > 0) video else video.copy(durationMs = found.firstOrNull { it.id == video.id }?.durationMs ?: 0L)
        pick(whole, name, channel, found, next) { LocalResume.done(it) }.also {
            Log.i("NeonYouTube", "can't play ${video.id}: ${it.size} to watch instead, ${it.count { v -> asLong(v.durationMs, whole.durationMs) }} of its length")
        }
    }
}
