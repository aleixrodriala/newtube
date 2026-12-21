package com.newtube.mobile.ui.playback;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.constraintlayout.widget.ConstraintLayout;
import androidx.core.content.ContextCompat;
import androidx.media3.exoplayer.ExoPlayer;

import com.google.android.material.card.MaterialCardView;
import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video;
import com.liskovsoft.smartyoutubetv2.tv.R;
import com.newtube.mobile.ui.common.Haptics;
import com.newtube.mobile.ui.common.Motion;
import com.newtube.mobile.ui.common.ThemeMode;

/**
 * NEWTUBE(mini-player-styles): shared view binding, layout styling, seek/metadata actions,
 * press-and-hold move-to-corner drag, and pinch-to-resize for the in-app mini-player.
 *
 * <p>Used by both {@code MobileBrowseActivity} (ConstraintLayout parent) and
 * {@code MobileMiniPlayerController} (FrameLayout overlay parent) so all four host screens behave
 * identically.</p>
 */
public final class MiniPlayerStyleHelper {

    public interface Callbacks {
        boolean canInteract();

        void onClose();

        void onBoundsChanged();

        void onPlayPauseUpdated(ExoPlayer player);
    }

    private static final float DRAG_LIFT_SCALE = 1.04f;
    private static final float DRAG_LIFT_ALPHA = 0.94f;
    private static final long SNAP_SETTLE_MS = 220L;
    private static final int BAR_VIDEO_WIDTH_DP = 120;
    private static final int FLOATING_CONTROLS_CLOSE_DP = 32;
    private static final int FLOATING_CONTROLS_CLOSE_MARGIN_DP = 4;
    private static final int FLOATING_CONTROLS_CLOSE_PADDING_DP = 8;
    private static final int FLOATING_CONTROLS_ROW_BOTTOM_MARGIN_DP = 10;
    private static final int COMPACT_CLOSE_DP = 48;
    private static final int COMPACT_CLOSE_PADDING_DP = 15;
    private static final int CARD_CORNER_DP = 12;

    private final View mCard;
    private final View mVideoBox;
    private final View mOverlayControls;
    private final ImageButton mSeekBack;
    private final ImageButton mPlayPause;
    private final ImageButton mSeekForward;
    private final ImageButton mClose;
    private final View mBarPanel;
    private final TextView mBarTitle;
    private final TextView mBarChannel;
    private final ImageButton mBarClose;
    private final ImageButton mBarSeekBack;
    private final ImageButton mBarPlayPause;
    private final ImageButton mBarSeekForward;
    private final ProgressBar mProgress;
    private final int mTopOffsetPx;
    private final int mBottomOffsetPx;
    private final int mBottomNavViewId;
    private final Callbacks mCallbacks;

    @Nullable
    private MiniCardSwipe mSwipe;
    @Nullable
    private TouchController mTouchController;

    public MiniPlayerStyleHelper(
            View card,
            int topOffsetPx,
            int bottomOffsetPx,
            int bottomNavViewId,
            Callbacks callbacks) {
        mCard = card;
        mTopOffsetPx = topOffsetPx;
        mBottomOffsetPx = bottomOffsetPx;
        mBottomNavViewId = bottomNavViewId;
        mCallbacks = callbacks;

        mVideoBox = card.findViewById(R.id.mobile_mini_video_box);
        mOverlayControls = card.findViewById(R.id.mobile_mini_overlay_controls);
        mSeekBack = card.findViewById(R.id.mobile_mini_seek_back);
        mPlayPause = card.findViewById(R.id.mobile_mini_play_pause);
        mSeekForward = card.findViewById(R.id.mobile_mini_seek_forward);
        mClose = card.findViewById(R.id.mobile_mini_close);
        mBarPanel = card.findViewById(R.id.mobile_mini_bar_panel);
        mBarTitle = card.findViewById(R.id.mobile_mini_bar_title);
        mBarChannel = card.findViewById(R.id.mobile_mini_bar_channel);
        mBarClose = card.findViewById(R.id.mobile_mini_bar_close);
        mBarSeekBack = card.findViewById(R.id.mobile_mini_bar_seek_back);
        mBarPlayPause = card.findViewById(R.id.mobile_mini_bar_play_pause);
        mBarSeekForward = card.findViewById(R.id.mobile_mini_bar_seek_forward);
        mProgress = card.findViewById(R.id.mobile_mini_progress);

        wireButtons();
    }

