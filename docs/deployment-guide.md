# Deployment Guide

## Local development (Docker Compose)

```bash
git clone <repo-url>
cd distributed-job-scheduler
docker-compose up --build
```

Services and ports:

| Service | Port | Purpose |
|---|---|---|
| `postgres` | 5432 | Primary database |
| `redis` | 6379 | Locks, pub/sub, rate limiting |
| `api` | 8080 | REST + WebSocket, also runs a small worker pool |
| `worker-1` | — (no inbound) | Dedicated worker, no HTTP traffic |
| `frontend` | 5173 | Dashboard (nginx-served static build) |

Flyway runs migrations automatically against `postgres` on `api` startup — no manual schema step needed.

## Environment variables (backend)

| Variable | Default | Purpose |
|---|---|---|
| `DB_HOST` / `DB_PORT` / `DB_NAME` / `DB_USER` / `DB_PASSWORD` | `localhost`/`5432`/`scheduler`/`scheduler`/`scheduler` | Postgres connection |
| `REDIS_HOST` / `REDIS_PORT` | `localhost`/`6379` | Redis connection |
| `JWT_SECRET` | dev placeholder | **Must** be overridden in any real deployment — 256-bit minimum |
| `WORKER_NAME` | random UUID | Unique worker identity (shows in dashboard) |
| `WORKER_CONCURRENCY` | `5` | Max concurrent jobs this instance will run |
| `WORKER_POLL_INTERVAL_MS` | `500` | How often the poll loop checks for claimable jobs |

## Scaling workers

Add additional worker services to `docker-compose.yml` (copy `worker-1`, change `WORKER_NAME` and `SERVER_PORT`), or in Kubernetes, run the same image as a `Deployment` with multiple replicas — no coordination config needed between replicas, since claiming atomicity is enforced by Postgres itself (see `docs/design-decisions.md`).

## Production checklist

- [ ] Replace `JWT_SECRET` with a securely generated 256-bit+ secret, injected via a secrets manager (not committed).
- [ ] Point `DB_HOST` at a managed Postgres instance with automated backups and, ideally, a read replica for dashboard queries.
- [ ] Run `worker-N` instances separately from `api` instances in production so worker autoscaling doesn't compete with request-serving capacity.
- [ ] Set up the heartbeat/log retention job described in `scaling-strategy.md` before `job_logs`/`worker_heartbeats` grow unbounded.
- [ ] Put the API behind a load balancer with TLS termination; the app itself is fully stateless so this requires no session-affinity configuration.
- [ ] Wire `/actuator/prometheus` into your metrics stack (already exposed via Spring Actuator) for the throughput/health graphs to be backed by real observability infra rather than just polling the REST API.

## CI (suggested)

A GitHub Actions workflow that runs `mvn test` (which will spin up Testcontainers-backed Postgres for the concurrency test) on every PR is the natural next step — see `README.md`'s "What to submit" guidance for why this matters for the internship evaluation specifically.
