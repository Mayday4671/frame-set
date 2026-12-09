-- V24: 补充高频联表与趋势统计所需的二级索引
CREATE INDEX IF NOT EXISTS idx_case_item_source_dict_key ON tbl_case_item (source_dict_key);
CREATE INDEX IF NOT EXISTS idx_case_import_complete_created ON tbl_case_import (complete, created_at);
