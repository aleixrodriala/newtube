package com.liskovsoft.smartyoutubetv2.common.misc;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.liskovsoft.googlecommon.service.oauth.YouTubeAccount;
import com.liskovsoft.mediaserviceinterfaces.oauth.Account;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public class HistoryUpdateQueueTest {
    private Account account = new YouTubeAccount();
    private final List<HistoryUpdateQueue.Update> sent = new ArrayList<>();
    private final List<Boolean> broken = new ArrayList<>();
    private final HistoryUpdateQueue queue = new HistoryUpdateQueue(() -> account, sent::add, broken::add);

    @Test
    public void autoplayWaitsForCompletionAndCoalescesPendingPositionsIncludingRewinds() {
        queue.offer("a", 60_000);
        queue.offer("a", 60_000);
        queue.offer("b", 3_000);
        queue.offer("b", 19_000);
        queue.offer("b", 8_000);
        assertEquals(1, sent.size());

        sent.get(0).finish(false);
        assertEquals(2, sent.size());
        assertEquals("b", sent.get(1).videoId);
        assertEquals(8_000, sent.get(1).positionMs);
        sent.get(1).finish(false);
        assertEquals(2, sent.size());
    }

    @Test
    public void returningToAWaitsForBEvenIfTheFirstRequestFails() {
        queue.offer("a", 3_000);
        queue.offer("b", 3_000);
        queue.offer("a", 20_000);
        assertEquals(1, sent.size());
        sent.get(0).finish(true);
        assertEquals("b", sent.get(1).videoId);
        sent.get(0).finish(false); // A stale callback cannot advance B.
        assertEquals(2, sent.size());
        sent.get(1).finish(false);
        assertEquals("a", sent.get(2).videoId);
        assertEquals(20_000, sent.get(2).positionMs);
        assertEquals(Arrays.asList(true, false), broken);
    }

    @Test
    public void switchingAccountsDropsOldWorkAndIgnoresItsFailure() {
        queue.offer("old", 3_000);
        queue.offer("pending", 3_000);
        account = new YouTubeAccount();
        queue.clear();
        queue.offer("new", 3_000);
        assertFalse(sent.get(0).isCurrent());
        assertEquals(1, sent.size());
        sent.get(0).finish(true);
        assertTrue(broken.isEmpty());
        assertEquals("new", sent.get(1).videoId);
        assertTrue(sent.get(1).isCurrent());
    }

    @Test
    public void selectionCanChangeBeforeTheAccountListenerRuns() {
        queue.offer("a", 3_000);
        queue.offer("b", 3_000);
        account = null;
        assertFalse(sent.get(0).isCurrent());
        sent.get(0).finish(false);
        assertTrue(broken.isEmpty());
        assertEquals(1, sent.size());
    }

    @Test
    public void clearingHistoryInvalidatesWorkEvenWithTheSameAccount() {
        queue.offer("a", 3_000);
        queue.offer("b", 3_000);
        queue.clear();
        assertFalse(sent.get(0).isCurrent());
        sent.get(0).finish(false);
        assertTrue(broken.isEmpty());
        assertEquals(1, sent.size());
    }

    @Test
    public void signedOutDoesNotQueueExtraRequests() {
        account = null;
        queue.offer("a", 3_000);
        queue.offer("b", 3_000);
        sent.get(0).finish(false);
        assertEquals(1, sent.size());
    }
}
