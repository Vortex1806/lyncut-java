package com.lyncut.analytics;

import static com.lyncut.analytics.Keys.VISIT_STREAM;
import static com.lyncut.analytics.Keys.VISIT_STREAM_MAXLEN;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.concurrent.Executor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

/** Producer side: appends a visit event to the Redis stream. */
@Component
public class VisitRecorder {

    private static final Logger log = LoggerFactory.getLogger(VisitRecorder.class);

    private final StringRedisTemplate redis;
    private final Executor executor;

    public VisitRecorder(StringRedisTemplate redis, @Qualifier("visitExecutor") Executor executor) {
        this.redis = redis;
        this.executor = executor;
    }

    /** Off the request thread; failures are logged and swallowed. */
    public void recordAsync(String shortCode) {
        executor.execute(() -> {
            try {
                record(shortCode);
            } catch (Exception e) {
                log.warn("Failed to record link visit shortCode={}", shortCode, e);
            }
        });
    }

    /** XADD link:visits MAXLEN ~ 100000 * shortCode <code> visitedAt <iso>. Returns the entry id. */
    public String record(String shortCode) {
        Object id = redis.execute((RedisCallback<Object>) connection -> connection.execute("XADD",
                bytes(VISIT_STREAM),
                bytes("MAXLEN"), bytes("~"), bytes(String.valueOf(VISIT_STREAM_MAXLEN)),
                bytes("*"),
                bytes("shortCode"), bytes(shortCode),
                bytes("visitedAt"), bytes(Instant.now().toString())));

        return id instanceof byte[] raw ? new String(raw, StandardCharsets.UTF_8) : String.valueOf(id);
    }

    private static byte[] bytes(String value) {
        return value.getBytes(StandardCharsets.UTF_8);
    }
}
