package com.scheduler.job.repository;

import com.scheduler.job.entity.Job;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

public interface JobRepository extends JpaRepository<Job, UUID>, JpaSpecificationExecutor<Job> {

    /**
     * Atomically claims up to `limit` claimable jobs for a queue.
     *
     * How this guarantees "no two workers ever run the same job":
     *   1. The inner SELECT ... FOR UPDATE SKIP LOCKED takes row locks on
     *      candidate rows. If another transaction already holds a lock on
     *      a row (i.e. another worker is claiming it right now), SKIP
     *      LOCKED excludes it instead of blocking - so N workers polling
     *      concurrently never queue up waiting on each other.
     *   2. The UPDATE happens in the same statement/transaction, so the
     *      status flip to CLAIMED is atomic with the lock - no window
     *      where a second worker could see status='QUEUED' between our
     *      SELECT and our UPDATE.
     *   3. REQUIRES_NEW propagation means this runs in its own short
     *      transaction, so a slow-committing caller elsewhere can't hold
     *      these row locks open longer than necessary.
     *
     * This is deliberately a native query: Hibernate's JPQL dialect does
     * not expose FOR UPDATE SKIP LOCKED, and hand-rolling it in JPQL with
     * a subquery would produce a materially different (and unsafe) query
     * plan. Every other query in this repository stays JPA-idiomatic;
     * this is the one intentional exception, documented here so it reads
     * as a deliberate choice rather than an inconsistency.
     */
    @Modifying
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    @Query(value = """
        UPDATE jobs
        SET status = 'CLAIMED',
            worker_id = :workerId,
            claimed_at = now(),
            updated_at = now()
        WHERE id IN (
            SELECT id FROM jobs
            WHERE queue_id = :queueId
              AND status = 'QUEUED'
              AND scheduled_at <= now()
            ORDER BY priority DESC, scheduled_at ASC
            LIMIT :limit
            FOR UPDATE SKIP LOCKED
        )
        RETURNING id
        """, nativeQuery = true)
    List<UUID> claimJobs(@Param("queueId") UUID queueId,
                          @Param("workerId") UUID workerId,
                          @Param("limit") int limit);

    List<Job> findByStatusAndQueue_Id(com.scheduler.job.statemachine.JobStatus status, UUID queueId);

    List<Job> findByWorkerIdAndStatus(UUID workerId, com.scheduler.job.statemachine.JobStatus status);

    long countByQueue_IdAndStatus(UUID queueId, com.scheduler.job.statemachine.JobStatus status);

    /**
     * Reclaims jobs stuck in CLAIMED/RUNNING whose worker has gone
     * silent (no heartbeat past the timeout) - protects against a
     * worker crashing mid-job and its jobs being lost forever.
     */
    @Modifying
    @Transactional
    @Query(value = """
        UPDATE jobs
        SET status = 'QUEUED', worker_id = NULL, claimed_at = NULL, updated_at = now()
        WHERE status IN ('CLAIMED','RUNNING')
          AND worker_id IN (
              SELECT id FROM workers WHERE last_heartbeat_at < :cutoff OR last_heartbeat_at IS NULL
          )
        """, nativeQuery = true)
    int reclaimOrphanedJobs(@Param("cutoff") java.time.Instant cutoff);
}
