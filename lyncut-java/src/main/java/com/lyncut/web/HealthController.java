package com.lyncut.web;

import com.lyncut.shared.ShutdownState;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Profile("!worker")
public class HealthController {

    private static final Logger log = LoggerFactory.getLogger(HealthController.class);
    private static final long DEPENDENCY_TIMEOUT_MS = 2_000;

    private final ShutdownState shutdown;
    private final JdbcTemplate jdbc;
    private final StringRedisTemplate redis;
    private final ExecutorService probes = Executors.newVirtualThreadPerTaskExecutor();

    public HealthController(ShutdownState shutdown, JdbcTemplate jdbc, StringRedisTemplate redis) {
        this.shutdown = shutdown;
        this.jdbc = jdbc;
        this.redis = redis;
    }

    /** Liveness: the process is up. Touches no dependency. */
    @GetMapping("/healthz")
    public Map<String, String> healthz() {
        return Map.of("status", "ok");
    }

    /** Readiness: Postgres and Redis both answer within 2 s, and we are not shutting down. */
    @GetMapping("/readyz")
    public ResponseEntity<Map<String, String>> readyz() {
        if (shutdown.isShuttingDown()) {
            return ResponseEntity.status(503).body(Map.of("status", "shutting_down"));
        }

        CompletableFuture<Void> postgres = CompletableFuture
                .runAsync(() -> jdbc.queryForObject("SELECT 1", Integer.class), probes)
                .orTimeout(DEPENDENCY_TIMEOUT_MS, TimeUnit.MILLISECONDS);
        CompletableFuture<Void> redisPing = CompletableFuture
                .runAsync(() -> redis.execute((RedisCallback<String>) connection -> connection.ping()), probes)
                .orTimeout(DEPENDENCY_TIMEOUT_MS, TimeUnit.MILLISECONDS);

        boolean ready = check("postgres", postgres);
        ready &= check("redis", redisPing);

        return ready
                ? ResponseEntity.ok(Map.of("status", "ready"))
                : ResponseEntity.status(503).body(Map.of("status", "not_ready"));
    }

    private boolean check(String component, CompletableFuture<Void> probe) {
        try {
            probe.join();
            return true;
        } catch (CompletionException e) {
            log.error("Readiness check failed component={}", component, e.getCause());
            return false;
        }
    }
}
