@file:Suppress("DEPRECATION_ERROR")
package com.liskovsoft.youtubeapi.chat

import com.liskovsoft.youtubeapi.common.helpers.PostDataHelper

internal object LiveChatApiParams {
    fun getLiveChatQuery(chatKey: String): String {
        val chatData = String.format("\"continuation\":\"%s\"", chatKey)
        return PostDataHelper.createQueryTV(chatData)
    }

    /** Neon Tokyo: a chat replay's part from [offsetMs] in the video on ([web]: as the website asks). */
    fun getLiveChatReplayQuery(chatKey: String, offsetMs: Long, web: Boolean): String {
        val chatData = String.format("\"continuation\":\"%s\",\"currentPlayerState\":{\"playerOffsetMs\":\"%d\"}", chatKey, offsetMs.coerceAtLeast(0L))
        return if (web) PostDataHelper.createQueryWeb(chatData) else PostDataHelper.createQueryTV(chatData)
    }
}