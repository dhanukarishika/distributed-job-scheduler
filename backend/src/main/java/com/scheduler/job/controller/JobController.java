package com.scheduler.job.controller;

import com.scheduler.job.dto.CreateJobRequest;
import com.scheduler.job.entity.Job;
import com.scheduler.job.service.JobService;
import com.scheduler.common.dto.PageResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

/**
 * REST surface for job submission and inspection. Actual claiming
 * happens exclusively inside the worker engine (JobClaimer) - this
 * controller never claims jobs itself, keeping "submit work" and
 * "execute work" cleanly separated.
 */
@RestController
@RequestMapping("/api/v1/jobs")
@RequiredArgsConstructor
@Tag(name = "Jobs")
public class JobController {

    private final JobService jobService;

    @PostMapping
    @Operation(summary = "Submit a job. Idempotent per (queueId, idempotencyKey) if provided.")
    public Job create(@Valid @RequestBody CreateJobRequest request) {
        return jobService.submit(request);
    }

    @GetMapping("/{id}")
    public Job get(@PathVariable UUID id) {
        return jobService.getOrThrow(id);
    }

    @GetMapping
    @Operation(summary = "List jobs with filtering, sorting and pagination")
    public PageResponse<Job> list(
            @RequestParam(required = false) UUID queueId,
            @RequestParam(required = false) String status,
            @PageableDefault(size = 20, sort = "createdAt") Pageable pageable) {
        return jobService.search(queueId, status, pageable);
    }

    @PostMapping("/{id}/cancel")
    public Job cancel(@PathVariable UUID id) {
        return jobService.cancel(id);
    }

    @PostMapping("/{id}/retry")
    @Operation(summary = "Manually retry a failed or dead-lettered job (dashboard 'Retry Failed Job' button)")
    public Job retry(@PathVariable UUID id) {
        return jobService.manualRetry(id);
    }
}
