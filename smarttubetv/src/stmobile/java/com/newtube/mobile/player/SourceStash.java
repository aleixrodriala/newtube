package com.newtube.mobile.player;

/**
 * One unconsumed source, built from one specific format answer. A fresh answer for the
 * same video can carry different signed URLs, tracks or a different readiness gate.
 */
final class SourceStash<A, T> {
    private String mVideoId;
    private A mAnswer;
    private T mSource;

    synchronized boolean hasSource() {
        return mSource != null;
    }

    synchronized boolean contains(String videoId, A answer) {
        return matchesId(videoId) && mAnswer == answer;
    }

    private boolean matchesId(String videoId) {
        return mSource != null && mVideoId.equals(videoId);
    }

    synchronized boolean containsSource(T source) {
        return mSource != null && mSource == source;
    }

    /** A queued duplicate must not replace a source already owned by the sample preloader. */
    synchronized boolean offerIfAbsent(String videoId, A answer, T source) {
        java.util.Objects.requireNonNull(videoId);
        java.util.Objects.requireNonNull(answer);
        java.util.Objects.requireNonNull(source);
        if (contains(videoId, answer)) {
            return false;
        }
        mVideoId = videoId;
        mAnswer = answer;
        mSource = source;
        return true;
    }

    synchronized T take(String videoId, A answer) {
        if (!matchesId(videoId)) {
            return null;
        }
        // A same-id miss supersedes the prediction, even when the new source is built later.
        T source = mAnswer == answer ? mSource : null;
        clear();
        return source;
    }

    synchronized void discard(T source) {
        if (containsSource(source)) {
            clear();
        }
    }

    synchronized void dropExcept(String videoId) {
        if (!matchesId(videoId)) {
            clear();
        }
    }

    synchronized void clear() {
        mVideoId = null;
        mAnswer = null;
        mSource = null;
    }
}
