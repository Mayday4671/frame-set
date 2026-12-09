-- =============================================================================
-- 独立幂等刷表名脚本：将历史 22 张业务表批量规范重命名为 tbl_<域>_<实体>
-- 适用场景：
--   1. 若通过 Spring Boot 启动应用，Flyway 会自动执行 V23__standardize_table_names.sql，无需手动跑此脚本；
--   2. 若需在脱离 Flyway 的存量 MariaDB/MySQL 库上手工刷表名，可直接执行本脚本（可重复执行，已改名表自动跳过）。
-- =============================================================================

DELIMITER $$

DROP PROCEDURE IF EXISTS sp_rename_table_if_needed$$
CREATE PROCEDURE sp_rename_table_if_needed(IN old_name VARCHAR(128), IN new_name VARCHAR(128))
BEGIN
    DECLARE old_exists INT DEFAULT 0;
    DECLARE new_exists INT DEFAULT 0;

    SELECT COUNT(*) INTO old_exists
    FROM information_schema.tables
    WHERE table_schema = DATABASE() AND table_name = old_name;

    SELECT COUNT(*) INTO new_exists
    FROM information_schema.tables
    WHERE table_schema = DATABASE() AND table_name = new_name;

    IF old_exists = 1 AND new_exists = 0 THEN
        SET @sql = CONCAT('RENAME TABLE `', old_name, '` TO `', new_name, '`');
        PREPARE stmt FROM @sql;
        EXECUTE stmt;
        DEALLOCATE PREPARE stmt;
    END IF;
END$$

DELIMITER ;

-- 系统域 tbl_sys_*
CALL sp_rename_table_if_needed('system_setting', 'tbl_sys_config');
CALL sp_rename_table_if_needed('admin_user', 'tbl_sys_admin');
CALL sp_rename_table_if_needed('admin_auth_key', 'tbl_sys_auth_key');
CALL sp_rename_table_if_needed('admin_auth_grant', 'tbl_sys_auth_grant');

-- 字典域 tbl_dict_*
CALL sp_rename_table_if_needed('category', 'tbl_dict_category');
CALL sp_rename_table_if_needed('model_dict', 'tbl_dict_model');
CALL sp_rename_table_if_needed('tag', 'tbl_dict_tag');
CALL sp_rename_table_if_needed('source_dict', 'tbl_dict_source');

-- 案例域 tbl_case_*
CALL sp_rename_table_if_needed('prompt_case', 'tbl_case_item');
CALL sp_rename_table_if_needed('prompt_case_tag', 'tbl_case_tag');
CALL sp_rename_table_if_needed('prompt_media', 'tbl_case_media');
CALL sp_rename_table_if_needed('import_batch', 'tbl_case_import');
CALL sp_rename_table_if_needed('review_record', 'tbl_case_review');
CALL sp_rename_table_if_needed('feedback', 'tbl_case_feedback');

-- 参考域 tbl_ref_*
CALL sp_rename_table_if_needed('reference_item', 'tbl_ref_item');
CALL sp_rename_table_if_needed('reference_image', 'tbl_ref_image');
CALL sp_rename_table_if_needed('reference_facet', 'tbl_ref_facet');
CALL sp_rename_table_if_needed('reference_item_facet', 'tbl_ref_item_facet');

-- 用户域 tbl_user_*
CALL sp_rename_table_if_needed('site_user', 'tbl_user_account');
CALL sp_rename_table_if_needed('site_user_favorite', 'tbl_user_case_fav');
CALL sp_rename_table_if_needed('site_user_reference_favorite', 'tbl_user_ref_fav');
CALL sp_rename_table_if_needed('site_user_character_recipe', 'tbl_user_recipe');

DROP PROCEDURE IF EXISTS sp_rename_table_if_needed;
