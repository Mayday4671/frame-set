-- 原型自带的矢量插图与合成提示词，仅供独立 demo 数据库使用。

INSERT INTO category (slug, name, sort_order) VALUES
    ('portrait', '人像摄影', 1),
    ('landscape', '风景', 2),
    ('product', '产品设计', 3),
    ('concept', '概念艺术', 4),
    ('illustration', '动漫插画', 5),
    ('architecture', '建筑空间', 6)
ON DUPLICATE KEY UPDATE id = id;

INSERT INTO model_dict (slug, name) VALUES
    ('demo-a', '示例模型 A'),
    ('demo-b', '示例模型 B'),
    ('demo-c', '示例模型 C')
ON DUPLICATE KEY UPDATE id = id;

INSERT INTO tag (slug, name) VALUES
    ('atmosphere', '氛围感'),
    ('composition', '精致构图')
ON DUPLICATE KEY UPDATE id = id;

INSERT INTO prompt_case (slug, title, category_id, model_id, source_name, original_prompt,
                         original_language, chinese_prompt, status, published_at, popularity, demo)
SELECT 'rain-portrait', '雨夜街角', cat.id, mo.id, '帧集本地演示', 'A young woman glances back on a rainy street at night. Indigo and warm orange backlighting, neon reflections, raindrops, and soft film grain.', 'en', '靛蓝与暖橙的逆光，雨夜街道上回望的年轻女士，镜头捕捉水珠与霓虹反射，柔和胶片颗粒。', 'PUBLISHED', '2026-12-02 09:01:00', 36, 1
FROM category cat LEFT JOIN model_dict mo ON mo.slug = 'demo-b'
WHERE cat.slug = 'portrait'
ON DUPLICATE KEY UPDATE prompt_case.id = prompt_case.id;

INSERT INTO prompt_media (case_id, position, storage_key, mime_type, width, height, alt_text,
                          original_prompt, original_language, chinese_prompt)
SELECT c.id, 1, 'rain-portrait.svg', 'image/svg+xml', 720, 960, '雨夜街角', NULL, NULL, NULL
FROM prompt_case c WHERE c.slug = 'rain-portrait'
ON DUPLICATE KEY UPDATE prompt_media.position = prompt_media.position;

INSERT INTO prompt_media (case_id, position, storage_key, mime_type, width, height, alt_text,
                          original_prompt, original_language, chinese_prompt)
SELECT c.id, 2, 'silver-sea.svg', 'image/svg+xml', 720, 1000, '夏末海风', 'A portrait by the sea at the end of summer, with cool coastal light and warm peach tones.', 'en', '海边傍晚的年轻女士，风吹过发梢，清澈蓝色海面与低角度夕阳，宽松日常时装。'
FROM prompt_case c WHERE c.slug = 'rain-portrait'
ON DUPLICATE KEY UPDATE prompt_media.position = prompt_media.position;

INSERT INTO prompt_case (slug, title, category_id, model_id, source_name, original_prompt,
                         original_language, chinese_prompt, status, published_at, popularity, demo)
SELECT 'jade-mountain', '云间青岚', cat.id, mo.id, '帧集本地演示', '层叠青山与流动的云雾，远处暖光从山脊升起，留白与东方水墨层次，细腻的自然质感。', 'zh-CN', NULL, 'PUBLISHED', '2026-12-01 09:02:00', 49, 1
FROM category cat LEFT JOIN model_dict mo ON mo.slug = 'demo-c'
WHERE cat.slug = 'landscape'
ON DUPLICATE KEY UPDATE prompt_case.id = prompt_case.id;

INSERT INTO prompt_media (case_id, position, storage_key, mime_type, width, height, alt_text,
                          original_prompt, original_language, chinese_prompt)
SELECT c.id, 1, 'jade-mountain.svg', 'image/svg+xml', 840, 640, '云间青岚', NULL, NULL, NULL
FROM prompt_case c WHERE c.slug = 'jade-mountain'
ON DUPLICATE KEY UPDATE prompt_media.position = prompt_media.position;

INSERT INTO prompt_case (slug, title, category_id, model_id, source_name, original_prompt,
                         original_language, chinese_prompt, status, published_at, popularity, demo)
SELECT 'amber-room', '午后橙调', cat.id, mo.id, '帧集本地演示', '暖橙色摄影棚，简洁的陶瓷香水瓶，漫射自然光与克制构图，精致商业静物摄影。', 'zh-CN', NULL, 'PUBLISHED', '2026-12-02 09:03:00', 62, 1
FROM category cat LEFT JOIN model_dict mo ON mo.slug = 'demo-a'
WHERE cat.slug = 'product'
ON DUPLICATE KEY UPDATE prompt_case.id = prompt_case.id;

INSERT INTO prompt_media (case_id, position, storage_key, mime_type, width, height, alt_text,
                          original_prompt, original_language, chinese_prompt)
