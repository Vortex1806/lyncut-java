package com.lyncut.analytics;

import com.lyncut.shared.ShutdownState;
import java.util.Map;
import org.springframework.context.annotation.Profile;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** The worker's only HTTP surface (port 3001). */
@RestController
@Profile("worker")
public class WorkerHealthController {

    private static final long LOOP_STALE_MS = 20_000;

    private final VisitConsumer consumer;
    private final ShutdownState shutdown;

    public WorkerHealthController(VisitConsumer consumer, ShutdownState shutdown) {
        this.consumer = consumer;
        this.shutdown = shutdown;
    }

    /** 503 when the consume loop has stalled, so a hung worker (not just a dead one) gets restarted. */
    @GetMapping("/healthz")
    public ResponseEntity<Map<String, Object>> healthz() {
        long idleMs = System.currentTimeMillis() - consumer.lastLoopAt();
        if (idleMs > LOOP_STALE_MS) {
            return ResponseEntity.status(503).body(
                    Map.of("status", "stalled", "idleMs", idleMs, "consumerName", consumer.consumerName()));
        }
        return ResponseEntity.ok(Map.of("status", "ok", "idleMs", idleMs, "consumerName", consumer.consumerName()));
    }

    @GetMapping("/readyz")
    public ResponseEntity<Map<String, Object>> readyz() {
        if (shutdown.isShuttingDown()) {
            return ResponseEntity.status(503).body(Map.of("status", "shutting_down"));
        }
        return ResponseEntity.ok(Map.of("status", "ready"));
    }
}
