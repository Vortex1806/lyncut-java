package com.lyncut.analytics;

import static com.lyncut.analytics.Keys.VISIT_COUNTS_HASH;

import com.lyncut.shared.ShutdownState;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Every 10 s: RENAME the counts hash to this worker's processing key, then apply the whole
 * batch to Postgres in one UPDATE ... FROM (VALUES ...). Thousands of visits become one statement,
 * and a crash between RENAME and the DB write leaves the processing hash to be retried next flush.
 */
@Component
public class VisitFlusher {

    private static final Logger log = LoggerFactory.getLogger(VisitFlusher.class);

    private static final long FLUSH_INTERVAL_MS = 10_000;
    private static final int STATEMENT_CHUNK = 1_000;

    private record VisitCount(String shortCode, int count) {}

    private final StringRedisTemplate redis;
    private final JdbcTemplate jdbc;
    private final ShutdownState shutdown;
    private final String processingKey;

    private final Object sleepLock = new Object();
    private boolean wakeRequested;

    public VisitFlusher(StringRedisTemplate redis, JdbcTemplate jdbc, ShutdownState shutdown, VisitConsumer consumer) {
        this.redis = redis;
        this.jdbc = jdbc;
        this.shutdown = shutdown;
        this.processingKey = Keys.visitCountsProcessingKey(consumer.consumerName());
    }

    public void run() {
        log.info("Analytics flusher started intervalMs={}", FLUSH_INTERVAL_MS);

        while (!shutdown.isShuttingDown()) {
            try {
                flushVisitCounts();
            } catch (Exception e) {
                log.error("Failed to flush visit counts", e);
            }

            if (shutdown.isShuttingDown()) {
                break;
            }
            sleepInterruptibly();
        }

        log.info("Analytics flusher stopped");
    }

    /** Lets shutdown skip the rest of the sleep. */
    public void wake() {
        synchronized (sleepLock) {
            wakeRequested = true;
            sleepLock.notifyAll();
        }
    }

    public synchronized void flushVisitCounts() {
        // A previous flush may have died after the RENAME: finish that batch first.
        if (Boolean.TRUE.equals(redis.hasKey(processingKey))) {
            flushProcessingHash();
        }
        if (!Boolean.TRUE.equals(redis.hasKey(VISIT_COUNTS_HASH))) {
            return;
        }
        redis.rename(VISIT_COUNTS_HASH, processingKey);
        flushProcessingHash();
    }

    private void flushProcessingHash() {
        List<VisitCount> counts = readProcessingCounts();
        if (counts.isEmpty()) {
            redis.delete(processingKey);
            return;
        }

        persist(counts);

        redis.delete(processingKey);
        log.info("Visit counts flushed to PostgreSQL linksUpdated={}", counts.size());
    }

    private List<VisitCount> readProcessingCounts() {
        Map<Object, Object> data = redis.opsForHash().entries(processingKey);
        List<VisitCount> counts = new ArrayList<>();

        for (Map.Entry<Object, Object> entry : data.entrySet()) {
            String shortCode = String.valueOf(entry.getKey());
            String raw = String.valueOf(entry.getValue());
            try {
                long count = Long.parseLong(raw);
                if (count <= 0) {
                    throw new NumberFormatException("non-positive");
                }
                counts.add(new VisitCount(shortCode, (int) Math.min(count, Integer.MAX_VALUE)));
            } catch (NumberFormatException e) {
                // A bad value would fail the whole ::int statement forever; drop it instead of wedging the flusher.
                log.warn("Dropping invalid visit count shortCode={} raw={}", shortCode, raw);
            }
        }
        return counts;
    }

    /** visit_count = visit_count + delta (accumulate, never overwrite); unknown codes simply match no row. */
    private void persist(List<VisitCount> counts) {
        for (int from = 0; from < counts.size(); from += STATEMENT_CHUNK) {
            List<VisitCount> chunk = counts.subList(from, Math.min(from + STATEMENT_CHUNK, counts.size()));

            StringBuilder sql = new StringBuilder(
                    "UPDATE links AS l SET visit_count = l.visit_count + v.delta FROM (VALUES ");
            Object[] args = new Object[chunk.size() * 2];
            for (int i = 0; i < chunk.size(); i++) {
                sql.append(i == 0 ? "" : ", ").append("(?::text, ?::int)");
                args[i * 2] = chunk.get(i).shortCode();
                args[i * 2 + 1] = chunk.get(i).count();
            }
            sql.append(") AS v(code, delta) WHERE l.short_code = v.code");

            jdbc.update(sql.toString(), args);
        }
    }

    private void sleepInterruptibly() {
        synchronized (sleepLock) {
            long deadline = System.currentTimeMillis() + FLUSH_INTERVAL_MS;
            try {
                while (!wakeRequested) {
                    long remaining = deadline - System.currentTimeMillis();
                    if (remaining <= 0) {
                        break;
                    }
                    sleepLock.wait(remaining);
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } finally {
                wakeRequested = false;
            }
        }
    }
}
