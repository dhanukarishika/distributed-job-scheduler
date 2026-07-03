package com.scheduler.job;

import com.scheduler.job.statemachine.JobStateMachine;
import com.scheduler.job.statemachine.JobStatus;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.assertThatCode;

class JobStateMachineTest {

    private final JobStateMachine machine = new JobStateMachine();

    @Test
    void allowsValidLifecycleTransitions() {
        assertThatCode(() -> {
            machine.assertTransition(JobStatus.QUEUED, JobStatus.CLAIMED);
            machine.assertTransition(JobStatus.CLAIMED, JobStatus.RUNNING);
            machine.assertTransition(JobStatus.RUNNING, JobStatus.COMPLETED);
        }).doesNotThrowAnyException();
    }

    @Test
    void rejectsCompletedToRunning() {
        assertThatThrownBy(() -> machine.assertTransition(JobStatus.COMPLETED, JobStatus.RUNNING))
                .isInstanceOf(JobStateMachine.IllegalJobTransitionException.class);
    }

    @Test
    void rejectsSkippingClaimedState() {
        assertThatThrownBy(() -> machine.assertTransition(JobStatus.QUEUED, JobStatus.RUNNING))
                .isInstanceOf(JobStateMachine.IllegalJobTransitionException.class);
    }

    @Test
    void allowsDeadLetterReplayBackToQueued() {
        assertThatCode(() -> machine.assertTransition(JobStatus.DEAD_LETTERED, JobStatus.QUEUED))
                .doesNotThrowAnyException();
    }
}
