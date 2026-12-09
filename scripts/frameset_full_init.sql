-- =============================================================================
-- FrameSet（帧集）完整数据库初始化脚本（等效 V1 ~ V25 最终状态，开箱即用）
-- 适用数据库：MariaDB 11.x（推荐 11.8+） / MySQL 8.0+
-- 字符集：utf8mb4 / utf8mb4_unicode_ci
--
-- 使用方式：
--   方式一（命令行直接导入）：
--     mariadb -h 127.0.0.1 -P 3307 -u root -p < scripts/frameset_full_init.sql
--   方式二（Navicat / DataGrip / DBeaver）：
--     新建查询直接运行本文件即可（自动建库 frameset、建全量 27 张表并写入基础字典与密钥）。
--
-- 与后端 Flyway 配合说明：
--   1. 若你启动 Spring Boot 让 Flyway 对空库自动建表，则无需手工执行本文件；
--   2. 若你已使用本文件手工完成建库，请在启动后端时配置以下任一方式避免 Flyway 重复跑 V1~V25：
--        - 方式 A（推荐，便于后续 V26+ 增量迁移）：
--          SPRING_FLYWAY_BASELINE_ON_MIGRATE=true
--          SPRING_FLYWAY_BASELINE_VERSION=25
--        - 方式 B（完全关闭 Flyway 自动迁移）：
--          SPRING_FLYWAY_ENABLED=false
--   3. 初始管理员账号由后端环境变量 FRAMESET_ADMIN_USERNAME / FRAMESET_ADMIN_PASSWORD 启动时自动引导创建。
--   4. 如需同时导入「AI 娘化档案库」18 位角色 / 69 张设定图 / 29 篇二创素材，可接着执行 scripts/seed_ai_niang_data.sql。
-- =============================================================================

CREATE DATABASE IF NOT EXISTS frameset
    DEFAULT CHARACTER SET utf8mb4
    COLLATE utf8mb4_unicode_ci;

USE frameset;
SET NAMES utf8mb4;

-- =============================================================================
-- 一、系统域（tbl_sys_*）
-- =============================================================================

CREATE TABLE IF NOT EXISTS tbl_sys_config (
    setting_key VARCHAR(80) CHARACTER SET ascii NOT NULL COMMENT '配置项唯一键（主键）',
    setting_group VARCHAR(40) CHARACTER SET ascii NOT NULL COMMENT '所属配置分组标识',
    value_type VARCHAR(16) CHARACTER SET ascii NOT NULL COMMENT '值类型（BOOLEAN/INTEGER/STRING/SELECT/SECRET）',
    setting_value TEXT NOT NULL COMMENT '持久化配置值',
    updated_by VARCHAR(48) NULL COMMENT '最近修改该配置项的管理员用户名',
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6) COMMENT '最近修改时间',
    PRIMARY KEY (setting_key),
    KEY idx_system_setting_group (setting_group)
) ENGINE=InnoDB DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci COMMENT = '全局系统配置键值对表';

CREATE TABLE IF NOT EXISTS tbl_sys_admin (
    id BIGINT NOT NULL AUTO_INCREMENT COMMENT '管理员主键 ID',
    username VARCHAR(48) CHARACTER SET ascii COLLATE ascii_bin NOT NULL COMMENT '管理员登录用户名（区分大小写）',
    password_hash VARCHAR(100) CHARACTER SET ascii NOT NULL COMMENT 'BCrypt 密码哈希',
    enabled BOOLEAN NOT NULL DEFAULT TRUE COMMENT '账号是否启用',
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) COMMENT '账号创建时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_sys_admin_username (username)
) ENGINE=InnoDB DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci COMMENT = '管理后台管理员账号表';

CREATE TABLE IF NOT EXISTS tbl_sys_auth_key (
    id TINYINT NOT NULL COMMENT '固定单例主键（恒为 1）',
    signing_key BINARY(32) NOT NULL COMMENT 'Access JWT HS256 签名密钥（32 字节随机数）',
    refresh_key BINARY(32) NOT NULL COMMENT 'Refresh Token HMAC-SHA256 派生密钥（32 字节随机数）',
    PRIMARY KEY (id),
    CONSTRAINT ck_sys_auth_key_singleton CHECK (id = 1)
) ENGINE=InnoDB DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci COMMENT = '后台 JWT 与 Refresh Token 签名密钥表（固定单行 id=1）';

CREATE TABLE IF NOT EXISTS tbl_sys_auth_grant (
    id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL COMMENT '授权会话 UUID（对应 JWT sid）',
    username VARCHAR(48) CHARACTER SET ascii COLLATE ascii_bin NOT NULL COMMENT '所属管理员用户名（关联 tbl_sys_admin.username）',
    generation BIGINT NOT NULL COMMENT '当前刷新令牌轮换代次（每次续期递增）',
    previous_valid_until BIGINT NOT NULL COMMENT '上一代令牌并发续期宽限截止时间戳（毫秒）',
    expires_at BIGINT NOT NULL COMMENT '授权闲置过期时间戳（毫秒）',
    PRIMARY KEY (id),
    KEY idx_admin_grant_expiry (expires_at),
    CONSTRAINT fk_admin_grant_user FOREIGN KEY (username) REFERENCES tbl_sys_admin(username) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci COMMENT = '后台管理员无状态刷新令牌授权会话表';

-- =============================================================================
-- 二、字典域（tbl_dict_*）
-- =============================================================================

CREATE TABLE IF NOT EXISTS tbl_dict_category (
    id BIGINT NOT NULL AUTO_INCREMENT COMMENT '分类主键 ID',
    slug VARCHAR(80) NOT NULL COMMENT '分类唯一编码（URL/筛选标识）',
    name VARCHAR(100) NOT NULL COMMENT '分类中文展示名称',
    sort_order INT NOT NULL DEFAULT 0 COMMENT '排序权重（越小越靠前）',
    enabled BOOLEAN NOT NULL DEFAULT TRUE COMMENT '是否启用（停用后前台筛选与新增不可选）',
    PRIMARY KEY (id),
    UNIQUE KEY uk_dict_category_slug (slug)
) ENGINE=InnoDB DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci COMMENT = '作品分类字典表';

CREATE TABLE IF NOT EXISTS tbl_dict_model (
    id BIGINT NOT NULL AUTO_INCREMENT COMMENT '模型主键 ID',
    slug VARCHAR(80) NOT NULL COMMENT '模型唯一编码',
    name VARCHAR(100) NOT NULL COMMENT '模型展示名称',
    sort_order INT NOT NULL DEFAULT 0 COMMENT '排序权重（越小越靠前）',
    enabled BOOLEAN NOT NULL DEFAULT TRUE COMMENT '是否启用',
    PRIMARY KEY (id),
    UNIQUE KEY uk_dict_model_slug (slug)
) ENGINE=InnoDB DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci COMMENT = 'AI 创作模型字典表';

CREATE TABLE IF NOT EXISTS tbl_dict_tag (
    id BIGINT NOT NULL AUTO_INCREMENT COMMENT '标签主键 ID',
    slug VARCHAR(80) NOT NULL COMMENT '标签唯一编码',
    name VARCHAR(100) NOT NULL COMMENT '标签展示名称',
    sort_order INT NOT NULL DEFAULT 0 COMMENT '排序权重（越小越靠前）',
    enabled BOOLEAN NOT NULL DEFAULT TRUE COMMENT '是否启用',
    PRIMARY KEY (id),
    UNIQUE KEY uk_dict_tag_slug (slug)
) ENGINE=InnoDB DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci COMMENT = '作品标签字典表';

CREATE TABLE IF NOT EXISTS tbl_dict_source (
    slug VARCHAR(80) CHARACTER SET ascii NOT NULL COMMENT '来源唯一编码（主键）',
    name VARCHAR(180) NOT NULL COMMENT '来源展示名称',
    sort_order INT NOT NULL DEFAULT 0 COMMENT '排序权重（越小越靠前）',
    enabled BOOLEAN NOT NULL DEFAULT TRUE COMMENT '是否启用',
    PRIMARY KEY (slug)
) ENGINE=InnoDB DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci COMMENT = '作品来源渠道字典表';

-- =============================================================================
-- 三、案例域（tbl_case_*）
-- =============================================================================

CREATE TABLE IF NOT EXISTS tbl_case_import (
    id BIGINT NOT NULL AUTO_INCREMENT COMMENT '批次主键 ID',
    fingerprint CHAR(64) CHARACTER SET ascii NOT NULL COMMENT '清单与附件内容的 SHA-256 幂等指纹',
    source_key VARCHAR(80) CHARACTER SET ascii NOT NULL COMMENT '本批导入来源字典编码',
    source_name VARCHAR(180) NOT NULL COMMENT '本批导入来源名称快照',
    total_cases INT NOT NULL COMMENT '清单内声明的案例总条数',
    imported_cases INT NOT NULL DEFAULT 0 COMMENT '实际新增入库的案例条数（不含重复跳过）',
    complete BOOLEAN NOT NULL DEFAULT FALSE COMMENT '批次是否已完成全部入库提交',
    created_by VARCHAR(48) NOT NULL COMMENT '执行导入的管理员用户名',
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) COMMENT '批次创建时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_case_import_fingerprint (fingerprint),
    KEY idx_case_import_complete_created (complete, created_at)
) ENGINE=InnoDB DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci COMMENT = '后台素材批量导入批次记录表';

