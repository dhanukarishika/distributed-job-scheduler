package com.scheduler;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Entry point.
 *
 * EnableScheduling backs the WorkerPollLoop and the Scheduler component
 * (cron/delayed job expansion). EnableAsync backs job execution so the
 * poll loop thread is never blocked by a running job.
 */
@SpringBootApplication
@EnableScheduling
@EnableAsync
public class SchedulerApplication {
    public static void main(String[] args) {
        SpringApplication.run(SchedulerApplication.class, args);
    }
}
