package com.lyncut.integration;

import static com.lyncut.analytics.Keys.VISIT_COUNTS_HASH;
import static com.lyncut.analytics.Keys.VISIT_GROUP;
import static com.lyncut.analytics.Keys.VISIT_STREAM;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import com.lyncut.analytics.VisitConsumer;
import com.lyncut.analytics.VisitFlusher;
import com.lyncut.analytics.VisitRecorder;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.connection.stream.Consumer;
import org.springframework.data.redis.connection.stream.MapRecord;
import org.springframework.data.redis.connection.stream.ReadOffset;
import org.springframework.data.redis.connection.stream.StreamOffset;
import org.springframework.data.redis.connection.stream.StreamReadOptions;
import org.springframework.data.redis.core.StreamOperations;

class AnalyticsIT extends IntegrationTestBase {

    @Autowired VisitRecorder recorder;
    @Autowired VisitConsumer consumer;
    @Autowired VisitFlusher flusher;

    private StreamOperations<String, String, String> streams() {
        return redis.opsForStream();
    }

    /** Reads one batch the way the worker's main loop does, then processes it. */
    private int consumeOnce(String consumerName) {
        consumer.ensureConsumerGroup();
        List<MapRecord<String, String, String>> entries = streams().read(
                Consumer.from(VISIT_GROUP, consumerName),
                StreamReadOptions.empty().count(100),
                StreamOffset.create(VISIT_STREAM, ReadOffset.lastConsumed()));
        entries = entries == null ? List.of() : entries;
        consumer.processBatch(entries);
        return entries.size();
    }

    private int consumeOnce() {
        return consumeOnce("test-consumer");
    }

    private long pending() {
        return streams().pending(VISIT_STREAM, VISIT_GROUP).getTotalPendingMessages();
    }

    private int visitCount(String shortCode) {
        return jdbc.queryForObject("SELECT visit_count FROM links WHERE short_code = ?", Integer.class, shortCode);
    }

    // ---- consumer ----------------------------------------------------------------------------

    @Test
    void aggregatesDuplicateCodesIntoASingleIncrement() {
        for (String code : new String[] {"aaa", "bbb", "aaa", "aaa"}) {
            recorder.record(code);
        }
        consumeOnce();

        assertThat(redis.opsForHash().get(VISIT_COUNTS_HASH, "aaa")).isEqualTo("3");
        assertThat(redis.opsForHash().get(VISIT_COUNTS_HASH, "bbb")).isEqualTo("1");
    }

    @Test
    void acksEverythingItConsumes() {
        recorder.record("aaa");
        consumeOnce();
        assertThat(pending()).isZero();
    }

    @Test
    void doesNotReplayTheStreamOnRestart() {
        recorder.record("aaa");
        recorder.record("aaa");
        assertThat(consumeOnce()).isEqualTo(2);

        // The group tracks its position server-side; a local cursor would recount everything on restart.
        assertThat(consumeOnce()).isZero();
        assertThat(redis.opsForHash().get(VISIT_COUNTS_HASH, "aaa")).isEqualTo("2");
    }

    @Test
    void leavesUnackedMessagesRecoverableAfterACrash() {
        recorder.record("aaa");
        consumer.ensureConsumerGroup();

        // Delivered to a consumer that then "dies" without acking.
        streams().read(Consumer.from(VISIT_GROUP, "doomed-worker"), StreamReadOptions.empty().count(10),
                StreamOffset.create(VISIT_STREAM, ReadOffset.lastConsumed()));
        assertThat(pending()).isEqualTo(1);

        // Reading id "0" returns that consumer's own pending list.
        List<MapRecord<String, String, String>> own = streams().read(
                Consumer.from(VISIT_GROUP, "doomed-worker"), StreamReadOptions.empty().count(10),
                StreamOffset.create(VISIT_STREAM, ReadOffset.from("0")));

        assertThat(own).hasSize(1);
        consumer.processBatch(own);
        assertThat(pending()).isZero();
    }

    @Test
    void discardsAnUnparseableMessageInsteadOfRedeliveringItForever() {
        streams().add(VISIT_STREAM, Map.of("wrongField", "nonsense"));
        consumeOnce();
        assertThat(pending()).isZero();
    }

    // ---- flusher -----------------------------------------------------------------------------

    @Test
    void writesAggregatedCountsToPostgresAndDrainsTheHash() throws Exception {
        String code = createLink(createUser().token()).shortCode();

        for (int i = 0; i < 3; i++) {
            recorder.record(code);
        }
        consumeOnce();
        flusher.flushVisitCounts();

        assertThat(visitCount(code)).isEqualTo(3);
        assertThat(redis.opsForHash().get(VISIT_COUNTS_HASH, code)).isNull();
    }

    @Test
    void accumulatesAcrossFlushesRatherThanOverwriting() throws Exception {
        String code = createLink(createUser().token()).shortCode();

        for (int i = 0; i < 3; i++) {
            recorder.record(code);
        }
        consumeOnce();
        flusher.flushVisitCounts();

        for (int i = 0; i < 2; i++) {
            recorder.record(code);
        }
        consumeOnce();
        flusher.flushVisitCounts();

        // "= delta" instead of "+= delta" would leave this at 2.
        assertThat(visitCount(code)).isEqualTo(5);
    }

    @Test
    void updatesManyLinksInOneStatement() throws Exception {
        String token = createUser().token();
        String a = createLink(token, "https://example.com/a", null).shortCode();
        String b = createLink(token, "https://example.com/b", null).shortCode();

        recorder.record(a);
        recorder.record(b);
        recorder.record(b);
        consumeOnce();
        flusher.flushVisitCounts();

        assertThat(visitCount(a)).isEqualTo(1);
        assertThat(visitCount(b)).isEqualTo(2);
    }

    @Test
    void isANoOpWhenThereIsNothingToFlush() {
        assertThatCode(() -> flusher.flushVisitCounts()).doesNotThrowAnyException();
    }

    @Test
    void ignoresCountsForCodesThatNoLongerExist() {
        // A link deleted between the visit and the flush must not break the batch.
        recorder.record("deleted-code");
        consumeOnce();
        assertThatCode(() -> flusher.flushVisitCounts()).doesNotThrowAnyException();
    }
}
