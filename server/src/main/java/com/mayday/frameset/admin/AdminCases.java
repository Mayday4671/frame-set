package com.mayday.frameset.admin;

import java.io.IOException;
import java.io.OutputStream;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.DataClassRowMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import com.mayday.frameset.LocalTestMode;

import static com.mayday.frameset.admin.ImportFiles.invalid;

@Service
class AdminCases {
    private static final String REVIEW_ACTION = "submit|publish|reject|withdraw|republish";
    private static final List<String> DIRECT_PUBLISH_STATUSES = List.of("DRAFT", "REJECTED");
    private static final String SOURCE_JOIN = " LEFT JOIN source_dict s ON s.slug = c.source_dict_key ";
    private static final String SOURCE_NAME = "COALESCE(s.name, c.source_name)";
    private static final String CASES_FROM = """
            FROM prompt_case c JOIN category cat ON cat.id = c.category_id
            """ + SOURCE_JOIN + """
            WHERE (? = '' OR c.status = ?)
            """;
    private static final String CASES_SELECT = """
            SELECT c.id, c.slug, c.title, %s AS source_name, c.status, c.demo, cat.name AS category, c.prompt_only
            """.formatted(SOURCE_NAME) + CASES_FROM;
    private static final String PAGE_FROM = """
            FROM prompt_case c JOIN category cat ON cat.id = c.category_id
            LEFT JOIN model_dict md ON md.id = c.model_id
            LEFT JOIN import_batch b ON b.id = c.import_batch_id
            """ + SOURCE_JOIN + """
            WHERE (? = '' OR c.status = ?)
              AND (? = '' OR cat.slug = ?)
              AND (? = '' OR %s = ? OR c.source_name = ?)
              AND (? = '' OR c.source_dict_key = ?)
            """.formatted(SOURCE_NAME);
    private static final String SEARCH_FILTER = """
            AND (LOCATE(?, c.title) > 0 OR LOCATE(?, md.name) > 0 OR LOCATE(?, md.slug) > 0
                OR LOCATE(?, c.original_prompt) > 0 OR LOCATE(?, c.chinese_prompt) > 0
                OR EXISTS (
                    SELECT 1 FROM prompt_media m WHERE m.case_id = c.id
                    AND (LOCATE(?, m.original_prompt) > 0 OR LOCATE(?, m.chinese_prompt) > 0)
                ))
            """;
    private static final String PAGE_SELECT = """
            SELECT c.id, c.slug, c.title, %s AS source_name, c.status, c.demo, cat.name AS category,
                   md.name AS model_name, LEFT(c.original_prompt, 240) AS original_prompt,
                   COALESCE(b.created_at, c.published_at) AS collected_at,
                   CASE WHEN b.id IS NOT NULL THEN 'IMPORTED' END AS source_type,
                   c.prompt_only,
                   (SELECT MIN(m.position) FROM prompt_media m WHERE m.case_id = c.id) AS media_position
            """.formatted(SOURCE_NAME);

    private final JdbcTemplate db;
    private final NamedParameterJdbcTemplate namedDb;
    private final AdminImports imports;
    private final AdminDictionaries dictionaries;
    private final LocalTestMode testMode;

    AdminCases(JdbcTemplate db, AdminImports imports, AdminDictionaries dictionaries, LocalTestMode testMode) {
        this.db = db;
        this.namedDb = new NamedParameterJdbcTemplate(db);
        this.imports = imports;
        this.dictionaries = dictionaries;
        this.testMode = testMode;
    }

    Listing list(String status, Long before, Boolean promptOnly) {
        long cursor = before == null ? Long.MAX_VALUE : before;
        String scope = promptOnly == null ? "" : " AND c.prompt_only = ? ";
        Object[] parameters = promptOnly == null ? new Object[] { status, status, cursor }
                : new Object[] { status, status, promptOnly, cursor };
        var rows = db.query(CASES_SELECT + scope + " AND c.id < ? ORDER BY c.id DESC LIMIT 41",
                new DataClassRowMapper<>(Summary.class), parameters);
        var page = rows.subList(0, Math.min(40, rows.size()));
        return new Listing(page, rows.size() > 40 ? page.getLast().id() : null);
    }

