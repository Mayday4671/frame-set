-- =============================================================================
-- V22: 为全库所有业务表、会话表及字段补齐中文 COMMENT 注释
-- 说明：独立作为新版本迁移执行，不修改已存在的 V1–V21 文件以保证 Flyway 校验和兼容；
--       所有 MODIFY COLUMN 严格保留原有数据类型、字符集、排序规则、空值与默认值约束。
-- =============================================================================

-- 1. 作品分类字典表
ALTER TABLE category
    COMMENT = '作品分类字典表',
    MODIFY COLUMN id BIGINT NOT NULL AUTO_INCREMENT COMMENT '分类主键 ID',
    MODIFY COLUMN slug VARCHAR(80) NOT NULL COMMENT '分类唯一编码（URL/筛选标识）',
    MODIFY COLUMN name VARCHAR(100) NOT NULL COMMENT '分类中文展示名称',
    MODIFY COLUMN sort_order INT NOT NULL DEFAULT 0 COMMENT '排序权重（越小越靠前）',
    MODIFY COLUMN enabled BOOLEAN NOT NULL DEFAULT TRUE COMMENT '是否启用（停用后前台筛选与新增不可选）';

-- 2. 创作模型字典表
ALTER TABLE model_dict
    COMMENT = 'AI 创作模型字典表',
    MODIFY COLUMN id BIGINT NOT NULL AUTO_INCREMENT COMMENT '模型主键 ID',
    MODIFY COLUMN slug VARCHAR(80) NOT NULL COMMENT '模型唯一编码',
    MODIFY COLUMN name VARCHAR(100) NOT NULL COMMENT '模型展示名称',
    MODIFY COLUMN sort_order INT NOT NULL DEFAULT 0 COMMENT '排序权重（越小越靠前）',
    MODIFY COLUMN enabled BOOLEAN NOT NULL DEFAULT TRUE COMMENT '是否启用';

-- 3. 作品标签字典表
ALTER TABLE tag
    COMMENT = '作品标签字典表',
    MODIFY COLUMN id BIGINT NOT NULL AUTO_INCREMENT COMMENT '标签主键 ID',
    MODIFY COLUMN slug VARCHAR(80) NOT NULL COMMENT '标签唯一编码',
    MODIFY COLUMN name VARCHAR(100) NOT NULL COMMENT '标签展示名称',
    MODIFY COLUMN sort_order INT NOT NULL DEFAULT 0 COMMENT '排序权重（越小越靠前）',
    MODIFY COLUMN enabled BOOLEAN NOT NULL DEFAULT TRUE COMMENT '是否启用';

-- 4. 作品来源字典表
ALTER TABLE source_dict
    COMMENT = '作品来源渠道字典表',
    MODIFY COLUMN slug VARCHAR(80) CHARACTER SET ascii NOT NULL COMMENT '来源唯一编码（主键）',
    MODIFY COLUMN name VARCHAR(180) NOT NULL COMMENT '来源展示名称',
    MODIFY COLUMN sort_order INT NOT NULL DEFAULT 0 COMMENT '排序权重（越小越靠前）',
    MODIFY COLUMN enabled BOOLEAN NOT NULL DEFAULT TRUE COMMENT '是否启用';

-- 5. 素材导入批次表
ALTER TABLE import_batch
    COMMENT = '后台素材批量导入批次记录表',
    MODIFY COLUMN id BIGINT NOT NULL AUTO_INCREMENT COMMENT '批次主键 ID',
    MODIFY COLUMN fingerprint CHAR(64) CHARACTER SET ascii NOT NULL COMMENT '清单与附件内容的 SHA-256 幂等指纹',
    MODIFY COLUMN source_key VARCHAR(80) CHARACTER SET ascii NOT NULL COMMENT '本批导入来源字典编码',
    MODIFY COLUMN source_name VARCHAR(180) NOT NULL COMMENT '本批导入来源名称快照',
    MODIFY COLUMN total_cases INT NOT NULL COMMENT '清单内声明的案例总条数',
    MODIFY COLUMN imported_cases INT NOT NULL DEFAULT 0 COMMENT '实际新增入库的案例条数（不含重复跳过）',
    MODIFY COLUMN complete BOOLEAN NOT NULL DEFAULT FALSE COMMENT '批次是否已完成全部入库提交',
    MODIFY COLUMN created_by VARCHAR(48) NOT NULL COMMENT '执行导入的管理员用户名',
    MODIFY COLUMN created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) COMMENT '批次创建时间';

