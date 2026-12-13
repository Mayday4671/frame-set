-- =============================================================================
-- FrameSet（帧集）建库建表最终脚本（全量 29 张表，等效 V1 ~ V5，开箱即用）
-- 适用数据库：MariaDB 11.x（推荐 11.8+） / MySQL 8.0+
-- 字符集：utf8mb4 / utf8mb4_unicode_ci
--
-- 使用方式：
--   方式一（命令行直接导入）：
--     mariadb -h 127.0.0.1 -P 3307 -u root -p < scripts/01_schema.sql
--     mariadb -h 127.0.0.1 -P 3307 -u root -p < scripts/02_default_data.sql
--   方式二（Navicat / DataGrip / DBeaver）：
--     依次运行 scripts/01_schema.sql 与 scripts/02_default_data.sql 即可。
--
-- 与后端 Flyway 配合说明：
--   1. 若直接启动 Spring Boot 连接空库，Flyway 会自动执行 V1 ~ V5 迁移脚本，无需手动跑本文件；
--   2. 若已手工执行本目录脚本完成建库，请在启动后端时配置以下任一方式避免 Flyway 重复执行：
--        - 方式 A（推荐，便于后续 V6+ 增量迁移）：
--          SPRING_FLYWAY_BASELINE_ON_MIGRATE=true
--          SPRING_FLYWAY_BASELINE_VERSION=5
--        - 方式 B（完全关闭 Flyway 自动迁移）：
--          SPRING_FLYWAY_ENABLED=false
--   3. 初始管理员账号由后端环境变量 FRAMESET_ADMIN_USERNAME / FRAMESET_ADMIN_PASSWORD 启动时自动引导创建。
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
-- 八、后台合成台云盘同步域（tbl_studio_*）
-- =============================================================================

CREATE TABLE IF NOT EXISTS tbl_studio_drive_upload (
    case_id BIGINT NOT NULL COMMENT '关联案例 ID（tbl_case_item.id，主键）',
    folder_id VARCHAR(128) CHARACTER SET ascii COLLATE ascii_bin NOT NULL COMMENT '目标 Google 云盘文件夹 ID',
    storage_key VARCHAR(500) NOT NULL COMMENT '待上传图片的本地媒体存储键',
    mime_type VARCHAR(50) NOT NULL COMMENT '待上传图片的 MIME 类型（image/png 或 image/jpeg）',
    file_name VARCHAR(200) NOT NULL COMMENT '上传到 Google 云盘后的目标文件名',
    drive_file_id VARCHAR(128) CHARACTER SET ascii COLLATE ascii_bin NULL COMMENT '同步成功后 Google 云盘返回的文件 ID',
    state VARCHAR(16) CHARACTER SET ascii NOT NULL DEFAULT 'pending' COMMENT '任务状态（pending 待上传 / synced 已同步 / failed 失败）',
    attempts INT NOT NULL DEFAULT 0 COMMENT '已尝试上传次数',
    try_after DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) COMMENT '下次允许拉取重试的时间（指数退避）',
    lease_token CHAR(36) CHARACTER SET ascii NULL COMMENT '当前执行节点的租约令牌 UUID',
    lease_until DATETIME(6) NULL COMMENT '当前上传租约的过期时间',
    error_message VARCHAR(200) NULL COMMENT '最近一次上传失败的中文错误摘要',
    PRIMARY KEY (case_id),
    KEY idx_studio_drive_queue (folder_id, state, try_after, case_id),
    CONSTRAINT fk_studio_drive_case FOREIGN KEY (case_id) REFERENCES tbl_case_item(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci COMMENT = '后台 AI 合成台生成壁纸同步至 Google 云盘的异步上传队列';

CREATE TABLE IF NOT EXISTS tbl_studio_drive_authorization (
    setup_id CHAR(43) CHARACTER SET ascii COLLATE ascii_bin NOT NULL COMMENT '授权会话唯一标识（对应 HttpOnly Cookie，主键）',
    administrator VARCHAR(100) COLLATE utf8mb4_bin NOT NULL COMMENT '发起授权的管理员用户名',
    phase VARCHAR(12) CHARACTER SET ascii NOT NULL COMMENT '授权阶段（authorize 待回调 / choose 待选文件夹）',
    sealed_data TEXT NOT NULL COMMENT 'AES-GCM 加密封装的 PKCE 校验码或临时令牌数据',
    expires_at DATETIME(6) NOT NULL COMMENT '临时授权记录过期时间',
    PRIMARY KEY (setup_id),
    KEY idx_studio_drive_authorization_expiry (expires_at)
) ENGINE=InnoDB DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci COMMENT = '后台 Google 云盘 OAuth 授权握手临时状态暂存表';
