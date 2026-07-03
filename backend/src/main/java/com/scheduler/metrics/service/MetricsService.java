package com.scheduler.metrics.service;

import com.scheduler.job.repository.JobRepository;
import com.scheduler.job.statemachine.JobStatus;
import com.scheduler.worker.repository.WorkerRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.Map;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class MetricsService {

    private final JobRepository jobRepository;
    private final WorkerRepository workerRepository;

    public Map<String, Object> queueOverview(UUID queueId) {
        return Map.of(
                "queued", jobRepository.countByQueue_IdAndStatus(queueId, JobStatus.QUEUED),
                "running", jobRepository.countByQueue_IdAndStatus(queueId, JobStatus.RUNNING),
                "completed", jobRepository.countByQueue_IdAndStatus(queueId, JobStatus.COMPLETED),
                "failed", jobRepository.countByQueue_IdAndStatus(queueId, JobStatus.FAILED),
                "retrying", jobRepository.countByQueue_IdAndStatus(queueId, JobStatus.RETRYING),
                "deadLettered", jobRepository.countByQueue_IdAndStatus(queueId, JobStatus.DEAD_LETTERED)
        );
    }

    public Map<String, Object> workerOverview() {
        long online = workerRepository.findByStatus(com.scheduler.worker.entity.Worker.WorkerStatus.ONLINE).size();
        long total = workerRepository.count();
        return Map.of("onlineWorkers", online, "totalWorkers", total);
    }
}
