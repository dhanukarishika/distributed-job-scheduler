package com.scheduler.deadletter.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

@Entity
@Table(name = "dead_letter_queue")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class DeadLetterEntry {

    @Id
    @GeneratedValue
    private UUID id;

    @Column(name = "job_id", nullable = false)
    private UUID jobId;

    @Column(name = "queue_id", nullable = false)
    private UUID queueId;

    @Column(name = "final_error", columnDefinition = "text")
    private String finalError;

    @Column(name = "attempt_count", nullable = false)
    private Integer attemptCount;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "payload_snapshot", nullable = false, columnDefinition = "jsonb")
    private Map<String, Object> payloadSnapshot;

    @Column(name = "moved_at", nullable = false)
    private Instant movedAt;

    @Column(name = "replayed_at")
    private Instant replayedAt;

    @Column(name = "replayed_by")
    private UUID replayedBy;
}
