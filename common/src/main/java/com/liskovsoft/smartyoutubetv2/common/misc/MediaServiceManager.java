package com.liskovsoft.smartyoutubetv2.common.misc;

import android.content.Context;
import android.util.Pair;

import com.liskovsoft.mediaserviceinterfaces.ContentService;
import com.liskovsoft.mediaserviceinterfaces.MediaItemService;
import com.liskovsoft.mediaserviceinterfaces.ServiceManager;
import com.liskovsoft.mediaserviceinterfaces.NotificationsService;
import com.liskovsoft.mediaserviceinterfaces.SignInService;
import com.liskovsoft.mediaserviceinterfaces.SignInService.OnAccountChange;
import com.liskovsoft.mediaserviceinterfaces.oauth.Account;
import com.liskovsoft.mediaserviceinterfaces.data.MediaGroup;
import com.liskovsoft.mediaserviceinterfaces.data.MediaItem;
import com.liskovsoft.mediaserviceinterfaces.data.MediaItemFormatInfo;
import com.liskovsoft.mediaserviceinterfaces.data.MediaItemMetadata;
import com.liskovsoft.mediaserviceinterfaces.data.NotificationState;
import com.liskovsoft.mediaserviceinterfaces.data.PlaylistInfo;
import com.liskovsoft.sharedutils.helpers.Helpers;
import com.liskovsoft.sharedutils.helpers.MessageHelpers;
import com.liskovsoft.sharedutils.mylogger.Log;
import com.liskovsoft.sharedutils.rx.RxHelper;
import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video;
import com.liskovsoft.smartyoutubetv2.common.app.models.data.VideoGroup;
import com.liskovsoft.smartyoutubetv2.common.app.models.playback.service.VideoStateService;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.ChannelPresenter;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.ChannelUploadsPresenter;
import com.liskovsoft.smartyoutubetv2.common.prefs.AccountsData;
import com.liskovsoft.smartyoutubetv2.common.prefs.AppPrefs;
import com.liskovsoft.smartyoutubetv2.common.prefs.MainUIData;
import com.liskovsoft.smartyoutubetv2.common.utils.LoadingManager;
import com.liskovsoft.smartyoutubetv2.common.utils.Utils;
import com.liskovsoft.youtubeapi.service.YouTubeServiceManager;
import com.liskovsoft.youtubeapi.videoinfo.V2.VideoInfoService;

import io.reactivex.rxjava3.core.Observable;
import io.reactivex.rxjava3.disposables.Disposable;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

public class MediaServiceManager implements OnAccountChange {
    private static final String TAG = MediaServiceManager.class.getSimpleName();
    private static MediaServiceManager sInstance;
    private final MediaItemService mItemService;
    private final ContentService mContentService;
    private final SignInService mSignInService;
    private final NotificationsService mNotificationsService;
    private Disposable mMetadataAction;
    private Disposable mUploadsAction;
    private Disposable mRowsAction;
    private Disposable mSubscribedChannelsAction;
    private Disposable mFormatInfoAction;
    private Disposable mPrefetchAction;
    private String mPrefetchVideoId;
    private Disposable mSpeculativeAction;
    private String mSpeculativeVideoId;
    private Disposable mPlaylistGroupAction;
    private Disposable mPlaylistInfosAction;
    private Disposable mHistoryAction;
    /** NEWTUBE(#187): the video {@link #mHistoryAction} reports. */
    private String mHistoryVideoId;
    private static final int MIN_GRID_GROUP_SIZE = 13;
    private static final int MIN_ROW_GROUP_SIZE = 5;
    private static final int MIN_SCALED_GRID_GROUP_SIZE = 35;
    private static final int MIN_SCALED_ROW_GROUP_SIZE = 10;
    private final Map<Integer, Pair<Integer, Long>> mContinuations = new HashMap<>();
    private final List<AccountChangeListener> mAccountListeners = new CopyOnWriteArrayList<>();

    public interface OnMetadata {
        void onMetadata(MediaItemMetadata metadata);
    }

    public interface OnMediaGroup {
        void onMediaGroup(MediaGroup group);
    }

    public interface OnMediaGroupList {
        void onMediaGroupList(List<MediaGroup> groupList);
    }

    public interface OnFormatInfo {
        void onFormatInfo(MediaItemFormatInfo formatInfo);
    }

    public interface OnAccountList {
        void onAccountList(List<Account> accountList);
    }

