package com.scheduler.retry.policy;

import com.scheduler.retry.entity.RetryPolicy;

import java.time.Duration;

/**
 * Strategy pattern for retry delay calculation. Each implementation is
 * independently unit-testable and the factory below is the single
 * extension point if a new strategy is added later (Open/Closed).
 */
public interface RetryStrategy {
    RetryPolicy.RetryStrategyType type();

    /** attemptNumber is 1-indexed (the attempt that just failed). */
    Duration computeDelay(RetryPolicy policy, int attemptNumber);
}