    private void wireButtons() {
        View.OnClickListener playPause = v -> {
            ExoPlayer player = MiniPlayerBridge.getPlayer();
            if (player != null) {
                player.setPlayWhenReady(!player.getPlayWhenReady());
                mCallbacks.onPlayPauseUpdated(player);
            }
        };
        View.OnClickListener seekBack = v -> seekBy(MiniPlayerBridge.getPlayer(), -MiniPlayerPrefs.SEEK_STEP_MS);
        View.OnClickListener seekForward = v -> seekBy(MiniPlayerBridge.getPlayer(), MiniPlayerPrefs.SEEK_STEP_MS);
        View.OnClickListener close = v -> mCallbacks.onClose();

        mPlayPause.setOnClickListener(playPause);
        mBarPlayPause.setOnClickListener(playPause);
        mSeekBack.setOnClickListener(seekBack);
        mBarSeekBack.setOnClickListener(seekBack);
        mSeekForward.setOnClickListener(seekForward);
        mBarSeekForward.setOnClickListener(seekForward);
        mClose.setOnClickListener(close);
        mBarClose.setOnClickListener(close);
    }

    /** Wire sideways swipe-to-dismiss alongside long-press move and 2-finger pinch resize. */
    @SuppressLint("ClickableViewAccessibility")
    public void attachGestures(MiniCardSwipe swipe, View... touchTargets) {
        mSwipe = swipe;
        mTouchController = new TouchController(mCard.getContext());
        for (View target : touchTargets) {
            if (target != null) {
                target.setOnTouchListener(mTouchController);
            }
        }
    }

    public void stopGestures() {
        if (mTouchController != null) {
            mTouchController.cancelActive();
        }
        if (mSwipe != null) {
            mSwipe.stop();
        }
    }

    public void applyStyle() {
        Context context = mCard.getContext();
        String style = MiniPlayerPrefs.getStyle(context);
        String position = MiniPlayerPrefs.getPosition(context);
        int widthDp = resolveAvailableWidthDp(MiniPlayerPrefs.getWidthDp(context));
        applyStyleInternal(style, position, widthDp);
    }

