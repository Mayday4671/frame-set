ALTER TABLE prompt_media
    MODIFY storage_key VARCHAR(500) NULL,
    MODIFY mime_type VARCHAR(50) NULL,
    ADD COLUMN remote_url VARCHAR(2048),
    ADD CONSTRAINT ck_media_location CHECK (
        (storage_key IS NOT NULL AND mime_type IS NOT NULL AND remote_url IS NULL)
        OR (storage_key IS NULL AND mime_type IS NULL AND remote_url IS NOT NULL)
    );
