@file:Suppress("DEPRECATION_ERROR")
package com.liskovsoft.youtubeapi.chat.impl

import com.liskovsoft.mediaserviceinterfaces.data.ChatItem
import com.liskovsoft.youtubeapi.chat.gen.LiveChatAction
import com.liskovsoft.youtubeapi.common.models.gen.getOptimalResThumbnailUrl
import com.liskovsoft.youtubeapi.common.models.gen.getText
import com.google.gson.JsonElement
import com.google.gson.JsonObject

internal data class ChatItemImpl(val liveChatAction: LiveChatAction, private val offsetMs: Long = -1L): ChatItem {
    override fun getOffsetMs(): Long = offsetMs

    private val item by lazy {
        liveChatAction.addChatItemAction?.item ?: liveChatAction.addBannerToLiveChatCommand?.bannerRenderer?.liveChatBannerRenderer?.contents
    }
    private val messageRenderer by lazy { item?.liveChatTextMessageRenderer }
    // Neon Tokyo: a Super Chat's and a membership's own renderers, read as messages too
    private val paid by lazy { item?.liveChatPaidMessageRenderer }
    private val membership by lazy { item?.liveChatMembershipItemRenderer }
    private val sticker by lazy { item?.liveChatPaidStickerRenderer }
    // Neon Tokyo: a poll, from the banner YouTube pins now or the panel it used to show
    private val poll: JsonObject? by lazy {
        item?.liveChatBannerPollRenderer?.asObj()
            ?: liveChatAction.showLiveChatActionPanelAction?.at("panelToShow", "liveChatActionPanelRenderer", "contents", "pollRenderer")
            ?: liveChatAction.updateLiveChatPollAction?.at("pollToUpdate", "pollRenderer")
    }

    override fun getId(): String? {
        return messageRenderer?.id ?: paid?.id ?: membership?.id ?: sticker?.id
    }

    override fun getMessage(): String? {
        return messageRenderer?.message?.getText() ?: paid?.message?.getText() ?: membership?.message?.getText()
    }

    override fun getAuthorName(): String? {
        return (messageRenderer?.authorName ?: paid?.authorName ?: membership?.authorName ?: sticker?.authorName)?.getText()
    }

    override fun getAuthorPhoto(): String? {
        return (messageRenderer?.authorPhoto ?: paid?.authorPhoto ?: membership?.authorPhoto ?: sticker?.authorPhoto)?.getOptimalResThumbnailUrl()
    }

    override fun getAmount(): String? = (paid?.purchaseAmountText ?: sticker?.purchaseAmountText)?.getText()

    override fun getColor(): Long = paid?.bodyBackgroundColor ?: sticker?.moneyChipBackgroundColor ?: sticker?.backgroundColor ?: 0L

    override fun getSticker(): String? = sticker?.sticker?.getOptimalResThumbnailUrl()

    override fun getRole(): String? {
        val badges = messageRenderer?.authorBadges ?: paid?.authorBadges ?: membership?.authorBadges ?: sticker?.authorBadges ?: return null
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

    override fun isPinned(): Boolean = liveChatAction.addBannerToLiveChatCommand != null && poll == null

    override fun isUnpinned(): Boolean = liveChatAction.removeBannerForLiveChatCommand != null

    override fun getBannerId(): String? = liveChatAction.addBannerToLiveChatCommand?.bannerRenderer?.liveChatBannerRenderer?.actionId
        ?: liveChatAction.removeBannerForLiveChatCommand?.targetActionId

    override fun getPollQuestion(): String? = poll?.let { p ->
        (p.get("pollQuestion") ?: p.at("header", "pollHeaderRenderer", "pollQuestion"))?.text()?.takeIf { it.isNotBlank() } ?: ""
    }

    // (the banner YouTube pins now names them pollChoices, the older panel choices: function critic round 22)
    private val choices by lazy { (poll?.get("choices") ?: poll?.get("pollChoices"))?.takeIf { it.isJsonArray }?.asJsonArray }

    override fun getPollChoices(): List<String> = choices
        ?.mapNotNull { c -> c.asObj()?.let { o -> (o.get("text") ?: o.get("choiceText"))?.text() ?: c.text() }?.takeIf { it.isNotBlank() } }.orEmpty()

    override fun getPollShares(): List<String> = choices
        ?.map { c ->
            val o = c.asObj()
            o?.get("votePercentage")?.text()?.takeIf { it.isNotBlank() }
                ?: o?.get("voteRatio")?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isNumber }?.let { "${Math.round(it.asFloat * 100f)}%" }
                ?: ""
        }.orEmpty()

    override fun getPollNote(): String? = poll?.at("header", "pollHeaderRenderer", "metadataText")?.text()?.takeIf { it.isNotBlank() }

    override fun isPollClosed(): Boolean = liveChatAction.closeLiveChatActionPanelAction != null
}

// Neon Tokyo: the loose JSON a poll comes as, read without ever throwing
private fun JsonElement.asObj(): JsonObject? = if (isJsonObject) asJsonObject else null

private fun JsonElement.at(vararg path: String): JsonObject? {
    var o: JsonObject? = asObj()
    for (k in path) o = o?.get(k)?.asObj()
    return o
}

private fun JsonElement.text(): String? = when {
    isJsonPrimitive && asJsonPrimitive.isString -> asString
    isJsonObject -> asJsonObject.let { o ->
        o.get("simpleText")?.takeIf { it.isJsonPrimitive }?.asString
            ?: o.get("content")?.takeIf { it.isJsonPrimitive }?.asString
            ?: o.get("runs")?.takeIf { it.isJsonArray }?.asJsonArray?.joinToString("") { r -> r.asObj()?.get("text")?.takeIf { it.isJsonPrimitive }?.asString.orEmpty() }
    }
    else -> null
}