    private void applyStyleInternal(String style, String position, int widthDp) {
        Context context = mCard.getContext();
        float density = context.getResources().getDisplayMetrics().density;
        boolean isBar = MiniPlayerPrefs.isBar(style);
        boolean isControls = MiniPlayerPrefs.STYLE_CONTROLS.equals(style);
        boolean isTop = MiniPlayerPrefs.isTop(position);
        boolean isStart = MiniPlayerPrefs.isStart(position);

        int marginPx = Math.round(MiniPlayerPrefs.MARGIN_DP * density);
        int barMarginHPx = Math.round(MiniPlayerPrefs.BAR_MARGIN_H_DP * density);
        int cardWPx = Math.round(widthDp * density);
        int cardHPx = Math.round(MiniPlayerPrefs.cardHeightDp(widthDp) * density);
        int barHPx = Math.round(MiniPlayerPrefs.BAR_HEIGHT_DP * density);

        if (mCard instanceof MaterialCardView) {
            MaterialCardView cardView = (MaterialCardView) mCard;
            cardView.setRadius(CARD_CORNER_DP * density);
            if (isBar) {
                cardView.setCardBackgroundColor(ThemeMode.color(context, R.attr.newtubeColorSurface));
                cardView.setCardElevation(6f * density);
                cardView.setStrokeWidth(Math.max(1, Math.round(density)));
                cardView.setStrokeColor(ContextCompat.getColor(context, R.color.mobile_color_divider));
            } else {
                cardView.setCardBackgroundColor(Color.BLACK);
                cardView.setCardElevation(8f * density);
                cardView.setStrokeWidth(0);
            }
        }

        // Video box geometry: full card for floating styles, fixed start slot for docked bar.
        FrameLayout.LayoutParams videoLp = (FrameLayout.LayoutParams) mVideoBox.getLayoutParams();
        if (isBar) {
            videoLp.width = Math.round(BAR_VIDEO_WIDTH_DP * density);
            videoLp.height = ViewGroup.LayoutParams.MATCH_PARENT;
            videoLp.gravity = Gravity.START | Gravity.CENTER_VERTICAL;
        } else {
            videoLp.width = ViewGroup.LayoutParams.MATCH_PARENT;
            videoLp.height = ViewGroup.LayoutParams.MATCH_PARENT;
            videoLp.gravity = Gravity.CENTER;
        }
        mVideoBox.setLayoutParams(videoLp);

        // Toggle floating controls vs bar panel.
        mOverlayControls.setVisibility(isBar ? View.GONE : View.VISIBLE);
        mClose.setVisibility(isBar ? View.GONE : View.VISIBLE);
        mBarPanel.setVisibility(isBar ? View.VISIBLE : View.GONE);

        if (!isBar) {
            mSeekBack.setVisibility(isControls ? View.VISIBLE : View.GONE);
            mSeekForward.setVisibility(isControls ? View.VISIBLE : View.GONE);

            FrameLayout.LayoutParams controlsLp = (FrameLayout.LayoutParams) mOverlayControls.getLayoutParams();
            if (isControls) {
                // Keep the 3-button row clearly below the top-end close button even at 150dp wide.
                controlsLp.gravity = Gravity.CENTER_HORIZONTAL | Gravity.BOTTOM;
                controlsLp.bottomMargin = Math.round(FLOATING_CONTROLS_ROW_BOTTOM_MARGIN_DP * density);
            } else {
                controlsLp.gravity = Gravity.CENTER;
                controlsLp.bottomMargin = 0;
            }
            mOverlayControls.setLayoutParams(controlsLp);

            int spacingPx = Math.round((widthDp < 200 ? 6 : widthDp < 230 ? 8 : 12) * density);
            LinearLayout.LayoutParams backLp = (LinearLayout.LayoutParams) mSeekBack.getLayoutParams();
            backLp.setMarginEnd(spacingPx);
            mSeekBack.setLayoutParams(backLp);
            LinearLayout.LayoutParams fwdLp = (LinearLayout.LayoutParams) mSeekForward.getLayoutParams();
            fwdLp.setMarginStart(spacingPx);
            mSeekForward.setLayoutParams(fwdLp);

            FrameLayout.LayoutParams closeLp = (FrameLayout.LayoutParams) mClose.getLayoutParams();
            if (isControls) {
                int closeSize = Math.round(FLOATING_CONTROLS_CLOSE_DP * density);
                int closeMargin = Math.round(FLOATING_CONTROLS_CLOSE_MARGIN_DP * density);
                int closePad = Math.round(FLOATING_CONTROLS_CLOSE_PADDING_DP * density);
                closeLp.width = closeSize;
                closeLp.height = closeSize;
                closeLp.setMargins(0, closeMargin, closeMargin, 0);
                mClose.setPadding(closePad, closePad, closePad, closePad);
                mClose.setBackgroundResource(R.drawable.bg_mini_scrim_circle);
            } else {
                int closeSize = Math.round(COMPACT_CLOSE_DP * density);
                int closePad = Math.round(COMPACT_CLOSE_PADDING_DP * density);
                closeLp.width = closeSize;
                closeLp.height = closeSize;
                closeLp.setMargins(0, 0, 0, 0);
                mClose.setPadding(closePad, closePad, closePad, closePad);
                mClose.setBackgroundResource(R.drawable.bg_mini_scrim_circle_touch);
            }
            mClose.setLayoutParams(closeLp);
        }

        // Progress track contrasts with the surface behind it.
        int trackColor = ContextCompat.getColor(context,
                isBar ? R.color.mobile_color_track : R.color.mobile_color_progress_track);
        mProgress.setProgressBackgroundTintList(ColorStateList.valueOf(trackColor));

        // Position and size inside the host's parent container.
        ViewGroup.LayoutParams rawLp = mCard.getLayoutParams();
        if (rawLp instanceof ConstraintLayout.LayoutParams) {
            ConstraintLayout.LayoutParams lp = (ConstraintLayout.LayoutParams) rawLp;
            lp.height = isBar ? barHPx : cardHPx;
            lp.width = isBar ? 0 : cardWPx;

            lp.topToTop = isTop ? ConstraintLayout.LayoutParams.PARENT_ID : ConstraintLayout.LayoutParams.UNSET;
            lp.topToBottom = ConstraintLayout.LayoutParams.UNSET;
            if (isTop) {
                lp.bottomToTop = ConstraintLayout.LayoutParams.UNSET;
                lp.bottomToBottom = ConstraintLayout.LayoutParams.UNSET;
                lp.topMargin = mTopOffsetPx + marginPx;
                lp.bottomMargin = 0;
            } else {
                if (mBottomNavViewId != View.NO_ID) {
                    lp.bottomToTop = mBottomNavViewId;
                    lp.bottomToBottom = ConstraintLayout.LayoutParams.UNSET;
                } else {
                    lp.bottomToTop = ConstraintLayout.LayoutParams.UNSET;
                    lp.bottomToBottom = ConstraintLayout.LayoutParams.PARENT_ID;
                }
                lp.topMargin = 0;
                lp.bottomMargin = marginPx;
            }

            if (isBar) {
                lp.startToStart = ConstraintLayout.LayoutParams.PARENT_ID;
                lp.endToEnd = ConstraintLayout.LayoutParams.PARENT_ID;
                lp.setMarginStart(barMarginHPx);
                lp.setMarginEnd(barMarginHPx);
            } else if (isStart) {
                lp.startToStart = ConstraintLayout.LayoutParams.PARENT_ID;
                lp.endToEnd = ConstraintLayout.LayoutParams.UNSET;
                lp.setMarginStart(marginPx);
                lp.setMarginEnd(0);
            } else {
                lp.startToStart = ConstraintLayout.LayoutParams.UNSET;
                lp.endToEnd = ConstraintLayout.LayoutParams.PARENT_ID;
                lp.setMarginStart(0);
                lp.setMarginEnd(marginPx);
            }
            mCard.setLayoutParams(lp);
        } else if (rawLp instanceof FrameLayout.LayoutParams) {
            FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) rawLp;
            lp.width = isBar ? ViewGroup.LayoutParams.MATCH_PARENT : cardWPx;
            lp.height = isBar ? barHPx : cardHPx;
            int vGravity = isTop ? Gravity.TOP : Gravity.BOTTOM;
            int hGravity = isBar ? Gravity.CENTER_HORIZONTAL : (isStart ? Gravity.START : Gravity.END);
            lp.gravity = vGravity | hGravity;
            lp.topMargin = isTop ? mTopOffsetPx + marginPx : 0;
            lp.bottomMargin = isTop ? 0 : mBottomOffsetPx + marginPx;
            if (isBar) {
                lp.setMarginStart(barMarginHPx);
                lp.setMarginEnd(barMarginHPx);
            } else {
                lp.setMarginStart(isStart ? marginPx : 0);
                lp.setMarginEnd(isStart ? 0 : marginPx);
            }
            mCard.setLayoutParams(lp);
        }