    @Transactional(readOnly = true)
    AdminPage<CaseRow> page(String status, String category, String source, String sourceKey,
                           String search, Boolean promptOnly, int requestedPage, int pageSize) {
        var filter = pageFilter(status, category, source, sourceKey, search, promptOnly);
        var parameters = filter.parameters();
        long total = db.queryForObject("SELECT COUNT(*) " + filter.from(), Long.class, parameters.toArray());
        int page = AdminPage.clamp(requestedPage, pageSize, total);
        if (total == 0) return new AdminPage<>(List.of(), page, pageSize, 0);
        parameters.add(pageSize);
        parameters.add(AdminPage.offset(page, pageSize));
        var items = db.query(PAGE_SELECT + filter.from() + "ORDER BY c.id DESC LIMIT ? OFFSET ?",
                new DataClassRowMapper<>(CaseRow.class), parameters.toArray());
        return new AdminPage<>(items, page, pageSize, total);
    }

    private static PageFilter pageFilter(String status, String category, String source, String sourceKey, String search, Boolean promptOnly) {
        var parameters = new ArrayList<Object>(List.of(status, status, category, category, source, source, source, sourceKey, sourceKey));
        String from = PAGE_FROM;
        if (promptOnly != null) {
            from += " AND c.prompt_only = ? ";
            parameters.add(promptOnly);
        }
        String term = search.strip();
        if (!term.isEmpty()) {
            from += SEARCH_FILTER;
            parameters.addAll(List.of(term, term, term, term, term, term, term));
        }
        return new PageFilter(from, parameters);
    }

    @Transactional(readOnly = true)
    void writeExport(OutputStream output, String status, String category, String source, String sourceKey,
                     String search, Boolean promptOnly, List<Long> ids) throws IOException {
        var filter = pageFilter(status, category, source, sourceKey, search, promptOnly);
        var parameters = filter.parameters();
        String from = filter.from();
        if (ids != null) {
            from += " AND c.id IN (" + String.join(",", Collections.nCopies(ids.size(), "?")) + ")";
            parameters.addAll(ids);
        }
        String sql = """
                SELECT c.id, c.slug, c.title, cat.name AS category, md.name AS model_name,
                       %s AS source_name, c.source_url, c.author_name, c.status,
                       c.original_language, c.original_prompt, c.chinese_prompt,
                       COALESCE(b.created_at, c.published_at) AS collected_at
                """.formatted(SOURCE_NAME) + from + " AND c.id < ? ORDER BY c.id DESC LIMIT 500";
        int cursorIndex = parameters.size();
        parameters.add(Long.MAX_VALUE);
        var csv = new AdminCsv(output);
        csv.row("编号", "标识", "标题", "分类", "模型", "来源", "来源链接", "作者", "状态", "原文语言", "提示词原文", "中文提示词", "收录时间");
        while (true) {
            var entries = db.queryForList(sql, parameters.toArray());
            for (var entry : entries) {
                csv.row(entry.get("id"), entry.get("slug"), entry.get("title"), entry.get("category"), entry.get("model_name"),
                        entry.get("source_name"), entry.get("source_url"), entry.get("author_name"), entry.get("status"),
                        entry.get("original_language"), entry.get("original_prompt"), entry.get("chinese_prompt"), entry.get("collected_at"));
            }
            if (entries.size() < 500) break;
            csv.flush();
            parameters.set(cursorIndex, entries.getLast().get("id"));
        }
        csv.flush();
    }

    private record PageFilter(String from, List<Object> parameters) {}

    @Transactional(readOnly = true)
    Filters filters(Boolean promptOnly) {
        Object[] parameters = promptOnly == null ? new Object[0] : new Object[] { promptOnly };
        String statusScope = promptOnly == null ? "" : " WHERE prompt_only = ?";
        var statuses = db.query("SELECT status, COUNT(*) AS count FROM prompt_case" + statusScope + " GROUP BY status",
                new DataClassRowMapper<>(StatusCount.class), parameters);
        String sourceScope = promptOnly == null ? "" : " AND c.prompt_only = ?";
        var sources = db.query("""
                SELECT c.source_dict_key AS `key`, %s AS name, COUNT(*) AS count
                FROM prompt_case c %s
                WHERE %s <> '' AND COALESCE(s.enabled, TRUE)%s
                GROUP BY c.source_dict_key, %s, s.sort_order
                ORDER BY COALESCE(s.sort_order, 0), COUNT(*) DESC, name, c.source_dict_key
                """.formatted(SOURCE_NAME, SOURCE_JOIN, SOURCE_NAME, sourceScope, SOURCE_NAME),
                new DataClassRowMapper<>(SourceCount.class), parameters);
        return new Filters(categories(""), statuses, sources, testMode.enabled());
    }

