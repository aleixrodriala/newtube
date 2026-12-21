package com.newtube.mobile.ui.common;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class FeedLayoutPrefsTest {

    @Test
    public void normalizeStyle_defaultsToDefaultForNullOrUnknown() {
        assertEquals(FeedLayoutPrefs.STYLE_DEFAULT, FeedLayoutPrefs.normalizeStyle(null));
        assertEquals(FeedLayoutPrefs.STYLE_DEFAULT, FeedLayoutPrefs.normalizeStyle("unknown"));
        assertEquals(FeedLayoutPrefs.STYLE_DEFAULT, FeedLayoutPrefs.normalizeStyle(FeedLayoutPrefs.STYLE_DEFAULT));
        assertEquals(FeedLayoutPrefs.STYLE_YOUTUBE_HOME, FeedLayoutPrefs.normalizeStyle(FeedLayoutPrefs.STYLE_YOUTUBE_HOME));
        assertEquals(FeedLayoutPrefs.STYLE_YOUTUBE_LIST, FeedLayoutPrefs.normalizeStyle(FeedLayoutPrefs.STYLE_YOUTUBE_LIST));
    }

    @Test
    public void usesZeroHorizontalPadding_matchesEdgeToEdgeRules() {
        assertFalse(FeedLayoutPrefs.usesZeroHorizontalPadding(FeedLayoutPrefs.STYLE_DEFAULT, 1));
        assertFalse(FeedLayoutPrefs.usesZeroHorizontalPadding(FeedLayoutPrefs.STYLE_DEFAULT, 2));

        assertTrue(FeedLayoutPrefs.usesZeroHorizontalPadding(FeedLayoutPrefs.STYLE_YOUTUBE_HOME, 1));
        assertFalse(FeedLayoutPrefs.usesZeroHorizontalPadding(FeedLayoutPrefs.STYLE_YOUTUBE_HOME, 2));

        assertTrue(FeedLayoutPrefs.usesZeroHorizontalPadding(FeedLayoutPrefs.STYLE_YOUTUBE_LIST, 1));
        assertTrue(FeedLayoutPrefs.usesZeroHorizontalPadding(FeedLayoutPrefs.STYLE_YOUTUBE_LIST, 2));
    }

    @Test
    public void usesSharpThumbnailCorners_onlySingleColumnYouTubeHome() {
        assertTrue(FeedLayoutPrefs.usesSharpThumbnailCorners(FeedLayoutPrefs.STYLE_YOUTUBE_HOME, 1));
        assertFalse(FeedLayoutPrefs.usesSharpThumbnailCorners(FeedLayoutPrefs.STYLE_YOUTUBE_HOME, 2));
        assertFalse(FeedLayoutPrefs.usesSharpThumbnailCorners(FeedLayoutPrefs.STYLE_DEFAULT, 1));
        assertFalse(FeedLayoutPrefs.usesSharpThumbnailCorners(FeedLayoutPrefs.STYLE_YOUTUBE_LIST, 1));
    }

    @Test
    public void spanCountForWidthDp_keepsListWideOnPhonesAndSplitsOnTablets() {
        // Phone portrait (~412dp): 1 column for all styles.
        assertEquals(1, FeedLayoutPrefs.spanCountForWidthDp(412, FeedLayoutPrefs.STYLE_DEFAULT));
        assertEquals(1, FeedLayoutPrefs.spanCountForWidthDp(412, FeedLayoutPrefs.STYLE_YOUTUBE_HOME));
        assertEquals(1, FeedLayoutPrefs.spanCountForWidthDp(412, FeedLayoutPrefs.STYLE_YOUTUBE_LIST));

        // Phone landscape (~850dp): cards/Home split into 2 columns, list stays 1 wide row.
        assertEquals(2, FeedLayoutPrefs.spanCountForWidthDp(850, FeedLayoutPrefs.STYLE_DEFAULT));
        assertEquals(2, FeedLayoutPrefs.spanCountForWidthDp(850, FeedLayoutPrefs.STYLE_YOUTUBE_HOME));
        assertEquals(1, FeedLayoutPrefs.spanCountForWidthDp(850, FeedLayoutPrefs.STYLE_YOUTUBE_LIST));

        // Large tablet (~1280dp): list splits into 2 columns.
        assertEquals(2, FeedLayoutPrefs.spanCountForWidthDp(1280, FeedLayoutPrefs.STYLE_YOUTUBE_LIST));
    }
}
