# Architecture

## High-level architecture

```mermaid
flowchart TB
    subgraph Client
        UI[React Dashboard]
    end
    subgraph API["Spring Boot API (stateless, horizontally scalable)"]
        REST[REST Controllers]
        WS[WebSocket / STOMP]
        SEC[JWT Auth Filter]
    end
    subgraph DB["PostgreSQL - source of truth"]
        TBL[(jobs, queues, executions, DLQ, ...)]
    end
    subgraph Cache["Redis"]
        LOCK[Distributed Locks]
        RATE[Rate Limiter]
        PUBSUB[Pub/Sub - WS fanout]
    end
    subgraph Workers["Worker Pool (N instances)"]
        POLL[Poll Loop]
        CLAIM[Job Claimer]
        EXEC[Job Executor]
    end

    UI -- HTTPS --> REST
    UI -- WebSocket --> WS
    REST --> SEC
    REST --> DB
    WS --> PUBSUB
    POLL --> CLAIM
    CLAIM -- "FOR UPDATE SKIP LOCKED" --> DB
    CLAIM --> EXEC
    EXEC --> DB
    EXEC --> PUBSUB
    PUBSUB --> WS
```

## Component diagram (backend)

```mermaid
flowchart LR
    subgraph job["job package"]
        JobService --> JobRepository
        JobService --> JobStateMachine
    end
    subgraph worker["worker package"]
        WorkerPollLoop --> JobClaimer
        JobClaimer --> JobRepository
        WorkerPollLoop --> JobExecutor
        JobExecutor --> RetryService
        JobExecutor --> JobStateMachine
        HeartbeatScheduler --> WorkerRepository
        HeartbeatScheduler --> JobRepository
    end
    subgraph retry["retry package"]
        RetryService --> RetryStrategyFactory
        RetryStrategyFactory --> FixedDelayRetryStrategy
        RetryStrategyFactory --> LinearBackoffRetryStrategy
        RetryStrategyFactory --> ExponentialBackoffRetryStrategy
        RetryService --> DeadLetterRepository
    end
    subgraph ws["websocket package"]
        JobEventPublisher --> SimpMessagingTemplate
    end
    JobExecutor --> JobEventPublisher
```

## Sequence diagram: job lifecycle, happy path

```mermaid
sequenceDiagram
    participant Client
    participant API as JobController
    participant DB as PostgreSQL
    participant Poll as WorkerPollLoop
    participant Claimer as JobClaimer
    participant Exec as JobExecutor
    participant WS as Dashboard (WebSocket)

    Client->>API: POST /jobs
    API->>DB: INSERT job (status=QUEUED)
    DB-->>API: job id
    API-->>Client: 200 job

    loop every poll-interval-ms
        Poll->>Claimer: claimAvailableJobs(queue)
        Claimer->>DB: UPDATE...FOR UPDATE SKIP LOCKED (status=CLAIMED)
        DB-->>Claimer: claimed job ids
        Claimer->>Exec: executeAsync(job)
        Exec->>DB: UPDATE status=RUNNING
        Exec->>WS: publish job update
        Exec->>Exec: run handler
        Exec->>DB: INSERT job_execution (SUCCEEDED)
        Exec->>DB: UPDATE status=COMPLETED
        Exec->>WS: publish job update
    end
```

## Sequence diagram: failure → retry → DLQ

```mermaid
sequenceDiagram
    participant Exec as JobExecutor
    participant Retry as RetryService
    participant Strategy as RetryStrategy
    participant DB as PostgreSQL
    participant DLQ as DeadLetterRepository

    Exec->>Exec: handler throws exception
    Exec->>DB: INSERT job_execution (FAILED)
    Exec->>Retry: handleFailure(job, error)
    alt attempts remaining
        Retry->>Strategy: computeDelay(policy, attempt)
        Strategy-->>Retry: Duration
        Retry->>DB: UPDATE status=RETRYING then QUEUED, scheduled_at += delay
    else attempts exhausted
        Retry->>DB: UPDATE status=DEAD_LETTERED
        Retry->>DLQ: INSERT dead_letter_queue (payload snapshot)
    end
```

## Low-level notes

- **Statelessness of the API layer**: no session state is held in the JVM; JWT carries auth, so any number of API instances can sit behind a load balancer.
- **Every node is dual-purpose**: in this deployment model, each backend instance runs both the REST/WebSocket layer *and* its own `WorkerPollLoop`. Pure worker nodes (no inbound HTTP traffic) are just instances with the REST layer's inbound port not exposed — see `docker-compose.yml`'s `worker-1` service.
- **No single point of coordination for claiming**: workers never talk to each other or to a "master" scheduler node to claim work; Postgres's row-locking is the only coordination point, which is what lets the worker pool scale horizontally by just adding instances.
