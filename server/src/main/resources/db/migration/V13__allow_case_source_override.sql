ALTER TABLE prompt_case
    ADD COLUMN source_override_key VARCHAR(80) CHARACTER SET ascii,
    MODIFY COLUMN source_dict_key VARCHAR(80) CHARACTER SET ascii
        GENERATED ALWAYS AS (
            COALESCE(source_override_key, source_key, CONVERT(CONCAT('legacy:', SHA2(source_name, 256)) USING ascii))
        ) VIRTUAL;
