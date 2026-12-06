INSERT INTO reference_facet (library, group_key, value_key, label, content_sensitive)
VALUES
    ('pose', 'body', 'full-body-solo-sexy', '全身单人・性感系', TRUE),
    ('pose', 'body', 'intimate-couple', '双人缠绵', TRUE),
    ('pose', 'action', 'kneeling-on-all-fours', '跪立・四肢着地', TRUE),
    ('pose', 'action', 'special', '特殊', TRUE),
    ('pose', 'action', 'close-embrace', '贴身', TRUE),
    ('pose', 'action', 'cowgirl-position', '骑乘位', TRUE),
    ('pose', 'action', 'face-to-face-seated', '面对面坐位', TRUE),
    ('pose', 'action', 'faces-close', '贴脸系', TRUE),
    ('pose', 'action', 'missionary', '正常位（传教士）', TRUE),
    ('pose', 'action', 'rear-entry', '后入位', TRUE),
    ('pose', 'action', 'reverse-seated', '背向坐位', TRUE),
    ('pose', 'action', 'seated-close-embrace', '坐位贴身', TRUE),
    ('pose', 'action', 'seated-position', '坐位', TRUE),
    ('pose', 'action', 'side-lying-position', '侧卧位', TRUE),
    ('pose', 'action', 'standing-close-embrace', '立位贴身', TRUE),
    ('pose', 'action', 'standing-position', '立位', TRUE)
ON DUPLICATE KEY UPDATE content_sensitive = TRUE;

UPDATE reference_item r
JOIN reference_item_facet t ON t.item_id = r.id
JOIN reference_facet f ON f.id = t.facet_id AND f.library = r.library
SET r.content_sensitive = TRUE
WHERE r.library = 'pose' AND f.content_sensitive AND NOT r.content_sensitive;
