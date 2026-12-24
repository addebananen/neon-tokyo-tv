package com.liskovsoft.mediaserviceinterfaces.data;

import java.util.List;

/** Neon Tokyo: one part of a finished stream's chat replay. */
public interface ChatReplay {
    /** The part's messages, each with its place in the video (getOffsetMs). */
    List<ChatItem> getItems();
    /** The key for the part after this one; null at the end. */
    String getNextKey();
}