-- 6. 图库案例与纯提示词主表
ALTER TABLE prompt_case
    COMMENT = '公开图库案例与纯提示词主表',
    MODIFY COLUMN id BIGINT NOT NULL AUTO_INCREMENT COMMENT '案例主键 ID',
    MODIFY COLUMN slug VARCHAR(120) NOT NULL COMMENT '案例唯一 URL 标识',
    MODIFY COLUMN title VARCHAR(180) NOT NULL COMMENT '案例标题',
    MODIFY COLUMN category_id BIGINT NOT NULL COMMENT '所属分类 ID（关联 category.id）',
    MODIFY COLUMN model_id BIGINT NULL COMMENT '所属模型 ID（关联 model_dict.id，可为空）',
    MODIFY COLUMN source_name VARCHAR(180) NOT NULL COMMENT '原始来源名称快照',
    MODIFY COLUMN source_url VARCHAR(2048) NULL COMMENT '原始发布页面链接',
    MODIFY COLUMN author_name VARCHAR(180) NULL COMMENT '原作者名称或账号句柄',
    MODIFY COLUMN original_prompt TEXT NOT NULL COMMENT '提示词原文',
    MODIFY COLUMN original_language VARCHAR(35) NOT NULL COMMENT '提示词原文语言代码（如 en、zh-CN）',
    MODIFY COLUMN chinese_prompt TEXT NULL COMMENT '提示词中文译文（可为空）',
    MODIFY COLUMN status VARCHAR(20) NOT NULL DEFAULT 'DRAFT' COMMENT '发布状态（DRAFT/PUBLISHED/UNPUBLISHED，兼容历史状态）',
    MODIFY COLUMN published_at DATETIME(6) NULL COMMENT '上架发布时间（已上架状态不可为空）',
    MODIFY COLUMN popularity INT NOT NULL DEFAULT 0 COMMENT '热度排序权重值',
    MODIFY COLUMN demo BOOLEAN NOT NULL DEFAULT FALSE COMMENT '是否为本地演示样例数据',
    MODIFY COLUMN source_key VARCHAR(80) CHARACTER SET ascii NULL COMMENT '导入或录入时的来源字典编码',
    MODIFY COLUMN external_id VARCHAR(150) COLLATE utf8mb4_bin NULL COMMENT '来源平台内的外部唯一编号（用于导入去重）',
    MODIFY COLUMN rights_license VARCHAR(150) NULL COMMENT '版权许可协议说明',
    MODIFY COLUMN rights_evidence_url VARCHAR(2048) NULL COMMENT '授权证明页面链接',
    MODIFY COLUMN import_batch_id BIGINT NULL COMMENT '所属导入批次 ID（手动录入为空）',
    MODIFY COLUMN test_only BOOLEAN NOT NULL DEFAULT FALSE COMMENT '历史本地测试隔离标记（保留兼容列）',
    MODIFY COLUMN source_override_key VARCHAR(80) CHARACTER SET ascii NULL COMMENT '后台人工改派后的来源字典编码覆盖值',
    MODIFY COLUMN source_dict_key VARCHAR(80) CHARACTER SET ascii
        GENERATED ALWAYS AS (
            COALESCE(source_override_key, source_key, CONVERT(CONCAT('legacy:', SHA2(source_name, 256)) USING ascii))
        ) VIRTUAL COMMENT '有效来源字典编码（虚拟生成列：依次取覆盖来源、导入来源或历史来源名哈希）',
    MODIFY COLUMN prompt_only BOOLEAN NOT NULL DEFAULT FALSE COMMENT '是否为纯提示词条目（true 表示无配图）';

-- 7. 案例与标签多对多关联表
ALTER TABLE prompt_case_tag
    COMMENT = '案例与标签关联表',
    MODIFY COLUMN case_id BIGINT NOT NULL COMMENT '案例 ID（关联 prompt_case.id）',
    MODIFY COLUMN tag_id BIGINT NOT NULL COMMENT '标签 ID（关联 tag.id）';

