@file:Suppress("DEPRECATION_ERROR")
package com.liskovsoft.youtubeapi.chat.impl

import com.liskovsoft.mediaserviceinterfaces.data.ChatItem
import com.liskovsoft.youtubeapi.chat.gen.LiveChatAction
import com.liskovsoft.youtubeapi.common.models.gen.getOptimalResThumbnailUrl
import com.liskovsoft.youtubeapi.common.models.gen.getText

internal data class ChatItemImpl(val liveChatAction: LiveChatAction): ChatItem {
    private val item by lazy {
        liveChatAction.addChatItemAction?.item ?: liveChatAction.addBannerToLiveChatCommand?.bannerRenderer?.liveChatBannerRenderer?.contents
    }
    private val messageRenderer by lazy { item?.liveChatTextMessageRenderer }
    // Neon Tokyo: a Super Chat's and a membership's own renderers, read as messages too
    private val paid by lazy { item?.liveChatPaidMessageRenderer }
    private val membership by lazy { item?.liveChatMembershipItemRenderer }

    override fun getId(): String? {
        return messageRenderer?.id ?: paid?.id ?: membership?.id
    }

    override fun getMessage(): String? {
        return messageRenderer?.message?.getText() ?: paid?.message?.getText() ?: membership?.message?.getText()
    }

    override fun getAuthorName(): String? {
        return (messageRenderer?.authorName ?: paid?.authorName ?: membership?.authorName)?.getText()
    }

    override fun getAuthorPhoto(): String? {
        return (messageRenderer?.authorPhoto ?: paid?.authorPhoto ?: membership?.authorPhoto)?.getOptimalResThumbnailUrl()
    }

    override fun getAmount(): String? = paid?.purchaseAmountText?.getText()

    override fun getColor(): Long = paid?.bodyBackgroundColor ?: 0L

    override fun getRole(): String? {
        val badges = messageRenderer?.authorBadges ?: paid?.authorBadges ?: membership?.authorBadges ?: return null
        val kinds = badges.mapNotNull { b -> b?.liveChatAuthorBadgeRenderer?.let { r -> r.icon?.iconType ?: if (r.customThumbnail != null) "MEMBER" else null } }
        return when {
            "OWNER" in kinds -> "owner"
            "MODERATOR" in kinds -> "moderator"
            "VERIFIED" in kinds -> "verified"
            "MEMBER" in kinds -> "member"
            else -> null
        }
    }

    override fun getNote(): String? = membership?.let { it.headerSubtext?.getText() ?: it.headerPrimaryText?.getText() }

    override fun isPinned(): Boolean = liveChatAction.addBannerToLiveChatCommand != null

    override fun isUnpinned(): Boolean = liveChatAction.removeBannerForLiveChatCommand != null
}
