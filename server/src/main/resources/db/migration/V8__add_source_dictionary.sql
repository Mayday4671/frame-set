CREATE TABLE source_dict (
    slug VARCHAR(80) CHARACTER SET ascii PRIMARY KEY,
    name VARCHAR(180) NOT NULL,
    sort_order INT NOT NULL DEFAULT 0
) DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;

ALTER TABLE prompt_case ADD COLUMN source_dict_key VARCHAR(80) CHARACTER SET ascii
    GENERATED ALWAYS AS (
        COALESCE(source_key, CONVERT(CONCAT('legacy:', SHA2(source_name, 256)) USING ascii))
    ) VIRTUAL;

INSERT INTO source_dict (slug, name)
SELECT slug, source_name FROM (
    SELECT slug, source_name, ROW_NUMBER() OVER (
        PARTITION BY slug ORDER BY priority, record_id DESC
    ) AS source_rank
    FROM (
        SELECT source_key AS slug, source_name, 0 AS priority, id AS record_id FROM import_batch
        UNION ALL
        SELECT source_dict_key, source_name, 1, id FROM prompt_case
        UNION ALL
        SELECT CONVERT(CONCAT('legacy:', SHA2(_utf8mb4'帧集本地演示', 256)) USING ascii), '帧集本地演示', 2, 0
    ) candidates
) ranked_sources WHERE source_rank = 1;
