package com.scheduler.retry.policy;

import com.scheduler.retry.entity.RetryPolicy;
import org.springframework.stereotype.Component;

import java.time.Duration;

@Component
public class LinearBackoffRetryStrategy implements RetryStrategy {

    @Override
    public RetryPolicy.RetryStrategyType type() {
        return RetryPolicy.RetryStrategyType.LINEAR_BACKOFF;
    }

    @Override
    public Duration computeDelay(RetryPolicy policy, int attemptNumber) {
        // delay grows linearly: base * attempt, capped at max_delay
        long seconds = (long) policy.getBaseDelaySeconds() * attemptNumber;
        return Duration.ofSeconds(Math.min(seconds, policy.getMaxDelaySeconds()));
    }
}
