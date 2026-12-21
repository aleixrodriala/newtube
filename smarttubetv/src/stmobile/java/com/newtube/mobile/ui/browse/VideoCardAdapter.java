package com.newtube.mobile.ui.browse;

import android.annotation.SuppressLint;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.ListAdapter;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.bumptech.glide.load.DecodeFormat;
import com.bumptech.glide.load.engine.DiskCacheStrategy;
import com.newtube.mobile.ui.common.ChannelAvatars;
import com.newtube.mobile.ui.playback.PlayerTransitionBridge;
import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video;
import com.liskovsoft.smartyoutubetv2.common.prefs.MainUIData;
import com.liskovsoft.smartyoutubetv2.common.utils.ClickbaitRemover;
import com.liskovsoft.smartyoutubetv2.tv.R;

/**
 * Touch video card adapter (port of the gist of
 * {@code com.liskovsoft.smartyoutubetv2.tv.presenter.VideoCardPresenter}, minus
 * focus-scale/d-pad concerns; ripple/elevation instead via the card's own foreground
 * and {@code MaterialCardView} elevation).
 */
public class VideoCardAdapter extends ListAdapter<Video, RecyclerView.ViewHolder> {
    /** Regular video card (full-width thumbnail + title/meta). */
    private static final int VIEW_TYPE_VIDEO = 0;
    /** Channel result row (round avatar + name + subs) — e.g. channels in search results. */
    private static final int VIEW_TYPE_CHANNEL = 1;
    /** Official YouTube app-style Home card (full-bleed thumbnail, top-aligned avatar, 2-line meta). */
    private static final int VIEW_TYPE_VIDEO_YT_HOME = 2;
    /** Official YouTube app-style compact horizontal list row. */
    private static final int VIEW_TYPE_VIDEO_YT_LIST = 3;

    public interface OnVideoClickListener {
        void onVideoClick(Video video);
    }

    /** Long-press = the touch equivalent of the TV D-pad OK-long-press context-menu shortcut
     *  (ARCHITECTURE.md section 3's input contract: {@code onVideoItemLongClicked}). Routes to
     *  {@code BrowsePresenter.onVideoItemLongClicked()}, which builds an OptionCategory menu via
     *  {@code VideoMenuPresenter}/{@code AppDialogPresenter} and shows it through the Wave 3
     *  {@code MobileAppDialogActivity} renderer. */
    public interface OnVideoLongClickListener {
        boolean onVideoLongClick(Video video);
    }

    private final OnVideoClickListener mClickListener;
    private final OnVideoLongClickListener mLongClickListener;
    /** NEWTUBE(feed-avatars): set = cards show their channel's avatar, and tapping it calls this. */
    private OnVideoClickListener mChannelClickListener;
    /** Held here; ChannelAvatars holds it weakly, so it goes away with this adapter. */
    private final ChannelAvatars.Listener mAvatarListener = this::onAvatarsChanged;
    /** NEWTUBE(feed-layout): active card/row layout style and current grid column count. */
    private String mLayoutStyle = com.newtube.mobile.ui.common.FeedLayoutPrefs.STYLE_DEFAULT;
    private int mSpanCount = 1;

    public VideoCardAdapter(OnVideoClickListener clickListener) {
        this(clickListener, null);
    }

    public VideoCardAdapter(OnVideoClickListener clickListener, OnVideoLongClickListener longClickListener) {
        super(DIFF_CALLBACK);
        mClickListener = clickListener;
        mLongClickListener = longClickListener;
    }

    @Override
    public void onAttachedToRecyclerView(@NonNull RecyclerView recyclerView) {
        super.onAttachedToRecyclerView(recyclerView);
        mLayoutStyle = com.newtube.mobile.ui.common.FeedLayoutPrefs.getStyle(recyclerView.getContext());
        if (recyclerView.getLayoutManager() instanceof androidx.recyclerview.widget.GridLayoutManager) {
            mSpanCount = ((androidx.recyclerview.widget.GridLayoutManager) recyclerView.getLayoutManager()).getSpanCount();
        }
        com.newtube.mobile.ui.common.FeedLayoutPrefs.applyGridPadding(recyclerView, mLayoutStyle, mSpanCount);
    }

