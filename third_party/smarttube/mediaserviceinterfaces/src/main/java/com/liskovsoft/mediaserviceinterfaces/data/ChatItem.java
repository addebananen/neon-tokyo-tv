package com.liskovsoft.mediaserviceinterfaces.data;

public interface ChatItem {
    String getId();
    String getMessage();
    String getAuthorName();
    String getAuthorPhoto();

    // Neon Tokyo: what YouTube's TV app shows beside a message (Super Chats, memberships, the
    // writer's badge, the pinned message); null or 0 where the message has none.
    /** A Super Chat's amount, as YouTube writes it ("SEK 50.00"). */
    default String getAmount() { return null; }
    /** A Super Chat's colour (ARGB), 0 for none. */
    default long getColor() { return 0; }
    /** "owner", "moderator", "verified" or "member", the writer's first badge. */
    default String getRole() { return null; }
    /** A membership message's own line ("New member", "Member for 6 months"). */
    default String getNote() { return null; }
    /** The message pinned over the chat. */
    default boolean isPinned() { return false; }
    /** The pinned message taken down. */
    default boolean isUnpinned() { return false; }
    /** A Super Sticker's picture. */
    default String getSticker() { return null; }
    /** The banner's own id: the one pinned, or the one taken down. */
    default String getBannerId() { return null; }
    /** A poll's question ("" for a poll without one), null where this is no poll. */
    default String getPollQuestion() { return null; }
    /** A poll's choices, in its order. */
    default java.util.List<String> getPollChoices() { return java.util.Collections.emptyList(); }
    /** Each choice's share as YouTube writes it ("45%"), "" where it gave none. */
    default java.util.List<String> getPollShares() { return java.util.Collections.emptyList(); }
    /** The line under a poll's question (who asks, how many voted). */
    default String getPollNote() { return null; }
    /** The poll's panel closed. */
    default boolean isPollClosed() { return false; }
    /** In a finished stream's chat replay: where in the video it was written (ms), -1 live. */
    default long getOffsetMs() { return -1; }
}
