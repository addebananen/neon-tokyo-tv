package com.lumera.app.youtube

import com.lumera.app.os.OsLastWish
import kotlin.coroutines.resume
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

/**
 * Neon Tokyo OS, signed in: what is changed on the account shows everywhere at the press, in the
 * rows, the lists' pages and the player, and YouTube is told behind it (Adrian, 30 December: every
 * button answers at once). Refused, it is put back as it stood ([YtChange.Undone]). Each call gives
 * true when YouTube took it, or when a newer press on the same thing took its place; whoever calls
 * may be gone by then, the asking and the putting back are not theirs ([OsLastWish]).
 */
internal object YtAtOnce {
    private val last = OsLastWish(CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate))

    suspend fun like(video: YtVideo, on: Boolean) = ask(YtChange.Liked(video, on), if (on) 1 else 0) { YtEngine.like(video, on) }

    suspend fun dislike(video: YtVideo, on: Boolean) = ask(YtChange.Liked(video, false), if (on) -1 else 0) { YtEngine.dislike(video, on) }

    suspend fun keepIn(list: String, videoId: String, on: Boolean) = ask(YtChange.Listed(list, videoId, on), on) { YtEngine.keepIn(list, videoId, on) }

    suspend fun subscribe(channelId: String, on: Boolean) = ask(YtChange.Subscribed(channelId, on), on) { YtEngine.subscribe(channelId, on) }

    suspend fun forgetWatched(video: YtVideo) = ask(YtChange.Listed(YtLists.HISTORY, video.id, false), false) { YtEngine.forgetWatched(video) }

    suspend fun dropList(id: String, own: Boolean) = ask(YtChange.Dropped(id), false) { YtEngine.dropList(id, own) }

    /** An album or a playlist kept in the library, in turn with [dropList]: pressed twice in a second, the last press is what stays. */
    suspend fun saveList(id: String, card: YtVideo): Boolean = withContext(Dispatchers.Main.immediate) {
        suspendCancellableCoroutine { waiting ->
            last.ask("drop/$id", true, done = { took -> if (waiting.isActive) waiting.resume(took != false) }) { YtEngine.savePlaylist(card) }
        }
    }

    suspend fun rename(id: String, name: String, was: String) = ask(YtChange.Renamed(id, name), name, was) { YtEngine.renameList(id, name) }

    /** [c], just taken by YouTube, is not the last word on it: a newer press shows already and goes next. */
    fun overtaken(c: YtChange): Boolean = keyOf(c)?.let { last.waits(it) } == true

    private fun keyOf(c: YtChange): String? = when (c) {
        is YtChange.Liked -> "thumb/${c.video.id}"
        is YtChange.Listed -> "list/${c.list}/${c.videoId}"
        is YtChange.Subscribed -> "channel/${c.channelId}"
        is YtChange.Dropped -> "drop/${c.list}"
        is YtChange.Renamed -> "name/${c.list}"
        YtChange.Lists, is YtChange.Undone -> null
    }

    private suspend fun ask(c: YtChange, value: Any, was: String? = null, send: suspend () -> Boolean): Boolean = withContext(Dispatchers.Main.immediate) {
        YtEngine.changes.tryEmit(c)
        suspendCancellableCoroutine { waiting ->
            last.ask(keyOf(c)!!, value, done = { took ->
                if (took == false) YtEngine.changes.tryEmit(if (c is YtChange.Renamed && was != null) YtChange.Renamed(c.list, was) else YtChange.Undone(c))
                if (waiting.isActive) waiting.resume(took != false)
            }, send = send)
        }
    }
}