    List<Dictionary> categories(String current) {
        return db.query("""
                SELECT slug AS `key`, name FROM category
                WHERE enabled = TRUE OR slug = ? ORDER BY sort_order, id
                """, new DataClassRowMapper<>(Dictionary.class), current);
    }

    @Transactional(readOnly = true)
    Detail detail(long id) {
        var entry = db.query("""
                SELECT c.id, c.slug, c.title, %s AS source_name, c.source_dict_key, c.source_url, c.author_name,
                       c.original_prompt, c.original_language, c.chinese_prompt, c.status, c.demo, c.prompt_only,
                       c.rights_license, c.rights_evidence_url, cat.slug AS category,
                       md.slug AS model_key, md.name AS model_name
                FROM prompt_case c JOIN category cat ON cat.id = c.category_id
                %s
                LEFT JOIN model_dict md ON md.id = c.model_id WHERE c.id = ?
                """.formatted(SOURCE_NAME, SOURCE_JOIN), new DataClassRowMapper<>(Entry.class), id)
                .stream().findFirst().orElseThrow(AdminCases::missing);
        var tags = db.query("""
                SELECT t.slug AS `key`, t.name FROM tag t JOIN prompt_case_tag ct ON ct.tag_id = t.id
                WHERE ct.case_id = ? ORDER BY t.name, t.id
                """, new DataClassRowMapper<>(Dictionary.class), id);
        var history = db.query("""
                SELECT action, note, reviewed_by, created_at FROM review_record
                WHERE case_id = ? ORDER BY id DESC LIMIT 40
                """, new DataClassRowMapper<>(Review.class), id);
        var pictures = storedImages(id).stream().map(image -> new Picture(image.position(), image.altText(),
                image.width(), image.height(), "/api/admin/cases/" + id + "/media/" + image.position(), image.remoteUrl(),
                image.originalPrompt(), image.originalLanguage(), image.chinesePrompt())).toList();
        return new Detail(entry, tags, pictures, history, testMode.enabled());
    }

    StoredImage image(long id, int position) {
        return storedImages(id).stream().filter(row -> row.position() == position)
                .findFirst().orElseThrow(AdminCases::missing);
    }

