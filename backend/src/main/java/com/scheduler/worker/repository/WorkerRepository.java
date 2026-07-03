package com.scheduler.worker.repository;

import com.scheduler.worker.entity.Worker;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface WorkerRepository extends JpaRepository<Worker, UUID> {
    List<Worker> findByStatus(Worker.WorkerStatus status);
    Optional<Worker> findByName(String name);
}
