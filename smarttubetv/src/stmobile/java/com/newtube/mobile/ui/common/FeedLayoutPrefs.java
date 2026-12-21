package com.newtube.mobile.ui.common;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.util.DisplayMetrics;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.RecyclerView;

import com.liskovsoft.smartyoutubetv2.tv.R;

/**
 * NEWTUBE(feed-layout): persistent preference for the Home and video-list layout style across
 * Browse, Subscriptions, History, Search, Channel, and Channel Uploads.
 *
 * <p>Uses a private preferences file matching {@code PlayerGesturePrefs} and
 * {@code MiniPlayerPrefs}. Hosts call {@code VideoCardAdapter#syncLayoutStyle} on setup,
 * configuration changes, and {@code onResume} so switching styles in Settings applies immediately.</p>
 */
public final class FeedLayoutPrefs {

    public static final String STYLE_DEFAULT = "default";
    public static final String STYLE_YOUTUBE_HOME = "youtube_home";
    public static final String STYLE_YOUTUBE_LIST = "youtube_list";

    private static final String PREFS_NAME = "newtube_feed_layout";
    private static final String KEY_STYLE = "style";

    private static final float LIST_COLUMN_WIDTH_DP = 720f;

    private FeedLayoutPrefs() {
    }

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    @NonNull
    public static String getStyle(Context context) {
        return normalizeStyle(prefs(context).getString(KEY_STYLE, STYLE_DEFAULT));
    }

    public static void setStyle(Context context, String style) {
        prefs(context).edit().putString(KEY_STYLE, normalizeStyle(style)).apply();
    }

    @NonNull
    static String normalizeStyle(@Nullable String raw) {
        if (STYLE_YOUTUBE_HOME.equals(raw) || STYLE_YOUTUBE_LIST.equals(raw)) {
            return raw;
        }
        return STYLE_DEFAULT;
    }

    /**
     * YouTube Home runs edge-to-edge on single-column phones (0dp RecyclerView side padding), and
     * YouTube List uses full-bleed rows with internal padding so ripples touch both screen edges.
     */
    public static boolean usesZeroHorizontalPadding(@Nullable String style, int spanCount) {
        if (STYLE_YOUTUBE_LIST.equals(style)) {
            return true;
        }
        return STYLE_YOUTUBE_HOME.equals(style) && spanCount <= 1;
    }

    /**
     * In YouTube Home single-column portrait, thumbnails are square-cornered full-bleed banners
     * matching the official app; multi-column grids round them cleanly.
     */
    public static boolean usesSharpThumbnailCorners(@Nullable String style, int spanCount) {
        return STYLE_YOUTUBE_HOME.equals(style) && spanCount <= 1;
    }

    public static int computeSpanCount(Context context) {
        return computeSpanCount(context, getStyle(context));
    }

    public static int computeSpanCount(Context context, String style) {
        Configuration configuration = context.getResources().getConfiguration();
        if (configuration.screenWidthDp != Configuration.SCREEN_WIDTH_DP_UNDEFINED) {
            return spanCountForWidthDp(configuration.screenWidthDp, style);
        }
        DisplayMetrics metrics = context.getResources().getDisplayMetrics();
        int widthDp = Math.round(metrics.widthPixels / metrics.density);
        return spanCountForWidthDp(widthDp, style);
    }

    public static int computeSpanCount(@Nullable Configuration configuration, String style) {
        if (configuration == null
                || configuration.screenWidthDp == Configuration.SCREEN_WIDTH_DP_UNDEFINED) {
            return 1;
        }
        return spanCountForWidthDp(configuration.screenWidthDp, style);
    }

    static int spanCountForWidthDp(int widthDp, @Nullable String style) {
        if (STYLE_YOUTUBE_LIST.equals(style)) {
            return Math.max(1, Math.round(widthDp / LIST_COLUMN_WIDTH_DP));
        }
        return MobileGrid.computeSpanCountForWidthDp(widthDp);
    }

    /** Adjust only left/right RecyclerView padding, keeping top/bottom insets untouched. */
    public static void applyGridPadding(@Nullable RecyclerView grid, @Nullable String style, int spanCount) {
        if (grid == null) {
            return;
        }
        int padH = usesZeroHorizontalPadding(style, spanCount)
                ? 0
                : grid.getResources().getDimensionPixelSize(R.dimen.mobile_card_spacing);
        if (grid.getPaddingLeft() != padH || grid.getPaddingRight() != padH) {
            grid.setPadding(padH, grid.getPaddingTop(), padH, grid.getPaddingBottom());
        }
    }
}
