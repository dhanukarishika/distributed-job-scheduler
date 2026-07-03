package com.scheduler.job.service;

import com.scheduler.common.dto.PageResponse;
import com.scheduler.common.exception.ResourceNotFoundException;
import com.scheduler.deadletter.entity.DeadLetterEntry;
import com.scheduler.deadletter.repository.DeadLetterRepository;
import com.scheduler.job.dto.CreateJobRequest;
import com.scheduler.job.entity.Job;
import com.scheduler.job.repository.JobRepository;
import com.scheduler.job.statemachine.JobStateMachine;
import com.scheduler.job.statemachine.JobStatus;
import com.scheduler.queue.entity.Queue;
import com.scheduler.queue.repository.QueueRepository;
import com.scheduler.retry.entity.RetryPolicy;
import com.scheduler.retry.service.RetryService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class JobService {

    private final JobRepository jobRepository;
    private final QueueRepository queueRepository;
    private final DeadLetterRepository deadLetterRepository;
    private final RetryService retryService;
    private final JobStateMachine stateMachine;

    @Transactional
    public Job submit(CreateJobRequest req) {
        Queue queue = queueRepository.findById(req.queueId())
                .orElseThrow(() -> new ResourceNotFoundException("Queue not found: " + req.queueId()));

        // Idempotency: unique constraint on (queue_id, idempotency_key)
        // means a duplicate submission with the same key is caught at
        // the DB layer via DataIntegrityViolationException (mapped to
        // 409 by GlobalExceptionHandler) rather than requiring a
        // separate read-then-write check that would itself race.
        Instant scheduledAt = req.scheduledAt() != null ? req.scheduledAt() : Instant.now();
        JobStatus initialStatus = req.scheduledAt() != null && req.scheduledAt().isAfter(Instant.now())
                ? JobStatus.SCHEDULED
                : JobStatus.QUEUED;

        Job job = Job.builder()
                .queue(queue)
                .jobType(req.jobType())
                .status(initialStatus)
                .priority(req.priority() != null ? req.priority() : queue.getDefaultPriority())
                .payload(req.payload() != null ? req.payload() : Map.of())
                .idempotencyKey(req.idempotencyKey())
                .cronExpression(req.cronExpression())
                .attemptCount(0)
                .maxAttempts(req.maxAttempts() != null ? req.maxAttempts() : 3)
                .scheduledAt(scheduledAt)
                .build();

        return jobRepository.save(job);
    }

    public Job getOrThrow(UUID id) {
        return jobRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Job not found: " + id));
    }

    public PageResponse<Job> search(UUID queueId, String status, Pageable pageable) {
        Specification<Job> spec = Specification.where(null);
        if (queueId != null) {
            spec = spec.and((root, q, cb) -> cb.equal(root.get("queue").get("id"), queueId));
        }
        if (status != null) {
            spec = spec.and((root, q, cb) -> cb.equal(root.get("status"), JobStatus.valueOf(status.toUpperCase())));
        }
        var page = jobRepository.findAll(spec, pageable);
        return PageResponse.from(page);
    }

    @Transactional
    public Job cancel(UUID id) {
        Job job = getOrThrow(id);
        stateMachine.assertTransition(job.getStatus(), JobStatus.CANCELLED);
        job.setStatus(JobStatus.CANCELLED);
        return jobRepository.save(job);
    }

    @Transactional
    public Job manualRetry(UUID id) {
        Job job = getOrThrow(id);
        if (job.getStatus() == JobStatus.DEAD_LETTERED) {
            DeadLetterEntry entry = deadLetterRepository.findAll().stream()
                    .filter(e -> e.getJobId().equals(id) && e.getReplayedAt() == null)
                    .findFirst()
                    .orElseThrow(() -> new ResourceNotFoundException("No active DLQ entry for job: " + id));
            retryService.replay(entry, job, null);
        } else {
            stateMachine.assertTransition(job.getStatus(), JobStatus.QUEUED);
            job.setStatus(JobStatus.QUEUED);
            job.setScheduledAt(Instant.now());
            jobRepository.save(job);
        }
        return getOrThrow(id);
    }
}
