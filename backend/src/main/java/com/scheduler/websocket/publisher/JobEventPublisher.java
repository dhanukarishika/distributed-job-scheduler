package com.scheduler.websocket.publisher;

import com.scheduler.job.entity.Job;
import lombok.RequiredArgsConstructor;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * Publishes job/queue/worker lifecycle events to STOMP topics that the
 * dashboard subscribes to (e.g. /topic/jobs, /topic/queues/{id}) so the
 * UI reflects state changes live rather than via polling.
 */
@Component
@RequiredArgsConstructor
public class JobEventPublisher {

    private final SimpMessagingTemplate messagingTemplate;

    public void publishJobUpdated(Job job) {
        messagingTemplate.convertAndSend("/topic/jobs", Map.of(
                "jobId", job.getId(),
                "queueId", job.getQueue().getId(),
                "status", job.getStatus(),
                "attemptCount", job.getAttemptCount()
        ));
        messagingTemplate.convertAndSend("/topic/queues/" + job.getQueue().getId(), Map.of(
                "jobId", job.getId(),
                "status", job.getStatus()
        ));
    }
}
