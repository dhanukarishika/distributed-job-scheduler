# Design Decisions & Trade-offs

## 1. Database-centric claiming, not a message broker

**Decision:** Job state and claiming logic live entirely in PostgreSQL via `SELECT ... FOR UPDATE SKIP LOCKED`. Redis is used for locks/pub-sub/rate-limiting, never as the job store.

**Alternatives considered:**
- **Kafka / RabbitMQ / SQS as the queue.** Rejected as the primary mechanism because it introduces a dual-write problem: a job must exist consistently in both the database (business state) and the broker (execution queue). If the DB commit succeeds but the broker publish fails (or vice versa), the system enters an inconsistent state that requires an outbox pattern or two-phase commit to fix correctly — meaningful extra complexity for an internship-scope project, and a common source of subtle production bugs even in mature systems.
- **Redis as the queue (e.g. Redis Streams/lists).** Rejected as the primary store because Redis's persistence guarantees are weaker than Postgres's WAL-backed durability, and we'd still need Postgres for the queryable job history the dashboard needs (execution logs, DLQ, retry history) — so we'd be maintaining two sources of truth for overlapping data.

**Trade-off accepted:** This approach doesn't scale to the sustained throughput a dedicated broker could reach (millions of jobs/sec). For the target scale (a background job platform, not a real-time streaming pipeline), Postgres with `SKIP LOCKED` comfortably handles tens of thousands of claims per second on modest hardware, and the consistency/simplicity win is worth it. See `scaling-strategy.md` for the path to a broker-backed model if throughput requirements grow past this.

## 2. Atomic claiming via `FOR UPDATE SKIP LOCKED`, not a distributed lock

**Decision:** The claim query itself provides atomicity through row-level locking, not through an external lock (Redis/Redisson).

**Why:** A distributed lock adds a network round-trip and a failure mode (what if the lock-holder crashes before releasing?) to what is fundamentally a single-database operation. `SKIP LOCKED` gets the same guarantee — no two transactions can claim the same row — for free from Postgres's own MVCC, with no extra infrastructure dependency on the hot path. Distributed locking (via Redisson) is reserved for the bonus **workflow dependency** feature, where coordination genuinely spans multiple independent operations that a single SQL statement can't express.

## 3. Optimistic locking for general updates, pessimistic for claiming

**Decision:** `Job` has a `@Version` column for standard JPA optimistic locking (used when pausing, cancelling, or editing a job), but the claim path bypasses it entirely in favor of `SKIP LOCKED`.

**Why:** Claiming is the highest-contention write path in the system — potentially dozens of workers hitting the same queue simultaneously. Optimistic locking under that much contention means most attempts fail and must retry, which thrashes under load. Pessimistic locking with `SKIP LOCKED` sidesteps this by never blocking or retrying: a worker either gets a row nobody else is touching, or moves on immediately. Everywhere else (an admin pausing a job, editing config), contention is low enough that optimistic locking's occasional retry is cheap and simpler to reason about.

## 4. Job lifecycle as an explicit state machine

**Decision:** `JobStateMachine` is the single choke point for every status transition; no service is allowed to set `job.status` directly without going through `assertTransition`.

**Why:** Without this, the "can a COMPLETED job go back to RUNNING?" question ends up answered inconsistently across a dozen call sites as the codebase grows. Centralizing it means illegal transitions throw immediately and loudly, and the full set of legal transitions is documented in one enum-backed map (`JobStatus`) instead of scattered across services.

## 5. Package-by-feature, not package-by-layer

**Decision:** `com.scheduler.job`, `com.scheduler.queue`, `com.scheduler.worker` etc. as top-level packages, each internally layered (`entity`/`repository`/`service`/`controller`).

**Why:** At this project's complexity (11+ domain concepts), package-by-layer (`controllers/`, `services/`, `repositories/` as top-level) means every change to "how jobs work" touches four unrelated top-level folders. Package-by-feature keeps related code adjacent, which is both easier to navigate and a more accurate reflection of how most real Spring Boot codebases at this scale are actually organized.

## 6. Retry strategy as the Strategy pattern

**Decision:** `RetryStrategy` interface with `FixedDelayRetryStrategy`, `LinearBackoffRetryStrategy`, `ExponentialBackoffRetryStrategy`, resolved via `RetryStrategyFactory`.

**Why:** This is a textbook case for Strategy + Open/Closed: adding a fourth retry algorithm later means adding one new `@Component` implementing the interface, not touching `RetryService`'s branching logic. Each strategy is independently unit-testable in isolation (see `RetryStrategyTest`), without needing a database or the rest of the retry pipeline.

## 7. Dead Letter Queue as its own table, not just a job status

**Decision:** `dead_letter_queue` is a separate table with a snapshot of the payload at time of exhaustion, not merely `jobs.status = 'DEAD_LETTERED'`.

**Why:** Two reasons. First, DLQ listing/replay in the dashboard should never require scanning the hot `jobs` table (which is under constant write pressure from claiming). Second, keeping an immutable payload snapshot at the moment of exhaustion means a later "replay" that resets the job's own row doesn't lose the historical record of exactly what failed and why.

## 8. Native query for claiming, JPA everywhere else

**Decision:** `JobRepository.claimJobs` is a hand-written native SQL query; every other repository method stays JPA-idiomatic (`findBy...`, derived queries, `@Query` JPQL where needed).

**Why:** Hibernate's JPQL dialect doesn't expose `FOR UPDATE SKIP LOCKED` — there's no clean way to express it without dropping to native SQL. Rather than treat this as an unfortunate exception, it's documented at the point of use (see the Javadoc on `claimJobs`) so a reviewer sees it as a deliberate, isolated choice rather than an inconsistency in an otherwise JPA-idiomatic codebase.

## 9. Idempotency via a database constraint, not a read-then-write check

**Decision:** `jobs` has `UNIQUE (queue_id, idempotency_key)`; duplicate submissions fail at insert time with a `DataIntegrityViolationException`, mapped to HTTP 409.

**Why:** A "check if it exists, then insert if not" pattern in application code is itself a race condition under concurrent submission — two requests with the same idempotency key could both pass the check before either inserts. Letting the database's unique constraint be the actual enforcement point removes that race entirely.

## 10. WebSocket updates via STOMP + Redis pub/sub, not the in-memory simple broker alone

**Decision:** Dashboard updates broadcast through Redis pub/sub channels that every API instance subscribes to, not Spring's in-memory `SimpleBroker` in isolation.

**Why:** With more than one API instance behind a load balancer (the normal production topology), a client connected to instance A never sees an event published only to instance A's in-memory broker if the state change happened on instance B. Fanning out through Redis means every instance re-broadcasts to its own locally connected clients regardless of which instance produced the original event.
