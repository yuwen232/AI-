ALTER TABLE aigc_generation_jobs
    ADD COLUMN prompt jsonb NOT NULL DEFAULT '{}'::jsonb
        CHECK (jsonb_typeof(prompt) = 'object'),
    ADD COLUMN provider text NOT NULL DEFAULT 'mock'
        CHECK (provider IN ('mock', 'seedance')),
    ADD COLUMN provider_request_id text,
    ADD COLUMN total_tokens bigint CHECK (total_tokens >= 0);

ALTER TABLE aigc_generation_jobs
    ALTER COLUMN prompt DROP DEFAULT;
