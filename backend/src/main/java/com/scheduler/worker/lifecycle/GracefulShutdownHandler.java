package com.scheduler.worker.lifecycle;

import com.scheduler.worker.engine.WorkerPollLoop;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.ContextClosedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/**
 * Ensures the worker stops claiming NEW jobs as soon as shutdown begins,
 * while Spring's own executor shutdown (awaiting termination) lets
 * already-dispatched @Async jobs finish naturally.
 */
@Slf4j
@Component
@RequiredArgsConstructor
@Order(Ordered.HIGHEST_PRECEDENCE)
public class GracefulShutdownHandler {

    private final WorkerPollLoop pollLoop;

    @EventListener(ContextClosedEvent.class)
    public void onShutdown() {
        log.info("Shutdown signal received - draining worker gracefully");
        pollLoop.beginDraining();
    }
}
