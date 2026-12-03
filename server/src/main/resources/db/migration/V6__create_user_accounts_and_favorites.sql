CREATE TABLE site_user (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    email VARCHAR(254) NOT NULL UNIQUE,
    password_hash VARCHAR(100),
    google_subject VARCHAR(255) COLLATE utf8mb4_bin UNIQUE,
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    session_version INT NOT NULL DEFAULT 0,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    CONSTRAINT ck_site_user_credentials CHECK (password_hash IS NOT NULL OR google_subject IS NOT NULL)
) DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;

CREATE TABLE site_user_favorite (
    user_id BIGINT NOT NULL,
    case_id BIGINT NOT NULL,
    saved_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (user_id, case_id),
    CONSTRAINT fk_favorite_user FOREIGN KEY (user_id) REFERENCES site_user(id) ON DELETE CASCADE,
    CONSTRAINT fk_favorite_case FOREIGN KEY (case_id) REFERENCES prompt_case(id) ON DELETE CASCADE,
    INDEX idx_favorite_saved (user_id, saved_at, case_id)
) DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
