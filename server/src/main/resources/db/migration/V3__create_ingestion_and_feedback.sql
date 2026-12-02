CREATE TABLE import_batch (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    fingerprint CHAR(64) CHARACTER SET ascii NOT NULL UNIQUE,
    source_key VARCHAR(80) CHARACTER SET ascii NOT NULL,
    source_name VARCHAR(180) NOT NULL,
    total_cases INT NOT NULL,
    imported_cases INT NOT NULL DEFAULT 0,
    complete BOOLEAN NOT NULL DEFAULT FALSE,
    created_by VARCHAR(48) NOT NULL,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6)
) DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;

ALTER TABLE prompt_case
    ADD COLUMN source_key VARCHAR(80) CHARACTER SET ascii,
    ADD COLUMN external_id VARCHAR(150) COLLATE utf8mb4_bin,
    ADD COLUMN rights_license VARCHAR(150),
    ADD COLUMN rights_evidence_url VARCHAR(2048),
    ADD COLUMN import_batch_id BIGINT,
    ADD UNIQUE KEY uk_case_external (source_key, external_id),
    ADD CONSTRAINT fk_case_batch FOREIGN KEY (import_batch_id) REFERENCES import_batch(id);

CREATE TABLE review_record (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    case_id BIGINT NOT NULL,
    action VARCHAR(20) NOT NULL,
    note VARCHAR(1000),
    reviewed_by VARCHAR(48) NOT NULL,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    FOREIGN KEY (case_id) REFERENCES prompt_case(id) ON DELETE CASCADE
) DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;

CREATE TABLE feedback (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    case_id BIGINT NOT NULL,
    kind VARCHAR(20) NOT NULL,
    message VARCHAR(1200) NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'OPEN',
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    resolved_by VARCHAR(48),
    resolved_at DATETIME(6),
    FOREIGN KEY (case_id) REFERENCES prompt_case(id),
    INDEX idx_feedback_status (status, id)
) DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;

INSERT INTO category (slug, name, sort_order) VALUES
    ('portrait', '人像摄影', 1), ('illustration', '动漫插画', 2),
    ('landscape', '风景', 3), ('product', '产品设计', 4),
    ('architecture', '建筑空间', 5), ('concept', '概念艺术', 6)
ON DUPLICATE KEY UPDATE id = id;
