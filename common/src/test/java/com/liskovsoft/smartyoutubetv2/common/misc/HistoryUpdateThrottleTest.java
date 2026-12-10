package com.liskovsoft.smartyoutubetv2.common.misc;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** #187: a history update in flight throttles only its own video, never the next one. */
public class HistoryUpdateThrottleTest {
    @Test
    public void theSameVideoWaitsForItsRunningUpdate() {
        assertTrue(MediaServiceManager.skipHistoryUpdate("aaaaaaaaaaa", "aaaaaaaaaaa", true));
    }

    @Test
    public void anotherVideoIsSentWhileThePreviousOneIsRunning() {
        assertFalse(MediaServiceManager.skipHistoryUpdate("bbbbbbbbbbb", "aaaaaaaaaaa", true));
        assertFalse(MediaServiceManager.skipHistoryUpdate("bbbbbbbbbbb", null, true));
    }

    @Test
    public void nothingRunningNeverSkips() {
        assertFalse(MediaServiceManager.skipHistoryUpdate("aaaaaaaaaaa", "aaaaaaaaaaa", false));
        assertFalse(MediaServiceManager.skipHistoryUpdate("aaaaaaaaaaa", null, false));
    }
}
