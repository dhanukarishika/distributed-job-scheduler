-- =========================================================================
-- Distributed Job Scheduler - Initial Schema
-- Design notes are in docs/design-decisions.md; this file is the source
-- of truth for structure, constraints, and indexes.
-- =========================================================================

CREATE EXTENSION IF NOT EXISTS "uuid-ossp";

-- =========================================================================
-- USERS
-- PK: id (UUID). Unique constraint on email (login identity).
-- Password stored as BCrypt hash only - never plaintext.
-- =========================================================================
CREATE TABLE users (
    id              UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    email           VARCHAR(255) NOT NULL UNIQUE,
    password_hash   VARCHAR(255) NOT NULL,
    full_name       VARCHAR(255) NOT NULL,
    role            VARCHAR(50)  NOT NULL DEFAULT 'MEMBER', -- ADMIN, MEMBER, VIEWER (RBAC bonus)
    is_active       BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at      TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX idx_users_email ON users(email);

-- =========================================================================
-- ORGANIZATIONS
-- Top-level tenant boundary. Everything else cascades from here.
-- =========================================================================
CREATE TABLE organizations (
    id          UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    name        VARCHAR(255) NOT NULL,
    slug        VARCHAR(100) NOT NULL UNIQUE,
    owner_id    UUID NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_organizations_owner ON organizations(owner_id);

-- Many-to-many membership between users and organizations (RBAC bonus)
CREATE TABLE organization_members (
    organization_id UUID NOT NULL REFERENCES organizations(id) ON DELETE CASCADE,
    user_id         UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    role            VARCHAR(50) NOT NULL DEFAULT 'MEMBER',
    joined_at       TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (organization_id, user_id)
);

-- =========================================================================
-- PROJECTS
-- Scoped under an organization. Deleting an org cascades to its projects
-- (business rule: a project cannot outlive its org).
-- =========================================================================
CREATE TABLE projects (
    id              UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    organization_id UUID NOT NULL REFERENCES organizations(id) ON DELETE CASCADE,
    name            VARCHAR(255) NOT NULL,
    description     TEXT,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_project_name_per_org UNIQUE (organization_id, name)
);
CREATE INDEX idx_projects_org ON projects(organization_id);

-- =========================================================================
-- QUEUES
-- Deleting a project cascades to its queues. Concurrency limit + priority
-- + pause flag are read on every claim attempt, so they're indexed together
-- with status for the claim query's covering scan.
-- =========================================================================
CREATE TABLE queues (
    id                  UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    project_id          UUID NOT NULL REFERENCES projects(id) ON DELETE CASCADE,
    name                VARCHAR(255) NOT NULL,
    is_paused           BOOLEAN NOT NULL DEFAULT FALSE,
    max_concurrency     INT NOT NULL DEFAULT 10 CHECK (max_concurrency > 0),
    default_priority    INT NOT NULL DEFAULT 0,
    created_at          TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at          TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_queue_name_per_project UNIQUE (project_id, name)
);
CREATE INDEX idx_queues_project ON queues(project_id);

-- =========================================================================
-- RETRY_POLICIES
-- Reusable retry configs, referenced by queues (default) or overridden
-- per-job. Strategy is an enum-like check constraint, not a free string,
-- to keep the Strategy-pattern factory exhaustive and safe.
-- =========================================================================
CREATE TABLE retry_policies (
    id                  UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    queue_id            UUID REFERENCES queues(id) ON DELETE CASCADE,
    name                VARCHAR(100) NOT NULL,
    strategy            VARCHAR(30) NOT NULL CHECK (strategy IN ('FIXED_DELAY','LINEAR_BACKOFF','EXPONENTIAL_BACKOFF')),
    max_attempts        INT NOT NULL DEFAULT 3 CHECK (max_attempts >= 0),
    base_delay_seconds  INT NOT NULL DEFAULT 30 CHECK (base_delay_seconds >= 0),
    max_delay_seconds   INT NOT NULL DEFAULT 3600,
    created_at          TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_retry_policies_queue ON retry_policies(queue_id);

-- =========================================================================
-- JOBS
-- The hottest table in the system. status + queue_id + scheduled_at is
-- the exact predicate the claim query filters on, so it gets a partial
-- composite index scoped to claimable rows only (keeps the index small
-- and the claim query's plan a fast index scan even at millions of rows).
--
-- version column backs optimistic locking (@Version in JPA) for general
-- updates; the claim path itself uses SELECT...FOR UPDATE SKIP LOCKED
-- (see JobRepository) rather than optimistic locking, since claiming is
-- a high-contention write path where retrying on version conflicts would
-- thrash under load.
-- =========================================================================
CREATE TABLE jobs (
    id                  UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    queue_id            UUID NOT NULL REFERENCES queues(id) ON DELETE CASCADE,
    job_type            VARCHAR(30) NOT NULL CHECK (job_type IN ('IMMEDIATE','DELAYED','SCHEDULED','RECURRING','BATCH')),
    status              VARCHAR(30) NOT NULL DEFAULT 'QUEUED'
                          CHECK (status IN ('QUEUED','SCHEDULED','CLAIMED','RUNNING','COMPLETED','FAILED','RETRYING','DEAD_LETTERED','CANCELLED')),
    priority            INT NOT NULL DEFAULT 0,
    payload             JSONB NOT NULL DEFAULT '{}'::jsonb,
    idempotency_key     VARCHAR(255),
    cron_expression     VARCHAR(100),                 -- for RECURRING jobs
    batch_id            UUID,                          -- groups BATCH jobs
    retry_policy_id     UUID REFERENCES retry_policies(id) ON DELETE SET NULL,
    attempt_count       INT NOT NULL DEFAULT 0,
    max_attempts        INT NOT NULL DEFAULT 3,
    scheduled_at        TIMESTAMPTZ NOT NULL DEFAULT now(),
    claimed_at          TIMESTAMPTZ,
    started_at          TIMESTAMPTZ,
    completed_at        TIMESTAMPTZ,
    worker_id           UUID,
    version             BIGINT NOT NULL DEFAULT 0,      -- optimistic lock for non-claim updates
    created_at          TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at          TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_job_idempotency UNIQUE (queue_id, idempotency_key)
);

-- Partial composite index: this is THE index the claim query hits.
-- Only indexes rows that are actually claimable, so it stays compact
-- even as COMPLETED/DEAD_LETTERED rows accumulate into the millions.
CREATE INDEX idx_jobs_claimable ON jobs (queue_id, priority DESC, scheduled_at)
    WHERE status = 'QUEUED';

CREATE INDEX idx_jobs_status ON jobs(status);
CREATE INDEX idx_jobs_worker ON jobs(worker_id) WHERE worker_id IS NOT NULL;
CREATE INDEX idx_jobs_batch ON jobs(batch_id) WHERE batch_id IS NOT NULL;
CREATE INDEX idx_jobs_scheduled_at ON jobs(scheduled_at) WHERE status IN ('QUEUED','SCHEDULED');
CREATE INDEX idx_jobs_payload_gin ON jobs USING GIN (payload);

-- =========================================================================
-- JOB_EXECUTIONS
-- One row per attempt, append-only audit trail. Never updated after
-- insert except to close out duration/outcome - this is what "retry
-- history" in the dashboard reads from.
-- =========================================================================
CREATE TABLE job_executions (
    id              UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    job_id          UUID NOT NULL REFERENCES jobs(id) ON DELETE CASCADE,
    worker_id       UUID,
    attempt_number  INT NOT NULL,
    status          VARCHAR(30) NOT NULL CHECK (status IN ('RUNNING','SUCCEEDED','FAILED','TIMED_OUT')),
    error_message   TEXT,
    error_stacktrace TEXT,
    started_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    finished_at     TIMESTAMPTZ,
    duration_ms     BIGINT,
    CONSTRAINT uq_job_attempt UNIQUE (job_id, attempt_number)
);
CREATE INDEX idx_job_executions_job ON job_executions(job_id);
CREATE INDEX idx_job_executions_worker ON job_executions(worker_id);

-- =========================================================================
-- WORKERS
-- Registered worker processes. last_heartbeat_at is denormalized here
-- (in addition to the full history in worker_heartbeats) so "is worker
-- alive" checks are a single indexed lookup, not a join+aggregate.
-- =========================================================================
CREATE TABLE workers (
    id                  UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    name                VARCHAR(255) NOT NULL,
    hostname            VARCHAR(255),
    status              VARCHAR(30) NOT NULL DEFAULT 'ONLINE' CHECK (status IN ('ONLINE','OFFLINE','DRAINING')),
    concurrency         INT NOT NULL DEFAULT 5,
    last_heartbeat_at   TIMESTAMPTZ,
    registered_at       TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_worker_name UNIQUE (name)
);
CREATE INDEX idx_workers_status ON workers(status);
CREATE INDEX idx_workers_heartbeat ON workers(last_heartbeat_at);

-- =========================================================================
-- WORKER_HEARTBEATS
-- Full time-series history for observability/graphs. High insert volume,
-- append-only, no FKs to jobs. Old rows are prunable by created_at
-- (see docs/scaling-strategy.md for the retention job).
-- =========================================================================
CREATE TABLE worker_heartbeats (
    id              BIGSERIAL PRIMARY KEY,
    worker_id       UUID NOT NULL REFERENCES workers(id) ON DELETE CASCADE,
    active_jobs     INT NOT NULL DEFAULT 0,
    cpu_usage       DOUBLE PRECISION,
    memory_usage_mb DOUBLE PRECISION,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_heartbeats_worker_time ON worker_heartbeats(worker_id, created_at DESC);

-- =========================================================================
-- JOB_LOGS
-- Structured execution log lines, separate from job_executions so a
-- single execution can emit many log lines without bloating that table.
-- =========================================================================
CREATE TABLE job_logs (
    id              BIGSERIAL PRIMARY KEY,
    job_execution_id UUID NOT NULL REFERENCES job_executions(id) ON DELETE CASCADE,
    level           VARCHAR(10) NOT NULL DEFAULT 'INFO' CHECK (level IN ('DEBUG','INFO','WARN','ERROR')),
    message         TEXT NOT NULL,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_job_logs_execution ON job_logs(job_execution_id, created_at);

-- =========================================================================
-- SCHEDULED_JOBS
-- Definitions for cron/delayed jobs that the Scheduler component expands
-- into concrete `jobs` rows when due. Kept separate from `jobs` so a
-- recurring definition isn't confused with any single occurrence of it.
-- =========================================================================
CREATE TABLE scheduled_jobs (
    id                  UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    queue_id            UUID NOT NULL REFERENCES queues(id) ON DELETE CASCADE,
    name                VARCHAR(255) NOT NULL,
    cron_expression     VARCHAR(100) NOT NULL,
    payload_template    JSONB NOT NULL DEFAULT '{}'::jsonb,
    is_active           BOOLEAN NOT NULL DEFAULT TRUE,
    next_run_at         TIMESTAMPTZ NOT NULL,
    last_run_at         TIMESTAMPTZ,
    created_at          TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_scheduled_jobs_due ON scheduled_jobs(next_run_at) WHERE is_active = TRUE;

-- =========================================================================
-- DEAD_LETTER_QUEUE
-- Terminal resting place for jobs that exhausted retries. Kept as its
-- own table (not just a job status) so DLQ listing/replay never has to
-- scan the hot `jobs` table, and so the original job row's history is
-- preserved immutably alongside the DLQ entry.
-- =========================================================================
CREATE TABLE dead_letter_queue (
    id              UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    job_id          UUID NOT NULL REFERENCES jobs(id) ON DELETE CASCADE,
    queue_id        UUID NOT NULL REFERENCES queues(id) ON DELETE CASCADE,
    final_error     TEXT,
    attempt_count   INT NOT NULL,
    payload_snapshot JSONB NOT NULL,
    moved_at        TIMESTAMPTZ NOT NULL DEFAULT now(),
    replayed_at     TIMESTAMPTZ,
    replayed_by     UUID REFERENCES users(id) ON DELETE SET NULL
);
CREATE INDEX idx_dlq_queue ON dead_letter_queue(queue_id);
CREATE INDEX idx_dlq_moved_at ON dead_letter_queue(moved_at DESC);

-- =========================================================================
-- Trigger: keep updated_at current on the mutable tables.
-- =========================================================================
CREATE OR REPLACE FUNCTION set_updated_at() RETURNS TRIGGER AS $$
BEGIN
    NEW.updated_at = now();
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_users_updated_at BEFORE UPDATE ON users FOR EACH ROW EXECUTE FUNCTION set_updated_at();
CREATE TRIGGER trg_orgs_updated_at BEFORE UPDATE ON organizations FOR EACH ROW EXECUTE FUNCTION set_updated_at();
CREATE TRIGGER trg_projects_updated_at BEFORE UPDATE ON projects FOR EACH ROW EXECUTE FUNCTION set_updated_at();
CREATE TRIGGER trg_queues_updated_at BEFORE UPDATE ON queues FOR EACH ROW EXECUTE FUNCTION set_updated_at();
CREATE TRIGGER trg_jobs_updated_at BEFORE UPDATE ON jobs FOR EACH ROW EXECUTE FUNCTION set_updated_at();
