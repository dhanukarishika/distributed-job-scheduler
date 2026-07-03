package com.scheduler.job.dto;

import com.scheduler.job.entity.Job;
import jakarta.validation.constraints.NotNull;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

public record CreateJobRequest(
        @NotNull UUID queueId,
        @NotNull Job.JobType jobType,
        Map<String, Object> payload,
        Integer priority,
        Instant scheduledAt,
        String cronExpression,
        String idempotencyKey,
        UUID retryPolicyId,
        Integer maxAttempts
) {}