SELECT c.id, 1, 'amber-room.svg', 'image/svg+xml', 720, 900, '午后橙调', NULL, NULL, NULL
FROM prompt_case c WHERE c.slug = 'amber-room'
ON DUPLICATE KEY UPDATE prompt_media.position = prompt_media.position;

INSERT INTO prompt_case (slug, title, category_id, model_id, source_name, original_prompt,
                         original_language, chinese_prompt, status, published_at, popularity, demo)
SELECT 'blue-orbit', '静谧轨道', cat.id, mo.id, '帧集本地演示', '深蓝色宇宙中的静谧环形装置，遥远行星，星光与冰冷材质，空间层次丰富。', 'zh-CN', NULL, 'PUBLISHED', '2026-12-01 09:04:00', 75, 1
FROM category cat LEFT JOIN model_dict mo ON mo.slug = 'demo-b'
WHERE cat.slug = 'concept'
ON DUPLICATE KEY UPDATE prompt_case.id = prompt_case.id;

INSERT INTO prompt_media (case_id, position, storage_key, mime_type, width, height, alt_text,
                          original_prompt, original_language, chinese_prompt)
SELECT c.id, 1, 'blue-orbit.svg', 'image/svg+xml', 800, 1000, '静谧轨道', NULL, NULL, NULL
FROM prompt_case c WHERE c.slug = 'blue-orbit'
ON DUPLICATE KEY UPDATE prompt_media.position = prompt_media.position;

INSERT INTO prompt_case (slug, title, category_id, model_id, source_name, original_prompt,
                         original_language, chinese_prompt, status, published_at, popularity, demo)
SELECT 'mist-forest', '雾隐森林', cat.id, mo.id, '帧集本地演示', '清晨雾气中的针叶林，层层树影，柔和的薄荷色光线与静谧空气。', 'zh-CN', NULL, 'PUBLISHED', '2026-12-02 09:05:00', 88, 1
FROM category cat LEFT JOIN model_dict mo ON mo.slug = NULL
WHERE cat.slug = 'landscape'
ON DUPLICATE KEY UPDATE prompt_case.id = prompt_case.id;

INSERT INTO prompt_media (case_id, position, storage_key, mime_type, width, height, alt_text,
                          original_prompt, original_language, chinese_prompt)
SELECT c.id, 1, 'mist-forest.svg', 'image/svg+xml', 820, 720, '雾隐森林', NULL, NULL, NULL
FROM prompt_case c WHERE c.slug = 'mist-forest'
ON DUPLICATE KEY UPDATE prompt_media.position = prompt_media.position;

INSERT INTO prompt_case (slug, title, category_id, model_id, source_name, original_prompt,
                         original_language, chinese_prompt, status, published_at, popularity, demo)
SELECT 'rose-girl', '玫瑰漫游', cat.id, mo.id, '帧集本地演示', '暖白与玫瑰粉色的动漫少女插画，精致发丝，明亮眼睛与花瓣，细腻光影。', 'zh-CN', NULL, 'PUBLISHED', '2026-12-01 09:06:00', 101, 1
FROM category cat LEFT JOIN model_dict mo ON mo.slug = 'demo-a'
WHERE cat.slug = 'illustration'
ON DUPLICATE KEY UPDATE prompt_case.id = prompt_case.id;

INSERT INTO prompt_media (case_id, position, storage_key, mime_type, width, height, alt_text,
                          original_prompt, original_language, chinese_prompt)
SELECT c.id, 1, 'rose-girl.svg', 'image/svg+xml', 700, 920, '玫瑰漫游', NULL, NULL, NULL
FROM prompt_case c WHERE c.slug = 'rose-girl'
ON DUPLICATE KEY UPDATE prompt_media.position = prompt_media.position;

INSERT INTO prompt_case (slug, title, category_id, model_id, source_name, original_prompt,
                         original_language, chinese_prompt, status, published_at, popularity, demo)
SELECT 'architect', '光的边界', cat.id, mo.id, '帧集本地演示', '极简现代建筑，几何切面形成日照与阴影，浅米色石材，摄影般安静克制。', 'zh-CN', NULL, 'PUBLISHED', '2026-12-02 09:07:00', 114, 1
FROM category cat LEFT JOIN model_dict mo ON mo.slug = 'demo-b'
WHERE cat.slug = 'architecture'
ON DUPLICATE KEY UPDATE prompt_case.id = prompt_case.id;

INSERT INTO prompt_media (case_id, position, storage_key, mime_type, width, height, alt_text,
                          original_prompt, original_language, chinese_prompt)
SELECT c.id, 1, 'architect.svg', 'image/svg+xml', 800, 630, '光的边界', NULL, NULL, NULL
FROM prompt_case c WHERE c.slug = 'architect'
ON DUPLICATE KEY UPDATE prompt_media.position = prompt_media.position;

INSERT INTO prompt_case (slug, title, category_id, model_id, source_name, original_prompt,
                         original_language, chinese_prompt, status, published_at, popularity, demo)
