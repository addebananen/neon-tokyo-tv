@file:Suppress("DEPRECATION_ERROR")
package com.liskovsoft.youtubeapi.chat

import com.liskovsoft.mediaserviceinterfaces.data.ChatItem
import com.liskovsoft.sharedutils.mylogger.Log
import com.liskovsoft.youtubeapi.chat.gen.LiveChatResult
import com.liskovsoft.youtubeapi.chat.gen.getActions
import com.liskovsoft.youtubeapi.chat.gen.getContinuation
import com.liskovsoft.youtubeapi.chat.impl.ChatItemImpl
import com.liskovsoft.googlecommon.common.helpers.RetrofitHelper
import java.io.InterruptedIOException
import java.net.SocketTimeoutException

internal object LiveChatServiceInt {
    private val TAG = LiveChatServiceInt::class.simpleName
    private val mApi = RetrofitHelper.create(LiveChatApi::class.java)

    fun openLiveChat(chatKey: String, onChatItem: OnChatItem) {
        // It's common to stream to be interrupted multiple times
        // Neon Tokyo: a failure waits before the next ask (2 s, doubling to a minute; a chat that
        // had gone on for a minute starts it over), as LoungeService's does: without a network it
        // asked thousands of times a second, and a chat closed meanwhile never ended
        var waitMs = 2_000L
        while (true) {
            val began = System.currentTimeMillis()
            try {
                openLiveChatInt(chatKey, onChatItem)
                Thread.sleep(5_000) // fix too frequent request
                waitMs = 2_000L
                continue
            } catch (e: SocketTimeoutException) {
                Log.e(TAG, "Connection hanged. Reconnecting...")
            } catch (e: InterruptedIOException) {
                Log.e(TAG, "Oops. Stopping. Listening thread interrupted.")
                break
            } catch (e: InterruptedException) {
                Log.e(TAG, "Oops. Stopping. Listening thread interrupted.")
                break
            } catch (e: NullPointerException) {
                Log.e(TAG, "Oops. Stopping. Got NPE.")
                e.printStackTrace()
                break
            } catch (e: Throwable) {
                Log.e(TAG, e.message)
                // Continue to listen whichever is happening.
                // Android 4.4: StackOverflowError sometimes (is it recoverable?)
                if (stopped(e)) break
            }
            if (System.currentTimeMillis() - began > 60_000) waitMs = 2_000L
            try {
                Thread.sleep(waitMs)
            } catch (e: InterruptedException) {
                break
            }
            waitMs = nextWait(waitMs)
        }
    }

    /** Neon Tokyo: the wait after a failure that waited [ms]: twice as long, a minute at the most. */
    internal fun nextWait(ms: Long): Long = (ms * 2).coerceIn(2_000L, 60_000L)

    /**
     * Neon Tokyo: whether [e] is the chat being closed: its thread interrupted, which RetrofitHelper
     * hands over wrapped in an error of its own (OkHttp says "timeout" of a slow answer with the
     * same kind of error; that one is a failure like any other).
     */
    internal fun stopped(e: Throwable): Boolean = Thread.currentThread().isInterrupted ||
        generateSequence(e) { it.cause }.take(8).any { it is InterruptedException || (it is InterruptedIOException && it.message == "interrupted") }

    private fun openLiveChatInt(chatKey: String, onChatItem: OnChatItem) {
        var continuationKey: String? = chatKey
        var timeoutMs: Int?

        while (true) {
            if (continuationKey.isNullOrEmpty()) {
                break
            }

            val chatResult = getLiveChatResult(continuationKey)
            val continuation = chatResult?.getContinuation()
            continuationKey = continuation?.continuation
            timeoutMs = continuation?.timeoutMs

            val actions = chatResult?.getActions()
            actions?.forEach { it?.let { onChatItem.onChatItem(ChatItemImpl(it)) } }

            // Neon Tokyo: a second at the least, also where YouTube names no wait
            Thread.sleep((timeoutMs ?: 5_000).toLong().coerceAtLeast(1_000L))
        }
    }

    /**
     * Neon Tokyo: one part of a finished stream's chat replay from [offsetMs] on: the TV's own
     * client first, the website's where the TV's gives nothing.
     */
    // Neon Tokyo: the client that last answered a replay, asked first from then on
    @Volatile private var replayWeb = false

    fun getReplay(chatKey: String, offsetMs: Long): com.liskovsoft.mediaserviceinterfaces.data.ChatReplay? {
        for (web in listOf(replayWeb, !replayWeb)) {
            val result = try { RetrofitHelper.get(mApi.getLiveChatReplay(LiveChatApiParams.getLiveChatReplayQuery(chatKey, offsetMs, web))) }
                catch (e: Throwable) { Log.e(TAG, "chat replay: " + e.message); null } ?: continue
            val items = result.getActions().orEmpty().flatMap { a ->
                val replay = a?.replayChatItemAction ?: return@flatMap emptyList<ChatItem>()
                val at = replay.videoOffsetTimeMsec?.toLongOrNull() ?: return@flatMap emptyList<ChatItem>()
                replay.actions.orEmpty().mapNotNull { it?.let { inner -> ChatItemImpl(inner, at) } }
            }
            val next = result.continuationContents?.liveChatContinuation?.continuations?.firstNotNullOfOrNull { it?.liveChatReplayContinuationData?.continuation }
            if (items.isEmpty() && next == null) continue
            replayWeb = web
            return object : com.liskovsoft.mediaserviceinterfaces.data.ChatReplay {
                override fun getItems(): List<ChatItem> = items
                override fun getNextKey(): String? = next
            }
        }
        return null
    }

    private fun getLiveChatResult(chatKey: String): LiveChatResult? {
        val chatQuery = LiveChatApiParams.getLiveChatQuery(chatKey)
        val wrapper = mApi.getLiveChat(chatQuery)
        return RetrofitHelper.get(wrapper)
    }

    interface OnChatItem {
        fun onChatItem(chatItem: ChatItem)
    }
}