package com.scheduler.queue.repository;

import com.scheduler.queue.entity.Queue;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface QueueRepository extends JpaRepository<Queue, UUID> {
    List<Queue> findByProject_Id(UUID projectId);
    List<Queue> findByIsPausedFalse();
}
