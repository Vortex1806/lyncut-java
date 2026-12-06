package com.lyncut.analytics;

import static com.lyncut.analytics.Keys.VISIT_COUNTS_HASH;
import static com.lyncut.analytics.Keys.VISIT_GROUP;
import static com.lyncut.analytics.Keys.VISIT_STREAM;

import com.lyncut.config.LyncutProperties;
import com.lyncut.shared.ShutdownState;
import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Range;
import org.springframework.data.redis.connection.stream.Consumer;
import org.springframework.data.redis.connection.stream.MapRecord;
import org.springframework.data.redis.connection.stream.PendingMessage;
import org.springframework.data.redis.connection.stream.PendingMessages;
import org.springframework.data.redis.connection.stream.ReadOffset;
import org.springframework.data.redis.connection.stream.RecordId;
import org.springframework.data.redis.connection.stream.StreamOffset;
import org.springframework.data.redis.connection.stream.StreamReadOptions;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.StreamOperations;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.connection.RedisStreamCommands.XClaimOptions;
import org.springframework.stereotype.Component;

/**
 * Consumer-group reader of the visit stream. It aggregates a batch into the counts hash and
 * only then XACKs, which makes delivery at-least-once: a crash in between re-delivers the batch
 * (over-counting is recoverable; acking first would silently lose it).
 */
@Component
public class VisitConsumer {

    private static final Logger log = LoggerFactory.getLogger(VisitConsumer.class);

    private static final int BATCH_SIZE = 100;
    /** XREADGROUP parks this long, so it is also the worst-case delay before the loop notices shutdown. */
    private static final long BLOCK_MS = 5_000;
    /** Only claim messages idle at least this long, so we never steal from a consumer that is merely busy. */
    private static final long CLAIM_IDLE_MS = 60_000;
    private static final int CLAIM_SCAN_LIMIT = 1_000;

    private final StringRedisTemplate redis;
    private final StreamOperations<String, String, String> streams;
    private final ShutdownState shutdown;
    private final String consumerName;

    private volatile long lastLoopAt = System.currentTimeMillis();

    public VisitConsumer(StringRedisTemplate redis, ShutdownState shutdown, LyncutProperties props) {
        this.redis = redis;
        this.streams = redis.opsForStream();
        this.shutdown = shutdown;
        this.consumerName = props.workerName() != null && !props.workerName().isBlank()
                ? props.workerName()
                : hostname();
    }

    /**
     * Must be stable across restarts: the pending list is keyed by it, so a name that changes
     * every boot orphans its own unacked messages. In Docker the hostname is the container id,
     * so pin WORKER_NAME in compose.
     */
    public String consumerName() {
        return consumerName;
    }

    /** Updated every pass of the loop so a health check can spot a hang. */
    public long lastLoopAt() {
        return lastLoopAt;
    }

    /** Runs until shutdown begins (flag checked only between batches). */
    public void run() {
        ensureConsumerGroup();
        recoverOwnPending();
        claimOrphanedMessages();

        log.info("Analytics consumer started consumer={} stream={} group={}", consumerName, VISIT_STREAM, VISIT_GROUP);

        StreamReadOptions options = StreamReadOptions.empty().count(BATCH_SIZE).block(Duration.ofMillis(BLOCK_MS));
        Consumer consumer = Consumer.from(VISIT_GROUP, consumerName);

        while (!shutdown.isShuttingDown()) {
            lastLoopAt = System.currentTimeMillis();

            // ">" (lastConsumed) = entries never delivered to this group; empty when nothing arrives in BLOCK_MS.
            List<MapRecord<String, String, String>> batch =
                    streams.read(consumer, options, StreamOffset.create(VISIT_STREAM, ReadOffset.lastConsumed()));

            if (batch == null || batch.isEmpty()) {
                continue;
            }
            processBatch(batch);
        }

        log.info("Analytics consumer stopped consumer={}", consumerName);
    }

    /** XGROUP CREATE ... MKSTREAM; "already exists" (BUSYGROUP) is the normal case after the first boot. */
    public void ensureConsumerGroup() {
        try {
            redis.execute((RedisCallback<Object>) connection -> connection.execute("XGROUP",
                    bytes("CREATE"), bytes(VISIT_STREAM), bytes(VISIT_GROUP), bytes("0"), bytes("MKSTREAM")));
            log.info("Consumer group created stream={} group={}", VISIT_STREAM, VISIT_GROUP);
        } catch (RuntimeException e) {
            if (hasMessage(e, "BUSYGROUP")) {
                return;
            }
            throw e;
        }
    }

