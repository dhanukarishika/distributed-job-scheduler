package com.scheduler.retry.policy;

import com.scheduler.retry.entity.RetryPolicy;
import org.springframework.stereotype.Component;

import java.time.Duration;

@Component
public class ExponentialBackoffRetryStrategy implements RetryStrategy {

    @Override
    public RetryPolicy.RetryStrategyType type() {
        return RetryPolicy.RetryStrategyType.EXPONENTIAL_BACKOFF;
    }

    @Override
    public Duration computeDelay(RetryPolicy policy, int attemptNumber) {
        // delay = base * 2^(attempt-1), capped at max_delay. This is the
        // default recommended for anything hitting a rate-limited or
        // congested downstream, since it backs off fastest.
        long seconds = (long) (policy.getBaseDelaySeconds() * Math.pow(2, attemptNumber - 1));
        return Duration.ofSeconds(Math.min(seconds, policy.getMaxDelaySeconds()));
    }
}
