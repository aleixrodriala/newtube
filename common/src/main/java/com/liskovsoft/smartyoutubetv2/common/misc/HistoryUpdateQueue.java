package com.liskovsoft.smartyoutubetv2.common.misc;

import com.liskovsoft.mediaserviceinterfaces.oauth.Account;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * #187: the next video's first history update often arrives during the previous video's final
 * update. TrackingService keeps one last position, so wait for completion even on a slow network.
 * Offers, clears and completions run on the main thread. The worker only reads isCurrent().
 */
final class HistoryUpdateQueue {
    private final Supplier<Account> mSelectedAccount;
    private final Consumer<Update> mSend;
    private final Consumer<Boolean> mSetHistoryBroken;
    private final Map<String, Update> mPending = new LinkedHashMap<>();
    private Update mActive;

    HistoryUpdateQueue(Supplier<Account> selectedAccount, Consumer<Update> send, Consumer<Boolean> setHistoryBroken) {
        mSelectedAccount = selectedAccount;
        mSend = send;
        mSetHistoryBroken = setHistoryBroken;
    }

    void offer(String videoId, long positionMs) {
        Account account = mSelectedAccount.get();
        if (mActive == null) {
            start(new Update(videoId, positionMs, account));
            return;
        }
        if (account == null) {
            return; // Keep the existing signed-out throttle.
        }

        // Keep only the latest position per waiting video, including backwards seeks. Moving
        // a repeat to the tail also keeps the most recently watched video last.
        mPending.remove(videoId);
        if (mPending.isEmpty() && mActive.isCurrent() && mActive.videoId.equals(videoId)
                && mActive.positionMs == positionMs) {
            return; // The restore seek and metadata callbacks can report the same position.
        }
        mPending.put(videoId, new Update(videoId, positionMs, account));
    }

    void clear() {
        mPending.clear();
        if (mActive != null) {
            mActive.stale = true; // Keep the slot until the worker really finishes.
        }
    }

    private void start(Update update) {
        mActive = update;
        mSend.accept(update);
    }

    final class Update {
        final String videoId;
        final long positionMs;
        private final Account account;
        private volatile boolean stale;

        private Update(String videoId, long positionMs, Account account) {
            this.videoId = videoId;
            this.positionMs = positionMs;
            this.account = account;
        }

        boolean isCurrent() {
            return !stale && account == mSelectedAccount.get();
        }

        void finish(boolean failed) {
            if (mActive != this) {
                return;
            }
            mActive = null;
            if (isCurrent()) {
                mSetHistoryBroken.accept(failed);
            }
            Iterator<Update> waiting = mPending.values().iterator();
            while (waiting.hasNext()) {
                Update next = waiting.next();
                waiting.remove();
                if (next.isCurrent()) {
                    start(next);
                    return;
                }
            }
        }
    }
}
