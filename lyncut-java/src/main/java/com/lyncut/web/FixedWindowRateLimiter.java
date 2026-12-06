package com.lyncut.web;

import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;

/**
 * Fixed-window, in-memory limiter (the same model express-rate-limit's default
 * MemoryStore uses). Per-process: with several API replicas each keeps its own counts.
 */
public final class FixedWindowRateLimiter {

    public record Result(boolean allowed, int limit, int remaining, long resetSeconds) {}

    private record Window(long start, int count) {}

    private final int limit;
    private final long windowMs;
    private final LongSupplier clockMs;
    private final ConcurrentHashMap<String, Window> windows = new ConcurrentHashMap<>();
    private volatile long lastPurge;

    public FixedWindowRateLimiter(int limit, long windowMs) {
        this(limit, windowMs, System::currentTimeMillis);
    }

    public FixedWindowRateLimiter(int limit, long windowMs, LongSupplier clockMs) {
        this.limit = limit;
        this.windowMs = windowMs;
        this.clockMs = clockMs;
        this.lastPurge = clockMs.getAsLong();
    }

    public int limit() {
        return limit;
    }

    public long windowSeconds() {
        return windowMs / 1000;
    }

    public Result hit(String key) {
        long now = clockMs.getAsLong();

        Window window = windows.compute(key, (k, current) ->
                (current == null || now - current.start() >= windowMs)
                        ? new Window(now, 1)
                        : new Window(current.start(), current.count() + 1));

        purgeIfDue(now);

        int remaining = Math.max(0, limit - window.count());
        long resetSeconds = Math.max(1, (long) Math.ceil((window.start() + windowMs - now) / 1000.0));
        return new Result(window.count() <= limit, limit, remaining, resetSeconds);
    }

    /** Drops expired windows so the map cannot grow without bound. */
    private void purgeIfDue(long now) {
        if (now - lastPurge < windowMs) {
            return;
        }
        lastPurge = now;
        windows.entrySet().removeIf(e -> now - e.getValue().start() >= windowMs);
    }
}
