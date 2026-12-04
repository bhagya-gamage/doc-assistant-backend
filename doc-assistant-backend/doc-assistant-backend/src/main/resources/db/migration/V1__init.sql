CREATE EXTENSION IF NOT EXISTS vector;

-- ---------- users & workspaces ----------
CREATE TABLE app_users (
    id            UUID PRIMARY KEY,
    email         VARCHAR(255) NOT NULL UNIQUE,
    password_hash VARCHAR(255) NOT NULL,
    display_name  VARCHAR(100) NOT NULL,
    created_at    TIMESTAMPTZ  NOT NULL
);

CREATE TABLE workspaces (
    id         UUID PRIMARY KEY,
    name       VARCHAR(120) NOT NULL,
    owner_id   UUID         NOT NULL REFERENCES app_users(id) ON DELETE CASCADE,
    created_at TIMESTAMPTZ  NOT NULL
);

CREATE TABLE workspace_members (
    workspace_id UUID        NOT NULL REFERENCES workspaces(id) ON DELETE CASCADE,
    user_id      UUID        NOT NULL REFERENCES app_users(id) ON DELETE CASCADE,
    role         VARCHAR(20) NOT NULL,           -- OWNER | EDITOR | VIEWER
    created_at   TIMESTAMPTZ NOT NULL,
    PRIMARY KEY (workspace_id, user_id)
);
CREATE INDEX idx_members_user ON workspace_members(user_id);

-- ---------- documents & chunks ----------
CREATE TABLE documents (
    id            UUID PRIMARY KEY,
    workspace_id  UUID         NOT NULL REFERENCES workspaces(id) ON DELETE CASCADE,
    uploaded_by   UUID         NOT NULL REFERENCES app_users(id),
    file_name     VARCHAR(255) NOT NULL,
    storage_path  VARCHAR(500) NOT NULL,
    size_bytes    BIGINT       NOT NULL,
    page_count    INT,
    chunk_count   INT,
    status        VARCHAR(20)  NOT NULL,         -- QUEUED | PARSING | CHUNKING | EMBEDDING | READY | FAILED
    progress      INT          NOT NULL DEFAULT 0,
    error_message VARCHAR(1000),
    created_at    TIMESTAMPTZ  NOT NULL
);
CREATE INDEX idx_documents_workspace ON documents(workspace_id);

-- 1536 dims = text-embedding-3-small. Change this if you switch embedding models.
-- workspace_id is denormalised so retrieval can filter on it without a join.
CREATE TABLE document_chunks (
    id           UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    document_id  UUID NOT NULL REFERENCES documents(id) ON DELETE CASCADE,
    workspace_id UUID NOT NULL REFERENCES workspaces(id) ON DELETE CASCADE,
    chunk_index  INT  NOT NULL,
    page_number  INT  NOT NULL,
    content      TEXT NOT NULL,
    embedding    vector(1536) NOT NULL,
    tsv          tsvector GENERATED ALWAYS AS (to_tsvector('english', content)) STORED
);
CREATE INDEX idx_chunks_document  ON document_chunks(document_id);
CREATE INDEX idx_chunks_workspace ON document_chunks(workspace_id);
CREATE INDEX idx_chunks_embedding ON document_chunks USING hnsw (embedding vector_cosine_ops);
CREATE INDEX idx_chunks_tsv       ON document_chunks USING gin (tsv);

-- ---------- ingestion job queue ----------
CREATE TABLE ingestion_jobs (
    id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    document_id UUID        NOT NULL REFERENCES documents(id) ON DELETE CASCADE,
    state       VARCHAR(20) NOT NULL DEFAULT 'PENDING',   -- PENDING | RUNNING | DONE | FAILED
    attempts    INT         NOT NULL DEFAULT 0,
    run_after   TIMESTAMPTZ NOT NULL DEFAULT now(),
    locked_by   VARCHAR(100),
    locked_at   TIMESTAMPTZ,
    last_error  VARCHAR(1000),
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_jobs_poll ON ingestion_jobs(state, run_after);

-- ---------- chat ----------
CREATE TABLE chat_sessions (
    id           UUID PRIMARY KEY,
    workspace_id UUID         NOT NULL REFERENCES workspaces(id) ON DELETE CASCADE,
    user_id      UUID         NOT NULL REFERENCES app_users(id) ON DELETE CASCADE,
    title        VARCHAR(200) NOT NULL,
    created_at   TIMESTAMPTZ  NOT NULL
);
CREATE INDEX idx_sessions_user_ws ON chat_sessions(user_id, workspace_id);

CREATE TABLE chat_messages (
    id               UUID PRIMARY KEY,
    session_id       UUID        NOT NULL REFERENCES chat_sessions(id) ON DELETE CASCADE,
    role             VARCHAR(20) NOT NULL,
    content          TEXT        NOT NULL,
    sources_json     TEXT,
    rewritten_query  VARCHAR(1000),
    feedback         INT,                 -- 1 = thumbs up, -1 = thumbs down, NULL = none
    feedback_comment VARCHAR(1000),
    created_at       TIMESTAMPTZ NOT NULL
);
CREATE INDEX idx_messages_session ON chat_messages(session_id, created_at);

-- ---------- evaluation ----------
CREATE TABLE eval_cases (
    id                   UUID PRIMARY KEY,
    workspace_id         UUID NOT NULL REFERENCES workspaces(id) ON DELETE CASCADE,
    question             TEXT NOT NULL,
    expected_answer      TEXT,
    expected_document_id UUID REFERENCES documents(id) ON DELETE SET NULL,
    expected_page        INT,
    created_by           UUID NOT NULL,
    created_at           TIMESTAMPTZ NOT NULL
);
CREATE INDEX idx_eval_cases_ws ON eval_cases(workspace_id);

CREATE TABLE eval_runs (
    id              UUID PRIMARY KEY,
    workspace_id    UUID         NOT NULL REFERENCES workspaces(id) ON DELETE CASCADE,
    name            VARCHAR(200) NOT NULL,
    pipelines       VARCHAR(500) NOT NULL,      -- comma separated, e.g. vector,hybrid,hybrid+rerank
    top_k           INT          NOT NULL,
    judge           BOOLEAN      NOT NULL,
    status          VARCHAR(20)  NOT NULL,      -- RUNNING | DONE | FAILED
    total_items     INT          NOT NULL,
    completed_items INT          NOT NULL DEFAULT 0,
    error_message   VARCHAR(1000),
    created_by      UUID         NOT NULL,
    created_at      TIMESTAMPTZ  NOT NULL,
    finished_at     TIMESTAMPTZ
);
CREATE INDEX idx_eval_runs_ws ON eval_runs(workspace_id, created_at DESC);

CREATE TABLE eval_results (
    id             UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    run_id         UUID NOT NULL REFERENCES eval_runs(id) ON DELETE CASCADE,
    case_id        UUID,
    pipeline       VARCHAR(40) NOT NULL,
    question       TEXT NOT NULL,
    recall         DOUBLE PRECISION,
    mrr            DOUBLE PRECISION,
    faithfulness   DOUBLE PRECISION,
    relevance      DOUBLE PRECISION,
    latency_ms     BIGINT NOT NULL,
    retrieved_json TEXT,
    answer         TEXT,
    created_at     TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_eval_results_run ON eval_results(run_id);
