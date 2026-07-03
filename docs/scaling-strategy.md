# Scaling Strategy

This documents how the system scales past its current design point, and when each mechanism kicks in.

## 1. Horizontal worker scaling (available today)

Add more worker containers (`docker-compose up --scale worker-1=10` or more `worker-N` services in a real deployment). Because claiming coordination lives entirely in Postgres row-locks, workers require zero configuration to discover each other — a new worker just starts polling and immediately participates safely. This is the first and cheapest scaling lever.

## 2. Read/write splitting for dashboard queries

The dashboard's read-heavy endpoints (job lists, metrics, execution history) can be pointed at a Postgres read replica once the primary starts feeling contention from the claim query's write load. The claim query itself must stay against the primary (it's a write), but everything else in `MetricsController`/`JobController#list` is a plain read.

## 3. Queue sharding (bonus feature path)

At very high job volumes, a single `queue_id`'s claim index can become a hot spot even with `SKIP LOCKED` (many workers contending on the same partial index range). The mitigation is **queue sharding**: split one logical queue into N physical shards (`queue_id_shard_0..N`) and route jobs to a shard via consistent hashing on `idempotency_key` or round-robin, then have each worker pool specialize on a shard subset. This keeps contention on any single index range bounded regardless of total worker count.

## 4. Moving to a broker-backed model past ~50k claims/sec

If sustained claim throughput exceeds what a well-tuned Postgres instance can serve (rough order of magnitude: tens of thousands of claims/sec per primary, hardware-dependent), the next step is introducing Kafka as a **secondary, derived** queue rather than replacing Postgres as the source of truth:

1. Jobs are still written to Postgres first (durability, queryability).
2. A CDC stream (Debezium) or an application-level outbox publishes newly-QUEUED job IDs to a Kafka topic partitioned by `queue_id`.
3. Workers consume from Kafka to know *what to try claiming*, but still perform the actual atomic claim against Postgres — Kafka becomes a fan-out/notification layer, not the authority on job state.

This avoids the dual-write problem discussed in `design-decisions.md` (Kafka is *derived* from Postgres, never the primary write target) while removing polling-interval latency and reducing wasted claim attempts against empty queues.

## 5. Partitioning the `jobs` table

Once `jobs` grows into the hundreds of millions of rows (mostly COMPLETED history), partition by `created_at` (monthly range partitions). The claimable-rows partial index (`idx_jobs_claimable`) stays small regardless, since it only indexes `status = 'QUEUED'` rows — but full-table operations (backups, autovacuum) benefit significantly from partitioning at that scale.

## 6. Heartbeat/log retention

`worker_heartbeats` and `job_logs` are high-volume, append-only, time-series-shaped tables. A scheduled retention job (pg_cron or an application `@Scheduled` task) should prune rows older than a configurable window (e.g. 30 days) once these tables become a meaningful fraction of total DB size — they have no downstream referential dependents, so deletion is a plain `DELETE ... WHERE created_at < ?` in batches.

## 7. Redis as a coordination bottleneck check

Redis here is used for locks (Redisson, low volume — only workflow-dependency coordination), rate limiting (per-request, moderate volume), and WebSocket pub/sub fanout (proportional to job state-change rate). None of these are write-heavy enough to need Redis Cluster at the scales this system targets, but if pub/sub fanout volume becomes the bottleneck, splitting it onto a dedicated Redis instance separate from locks/rate-limiting isolates that failure domain.