CREATE TABLE IF NOT EXISTS tbl_case_item (
    id BIGINT NOT NULL AUTO_INCREMENT COMMENT '案例主键 ID',
    slug VARCHAR(120) NOT NULL COMMENT '案例唯一 URL 标识',
    title VARCHAR(180) NOT NULL COMMENT '案例标题',
    category_id BIGINT NOT NULL COMMENT '所属分类 ID（关联 tbl_dict_category.id）',
    model_id BIGINT NULL COMMENT '所属模型 ID（关联 tbl_dict_model.id，可为空）',
    source_name VARCHAR(180) NOT NULL COMMENT '原始来源名称快照',
    source_url VARCHAR(2048) NULL COMMENT '原始发布页面链接',
    author_name VARCHAR(180) NULL COMMENT '原作者名称或账号句柄',
    original_prompt TEXT NOT NULL COMMENT '提示词原文',
    original_language VARCHAR(35) NOT NULL COMMENT '提示词原文语言代码（如 en、zh-CN）',
    chinese_prompt TEXT NULL COMMENT '提示词中文译文（可为空）',
    status VARCHAR(20) NOT NULL DEFAULT 'DRAFT' COMMENT '发布状态（DRAFT/PUBLISHED/UNPUBLISHED，兼容历史状态）',
    published_at DATETIME(6) NULL COMMENT '上架发布时间（已上架状态不可为空）',
    popularity INT NOT NULL DEFAULT 0 COMMENT '热度排序权重值',
    demo BOOLEAN NOT NULL DEFAULT FALSE COMMENT '是否为本地演示样例数据',
    source_key VARCHAR(80) CHARACTER SET ascii NULL COMMENT '导入或录入时的来源字典编码',
    external_id VARCHAR(150) COLLATE utf8mb4_bin NULL COMMENT '来源平台内的外部唯一编号（用于导入去重）',
    rights_license VARCHAR(150) NULL COMMENT '版权许可协议说明',
    rights_evidence_url VARCHAR(2048) NULL COMMENT '授权证明页面链接',
    import_batch_id BIGINT NULL COMMENT '所属导入批次 ID（手动录入为空）',
    test_only BOOLEAN NOT NULL DEFAULT FALSE COMMENT '历史本地测试隔离标记（保留兼容列）',
    source_override_key VARCHAR(80) CHARACTER SET ascii NULL COMMENT '后台人工改派后的来源字典编码覆盖值',
    source_dict_key VARCHAR(80) CHARACTER SET ascii
        GENERATED ALWAYS AS (
            COALESCE(source_override_key, source_key, CONVERT(CONCAT('legacy:', SHA2(source_name, 256)) USING ascii))
        ) VIRTUAL COMMENT '有效来源字典编码（虚拟生成列：依次取覆盖来源、导入来源或历史来源名哈希）',
    prompt_only BOOLEAN NOT NULL DEFAULT FALSE COMMENT '是否为纯提示词条目（true 表示无配图）',
    PRIMARY KEY (id),
    UNIQUE KEY uk_case_item_slug (slug),
    UNIQUE KEY uk_case_external (source_key, external_id),
    KEY idx_case_latest (status, published_at, id),
    KEY idx_case_popular (status, popularity, published_at, id),
    KEY idx_case_category (category_id, status, published_at, id),
    KEY idx_case_model (model_id, status, published_at, id),
    KEY idx_case_prompt_browse (prompt_only, status, published_at, id),
    KEY idx_case_item_source_dict_key (source_dict_key),
    CONSTRAINT fk_case_category FOREIGN KEY (category_id) REFERENCES tbl_dict_category(id),
    CONSTRAINT fk_case_model FOREIGN KEY (model_id) REFERENCES tbl_dict_model(id),
    CONSTRAINT fk_case_batch FOREIGN KEY (import_batch_id) REFERENCES tbl_case_import(id),
    CONSTRAINT ck_case_published CHECK (status <> 'PUBLISHED' OR published_at IS NOT NULL)
) ENGINE=InnoDB DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci COMMENT = '公开图库案例与纯提示词主表';

CREATE TABLE IF NOT EXISTS tbl_case_tag (
    case_id BIGINT NOT NULL COMMENT '案例 ID（关联 tbl_case_item.id）',
    tag_id BIGINT NOT NULL COMMENT '标签 ID（关联 tbl_dict_tag.id）',
    PRIMARY KEY (case_id, tag_id),
    CONSTRAINT fk_case_tag_case FOREIGN KEY (case_id) REFERENCES tbl_case_item(id) ON DELETE CASCADE,
    CONSTRAINT fk_case_tag_tag FOREIGN KEY (tag_id) REFERENCES tbl_dict_tag(id)
) ENGINE=InnoDB DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci COMMENT = '案例与标签关联表';

CREATE TABLE IF NOT EXISTS tbl_case_media (
    case_id BIGINT NOT NULL COMMENT '所属案例 ID（关联 tbl_case_item.id）',
    position INT NOT NULL COMMENT '图片在案例中的展示顺序（从 1 开始）',
    storage_key VARCHAR(500) NULL COMMENT '本地磁盘存储键（与 remote_url 二选一）',
    mime_type VARCHAR(50) NULL COMMENT '本地图片 MIME 类型（如 image/jpeg、image/png）',
    remote_url VARCHAR(2048) NULL COMMENT '远程 HTTPS 图片直链（与 storage_key 二选一）',
    width INT NOT NULL COMMENT '图片像素宽度',
    height INT NOT NULL COMMENT '图片像素高度',
    alt_text VARCHAR(180) NOT NULL COMMENT '图片替代文本（无障碍描述）',
    original_prompt TEXT NULL COMMENT '单图专属提示词原文（为空时继承主表提示词）',
    original_language VARCHAR(35) NULL COMMENT '单图提示词原文语言代码',
    chinese_prompt TEXT NULL COMMENT '单图专属提示词中文译文',
    PRIMARY KEY (case_id, position),
    CONSTRAINT fk_media_case FOREIGN KEY (case_id) REFERENCES tbl_case_item(id) ON DELETE CASCADE,
    CONSTRAINT ck_media_dimensions CHECK (position > 0 AND width > 0 AND height > 0),
    CONSTRAINT ck_media_prompt CHECK (
        (original_prompt IS NULL AND original_language IS NULL AND chinese_prompt IS NULL)
        OR (original_prompt IS NOT NULL AND original_language IS NOT NULL)
    ),
    CONSTRAINT ck_media_location CHECK (
        (storage_key IS NOT NULL AND mime_type IS NOT NULL AND remote_url IS NULL)
        OR (storage_key IS NULL AND mime_type IS NULL AND remote_url IS NOT NULL)
    )
) ENGINE=InnoDB DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci COMMENT = '案例关联图片与逐图提示词表';

