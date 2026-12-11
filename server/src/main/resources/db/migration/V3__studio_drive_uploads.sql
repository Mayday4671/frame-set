CREATE TABLE IF NOT EXISTS tbl_studio_drive_upload (
    case_id BIGINT NOT NULL,
    folder_id VARCHAR(128) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    storage_key VARCHAR(500) NOT NULL,
    mime_type VARCHAR(50) NOT NULL,
    file_name VARCHAR(200) NOT NULL,
    drive_file_id VARCHAR(128) CHARACTER SET ascii COLLATE ascii_bin NULL,
    state VARCHAR(16) CHARACTER SET ascii NOT NULL DEFAULT 'pending',
    attempts INT NOT NULL DEFAULT 0,
    try_after DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    lease_token CHAR(36) CHARACTER SET ascii NULL,
    lease_until DATETIME(6) NULL,
    error_message VARCHAR(200) NULL,
    PRIMARY KEY (case_id),
    KEY idx_studio_drive_queue (folder_id, state, try_after, case_id),
    CONSTRAINT fk_studio_drive_case FOREIGN KEY (case_id) REFERENCES tbl_case_item(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
