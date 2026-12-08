CREATE TABLE site_user_reference_favorite (
    user_id BIGINT NOT NULL,
    reference_item_id BIGINT NOT NULL,
    image_url VARCHAR(2048),
    saved_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (user_id, reference_item_id),
    CONSTRAINT fk_ref_fav_user FOREIGN KEY (user_id) REFERENCES site_user(id) ON DELETE CASCADE,
    CONSTRAINT fk_ref_fav_item FOREIGN KEY (reference_item_id) REFERENCES reference_item(id) ON DELETE CASCADE,
    INDEX idx_ref_fav_saved (user_id, saved_at, reference_item_id)
) DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;

CREATE TABLE site_user_character_recipe (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    user_id BIGINT NOT NULL,
    name VARCHAR(120) NOT NULL,
    portrait_item_id BIGINT,
    portrait_image_url VARCHAR(2048),
    costume_item_id BIGINT,
    costume_image_url VARCHAR(2048),
    pose_item_id BIGINT,
    pose_image_url VARCHAR(2048),
    style_key VARCHAR(32) CHARACTER SET ascii NOT NULL DEFAULT 'realistic',
    custom_prompt TEXT,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    CONSTRAINT fk_recipe_user FOREIGN KEY (user_id) REFERENCES site_user(id) ON DELETE CASCADE,
    CONSTRAINT fk_recipe_portrait FOREIGN KEY (portrait_item_id) REFERENCES reference_item(id) ON DELETE SET NULL,
    CONSTRAINT fk_recipe_costume FOREIGN KEY (costume_item_id) REFERENCES reference_item(id) ON DELETE SET NULL,
    CONSTRAINT fk_recipe_pose FOREIGN KEY (pose_item_id) REFERENCES reference_item(id) ON DELETE SET NULL,
    INDEX idx_recipe_user_updated (user_id, updated_at, id)
) DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
