ALTER TABLE model_dict
    ADD COLUMN sort_order INT NOT NULL DEFAULT 0,
    ADD COLUMN enabled BOOLEAN NOT NULL DEFAULT TRUE;

ALTER TABLE tag
    ADD COLUMN sort_order INT NOT NULL DEFAULT 0,
    ADD COLUMN enabled BOOLEAN NOT NULL DEFAULT TRUE;

DELETE f FROM feedback f JOIN prompt_case c ON c.id = f.case_id WHERE c.demo = TRUE;
DELETE FROM prompt_case WHERE demo = TRUE;

DELETE FROM model_dict
WHERE slug IN ('demo-a', 'demo-b', 'demo-c')
  AND NOT EXISTS (SELECT 1 FROM prompt_case c WHERE c.model_id = model_dict.id);

DELETE FROM tag
WHERE slug IN ('atmosphere', 'composition')
  AND NOT EXISTS (SELECT 1 FROM prompt_case_tag ct WHERE ct.tag_id = tag.id);

DELETE FROM source_dict
WHERE slug = CONCAT('legacy:', SHA2(_utf8mb4'帧集本地演示', 256))
  AND NOT EXISTS (SELECT 1 FROM prompt_case c WHERE c.source_dict_key = source_dict.slug);
