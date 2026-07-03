package com.scheduler.retry.entity;

import com.scheduler.queue.entity.Queue;
import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "retry_policies")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class RetryPolicy {

    @Id
    @GeneratedValue
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "queue_id")
    private Queue queue;

    @Column(nullable = false)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private RetryStrategyType strategy;

    @Column(name = "max_attempts", nullable = false)
    private Integer maxAttempts;

    @Column(name = "base_delay_seconds", nullable = false)
    private Integer baseDelaySeconds;

    @Column(name = "max_delay_seconds", nullable = false)
    private Integer maxDelaySeconds;

    @org.hibernate.annotations.CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    public enum RetryStrategyType { FIXED_DELAY, LINEAR_BACKOFF, EXPONENTIAL_BACKOFF }
}
