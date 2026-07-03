package com.scheduler.deadletter.repository;

import com.scheduler.deadletter.entity.DeadLetterEntry;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface DeadLetterRepository extends JpaRepository<DeadLetterEntry, UUID> {
    Page<DeadLetterEntry> findByQueueId(UUID queueId, Pageable pageable);
}
