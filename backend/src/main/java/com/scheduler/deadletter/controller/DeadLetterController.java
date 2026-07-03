package com.scheduler.deadletter.controller;

import com.scheduler.common.dto.PageResponse;
import com.scheduler.deadletter.entity.DeadLetterEntry;
import com.scheduler.deadletter.repository.DeadLetterRepository;
import com.scheduler.job.service.JobService;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/dead-letter-queue")
@RequiredArgsConstructor
@Tag(name = "Dead Letter Queue")
public class DeadLetterController {

    private final DeadLetterRepository deadLetterRepository;
    private final JobService jobService;

    @GetMapping
    public PageResponse<DeadLetterEntry> list(@RequestParam UUID queueId,
                                               @PageableDefault(size = 20, sort = "movedAt") Pageable pageable) {
        return PageResponse.from(deadLetterRepository.findByQueueId(queueId, pageable));
    }

    @PostMapping("/{jobId}/replay")
    public Object replay(@PathVariable UUID jobId) {
        return jobService.manualRetry(jobId);
    }
}
