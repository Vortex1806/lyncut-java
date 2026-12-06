package com.lyncut.analytics;

import com.lyncut.shared.ShutdownState;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.SmartLifecycle;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/**
 * Runs the consumer and flusher loops, only in the "worker" profile.
 * If either loop dies the process exits non-zero so Docker restarts it
 * (the TS worker did the same with process.exit(1)).
 */
@Component
@Profile("worker")
public class WorkerRuntime implements SmartLifecycle {

    private static final Logger log = LoggerFactory.getLogger(WorkerRuntime.class);
    private static final long JOIN_TIMEOUT_MS = 20_000;

    private final VisitConsumer consumer;
    private final VisitFlusher flusher;
    private final ShutdownState shutdown;

    private Thread consumerThread;
    private Thread flusherThread;
    private volatile boolean running;

    public WorkerRuntime(VisitConsumer consumer, VisitFlusher flusher, ShutdownState shutdown) {
        this.consumer = consumer;
        this.flusher = flusher;
        this.shutdown = shutdown;
    }

    @Override
    public void start() {
        running = true;
        consumerThread = Thread.ofPlatform().name("visit-consumer").start(() -> guard("consumer", consumer::run));
        flusherThread = Thread.ofPlatform().name("visit-flusher").start(() -> guard("flusher", flusher::run));
        log.info("Analytics worker started consumer={}", consumer.consumerName());
    }

    /** Shutdown order: stop the loops, wait for them, then one final flush so no counts are left in Redis. */
    @Override
    public void stop() {
        flusher.wake();
        join(consumerThread);
        join(flusherThread);
        try {
            flusher.flushVisitCounts();
        } catch (Exception e) {
            log.error("Final flush failed", e);
        }
        running = false;
    }

    @Override
    public boolean isRunning() {
        return running;
    }

    private void guard(String name, Runnable loop) {
        try {
            loop.run();
        } catch (Throwable t) {
            if (shutdown.isShuttingDown()) {
                log.warn("Analytics {} loop ended during shutdown", name, t);
                return;
            }
            log.error("Analytics worker crashed in the {} loop", name, t);
            System.exit(1);
        }
    }

    private static void join(Thread thread) {
        if (thread == null) {
            return;
        }
        try {
            thread.join(JOIN_TIMEOUT_MS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
