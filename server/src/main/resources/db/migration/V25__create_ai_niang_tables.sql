-- V25: 创建「AI 娘化」专题角色档案、角色图片及二创合集三张业务表

CREATE TABLE IF NOT EXISTS tbl_ai_niang_character (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY COMMENT '角色主键 ID',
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
    UNIQUE KEY uk_ai_niang_char_slug (slug),
    KEY idx_ai_niang_char_sort (published, sort_order, id),
    KEY idx_ai_niang_char_ref (ref_item_id)
) DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci COMMENT = 'AI 娘化专题角色档案表';

CREATE TABLE IF NOT EXISTS tbl_ai_niang_image (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY COMMENT '图片主键 ID',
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
    CONSTRAINT fk_ai_niang_image_char FOREIGN KEY (character_id) REFERENCES tbl_ai_niang_character (id) ON DELETE CASCADE,
    KEY idx_ai_niang_image_char_sort (character_id, sort_order, id)
) DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci COMMENT = 'AI 娘化专题角色多图素材表';

CREATE TABLE IF NOT EXISTS tbl_ai_niang_fanwork (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY COMMENT '二创作品主键 ID',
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
    UNIQUE KEY uk_ai_niang_fanwork_hash (url_hash),
    KEY idx_ai_niang_fanwork_sort (published, sort_order, id),
    KEY idx_ai_niang_fanwork_collection (collection_name)
) DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci COMMENT = 'AI 娘化专题二创作品合集表';