    /**
     * Aggregate in memory, write the whole batch in one pipeline, then ack.
     * Messages without a shortCode are acked too, otherwise they would redeliver forever.
     */
    public void processBatch(List<MapRecord<String, String, String>> entries) {
        if (entries.isEmpty()) {
            return;
        }

        Map<String, Long> counts = new HashMap<>();
        String[] messageIds = new String[entries.size()];

        for (int i = 0; i < entries.size(); i++) {
            MapRecord<String, String, String> entry = entries.get(i);
            messageIds[i] = entry.getId().getValue();

            String shortCode = entry.getValue().get("shortCode");
            if (shortCode == null || shortCode.isEmpty()) {
                log.warn("Visit event has no shortCode; discarding messageId={}", messageIds[i]);
                continue;
            }
            counts.merge(shortCode, 1L, Long::sum);
        }

        if (!counts.isEmpty()) {
            byte[] hash = bytes(VISIT_COUNTS_HASH);
            redis.executePipelined((RedisCallback<Object>) connection -> {
                counts.forEach((shortCode, count) -> connection.hashCommands().hIncrBy(hash, bytes(shortCode), count));
                return null;
            });
        }

        streams.acknowledge(VISIT_STREAM, VISIT_GROUP, messageIds);
    }

    /**
     * Messages already delivered to THIS consumer name but never acked: the batch a previous
     * process was holding when it died. Reading id "0" returns the pending list, and returns an
     * empty list (not null) when there is none, so the loop must stop on empty.
     */
    void recoverOwnPending() {
        int recovered = 0;
        while (true) {
            List<MapRecord<String, String, String>> entries = streams.read(
                    Consumer.from(VISIT_GROUP, consumerName),
                    StreamReadOptions.empty().count(BATCH_SIZE),
                    StreamOffset.create(VISIT_STREAM, ReadOffset.from("0")));

            if (entries == null || entries.isEmpty()) {
                break;
            }
            processBatch(entries);
            recovered += entries.size();
        }
        if (recovered > 0) {
            log.info("Recovered own pending messages recovered={} consumer={}", recovered, consumerName);
        }
    }

    /**
     * Messages stranded under OTHER consumer names (a worker that was scaled down or whose
     * hostname changed). Looks at the first CLAIM_SCAN_LIMIT pending entries, claims those idle
     * long enough and processes them.
     */
    void claimOrphanedMessages() {
        PendingMessages pending = streams.pending(VISIT_STREAM, VISIT_GROUP, Range.unbounded(), CLAIM_SCAN_LIMIT);
        if (pending == null || pending.isEmpty()) {
            return;
        }

        List<RecordId> idle = pending.stream()
                .filter(m -> m.getElapsedTimeSinceLastDelivery().toMillis() >= CLAIM_IDLE_MS)
                .map(PendingMessage::getId)
                .toList();
        if (idle.isEmpty()) {
            return;
        }

        int claimed = 0;
        for (int from = 0; from < idle.size(); from += BATCH_SIZE) {
            List<RecordId> chunk = idle.subList(from, Math.min(from + BATCH_SIZE, idle.size()));
            List<MapRecord<String, String, String>> entries = streams.claim(
                    VISIT_STREAM, VISIT_GROUP, consumerName,
                    XClaimOptions.minIdle(Duration.ofMillis(CLAIM_IDLE_MS)).ids(chunk));

            if (entries != null && !entries.isEmpty()) {
                processBatch(entries);
                claimed += entries.size();
            }
        }
        if (claimed > 0) {
            log.info("Claimed orphaned messages claimed={} consumer={}", claimed, consumerName);
        }
    }

    private static boolean hasMessage(Throwable error, String text) {
        for (Throwable t = error; t != null; t = t.getCause()) {
            if (t.getMessage() != null && t.getMessage().contains(text)) {
                return true;
            }
        }
        return false;
    }

    private static byte[] bytes(String value) {
        return value.getBytes(StandardCharsets.UTF_8);
    }

    private static String hostname() {
        try {
            return InetAddress.getLocalHost().getHostName();
        } catch (Exception e) {
            return "worker";
        }
    }
}
