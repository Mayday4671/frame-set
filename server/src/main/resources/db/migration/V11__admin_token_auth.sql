CREATE TABLE admin_auth_key (
    id TINYINT PRIMARY KEY CHECK (id = 1),
    signing_key BINARY(32) NOT NULL,
    refresh_key BINARY(32) NOT NULL
);

INSERT INTO admin_auth_key (id, signing_key, refresh_key) VALUES (1, RANDOM_BYTES(32), RANDOM_BYTES(32));

CREATE TABLE admin_auth_grant (
    id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin PRIMARY KEY,
    username VARCHAR(48) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    generation BIGINT NOT NULL,
    previous_valid_until BIGINT NOT NULL,
    expires_at BIGINT NOT NULL,
    INDEX idx_admin_grant_expiry (expires_at),
    CONSTRAINT fk_admin_grant_user FOREIGN KEY (username) REFERENCES admin_user(username) ON DELETE CASCADE
) DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