SELECT 'ceramic', '白瓷之间', cat.id, mo.id, '帧集本地演示', '奶白陶瓷器皿置于朴素石台，柔和侧光和浅色背景，自然材料质感。', 'zh-CN', NULL, 'PUBLISHED', '2026-12-02 09:09:00', 140, 1
FROM category cat LEFT JOIN model_dict mo ON mo.slug = 'demo-a'
WHERE cat.slug = 'product'
ON DUPLICATE KEY UPDATE prompt_case.id = prompt_case.id;

INSERT INTO prompt_media (case_id, position, storage_key, mime_type, width, height, alt_text,
                          original_prompt, original_language, chinese_prompt)
SELECT c.id, 1, 'ceramic.svg', 'image/svg+xml', 800, 760, '白瓷之间', NULL, NULL, NULL
FROM prompt_case c WHERE c.slug = 'ceramic'
ON DUPLICATE KEY UPDATE prompt_media.position = prompt_media.position;

INSERT INTO prompt_case (slug, title, category_id, model_id, source_name, original_prompt,
                         original_language, chinese_prompt, status, published_at, popularity, demo)
SELECT 'night-city', '未来街区', cat.id, mo.id, '帧集本地演示', '未来城市雨夜街景，紫蓝霓虹，城市轮廓与远处暖色光斑，具有电影构图。', 'zh-CN', NULL, 'PUBLISHED', '2026-12-01 09:10:00', 153, 1
FROM category cat LEFT JOIN model_dict mo ON mo.slug = 'demo-b'
WHERE cat.slug = 'concept'
ON DUPLICATE KEY UPDATE prompt_case.id = prompt_case.id;

INSERT INTO prompt_media (case_id, position, storage_key, mime_type, width, height, alt_text,
                          original_prompt, original_language, chinese_prompt)
SELECT c.id, 1, 'night-city.svg', 'image/svg+xml', 800, 900, '未来街区', NULL, NULL, NULL
FROM prompt_case c WHERE c.slug = 'night-city'
ON DUPLICATE KEY UPDATE prompt_media.position = prompt_media.position;

INSERT INTO prompt_case (slug, title, category_id, model_id, source_name, original_prompt,
                         original_language, chinese_prompt, status, published_at, popularity, demo)
SELECT 'copper-desert', '赤色地平线', cat.id, mo.id, '帧集本地演示', '夕阳下的赤色荒漠，起伏沙丘，远处日轮，简洁深邃的广角构图。', 'zh-CN', NULL, 'DRAFT', NULL, 166, 1
FROM category cat LEFT JOIN model_dict mo ON mo.slug = 'demo-c'
WHERE cat.slug = 'landscape'
ON DUPLICATE KEY UPDATE prompt_case.id = prompt_case.id;

INSERT INTO prompt_media (case_id, position, storage_key, mime_type, width, height, alt_text,
                          original_prompt, original_language, chinese_prompt)
SELECT c.id, 1, 'copper-desert.svg', 'image/svg+xml', 850, 640, '赤色地平线', NULL, NULL, NULL
FROM prompt_case c WHERE c.slug = 'copper-desert'
ON DUPLICATE KEY UPDATE prompt_media.position = prompt_media.position;

INSERT INTO prompt_case (slug, title, category_id, model_id, source_name, original_prompt,
                         original_language, chinese_prompt, status, published_at, popularity, demo)
SELECT 'flower-anime', '花间清晨', cat.id, mo.id, '帧集本地演示', '清晨花园的少女动漫插画，轻盈浅色服装，柔和花海和自然明亮的表情。', 'zh-CN', NULL, 'PUBLISHED', '2026-12-01 09:12:00', 179, 1
FROM category cat LEFT JOIN model_dict mo ON mo.slug = 'demo-a'
WHERE cat.slug = 'illustration'
ON DUPLICATE KEY UPDATE prompt_case.id = prompt_case.id;

INSERT INTO prompt_media (case_id, position, storage_key, mime_type, width, height, alt_text,
                          original_prompt, original_language, chinese_prompt)
SELECT c.id, 1, 'flower-anime.svg', 'image/svg+xml', 720, 900, '花间清晨', NULL, NULL, NULL
FROM prompt_case c WHERE c.slug = 'flower-anime'
ON DUPLICATE KEY UPDATE prompt_media.position = prompt_media.position;

INSERT INTO prompt_case_tag (case_id, tag_id)
SELECT c.id, t.id FROM prompt_case c CROSS JOIN tag t
WHERE c.demo = TRUE AND t.slug = 'composition'
ON DUPLICATE KEY UPDATE prompt_case_tag.tag_id = prompt_case_tag.tag_id;

INSERT INTO prompt_case_tag (case_id, tag_id)
SELECT c.id, t.id FROM prompt_case c JOIN category cat ON cat.id = c.category_id
CROSS JOIN tag t WHERE c.demo = TRUE AND t.slug = 'atmosphere'
AND cat.slug IN ('portrait', 'landscape', 'illustration')
ON DUPLICATE KEY UPDATE prompt_case_tag.tag_id = prompt_case_tag.tag_id;
