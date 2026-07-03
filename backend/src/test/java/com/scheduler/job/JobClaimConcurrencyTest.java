package com.scheduler.job;

import com.scheduler.job.entity.Job;
import com.scheduler.job.repository.JobRepository;
import com.scheduler.job.statemachine.JobStatus;
import com.scheduler.queue.entity.Queue;
import com.scheduler.queue.repository.QueueRepository;
import com.scheduler.project.entity.Project;
import com.scheduler.project.repository.ProjectRepository;
import com.scheduler.organization.entity.Organization;
import com.scheduler.organization.repository.OrganizationRepository;
import com.scheduler.auth.security.entity.User;
import com.scheduler.auth.security.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * THE most important test in this codebase: proves the atomic claim
 * query's core guarantee under real concurrent load against a real
 * Postgres instance (via Testcontainers - H2 doesn't implement
 * SELECT...FOR UPDATE SKIP LOCKED semantics faithfully, so this test
 * would be meaningless against an in-memory DB).
 *
 * 50 "workers" hammer claimJobs() concurrently against a queue with
 * exactly 200 queued jobs. If the atomicity guarantee holds, every job
 * is claimed by exactly one worker and the union of all claims equals
 * the full job set with zero overlap.
 */
@SpringBootTest(properties = {
        "spring.autoconfigure.exclude=org.redisson.spring.starter.RedissonAutoConfigurationV2"
})
@Testcontainers
class JobClaimConcurrencyTest {

    @Container
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine")
            .withDatabaseName("scheduler_test")
            .withUsername("test")
            .withPassword("test");

    @DynamicPropertySource
    static void configureProps(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
    }

    @Autowired private JobRepository jobRepository;
    @Autowired private QueueRepository queueRepository;
    @Autowired private ProjectRepository projectRepository;
    @Autowired private OrganizationRepository organizationRepository;
    @Autowired private UserRepository userRepository;

    private Queue queue;
    private static final int JOB_COUNT = 200;
    private static final int WORKER_COUNT = 50;

    @BeforeEach
    void setUp() {
        User owner = userRepository.save(User.builder()
                .email("owner-" + UUID.randomUUID() + "@test.com")
                .passwordHash("hash").fullName("Test Owner")
                .role(User.Role.ADMIN).isActive(true).build());

        Organization org = organizationRepository.save(Organization.builder()
                .name("Test Org").slug("test-org-" + UUID.randomUUID())
                .owner(owner).build());

        Project project = projectRepository.save(Project.builder()
                .organization(org).name("Test Project").build());

        queue = queueRepository.save(Queue.builder()
                .project(project).name("test-queue")
                .isPaused(false).maxConcurrency(1000).defaultPriority(0)
                .build());

        List<Job> jobs = IntStream.range(0, JOB_COUNT)
                .mapToObj(i -> Job.builder()
                        .queue(queue).jobType(Job.JobType.IMMEDIATE)
                        .status(JobStatus.QUEUED).priority(0)
                        .payload(Map.of("index", i))
                        .attemptCount(0).maxAttempts(3)
                        .scheduledAt(Instant.now())
                        .build())
                .collect(Collectors.toList());
        jobRepository.saveAll(jobs);
    }

    @Test
    void concurrentWorkersNeverClaimTheSameJob() throws InterruptedException, ExecutionException, TimeoutException {
        ExecutorService executor = Executors.newFixedThreadPool(WORKER_COUNT);
        CountDownLatch startLatch = new CountDownLatch(1);
        List<Future<List<UUID>>> futures = new ArrayList<>();

        for (int i = 0; i < WORKER_COUNT; i++) {
            UUID workerId = UUID.randomUUID();
            futures.add(executor.submit(() -> {
                startLatch.await();
                // Each "worker" repeatedly tries to claim until the
                // queue is drained, exactly like the real poll loop.
                List<UUID> claimedByThisWorker = new ArrayList<>();
                List<UUID> batch;
                do {
                    batch = jobRepository.claimJobs(queue.getId(), workerId, 5);
                    claimedByThisWorker.addAll(batch);
                } while (!batch.isEmpty());
                return claimedByThisWorker;
            }));
        }

        startLatch.countDown();
        List<UUID> allClaimed = new ArrayList<>();
        for (Future<List<UUID>> f : futures) {
            allClaimed.addAll(f.get(30, TimeUnit.SECONDS));
        }
        executor.shutdown();

        // Core assertion: no duplicates across all workers' claims.
        Set<UUID> distinctClaimed = new HashSet<>(allClaimed);
        assertThat(allClaimed).hasSize(distinctClaimed.size());

        // Every job in the queue was claimed exactly once.
        assertThat(distinctClaimed).hasSize(JOB_COUNT);

        long stillQueued = jobRepository.countByQueue_IdAndStatus(queue.getId(), JobStatus.QUEUED);
        assertThat(stillQueued).isZero();
    }
}