    public interface OnPlaylistInfos {
        void onPlaylistInfos(List<PlaylistInfo> playlistInfos);
    }

    public interface AccountChangeListener {
        void onAccountChanged(Account account);
    }

    public interface OnError {
        void onError(Throwable error);
    }

    public interface OnComplete {
        void onComplete();
    }

    private MediaServiceManager() {
        ServiceManager service = YouTubeServiceManager.instance();
        mItemService = service.getMediaItemService();
        mContentService = service.getContentService();
        mSignInService = service.getSignInService();
        mNotificationsService = service.getNotificationsService();

        mSignInService.addOnAccountChange(this);
    }

    public static MediaServiceManager instance() {
        if (sInstance == null) {
            sInstance = new MediaServiceManager();
        }

        return sInstance;
    }

    public void loadMetadata(MediaItem mediaItem, OnMetadata onMetadata) {
        loadMetadata(mediaItem, onMetadata, null, null);
    }

    /**
     * NOTE: Load suggestions from MediaItem isn't robust. Because playlistId may be initialized from RemoteControlManager.
     */
    public void loadMetadata(MediaItem mediaItem, OnMetadata onMetadata, OnError onError, OnComplete onComplete) {
        loadMetadata(Video.from(mediaItem), onMetadata, onError, onComplete);
    }

    public void loadMetadata(Video video, OnMetadata onMetadata) {
        loadMetadata(video, onMetadata, null, null);
    }

    public void loadMetadata(Video video, OnMetadata onMetadata, OnError onError, OnComplete onComplete) {
        if (video == null) {
            return;
        }

        RxHelper.disposeActions(mMetadataAction);

        Observable<MediaItemMetadata> observable;

        // NOTE: Load suggestions from mediaItem isn't robust. Because playlistId may be initialized from RemoteControlManager.
        // Video might be loaded from Channels section (has playlistParams)
        if (video.mediaItem != null) {
            // Use additional data like playlist id
            observable = mItemService.getMetadataObserve(video.mediaItem);
        } else {
            // Simply load
            observable = mItemService.getMetadataObserve(video.videoId, video.getPlaylistId(), video.playlistIndex, video.playlistParams);
        }

        mMetadataAction = observable
                .subscribe(
                        onMetadata::onMetadata,
                        error -> {
                            Log.e(TAG, "loadMetadata error: %s", error.getMessage());
                            if (onError != null) {
                                onError.onError(error);
                            }
                        },
                        () -> {
                            if (onComplete != null) {
                                onComplete.onComplete();
                            }
                        }
                );
    }

    public void loadChannelUploads(Video item, OnMediaGroup onMediaGroup) {
        if (item == null) {
            return;
        }

        loadChannelUploads(item.mediaItem, onMediaGroup);
    }

    public void loadChannelUploads(MediaItem item, OnMediaGroup onMediaGroup) {
        if (item == null) {
            return;
        }

        RxHelper.disposeActions(mUploadsAction);

        Observable<MediaGroup> observable = mContentService.getGroupObserve(item);

        mUploadsAction = observable
                .subscribe(
                        onMediaGroup::onMediaGroup,
                        error -> {
                            onMediaGroup.onMediaGroup(null);
                            Log.e(TAG, "loadChannelUploads error: %s", error.getMessage());
                        }
                );
    }

    public void loadSubscribedChannels(OnMediaGroup onMediaGroup) {
        RxHelper.disposeActions(mSubscribedChannelsAction);

        Observable<MediaGroup> observable = mContentService.getSubscribedChannelsByNewContentObserve();

        mSubscribedChannelsAction = observable
                .subscribe(
                        onMediaGroup::onMediaGroup,
                        error -> Log.e(TAG, "loadSubscribedChannels error: %s", error.getMessage())
                );
    }

    private void loadChannelRows(Video item, OnMediaGroupList onMediaGroupList) {
        loadChannelRows(item, onMediaGroupList, null, null);
    }

    private void loadChannelRows(Video item, OnMediaGroupList onMediaGroupList, OnError onError, OnComplete onComplete) {
        if (item == null) {
            return;
        }

        RxHelper.disposeActions(mRowsAction);

        Observable<List<MediaGroup>> observable = item.mediaItem != null ?
                mContentService.getChannelObserve(item.mediaItem) : mContentService.getChannelObserve(item.channelId);

        mRowsAction = observable
                .subscribe(
                        onMediaGroupList::onMediaGroupList,
                        error -> {
                            Log.e(TAG, "loadChannelRows error: %s", error.getMessage());
                            if (onError != null) {
                                onError.onError(error);
                            }
                        },
                        () -> {
                            if (onComplete != null) {
                                onComplete.onComplete();
                            }
                        }
                );
    }

