INSERT INTO source_dict (slug, name)
SELECT 'x', 'X'
WHERE NOT EXISTS (SELECT 1 FROM source_dict WHERE slug IN ('x', 'twitter'))
ON DUPLICATE KEY UPDATE slug = slug;
