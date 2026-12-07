ALTER TABLE prompt_case
    ADD COLUMN prompt_only BOOLEAN NOT NULL DEFAULT FALSE,
    ADD INDEX idx_case_prompt_browse (prompt_only, status, published_at, id);
