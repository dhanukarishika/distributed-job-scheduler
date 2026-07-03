package com.scheduler.worker.engine;

import com.scheduler.worker.entity.Worker;
import com.scheduler.worker.repository.WorkerRepository;
import jakarta.annotation.PostConstruct;
import lombok.Getter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.Semaphore;

/**
 * Represents this JVM instance's identity as a worker: its DB-registered
 * Worker row, and a Semaphore enforcing its own concurrency budget so it
 * never runs more concurrent jobs than it advertised at registration.
 *
 * Registration is idempotent by name: if a worker with this name already
 * exists (e.g. from a previous run of the same container/instance), that
 * row is reused and refreshed rather than inserting a duplicate, which
 * would otherwise violate the unique constraint on workers.name on every
 * restart against a persisted database.
 */
@Component
public class WorkerIdentity {

    @Value("${scheduler.worker.name:${random.uuid}}")
    private String workerName;

    @Value("${scheduler.worker.concurrency:5}")
    private int concurrency;

    private final WorkerRepository workerRepository;

    @Getter
    private UUID workerId;

    private Semaphore slots;

    public WorkerIdentity(WorkerRepository workerRepository) {
        this.workerRepository = workerRepository;
    }

    @PostConstruct
    public void register() {
        Worker worker = workerRepository.findByName(workerName)
                .orElseGet(() -> Worker.builder()
                        .name(workerName)
                        .registeredAt(Instant.now())
                        .build());

        worker.setHostname(hostnameSafe());
        worker.setStatus(Worker.WorkerStatus.ONLINE);
        worker.setConcurrency(concurrency);
        worker.setLastHeartbeatAt(Instant.now());

        worker = workerRepository.save(worker);
        this.workerId = worker.getId();
        this.slots = new Semaphore(concurrency);
    }

    public int availableSlots() {
        return slots.availablePermits();
    }

    public void acquireSlot() throws InterruptedException {
        slots.acquire();
    }

    public void releaseSlot() {
        slots.release();
    }

    private String hostnameSafe() {
        try {
            return java.net.InetAddress.getLocalHost().getHostName();
        } catch (Exception e) {
            return "unknown-host";
        }
    }
}
