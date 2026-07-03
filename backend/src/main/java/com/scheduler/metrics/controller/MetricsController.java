package com.scheduler.metrics.controller;

import com.scheduler.metrics.service.MetricsService;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/metrics")
@RequiredArgsConstructor
@Tag(name = "Metrics")
public class MetricsController {

    private final MetricsService metricsService;

    @GetMapping("/queues/{queueId}")
    public Map<String, Object> queueOverview(@PathVariable UUID queueId) {
        return metricsService.queueOverview(queueId);
    }

    @GetMapping("/workers")
    public Map<String, Object> workers() {
        return metricsService.workerOverview();
    }
}