    /**
     * Re-read the user's selected feed view style and update recycler padding / item layouts when
     * returning from Settings or rotating between portrait and multi-column layouts.
     */
    @SuppressLint("NotifyDataSetChanged")
    public void syncLayoutStyle(@NonNull RecyclerView grid, int spanCount) {
        String nextStyle = com.newtube.mobile.ui.common.FeedLayoutPrefs.getStyle(grid.getContext());
        int safeSpan = Math.max(1, spanCount);
        com.newtube.mobile.ui.common.FeedLayoutPrefs.applyGridPadding(grid, nextStyle, safeSpan);
        boolean styleChanged = !nextStyle.equals(mLayoutStyle);
        boolean spanChanged = safeSpan != mSpanCount;
        mLayoutStyle = nextStyle;
        mSpanCount = safeSpan;
        if (styleChanged) {
            grid.getRecycledViewPool().clear();
            notifyDataSetChanged();
        } else if (spanChanged && com.newtube.mobile.ui.common.FeedLayoutPrefs.STYLE_YOUTUBE_HOME.equals(mLayoutStyle)) {
            notifyDataSetChanged();
        }
    }

    private static final DiffUtil.ItemCallback<Video> DIFF_CALLBACK = new DiffUtil.ItemCallback<Video>() {
        @Override
        public boolean areItemsTheSame(@NonNull Video oldItem, @NonNull Video newItem) {
            // Video#equals/hashCode are content-based (videoId/playlistId/channelId/...).
            return oldItem.equals(newItem);
        }

        @Override
        @SuppressLint("DiffUtilEquals")
        public boolean areContentsTheSame(@NonNull Video oldItem, @NonNull Video newItem) {
            // Video.equals() is identity-like (IDs only). A new instance with the same ID can
            // carry refreshed metadata and must be rebound; the same instance needs no rebind.
            return oldItem == newItem;
        }
    };

    @Override
    public int getItemViewType(int position) {
        // isChannel() alone also matches playlists delivered in the playlist-as-channel shape
        // (videoId/playlistId null + a VL... channelId — the standard shape of the user
        // Playlists section): those must stay thumbnail cards, not round-avatar channel rows.
        Video item = getItem(position);
        if (item.isChannel() && !item.isPlaylistAsChannel()) {
            return VIEW_TYPE_CHANNEL;
        }
        if (com.newtube.mobile.ui.common.FeedLayoutPrefs.STYLE_YOUTUBE_HOME.equals(mLayoutStyle)) {
            return VIEW_TYPE_VIDEO_YT_HOME;
        }
        if (com.newtube.mobile.ui.common.FeedLayoutPrefs.STYLE_YOUTUBE_LIST.equals(mLayoutStyle)) {
            return VIEW_TYPE_VIDEO_YT_LIST;
        }
        return VIEW_TYPE_VIDEO;
    }

    /**
     * NEWTUBE(feed-avatars): show each video card's channel avatar (Home, Subscriptions), opening the
     * channel through {@code onChannelClick} when tapped; null hides them. The browse screen calls
     * it once a section's new list is committed, before that list's cards are laid out; switching
     * on or off also refreshes cards kept from the previous list.
     */
    public void setChannelAvatars(OnVideoClickListener onChannelClick) {
        boolean changed = (mChannelClickListener == null) != (onChannelClick == null);
        mChannelClickListener = onChannelClick;
        if (onChannelClick != null) {
            ChannelAvatars.addListener(mAvatarListener);
        }
        if (changed && getItemCount() > 0) {
            notifyItemRangeChanged(0, getItemCount(), PAYLOAD_AVATAR);
        }
    }

    private void onAvatarsChanged(java.util.Set<String> ids) {
        if (mChannelClickListener == null) {
            return;
        }
        boolean all = ids.contains(ChannelAvatars.ALL);
        java.util.List<Video> current = getCurrentList();
        for (int i = 0; i < current.size(); i++) {
            Video video = current.get(i);
            if (!VideoViewHolder.hasChannelAvatar(video)) {
                continue;
            }
            String channelId = ChannelAvatars.channelIdOf(video);
            if (all || ids.contains(video.videoId) || channelId != null && ids.contains(channelId)) {
                notifyItemChanged(i, PAYLOAD_AVATAR);
            }
        }
    }

