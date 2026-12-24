package com.liskovsoft.mediaserviceinterfaces;

import com.liskovsoft.mediaserviceinterfaces.data.ChatItem;
import io.reactivex.Observable;

public interface LiveChatService {
    Observable<ChatItem> openLiveChatObserve(String chatKey);

    /**
     * Neon Tokyo: a finished stream's chat replay from [offsetMs] in the video on ([key] the
     * video's chat key, then each part's next key); null when YouTube gave none. Blocking.
     */
    default com.liskovsoft.mediaserviceinterfaces.data.ChatReplay getChatReplay(String key, long offsetMs) { return null; }
}
