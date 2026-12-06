package com.mayday.frameset.admin;

import java.util.List;
import java.util.Optional;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.DataClassRowMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import static com.mayday.frameset.admin.ImportFiles.invalid;

@Service
class AdminDictionaries {
    private final JdbcTemplate db;

    AdminDictionaries(JdbcTemplate db) {
        this.db = db;
    }

    @Transactional(readOnly = true)
    Index list() {
        var categories = db.query("""
                SELECT d.slug AS `key`, d.name, d.sort_order, COUNT(c.id) AS case_count, d.enabled
                FROM category d LEFT JOIN prompt_case c ON c.category_id = d.id
                GROUP BY d.id, d.slug, d.name, d.sort_order, d.enabled ORDER BY d.sort_order, d.id
                """, new DataClassRowMapper<>(Option.class));
        var sources = db.query("""
                SELECT d.slug AS `key`, d.name, d.sort_order, COUNT(c.id) AS case_count, d.enabled
                FROM source_dict d LEFT JOIN prompt_case c ON c.source_dict_key = d.slug
                GROUP BY d.slug, d.name, d.sort_order, d.enabled
                HAVING d.slug NOT LIKE 'legacy:%' OR COUNT(c.id) > 0
                ORDER BY d.sort_order, d.name, d.slug
                """, new DataClassRowMapper<>(Option.class));
        var models = db.query("""
                SELECT d.slug AS `key`, d.name, d.sort_order, COUNT(c.id) AS case_count, d.enabled
                FROM model_dict d LEFT JOIN prompt_case c ON c.model_id = d.id
                GROUP BY d.id, d.slug, d.name, d.sort_order, d.enabled ORDER BY d.sort_order, d.name, d.id
                """, new DataClassRowMapper<>(Option.class));
        var tags = db.query("""
                SELECT d.slug AS `key`, d.name, d.sort_order, COUNT(ct.case_id) AS case_count, d.enabled
                FROM tag d LEFT JOIN prompt_case_tag ct ON ct.tag_id = d.id
                GROUP BY d.id, d.slug, d.name, d.sort_order, d.enabled ORDER BY d.sort_order, d.name, d.id
                """, new DataClassRowMapper<>(Option.class));
        return new Index(categories, sources, models, tags);
    }