-- 8. 案例配图及逐图提示词表
ALTER TABLE prompt_media
    COMMENT = '案例关联图片与逐图提示词表',
    MODIFY COLUMN case_id BIGINT NOT NULL COMMENT '所属案例 ID（关联 prompt_case.id）',
    MODIFY COLUMN position INT NOT NULL COMMENT '图片在案例中的展示顺序（从 1 开始）',
    MODIFY COLUMN storage_key VARCHAR(500) NULL COMMENT '本地磁盘存储键（与 remote_url 二选一）',
    MODIFY COLUMN mime_type VARCHAR(50) NULL COMMENT '本地图片 MIME 类型（如 image/jpeg、image/png）',
    MODIFY COLUMN width INT NOT NULL COMMENT '图片像素宽度',
    MODIFY COLUMN height INT NOT NULL COMMENT '图片像素高度',
    MODIFY COLUMN alt_text VARCHAR(180) NOT NULL COMMENT '图片替代文本（无障碍描述）',
    MODIFY COLUMN original_prompt TEXT NULL COMMENT '单图专属提示词原文（为空时继承主表提示词）',
    MODIFY COLUMN original_language VARCHAR(35) NULL COMMENT '单图提示词原文语言代码',
    MODIFY COLUMN chinese_prompt TEXT NULL COMMENT '单图专属提示词中文译文',
    MODIFY COLUMN remote_url VARCHAR(2048) NULL COMMENT '远程 HTTPS 图片直链（与 storage_key 二选一）';

-- 9. 案例审核与上下架操作日志表
ALTER TABLE review_record
    COMMENT = '案例上下架与审核操作日志表',
    MODIFY COLUMN id BIGINT NOT NULL AUTO_INCREMENT COMMENT '日志主键 ID',
    MODIFY COLUMN case_id BIGINT NOT NULL COMMENT '关联案例 ID（关联 prompt_case.id）',
    MODIFY COLUMN action VARCHAR(20) NOT NULL COMMENT '执行的操作动作（publish/withdraw 等）',
    MODIFY COLUMN note VARCHAR(1000) NULL COMMENT '操作备注说明',
    MODIFY COLUMN reviewed_by VARCHAR(48) NOT NULL COMMENT '执行操作的管理员用户名',
    MODIFY COLUMN created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) COMMENT '操作发生时间';

-- 10. 用户问题与版权反馈表
ALTER TABLE feedback
    COMMENT = '前台作品问题与版权反馈记录表',
    MODIFY COLUMN id BIGINT NOT NULL AUTO_INCREMENT COMMENT '反馈主键 ID',
    MODIFY COLUMN case_id BIGINT NOT NULL COMMENT '关联案例 ID（关联 prompt_case.id）',
    MODIFY COLUMN kind VARCHAR(20) NOT NULL COMMENT '反馈类型（INCORRECT/RIGHTS/OTHER）',
    MODIFY COLUMN message VARCHAR(1200) NOT NULL COMMENT '用户填写的反馈详情',
    MODIFY COLUMN status VARCHAR(20) NOT NULL DEFAULT 'OPEN' COMMENT '处理状态（OPEN 待处理 / RESOLVED 已解决）',
    MODIFY COLUMN created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) COMMENT '提交时间',
    MODIFY COLUMN resolved_by VARCHAR(48) NULL COMMENT '处理该反馈的管理员用户名',
    MODIFY COLUMN resolved_at DATETIME(6) NULL COMMENT '标记为已解决的时间';

-- 11. 后台管理员账号表
ALTER TABLE admin_user
    COMMENT = '管理后台管理员账号表',
    MODIFY COLUMN id BIGINT NOT NULL AUTO_INCREMENT COMMENT '管理员主键 ID',
    MODIFY COLUMN username VARCHAR(48) CHARACTER SET ascii COLLATE ascii_bin NOT NULL COMMENT '管理员登录用户名（区分大小写）',
    MODIFY COLUMN password_hash VARCHAR(100) CHARACTER SET ascii NOT NULL COMMENT 'BCrypt 密码哈希',
    MODIFY COLUMN enabled BOOLEAN NOT NULL DEFAULT TRUE COMMENT '账号是否启用',
    MODIFY COLUMN created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) COMMENT '账号创建时间';

-- 12. 后台双令牌签名密钥表（单例行）
ALTER TABLE admin_auth_key
    COMMENT = '后台 JWT 与 Refresh Token 签名密钥表（固定单行 id=1）',
    MODIFY COLUMN id TINYINT NOT NULL COMMENT '固定单例主键（恒为 1）',
    MODIFY COLUMN signing_key BINARY(32) NOT NULL COMMENT 'Access JWT HS256 签名密钥（32 字节随机数）',
    MODIFY COLUMN refresh_key BINARY(32) NOT NULL COMMENT 'Refresh Token HMAC-SHA256 派生密钥（32 字节随机数）';

