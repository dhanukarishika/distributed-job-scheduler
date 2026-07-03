package com.scheduler.retry.service;

import com.scheduler.deadletter.entity.DeadLetterEntry;
import com.scheduler.deadletter.repository.DeadLetterRepository;
import com.scheduler.job.entity.Job;
import com.scheduler.job.repository.JobRepository;
import com.scheduler.job.statemachine.JobStateMachine;
import com.scheduler.job.statemachine.JobStatus;
import com.scheduler.retry.entity.RetryPolicy;
import com.scheduler.retry.policy.RetryStrategy;
import com.scheduler.retry.policy.RetryStrategyFactory;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

/**
 * Decides what happens to a job after a failed execution: retry with
 * computed backoff, or exhaust to the Dead Letter Queue.
 *
 * This is intentionally the ONLY place that reads max_attempts vs
 * attempt_count to make that call - keeping the decision in one service
 * makes the "when does a job die" rule auditable and testable in
 * isolation from the worker execution loop itself.
 */
@Service
@RequiredArgsConstructor
public class RetryService {

    private final JobRepository jobRepository;
    private final DeadLetterRepository deadLetterRepository;
    private final RetryStrategyFactory retryStrategyFactory;
    private final JobStateMachine stateMachine;

    @Transactional
    public void handleFailure(Job job, String errorMessage) {
        int nextAttempt = job.getAttemptCount() + 1;
        RetryPolicy policy = job.getRetryPolicy();

        boolean exhausted = policy == null
                ? nextAttempt >= job.getMaxAttempts()
                : nextAttempt >= policy.getMaxAttempts();

        stateMachine.assertTransition(job.getStatus(), JobStatus.FAILED);
        job.setStatus(JobStatus.FAILED);
        job.setAttemptCount(nextAttempt);

        if (exhausted) {
            moveToDeadLetter(job, errorMessage);
            return;
        }

        RetryStrategy strategy = retryStrategyFactory.get(
                policy != null ? policy.getStrategy() : RetryPolicy.RetryStrategyType.EXPONENTIAL_BACKOFF);
        var delay = strategy.computeDelay(
                policy != null ? policy : defaultPolicy(), nextAttempt);

        stateMachine.assertTransition(job.getStatus(), JobStatus.RETRYING);
        job.setStatus(JobStatus.RETRYING);
        jobRepository.save(job);

        // RETRYING -> QUEUED happens once the delay has elapsed; modeled
        // as a scheduled_at bump rather than a separate timer so the
        // existing claim query's scheduled_at <= now() filter handles it
        // for free, with no extra polling component required.
        stateMachine.assertTransition(JobStatus.RETRYING, JobStatus.QUEUED);
        job.setStatus(JobStatus.QUEUED);
        job.setScheduledAt(Instant.now().plus(delay));
        job.setWorkerId(null);
        job.setClaimedAt(null);
        jobRepository.save(job);
    }

    @Transactional
    public void moveToDeadLetter(Job job, String errorMessage) {
        stateMachine.assertTransition(job.getStatus(), JobStatus.DEAD_LETTERED);
        job.setStatus(JobStatus.DEAD_LETTERED);
        jobRepository.save(job);

        DeadLetterEntry entry = DeadLetterEntry.builder()
                .jobId(job.getId())
                .queueId(job.getQueue().getId())
                .finalError(errorMessage)
                .attemptCount(job.getAttemptCount())
                .payloadSnapshot(job.getPayload())
                .movedAt(Instant.now())
                .build();
        deadLetterRepository.save(entry);
    }

    /** Replays a DLQ entry: re-queues the original job with a reset attempt count. */
    @Transactional
    public void replay(DeadLetterEntry entry, Job job, java.util.UUID replayedByUserId) {
        stateMachine.assertTransition(job.getStatus(), JobStatus.QUEUED);
        job.setStatus(JobStatus.QUEUED);
        job.setAttemptCount(0);
        job.setScheduledAt(Instant.now());
        jobRepository.save(job);

        entry.setReplayedAt(Instant.now());
        entry.setReplayedBy(replayedByUserId);
        deadLetterRepository.save(entry);
    }

    private RetryPolicy defaultPolicy() {
        return RetryPolicy.builder()
                .strategy(RetryPolicy.RetryStrategyType.EXPONENTIAL_BACKOFF)
                .maxAttempts(3)
                .baseDelaySeconds(30)
                .maxDelaySeconds(3600)
                .build();
    }
}
