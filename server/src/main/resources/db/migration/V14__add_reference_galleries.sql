CREATE TABLE reference_item (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    library VARCHAR(12) CHARACTER SET ascii NOT NULL,
    source_key VARCHAR(80) CHARACTER SET ascii NOT NULL,
    external_id VARCHAR(180) COLLATE utf8mb4_bin NOT NULL,
    title VARCHAR(180) NOT NULL,
    description VARCHAR(1200),
    prompt TEXT,
    source_name VARCHAR(180) NOT NULL,
    source_url VARCHAR(2048) NOT NULL,
    author VARCHAR(180),
    license VARCHAR(180),
    content_sensitive BOOLEAN NOT NULL DEFAULT FALSE,
    popularity_rank INT,
    published BOOLEAN NOT NULL DEFAULT FALSE,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    UNIQUE KEY uk_reference_identity (library, source_key, external_id),
    KEY idx_reference_browse (library, published, content_sensitive, id),
    KEY idx_reference_rank (library, published, popularity_rank, id),
    CONSTRAINT chk_reference_library CHECK (library IN ('pose', 'costume', 'portrait'))
) DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;

CREATE TABLE reference_image (
    item_id BIGINT NOT NULL,
    position INT NOT NULL,
    url VARCHAR(2048) NOT NULL,
    thumbnail_url VARCHAR(2048),
    variant VARCHAR(12) CHARACTER SET ascii NOT NULL,
    camera_view VARCHAR(24) CHARACTER SET ascii,
    alt VARCHAR(180),
    width INT,
    height INT,
    PRIMARY KEY (item_id, position),
    KEY idx_reference_image_variant (item_id, variant, camera_view),
    CONSTRAINT fk_reference_image_item FOREIGN KEY (item_id) REFERENCES reference_item(id) ON DELETE CASCADE
) DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;

CREATE TABLE reference_facet (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    library VARCHAR(12) CHARACTER SET ascii NOT NULL,
    group_key VARCHAR(32) CHARACTER SET ascii NOT NULL,
    value_key VARCHAR(80) CHARACTER SET ascii NOT NULL,
    label VARCHAR(100) NOT NULL,
    UNIQUE KEY uk_reference_facet (library, group_key, value_key)
) DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;

CREATE TABLE reference_item_facet (
    item_id BIGINT NOT NULL,
    facet_id BIGINT NOT NULL,
    PRIMARY KEY (item_id, facet_id),
    KEY idx_reference_facet_item (facet_id, item_id),
    CONSTRAINT fk_reference_item_facet_item FOREIGN KEY (item_id) REFERENCES reference_item(id) ON DELETE CASCADE,
    CONSTRAINT fk_reference_item_facet_value FOREIGN KEY (facet_id) REFERENCES reference_facet(id)
) DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
