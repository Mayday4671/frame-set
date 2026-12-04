package studio.frameset.admin;

import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.DataClassRowMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import studio.frameset.LocalTestMode;
import studio.frameset.media.MediaStorage;

import static studio.frameset.admin.ImportFiles.invalid;

@Service
class AdminImports {
    private static final String BATCHES_SELECT = """
            SELECT id, source_name, total_cases, imported_cases, complete, created_by, created_at
            FROM import_batch ORDER BY id DESC
            """;

    private final JdbcTemplate db;
    private final MediaStorage media;
    private final LocalTestMode testMode;

    AdminImports(JdbcTemplate db, MediaStorage media, LocalTestMode testMode) {
        this.db = db;
        this.media = media;
        this.testMode = testMode;
    }

    Preview preview(ImportFiles.Batch input) {
        validate(input.manifest());
        var source = input.manifest().source();
        var entries = input.manifest().cases().stream().map(item -> {
            var cover = item.images().getFirst();
            return new PreviewItem(item.externalId(), item.title(), item.sourceUrl(), item.rights().license(),
                    item.rights().evidenceUrl(), item.prompt().original(), cover.file(), cover.url(),
                    item.images().size(), status(item), !db.queryForList(
                            "SELECT id FROM prompt_case WHERE source_key = ? AND external_id = ?",
                            Long.class, source.key(), item.externalId()).isEmpty());
        }).toList();
        return new Preview(source.name(), entries);
    }

    @Transactional
    Batch save(ImportFiles.Batch input, String username) {
        var manifest = input.manifest();
        validate(manifest);
        var source = manifest.source();
        db.update("""
                INSERT INTO import_batch (fingerprint, source_key, source_name, total_cases, created_by)
                VALUES (?, ?, ?, ?, ?) ON DUPLICATE KEY UPDATE id = id
                """, input.fingerprint(), source.key(), source.name(), manifest.cases().size(), username);
        var batch = db.queryForObject("""
                SELECT id, source_name, total_cases, imported_cases, complete, created_by, created_at
                FROM import_batch WHERE fingerprint = ? FOR UPDATE
                """, new DataClassRowMapper<>(Batch.class), input.fingerprint());
        if (batch.complete()) return batch;

        int imported = 0;
        for (var item : manifest.cases().stream().sorted(Comparator.comparing(ImportManifest.Item::externalId)).toList()) {
            if (saveCase(input, batch.id(), item, username)) imported++;
        }

        db.update("UPDATE import_batch SET imported_cases = ?, complete = TRUE WHERE id = ?", imported, batch.id());
        return new Batch(batch.id(), batch.sourceName(), batch.totalCases(), imported, true, username, batch.createdAt());
    }

    List<Batch> batches() {
        return db.query(BATCHES_SELECT + "LIMIT 100", new DataClassRowMapper<>(Batch.class));
    }

    @Transactional(readOnly = true)
    AdminPage<Batch> page(int requestedPage, int pageSize) {
        long total = db.queryForObject("SELECT COUNT(*) FROM import_batch", Long.class);
        int page = AdminPage.clamp(requestedPage, pageSize, total);
        if (total == 0) return new AdminPage<>(List.of(), page, pageSize, 0);
        var items = db.query(BATCHES_SELECT + "LIMIT ? OFFSET ?", new DataClassRowMapper<>(Batch.class),
                pageSize, AdminPage.offset(page, pageSize));
        return new AdminPage<>(items, page, pageSize, total);
    }

