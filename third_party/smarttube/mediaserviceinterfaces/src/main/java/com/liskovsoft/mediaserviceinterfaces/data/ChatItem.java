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
}
