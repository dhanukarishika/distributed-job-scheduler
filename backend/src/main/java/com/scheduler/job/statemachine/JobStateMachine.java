package com.scheduler.job.statemachine;

import org.springframework.stereotype.Component;

/**
 * Single choke point for job status transitions. Every service that
 * changes a job's status must go through here, never set the field
 * directly - this is what makes illegal transitions (e.g. COMPLETED ->
 * RUNNING) impossible to introduce accidentally as the codebase grows.
 */
@Component
public class JobStateMachine {

    public void assertTransition(JobStatus from, JobStatus to) {
        if (!from.canTransitionTo(to)) {
            throw new IllegalJobTransitionException(from, to);
        }
    }

    public static class IllegalJobTransitionException extends RuntimeException {
        public IllegalJobTransitionException(JobStatus from, JobStatus to) {
            super("Illegal job status transition: " + from + " -> " + to);
        }
    }
}
