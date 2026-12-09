-- =============================================================================
-- V23: 统一规范全库 22 张业务表命名为 tbl_<域>_<实体>（不超过 3 个下划线）
-- 说明：MariaDB 单条 RENAME TABLE 为原子元数据操作，自动保留全部数据、索引与外键约束；
--       SPRING_SESSION / SPRING_SESSION_ATTRIBUTES 为 Spring Session 框架表，保持默认不变。
-- =============================================================================

RENAME TABLE
    -- 系统域 tbl_sys_*
    system_setting TO tbl_sys_config,
    admin_user TO tbl_sys_admin,
    admin_auth_key TO tbl_sys_auth_key,
    admin_auth_grant TO tbl_sys_auth_grant,

    -- 字典域 tbl_dict_*
    category TO tbl_dict_category,
    model_dict TO tbl_dict_model,
    tag TO tbl_dict_tag,
    source_dict TO tbl_dict_source,

    -- 案例域 tbl_case_*
    prompt_case TO tbl_case_item,
    prompt_case_tag TO tbl_case_tag,
    prompt_media TO tbl_case_media,
    import_batch TO tbl_case_import,
    review_record TO tbl_case_review,
    feedback TO tbl_case_feedback,

    -- 参考域 tbl_ref_*
    reference_item TO tbl_ref_item,
    reference_image TO tbl_ref_image,
    reference_facet TO tbl_ref_facet,
    reference_item_facet TO tbl_ref_item_facet,

    -- 用户域 tbl_user_*
    site_user TO tbl_user_account,
    site_user_favorite TO tbl_user_case_fav,
    site_user_reference_favorite TO tbl_user_ref_fav,
    site_user_character_recipe TO tbl_user_recipe;
