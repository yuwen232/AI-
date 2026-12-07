CREATE TABLE aigc_generation_jobs (
    id uuid PRIMARY KEY,
    status text NOT NULL CHECK (status IN (
        'queued', 'scripting', 'storyboarding', 'rendering', 'ready', 'cancelled', 'failed'
    )),
    services jsonb NOT NULL CHECK (jsonb_typeof(services) = 'array'),
    platforms jsonb NOT NULL CHECK (jsonb_typeof(platforms) = 'array'),
    style text NOT NULL,
    topic varchar(120) NOT NULL DEFAULT '',
    asset_count smallint NOT NULL DEFAULT 0 CHECK (asset_count BETWEEN 0 AND 10),
    provider_job_id text,
    output_url text,
    error_code text,
    error_message text,
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now()
);

CREATE INDEX aigc_generation_jobs_status_created_idx
    ON aigc_generation_jobs (status, created_at DESC);

CREATE TABLE aigc_idempotency_keys (
    idempotency_key varchar(128) PRIMARY KEY,
    request_hash char(64) NOT NULL,
    job_id uuid NOT NULL REFERENCES aigc_generation_jobs(id) ON DELETE CASCADE,
    created_at timestamptz NOT NULL DEFAULT now()
);

CREATE INDEX aigc_idempotency_keys_job_idx ON aigc_idempotency_keys (job_id);
