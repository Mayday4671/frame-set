CREATE TABLE system_setting (
    setting_key VARCHAR(80) CHARACTER SET ascii NOT NULL PRIMARY KEY,
    setting_group VARCHAR(40) CHARACTER SET ascii NOT NULL,
    value_type VARCHAR(16) CHARACTER SET ascii NOT NULL,
    setting_value TEXT NOT NULL,
    updated_by VARCHAR(48),
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    KEY idx_system_setting_group (setting_group)
) DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