        // Tag the card with whether it occupies the bottom edge so MiniPlayerListInset &
        // MobileSnackbar know not to reserve/anchor at the bottom for top-docked players.
        mCard.setTag(R.id.mobile_mini_player, isTop ? Boolean.FALSE : Boolean.TRUE);
    }

    public static boolean isDockedAtBottom(@Nullable View miniCard) {
        if (miniCard == null) {
            return false;
        }
        Object tag = miniCard.getTag(R.id.mobile_mini_player);
        if (tag instanceof Boolean) {
            return (Boolean) tag;
        }
        return !MiniPlayerPrefs.isTop(MiniPlayerPrefs.getPosition(miniCard.getContext()));
    }

    public void updatePlayPauseIcons(boolean playing) {
        int iconRes = playing ? R.drawable.ic_player_pause : R.drawable.ic_player_play;
        mPlayPause.setImageResource(iconRes);
        mBarPlayPause.setImageResource(iconRes);
    }

    public void updateMetadata(@Nullable Video video) {
        if (video == null) {
            mBarTitle.setText("");
            mBarChannel.setText("");
            mBarChannel.setVisibility(View.GONE);
            return;
        }
        String title = video.getTitle();
        String author = video.getAuthor();
        mBarTitle.setText(!TextUtils.isEmpty(title) ? title : "");
        if (!TextUtils.isEmpty(author)) {
            mBarChannel.setText(author);
            mBarChannel.setVisibility(View.VISIBLE);
        } else {
            mBarChannel.setText("");
            mBarChannel.setVisibility(View.GONE);
        }
    }

    public void setControlsAlpha(float alpha) {
        for (View view : controlViews()) {
            view.animate().cancel();
            view.setAlpha(alpha);
        }
    }

    public void fadeInControls(long durationMs) {
        for (View view : controlViews()) {
            view.animate().alpha(1f).setDuration(durationMs)
                    .setInterpolator(Motion.STANDARD).start();
        }
    }

    private View[] controlViews() {
        return new View[] {
                mOverlayControls, mClose, mBarPanel, mProgress
        };
    }

    public static void seekBy(@Nullable ExoPlayer player, long deltaMs) {
        if (player == null) {
            return;
        }
        long target = MiniPlayerPrefs.seekTargetMs(player.getCurrentPosition(), player.getDuration(), deltaMs);
        player.seekTo(target);
    }

    private int resolveAvailableWidthDp(int requestedDp) {
        float density = mCard.getResources().getDisplayMetrics().density;
        int parentWidth = mCard.getParent() instanceof View ? ((View) mCard.getParent()).getWidth() : 0;
        if (parentWidth <= 0) {
            parentWidth = mCard.getResources().getDisplayMetrics().widthPixels;
        }
        int maxAvailableDp = Math.round(parentWidth / density) - (MiniPlayerPrefs.MARGIN_DP * 2);
        return MiniPlayerPrefs.clampWidthDp(requestedDp, maxAvailableDp);
    }

    private void setFloatingSizeLive(int widthDp) {
        float density = mCard.getResources().getDisplayMetrics().density;
        ViewGroup.LayoutParams lp = mCard.getLayoutParams();
        if (lp == null) {
            return;
        }
        lp.width = Math.round(widthDp * density);
        lp.height = Math.round(MiniPlayerPrefs.cardHeightDp(widthDp) * density);
        mCard.setLayoutParams(lp);
    }

    private void handleDropToCorner(float startLeft, float startTop) {
        View parent = mCard.getParent() instanceof View ? (View) mCard.getParent() : null;
        if (parent == null || parent.getWidth() <= 0 || parent.getHeight() <= 0) {
            mCard.animate().translationX(0f).translationY(0f).scaleX(1f).scaleY(1f).alpha(1f)
                    .setDuration(SNAP_SETTLE_MS).setInterpolator(Motion.STANDARD).start();
            return;
        }

        Context context = mCard.getContext();
        String style = MiniPlayerPrefs.getStyle(context);
        String oldPos = MiniPlayerPrefs.getPosition(context);
        float centerX = startLeft + mCard.getTranslationX() + mCard.getWidth() / 2f;
        float centerY = startTop + mCard.getTranslationY() + mCard.getHeight() / 2f;
        String newPos = MiniPlayerPrefs.isBar(style)
                ? MiniPlayerPrefs.flipVerticalForBar(oldPos, centerY, parent.getHeight())
                : MiniPlayerPrefs.nearestCorner(centerX, centerY, parent.getWidth(), parent.getHeight());

        float currentVisualLeft = mCard.getLeft() + mCard.getTranslationX();
        float currentVisualTop = mCard.getTop() + mCard.getTranslationY();

        if (!newPos.equals(oldPos)) {
            MiniPlayerPrefs.setPosition(context, newPos);
            Haptics.click(mCard);
            applyStyle();
            mCard.post(() -> {
                float dx = currentVisualLeft - mCard.getLeft();
                float dy = currentVisualTop - mCard.getTop();
                mCard.setTranslationX(dx);
                mCard.setTranslationY(dy);
                mCard.animate()
                        .translationX(0f)
                        .translationY(0f)
                        .scaleX(1f)
                        .scaleY(1f)
                        .alpha(1f)
                        .setDuration(SNAP_SETTLE_MS)
                        .setInterpolator(Motion.STANDARD)
                        .withEndAction(mCallbacks::onBoundsChanged)
                        .start();
            });
        } else {
            mCard.animate()
                    .translationX(0f)
                    .translationY(0f)
                    .scaleX(1f)
                    .scaleY(1f)
                    .alpha(1f)
                    .setDuration(SNAP_SETTLE_MS)
                    .setInterpolator(Motion.STANDARD)
                    .withEndAction(mCallbacks::onBoundsChanged)
                    .start();
        }
    }

    /**
     * Combines 1-finger tap (expand), 1-finger sideways swipe (dismiss via {@link MiniCardSwipe}),
     * 1-finger long-press &amp; drag (move to corner / top-bottom dock), and 2-finger pinch
     * (live resize of floating cards).
     */
    private final class TouchController implements View.OnTouchListener {
        private final Handler mHandler = new Handler(Looper.getMainLooper());
        private final int mTouchSlop;
        private final int mLongPressTimeoutMs;
        private final ScaleGestureDetector mScaleDetector;

        private float mDownRawX;
        private float mDownRawY;
        private float mStartLeft;
        private float mStartTop;
        private boolean mLongPressArmed;
        private boolean mMoving;
        private boolean mPinching;
        private boolean mIgnoring;
        private int mPinchWidthDp;
        private float mPinchWidthDpFloat;
        private int mLastPresetTick;
        @Nullable
        private View mPressedView;

        private final Runnable mLongPressRunnable = this::onLongPressFired;

        TouchController(Context context) {
            mTouchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
            mLongPressTimeoutMs = ViewConfiguration.getLongPressTimeout();
            mScaleDetector = new ScaleGestureDetector(context, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
                @Override
                public boolean onScaleBegin(@NonNull ScaleGestureDetector detector) {
                    if (!mCallbacks.canInteract() || MiniPlayerPrefs.isBar(MiniPlayerPrefs.getStyle(context))) {
                        return false;
                    }
                    mPinching = true;
                    mPinchWidthDp = resolveAvailableWidthDp(MiniPlayerPrefs.getWidthDp(context));
                    mPinchWidthDpFloat = mPinchWidthDp;
                    mLastPresetTick = MiniPlayerPrefs.sizePresetFor(mPinchWidthDp);
                    cancelLongPress();
                    if (mSwipe != null) {
                        mSwipe.stop();
                    }
                    ViewParent parent = mCard.getParent();
                    if (parent != null) {
                        parent.requestDisallowInterceptTouchEvent(true);
                    }
                    return true;
                }

                @Override
                public boolean onScale(@NonNull ScaleGestureDetector detector) {
                    if (!mPinching) {
                        return false;
                    }
                    float maxAvailable = resolveAvailableWidthDp(MiniPlayerPrefs.MAX_WIDTH_DP);
                    mPinchWidthDpFloat = Math.max(MiniPlayerPrefs.MIN_WIDTH_DP,
                            Math.min(maxAvailable, mPinchWidthDpFloat * detector.getScaleFactor()));
                    int next = Math.round(mPinchWidthDpFloat);
                    if (next != mPinchWidthDp) {
                        mPinchWidthDp = next;
                        setFloatingSizeLive(next);
                        int preset = MiniPlayerPrefs.sizePresetFor(next);
                        if (preset != MiniPlayerPrefs.SIZE_CUSTOM && preset != mLastPresetTick) {
                            Haptics.tick(mCard);
                        }
                        mLastPresetTick = preset;
                    }
                    return true;
                }

                @Override
                public void onScaleEnd(@NonNull ScaleGestureDetector detector) {
                    if (mPinching) {
                        MiniPlayerPrefs.setWidthDp(context, mPinchWidthDp);
                        applyStyle();
                        mCard.post(mCallbacks::onBoundsChanged);
                    }
                }
            });
        }

        private void onLongPressFired() {
            if (!mLongPressArmed || mPinching || !mCallbacks.canInteract()) {
                return;
            }
            mLongPressArmed = false;
            mMoving = true;
            mStartLeft = mCard.getLeft();
            mStartTop = mCard.getTop();
            if (mSwipe != null) {
                mSwipe.stop();
            }
            if (mPressedView != null) {
                MotionEvent cancel = MotionEvent.obtain(0, 0, MotionEvent.ACTION_CANCEL, 0f, 0f, 0);
                mPressedView.onTouchEvent(cancel);
                cancel.recycle();
            }
            ViewParent parent = mCard.getParent();
            if (parent != null) {
                parent.requestDisallowInterceptTouchEvent(true);
            }
            mCard.animate().cancel();
            mCard.animate().scaleX(DRAG_LIFT_SCALE).scaleY(DRAG_LIFT_SCALE).alpha(DRAG_LIFT_ALPHA)
                    .setDuration(100L).setInterpolator(Motion.STANDARD).start();
            Haptics.longPress(mCard);
        }

        private void cancelLongPress() {
            mLongPressArmed = false;
            mHandler.removeCallbacks(mLongPressRunnable);
        }

        void cancelActive() {
            cancelLongPress();
            mMoving = false;
            mPinching = false;
            mIgnoring = false;
            mPressedView = null;
        }

        @Override
        @SuppressLint("ClickableViewAccessibility")
        public boolean onTouch(View view, MotionEvent event) {
            boolean isBar = MiniPlayerPrefs.isBar(MiniPlayerPrefs.getStyle(mCard.getContext()));
            if (!isBar) {
                mScaleDetector.onTouchEvent(event);
            }

            int action = event.getActionMasked();
            switch (action) {
                case MotionEvent.ACTION_DOWN:
                    mDownRawX = event.getRawX();
                    mDownRawY = event.getRawY();
                    mPressedView = view;
                    mMoving = false;
                    mPinching = false;
                    mIgnoring = false;
                    mLongPressArmed = mCallbacks.canInteract();
                    if (mLongPressArmed) {
                        mHandler.removeCallbacks(mLongPressRunnable);
                        mHandler.postDelayed(mLongPressRunnable, mLongPressTimeoutMs);
                    }
                    if (mSwipe != null) {
                        mSwipe.onTouch(view, event);
                    }
                    return false;

                case MotionEvent.ACTION_POINTER_DOWN:
                    cancelLongPress();
                    if (mMoving) {
                        mMoving = false;
                        handleDropToCorner(mStartLeft, mStartTop);
                    }
                    if (mSwipe != null) {
                        mSwipe.onTouch(view, event);
                    }
                    if (!isBar) {
                        // Cancel pending click on the card so finishing a pinch never expands it.
                        MotionEvent cancel = MotionEvent.obtain(event);
                        cancel.setAction(MotionEvent.ACTION_CANCEL);
                        view.onTouchEvent(cancel);
                        cancel.recycle();
                        mIgnoring = true;
                        return true;
                    }
                    return false;

                case MotionEvent.ACTION_MOVE:
                    if (mPinching || mIgnoring) {
                        return true;
                    }
                    float dx = event.getRawX() - mDownRawX;
                    float dy = event.getRawY() - mDownRawY;
                    if (mMoving) {
                        mCard.setTranslationX(isBar ? 0f : dx);
                        mCard.setTranslationY(dy);
                        return true;
                    }
                    if (mLongPressArmed && (Math.abs(dx) > mTouchSlop || Math.abs(dy) > mTouchSlop)) {
                        cancelLongPress();
                    }
                    return mSwipe != null && mSwipe.onTouch(view, event);

                case MotionEvent.ACTION_UP:
                    cancelLongPress();
                    if (mPinching || mIgnoring) {
                        mPinching = false;
                        mIgnoring = false;
                        mPressedView = null;
                        return true;
                    }
                    if (mMoving) {
                        mMoving = false;
                        mPressedView = null;
                        handleDropToCorner(mStartLeft, mStartTop);
                        return true;
                    }
                    mPressedView = null;
                    return mSwipe != null && mSwipe.onTouch(view, event);

                case MotionEvent.ACTION_CANCEL:
                    cancelLongPress();
                    if (mPinching || mIgnoring) {
                        mPinching = false;
                        mIgnoring = false;
                        mPressedView = null;
                        return true;
                    }
                    if (mMoving) {
                        mMoving = false;
                        mPressedView = null;
                        handleDropToCorner(mStartLeft, mStartTop);
                        return true;
                    }
                    mPressedView = null;
                    return mSwipe != null && mSwipe.onTouch(view, event);

                default:
                    return mMoving || mPinching || mIgnoring || (mSwipe != null && mSwipe.onTouch(view, event));
            }
        }
    }
}