    public void loadChannelPlaylist(Video item, OnMediaGroup callback) {
        loadChannelRows(
                item,
                mediaGroupList -> callback.onMediaGroup(mediaGroupList.get(0))
        );
    }

    public void loadFormatInfo(Video item, OnFormatInfo onFormatInfo) {
        if (item == null) {
            return;
        }

        RxHelper.disposeActions(mFormatInfoAction);

        noteChannel(item);
        Observable<MediaItemFormatInfo> observable = mItemService.getFormatInfoObserve(item.videoId);

        mFormatInfoAction = observable
                .subscribe(
                        onFormatInfo::onFormatInfo,
                        error -> Log.e(TAG, "loadFormatInfo error: %s", error.getMessage())
                );
    }

    /**
     * NEWTUBE(next-prefetch): {@link #loadFormatInfo(Video, OnFormatInfo)} that also reports a
     * failure - an error, or a flight that completed without an answer (canceled) - so the caller
     * can retry. {@code onError} receives null for the no-answer case. The next-video preload's own:
     * a speculative fetch, which leaves the watched video's routing state alone (walk-role).
     */
    public void loadFormatInfo(Video item, OnFormatInfo onFormatInfo, OnError onError) {
        if (item == null) {
            return;
        }

        RxHelper.disposeActions(mFormatInfoAction);

        noteChannel(item);
        boolean[] answered = {false};
        mFormatInfoAction = mItemService.getSpeculativeFormatInfoObserve(item.videoId)
                .subscribe(
                        info -> {
                            answered[0] = true;
                            onFormatInfo.onFormatInfo(info);
                        },
                        error -> {
                            Log.e(TAG, "loadFormatInfo error: %s", error.getMessage());
                            onError.onError(error);
                        },
                        () -> {
                            if (!answered[0]) {
                                onError.onError(null);
                            }
                        }
                );
    }

    /**
     * Mobile click-to-play win: warm the format-info fetch for {@code item} the instant the user taps,
     * so the network round-trip overlaps the player Activity's bring-up (layout inflation + ExoPlayer
     * construction) instead of running after it. The player's own end-of-onCreate fetch then shares this
     * in-flight request via {@link com.liskovsoft.youtubeapi.service.YouTubeMediaItemService}'s
     * single-flight (must be enabled), so no duplicate round-trip occurs. The tap prefetch is
     * latest-wins: a newer tap cancels stale work before its /player transform can block the video
     * the user actually selected. It uses its own disposable, so this never disturbs
     * {@link #loadFormatInfo}.
     */
    public void prefetchFormatInfo(Video item) {
        if (item == null || item.videoId == null) {
            return;
        }

        noteChannel(item);
        mItemService.cancelStaleFormatInfoRequests(item.videoId);

        if (mPrefetchAction != null && !mPrefetchAction.isDisposed()) {
            if (item.videoId.equals(mPrefetchVideoId)) {
                android.util.Log.d("NetPath", "format-prefetch reuse video=" + item.videoId);
                return;
            }

            android.util.Log.d("NetPath", "format-prefetch cancel stale=" + mPrefetchVideoId
                    + " next=" + item.videoId);
            mPrefetchAction.dispose();
        }

        mPrefetchVideoId = item.videoId;
        mPrefetchAction = mItemService.getLatestFormatInfoObserve(item.videoId)
                .subscribe(
                        info -> { /* cached by the service; nothing to do here */ },
                        error -> Log.e(TAG, "prefetchFormatInfo error: %s", error.getMessage())
                );
    }

    /**
     * NEWTUBE(touch-prefetch, experiment): resolve {@code item}'s format info on a strong intent
     * signal that is not yet a tap (a finger resting on a related row). Unlike
     * {@link #prefetchFormatInfo} it cancels NOTHING: the video on screen may still be resolving,
     * and a touch that turns into a scroll must not abort it. The tap that usually follows joins
     * this flight through the service's per-video single-flight. At most one speculative
     * subscription is kept; a newer one only drops the older subscription (its request, if any,
     * completes into the format cache). Returns false when nothing new was started.
     */
    public boolean speculativePrefetchFormatInfo(Video item) {
        if (item == null || item.videoId == null) {
            return false;
        }

        if (item.videoId.equals(mPrefetchVideoId) && mPrefetchAction != null && !mPrefetchAction.isDisposed()) {
            return false; // the real open is already resolving it
        }

        if (mSpeculativeAction != null && !mSpeculativeAction.isDisposed()) {
            if (item.videoId.equals(mSpeculativeVideoId)) {
                return false;
            }
            mSpeculativeAction.dispose();
        }

        noteChannel(item);
        mSpeculativeVideoId = item.videoId;
        mSpeculativeAction = mItemService.getSpeculativeFormatInfoObserve(item.videoId)
                .subscribe(
                        info -> { /* cached by the service; the tap reads it from there */ },
                        error -> Log.e(TAG, "speculativePrefetchFormatInfo error: %s", error.getMessage())
                );
        return true;
    }

