package com.liskovsoft.mediaserviceinterfaces;

public interface ServiceManager {
    SignInService getSignInService();
    RemoteControlService getRemoteControlService();
    ContentService getContentService();
    MediaItemService getMediaItemService();
    LiveChatService getLiveChatService();
    CommentsService getCommentsService();
    NotificationsService getNotificationsService();
    ChannelGroupService getChannelGroupService();
    void invalidateCache();
    void invalidateFormatCache();
    void warmUpCacheIfNeeded();
    void switchNextClient();
    void switchNextClientNow();
    /** Neon Tokyo: the next video is asked for as the first kind of client again. */
    void firstClientAgain();
    void switchNextSubsFormat();
    void reloadPlayerResponse(String videoId, String reloadPlaybackToken);
    void allowRestrictedVideos(boolean allow);
}
