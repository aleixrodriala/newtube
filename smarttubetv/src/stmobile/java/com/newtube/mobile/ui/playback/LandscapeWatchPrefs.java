package com.newtube.mobile.ui.playback;

import android.content.Context;
import android.content.SharedPreferences;

/** Preferences for the optional landscape watch-page two-pane layout. */
public final class LandscapeWatchPrefs {
    public static final int SIDE_RIGHT = 0;
    public static final int SIDE_LEFT = 1;

    private static final String PREFS_NAME = "newtube_landscape_watch";
    private static final String KEY_ENABLED = "side_recommendations";
    private static final String KEY_SIDE = "recommendations_side";

    private LandscapeWatchPrefs() {
    }

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    /** Off by default so the existing landscape fullscreen behaviour remains unchanged. */
    public static boolean isEnabled(Context context) {
        return prefs(context).getBoolean(KEY_ENABLED, false);
    }

    public static void setEnabled(Context context, boolean enabled) {
        prefs(context).edit().putBoolean(KEY_ENABLED, enabled).apply();
    }

    /** The recommendations pane is on the right by default. */
    public static int getSide(Context context) {
        return prefs(context).getInt(KEY_SIDE, SIDE_RIGHT);
    }

    public static void setSide(Context context, int side) {
        if (side != SIDE_LEFT && side != SIDE_RIGHT) {
            return;
        }
        prefs(context).edit().putInt(KEY_SIDE, side).apply();
    }
}
