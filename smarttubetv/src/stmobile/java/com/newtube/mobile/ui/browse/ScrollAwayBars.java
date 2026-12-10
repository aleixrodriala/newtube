package com.newtube.mobile.ui.browse;

import android.animation.ValueAnimator;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.newtube.mobile.ui.common.Motion;

final class ScrollAwayBars extends RecyclerView.OnScrollListener {
    private static final long SNAP_MS = 200;

    private final RecyclerView mList;
    private final View mBottomBar;
    private final View[] mBottomFollowers;
    private final View[] mTopViews;
    private ValueAnimator mAnimator;
    private float mAnimationTarget;
    private float mHiddenPx;
    private int mAppliedBottomPadding;
    private boolean mEnabled;

    ScrollAwayBars(RecyclerView list, View bottomBar, View[] bottomFollowers, View... topViews) {
        mList = list;
        mBottomBar = bottomBar;
        mBottomFollowers = bottomFollowers;
        mTopViews = topViews;
        list.addOnScrollListener(this);
        bottomBar.addOnLayoutChangeListener((v, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> {
            updateBottomPadding();
            apply(mHiddenPx);
        });
    }

    void setEnabled(boolean enabled) {
        mEnabled = enabled;
        if (!enabled) {
            show(false);
        }
    }

    @Override
    public void onScrolled(@NonNull RecyclerView recyclerView, int dx, int dy) {
        if (!mEnabled) {
            return;
        }
        if (!recyclerView.canScrollVertically(-1)) {
            show(true);
            return;
        }
        if (dy == 0) {
            return;
        }
        cancelAnimation();
        apply(clamp(mHiddenPx + dy));
    }

    @Override
    public void onScrollStateChanged(@NonNull RecyclerView recyclerView, int newState) {
        int height = topHeight();
        if (!mEnabled || newState != RecyclerView.SCROLL_STATE_IDLE || mHiddenPx <= 0 || mHiddenPx >= height) {
            return;
        }
        boolean hide = mHiddenPx > height / 2f && recyclerView.canScrollVertically(-1);
        animateTo(hide ? height : 0);
    }

    void show(boolean animate) {
        if (!animate) {
            cancelAnimation();
            apply(0);
            return;
        }
        if (mHiddenPx <= 0 || (mAnimator != null && mAnimator.isRunning() && mAnimationTarget == 0)) {
            return;
        }
        animateTo(0);
    }

    private void animateTo(float target) {
        cancelAnimation();
        mAnimationTarget = target;
        mAnimator = ValueAnimator.ofFloat(mHiddenPx, target);
        mAnimator.setDuration(SNAP_MS);
        mAnimator.setInterpolator(Motion.STANDARD);
        mAnimator.addUpdateListener(animation -> apply((float) animation.getAnimatedValue()));
        mAnimator.start();
    }

    private void cancelAnimation() {
        if (mAnimator != null) {
            ValueAnimator animator = mAnimator;
            mAnimator = null;
            animator.cancel();
        }
    }

    private void apply(float hiddenPx) {
        mHiddenPx = hiddenPx;
        for (View view : mTopViews) {
            view.setTranslationY(-hiddenPx);
        }
        int height = topHeight();
        float bottom = height > 0 ? hiddenPx / height * mBottomBar.getHeight() : 0;
        mBottomBar.setTranslationY(bottom);
        for (View view : mBottomFollowers) {
            view.setTranslationY(bottom);
        }
    }

    private void updateBottomPadding() {
        int height = mBottomBar.getHeight();
        if (height != mAppliedBottomPadding) {
            mList.setPadding(mList.getPaddingLeft(), mList.getPaddingTop(), mList.getPaddingRight(),
                    mList.getPaddingBottom() - mAppliedBottomPadding + height);
            mAppliedBottomPadding = height;
        }
    }

    private float clamp(float hiddenPx) {
        return Math.max(0, Math.min(topHeight(), hiddenPx));
    }

    private int topHeight() {
        return mTopViews[0].getHeight();
    }
}