    /** Full-span rows (channel results) for the grid's SpanSizeLookup in multi-column layouts. */
    public boolean isFullSpan(int position) {
        return position >= 0 && position < getItemCount() && getItemViewType(position) == VIEW_TYPE_CHANNEL;
    }

    @NonNull
    @Override
    public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        LayoutInflater inflater = LayoutInflater.from(parent.getContext());
        if (viewType == VIEW_TYPE_CHANNEL) {
            return new ChannelViewHolder(inflater.inflate(R.layout.item_mobile_channel_card, parent, false), mClickListener);
        }
        int layoutRes;
        if (viewType == VIEW_TYPE_VIDEO_YT_HOME) {
            layoutRes = R.layout.item_video_card_yt_home;
        } else if (viewType == VIEW_TYPE_VIDEO_YT_LIST) {
            layoutRes = R.layout.item_video_card_yt_list;
        } else {
            layoutRes = R.layout.item_video_card;
        }
        return new VideoViewHolder(inflater.inflate(layoutRes, parent, false), mClickListener);
    }

    @Override
    public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
        if (holder instanceof ChannelViewHolder) {
            ((ChannelViewHolder) holder).bind(getItem(position), mLongClickListener);
        } else {
            VideoViewHolder card = (VideoViewHolder) holder;
            if (getItemViewType(position) == VIEW_TYPE_VIDEO_YT_HOME) {
                card.applyYouTubeHomeGeometry(mSpanCount);
            }
            card.bind(getItem(position), mLongClickListener);
            card.bindChannelAvatar(mChannelClickListener);
        }
    }

    @Override
    public void onViewRecycled(@NonNull RecyclerView.ViewHolder holder) {
        super.onViewRecycled(holder);
        if (holder instanceof VideoViewHolder) {
            ((VideoViewHolder) holder).unbind();
        } else if (holder instanceof ChannelViewHolder) {
            ((ChannelViewHolder) holder).unbind();
        }
    }

    /**
     * Force a re-bind of the given items in place.
     *
     * Needed for {@code VideoGroup.ACTION_SYNC} (e.g. DeArrow / unlocalized-title overrides):
     * those processors MUTATE the existing {@link Video} instances in place
     * ({@code video.deArrowTitle} / {@code video.altCardImageUrl}) rather than emitting new
     * ones, so {@code submitList()} can't detect the change - {@link #DIFF_CALLBACK}'s
     * {@code areContentsTheSame} sees the same object reference on both sides and skips the
     * bind. We locate each item by content identity ({@link Video#equals}) in the currently
     * displayed list and rebind that row so the crowd-sourced title/thumbnail actually shows.
     */
    public void refreshItems(java.util.List<Video> items) {
        java.util.List<Video> current = getCurrentList();
        for (Video item : items) {
            for (int i = 0; i < current.size(); i++) {
                if (current.get(i).equals(item)) {
                    // Payloaded change: RecyclerView reuses the bound holder (no change-animation
                    // cross-fade of the whole card) and the partial bind below skips the Glide
                    // reload unless the thumbnail URL actually changed. A bare notifyItemChanged
                    // here made the just-watched card visibly blink on every Browse resume (the
                    // resume sync only carries a percentWatched update).
                    notifyItemChanged(i, PAYLOAD_SYNC);
                }
            }
        }
    }

    /** Marker payload for in-place item mutations (watch progress, DeArrow overrides). */
    private static final Object PAYLOAD_SYNC = new Object();
    /** NEWTUBE(feed-avatars): the card's channel avatar arrived or changed (ChannelAvatars). */
    private static final Object PAYLOAD_AVATAR = new Object();

    @Override
    public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position,
            @NonNull java.util.List<Object> payloads) {
        if (!payloads.isEmpty() && holder instanceof VideoViewHolder) {
            VideoViewHolder card = (VideoViewHolder) holder;
            if (payloads.contains(PAYLOAD_SYNC)) {
                card.bindPartial(getItem(position));
            }
            // A sync can also bring the card its channel (Video.sync after playback).
            card.bindChannelAvatar(mChannelClickListener);
        } else {
            super.onBindViewHolder(holder, position, payloads);
        }
    }

    /**
     * Public for reuse by other screens that render the standard video card (kept public
     * after the channel page's old heterogeneous adapter was replaced by tabs, 2026-07-09).
     */
    public static class VideoViewHolder extends RecyclerView.ViewHolder {
        private final ImageView mThumbnail;
        private final View mThumbnailFrame;
        private final TextView mBadge;
        private final ProgressBar mWatchProgress;
        private final TextView mTitle;
        private final TextView mMeta;
        private final View mOverflow;
        private final ImageView mAvatar; // null on layouts without one
        private Video mVideo;
        private String mBoundThumbUrl;
        private String mBoundAvatarUrl;

        public VideoViewHolder(@NonNull View itemView, OnVideoClickListener clickListener) {
            super(itemView);

            mThumbnail = itemView.findViewById(R.id.video_thumbnail);
            mThumbnailFrame = itemView.findViewById(R.id.video_thumbnail_frame);
            mBadge = itemView.findViewById(R.id.video_badge);
            mWatchProgress = itemView.findViewById(R.id.video_watch_progress);
            mTitle = itemView.findViewById(R.id.video_title);
            mMeta = itemView.findViewById(R.id.video_meta);
            mOverflow = itemView.findViewById(R.id.video_overflow);
            mAvatar = itemView.findViewById(R.id.video_channel_avatar);

            itemView.setOnClickListener(v -> {
                if (mVideo != null && clickListener != null) {
                    if (mVideo.videoId != null) {
                        PlayerTransitionBridge.prepare(mThumbnailFrame, mBadge, mWatchProgress);
                    } else {
                        PlayerTransitionBridge.clear();
                    }
                    clickListener.onVideoClick(mVideo);
                }
            });
        }

        void applyYouTubeHomeGeometry(int spanCount) {
            float density = itemView.getResources().getDisplayMetrics().density;
            boolean multiColumn = spanCount > 1;
            ViewGroup.LayoutParams rawLp = itemView.getLayoutParams();
            if (rawLp instanceof ViewGroup.MarginLayoutParams) {
                ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) rawLp;
                int marginH = multiColumn ? Math.round(6f * density) : 0;
                if (lp.getMarginStart() != marginH || lp.getMarginEnd() != marginH) {
                    lp.setMarginStart(marginH);
                    lp.setMarginEnd(marginH);
                    itemView.setLayoutParams(lp);
                }
            }
            if (mThumbnailFrame instanceof com.google.android.material.card.MaterialCardView) {
                float radius = multiColumn ? 8f * density : 0f;
                ((com.google.android.material.card.MaterialCardView) mThumbnailFrame).setRadius(radius);
            }
        }

        public void bind(Video video, OnVideoLongClickListener longClickListener) {
            mVideo = video;
            Context context = itemView.getContext();

            itemView.setOnLongClickListener(v ->
                    mVideo != null && longClickListener != null && longClickListener.onVideoLongClick(mVideo));

            // ⋮ = the exact long-press context menu, just discoverable (Not interested, Open
            // channel, playlists...). Hidden when the host screen has no menu wired.
            if (mOverflow != null) {
                mOverflow.setVisibility(longClickListener == null ? View.GONE : View.VISIBLE);
                mOverflow.setOnClickListener(v -> {
                    if (mVideo != null && longClickListener != null) {
                        longClickListener.onVideoLongClick(mVideo);
                    }
                });
                // NEWTUBE(a11y): one of 40 identical "More options" otherwise.
                mOverflow.setContentDescription(video.getTitle() != null
                        ? context.getString(R.string.mobile_more_options_for, video.getTitle())
                        : context.getString(R.string.mobile_player_more));
            }

            mTitle.setText(video.getTitle());

            // "Channel · 1.2M views · 3 weeks ago" like YouTube; author-only when the
            // service didn't build the info line (e.g. some playlist rows).
            CharSequence meta = video.getSecondTitle();
            mMeta.setText(meta == null || meta.length() == 0 ? video.getAuthor() : meta);

            bindBadge(context, video);
            bindProgress(video);
            bindReadiness(video);
            bindThumbnail(context, video);
        }

        /**
         * Sync rebind for an item mutated in place (ACTION_SYNC): refresh the text/progress
         * views and only touch the thumbnail if its resolved URL changed (DeArrow override
         * arriving). Keeping the ImageView untouched for a same-URL sync is what stops the
         * just-watched card from blinking when Browse resumes after playback.
         */
        void bindPartial(Video video) {
            mVideo = video;
            Context context = itemView.getContext();

            mTitle.setText(video.getTitle());
            CharSequence meta = video.getSecondTitle();
            mMeta.setText(meta == null || meta.length() == 0 ? video.getAuthor() : meta);

            bindBadge(context, video);
            bindProgress(video);
            bindReadiness(video);

            String thumbnailUrl = thumbnailUrl(context, video);
            if (thumbnailUrl == null ? mBoundThumbUrl != null : !thumbnailUrl.equals(mBoundThumbUrl)) {
                bindThumbnail(context, video);
            }
        }

        private void bindBadge(Context context, Video video) {
            String badgeText;
            if (video.hasNewContent) {
                badgeText = context.getString(R.string.badge_new_content);
            } else if (video.isLive) {
                badgeText = context.getString(R.string.badge_live);
            } else if (video.isShorts) {
                badgeText = context.getString(R.string.header_shorts).toUpperCase();
            } else {
                badgeText = video.badge;
            }

            if (badgeText == null || badgeText.isEmpty()) {
                mBadge.setVisibility(View.GONE);
            } else {
                mBadge.setText(badgeText);
                mBadge.setBackgroundColor(ContextCompat.getColor(context,
                        video.isLive || video.isUpcoming ? R.color.mobile_color_badge_live_bg : R.color.mobile_color_badge_bg));
                mBadge.setVisibility(View.VISIBLE);
            }
        }

        /**
         * NEWTUBE(downloads): a download that is not playable yet (queued, fetching, finishing,
         * failed) keeps its thumbnail dimmed so it never reads as a ready video - the badge and
         * the meta line say what it is doing.
         */
        private void bindReadiness(Video video) {
            mThumbnail.setAlpha(video.isPendingDownload() ? 0.4f : 1f);
        }

        private void bindProgress(Video video) {
            // Count progress that's very close to zero (e.g. user closed the video immediately).
            int progress = video.percentWatched > 0 && video.percentWatched < 1 ? 1 : Math.round(video.percentWatched);

            if (progress > 0 && progress <= 100) {
                mWatchProgress.setProgress(progress);
                mWatchProgress.setVisibility(View.VISIBLE);
            } else {
                mWatchProgress.setVisibility(View.GONE);
            }
        }

        /**
         * SCROLL-JANK FIX: decode thumbnails downsampled to the card's real display size (not the
         * layout-determined size Glide would otherwise wait a measure pass for) and in RGB_565.
         * Thumbnails are opaque JPEGs, so 565 halves both decode work and the GPU texture upload
         * per card - the biggest per-frame cost while fling-scrolling the grid. Sized for the
         * portrait single-column feed (the largest card = full screen width); landscape splits
         * the wider dimension across 2+ columns, so this stays a correct downsample bound there.
         */
        private static int sThumbW;
        private static int sThumbH;

        private static int thumbWidth(Context context) {
            if (sThumbW == 0) {
                android.util.DisplayMetrics dm = context.getResources().getDisplayMetrics();
                sThumbW = Math.min(dm.widthPixels, dm.heightPixels);
                sThumbH = sThumbW * 9 / 16;
            }
            return sThumbW;
        }

        /**
         * The card's primary thumbnail request, without its view-only options (transition, error
         * fallback). NEWTUBE(scroll): shared with {@link com.newtube.mobile.ui.common.FeedThumbnailPreloader}
         * so a preloaded image has exactly the memory-cache key the bind will ask for (same URL,
         * size, transformation and decode format) and the card binds it with no network wait and
         * no fade.
         */
        public static com.bumptech.glide.RequestBuilder<android.graphics.drawable.Drawable> thumbnailRequest(
                com.bumptech.glide.RequestManager glide, Context context, Video video) {
            int w = thumbWidth(context);
            return glide
                    .load(thumbnailUrl(context, video))
                    .diskCacheStrategy(DiskCacheStrategy.ALL)
                    .format(DecodeFormat.PREFER_RGB_565)
                    .override(w, sThumbH)
                    .centerCrop();
        }

        public static String thumbnailUrl(Context context, Video video) {
            // NEWTUBE(ux): entries saved without an image (local history, link opens) get the
            // i.ytimg.com fallback here, so the preloader and the bind ask for the same URL.
            com.newtube.mobile.ui.common.LocalThumbnails.fill(video);
            return ClickbaitRemover.updateThumbnail(video, MainUIData.instance(context).getThumbQuality());
        }

        private void bindThumbnail(Context context, Video video) {
            String thumbnailUrl = thumbnailUrl(context, video);
            mBoundThumbUrl = thumbnailUrl;

            int w = thumbWidth(context);
            com.bumptech.glide.RequestBuilder<android.graphics.drawable.Drawable> request =
                    thumbnailRequest(Glide.with(context), context, video)
                    // Network loads fade in over the placeholder-colored card instead of popping;
                    // memory-cache hits skip the transition entirely, so scrolling stays crisp.
                    .transition(com.bumptech.glide.load.resource.drawable.DrawableTransitionOptions.withCrossFade(150));

            // NEWTUBE(startup): release-visible "first thumbnail on screen" milestone. The listener
            // is attached only until it has fired once per process.
            if (com.newtube.mobile.LaunchMilestones.wantsFirstThumb()) {
                request = request.addListener(FIRST_THUMB_LISTENER);
            }

            // At the default thumb quality the primary URL IS the card URL, so a fallback request
            // would be identical - only pay the second RequestBuilder when it can actually differ.
            String fallbackUrl = video.getCardImageUrl();
            if (fallbackUrl != null && !fallbackUrl.equals(thumbnailUrl)) {
                request = request.error(Glide.with(context)
                        .load(fallbackUrl)
                        .format(DecodeFormat.PREFER_RGB_565)
                        .override(w, sThumbH)
                        .centerCrop());
            }

            request.into(mThumbnail);
        }

        private static final com.bumptech.glide.request.RequestListener<android.graphics.drawable.Drawable> FIRST_THUMB_LISTENER =
                new com.bumptech.glide.request.RequestListener<android.graphics.drawable.Drawable>() {
                    @Override
                    public boolean onLoadFailed(com.bumptech.glide.load.engine.GlideException e, Object model,
                            com.bumptech.glide.request.target.Target<android.graphics.drawable.Drawable> target,
                            boolean isFirstResource) {
                        return false;
                    }

                    @Override
                    public boolean onResourceReady(android.graphics.drawable.Drawable resource, Object model,
                            com.bumptech.glide.request.target.Target<android.graphics.drawable.Drawable> target,
                            com.bumptech.glide.load.DataSource dataSource, boolean isFirstResource) {
                        com.newtube.mobile.LaunchMilestones.onFirstThumb(dataSource);
                        return false;
                    }
                };

        /**
         * NEWTUBE(feed-avatars): the channel avatar left of the title, on a video card of a screen
         * that wants them ({@code onChannelClick} set). Its URL comes from {@link ChannelAvatars};
         * an unknown one shows the placeholder circle and is asked for, and the adapter rebinds
         * this when it arrives.
         */
        public void bindChannelAvatar(OnVideoClickListener onChannelClick) {
            if (mAvatar == null) {
                return;
            }
            Video video = mVideo;
            if (onChannelClick == null || video == null || !hasChannelAvatar(video)) {
                if (mAvatar.getVisibility() != View.GONE) {
                    mAvatar.setVisibility(View.GONE);
                    Glide.with(itemView.getContext().getApplicationContext()).clear(mAvatar);
                    mBoundAvatarUrl = null;
                }
                return;
            }

            Context context = itemView.getContext();
            mAvatar.setVisibility(View.VISIBLE);
            mAvatar.setOnClickListener(v -> {
                if (mVideo != null) {
                    PlayerTransitionBridge.clear();
                    onChannelClick.onVideoClick(mVideo);
                }
            });
            String author = video.getAuthor();
            mAvatar.setContentDescription(author != null && !author.isEmpty()
                    ? context.getString(R.string.mobile_card_go_to_channel, author)
                    : context.getString(R.string.open_channel));

            int size = context.getResources().getDimensionPixelSize(R.dimen.mobile_card_avatar_size);
            ChannelAvatars.request(video); // no-op when known and fresh
            String url = ChannelAvatars.sized(ChannelAvatars.get(video), size);
            if (url == null) {
                mBoundAvatarUrl = null;
                Glide.with(context.getApplicationContext()).clear(mAvatar);
                mAvatar.setImageResource(R.drawable.bg_card_avatar_placeholder);
                return;
            }
            if (url.equals(mBoundAvatarUrl)) {
                return; // already showing (or loading) it: no flash on a rebind
            }
            mBoundAvatarUrl = url;
            Glide.with(context)
                    .load(url)
                    .override(size)
                    .circleCrop()
                    .placeholder(R.drawable.bg_card_avatar_placeholder)
                    .error(R.drawable.bg_card_avatar_placeholder)
                    .transition(com.bumptech.glide.load.resource.drawable.DrawableTransitionOptions.withCrossFade(150))
                    .into(mAvatar);
        }

        /**
         * A single video. A mix or a playlist has no one channel to show (YouTube shows none there
         * either; a mix's menu names no channel), nor has a channel row.
         */
        static boolean hasChannelAvatar(Video video) {
            // #146: music videos come with a hidden radio playlist (playlistId "RD..."), so
            // "has a playlist" left every music video without its avatar. Only a mix or playlist
            // card (badge text such as "Mix" / "50 videos" and no duration) names no channel.
            return video.videoId != null
                    && (!video.hasPlaylist() || (!video.isMix() && !video.isPlaylistCard()));
        }

        public void unbind() {
            mVideo = null;
            mBoundThumbUrl = null;
            Glide.with(itemView.getContext().getApplicationContext()).clear(mThumbnail);
            if (mAvatar != null && mBoundAvatarUrl != null) {
                Glide.with(itemView.getContext().getApplicationContext()).clear(mAvatar);
                mAvatar.setImageResource(R.drawable.bg_card_avatar_placeholder);
            }
            mBoundAvatarUrl = null;
        }
    }

    /**
     * Channel result row: round avatar (the channel item's cardImageUrl IS the avatar) +
     * name + "subscribers · N videos". Tap routes through the same click listener — the
     * presenters' onVideoItemClicked already opens the mobile channel screen for
     * {@code Video.isChannel()} items; long-press/⋮-less row keeps the context menu too.
     */
    static class ChannelViewHolder extends RecyclerView.ViewHolder {
        private final ImageView mAvatar;
        private final TextView mName;
        private final TextView mMeta;
        private Video mVideo;

        ChannelViewHolder(@NonNull View itemView, OnVideoClickListener clickListener) {
            super(itemView);

            mAvatar = itemView.findViewById(R.id.channel_avatar);
            mName = itemView.findViewById(R.id.channel_name);
            mMeta = itemView.findViewById(R.id.channel_meta);

            itemView.setOnClickListener(v -> {
                if (mVideo != null && clickListener != null) {
                    PlayerTransitionBridge.clear();
                    clickListener.onVideoClick(mVideo);
                }
            });
        }

        void bind(Video video, OnVideoLongClickListener longClickListener) {
            mVideo = video;

            itemView.setOnLongClickListener(v ->
                    mVideo != null && longClickListener != null && longClickListener.onVideoLongClick(mVideo));

            mName.setText(video.getTitle());

            // secondTitle = subscriber count, badge = "N videos" (see MediaItemImpl mapping).
            CharSequence subs = video.getSecondTitle();
            String videosCount = video.badge;
            StringBuilder meta = new StringBuilder();
            if (subs != null && subs.length() > 0) {
                meta.append(subs);
            }
            if (videosCount != null && !videosCount.isEmpty()) {
                if (meta.length() > 0) {
                    meta.append(com.newtube.mobile.ui.common.MetaSeparator.DOT);
                }
                meta.append(videosCount);
            }
            mMeta.setText(meta);
            mMeta.setVisibility(meta.length() == 0 ? View.GONE : View.VISIBLE);

            Glide.with(itemView.getContext())
                    .load(video.getCardImageUrl())
                    .circleCrop()
                    .placeholder(R.drawable.ic_watch_channel_placeholder)
                    .error(R.drawable.ic_watch_channel_placeholder)
                    .into(mAvatar);
        }

        void unbind() {
            mVideo = null;
            Glide.with(itemView.getContext().getApplicationContext()).clear(mAvatar);
        }
    }
}
