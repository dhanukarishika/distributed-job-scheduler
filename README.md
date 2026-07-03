# Distributed Job Scheduler

A production-inspired platform for reliably scheduling and executing asynchronous background jobs across multiple workers, with atomic job claiming, configurable retry strategies, a dead letter queue, and a live admin dashboard.

## Why this exists

Most "job queue" toy projects wrap a message broker and call it done. This project deliberately does the harder thing: it implements atomic job claiming, backoff strategies, and failure isolation **directly on PostgreSQL** using `SELECT ... FOR UPDATE SKIP LOCKED`, the same technique production systems like Sidekiq, GoodJob, and Oban use — because it removes the dual-write consistency problem that a separate message broker introduces, while still demonstrating real distributed-systems reasoning about concurrency, atomicity, and failure recovery. See [`docs/design-decisions.md`](docs/design-decisions.md) for the full reasoning and the alternatives considered.

## Architecture

```
React Dashboard ──HTTP/WS──▶ Spring Boot API ──▶ PostgreSQL (source of truth)
                                    │                     ▲
                                    ▼                     │
                                  Redis ◀── locks, pub/sub, rate limiting
                                    ▲
                                    │
                     Worker Pool (poll → claim → execute → retry/DLQ)
```

Full diagrams: [`docs/architecture.md`](docs/architecture.md)

## Tech stack

| Layer | Technology |
|---|---|
| Backend | Java 21, Spring Boot 3, Spring Security (JWT), Spring Data JPA |
| Database | PostgreSQL 16, Flyway migrations |
| Cache/Coordination | Redis (locks, pub/sub, rate limiting) |
| Frontend | React 18, TypeScript, Tailwind CSS, React Query, Recharts |
| Realtime | WebSockets (STOMP over SockJS, Redis-backed for multi-instance fanout) |
| Docs | OpenAPI/Swagger |
| Testing | JUnit 5, Mockito, Testcontainers, AssertJ |
| Deployment | Docker, Docker Compose |

## Quick start

```bash
docker-compose up --build
```

This starts: PostgreSQL, Redis, one API node (`:8080`), one dedicated worker node, and the dashboard (`:5173`). Flyway runs the schema migration automatically on API startup.

- Dashboard: http://localhost:5173
- API / Swagger UI: http://localhost:8080/swagger-ui.html
- Health check: http://localhost:8080/actuator/health

### Try it end-to-end

```bash
# Register + login
curl -X POST localhost:8080/api/v1/auth/register \
  -H 'Content-Type: application/json' \
  -d '{"email":"you@example.com","password":"password123","fullName":"You"}'

# Submit a job that will fail and demonstrate retry -> DLQ
curl -X POST localhost:8080/api/v1/jobs \
  -H "Authorization: Bearer <token>" -H 'Content-Type: application/json' \
  -d '{"queueId":"<queue-id>","jobType":"IMMEDIATE","payload":{"shouldFail":true},"maxAttempts":3}'
```

Watch it move through `QUEUED → CLAIMED → RUNNING → FAILED → RETRYING → QUEUED → ... → DEAD_LETTERED` live in the dashboard.

## Running tests

```bash
cd backend
mvn test
```

The concurrency test (`JobClaimConcurrencyTest`) spins up a real Postgres via Testcontainers and races 50 concurrent "workers" against 200 queued jobs to prove the atomic claim guarantee holds — no job is ever claimed twice. This is the single most important test in the repo.

## Documentation

- [Architecture](docs/architecture.md) — high/low-level, component, sequence diagrams
- [Design decisions](docs/design-decisions.md) — the reasoning behind every major call, and alternatives considered
- [Database schema](backend/src/main/resources/db/migration/V1__init_schema.sql) — annotated inline
- [ER diagram](docs/er-diagram.md)
- [Scaling strategy](docs/scaling-strategy.md)
- [Deployment guide](docs/deployment-guide.md)

## Project structure

```
distributed-job-scheduler/
├── backend/          Spring Boot application (see backend/src/main/java/com/scheduler)
├── frontend/          React + TypeScript dashboard
├── docs/              Architecture, design decisions, diagrams
├── docker-compose.yml Full local stack
└── README.md
```
