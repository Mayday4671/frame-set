CREATE TABLE IF NOT EXISTS tbl_studio_drive_authorization (
    setup_id CHAR(43) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    administrator VARCHAR(100) COLLATE utf8mb4_bin NOT NULL,
    phase VARCHAR(12) CHARACTER SET ascii NOT NULL,
    sealed_data TEXT NOT NULL,
    expires_at DATETIME(6) NOT NULL,
    PRIMARY KEY (setup_id),
    KEY idx_studio_drive_authorization_expiry (expires_at)
) ENGINE=InnoDB DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
