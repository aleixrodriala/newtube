package com.newtube.mobile.ui.playback;

import android.content.Context;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.widget.LinearLayout;

import androidx.annotation.Nullable;

/**
 * NEWTUBE(seek bar): the watch page's column - the video box, then the page under it - drawing the
 * video box LAST. The seek bar's dot sits on the video's bottom edge like YouTube's, so half of it
 * hangs over the top of the page; drawn first, the box had that half painted over by the page's
 * opaque background. This and the video box leave their children unclipped (layout XML).
 *
 * <p>The two children never overlap, so touches go to one or the other - except the seek bar's
 * touch band, which straddles the video's edge: a {@link TouchRouter} claims those touches here,
 * before either child hit-tests them.</p>
 */
public class WatchRootLayout extends LinearLayout {

    private boolean mVideoOnTop = true;

    /**
     * Claims a whole touch before any child sees it (the seek bar's band, half of it over the page
     * that the video box never gets a touch from). Coordinates are this layout's.
     */
    public interface TouchRouter {
        boolean claimDown(MotionEvent down);

        void route(MotionEvent event);
    }

    @Nullable
    private TouchRouter mTouchRouter;
    private boolean mRouting;

    public WatchRootLayout(Context context) {
        this(context, null);
    }

    public WatchRootLayout(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        setChildrenDrawingOrderEnabled(true);
    }

    public void setTouchRouter(@Nullable TouchRouter router) {
        mTouchRouter = router;
    }

    /** Keeps the video above the watch page in portrait, but draws the left recommendations pane above it in landscape. */
    public void setVideoOnTop(boolean videoOnTop) {
        mVideoOnTop = videoOnTop;
        invalidate();
    }

    @Override
    protected int getChildDrawingOrder(int childCount, int drawingPosition) {
        if (childCount < 2) {
            return drawingPosition;
        }
        // In portrait, draw video (first) last so its seek-bar dot can hang over the page.
        // In landscape-left, the recommendations pane is first and should draw last instead.
        if (mVideoOnTop) {
            return (drawingPosition + 1) % childCount;
        }
        return drawingPosition == childCount - 1 ? 0 : drawingPosition + 1;
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent ev) {
        if (ev.getActionMasked() == MotionEvent.ACTION_DOWN) {
            mRouting = mTouchRouter != null && mTouchRouter.claimDown(ev);
        }
        // Once claimed, the rest of the touch comes straight to onTouchEvent.
        return mRouting || super.onInterceptTouchEvent(ev);
    }

    @Override
    public boolean onTouchEvent(MotionEvent ev) {
        if (mRouting && mTouchRouter != null) {
            mTouchRouter.route(ev);
            int action = ev.getActionMasked();
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                mRouting = false;
            }
            return true;
        }
        return super.onTouchEvent(ev);
    }
}
