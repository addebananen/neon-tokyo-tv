@file:Suppress("DEPRECATION_ERROR")
package com.liskovsoft.youtubeapi.chat.gen

import com.liskovsoft.youtubeapi.common.models.gen.TextItem
import com.liskovsoft.youtubeapi.common.models.gen.ThumbnailItem

internal data class LiveChatAction(
    val addBannerToLiveChatCommand: AddBannerToLiveChatCommand?,
    val addChatItemAction: AddChatItemAction?,
    // Neon Tokyo: the pinned message taken down
    val removeBannerForLiveChatCommand: RemoveBannerForLiveChatCommand?
)

internal data class RemoveBannerForLiveChatCommand(
    val targetActionId: String?
)

internal data class AddBannerToLiveChatCommand(
    val bannerRenderer: BannerRenderer?
)

internal data class AddChatItemAction(
    val item: LiveChatTextMessageRendererItem?
)

internal data class LiveChatTextMessageRendererItem(
    val liveChatTextMessageRenderer: LiveChatTextMessageRenderer?,
    // Neon Tokyo: Super Chats and memberships, as YouTube's TV app shows them
    val liveChatPaidMessageRenderer: LiveChatPaidMessageRenderer?,
    val liveChatMembershipItemRenderer: LiveChatMembershipItemRenderer?
)

internal data class LiveChatTextMessageRenderer(
    val message: TextItem?,
    val authorName: TextItem?,
    val authorPhoto: ThumbnailItem?,
    val id: String?,
    val authorExternalChannelId: String?,
    val authorBadges: List<LiveChatAuthorBadge?>?
)

internal data class LiveChatPaidMessageRenderer(
    val id: String?,
    val message: TextItem?,
    val authorName: TextItem?,
    val authorPhoto: ThumbnailItem?,
    val purchaseAmountText: TextItem?,
    val bodyBackgroundColor: Long?,
    val authorBadges: List<LiveChatAuthorBadge?>?
)

internal data class LiveChatMembershipItemRenderer(
    val id: String?,
    val headerPrimaryText: TextItem?,
    val headerSubtext: TextItem?,
    val message: TextItem?,
    val authorName: TextItem?,
    val authorPhoto: ThumbnailItem?,
    val authorBadges: List<LiveChatAuthorBadge?>?
)

internal data class LiveChatAuthorBadge(
    val liveChatAuthorBadgeRenderer: LiveChatAuthorBadgeRenderer?
)

internal data class LiveChatAuthorBadgeRenderer(
    val icon: com.liskovsoft.youtubeapi.common.models.gen.IconItem?,
    val tooltip: String?,
    val customThumbnail: ThumbnailItem?
)

internal data class LiveChatBannerHeaderRendererItem(
    val liveChatBannerHeaderRenderer: LiveChatBannerHeaderRenderer?
)

internal data class LiveChatBannerHeaderRenderer(
    val text: TextItem?
)

internal data class BannerRenderer(
    val liveChatBannerRenderer: LiveChatBannerRenderer?
)

internal data class LiveChatBannerRenderer(
    val header: LiveChatBannerHeaderRendererItem?,
    val contents: LiveChatTextMessageRendererItem?
)