    void create(String section, Create input) {
        var dictionary = Dictionary.forSection(section);
        try {
            db.update("INSERT INTO " + dictionary.table + " (slug, name, sort_order) VALUES (?, ?, ?)",
                    input.key(), dictionary.checkedName(input.name()), input.sortOrder());
        } catch (DuplicateKeyException error) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "该编码已存在");
        }
    }

    void edit(String section, String key, Edit input) {
        var dictionary = Dictionary.forSection(section);
        int matched = db.update("UPDATE " + dictionary.table + " SET name = ?, sort_order = ? WHERE slug = ?",
                dictionary.checkedName(input.name()), input.sortOrder(), key);
        checkUpdated(dictionary, key, matched);
    }

    void setEnabled(String section, String key, Status input) {
        var dictionary = Dictionary.forSection(section);
        int matched = db.update("UPDATE " + dictionary.table + " SET enabled = ? WHERE slug = ?",
                input.enabled(), key);
        checkUpdated(dictionary, key, matched);
    }

    List<AdminCases.Dictionary> caseSources() {
        return db.query("""
                SELECT slug AS `key`, name FROM source_dict
                WHERE enabled = TRUE AND slug NOT LIKE 'legacy:%'
                ORDER BY sort_order, name, slug
                """, new DataClassRowMapper<>(AdminCases.Dictionary.class));
    }

    List<AdminCases.Dictionary> caseModels(String current) {
        return db.query("""
                SELECT slug AS `key`, name FROM model_dict
                WHERE enabled = TRUE OR slug = ? ORDER BY sort_order, name, id
                """, new DataClassRowMapper<>(AdminCases.Dictionary.class), current);
    }

    List<AdminCases.Dictionary> searchCaseTags(String search) {
        String query = search.strip();
        return db.query("""
                SELECT slug AS `key`, name FROM tag
                WHERE enabled = TRUE AND (LOCATE(?, name) > 0 OR LOCATE(?, slug) > 0)
                ORDER BY (LOCATE(?, name) = 1 OR LOCATE(?, slug) = 1) DESC, sort_order, name, id LIMIT 24
                """, new DataClassRowMapper<>(AdminCases.Dictionary.class), query, query, query, query);
    }

    private void checkUpdated(Dictionary dictionary, String key, int matched) {
        if (matched == 0 && db.queryForList("SELECT slug FROM " + dictionary.table + " WHERE slug = ?", String.class, key).isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "字典项不存在");
        }
    }

    String previewSourceName(ImportManifest.Source source, boolean batchComplete) {
        var existing = source(source.key(), false).orElseGet(() -> new Source(source.name(), true));
        if (!batchComplete && !existing.enabled()) throw invalid("来源已停用：" + source.key());
        return existing.name();
    }

    String registerSource(ImportManifest.Source source) {
        if (source(source.key(), false).isEmpty()) {
            db.update("INSERT INTO source_dict (slug, name) VALUES (?, ?) ON DUPLICATE KEY UPDATE slug = slug",
                    source.key(), source.name());
        }
        var existing = source(source.key(), true).orElseThrow();
        if (!existing.enabled()) throw invalid("来源已停用：" + source.key());
        return existing.name();
    }

    void validateImportCategory(String key) {
        category(key, false).ifPresent(category -> checkCategoryEnabled(key, category));
    }

    long registerCategory(String key, String name) {
        if (category(key, false).isEmpty()) {
            db.update("INSERT INTO category (slug, name) VALUES (?, ?) ON DUPLICATE KEY UPDATE slug = slug",
                    key, name == null ? key : name);
        }
        var category = category(key, true).orElseThrow();
        checkCategoryEnabled(key, category);
        return category.id();
    }

    long categoryForEdit(String key, long currentCategoryId) {
        var category = category(key, true).orElseThrow(() -> invalid("未知分类：" + key));
        if (category.id() != currentCategoryId) checkCategoryEnabled(key, category);
        return category.id();
    }

    String sourceForEdit(String key) {
        return db.queryForList("""
                SELECT slug FROM source_dict
                WHERE slug = ? AND enabled = TRUE AND slug NOT LIKE 'legacy:%'
                LOCK IN SHARE MODE
                """, String.class, key).stream().findFirst().orElseThrow(() -> invalid("该来源不可选：" + key));
    }

    private Optional<Category> category(String key, boolean lock) {
        String sql = "SELECT id, enabled FROM category WHERE slug = ?";
        return db.query(sql + (lock ? " LOCK IN SHARE MODE" : ""), new DataClassRowMapper<>(Category.class), key)
                .stream().findFirst();
    }

    private Optional<Source> source(String key, boolean lock) {
        String sql = "SELECT name, enabled FROM source_dict WHERE slug = ?";
        return db.query(sql + (lock ? " LOCK IN SHARE MODE" : ""), new DataClassRowMapper<>(Source.class), key)
                .stream().findFirst();
    }

    private static void checkCategoryEnabled(String key, Category category) {
        if (!category.enabled()) throw invalid("分类已停用：" + key);
    }

    private enum Dictionary {
        CATEGORY("category", 100),
        SOURCE("source_dict", 180),
        MODEL("model_dict", 100),
        TAG("tag", 100);

        private final String table;
        private final int maxNameLength;

        Dictionary(String table, int maxNameLength) {
            this.table = table;
            this.maxNameLength = maxNameLength;
        }

        static Dictionary forSection(String section) {
            return switch (section) {
                case "categories" -> CATEGORY;
                case "sources" -> SOURCE;
                case "models" -> MODEL;
                case "tags" -> TAG;
                default -> throw new ResponseStatusException(HttpStatus.NOT_FOUND);
            };
        }

        String checkedName(String value) {
            var name = value.strip();
            if (name.length() > maxNameLength) throw invalid("名称最多 " + maxNameLength + " 个字符");
            return name;
        }
    }

    private record Category(long id, boolean enabled) {}
    private record Source(String name, boolean enabled) {}
    record Option(String key, String name, int sortOrder, long caseCount, boolean enabled) {}
    record Index(List<Option> categories, List<Option> sources, List<Option> models, List<Option> tags) {}
    record Create(@NotBlank @Size(max = 80) @Pattern(regexp = ImportManifest.KEY) String key,
                  @NotBlank @Size(max = 180) String name, @Min(0) @Max(9999) int sortOrder) {}
    record Edit(@NotBlank @Size(max = 180) String name, @Min(0) @Max(9999) int sortOrder) {}
    record Status(@NotNull Boolean enabled) {}
}
