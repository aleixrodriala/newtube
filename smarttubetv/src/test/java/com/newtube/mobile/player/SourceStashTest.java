package com.newtube.mobile.player;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** Exercises the actual stash used by controller publication and sample-preload ownership. */
public class SourceStashTest {
    private final SourceStash<Object, Object> stash = new SourceStash<>();
    private final Object answer = new Object();
    private final Object first = new Object();
    private final Object second = new Object();

    @Test
    public void duplicateSameVideoPublicationRetainsTheExactPreloadingSource() {
        assertTrue(stash.offerIfAbsent("next", answer, first));
        assertFalse(stash.offerIfAbsent("next", answer, second));
        assertTrue(stash.containsSource(first));
        assertFalse(stash.containsSource(second));
        assertSame(first, stash.take("next", answer));
    }

    @Test
    public void refreshedAnswerNeverReusesOldUrlsForTheSameVideo() {
        Object before = new String("same video");
        Object after = new String("same video");
        stash.offerIfAbsent("next", before, first);
        stash.dropExcept("next");
        assertFalse(stash.contains("next", after));
        assertNull(stash.take("next", after));
        assertFalse(stash.hasSource());
        assertNull(stash.take("next", before));
    }

    @Test
    public void aNewAnswerCanReplaceThePredictionBeforeTheOldPreloadCancels() {
        stash.offerIfAbsent("next", answer, first);
        Object refreshed = new Object();
        assertTrue(stash.offerIfAbsent("next", refreshed, second));
        stash.discard(first);
        assertSame(second, stash.take("next", refreshed));
    }

    @Test
    public void differentVideoReplacesThePrediction() {
        stash.offerIfAbsent("next", answer, first);
        assertTrue(stash.offerIfAbsent("different", answer, second));
        assertNull(stash.take("next", answer));
        assertSame(second, stash.take("different", answer));
    }

    @Test
    public void exactMatchIsConsumedAtMostOnceAndMismatchDoesNotConsume() {
        stash.offerIfAbsent("next", answer, first);
        assertNull(stash.take(null, answer));
        assertNull(stash.take("different", answer));
        assertTrue(stash.hasSource());
        assertSame(first, stash.take("next", answer));
        assertNull(stash.take("next", answer));
        assertFalse(stash.hasSource());
    }

    @Test
    public void matchingResetPreservesSourceButUnrelatedOrUnknownResetDropsIt() {
        stash.offerIfAbsent("next", answer, first);
        stash.dropExcept("next");
        assertTrue(stash.containsSource(first));
        stash.dropExcept("different");
        assertFalse(stash.hasSource());
        stash.offerIfAbsent("next", answer, second);
        stash.dropExcept(null);
        assertFalse(stash.hasSource());
    }

    @Test
    public void oldPreloadCancellationCannotDiscardANewerPrediction() {
        stash.offerIfAbsent("next", answer, first);
        stash.offerIfAbsent("different", answer, second);
        stash.discard(first);
        assertSame(second, stash.take("different", answer));
    }

    @Test
    public void cancelledPreparedSourceAllowsFreshXmlOnlyFallback() {
        stash.offerIfAbsent("next", answer, first);
        stash.discard(first);
        assertFalse(stash.hasSource());
        assertTrue(stash.offerIfAbsent("next", answer, second));
        assertSame(second, stash.take("next", answer));
    }

    @Test
    public void oldGenerationCannotRepublishAfterClearOrConsume() {
        SourceBuildGeneration generation = new SourceBuildGeneration();
        int old = generation.current();
        generation.publishIfCurrent(old, () -> stash.offerIfAbsent("next", answer, first));
        generation.invalidate(stash::clear);
        generation.publishIfCurrent(old, () -> stash.offerIfAbsent("next", answer, second));
        assertFalse(stash.hasSource());
        generation.publishIfCurrent(generation.current(), () -> stash.offerIfAbsent("next", answer, first));
        assertSame(first, stash.take("next", answer));
        generation.next();
        generation.publishIfCurrent(old, () -> stash.offerIfAbsent("next", answer, second));
        assertFalse(stash.hasSource());
    }

    @Test
    public void queuedSameGenerationDuplicateCannotReplaceCompletedMatchingStash() {
        SourceBuildGeneration generation = new SourceBuildGeneration();
        int ticket = generation.current();
        generation.publishIfCurrent(ticket, () -> stash.offerIfAbsent("next", answer, first));
        generation.publishIfCurrent(ticket, () -> stash.offerIfAbsent("next", answer, second));
        generation.invalidate(() -> stash.dropExcept("next"));
        generation.publishIfCurrent(ticket, () -> stash.offerIfAbsent("next", answer, second));
        assertSame(first, stash.take("next", answer));
    }
}
