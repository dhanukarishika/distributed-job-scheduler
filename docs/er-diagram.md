# ER Diagram

```mermaid
erDiagram
    USERS ||--o{ ORGANIZATIONS : owns
    USERS ||--o{ ORGANIZATION_MEMBERS : "member of"
    ORGANIZATIONS ||--o{ ORGANIZATION_MEMBERS : has
    ORGANIZATIONS ||--o{ PROJECTS : contains
    PROJECTS ||--o{ QUEUES : contains
    QUEUES ||--o{ JOBS : holds
    QUEUES ||--o{ RETRY_POLICIES : "default policy for"
    QUEUES ||--o{ SCHEDULED_JOBS : defines
    RETRY_POLICIES ||--o{ JOBS : "referenced by"
    JOBS ||--o{ JOB_EXECUTIONS : "attempted as"
    JOBS ||--o{ DEAD_LETTER_QUEUE : "moved to"
    JOB_EXECUTIONS ||--o{ JOB_LOGS : emits
    WORKERS ||--o{ JOBS : claims
    WORKERS ||--o{ WORKER_HEARTBEATS : sends
    USERS ||--o{ DEAD_LETTER_QUEUE : replays

    USERS {
        uuid id PK
        varchar email UK
        varchar password_hash
        varchar full_name
        varchar role
        boolean is_active
    }

    ORGANIZATIONS {
        uuid id PK
        varchar name
        varchar slug UK
        uuid owner_id FK
    }

    PROJECTS {
        uuid id PK
        uuid organization_id FK
        varchar name
    }

    QUEUES {
        uuid id PK
        uuid project_id FK
        varchar name
        boolean is_paused
        int max_concurrency
        int default_priority
    }

    RETRY_POLICIES {
        uuid id PK
        uuid queue_id FK
        varchar strategy
        int max_attempts
        int base_delay_seconds
        int max_delay_seconds
    }

    JOBS {
        uuid id PK
        uuid queue_id FK
        varchar job_type
        varchar status
        int priority
        jsonb payload
        varchar idempotency_key UK
        uuid retry_policy_id FK
        int attempt_count
        int max_attempts
        timestamptz scheduled_at
        uuid worker_id FK
        bigint version
    }

    JOB_EXECUTIONS {
        uuid id PK
        uuid job_id FK
        uuid worker_id FK
        int attempt_number
        varchar status
        text error_message
        bigint duration_ms
    }

    JOB_LOGS {
        bigserial id PK
        uuid job_execution_id FK
        varchar level
        text message
    }

    WORKERS {
        uuid id PK
        varchar name UK
        varchar status
        int concurrency
        timestamptz last_heartbeat_at
    }

    WORKER_HEARTBEATS {
        bigserial id PK
        uuid worker_id FK
        int active_jobs
        double cpu_usage
    }

    SCHEDULED_JOBS {
        uuid id PK
        uuid queue_id FK
        varchar cron_expression
        jsonb payload_template
        timestamptz next_run_at
    }

    DEAD_LETTER_QUEUE {
        uuid id PK
        uuid job_id FK
        uuid queue_id FK
        text final_error
        jsonb payload_snapshot
        uuid replayed_by FK
    }
```

## Cascade rules summary

| Parent deleted | Effect on child |
|---|---|
| `organizations` | `projects` cascade-deleted |
| `projects` | `queues` cascade-deleted |
| `queues` | `jobs`, `retry_policies`, `scheduled_jobs` cascade-deleted |
| `jobs` | `job_executions`, `dead_letter_queue` entries cascade-deleted |
| `job_executions` | `job_logs` cascade-deleted |
| `workers` | `worker_heartbeats` cascade-deleted |
| `users` | organization ownership is `ON DELETE RESTRICT` (an org can't be orphaned); DLQ `replayed_by` is `SET NULL` (history is preserved even if the user is later deleted) |

Full column-level detail (indexes, constraints, normalization notes) is inline in [`V1__init_schema.sql`](../backend/src/main/resources/db/migration/V1__init_schema.sql).
