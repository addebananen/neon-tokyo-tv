@file:Suppress("DEPRECATION_ERROR")
package com.liskovsoft.youtubeapi.chat.gen

internal fun LiveChatResult.getActions() = continuationContents?.liveChatContinuation?.actions
internal fun LiveChatResult.getContinuation() = continuationContents?.liveChatContinuation?.continuations?.getOrNull(0)
    ?.let { it.timedContinuationData ?: it.invalidationContinuationData }