    private boolean saveCase(ImportFiles.Batch input, long batch, ImportManifest.Item item, String username) {
        var source = input.manifest().source();
        Long model = item.model() == null ? null : modelId(item.model());
        var prefix = HexFormat.of().formatHex(ImportFiles.digest()
                .digest(item.externalId().getBytes(StandardCharsets.UTF_8))).substring(0, 24);
        db.update("""
                INSERT INTO prompt_case
                  (slug, title, category_id, model_id, source_name, source_url, source_key, external_id,
                   author_name, original_prompt, original_language, chinese_prompt, status,
                   rights_license, rights_evidence_url, import_batch_id, test_only, published_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?,
                    CASE WHEN ? THEN CURRENT_TIMESTAMP(6) ELSE NULL END)
                ON DUPLICATE KEY UPDATE id = id
                """, source.key() + "-" + prefix, item.title(), categoryId(item.category()), model,
                source.name(), item.sourceUrl(), source.key(), item.externalId(), item.author(),
                item.prompt().original(), item.prompt().language(), item.prompt().chinese(), status(item),
                item.rights().license(), item.rights().evidenceUrl(), batch, testMode.enabled(), testMode.enabled());
        var row = db.queryForObject("""
                SELECT id, import_batch_id FROM prompt_case WHERE source_key = ? AND external_id = ? FOR UPDATE
                """, new DataClassRowMapper<>(ImportedCase.class), source.key(), item.externalId());
        if (!java.util.Objects.equals(row.importBatchId(), batch)) return false;

        replaceTags(row.id(), item.tags());
        int position = 0;
        for (var image : item.images()) {
            var asset = image.file() == null ? null : input.assets().get(image.file());
            if (asset != null) {
                try (var stream = asset.file().getInputStream()) {
                    media.saveImport(asset.storageKey(), stream);
                } catch (IOException error) {
                    throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "保存图片失败", error);
                }
            }
            var prompt = image.prompt();
            db.update("""
                    INSERT INTO prompt_media
                      (case_id, position, storage_key, mime_type, remote_url, width, height, alt_text,
                       original_prompt, original_language, chinese_prompt)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    """, row.id(), ++position, asset == null ? null : asset.storageKey(), asset == null ? null : asset.type(),
                    image.url(), image.width(), image.height(),
                    image.alt(), prompt == null ? null : prompt.original(), prompt == null ? null : prompt.language(),
                    prompt == null ? null : prompt.chinese());
        }
        if (testMode.enabled()) {
            db.update("INSERT INTO review_record (case_id, action, note, reviewed_by) VALUES (?, 'publish', ?, ?)",
                    row.id(), "本地测试导入自动通过", username);
        }
        return true;
    }

    long categoryId(String slug) {
        var categories = db.queryForList("SELECT id FROM category WHERE slug = ?", Long.class, slug);
        if (categories.isEmpty()) throw invalid("未知分类：" + slug);
        return categories.getFirst();
    }

    long modelId(ImportManifest.Entry model) {
        db.update("INSERT INTO model_dict (slug, name) VALUES (?, ?) ON DUPLICATE KEY UPDATE id = id",
                model.key(), model.name());
        return db.queryForObject("SELECT id FROM model_dict WHERE slug = ?", Long.class, model.key());
    }

    void replaceTags(long id, List<ImportManifest.Entry> tags) {
        db.update("DELETE FROM prompt_case_tag WHERE case_id = ?", id);
        for (var tag : tags.stream().sorted(Comparator.comparing(ImportManifest.Entry::key)).toList()) {
            db.update("INSERT INTO tag (slug, name) VALUES (?, ?) ON DUPLICATE KEY UPDATE id = id",
                    tag.key(), tag.name());
            db.update("""
                    INSERT INTO prompt_case_tag (case_id, tag_id)
                    SELECT ?, id FROM tag WHERE slug = ?
                    ON DUPLICATE KEY UPDATE case_id = case_id
                    """, id, tag.key());
        }
    }

    private void validate(ImportManifest manifest) {
        var seen = new HashSet<String>();
        for (var item : manifest.cases()) {
            if (!seen.add(item.externalId())) throw invalid("清单中的来源编号重复：" + item.externalId());
            validatePublicUrl(item.sourceUrl());
            if (item.rights().evidenceUrl() != null) validatePublicUrl(item.rights().evidenceUrl());
            if (!testMode.enabled() && !item.rights().complete() && item.images().stream().anyMatch(image -> image.file() != null)) {
                throw invalid("有本地图片的案例须填写展示授权：" + item.title());
            }
            categoryId(item.category());
        }
    }

    private String status(ImportManifest.Item item) {
        if (testMode.enabled()) return "PUBLISHED";
        return item.rights().complete() ? "PENDING_REVIEW" : "DRAFT";
    }

    static void validatePublicUrl(String value) {
        try {
            var url = URI.create(value);
            if (url.getHost() != null && url.getUserInfo() == null
                    && ("https".equalsIgnoreCase(url.getScheme()) || "http".equalsIgnoreCase(url.getScheme()))) return;
        } catch (IllegalArgumentException ignored) {
            // Invalid input receives the same response as unsupported URLs.
        }
        throw invalid("来源和授权依据必须是有效的 HTTP 或 HTTPS 地址");
    }

    record ImportedCase(long id, Long importBatchId) {}
    record Batch(long id, String sourceName, int totalCases, int importedCases, boolean complete,
                 String createdBy, LocalDateTime createdAt) {}
    record Preview(String sourceName, List<PreviewItem> cases) {}
    record PreviewItem(String externalId, String title, String sourceUrl, String license, String evidenceUrl,
                       String prompt, String cover, String coverUrl, int imageCount, String status, boolean duplicate) {}
}
