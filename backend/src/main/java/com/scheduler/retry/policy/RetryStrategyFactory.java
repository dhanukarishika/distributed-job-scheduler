package com.scheduler.retry.policy;

import com.scheduler.retry.entity.RetryPolicy;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

@Component
public class RetryStrategyFactory {

    private final Map<RetryPolicy.RetryStrategyType, RetryStrategy> strategies;

    public RetryStrategyFactory(List<RetryStrategy> allStrategies) {
        this.strategies = allStrategies.stream()
                .collect(Collectors.toMap(RetryStrategy::type, Function.identity()));
    }

    public RetryStrategy get(RetryPolicy.RetryStrategyType type) {
        RetryStrategy strategy = strategies.get(type);
        if (strategy == null) {
            throw new IllegalArgumentException("No RetryStrategy registered for type: " + type);
        }
        return strategy;
    }
}