    @Transactional
    Created create(ImportFiles.Batch input) {
        var manifest = input.manifest();
        if (manifest.cases().size() != 1) throw invalid("手动新增一次只保存一件作品");
        var item = manifest.cases().getFirst();
        if (!item.externalId().matches("[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}")) {
            throw invalid("新增案例编号格式有误");
        }
        if (item.prompt().original().isBlank()) throw invalid("请填写提示词原文");
        AdminImports.validatePublicUrl(item.sourceUrl());
        if (item.rights().evidenceUrl() != null) AdminImports.validatePublicUrl(item.rights().evidenceUrl());

        var source = manifest.source();
        var sourceName = dictionaries.registerSource(source);
        long categoryId = dictionaries.categoryForEdit(item.category(), 0);
        Long modelId = item.model() == null ? null : imports.modelId(item.model());
        String slug = "manual-" + item.externalId();
        String externalId = "manual:" + item.externalId();
        db.update("""
                INSERT INTO prompt_case
                  (slug, title, category_id, model_id, source_name, source_url, source_key, external_id,
                   author_name, original_prompt, original_language, chinese_prompt, rights_license, rights_evidence_url, prompt_only)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                ON DUPLICATE KEY UPDATE id = id
                """, slug, item.title(), categoryId, modelId, sourceName, item.sourceUrl(), source.key(), externalId,
                item.author(), item.prompt().original(), item.prompt().language(), item.prompt().chinese(),
                item.rights().license(), item.rights().evidenceUrl(), item.promptOnly());
        var created = db.query("""
                SELECT id FROM prompt_case WHERE slug = ? AND source_key = ? AND external_id = ? AND prompt_only = ? FOR UPDATE
                """, new DataClassRowMapper<>(Created.class), slug, source.key(), externalId, item.promptOnly())
                .stream().findFirst().orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT, "案例编号已被使用"));
        if (db.queryForObject("SELECT COUNT(*) FROM prompt_media WHERE case_id = ?", Integer.class, created.id()) == 0) {
            imports.replaceTags(created.id(), item.tags());
            imports.saveImages(created.id(), input, item.images());
        }
        return created;
    }

    @Transactional
    Deletion delete(List<Long> ids) {
        var selected = Map.of("ids", ids.stream().distinct().sorted().toList());
        var existing = namedDb.queryForList("""
                SELECT id FROM prompt_case WHERE id IN (:ids) ORDER BY id FOR UPDATE
                """, selected, Long.class);
        if (existing.isEmpty()) return new Deletion(0);
        var targets = Map.of("ids", existing);
        namedDb.update("DELETE FROM feedback WHERE case_id IN (:ids)", targets);
        return new Deletion(namedDb.update("DELETE FROM prompt_case WHERE id IN (:ids)", targets));
    }

    @Transactional
    void edit(long id, Edit edit) {
        var current = db.query("""
                SELECT category_id, status, rights_license, rights_evidence_url, original_prompt,
                       source_dict_key, source_override_key, prompt_only FROM prompt_case
                WHERE id = ? FOR UPDATE
                """, new DataClassRowMapper<>(EditTarget.class), id).stream().findFirst().orElseThrow(AdminCases::missing);
        if (current.promptOnly() && !edit.images().isEmpty()) throw invalid("纯提示词不能包含图片");
        if (!current.promptOnly() && edit.images().isEmpty()) throw invalid("请保留案例图片");
        boolean requiresOriginal = current.promptOnly() || !current.originalPrompt().isBlank();
        if ((requiresOriginal && edit.prompt().original().isBlank()) || edit.images().stream()
                .anyMatch(image -> image.prompt() != null && image.prompt().original().isBlank())) {
            throw invalid("请填写提示词原文");
        }
        AdminImports.validatePublicUrl(edit.sourceUrl());
        if (edit.rights().evidenceUrl() != null) AdminImports.validatePublicUrl(edit.rights().evidenceUrl());
        if (current.status().equals("PENDING_REVIEW") && !edit.rights().complete()) {
            throw invalid("待审核案例须填写展示授权");
        }
        if (current.status().equals("PUBLISHED") && current.rightsLicense() != null && current.rightsEvidenceUrl() != null
                && !edit.rights().complete()) {
            throw invalid("已发布案例须保留完整展示授权");
        }
        long categoryId = dictionaries.categoryForEdit(edit.category(), current.categoryId());
        String sourceOverride = current.sourceOverrideKey();
        if (edit.sourceKey() != null && !edit.sourceKey().equals(current.sourceDictKey())) {
            sourceOverride = dictionaries.sourceForEdit(edit.sourceKey());
        }
        Long model = edit.model() == null ? null : imports.modelId(edit.model());
        db.update("""
                UPDATE prompt_case SET title = ?, category_id = ?, model_id = ?, source_override_key = ?, source_url = ?, author_name = ?,
                       original_prompt = ?, original_language = ?, chinese_prompt = ?, rights_license = ?,
                       rights_evidence_url = ? WHERE id = ?
                """, edit.title(), categoryId, model, sourceOverride, edit.sourceUrl(), edit.author(),
                edit.prompt().original(), edit.prompt().language(), edit.prompt().chinese(),
                edit.rights().license(), edit.rights().evidenceUrl(), id);
        imports.replaceTags(id, edit.tags());
        if (!current.promptOnly()) reorderImages(id, edit.images());
    }

    @Transactional
    ReviewResult transition(List<Long> ids, Decision decision, String username) {
        var uniqueIds = ids.stream().distinct().sorted().toList();
        var params = new MapSqlParameterSource("ids", uniqueIds);
        var rows = namedDb.query("""
                SELECT c.status, c.rights_license, c.rights_evidence_url, c.source_url, c.prompt_only, c.original_prompt,
                       EXISTS (SELECT 1 FROM prompt_media m WHERE m.case_id = c.id) AS has_media
                FROM prompt_case c WHERE c.id IN (:ids) ORDER BY c.id FOR UPDATE
                """, params, new DataClassRowMapper<>(ReviewTarget.class));
        if (rows.size() != uniqueIds.size()) {
            if (uniqueIds.size() == 1) throw missing();
            throw new ResponseStatusException(HttpStatus.CONFLICT, "所选案例已变化，请刷新后再操作");
        }
        String action = decision.action();
        boolean localPublish = testMode.enabled() && action.equals("publish");
        String status = switch (action) {
            case "submit" -> "PENDING_REVIEW";
            case "publish", "republish" -> "PUBLISHED";
            case "reject" -> {
                if (decision.note() == null || decision.note().isBlank()) throw invalid("请填写驳回原因");
                yield "REJECTED";
            }
            case "withdraw" -> "UNPUBLISHED";
            default -> throw invalid("未知审核操作");
        };
        for (var row : rows) {
            boolean directPublish = localPublish && DIRECT_PUBLISH_STATUSES.contains(row.status());
            require(switch (action) {
                case "submit" -> !testMode.enabled() && List.of("DRAFT", "REJECTED", "UNPUBLISHED").contains(row.status());
                case "publish" -> directPublish || row.status().equals("PENDING_REVIEW");
                case "reject" -> row.status().equals("PENDING_REVIEW");
                case "withdraw" -> row.status().equals("PUBLISHED");
                case "republish" -> row.status().equals("UNPUBLISHED");
                default -> false;
            });
            if (action.equals("submit") || status.equals("PUBLISHED")) {
                boolean allowLocalRepublish = action.equals("republish") && testMode.enabled();
                requirePublicationData(row, directPublish || allowLocalRepublish);
            }
        }
        params.addValue("status", status).addValue("action", action)
                .addValue("localPublish", localPublish).addValue("directPublishStatuses", DIRECT_PUBLISH_STATUSES)
                .addValue("note", decision.note() == null ? null : decision.note().strip()).addValue("username", username);
        int updated = namedDb.update("""
                UPDATE prompt_case
                SET test_only = CASE WHEN :localPublish AND status IN (:directPublishStatuses) THEN TRUE ELSE test_only END,
                       status = :status,
                       published_at = CASE WHEN :status = 'PUBLISHED' THEN CURRENT_TIMESTAMP(6) ELSE published_at END
                WHERE id IN (:ids)
                """, params);
        namedDb.update("""
                INSERT INTO review_record (case_id, action, note, reviewed_by)
                SELECT id, :action, :note, :username FROM prompt_case WHERE id IN (:ids) ORDER BY id
                """, params);
        return new ReviewResult(updated);
    }

    private void requirePublicationData(ReviewTarget row, boolean localPublication) {
        boolean hasContent = row.promptOnly() ? !row.originalPrompt().isBlank() : row.hasMedia();
        if (row.sourceUrl() == null || !hasContent
                || (!localPublication && (row.rightsLicense() == null || row.rightsEvidenceUrl() == null))) {
            String content = row.promptOnly() ? "提示词原文" : "图片";
            throw invalid(localPublication ? "上架前须补齐来源和" + content : "送审或发布前须补齐来源、展示授权和" + content);
        }
    }

    private List<StoredImage> storedImages(long id) {
        return db.query("""
                SELECT m.position, m.storage_key, m.mime_type, m.remote_url, m.width, m.height, m.alt_text, m.original_prompt,
                       m.original_language, m.chinese_prompt, c.demo
                FROM prompt_media m JOIN prompt_case c ON c.id = m.case_id
                WHERE m.case_id = ? ORDER BY m.position
                """, new DataClassRowMapper<>(StoredImage.class), id);
    }

    private void reorderImages(long id, List<ImageEdit> edits) {
        var current = new HashMap<Integer, StoredImage>();
        for (var stored : storedImages(id)) current.put(stored.position(), stored);
        var positions = new HashSet<Integer>();
        for (var edit : edits) positions.add(edit.position());
        if (positions.size() != edits.size() || !positions.equals(current.keySet())) {
            throw invalid("图片清单须包含本案例的完整图片");
        }

        db.update("DELETE FROM prompt_media WHERE case_id = ?", id);
        int position = 0;
        for (var edit : edits) {
            var file = current.get(edit.position());
            var prompt = edit.prompt();
            String remoteUrl = edit.remoteUrl() == null ? file.remoteUrl() : edit.remoteUrl().strip();
            boolean replaced = !Objects.equals(remoteUrl, file.remoteUrl());
            if (replaced) ImportFiles.validateRemoteAddress(remoteUrl);
            if ((edit.width() == null) != (edit.height() == null) || (replaced && edit.width() == null)) {
                throw invalid("请填写完整的图片宽高");
            }
            int width = edit.width() == null ? file.width() : edit.width();
            int height = edit.height() == null ? file.height() : edit.height();
            if (edit.width() != null && (long) width * height > 24_000_000) throw invalid("图片总像素最多 2400 万");
            db.update("""
                    INSERT INTO prompt_media
                        (case_id, position, storage_key, mime_type, remote_url, width, height, alt_text,
                         original_prompt, original_language, chinese_prompt)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    """, id, ++position, replaced ? null : file.storageKey(), replaced ? null : file.mimeType(), remoteUrl, width, height,
                    edit.alt(), prompt == null ? null : prompt.original(), prompt == null ? null : prompt.language(),
                    prompt == null ? null : prompt.chinese());
        }
    }

    private static void require(boolean allowed) {
        if (!allowed) throw new ResponseStatusException(HttpStatus.CONFLICT, "案例状态已变化，请刷新后再操作");
    }

    private static ResponseStatusException missing() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "案例或图片不存在");
    }

    record Listing(List<Summary> items, Long nextBefore) {}
    record Summary(long id, String slug, String title, String sourceName, String status, boolean demo, String category,
                   boolean promptOnly) {}
    record CaseRow(long id, String slug, String title, String sourceName, String status, boolean demo, String category,
                   String modelName, String originalPrompt, LocalDateTime collectedAt, String sourceType, Integer mediaPosition,
                   boolean promptOnly) {}
    record StatusCount(String status, long count) {}
    record SourceCount(String key, String name, long count) {}
    record Filters(List<Dictionary> categories, List<StatusCount> statuses, List<SourceCount> sources, boolean localTestMode) {}
    record Entry(long id, String slug, String title, String sourceName, String sourceDictKey, String sourceUrl, String authorName,
                 String originalPrompt, String originalLanguage, String chinesePrompt, String status, boolean demo,
                 String rightsLicense, String rightsEvidenceUrl, String category, String modelKey, String modelName,
                 boolean promptOnly) {}
    record Dictionary(String key, String name) {}
    record Created(long id) {}
    record Deletion(int deleted) {}
    record DeleteSelection(@NotNull @Size(min = 1, max = 50) List<@NotNull @Min(1) Long> ids) {}
    record Picture(int position, String alt, int width, int height, String url, String remoteUrl,
                   String originalPrompt, String originalLanguage, String chinesePrompt) {}
    record Review(String action, String note, String reviewedBy, LocalDateTime createdAt) {}
    record Detail(Entry entry, List<Dictionary> tags, List<Picture> images, List<Review> history, boolean localTestMode) {}
    record StoredImage(int position, String storageKey, String mimeType, String remoteUrl, int width, int height, String altText,
                       String originalPrompt, String originalLanguage, String chinesePrompt, boolean demo) {}
    record EditTarget(long categoryId, String status, String rightsLicense, String rightsEvidenceUrl, String originalPrompt,
                      String sourceDictKey, String sourceOverrideKey, boolean promptOnly) {}
    record ReviewTarget(String status, String rightsLicense, String rightsEvidenceUrl, String sourceUrl, boolean hasMedia,
                        boolean promptOnly, String originalPrompt) {}
    record ImageEdit(@Min(1) int position, @NotBlank @Size(max = 180) String alt,
                     @Valid ImportManifest.Prompt prompt, @Size(max = 2048) String remoteUrl,
                     @Min(1) @Max(8192) Integer width, @Min(1) @Max(8192) Integer height) {}
    record Edit(@NotBlank @Size(max = 180) String title,
                @Size(max = 80) String sourceKey,
                @NotBlank @Size(max = 2048) String sourceUrl,
                @Size(max = 180) String author,
                @NotBlank @Size(max = 80) String category,
                @Valid ImportManifest.Entry model,
                @Valid @NotNull ImportManifest.Rights rights,
                @Valid @NotNull ImportManifest.Prompt prompt,
                @NotNull @Size(max = 16) List<ImportManifest.@NotNull @Valid Entry> tags,
                @NotNull @Size(max = 8) List<@NotNull @Valid ImageEdit> images) {}
    record Decision(@NotBlank @Pattern(regexp = REVIEW_ACTION) String action,
                    @Size(max = 1000) String note) {}
    record ReviewSelection(@NotNull @Size(min = 1, max = 50) List<@NotNull @Min(1) Long> ids,
                           @NotNull @Valid Decision decision) {}
    record ReviewResult(int updated) {}
}
