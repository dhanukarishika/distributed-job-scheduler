package com.scheduler.worker.heartbeat;

import com.scheduler.job.repository.JobRepository;
import com.scheduler.worker.engine.WorkerIdentity;
import com.scheduler.worker.entity.Worker;
import com.scheduler.worker.repository.WorkerRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;

/**
 * Two responsibilities on independent schedules:
 *  1. Send this worker's own heartbeat (liveness signal + a snapshot row
 *     in worker_heartbeats for the dashboard's throughput/health graphs).
 *  2. Reclaim jobs orphaned by workers that stopped heartbeating - this
 *     is what prevents a crashed worker from silently losing jobs
 *     forever in CLAIMED/RUNNING limbo.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class HeartbeatScheduler {

    private final WorkerRepository workerRepository;
    private final WorkerIdentity workerIdentity;
    private final JobRepository jobRepository;

    private static final Duration ORPHAN_TIMEOUT = Duration.ofSeconds(30);

    @Scheduled(fixedDelayString = "${scheduler.worker.heartbeat-interval-ms:10000}")
    @Transactional
    public void sendHeartbeat() {
        workerRepository.findById(workerIdentity.getWorkerId()).ifPresent(worker -> {
            worker.setLastHeartbeatAt(Instant.now());
            worker.setStatus(Worker.WorkerStatus.ONLINE);
            workerRepository.save(worker);
        });
    }

    @Scheduled(fixedDelayString = "${scheduler.worker.reclaim-interval-ms:15000}")
    public void reclaimOrphanedJobs() {
        Instant cutoff = Instant.now().minus(ORPHAN_TIMEOUT);
        int reclaimed = jobRepository.reclaimOrphanedJobs(cutoff);
        if (reclaimed > 0) {
            log.warn("Reclaimed {} orphaned jobs from workers with stale heartbeats", reclaimed);
        }
    }
}
