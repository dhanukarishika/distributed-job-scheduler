package com.scheduler.common.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

@Configuration
public class AsyncConfig {

    /**
     * Dedicated pool for job execution, sized independently from the
     * poll-loop's own scheduling thread so a burst of running jobs can
     * never starve the poll loop of CPU. waitForTasksToCompleteOnShutdown
     * is the other half of graceful shutdown: combined with
     * GracefulShutdownHandler stopping new claims, this makes sure
     * in-flight jobs finish before the JVM exits.
     */
    @Bean("jobExecutorTaskExecutor")
    public ThreadPoolTaskExecutor jobExecutorTaskExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(10);
        executor.setMaxPoolSize(50);
        executor.setQueueCapacity(100);
        executor.setThreadNamePrefix("job-exec-");
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(30);
        executor.initialize();
        return executor;
    }
}
