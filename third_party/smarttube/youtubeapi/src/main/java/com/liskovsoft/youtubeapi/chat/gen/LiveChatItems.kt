@file:Suppress("DEPRECATION_ERROR")
package com.liskovsoft.youtubeapi.chat.gen

import com.liskovsoft.youtubeapi.common.models.gen.TextItem
import com.liskovsoft.youtubeapi.common.models.gen.ThumbnailItem

internal data class LiveChatAction(
    val addBannerToLiveChatCommand: AddBannerToLiveChatCommand?,
    val addChatItemAction: AddChatItemAction?,
    // Neon Tokyo: the pinned message taken down
    val removeBannerForLiveChatCommand: RemoveBannerForLiveChatCommand?,
    // Neon Tokyo: a poll the channel asks (its panel, its votes as they come, its end); read loosely,
    // as plain JSON, so a shape YouTube changes never costs the chat itself
    val showLiveChatActionPanelAction: com.google.gson.JsonElement? = null,
    val updateLiveChatPollAction: com.google.gson.JsonElement? = null,
    val closeLiveChatActionPanelAction: com.google.gson.JsonElement? = null,
    // Neon Tokyo: a chat replay's own wrapper round the same actions, with their place in the video
    val replayChatItemAction: ReplayChatItemAction? = null
)

internal data class ReplayChatItemAction(
    val actions: List<LiveChatAction?>?,
    val videoOffsetTimeMsec: String?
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
    val liveChatMembershipItemRenderer: LiveChatMembershipItemRenderer?,
    // Neon Tokyo: Super Stickers, and a poll pinned over the chat as a banner
    val liveChatPaidStickerRenderer: LiveChatPaidStickerRenderer? = null,
    val liveChatBannerPollRenderer: com.google.gson.JsonElement? = null
)

internal data class LiveChatPaidStickerRenderer(
    val id: String?,
    val authorName: TextItem?,
    val authorPhoto: ThumbnailItem?,
    val purchaseAmountText: TextItem?,
    val sticker: ThumbnailItem?,
    val moneyChipBackgroundColor: Long?,
    val backgroundColor: Long?,
    val authorBadges: List<LiveChatAuthorBadge?>?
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
    val contents: LiveChatTextMessageRendererItem?,
    // Neon Tokyo: the banner's own id, which its removal names
    val actionId: String? = null
)