CREATE TABLE IF NOT EXISTS tbl_case_review (
    id BIGINT NOT NULL AUTO_INCREMENT COMMENT '日志主键 ID',
    case_id BIGINT NOT NULL COMMENT '关联案例 ID（关联 tbl_case_item.id）',
    action VARCHAR(20) NOT NULL COMMENT '执行的操作动作（publish/withdraw 等）',
    note VARCHAR(1000) NULL COMMENT '操作备注说明',
    reviewed_by VARCHAR(48) NOT NULL COMMENT '执行操作的管理员用户名',
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) COMMENT '操作发生时间',
    PRIMARY KEY (id),
    CONSTRAINT fk_case_review_item FOREIGN KEY (case_id) REFERENCES tbl_case_item(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci COMMENT = '案例上下架与审核操作日志表';

CREATE TABLE IF NOT EXISTS tbl_case_feedback (
    id BIGINT NOT NULL AUTO_INCREMENT COMMENT '反馈主键 ID',
    case_id BIGINT NOT NULL COMMENT '关联案例 ID（关联 tbl_case_item.id）',
    kind VARCHAR(20) NOT NULL COMMENT '反馈类型（INCORRECT/RIGHTS/OTHER）',
    message VARCHAR(1200) NOT NULL COMMENT '用户填写的反馈详情',
    status VARCHAR(20) NOT NULL DEFAULT 'OPEN' COMMENT '处理状态（OPEN 待处理 / RESOLVED 已解决）',
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) COMMENT '提交时间',
    resolved_by VARCHAR(48) NULL COMMENT '处理该反馈的管理员用户名',
    resolved_at DATETIME(6) NULL COMMENT '标记为已解决的时间',
    PRIMARY KEY (id),
    KEY idx_feedback_status (status, id),
    CONSTRAINT fk_case_feedback_item FOREIGN KEY (case_id) REFERENCES tbl_case_item(id)
) ENGINE=InnoDB DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci COMMENT = '前台作品问题与版权反馈记录表';

-- =============================================================================
-- 四、参考域（tbl_ref_*）
-- =============================================================================

CREATE TABLE IF NOT EXISTS tbl_ref_item (
    id BIGINT NOT NULL AUTO_INCREMENT COMMENT '参考素材主键 ID',
    library VARCHAR(12) CHARACTER SET ascii NOT NULL COMMENT '所属参考图库类型（pose/costume/portrait）',
    source_key VARCHAR(80) CHARACTER SET ascii NOT NULL COMMENT '来源渠道编码',
    external_id VARCHAR(180) COLLATE utf8mb4_bin NOT NULL COMMENT '来源平台内的外部唯一编号',
    title VARCHAR(180) NOT NULL COMMENT '素材标题',
    description VARCHAR(1200) NULL COMMENT '素材补充说明',
    prompt TEXT NULL COMMENT '关联参考提示词文本',
    source_name VARCHAR(180) NOT NULL COMMENT '来源展示名称',
    source_url VARCHAR(2048) NOT NULL COMMENT '原始来源页面链接',
    author VARCHAR(180) NULL COMMENT '原作者名称',
    license VARCHAR(180) NULL COMMENT '版权授权协议说明',
    content_sensitive BOOLEAN NOT NULL DEFAULT FALSE COMMENT '是否为敏感素材（安全模式下自动隐藏）',
    popularity_rank INT NULL COMMENT '热门榜单名次（仅上榜项有值，1–10）',
    published BOOLEAN NOT NULL DEFAULT FALSE COMMENT '是否已公开发布',
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) COMMENT '创建时间',
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6) COMMENT '最近更新时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_reference_identity (library, source_key, external_id),
    KEY idx_reference_browse (library, published, content_sensitive, id),
    KEY idx_reference_rank (library, published, popularity_rank, id),
    CONSTRAINT chk_reference_library CHECK (library IN ('pose', 'costume', 'portrait'))
) ENGINE=InnoDB DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci COMMENT = '参考图库素材主表（动作 pose / 服装 costume / 人像 portrait）';

