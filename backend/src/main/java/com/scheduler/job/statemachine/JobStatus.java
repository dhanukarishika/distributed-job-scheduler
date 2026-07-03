package com.scheduler.job.statemachine;

import java.util.Map;
import java.util.Set;

/**
 * Job lifecycle: QUEUED -> CLAIMED -> RUNNING -> COMPLETED
 *                                          \-> FAILED -> RETRYING -> QUEUED
 *                                                     \-> DEAD_LETTERED
 * SCHEDULED is a pre-QUEUED state for delayed/cron jobs waiting on the Scheduler.
 * CANCELLED is reachable from any non-terminal state via explicit user action.
 */
public enum JobStatus {
    SCHEDULED,
    QUEUED,
    CLAIMED,
    RUNNING,
    COMPLETED,
    FAILED,
    RETRYING,
    DEAD_LETTERED,
    CANCELLED;

    private static final Map<JobStatus, Set<JobStatus>> ALLOWED_TRANSITIONS = Map.of(
            SCHEDULED,      Set.of(QUEUED, CANCELLED),
            QUEUED,         Set.of(CLAIMED, CANCELLED),
            CLAIMED,        Set.of(RUNNING, QUEUED, CANCELLED), // QUEUED = claim released (worker died)
            RUNNING,        Set.of(COMPLETED, FAILED, CANCELLED),
            FAILED,         Set.of(RETRYING, DEAD_LETTERED),
            RETRYING,       Set.of(QUEUED),
            COMPLETED,      Set.of(),
            DEAD_LETTERED,  Set.of(QUEUED), // manual replay from DLQ
            CANCELLED,      Set.of()
    );

    public boolean canTransitionTo(JobStatus target) {
        return ALLOWED_TRANSITIONS.getOrDefault(this, Set.of()).contains(target);
    }

    public boolean isTerminal() {
        return this == COMPLETED || this == DEAD_LETTERED || this == CANCELLED;
    }
}
