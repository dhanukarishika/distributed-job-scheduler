package com.scheduler.worker.engine;

import com.scheduler.job.entity.Job;
import com.scheduler.job.repository.JobRepository;
import com.scheduler.job.statemachine.JobStatus;
import com.scheduler.queue.entity.Queue;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.UUID;

/**
 * Thin wrapper around JobRepository.claimJobs that computes *how many*
 * jobs this worker is allowed to claim for a queue right now (respecting
 * both the queue's max_concurrency and this worker's own concurrency
 * budget), then fetches the full Job entities for the claimed IDs.
 *
 * The actual atomicity guarantee (no two workers claiming the same row)
 * lives in the native SKIP LOCKED query itself - see JobRepository for
 * the full explanation.
 */
@Component
@RequiredArgsConstructor
public class JobClaimer {

    private final JobRepository jobRepository;
    private final WorkerIdentity workerIdentity;

    public List<Job> claimAvailableJobs(Queue queue) {
        long currentlyRunning = jobRepository.countByQueue_IdAndStatus(queue.getId(), JobStatus.RUNNING)
                + jobRepository.countByQueue_IdAndStatus(queue.getId(), JobStatus.CLAIMED);

        int available = Math.min(
                queue.getMaxConcurrency() - (int) currentlyRunning,
                workerIdentity.availableSlots()
        );
        if (available <= 0) {
            return List.of();
        }

        UUID workerId = workerIdentity.getWorkerId();
        List<UUID> claimedIds = jobRepository.claimJobs(queue.getId(), workerId, available);
        if (claimedIds.isEmpty()) {
            return List.of();
        }
        return jobRepository.findAllById(claimedIds);
    }
}
