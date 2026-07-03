package com.scheduler.queue.controller;

import com.scheduler.job.repository.JobRepository;
import com.scheduler.job.statemachine.JobStatus;
import com.scheduler.queue.entity.Queue;
import com.scheduler.queue.repository.QueueRepository;
import com.scheduler.common.exception.ResourceNotFoundException;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.Map;
import java.util.UUID;

/**
 * REST surface for queue management: config, pause/resume, and stats.
 * Rate limiting and idempotency for mutating endpoints are applied via
 * the common.ratelimit / common.idempotency filters, not duplicated
 * per-controller.
 */
@RestController
@RequestMapping("/api/v1/queues")
@RequiredArgsConstructor
@Tag(name = "Queues")
public class QueueController {

    private final QueueRepository queueRepository;
    private final JobRepository jobRepository;

    @GetMapping
    @Operation(summary = "List queues, optionally filtered by project")
    public java.util.List<Queue> list(@RequestParam(required = false) UUID projectId) {
        return projectId != null ? queueRepository.findByProject_Id(projectId) : queueRepository.findAll();
    }

    @GetMapping("/{id}")
    public Queue get(@PathVariable UUID id) {
        return queueRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Queue not found: " + id));
    }

    @PostMapping("/{id}/pause")
    @Operation(summary = "Pause a queue - workers stop claiming new jobs from it immediately")
    public Queue pause(@PathVariable UUID id) {
        Queue queue = get(id);
        queue.setIsPaused(true);
        return queueRepository.save(queue);
    }

    @PostMapping("/{id}/resume")
    public Queue resume(@PathVariable UUID id) {
        Queue queue = get(id);
        queue.setIsPaused(false);
        return queueRepository.save(queue);
    }

    @GetMapping("/{id}/stats")
    @Operation(summary = "Live counts per status for a queue's health panel")
    public Map<String, Long> stats(@PathVariable UUID id) {
        return Map.of(
                "queued", jobRepository.countByQueue_IdAndStatus(id, JobStatus.QUEUED),
                "running", jobRepository.countByQueue_IdAndStatus(id, JobStatus.RUNNING),
                "completed", jobRepository.countByQueue_IdAndStatus(id, JobStatus.COMPLETED),
                "failed", jobRepository.countByQueue_IdAndStatus(id, JobStatus.FAILED),
                "deadLettered", jobRepository.countByQueue_IdAndStatus(id, JobStatus.DEAD_LETTERED)
        );
    }
}
