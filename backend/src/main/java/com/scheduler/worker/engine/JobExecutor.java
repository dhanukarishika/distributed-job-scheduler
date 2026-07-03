package com.scheduler.worker.engine;

import com.scheduler.job.entity.Job;
import com.scheduler.job.entity.JobExecution;
import com.scheduler.job.repository.JobRepository;
import com.scheduler.job.statemachine.JobStateMachine;
import com.scheduler.job.statemachine.JobStatus;
import com.scheduler.retry.service.RetryService;
import com.scheduler.websocket.publisher.JobEventPublisher;
import com.scheduler.job.repository.JobExecutionRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

/**
 * Executes a single claimed job on a dedicated async thread (via
 * @Async, backed by Spring's task executor pool) so the WorkerPollLoop
 * thread is never blocked waiting on job business logic.
 *
 * Each execution is recorded as its own JobExecution row - this is the
 * audit trail the dashboard's "Execution Logs" / "Retry History" views
 * read from, kept separate from the mutable `jobs` row itself.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class JobExecutor {

    private final JobRepository jobRepository;
    private final RetryService retryService;
    private final JobStateMachine stateMachine;
    private final WorkerIdentity workerIdentity;
    private final JobEventPublisher eventPublisher;
    private final JobExecutionRepository jobExecutionRepository;

    @Async("jobExecutorTaskExecutor")
    public void executeAsync(Job job) {
        try {
            workerIdentity.acquireSlot();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return;
        }
        try {
            run(job);
        } finally {
            workerIdentity.releaseSlot();
        }
    }

    @Transactional
    protected void run(Job job) {
        stateMachine.assertTransition(job.getStatus(), JobStatus.RUNNING);
        job.setStatus(JobStatus.RUNNING);
        job.setStartedAt(Instant.now());
        jobRepository.save(job);
        eventPublisher.publishJobUpdated(job);

        Instant start = Instant.now();
        JobExecution execution = JobExecution.builder()
                .jobId(job.getId())
                .workerId(job.getWorkerId())
                .attemptNumber(job.getAttemptCount() + 1)
                .status(JobExecution.ExecutionStatus.RUNNING)
                .startedAt(start)
                .build();

        try {
            // Placeholder for actual job business logic dispatch - in a
            // real deployment this would route to a registered handler
            // based on job.payload's "type" field (handler registry
            // pattern). Kept intentionally pluggable rather than
            // hardcoded so new job kinds don't require touching the
            // executor itself.
            JobHandlerRegistry.dispatch(job);

            execution.setStatus(JobExecution.ExecutionStatus.SUCCEEDED);
            execution.setFinishedAt(Instant.now());
            execution.setDurationMs(java.time.Duration.between(start, Instant.now()).toMillis());
            jobExecutionRepository.save(execution);

            stateMachine.assertTransition(job.getStatus(), JobStatus.COMPLETED);
            job.setStatus(JobStatus.COMPLETED);
            job.setCompletedAt(Instant.now());
            job.setAttemptCount(job.getAttemptCount() + 1);
            jobRepository.save(job);
            eventPublisher.publishJobUpdated(job);

        } catch (Exception ex) {
            log.warn("Job {} failed on attempt {}: {}", job.getId(), job.getAttemptCount() + 1, ex.getMessage());

            execution.setStatus(JobExecution.ExecutionStatus.FAILED);
            execution.setErrorMessage(ex.getMessage());
            execution.setErrorStacktrace(stacktraceOf(ex));
            execution.setFinishedAt(Instant.now());
            execution.setDurationMs(java.time.Duration.between(start, Instant.now()).toMillis());
            jobExecutionRepository.save(execution);

            retryService.handleFailure(job, ex.getMessage());
            eventPublisher.publishJobUpdated(job);
        }
    }

    private String stacktraceOf(Exception ex) {
        var sw = new java.io.StringWriter();
        ex.printStackTrace(new java.io.PrintWriter(sw));
        return sw.toString();
    }
}