CREATE TABLE IF NOT EXISTS tbl_ref_image (
    item_id BIGINT NOT NULL COMMENT '所属参考素材 ID（关联 tbl_ref_item.id）',
    position INT NOT NULL COMMENT '图片顺序（从 1 开始）',
    url VARCHAR(2048) NOT NULL COMMENT '高清原图访问链接',
    thumbnail_url VARCHAR(2048) NULL COMMENT '列表缩略图链接',
    variant VARCHAR(12) CHARACTER SET ascii NOT NULL COMMENT '图像变体类型（reference/mannequin/depth）',
    camera_view VARCHAR(24) CHARACTER SET ascii NULL COMMENT '机位视角（front/top/low/side/three-quarter/back）',
    alt VARCHAR(180) NULL COMMENT '图片替代文本',
    width INT NULL COMMENT '图片像素宽度',
    height INT NULL COMMENT '图片像素高度',
    PRIMARY KEY (item_id, position),
    KEY idx_reference_image_variant (item_id, variant, camera_view),
    CONSTRAINT fk_reference_image_item FOREIGN KEY (item_id) REFERENCES tbl_ref_item(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci COMMENT = '参考素材关联图片表（支持多视角与白模/深度图等变体）';

CREATE TABLE IF NOT EXISTS tbl_ref_facet (
    id BIGINT NOT NULL AUTO_INCREMENT COMMENT '字典主键 ID',
    library VARCHAR(12) CHARACTER SET ascii NOT NULL COMMENT '所属参考图库（pose/costume/portrait）',
    group_key VARCHAR(32) CHARACTER SET ascii NOT NULL COMMENT '筛选维度分组编码（如 body、action、category、source）',
    value_key VARCHAR(80) CHARACTER SET ascii NOT NULL COMMENT '筛选值编码',
    label VARCHAR(100) NOT NULL COMMENT '筛选值中文展示文案',
    sort_order SMALLINT UNSIGNED NOT NULL DEFAULT 9999 COMMENT '排序权重（越小越靠前）',
    enabled BOOLEAN NOT NULL DEFAULT TRUE COMMENT '是否启用',
    content_sensitive BOOLEAN NOT NULL DEFAULT FALSE COMMENT '是否标记为敏感标签（动作库命中后联动隐藏）',
    PRIMARY KEY (id),
    UNIQUE KEY uk_reference_facet (library, group_key, value_key)
) ENGINE=InnoDB DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci COMMENT = '参考图库筛选标签与来源字典表';

CREATE TABLE IF NOT EXISTS tbl_ref_item_facet (
    item_id BIGINT NOT NULL COMMENT '参考素材 ID（关联 tbl_ref_item.id）',
    facet_id BIGINT NOT NULL COMMENT '筛选字典 ID（关联 tbl_ref_facet.id）',
    PRIMARY KEY (item_id, facet_id),
    KEY idx_reference_facet_item (facet_id, item_id),
    CONSTRAINT fk_reference_item_facet_item FOREIGN KEY (item_id) REFERENCES tbl_ref_item(id) ON DELETE CASCADE,
    CONSTRAINT fk_reference_item_facet_value FOREIGN KEY (facet_id) REFERENCES tbl_ref_facet(id)
) ENGINE=InnoDB DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci COMMENT = '参考素材与筛选字典多对多关联表';

-- =============================================================================
-- 五、用户域（tbl_user_*）
-- =============================================================================

CREATE TABLE IF NOT EXISTS tbl_user_account (
    id BIGINT NOT NULL AUTO_INCREMENT COMMENT '用户主键 ID',
    email VARCHAR(254) NOT NULL COMMENT '归一化后的绑定邮箱（全局唯一）',
    password_hash VARCHAR(100) NULL COMMENT 'BCrypt 密码哈希（仅 Google 登录用户可为空）',
    google_subject VARCHAR(255) COLLATE utf8mb4_bin NULL COMMENT 'Google OIDC 账号唯一标识 sub',
    enabled BOOLEAN NOT NULL DEFAULT TRUE COMMENT '账号是否正常启用',
    session_version INT NOT NULL DEFAULT 0 COMMENT '会话版本号（停用账号时递增以立即踢出旧会话）',
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) COMMENT '账号注册时间',
    display_name VARCHAR(40) NULL COMMENT '用户自定义昵称',
    bio VARCHAR(160) NOT NULL DEFAULT '' COMMENT '用户个人简介',
    avatar_bytes MEDIUMBLOB NULL COMMENT '重编码后的 384x384 自定义 JPEG 头像二进制数据',
    avatar_version BIGINT NOT NULL DEFAULT 0 COMMENT '自定义头像版本号（用于刷新头像缓存）',
    google_avatar_url VARCHAR(2048) NULL COMMENT 'Google 账号头像链接',
    show_google_avatar BOOLEAN NOT NULL DEFAULT TRUE COMMENT '未上传自定义头像时是否展示 Google 头像',
    PRIMARY KEY (id),
    UNIQUE KEY uk_user_account_email (email),
    UNIQUE KEY uk_user_account_google (google_subject),
    CONSTRAINT ck_site_user_credentials CHECK (password_hash IS NOT NULL OR google_subject IS NOT NULL)
) ENGINE=InnoDB DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci COMMENT = '前台站点注册用户账号与资料表';

CREATE TABLE IF NOT EXISTS tbl_user_case_fav (
    user_id BIGINT NOT NULL COMMENT '用户 ID（关联 tbl_user_account.id）',
    case_id BIGINT NOT NULL COMMENT '收藏的作品案例 ID（关联 tbl_case_item.id）',
    saved_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) COMMENT '收藏时间',
    PRIMARY KEY (user_id, case_id),
    KEY idx_favorite_saved (user_id, saved_at, case_id),
    CONSTRAINT fk_favorite_user FOREIGN KEY (user_id) REFERENCES tbl_user_account(id) ON DELETE CASCADE,
    CONSTRAINT fk_favorite_case FOREIGN KEY (case_id) REFERENCES tbl_case_item(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci COMMENT = '前台用户作品案例收藏关联表';

CREATE TABLE IF NOT EXISTS tbl_user_ref_fav (
    user_id BIGINT NOT NULL COMMENT '用户 ID（关联 tbl_user_account.id）',
    reference_item_id BIGINT NOT NULL COMMENT '收藏的参考素材 ID（关联 tbl_ref_item.id）',
    image_url VARCHAR(2048) NULL COMMENT '收藏时选中的具体视角图片 URL（可选）',
    saved_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) COMMENT '收藏时间',
    PRIMARY KEY (user_id, reference_item_id),
    KEY idx_ref_fav_saved (user_id, saved_at, reference_item_id),
    CONSTRAINT fk_ref_fav_user FOREIGN KEY (user_id) REFERENCES tbl_user_account(id) ON DELETE CASCADE,
    CONSTRAINT fk_ref_fav_item FOREIGN KEY (reference_item_id) REFERENCES tbl_ref_item(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci COMMENT = '前台用户参考素材收藏关联表';

CREATE TABLE IF NOT EXISTS tbl_user_recipe (
    id BIGINT NOT NULL AUTO_INCREMENT COMMENT '组合主键 ID',
    user_id BIGINT NOT NULL COMMENT '所属用户 ID（关联 tbl_user_account.id）',
    name VARCHAR(120) NOT NULL COMMENT '组合自定义名称',
    portrait_item_id BIGINT NULL COMMENT '人像槽位参考素材 ID',
    portrait_image_url VARCHAR(2048) NULL COMMENT '人像槽位选中的视角图 URL',
    costume_item_id BIGINT NULL COMMENT '服装槽位参考素材 ID',
    costume_image_url VARCHAR(2048) NULL COMMENT '服装槽位选中的视角图 URL',
    pose_item_id BIGINT NULL COMMENT '姿势槽位参考素材 ID',
    pose_image_url VARCHAR(2048) NULL COMMENT '姿势槽位选中的视角图 URL',
    style_key VARCHAR(32) CHARACTER SET ascii NOT NULL DEFAULT 'realistic' COMMENT '选中的生图画风预设编码',
    custom_prompt TEXT NULL COMMENT '用户手动编辑的自定义提示词（为空则按槽位自动生成）',
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) COMMENT '创建时间',
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6) COMMENT '最近更新时间',
    PRIMARY KEY (id),
    KEY idx_recipe_user_updated (user_id, updated_at, id),
    CONSTRAINT fk_recipe_user FOREIGN KEY (user_id) REFERENCES tbl_user_account(id) ON DELETE CASCADE,
    CONSTRAINT fk_recipe_portrait FOREIGN KEY (portrait_item_id) REFERENCES tbl_ref_item(id) ON DELETE SET NULL,
    CONSTRAINT fk_recipe_costume FOREIGN KEY (costume_item_id) REFERENCES tbl_ref_item(id) ON DELETE SET NULL,
    CONSTRAINT fk_recipe_pose FOREIGN KEY (pose_item_id) REFERENCES tbl_ref_item(id) ON DELETE SET NULL
) ENGINE=InnoDB DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci COMMENT = '前台用户 AI 角色合成台组合配方收藏表';

-- =============================================================================
-- 六、Spring Session JDBC 托管会话表（框架默认表名）
-- =============================================================================

CREATE TABLE IF NOT EXISTS SPRING_SESSION (
    PRIMARY_ID CHAR(36) NOT NULL COMMENT '会话内部主键 UUID',
    SESSION_ID CHAR(36) NOT NULL COMMENT '浏览器 Cookie 对应的外部会话 ID',
    CREATION_TIME BIGINT NOT NULL COMMENT '会话创建时间戳（毫秒）',
    LAST_ACCESS_TIME BIGINT NOT NULL COMMENT '最近访问时间戳（毫秒）',
    MAX_INACTIVE_INTERVAL INT NOT NULL COMMENT '最大非活跃过期时长（秒）',
    EXPIRY_TIME BIGINT NOT NULL COMMENT '预计过期时间戳（毫秒）',
    PRINCIPAL_NAME VARCHAR(100) NULL COMMENT '已认证主体标识',
    PRIMARY KEY (PRIMARY_ID),
    UNIQUE KEY uk_spring_session_id (SESSION_ID),
    KEY idx_session_expiry (EXPIRY_TIME),
    KEY idx_session_principal (PRINCIPAL_NAME)
) ENGINE=InnoDB DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci COMMENT = 'Spring Session JDBC 持久化用户会话主表';

CREATE TABLE IF NOT EXISTS SPRING_SESSION_ATTRIBUTES (
    SESSION_PRIMARY_ID CHAR(36) NOT NULL COMMENT '所属会话主表主键（关联 SPRING_SESSION.PRIMARY_ID）',
    ATTRIBUTE_NAME VARCHAR(200) NOT NULL COMMENT '会话属性名称（如安全上下文、CSRF 令牌）',
    ATTRIBUTE_BYTES BLOB NOT NULL COMMENT 'Java 序列化后的会话属性值字节流',
    PRIMARY KEY (SESSION_PRIMARY_ID, ATTRIBUTE_NAME),
    CONSTRAINT fk_session_attribute_session FOREIGN KEY (SESSION_PRIMARY_ID)
        REFERENCES SPRING_SESSION(PRIMARY_ID) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci COMMENT = 'Spring Session JDBC 会话属性键值对表';

-- =============================================================================
-- 七、AI 娘化专题域（tbl_ai_niang_*）
-- =============================================================================

CREATE TABLE IF NOT EXISTS tbl_ai_niang_character (
    id BIGINT NOT NULL AUTO_INCREMENT COMMENT '角色主键 ID',
    slug VARCHAR(64) CHARACTER SET ascii NOT NULL COMMENT '角色唯一标识（如 claude / deepseek）',
    name VARCHAR(120) NOT NULL COMMENT '角色中文名称',
    tagline VARCHAR(240) NOT NULL DEFAULT '' COMMENT '一句话形象标签',
    model_name VARCHAR(160) NOT NULL DEFAULT '' COMMENT '对应 AI 模型/产品名称',
    model_vendor VARCHAR(120) NULL COMMENT '所属厂商',
    aliases_json TEXT NULL COMMENT '别名列表 JSON 数组',
    intro TEXT NULL COMMENT '角色简介',
    note TEXT NULL COMMENT '补充说明',
    appearance_features_json TEXT NULL COMMENT '外观特征标签 JSON 数组',
    creator VARCHAR(160) NULL COMMENT '原作/立绘画师署名',
    creator_license VARCHAR(160) NULL COMMENT '原作授权协议',
    profile_url VARCHAR(2048) NULL COMMENT '角色档案来源页链接',
    origin_links_json TEXT NULL COMMENT '原作出处链接 JSON 数组',
    ref_item_id BIGINT NULL COMMENT '关联人像颜值库 tbl_ref_item.id（用于一键送入合成台）',
    sort_order INT NOT NULL DEFAULT 0 COMMENT '排序权重（越小越靠前）',
    published TINYINT(1) NOT NULL DEFAULT 1 COMMENT '是否公开展示（1=公开，0=下架）',
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) COMMENT '创建时间',
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6) COMMENT '更新时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_ai_niang_char_slug (slug),
    KEY idx_ai_niang_char_sort (published, sort_order, id),
    KEY idx_ai_niang_char_ref (ref_item_id)
) ENGINE=InnoDB DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci COMMENT = 'AI 娘化专题角色档案表';