    /**
     * NEWTUBE(kids-channel): tells the engine which channel {@code item} belongs to, before its
     * /player (the card tapped, the next video) or after it (/next). A channel one of whose videos
     * VISIONOS refused and TV_TIZEN served then has its next video asked of TV_TIZEN first: one
     * /player instead of two (VideoInfoService.noteVideoChannel). Live and upcoming videos are
     * not named: TV_TIZEN is never a live route. No request; any thread.
     *
     * <p>NEWTUBE(live-card): and whether the item says live, so a live open asks the live-DASH
     * source first (VideoInfoService.noteVideoLive); a later item of the same video that says
     * otherwise (the /player answer's own flag, once synced) takes the note back.
     */
    public static void noteChannel(Video item) {
        noteChannel(item, null);
    }

    /**
     * NEWTUBE(kids-channel): as {@link #noteChannel(Video)}, with the channel the item was shown
     * under (a channel page) when the item names none of its own.
     */
    public static void noteChannel(Video item, String fallbackChannelId) {
        if (item == null) {
            return;
        }
        VideoInfoService.noteVideoLive(item.videoId, item.isLive && !item.isUpcoming);
        if (!item.isLive && !item.isUpcoming) {
            VideoInfoService.noteVideoChannel(item.videoId,
                    item.channelId != null ? item.channelId : fallbackChannelId);
        }
    }

    public void loadPlaylists(Video item, OnMediaGroup onPlaylistGroup) {
        if (item == null) {
            return;
        }

        RxHelper.disposeActions(mPlaylistGroupAction);

        Observable<MediaGroup> observable = mContentService.getPlaylistsObserve();

        mPlaylistGroupAction = observable
                .subscribe(
                        onPlaylistGroup::onMediaGroup,
                        error -> Log.e(TAG, "loadPlaylists error: %s", error.getMessage())
                );
    }

    public void getPlaylistInfos(OnPlaylistInfos onPlaylistInfos) {
        RxHelper.disposeActions(mPlaylistInfosAction);

        Observable<List<PlaylistInfo>> observable = mItemService.getPlaylistsInfoObserve(null);

        mPlaylistInfosAction = observable
                .subscribe(
                        onPlaylistInfos::onPlaylistInfos,
                        error -> Log.e(TAG, "getPlaylistInfos error: %s", error.getMessage())
                );
    }

    public void loadAccounts(OnAccountList onAccountList) {
        onAccountList.onAccountList(mSignInService.getAccounts());
    }

    public void authCheck(Runnable onSuccess, Runnable onError) {
        if (onSuccess == null && onError == null) {
            return;
        }

        if (mSignInService.isSigned()) {
            if (onSuccess != null) {
                onSuccess.run();
            }
        } else {
            if (onError != null) {
                onError.run();
            }
        }
    }

    public void disposeActions() {
        RxHelper.disposeActions(mMetadataAction, mUploadsAction, mRowsAction, mSubscribedChannelsAction);
    }

    /**
     * Most tiny ui has 8 cards in a row or 24 in grid.
     */
    public boolean shouldContinueGridGroup(Context context, VideoGroup group) {
        return shouldContinueTheGroup(context, group, true);
    }

    public boolean shouldContinueRowGroup(Context context, VideoGroup group) {
        return shouldContinueTheGroup(context, group,false);
    }

