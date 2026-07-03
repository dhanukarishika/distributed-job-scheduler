package com.scheduler.retry.policy;

import com.scheduler.retry.entity.RetryPolicy;
import org.springframework.stereotype.Component;

import java.time.Duration;

@Component
public class FixedDelayRetryStrategy implements RetryStrategy {

    @Override
    public RetryPolicy.RetryStrategyType type() {
        return RetryPolicy.RetryStrategyType.FIXED_DELAY;
    }

    @Override
    public Duration computeDelay(RetryPolicy policy, int attemptNumber) {
        // Same wait every time - simplest strategy, good default for
        // transient errors like a flaky downstream dependency.
        return Duration.ofSeconds(policy.getBaseDelaySeconds());
    }
}
