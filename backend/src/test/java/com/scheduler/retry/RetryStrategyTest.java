package com.scheduler.retry;

import com.scheduler.retry.entity.RetryPolicy;
import com.scheduler.retry.policy.ExponentialBackoffRetryStrategy;
import com.scheduler.retry.policy.FixedDelayRetryStrategy;
import com.scheduler.retry.policy.LinearBackoffRetryStrategy;
import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

class RetryStrategyTest {

    private RetryPolicy policyWith(RetryPolicy.RetryStrategyType type) {
        return RetryPolicy.builder()
                .strategy(type).maxAttempts(5)
                .baseDelaySeconds(10).maxDelaySeconds(300)
                .build();
    }

    @Test
    void fixedDelayIsAlwaysTheSame() {
        var strategy = new FixedDelayRetryStrategy();
        var policy = policyWith(RetryPolicy.RetryStrategyType.FIXED_DELAY);
        assertThat(strategy.computeDelay(policy, 1)).isEqualTo(Duration.ofSeconds(10));
        assertThat(strategy.computeDelay(policy, 5)).isEqualTo(Duration.ofSeconds(10));
    }

    @Test
    void linearBackoffGrowsLinearlyAndCaps() {
        var strategy = new LinearBackoffRetryStrategy();
        var policy = policyWith(RetryPolicy.RetryStrategyType.LINEAR_BACKOFF);
        assertThat(strategy.computeDelay(policy, 1)).isEqualTo(Duration.ofSeconds(10));
        assertThat(strategy.computeDelay(policy, 3)).isEqualTo(Duration.ofSeconds(30));
        assertThat(strategy.computeDelay(policy, 100)).isEqualTo(Duration.ofSeconds(300)); // capped
    }

    @Test
    void exponentialBackoffDoublesAndCaps() {
        var strategy = new ExponentialBackoffRetryStrategy();
        var policy = policyWith(RetryPolicy.RetryStrategyType.EXPONENTIAL_BACKOFF);
        assertThat(strategy.computeDelay(policy, 1)).isEqualTo(Duration.ofSeconds(10));  // 10*2^0
        assertThat(strategy.computeDelay(policy, 2)).isEqualTo(Duration.ofSeconds(20));  // 10*2^1
        assertThat(strategy.computeDelay(policy, 3)).isEqualTo(Duration.ofSeconds(40));  // 10*2^2
        assertThat(strategy.computeDelay(policy, 10)).isEqualTo(Duration.ofSeconds(300)); // capped
    }
}
