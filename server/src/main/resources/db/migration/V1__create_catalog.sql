CREATE TABLE category (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    slug VARCHAR(80) NOT NULL UNIQUE,
    name VARCHAR(100) NOT NULL,
    sort_order INT NOT NULL DEFAULT 0
) DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;

CREATE TABLE model_dict (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    slug VARCHAR(80) NOT NULL UNIQUE,
    name VARCHAR(100) NOT NULL
) DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;

CREATE TABLE tag (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    slug VARCHAR(80) NOT NULL UNIQUE,
    name VARCHAR(100) NOT NULL
) DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;

CREATE TABLE prompt_case (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    slug VARCHAR(120) NOT NULL UNIQUE,
    title VARCHAR(180) NOT NULL,
    category_id BIGINT NOT NULL,
    model_id BIGINT,
    source_name VARCHAR(180) NOT NULL,
    source_url VARCHAR(2048),
    author_name VARCHAR(180),
    original_prompt TEXT NOT NULL,
    original_language VARCHAR(35) NOT NULL,
    chinese_prompt TEXT,
    status VARCHAR(20) NOT NULL DEFAULT 'DRAFT',
    published_at DATETIME(6),
    popularity INT NOT NULL DEFAULT 0,
    demo BOOLEAN NOT NULL DEFAULT FALSE,
    CONSTRAINT fk_case_category FOREIGN KEY (category_id) REFERENCES category(id),
    CONSTRAINT fk_case_model FOREIGN KEY (model_id) REFERENCES model_dict(id),
    CONSTRAINT ck_case_published CHECK (status <> 'PUBLISHED' OR published_at IS NOT NULL),
    INDEX idx_case_latest (status, published_at, id),
    INDEX idx_case_popular (status, popularity, published_at, id),
    INDEX idx_case_category (category_id, status, published_at, id),
    INDEX idx_case_model (model_id, status, published_at, id)
) DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;

CREATE TABLE prompt_case_tag (
    case_id BIGINT NOT NULL,
    tag_id BIGINT NOT NULL,
    PRIMARY KEY (case_id, tag_id),
    CONSTRAINT fk_case_tag_case FOREIGN KEY (case_id) REFERENCES prompt_case(id) ON DELETE CASCADE,
    CONSTRAINT fk_case_tag_tag FOREIGN KEY (tag_id) REFERENCES tag(id)
) DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;

CREATE TABLE prompt_media (
    case_id BIGINT NOT NULL,
    position INT NOT NULL,
    storage_key VARCHAR(500) NOT NULL,
    mime_type VARCHAR(50) NOT NULL,
    width INT NOT NULL,
    height INT NOT NULL,
    alt_text VARCHAR(180) NOT NULL,
    original_prompt TEXT,
    original_language VARCHAR(35),
    chinese_prompt TEXT,
    PRIMARY KEY (case_id, position),
    CONSTRAINT fk_media_case FOREIGN KEY (case_id) REFERENCES prompt_case(id) ON DELETE CASCADE,
    CONSTRAINT ck_media_dimensions CHECK (position > 0 AND width > 0 AND height > 0),
    CONSTRAINT ck_media_prompt CHECK (
        (original_prompt IS NULL AND original_language IS NULL AND chinese_prompt IS NULL)
        OR (original_prompt IS NOT NULL AND original_language IS NOT NULL)
    )
) DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
