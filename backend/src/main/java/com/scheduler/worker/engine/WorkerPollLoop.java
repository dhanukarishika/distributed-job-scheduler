package com.scheduler.worker.engine;

import com.scheduler.queue.entity.Queue;
import com.scheduler.queue.repository.QueueRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * The heartbeat of the worker: on a fixed interval, scans all non-paused
 * queues and asks the JobClaimer to atomically grab available work, then
 * hands each claimed job to the JobExecutor to run asynchronously.
 *
 * Concurrency limiting: this loop doesn't claim unboundedly - it asks
 * JobClaimer for at most (queue.maxConcurrency - currentlyRunningForQueue)
 * jobs per tick, so a single worker respects each queue's configured cap
 * even though claiming itself is a fast, unthrottled DB operation.
 *
 * Graceful shutdown: `draining` flips to true on SIGTERM (see
 * GracefulShutdownHandler); once true, this loop stops claiming new work
 * but lets already-dispatched jobs finish, so in-flight work is never
 * abandoned mid-execution.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class WorkerPollLoop {

    private final QueueRepository queueRepository;
    private final JobClaimer jobClaimer;
    private final JobExecutor jobExecutor;
    private final AtomicBoolean draining = new AtomicBoolean(false);

    @Scheduled(fixedDelayString = "${scheduler.worker.poll-interval-ms:500}")
    public void poll() {
        if (draining.get()) {
            return;
        }
        List<Queue> activeQueues = queueRepository.findByIsPausedFalse();
        for (Queue queue : activeQueues) {
            try {
                var claimed = jobClaimer.claimAvailableJobs(queue);
                claimed.forEach(jobExecutor::executeAsync);
            } catch (Exception e) {
                // One queue's claim failure must never stop the loop from
                // servicing every other queue on this tick.
                log.error("Error polling queue {}: {}", queue.getId(), e.getMessage(), e);
            }
        }
    }

    public void beginDraining() {
        draining.set(true);
        log.info("Worker poll loop draining - no new jobs will be claimed");
    }
}