    /**
     * Most tiny ui has 8 cards in a row or 24 in grid.
     */
    public boolean shouldContinueTheGroup(Context context, VideoGroup group, boolean isGrid) {
        if (group == null || group.getMediaGroup() == null) {
            return false;
        }

        MediaGroup mediaGroup = group.getMediaGroup();
        if (mediaGroup.getNextPageKey() == null) {
            return false;
        }

        Pair<Integer, Long> sizeTimestamp = mContinuations.get(group.getId());

        long currentTimeMillis = System.currentTimeMillis();
        if (sizeTimestamp != null && currentTimeMillis - sizeTimestamp.second > 3_000) { // seems that section is refreshed
            sizeTimestamp = null;
        }

        int prevSize = sizeTimestamp != null ? sizeTimestamp.first : 0;
        int newSize = mediaGroup.getMediaItems() != null ? mediaGroup.getMediaItems().size() : 0;
        int totalSize = prevSize + newSize;

        MainUIData mainUIData = MainUIData.instance(context);

        boolean isScaledUIEnabled = mainUIData.getUIScale() < 0.8f || mainUIData.getVideoGridScale() < 0.8f;
        int minScaledSize = isGrid ? MIN_SCALED_GRID_GROUP_SIZE : MIN_SCALED_ROW_GROUP_SIZE;
        int minSize = isGrid ? MIN_GRID_GROUP_SIZE : MIN_ROW_GROUP_SIZE;
        boolean groupTooSmall = isScaledUIEnabled ? totalSize < minScaledSize : totalSize < minSize;

        mContinuations.put(group.getId(), new Pair<>(groupTooSmall ? totalSize : 0, currentTimeMillis));

        return groupTooSmall;
    }

    public void enableHistory(boolean enable) {
        if (enable) { // don't disable history for other clients
            RxHelper.runAsyncUser(() -> mContentService.enableHistory(true));
        }
    }

    public void clearHistory(Context context, Runnable onFinish) {
        RxHelper.runAsyncUser(mContentService::clearHistory, onFinish);
        VideoStateService.instance(context).clear(); // even for the logged users this needed too
    }

    public void clearSearchHistory() {
        RxHelper.runAsyncUser(mContentService::clearSearchHistory);
    }

    public void removeSearchTag(String tag) {
        RxHelper.runAsyncUser(() -> mContentService.removeSearchTag(tag));
    }

    public void updateHistory(Video video, long positionMs) {
        if (video == null) {
            return;
        }

        boolean running = RxHelper.isAnyActionRunning(mHistoryAction);

        if (skipHistoryUpdate(video.videoId, mHistoryVideoId, running)) {
            return;
        }

        if (!running) {
            RxHelper.disposeActions(mHistoryAction);
        }
        // else: the previous video's update is still on its way; it finishes on its own.

        mHistoryVideoId = video.videoId;

        Observable<Void> historyObservable;

        if (video.mediaItem != null) {
            historyObservable = mItemService.updateHistoryPositionObserve(video.mediaItem, positionMs / 1_000f);
        } else { // video launched form ATV channels
            historyObservable = mItemService.updateHistoryPositionObserve(video.videoId, positionMs / 1_000f);
        }

        mHistoryAction = RxHelper.execute(historyObservable, error -> setHistoryBroken(true), () -> setHistoryBroken(false));
    }

    /**
     * NEWTUBE(#187): an update still on its way throttles the next one for the same video only.
     * It used to drop every update while one was running. A switch sends the previous video's
     * last update, and the new video's first ones (its restore seek, its metadata) follow within
     * about a second, while that request (a /player call when its tracking data is not cached,
     * then the ping) can still be running: they were dropped, and the new video stayed out of the
     * history until a pause, a 3-minute tick or the next switch. So the last videos of a session
     * (autoplay in PiP, then the app closed) could be missing.
     */
    static boolean skipHistoryUpdate(String videoId, String runningVideoId, boolean running) {
        return running && Helpers.equals(videoId, runningVideoId);
    }

    public void hideNotification(Video item) {
        if (item != null && item.belongsToNotifications()) {
            RxHelper.execute(mNotificationsService.hideNotificationObserve(item.mediaItem));
        }
    }

    public void setNotificationState(NotificationState state, OnError onError) {
        RxHelper.execute(mNotificationsService.setNotificationStateObserve(state), onError::onError);
    }

    public void addToWatchLaterPlaylist(Video video) {
        addRemoveFromWatchLaterPlaylist(video, true);
    }

    public void removeFromWatchLaterPlaylist(Video video) {
        addRemoveFromWatchLaterPlaylist(video, false);
    }

