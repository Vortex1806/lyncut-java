package com.lyncut.analytics;

/**
 * Every Redis key the analytics pipeline touches, in one place: the producer, consumer and
 * flusher all share them, and a rename in only one would make counts silently stop moving.
 */
public final class Keys {

    private Keys() {}

    public static final String VISIT_STREAM = "link:visits";
    public static final String VISIT_GROUP = "analytics-workers";
    public static final String VISIT_COUNTS_HASH = "link:visit-counts";

    /** Approximate cap on stream length ("~" lets Redis trim at node boundaries, which is far cheaper). */
    public static final long VISIT_STREAM_MAXLEN = 100_000;

    /**
     * Per-worker processing key: a shared one would let two workers adopt (or overwrite, since
     * RENAME replaces its destination) each other's in-flight batch.
     */
    public static String visitCountsProcessingKey(String worker) {
        return "link:visit-counts:processing:" + worker;
    }
}