CREATE TABLE IF NOT EXISTS tbl_ai_niang_image (
    id BIGINT NOT NULL AUTO_INCREMENT COMMENT '图片主键 ID',
    character_id BIGINT NOT NULL COMMENT '所属角色 ID（tbl_ai_niang_character.id）',
    variant VARCHAR(64) NOT NULL COMMENT '图片类型（立绘/三视图/设定图/壁纸等）',
    title VARCHAR(200) NOT NULL COMMENT '图片标题',
    url VARCHAR(2048) NOT NULL COMMENT '图片外链地址',
    alt VARCHAR(200) NULL COMMENT '图片替代文本',
    author VARCHAR(160) NULL COMMENT '画师署名',
    license VARCHAR(160) NULL COMMENT '授权协议',
    source_url VARCHAR(2048) NULL COMMENT '原图出处链接',
    width INT NULL COMMENT '图片原始宽度（像素）',
    height INT NULL COMMENT '图片原始高度（像素）',
    content_type VARCHAR(64) NULL COMMENT 'MIME 类型',
    bytes BIGINT NULL COMMENT '文件体积（字节）',
    sort_order INT NOT NULL DEFAULT 0 COMMENT '角色内图片排序',
    PRIMARY KEY (id),
    KEY idx_ai_niang_image_char_sort (character_id, sort_order, id),
    CONSTRAINT fk_ai_niang_image_char FOREIGN KEY (character_id) REFERENCES tbl_ai_niang_character(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci COMMENT = 'AI 娘化专题角色多图素材表';

CREATE TABLE IF NOT EXISTS tbl_ai_niang_fanwork (
    id BIGINT NOT NULL AUTO_INCREMENT COMMENT '二创作品主键 ID',
    title VARCHAR(240) NOT NULL COMMENT '作品标题',
    author VARCHAR(160) NULL COMMENT '创作者署名',
    platform VARCHAR(64) NOT NULL COMMENT '发布平台（哔哩哔哩 / X）',
    published_date VARCHAR(24) NULL COMMENT '发布日期（YYYY-MM-DD）',
    url VARCHAR(2048) NOT NULL COMMENT '作品原始跳转链接',
    url_hash CHAR(64) CHARACTER SET ascii NOT NULL COMMENT '链接 SHA-256 摘要（幂等去重键）',
    collection_name VARCHAR(120) NULL COMMENT '所属二创合集名称',
    sort_order INT NOT NULL DEFAULT 0 COMMENT '排序权重（越小越靠前）',
    published TINYINT(1) NOT NULL DEFAULT 1 COMMENT '是否公开展示',
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) COMMENT '创建时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_ai_niang_fanwork_hash (url_hash),
    KEY idx_ai_niang_fanwork_sort (published, sort_order, id),
    KEY idx_ai_niang_fanwork_collection (collection_name)
) ENGINE=InnoDB DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci COMMENT = 'AI 娘化专题二创作品合集表';

-- =============================================================================
-- 八、内置初始化数据（幂等写入，可重复执行）
-- =============================================================================

-- 1. 后台 JWT 与 Refresh Token 签名密钥（服务启动必需行，已存在时不覆盖）
INSERT INTO tbl_sys_auth_key (id, signing_key, refresh_key)
VALUES (1, RANDOM_BYTES(32), RANDOM_BYTES(32))
ON DUPLICATE KEY UPDATE id = id;

-- 2. 默认全局系统配置（开发期默认关闭登录滑块，上线后可在后台「系统管理 → 全局配置」一键开启）
INSERT INTO tbl_sys_config (setting_key, setting_group, value_type, setting_value)
VALUES
    ('security.login_captcha_admin', 'security', 'BOOLEAN', 'false'),
    ('security.login_captcha_user', 'security', 'BOOLEAN', 'false'),
    ('security.rate_limit_enabled', 'security', 'BOOLEAN', 'true'),
    ('security.feedback_enabled', 'security', 'BOOLEAN', 'true'),
    ('ai.prompt_optimize_enabled', 'ai', 'BOOLEAN', 'false'),
    ('ai.prompt_optimize_provider', 'ai', 'SELECT', 'openai'),
    ('ai.prompt_optimize_protocol', 'ai', 'SELECT', 'openai_chat'),
    ('ai.prompt_optimize_endpoint', 'ai', 'STRING', ''),
    ('ai.prompt_optimize_model', 'ai', 'STRING', 'gpt-4o-mini'),
    ('ai.prompt_optimize_api_key', 'ai', 'SECRET', '')
ON DUPLICATE KEY UPDATE setting_key = setting_key;

-- 3. 基础作品分类字典
INSERT INTO tbl_dict_category (slug, name, sort_order, enabled)
VALUES
    ('portrait', '人像摄影', 1, TRUE),
    ('illustration', '动漫插画', 2, TRUE),
    ('landscape', '风景', 3, TRUE),
    ('product', '产品设计', 4, TRUE),
    ('architecture', '建筑空间', 5, TRUE),
    ('concept', '概念艺术', 6, TRUE)
ON DUPLICATE KEY UPDATE id = id;

-- 4. 基础作品来源字典
INSERT INTO tbl_dict_source (slug, name, sort_order, enabled)
VALUES
    ('manual', '手动录入', 0, TRUE),
    ('x', 'X', 1, TRUE)
ON DUPLICATE KEY UPDATE slug = slug;

-- 5. 参考图库全量基础筛选字典（含敏感动作标签标记）
INSERT INTO tbl_ref_facet (library, group_key, value_key, label, sort_order, content_sensitive)
VALUES
    ('pose', 'body', 'full-body', '全身单人・标准系', 1, FALSE),
    ('pose', 'body', 'upper-body', '上半身单人', 2, FALSE),
    ('pose', 'body', 'sensitive-duo', '性感/双人系', 3, TRUE),
    ('pose', 'body', 'full-body-solo-sexy', '全身单人・性感系', 9999, TRUE),
    ('pose', 'body', 'intimate-couple', '双人缠绵', 9999, TRUE),
    ('pose', 'action', 'side-seated', '侧坐・女孩坐', 1, FALSE),
    ('pose', 'action', 'squat', '蹲姿', 2, FALSE),
    ('pose', 'action', 'kneeling', '跪立', 3, FALSE),
    ('pose', 'action', 'back-arch', '后仰・挺背', 4, FALSE),
    ('pose', 'action', 'cleavage', '挤胸・强调事业线系', 5, TRUE),
    ('pose', 'action', 'cute', '可爱系', 6, FALSE),
    ('pose', 'action', 'twist', '扭身', 7, FALSE),
    ('pose', 'action', 'lying', '趴卧', 8, FALSE),
    ('pose', 'action', 'lean-forward', '前倾', 9, FALSE),
    ('pose', 'action', 'bold', '性感・大胆系', 10, TRUE),
    ('pose', 'action', 'standing', '站姿', 11, FALSE),
    ('pose', 'action', 'seated', '坐姿', 12, FALSE),
    ('pose', 'action', 'kneeling-on-all-fours', '跪立・四肢着地', 9999, TRUE),
    ('pose', 'action', 'special', '特殊', 9999, TRUE),
    ('pose', 'action', 'close-embrace', '贴身', 9999, TRUE),
    ('pose', 'action', 'cowgirl-position', '骑乘位', 9999, TRUE),
    ('pose', 'action', 'face-to-face-seated', '面对面坐位', 9999, TRUE),
    ('pose', 'action', 'faces-close', '贴脸系', 9999, TRUE),
    ('pose', 'action', 'missionary', '正常位（传教士）', 9999, TRUE),
    ('pose', 'action', 'rear-entry', '后入位', 9999, TRUE),
    ('pose', 'action', 'reverse-seated', '背向坐位', 9999, TRUE),
    ('pose', 'action', 'seated-close-embrace', '坐位贴身', 9999, TRUE),
    ('pose', 'action', 'seated-position', '坐位', 9999, TRUE),
    ('pose', 'action', 'side-lying-position', '侧卧位', 9999, TRUE),
    ('pose', 'action', 'standing-close-embrace', '立位贴身', 9999, TRUE),
    ('pose', 'action', 'standing-position', '立位', 9999, TRUE),
    ('costume', 'style', 'realistic', '现实', 1, FALSE),
    ('costume', 'style', 'anime', '二次元', 2, FALSE),
    ('costume', 'source', 'gear-realistic', 'ギア · 写实', 1, FALSE),
    ('costume', 'source', 'gear-anime', 'ギア · 动漫', 2, FALSE),
    ('costume', 'source', 'taki-charadb', 'たき AI · CharaDB', 3, FALSE),
    ('costume', 'source', 'shisei', 'Shisei · 中国历代', 4, FALSE),
    ('costume', 'category', 'spring', '春季穿搭', 1, FALSE),
    ('costume', 'category', 'summer', '夏季穿搭', 2, FALSE),
    ('costume', 'category', 'autumn', '秋季穿搭', 3, FALSE),
    ('costume', 'category', 'winter', '冬季穿搭', 4, FALSE),
    ('costume', 'category', 'party-formal', '派对・礼服', 5, FALSE),
    ('costume', 'category', 'swim-resort', '泳装・度假', 6, FALSE),
    ('costume', 'category', 'school', '制服与校园风', 7, FALSE),
    ('costume', 'category', 'spring-summer-casual', '春夏休闲', 8, FALSE),
    ('costume', 'category', 'autumn-winter-casual', '秋冬休闲', 9, FALSE),
    ('costume', 'category', 'office', '通勤与职场', 10, FALSE),
    ('costume', 'category', 'formal-party', '礼服与派对', 11, FALSE),
    ('costume', 'category', 'kimono', '和服', 12, FALSE),
    ('costume', 'category', 'sports', '运动', 13, FALSE),
    ('costume', 'category', 'career-cosplay', '职业与角色扮演', 14, FALSE),
    ('costume', 'category', 'fantasy', '奇幻', 15, FALSE),
    ('costume', 'category', 'loungewear', '居家与睡衣', 16, FALSE),
    ('costume', 'category', 'holiday', '节庆与季节', 17, FALSE),
    ('costume', 'category', 'idol-stage', '偶像与舞台', 18, FALSE),
    ('costume', 'category', 'lolita-jirai', '洛丽塔与地雷系', 19, FALSE),
    ('costume', 'category', 'military-sci-fi', '军事与科幻', 20, FALSE),
    ('costume', 'category', 'chinese-dynasties', '中国历代', 21, FALSE),
    ('costume', 'category', 'sensitive', '敏感服装', 22, TRUE),
    ('costume', 'color', 'ivory', '象牙白', 1, FALSE),
    ('costume', 'garment', 'item-c43665962ad5', '荷叶边', 2, FALSE),
    ('costume', 'garment', 'item-7474fc6c8996', '针织', 3, FALSE),
    ('costume', 'garment', 'item-cd4a8b441809', '牛仔', 4, FALSE),
    ('costume', 'garment', 'item-43d4badf8a70', '迷你', 5, FALSE),
    ('costume', 'garment', 'skirt', '半身裙', 6, FALSE),
    ('costume', 'garment', 'coat', '大衣', 7, FALSE),
    ('costume', 'garment', 'ankle-socks', '短袜', 8, FALSE),
    ('costume', 'color', 'white', '白色', 9, FALSE),
    ('costume', 'garment', 'sneakers', '运动鞋', 10, FALSE),
    ('costume', 'color', 'yellow', '黄色', 11, FALSE),
    ('costume', 'garment', 'item-3f5825f5d23d', '碎花', 12, FALSE),
    ('costume', 'garment', 'item-8548204113e1', '吊带衫', 13, FALSE),
    ('costume', 'garment', 'item-97b2cedd3475', '开衫', 14, FALSE),
    ('costume', 'color', 'pink', '粉色', 15, FALSE),
    ('costume', 'garment', 'item-788a70fba732', '百褶', 16, FALSE),
    ('costume', 'color', 'cream', '奶油色', 17, FALSE),
    ('costume', 'garment', 'item-8adfed59cc12', '女衫', 18, FALSE),
    ('costume', 'garment', 'item-9ee01ed08422', '蝴蝶结', 19, FALSE),
    ('costume', 'garment', 'shorts', '短裤', 20, FALSE),
    ('costume', 'garment', 'jacket', '夹克', 21, FALSE),
    ('costume', 'color', 'beige', '米色', 22, FALSE),
    ('costume', 'garment', 'item-2583a3596008', '连裤袜', 23, FALSE),
    ('costume', 'garment', 'dress', '连衣裙', 24, FALSE),
    ('costume', 'garment', 'item-26b9c4d2448e', '包', 25, FALSE),
    ('costume', 'garment', 'item-d682486b21fb', '中长', 26, FALSE),
    ('costume', 'garment', 'item-5dafdc5a008c', '凉鞋', 27, FALSE),
    ('costume', 'garment', 'item-6a5fcbd71bc6', '浅口单鞋', 28, FALSE),
    ('costume', 'color', 'gold', '金色', 29, FALSE),
    ('costume', 'garment', 'item-f0286578ebbd', '项链', 30, FALSE),
    ('costume', 'color', 'blue', '蓝色', 31, FALSE),
    ('costume', 'garment', 'item-97de01323baf', '雪纺', 32, FALSE),
    ('costume', 'garment', 'item-1c6497f71f62', '托特包', 33, FALSE),
    ('costume', 'color', 'green', '绿色', 34, FALSE),
    ('costume', 'garment', 'shirt', '衬衫', 35, FALSE),
    ('costume', 'garment', 'trousers', '长裤', 36, FALSE),
    ('costume', 'garment', 'item-9c8482e04797', '蕾丝', 37, FALSE),
    ('costume', 'garment', 'item-5374ca092de2', '缎面', 38, FALSE),
    ('costume', 'color', 'mint', '薄荷绿', 39, FALSE),
    ('costume', 'garment', 'item-4803ed3ee7a7', '颈链', 40, FALSE),
    ('costume', 'garment', 'item-61f5e8f3bed4', '礼帽', 41, FALSE),
    ('costume', 'garment', 'item-b61b4847c056', '束腰胸衣', 42, FALSE),
    ('costume', 'color', 'navy', '藏青色', 43, FALSE),
    ('costume', 'garment', 'jeans', '牛仔裤', 44, FALSE),
    ('costume', 'color', 'black', '黑色', 45, FALSE),
    ('costume', 'garment', 'item-4fcdfe10ea93', '乐福鞋', 46, FALSE),
    ('costume', 'garment', 'item-a6e792b5c473', '皮质', 47, FALSE),
    ('costume', 'color', 'silver', '银色', 48, FALSE),
    ('costume', 'color', 'khaki', '卡其色', 49, FALSE),
    ('costume', 'garment', 'item-efcef07efccd', '灯芯绒', 50, FALSE),
    ('costume', 'garment', 'item-ee5d39049671', '靴子', 51, FALSE),
    ('costume', 'color', 'red', '红色', 52, FALSE),
    ('costume', 'color', 'gray', '灰色', 53, FALSE),
    ('costume', 'garment', 'item-5fc1a0a9dc31', '腰带', 54, FALSE),
    ('costume', 'color', 'brown', '棕色', 55, FALSE),
    ('costume', 'color', 'orange', '橙色', 56, FALSE),
    ('costume', 'garment', 'item-8729ed24d5f0', '高领', 57, FALSE),
    ('costume', 'garment', 'item-399ecf2f55fa', '薄纱', 58, FALSE),
    ('costume', 'garment', 'item-bb2a92e89c3d', '马甲', 59, FALSE),
    ('costume', 'garment', 'item-0d6c2a12d1c0', '麂皮', 60, FALSE),
    ('costume', 'garment', 'item-f1ea3728d427', '高跟鞋', 61, FALSE),
    ('costume', 'garment', 'hoodie', '连帽卫衣', 62, FALSE),
    ('costume', 'garment', 'item-a3f3d4671a53', '长款', 63, FALSE),
    ('costume', 'garment', 'item-cb8216788d39', '丝绒', 64, FALSE),
    ('costume', 'garment', 'item-71ae85e3f007', '墨镜', 65, FALSE),
    ('costume', 'color', 'burgundy', '酒红色', 66, FALSE),
    ('costume', 'garment', 'item-70635617eab5', '网纱', 67, FALSE),
    ('costume', 'garment', 'item-ef9463d45a72', '长筒丝袜', 68, FALSE),
    ('costume', 'garment', 'item-b2670079a72d', '波点', 69, FALSE),
    ('costume', 'color', 'olive', '橄榄绿', 70, FALSE),
    ('costume', 'garment', 'item-4114b2be0b6f', '丝巾', 71, FALSE),
    ('costume', 'garment', 'item-e9ba4dd8f95d', '羊毛', 72, FALSE),
    ('costume', 'garment', 'item-e6270ce41357', '贝雷帽', 73, FALSE),
    ('costume', 'garment', 'item-a39b07cee017', '文胸', 74, FALSE),
    ('costume', 'garment', 'item-4db0b8f384e0', '毛衣', 75, FALSE),
    ('costume', 'color', 'purple', '紫色', 76, FALSE),
    ('costume', 'garment', 'item-b250e229ae32', '毛绒', 77, FALSE),
    ('costume', 'garment', 'item-02b4cd6409db', '针织冷帽', 78, FALSE),
    ('costume', 'garment', 'item-47462640e72b', '围巾', 79, FALSE),
    ('costume', 'garment', 'item-a3a917a585d5', '发箍', 80, FALSE),
    ('costume', 'garment', 'item-d3db5e560619', '手套', 81, FALSE),
    ('costume', 'color', 'lavender', '薰衣草紫', 82, FALSE),
    ('costume', 'garment', 'swimwear', '泳衣', 83, FALSE),
    ('costume', 'garment', 'item-1f5294f09325', '制服与校园风', 84, FALSE),
    ('costume', 'garment', 'item-5b03317bc3f1', '水手服', 85, FALSE),
    ('costume', 'garment', 'item-2176ec46b07c', '制服', 86, FALSE),
    ('costume', 'garment', 'blazer', '西装外套', 87, FALSE),
    ('costume', 'garment', 'item-eeab8cb2583d', '格纹', 88, FALSE),
    ('costume', 'garment', 'item-d2fda4411d0f', '条纹', 89, FALSE),
    ('costume', 'garment', 'item-acf2decd04f0', '领带', 90, FALSE),
    ('costume', 'garment', 'item-2ac53c1dde6a', '过膝袜', 91, FALSE),
    ('costume', 'garment', 'item-557d9a3a3421', '围裙', 92, FALSE),
    ('costume', 'garment', 'item-66426140e07b', '罩衫', 93, FALSE),
    ('costume', 'garment', 'item-51ac4c26159b', '春夏休闲', 94, FALSE),
    ('costume', 'garment', 'item-93f43222cece', '无袖', 95, FALSE),
    ('costume', 'garment', 'item-f75b14410144', '露肩', 96, FALSE),
    ('costume', 'garment', 'item-08bd145173b5', '秋冬休闲', 97, FALSE),
    ('costume', 'garment', 'item-4886633da6cb', '睡衣', 98, FALSE),
    ('costume', 'garment', 'item-4b19f4cadaea', '通勤与职场', 99, FALSE),
    ('costume', 'garment', 'item-011c3d203158', '礼服与派对', 100, FALSE),
    ('costume', 'garment', 'item-f6d6c53159e7', '露背', 101, FALSE),
    ('costume', 'garment', 'item-276301859228', '和服', 102, FALSE),
    ('costume', 'garment', 'item-e08418a6b3f8', '浴衣', 103, FALSE),
    ('costume', 'garment', 'item-82401073afe5', '女仆', 104, FALSE),
    ('costume', 'garment', 'item-a9d130d79595', '运动', 105, FALSE),
    ('costume', 'garment', 'item-0ae4f28325b8', '紧身连体衣', 106, FALSE),
    ('costume', 'garment', 'item-e6bd9520ff6f', '职业与角色扮演', 107, FALSE),
    ('costume', 'garment', 'item-2c83415d6850', '紧身衣', 108, FALSE),
    ('costume', 'garment', 'item-843164916b5d', '奇幻', 109, FALSE),
    ('costume', 'garment', 'item-c18d8f09cb26', '护甲', 110, FALSE),
    ('costume', 'garment', 'item-6c6c14a8e8e2', '居家与睡衣', 111, FALSE),
    ('costume', 'garment', 'item-7bcee9be1f39', '节庆与季节', 112, FALSE),
    ('costume', 'garment', 'item-f2e72d11b973', '偶像与舞台', 113, FALSE),
    ('costume', 'garment', 'item-1dbc3c603aa5', '洛丽塔与地雷系', 114, FALSE),
    ('costume', 'garment', 'item-ee19956a4251', '束腰', 115, FALSE),
    ('costume', 'garment', 'item-6c8a5c84a9d6', '军事与科幻', 116, FALSE),
    ('costume', 'garment', 'item-537ee404352f', '商', 117, FALSE),
    ('costume', 'garment', 'item-5fa1ff57cc2d', '男装', 118, FALSE),
    ('costume', 'garment', 'item-80fa989e6884', '汉', 119, FALSE),
    ('costume', 'garment', 'item-94409e1f00b4', '女装', 120, FALSE),
    ('costume', 'garment', 'item-6f3c05f93601', '魏晋', 121, FALSE),
    ('costume', 'garment', 'item-5ca5981535bf', '唐', 122, FALSE),
    ('costume', 'garment', 'item-197c19bb92cb', '宋', 123, FALSE),
    ('costume', 'garment', 'item-7f77f23af7b0', '元', 124, FALSE),
    ('costume', 'garment', 'item-73b972d71b0a', '明', 125, FALSE),
    ('costume', 'garment', 'item-59854abf83c9', '清', 126, FALSE),
    ('costume', 'garment', 'item-3f1b8a801ca3', '民国', 127, FALSE),
    ('costume', 'garment', 'item-fddceda4dff6', '婚服', 128, FALSE),
    ('portrait', 'type', 'front', '正脸参考', 1, FALSE),
    ('portrait', 'type', 'styled', '造型氛围', 2, FALSE),
    ('portrait', 'type', 'ai-niang', 'AI 娘化', 3, FALSE),
    ('portrait', 'hair-length', 'short', '短发', 1, FALSE),
    ('portrait', 'hair-length', 'medium', '中发', 2, FALSE),
    ('portrait', 'hair-length', 'medium-long', '中长发', 3, FALSE),
    ('portrait', 'hair-length', 'long', '长发', 4, FALSE),
    ('portrait', 'hairstyle', 'standard', '标准基础款', 1, FALSE),
    ('portrait', 'hairstyle', 'hair-8dc9b767b6f0', '层次感齐肩长波波头（薄荷米色）', 2, FALSE),
    ('portrait', 'hairstyle', 'hair-5c0acb0365ad', '单卷层次与碎发修饰（巧克力棕）', 3, FALSE),
    ('portrait', 'hairstyle', 'hair-e6d1bba52e3e', '短款狼尾头（迷你狼尾）', 4, FALSE),
    ('portrait', 'hairstyle', 'hair-b8b47efb23b4', '高层次剪×发尾染（金发）', 5, FALSE),
    ('portrait', 'hairstyle', 'hair-d3db04c67cc6', '高层次剪裁（薰衣草灰米色）', 6, FALSE),
    ('portrait', 'hairstyle', 'hair-0a69dd94ddea', '韩式流苏一刀切波波头（八字侧刘海）', 7, FALSE),
    ('portrait', 'hairstyle', 'hair-1cf701b61d6d', '韩式轻羽剪层次发', 8, FALSE),
    ('portrait', 'hairstyle', 'hair-af5816b71bed', '韩式轻羽剪层次发（灰米色）', 9, FALSE),
    ('portrait', 'hairstyle', 'hair-99a5c026c7d3', '黑亮光泽层次中长发', 10, FALSE),
    ('portrait', 'hairstyle', 'hair-5cea33b4f71d', '厚重感层次中发（法式手刷染）', 11, FALSE),
    ('portrait', 'hairstyle', 'hair-c6559e236901', '蝴蝶剪层次发（薄荷米色・空气刘海）', 12, FALSE),
    ('portrait', 'hairstyle', 'hair-06e8192d75c1', '蝴蝶剪层次发（榛果色）', 13, FALSE),
    ('portrait', 'hairstyle', 'hair-81e9f0fa7660', '酒红色轻透层次发', 14, FALSE),
    ('portrait', 'hairstyle', 'hair-0d58bf8ec4e8', '空气齐刘海・碎发层次剪', 15, FALSE),
    ('portrait', 'hairstyle', 'hair-a2cf0046f3f0', '两用刘海・单卷中发波波头', 16, FALSE),
    ('portrait', 'hairstyle', 'hair-17ae24f6955f', '两用刘海・韩式层次发', 17, FALSE),
    ('portrait', 'hairstyle', 'hair-04d97fdb7051', '螺旋卷烫短波波头（黑发）', 18, FALSE),
    ('portrait', 'hairstyle', 'hair-ebfb66229fb7', '螺旋卷烫韩式中长发', 19, FALSE),
    ('portrait', 'hairstyle', 'hair-ac550824a26f', '眉上齐刘海迷你波波头', 20, FALSE),
    ('portrait', 'hairstyle', 'hair-d5c5b7893faa', '蘑菇头短发（长刘海）', 21, FALSE),
    ('portrait', 'hairstyle', 'hair-d467d3534079', '内扣单卷波波头（薰衣草灰）', 22, FALSE),
    ('portrait', 'hairstyle', 'hair-eee2f45a8d67', '内扣单卷层次中发（柔和米色）', 23, FALSE),
    ('portrait', 'hairstyle', 'hair-ddb5578f9eeb', '蓬松密集卷烫中发', 24, FALSE),
    ('portrait', 'hairstyle', 'hair-6773d12e664d', '齐刘海直发中发', 25, FALSE),
    ('portrait', 'hairstyle', 'hair-c812f5c37708', '前长后短菱形短波波头（黑发）', 26, FALSE),
    ('portrait', 'hairstyle', 'hair-c1da8b3ec36f', '前长后短中波波头（栗子米色）', 27, FALSE),
    ('portrait', 'hairstyle', 'hair-097f1b5932a8', '浅亮奶茶灰米色中发', 28, FALSE),
    ('portrait', 'hairstyle', 'hair-797a0721c4b0', '浅亮奶茶色短波波头', 29, FALSE),
    ('portrait', 'hairstyle', 'hair-f169260dc353', '柔顺光泽直发中波波头（无刘海）', 30, FALSE),
    ('portrait', 'hairstyle', 'hair-bc3c7a7df483', '湿发感长刘海短波波头', 31, FALSE),
    ('portrait', 'hairstyle', 'hair-e82f34b53d68', '收腰感波波头（内层挑染）', 32, FALSE),
    ('portrait', 'hairstyle', 'hair-0180c929a1a1', '收腰感短发（长发尾・空气刘海）', 33, FALSE),
    ('portrait', 'hairstyle', 'hair-f67d045f70e8', '顺直中长发（有刘海・深发色）', 34, FALSE),
    ('portrait', 'hairstyle', 'hair-d5825566d213', '锁骨长层次波波头（烟灰米色）', 35, FALSE),
    ('portrait', 'hairstyle', 'hair-fee02ea518f7', '挑染圆润感短发', 36, FALSE),
    ('portrait', 'hairstyle', 'hair-d2d7ef1bcdbf', '外翘波波头（深发色）', 37, FALSE),
    ('portrait', 'hairstyle', 'hair-197be1f5ee6d', '挽耳帅气短发（无刘海）', 38, FALSE),
    ('portrait', 'hairstyle', 'hair-01e184b3ebef', '斜刘海空气感卷发', 39, FALSE),
    ('portrait', 'hairstyle', 'hair-c4596225a87c', '修颜层次短波波头', 40, FALSE),
    ('portrait', 'hairstyle', 'hair-9b9a3508198f', '修颜层次中长发（奶茶米色）', 41, FALSE),
    ('portrait', 'hairstyle', 'hair-1205384dd1ba', '一刀切外翘中长波波头', 42, FALSE),
    ('portrait', 'hairstyle', 'hair-cb8443b86bd7', '一刀切直发波波头（无刘海）', 43, FALSE),
    ('portrait', 'hairstyle', 'hair-3307e327d255', '圆润短波波头（空气刘海・深棕色）', 44, FALSE),
    ('portrait', 'hairstyle', 'hair-6fd9a7b8795a', '长款狼尾头（水母头）', 45, FALSE),
    ('portrait', 'hairstyle', 'hair-86db335ef6b9', '中长狼尾卷发', 46, FALSE),
    ('portrait', 'hairstyle', 'hair-6faf7b321912', '中长狼尾头（樱桃红）', 47, FALSE),
    ('portrait', 'hairstyle', 'hair-494f65d9205d', '自然微卷迷你波波头', 48, FALSE),
    ('portrait', 'hairstyle', 'hair-7a66ff46fc8c', '自然微卷中发（电棒卷风）', 49, FALSE),
    ('portrait', 'hairstyle', 'hair-46122467a3b7', '自然微卷中长发', 50, FALSE),
    ('portrait', 'hairstyle', 'hair-5dd97591537b', 'S型收腰中长发（透明感发色）', 51, FALSE)
ON DUPLICATE KEY UPDATE
    label = VALUES(label),
    sort_order = VALUES(sort_order),
    content_sensitive = VALUES(content_sensitive);