    public void addRemoveFromWatchLaterPlaylist(Video video, boolean isAdd) {
        if (video == null || !mSignInService.isSigned()) {
            return;
        }

        Disposable playlistsInfoAction = mItemService.getPlaylistsInfoObserve(video.videoId)
                .subscribe(
                        videoPlaylistInfos -> {
                            PlaylistInfo watchLater = videoPlaylistInfos.get(0);

                            if (watchLater.isSelected() == isAdd) {
                                return;
                            }

                            Observable<Void> editObserve = isAdd ? mItemService.addToPlaylistObserve(watchLater.getPlaylistId(), video.videoId)
                                   : mItemService.removeFromPlaylistObserve(watchLater.getPlaylistId(), video.videoId);

                            RxHelper.execute(editObserve);
                        },
                        error -> {
                            // Fallback to something on error
                            Log.e(TAG, "Get playlists error: %s", error.getMessage());
                        }
                );
    }

    public void addAccountListener(AccountChangeListener listener) {
        if (!mAccountListeners.contains(listener)) {
            if (listener instanceof AccountsData ||
                listener instanceof AppPrefs) {
                mAccountListeners.add(0, listener); // data classes should be called before regular listeners
            } else {
                mAccountListeners.add(listener);
            }
        }
    }

    public void removeAccountListener(AccountChangeListener listener) {
        mAccountListeners.remove(listener);
    }

    public Account getSelectedAccount() {
        return mSignInService.getSelectedAccount();
    }

    public String printAccountDebugInfo() {
        return mSignInService.printDebugInfo();
    }

    @Override
    public void onAccountChanged(Account account) {
        for (AccountChangeListener listener : mAccountListeners) {
            listener.onAccountChanged(account);
        }
    }

    /**
     * Selecting right presenter for the channel.<br/>
     * Channels could be of two types: regular (usr channel) and playlist channel (contains single row, try search: 'Mon mix')
     */
    public static void chooseChannelPresenter(Context context, Video item) {
        if (item.hasVideo() || item.hasReloadPageKey()) { // a channel item from Channels section
            ChannelPresenter.instance(context).openChannel(item);
            return;
        }

        LoadingManager.showLoading(context, true);

        AtomicInteger atomicIndex = new AtomicInteger(0);

        MediaServiceManager.instance().loadChannelRows(item, groups -> {
            LoadingManager.showLoading(context, false);

            if (groups == null || groups.isEmpty()) {
                return;
            }

            MediaGroup firstGroup = groups.get(0);
            int type = firstGroup.getType();

            if (type == MediaGroup.TYPE_CHANNEL_UPLOADS) {
                if (atomicIndex.incrementAndGet() == 1) {
                    ChannelUploadsPresenter.instance(context).clear();
                    ChannelUploadsPresenter.instance(context).setChannel(item);
                }
                // NOTE: Crashes RecycleView IndexOutOfBoundsException when doing add immediately after clear
                Utils.postDelayed(() -> ChannelUploadsPresenter.instance(context).update(firstGroup), 100);
            } else if (type == MediaGroup.TYPE_CHANNEL) {
                if (atomicIndex.incrementAndGet() == 1) {
                    ChannelPresenter.instance(context).clear();
                    ChannelPresenter.instance(context).setChannel(item);
                }
                // NOTE: Crashes RecycleView IndexOutOfBoundsException when doing add immediately after clear
                Utils.postDelayed(() -> ChannelPresenter.instance(context).updateRows(groups), 100);
            } else {
                atomicIndex.incrementAndGet();
                MessageHelpers.showMessage(context, "Unknown type of channel");
            }
        }, error -> {
            LoadingManager.showLoading(context, false);
            openChannelAfterFailedLookup(context, item, atomicIndex);
        }, () -> {
            LoadingManager.showLoading(context, false);
            openChannelAfterFailedLookup(context, item, atomicIndex);
        });
    }

    /**
     * NEWTUBE(channel-error): a failed or empty channel lookup (offline, bad link) used to open
     * nothing at all - the tap's spinner just stopped. When the channel id is known, open the
     * channel screen anyway: its own load then fails visibly, with a Try again button.
     */
    private static void openChannelAfterFailedLookup(Context context, Video item, AtomicInteger delivered) {
        if (item.channelId != null && delivered.compareAndSet(0, 1)) {
            NetPath.log("channel-open fallback reason=lookup-failed channel=" + item.channelId);
            ChannelPresenter.instance(context).openChannel(item); // sets the item first: no stale title
        }
    }

    private void setHistoryBroken(boolean isBroken) {
        VideoStateService stateService = VideoStateService.instance(null);

        if (stateService != null) {
            stateService.setHistoryBroken(isBroken);
        }
    }
}