-- 13. 后台刷新令牌授权会话表
ALTER TABLE admin_auth_grant
    COMMENT = '后台管理员无状态刷新令牌授权会话表',
    MODIFY COLUMN id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL COMMENT '授权会话 UUID（对应 JWT sid）',
    MODIFY COLUMN username VARCHAR(48) CHARACTER SET ascii COLLATE ascii_bin NOT NULL COMMENT '所属管理员用户名（关联 admin_user.username）',
    MODIFY COLUMN generation BIGINT NOT NULL COMMENT '当前刷新令牌轮换代次（每次续期递增）',
    MODIFY COLUMN previous_valid_until BIGINT NOT NULL COMMENT '上一代令牌并发续期宽限截止时间戳（毫秒）',
    MODIFY COLUMN expires_at BIGINT NOT NULL COMMENT '授权闲置过期时间戳（毫秒）';

-- 14. 前台站点用户表
ALTER TABLE site_user
    COMMENT = '前台站点注册用户账号与资料表',
    MODIFY COLUMN id BIGINT NOT NULL AUTO_INCREMENT COMMENT '用户主键 ID',
    MODIFY COLUMN email VARCHAR(254) NOT NULL COMMENT '归一化后的绑定邮箱（全局唯一）',
    MODIFY COLUMN password_hash VARCHAR(100) NULL COMMENT 'BCrypt 密码哈希（仅 Google 登录用户可为空）',
    MODIFY COLUMN google_subject VARCHAR(255) COLLATE utf8mb4_bin NULL COMMENT 'Google OIDC 账号唯一标识 sub',
    MODIFY COLUMN enabled BOOLEAN NOT NULL DEFAULT TRUE COMMENT '账号是否正常启用',
    MODIFY COLUMN session_version INT NOT NULL DEFAULT 0 COMMENT '会话版本号（停用账号时递增以立即踢出旧会话）',
    MODIFY COLUMN created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) COMMENT '账号注册时间',
    MODIFY COLUMN display_name VARCHAR(40) NULL COMMENT '用户自定义昵称',
    MODIFY COLUMN bio VARCHAR(160) NOT NULL DEFAULT '' COMMENT '用户个人简介',
    MODIFY COLUMN avatar_bytes MEDIUMBLOB NULL COMMENT '重编码后的 384x384 自定义 JPEG 头像二进制数据',
    MODIFY COLUMN avatar_version BIGINT NOT NULL DEFAULT 0 COMMENT '自定义头像版本号（用于刷新头像缓存）',
    MODIFY COLUMN google_avatar_url VARCHAR(2048) NULL COMMENT 'Google 账号头像链接',
    MODIFY COLUMN show_google_avatar BOOLEAN NOT NULL DEFAULT TRUE COMMENT '未上传自定义头像时是否展示 Google 头像';

-- 15. 用户作品案例收藏表
ALTER TABLE site_user_favorite
    COMMENT = '前台用户作品案例收藏关联表',
    MODIFY COLUMN user_id BIGINT NOT NULL COMMENT '用户 ID（关联 site_user.id）',
    MODIFY COLUMN case_id BIGINT NOT NULL COMMENT '收藏的作品案例 ID（关联 prompt_case.id）',
    MODIFY COLUMN saved_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) COMMENT '收藏时间';

-- 16. 参考图库素材主表
ALTER TABLE reference_item
    COMMENT = '参考图库素材主表（动作 pose / 服装 costume / 人像 portrait）',
    MODIFY COLUMN id BIGINT NOT NULL AUTO_INCREMENT COMMENT '参考素材主键 ID',
    MODIFY COLUMN library VARCHAR(12) CHARACTER SET ascii NOT NULL COMMENT '所属参考图库类型（pose/costume/portrait）',
    MODIFY COLUMN source_key VARCHAR(80) CHARACTER SET ascii NOT NULL COMMENT '来源渠道编码',
    MODIFY COLUMN external_id VARCHAR(180) COLLATE utf8mb4_bin NOT NULL COMMENT '来源平台内的外部唯一编号',
    MODIFY COLUMN title VARCHAR(180) NOT NULL COMMENT '素材标题',
    MODIFY COLUMN description VARCHAR(1200) NULL COMMENT '素材补充说明',
    MODIFY COLUMN prompt TEXT NULL COMMENT '关联参考提示词文本',
    MODIFY COLUMN source_name VARCHAR(180) NOT NULL COMMENT '来源展示名称',
    MODIFY COLUMN source_url VARCHAR(2048) NOT NULL COMMENT '原始来源页面链接',
    MODIFY COLUMN author VARCHAR(180) NULL COMMENT '原作者名称',
    MODIFY COLUMN license VARCHAR(180) NULL COMMENT '版权授权协议说明',
    MODIFY COLUMN content_sensitive BOOLEAN NOT NULL DEFAULT FALSE COMMENT '是否为敏感素材（安全模式下自动隐藏）',
    MODIFY COLUMN popularity_rank INT NULL COMMENT '热门榜单名次（仅上榜项有值，1–10）',
    MODIFY COLUMN published BOOLEAN NOT NULL DEFAULT FALSE COMMENT '是否已公开发布',
    MODIFY COLUMN created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) COMMENT '创建时间',
    MODIFY COLUMN updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6) COMMENT '最近更新时间';

