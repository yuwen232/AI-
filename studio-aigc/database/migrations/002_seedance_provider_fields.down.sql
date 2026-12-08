ALTER TABLE aigc_generation_jobs
    DROP COLUMN total_tokens,
    DROP COLUMN provider_request_id,
    DROP COLUMN provider,
    DROP COLUMN prompt;
