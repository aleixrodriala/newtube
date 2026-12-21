package com.newtube.mobile.ui.playback;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * NEWTUBE(mini-player-styles): preferences for the in-app mini-player's style, corner/edge
 * position, and floating card width.
 *
 * <p>A private preferences file, matching {@link PlayerGesturePrefs}. All hosts read these values
 * in their {@code sync} pass and on drag/pinch release, so changes apply immediately without a
 * restart.</p>
 */
public final class MiniPlayerPrefs {

    public static final String STYLE_COMPACT = "compact";
    public static final String STYLE_CONTROLS = "controls";
    public static final String STYLE_BAR = "bar";

    public static final String POS_BOTTOM_END = "bottom_end";
    public static final String POS_BOTTOM_START = "bottom_start";
    public static final String POS_TOP_END = "top_end";
    public static final String POS_TOP_START = "top_start";

    public static final int WIDTH_SMALL_DP = 180;
    public static final int WIDTH_MEDIUM_DP = 220;
    public static final int WIDTH_LARGE_DP = 260;
    public static final int MIN_WIDTH_DP = 150;
    public static final int MAX_WIDTH_DP = 320;
    public static final int DEFAULT_HEIGHT_AT_SMALL_DP = 102;
    public static final int BAR_HEIGHT_DP = 68;
    public static final int MARGIN_DP = 12;
    public static final int BAR_MARGIN_H_DP = 8;

    public static final long SEEK_STEP_MS = 10_000L;

    public static final int SIZE_SMALL = 0;
    public static final int SIZE_MEDIUM = 1;
    public static final int SIZE_LARGE = 2;
    public static final int SIZE_CUSTOM = 3;

    private static final String PREFS_NAME = "newtube_mini_player";
    private static final String KEY_STYLE = "style";
    private static final String KEY_POSITION = "position";
    private static final String KEY_WIDTH_DP = "width_dp";

    private MiniPlayerPrefs() {
    }

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    @NonNull
    public static String getStyle(Context context) {
        return normalizeStyle(prefs(context).getString(KEY_STYLE, STYLE_COMPACT));
    }

    public static void setStyle(Context context, String style) {
        prefs(context).edit().putString(KEY_STYLE, normalizeStyle(style)).apply();
    }

    @NonNull
    public static String getPosition(Context context) {
        return normalizePosition(prefs(context).getString(KEY_POSITION, POS_BOTTOM_END));
    }

    public static void setPosition(Context context, String position) {
        prefs(context).edit().putString(KEY_POSITION, normalizePosition(position)).apply();
    }

    public static int getWidthDp(Context context) {
        return clampWidthDp(prefs(context).getInt(KEY_WIDTH_DP, WIDTH_SMALL_DP), MAX_WIDTH_DP);
    }

    public static void setWidthDp(Context context, int widthDp) {
        prefs(context).edit().putInt(KEY_WIDTH_DP, clampWidthDp(widthDp, MAX_WIDTH_DP)).apply();
    }

    @NonNull
    static String normalizeStyle(@Nullable String raw) {
        if (STYLE_CONTROLS.equals(raw) || STYLE_BAR.equals(raw)) {
            return raw;
        }
        return STYLE_COMPACT;
    }

    @NonNull
    static String normalizePosition(@Nullable String raw) {
        if (POS_BOTTOM_START.equals(raw) || POS_TOP_END.equals(raw) || POS_TOP_START.equals(raw)) {
            return raw;
        }
        return POS_BOTTOM_END;
    }

    public static boolean isTop(@Nullable String position) {
        return POS_TOP_START.equals(position) || POS_TOP_END.equals(position);
    }

    public static boolean isStart(@Nullable String position) {
        return POS_TOP_START.equals(position) || POS_BOTTOM_START.equals(position);
    }

    public static boolean isBar(@Nullable String style) {
        return STYLE_BAR.equals(style);
    }

    public static boolean hasSeekControls(@Nullable String style) {
        return STYLE_CONTROLS.equals(style) || STYLE_BAR.equals(style);
    }

    /** True when system PiP should include seek back/forward alongside play/pause. */
    public static boolean shouldShowPipSeekActions(@Nullable String style, int maxActions) {
        return hasSeekControls(style) && maxActions >= 3;
    }

    /** Clamp card width to safe bounds and to the available container width. */
    public static int clampWidthDp(int widthDp, int maxAvailableDp) {
        int upper = Math.max(MIN_WIDTH_DP, Math.min(MAX_WIDTH_DP, maxAvailableDp));
        return Math.max(MIN_WIDTH_DP, Math.min(upper, widthDp));
    }

    /** 16:9 height for a floating card width; keeps the legacy 102dp at the default 180dp width. */
    public static int cardHeightDp(int widthDp) {
        if (widthDp == WIDTH_SMALL_DP) {
            return DEFAULT_HEIGHT_AT_SMALL_DP;
        }
        return Math.round(widthDp * 9f / 16f);
    }

    /** Snap a dragged view center inside its parent to the nearest of the four corners. */
    @NonNull
    public static String nearestCorner(float centerX, float centerY, int parentWidth, int parentHeight) {
        boolean top = centerY < parentHeight / 2f;
        boolean start = centerX < parentWidth / 2f;
        if (top) {
            return start ? POS_TOP_START : POS_TOP_END;
        }
        return start ? POS_BOTTOM_START : POS_BOTTOM_END;
    }

    /** Flip only top/bottom for the full-width bar while preserving the user's start/end choice. */
    @NonNull
    public static String flipVerticalForBar(@NonNull String currentPosition, float centerY, int parentHeight) {
        boolean top = centerY < parentHeight / 2f;
        boolean start = isStart(currentPosition);
        if (top) {
            return start ? POS_TOP_START : POS_TOP_END;
        }
        return start ? POS_BOTTOM_START : POS_BOTTOM_END;
    }

    /** Compute a safe seek target for a relative skip, handling unknown/live durations. */
    public static long seekTargetMs(long currentMs, long durationMs, long deltaMs) {
        long raw = currentMs + deltaMs;
        if (raw < 0L) {
            return 0L;
        }
        if (durationMs > 0L && raw > durationMs) {
            return durationMs;
        }
        return raw;
    }

    /** Map a stored width in dp to its Settings preset, or {@link #SIZE_CUSTOM} after a pinch. */
    public static int sizePresetFor(int widthDp) {
        if (widthDp == WIDTH_SMALL_DP) {
            return SIZE_SMALL;
        }
        if (widthDp == WIDTH_MEDIUM_DP) {
            return SIZE_MEDIUM;
        }
        if (widthDp == WIDTH_LARGE_DP) {
            return SIZE_LARGE;
        }
        return SIZE_CUSTOM;
    }
}