-- 17. 参考素材多视角/变体图片表
ALTER TABLE reference_image
    COMMENT = '参考素材关联图片表（支持多视角与白模/深度图等变体）',
    MODIFY COLUMN item_id BIGINT NOT NULL COMMENT '所属参考素材 ID（关联 reference_item.id）',
    MODIFY COLUMN position INT NOT NULL COMMENT '图片顺序（从 1 开始）',
    MODIFY COLUMN url VARCHAR(2048) NOT NULL COMMENT '高清原图访问链接',
    MODIFY COLUMN thumbnail_url VARCHAR(2048) NULL COMMENT '列表缩略图链接',
    MODIFY COLUMN variant VARCHAR(12) CHARACTER SET ascii NOT NULL COMMENT '图像变体类型（reference/mannequin/depth）',
    MODIFY COLUMN camera_view VARCHAR(24) CHARACTER SET ascii NULL COMMENT '机位视角（front/top/low/side/three-quarter/back）',
    MODIFY COLUMN alt VARCHAR(180) NULL COMMENT '图片替代文本',
    MODIFY COLUMN width INT NULL COMMENT '图片像素宽度',
    MODIFY COLUMN height INT NULL COMMENT '图片像素高度';

-- 18. 参考图库筛选字典表
ALTER TABLE reference_facet
    COMMENT = '参考图库筛选标签与来源字典表',
    MODIFY COLUMN id BIGINT NOT NULL AUTO_INCREMENT COMMENT '字典主键 ID',
    MODIFY COLUMN library VARCHAR(12) CHARACTER SET ascii NOT NULL COMMENT '所属参考图库（pose/costume/portrait）',
    MODIFY COLUMN group_key VARCHAR(32) CHARACTER SET ascii NOT NULL COMMENT '筛选维度分组编码（如 body、action、category、source）',
    MODIFY COLUMN value_key VARCHAR(80) CHARACTER SET ascii NOT NULL COMMENT '筛选值编码',
    MODIFY COLUMN label VARCHAR(100) NOT NULL COMMENT '筛选值中文展示文案',
    MODIFY COLUMN sort_order SMALLINT UNSIGNED NOT NULL DEFAULT 9999 COMMENT '排序权重（越小越靠前）',
    MODIFY COLUMN enabled BOOLEAN NOT NULL DEFAULT TRUE COMMENT '是否启用',
    MODIFY COLUMN content_sensitive BOOLEAN NOT NULL DEFAULT FALSE COMMENT '是否标记为敏感标签（动作库命中后联动隐藏）';

-- 19. 参考素材与筛选字典关联表
ALTER TABLE reference_item_facet
    COMMENT = '参考素材与筛选字典多对多关联表',
    MODIFY COLUMN item_id BIGINT NOT NULL COMMENT '参考素材 ID（关联 reference_item.id）',
    MODIFY COLUMN facet_id BIGINT NOT NULL COMMENT '筛选字典 ID（关联 reference_facet.id）';

-- 20. 用户参考素材收藏表
ALTER TABLE site_user_reference_favorite
    COMMENT = '前台用户参考素材收藏关联表',
    MODIFY COLUMN user_id BIGINT NOT NULL COMMENT '用户 ID（关联 site_user.id）',
    MODIFY COLUMN reference_item_id BIGINT NOT NULL COMMENT '收藏的参考素材 ID（关联 reference_item.id）',
    MODIFY COLUMN image_url VARCHAR(2048) NULL COMMENT '收藏时选中的具体视角图片 URL（可选）',
    MODIFY COLUMN saved_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) COMMENT '收藏时间';

