package com.lyncut.shared;

import com.lyncut.config.LyncutProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.ContextClosedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * Flips to "shutting down" the moment the context starts closing, so /readyz
 * fails first, then waits for the load balancer to notice before the web
 * server drains (Spring's graceful shutdown) and resources close.
 */
@Component
public class ShutdownState {

    private static final Logger log = LoggerFactory.getLogger(ShutdownState.class);

    private final long drainMs;
    private volatile boolean shuttingDown;

    public ShutdownState(LyncutProperties props) {
        this.drainMs = props.shutdownDrainMs();
    }

    public boolean isShuttingDown() {
        return shuttingDown;
    }

    @EventListener(ContextClosedEvent.class)
    void onClose() {
        shuttingDown = true;
        if (drainMs > 0) {
            log.info("Graceful shutdown started; waiting {} ms for the load balancer to drain", drainMs);
            try {
                Thread.sleep(drainMs);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
    }
}