-- 21. 用户角色合成组合收藏表
ALTER TABLE site_user_character_recipe
    COMMENT = '前台用户 AI 角色合成台组合配方收藏表',
    MODIFY COLUMN id BIGINT NOT NULL AUTO_INCREMENT COMMENT '组合主键 ID',
    MODIFY COLUMN user_id BIGINT NOT NULL COMMENT '所属用户 ID（关联 site_user.id）',
    MODIFY COLUMN name VARCHAR(120) NOT NULL COMMENT '组合自定义名称',
    MODIFY COLUMN portrait_item_id BIGINT NULL COMMENT '人像槽位参考素材 ID',
    MODIFY COLUMN portrait_image_url VARCHAR(2048) NULL COMMENT '人像槽位选中的视角图 URL',
    MODIFY COLUMN costume_item_id BIGINT NULL COMMENT '服装槽位参考素材 ID',
    MODIFY COLUMN costume_image_url VARCHAR(2048) NULL COMMENT '服装槽位选中的视角图 URL',
    MODIFY COLUMN pose_item_id BIGINT NULL COMMENT '姿势槽位参考素材 ID',
    MODIFY COLUMN pose_image_url VARCHAR(2048) NULL COMMENT '姿势槽位选中的视角图 URL',
    MODIFY COLUMN style_key VARCHAR(32) CHARACTER SET ascii NOT NULL DEFAULT 'realistic' COMMENT '选中的生图画风预设编码',
    MODIFY COLUMN custom_prompt TEXT NULL COMMENT '用户手动编辑的自定义提示词（为空则按槽位自动生成）',
    MODIFY COLUMN created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) COMMENT '创建时间',
    MODIFY COLUMN updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6) COMMENT '最近更新时间';

-- 22. 全局系统配置表
ALTER TABLE system_setting
    COMMENT = '全局系统配置键值对表',
    MODIFY COLUMN setting_key VARCHAR(80) CHARACTER SET ascii NOT NULL COMMENT '配置项唯一键（主键）',
    MODIFY COLUMN setting_group VARCHAR(40) CHARACTER SET ascii NOT NULL COMMENT '所属配置分组标识',
    MODIFY COLUMN value_type VARCHAR(16) CHARACTER SET ascii NOT NULL COMMENT '值类型（BOOLEAN/INTEGER/STRING/SELECT）',
    MODIFY COLUMN setting_value TEXT NOT NULL COMMENT '持久化配置值',
    MODIFY COLUMN updated_by VARCHAR(48) NULL COMMENT '最近修改该配置项的管理员用户名',
    MODIFY COLUMN updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6) COMMENT '最近修改时间';

-- 23. Spring Session JDBC 持久化会话主表与属性表
ALTER TABLE SPRING_SESSION
    COMMENT = 'Spring Session JDBC 持久化用户会话主表',
    MODIFY COLUMN PRIMARY_ID CHAR(36) NOT NULL COMMENT '会话内部主键 UUID',
    MODIFY COLUMN SESSION_ID CHAR(36) NOT NULL COMMENT '浏览器 Cookie 对应的外部会话 ID',
    MODIFY COLUMN CREATION_TIME BIGINT NOT NULL COMMENT '会话创建时间戳（毫秒）',
    MODIFY COLUMN LAST_ACCESS_TIME BIGINT NOT NULL COMMENT '最近访问时间戳（毫秒）',
    MODIFY COLUMN MAX_INACTIVE_INTERVAL INT NOT NULL COMMENT '最大非活跃过期时长（秒）',
    MODIFY COLUMN EXPIRY_TIME BIGINT NOT NULL COMMENT '预计过期时间戳（毫秒）',
    MODIFY COLUMN PRINCIPAL_NAME VARCHAR(100) NULL COMMENT '已认证主体标识';

ALTER TABLE SPRING_SESSION_ATTRIBUTES
    COMMENT = 'Spring Session JDBC 会话属性键值对表',
    MODIFY COLUMN SESSION_PRIMARY_ID CHAR(36) NOT NULL COMMENT '所属会话主表主键（关联 SPRING_SESSION.PRIMARY_ID）',
    MODIFY COLUMN ATTRIBUTE_NAME VARCHAR(200) NOT NULL COMMENT '会话属性名称（如安全上下文、CSRF 令牌）',
    MODIFY COLUMN ATTRIBUTE_BYTES BLOB NOT NULL COMMENT 'Java 序列化后的会话属性值字节流';
