package com.mayday.frameset.reference;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.ObjectWriter;
import com.mayday.frameset.admin.AdminPage;
import com.mayday.frameset.reference.ReferenceManifest.Facet;
import com.mayday.frameset.reference.ReferenceManifest.Image;
import com.mayday.frameset.reference.ReferenceManifest.Source;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ThreadLocalRandom;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.DataClassRowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
class References {
    private static final String VISIBLE = " WHERE r.library = :library AND r.published = TRUE AND (:includeSensitive OR NOT r.content_sensitive)";
    private static final String COSTUME_DISCOVERY_ORDER = """
             ORDER BY COALESCE((SELECT MIN(CASE
                 WHEN f.value_key IN ('spring', 'summer', 'autumn', 'winter', 'spring-summer-casual', 'autumn-winter-casual', 'office') THEN 0
                 WHEN f.value_key = 'chinese-dynasties' THEN 2
                 ELSE 1 END)
                 FROM reference_item_facet t JOIN reference_facet f ON f.id = t.facet_id
                 WHERE t.item_id = r.id AND f.library = r.library AND f.group_key = 'category' AND f.enabled), 1),
                 CRC32(CONCAT(r.source_key, ':', r.external_id)), r.id DESC
            """;
    private static final String INSERT = """
            INSERT INTO reference_item (library, source_key, external_id, title, description, prompt,
                source_name, source_url, author, license, content_sensitive, popularity_rank, published)
            VALUES (:library, :sourceKey, :externalId, :title, :description, :prompt,
                :sourceName, :sourceUrl, :author, :license, :sensitive, :rank, :publish)
            """;
    private static final String UPSERT = INSERT + """
            ON DUPLICATE KEY UPDATE title = VALUES(title), description = VALUES(description), prompt = VALUES(prompt),
                source_name = VALUES(source_name), source_url = VALUES(source_url), author = VALUES(author),
                license = VALUES(license), content_sensitive = VALUES(content_sensitive), popularity_rank = VALUES(popularity_rank),
                published = published OR VALUES(published)
            """;
    private static final String IDENTITY = "library = :library AND source_key = :sourceKey AND external_id = :externalId";
    private static final DataClassRowMapper<Row> ROW = new DataClassRowMapper<>(Row.class);
    private final NamedParameterJdbcTemplate db;
    private final ObjectWriter manifestWriter;

    References(NamedParameterJdbcTemplate db, ObjectMapper json) {
        this.db = db;
        this.manifestWriter = json.copy().setSerializationInclusion(JsonInclude.Include.NON_NULL).writerFor(ReferenceManifest.class);
    }

    @Transactional(readOnly = true)
    AdminPage<Item> browse(Browse filter, int requestedPage, int pageSize) {
        var params = new MapSqlParameterSource();
        String where = browseWhere(filter, params);
        long total = Objects.requireNonNull(db.queryForObject("SELECT COUNT(*)" + where, params, Long.class));
        int page = AdminPage.clamp(requestedPage, pageSize, total);
        if (total == 0) return new AdminPage<>(List.of(), page, pageSize, 0);
        String order = " ORDER BY r.id DESC";
        if (filter.popular()) order = " ORDER BY r.popularity_rank, r.id DESC";
        if (filter.mixCostumes()) order = COSTUME_DISCOVERY_ORDER;
        params.addValue("limit", pageSize).addValue("offset", AdminPage.offset(page, pageSize));
        return new AdminPage<>(withRelations(db.query("SELECT r.*" + where + order + " LIMIT :limit OFFSET :offset", params, ROW)),
                page, pageSize, total);
    }

    private static String browseWhere(Browse filter, MapSqlParameterSource params) {
        var where = new StringBuilder(" FROM reference_item r WHERE 1 = 1");
        if (!filter.library().isEmpty()) {
            where.append(" AND r.library = :library");
            params.addValue("library", filter.library());
        }
        if (filter.published() != null) {
            where.append(" AND r.published = :published");
            params.addValue("published", filter.published());
        }
        if (filter.safe()) where.append(" AND NOT r.content_sensitive");
        if (filter.popular()) where.append(" AND r.popularity_rank IS NOT NULL");
        if (!filter.source().isEmpty()) {
            where.append(" AND r.source_key = :source");
            params.addValue("source", filter.source());
        }
        if (!filter.q().isBlank()) {
            where.append("""
                     AND (LOCATE(:q, r.title) > 0 OR LOCATE(:q, r.external_id) > 0 OR LOCATE(:q, r.source_name) > 0
                          OR LOCATE(:q, r.description) > 0 OR LOCATE(:q, r.prompt) > 0 OR EXISTS (
                            SELECT 1 FROM reference_item_facet t JOIN reference_facet f ON f.id = t.facet_id
                            WHERE t.item_id = r.id AND LOCATE(:q, f.label) > 0))
                    """);
            params.addValue("q", filter.q().strip());
        }
        if (!filter.variant().isEmpty() || !filter.view().isEmpty()) {
            where.append("""
                     AND EXISTS (SELECT 1 FROM reference_image i WHERE i.item_id = r.id
                         AND (:variant = '' OR i.variant = :variant) AND (:camera = '' OR i.camera_view = :camera))
                    """);
            params.addValue("variant", filter.variant()).addValue("camera", filter.view());
        }
        int index = 0;
        for (var entry : selectedFacets(filter).entrySet()) {
            String group = "group" + index;
            String values = "values" + index++;
            where.append("""
                     AND EXISTS (SELECT 1 FROM reference_item_facet t JOIN reference_facet f ON f.id = t.facet_id
                         WHERE t.item_id = r.id AND f.enabled AND f.group_key = :%s AND f.value_key IN (:%s))
                    """.formatted(group, values));
            params.addValue(group, entry.getKey()).addValue(values, entry.getValue());
        }
        return where.toString();
    }

    @Transactional(readOnly = true)
    byte[] export(Browse filter, List<Long> ids) throws IOException {
        var params = new MapSqlParameterSource();
        String where = browseWhere(filter, params);
        if (ids != null && !ids.isEmpty()) {
            where += " AND r.id IN (:ids)";
            params.addValue("ids", ids);
        }
        String sql = "SELECT r.*" + where + " AND r.id < :before ORDER BY r.id DESC LIMIT 200";
        var contents = new ByteArrayOutputStream();
        try (var zip = new ZipOutputStream(contents)) {
            long before = Long.MAX_VALUE;
            int batch = 0;
            while (true) {
                var rows = db.query(sql, params.addValue("before", before), ROW);
                if (rows.isEmpty()) break;
                before = rows.getLast().id();
                var items = withRelations(rows);
                for (boolean published : new boolean[]{true, false}) {
                    var group = items.stream().filter(item -> item.published() == published).map(Item::manifestItem).toList();
                    if (group.isEmpty()) continue;
                    zip.putNextEntry(new ZipEntry("references-%03d-%s.json".formatted(++batch, published ? "published" : "draft")));
                    zip.write(manifestWriter.writeValueAsBytes(new ReferenceManifest(1, published, group)));
                    zip.closeEntry();
                }
                if (rows.size() < 200) break;
            }
            if (batch == 0) throw missing();
        }
        return contents.toByteArray();
    }

    @Transactional(readOnly = true)
    Facets facets(String library, boolean safe) {
        var params = new MapSqlParameterSource("library", library).addValue("includeSensitive", !safe);
        var values = db.query("""
                SELECT f.group_key, f.value_key, f.label, COUNT(r.id) AS item_count, f.sort_order, f.content_sensitive
                FROM reference_facet f LEFT JOIN reference_item_facet t ON t.facet_id = f.id
                LEFT JOIN reference_item r ON r.id = t.item_id AND r.published AND (:includeSensitive OR NOT r.content_sensitive)
                WHERE f.library = :library AND f.enabled AND f.group_key <> 'source'
                    AND (:includeSensitive OR f.library <> 'pose' OR NOT f.content_sensitive)
                GROUP BY f.id, f.group_key, f.value_key, f.label, f.sort_order, f.content_sensitive
                ORDER BY f.sort_order, f.label, f.value_key
                """, params, new DataClassRowMapper<>(FacetCount.class));
        var sources = db.query("""
                WITH live_sources AS (
                    SELECT r.source_key, MAX(r.source_name) AS name, COUNT(*) AS item_count
                    FROM reference_item r
                """ + VISIBLE + """
                    GROUP BY r.source_key
                )
                SELECT f.value_key AS source_key, f.label AS name, COALESCE(s.item_count, 0) AS item_count, f.sort_order
                FROM reference_facet f LEFT JOIN live_sources s ON s.source_key = f.value_key
                WHERE f.library = :library AND f.group_key = 'source' AND f.enabled
                UNION ALL
                SELECT s.source_key, s.name, s.item_count, 9999 AS sort_order FROM live_sources s
                WHERE NOT EXISTS (SELECT 1 FROM reference_facet f
                    WHERE f.library = :library AND f.group_key = 'source' AND f.value_key = s.source_key)
                ORDER BY sort_order, name
                """, params, new DataClassRowMapper<>(SourceCount.class));
        return new Facets(values, sources);
    }

    @Transactional(readOnly = true)
    List<LibraryCount> counts(boolean safe) {
        return db.query("""
                SELECT library, COUNT(*) AS item_count
                FROM reference_item WHERE published = TRUE AND (:includeSensitive OR NOT content_sensitive)
                GROUP BY library
                """, Map.of("includeSensitive", !safe), new DataClassRowMapper<>(LibraryCount.class));
    }

    @Transactional(readOnly = true)
    Item random(String library, boolean safe) {
        var params = new MapSqlParameterSource("library", library).addValue("includeSensitive", !safe);
        long count = Objects.requireNonNull(db.queryForObject("SELECT COUNT(*) FROM reference_item r" + VISIBLE, params, Long.class));
        if (count == 0) throw missing();
        params.addValue("offset", ThreadLocalRandom.current().nextLong(count));
        return withRelations(db.query("SELECT r.* FROM reference_item r" + VISIBLE + " ORDER BY r.id LIMIT 1 OFFSET :offset", params, ROW))
                .getFirst();
    }

    @Transactional(readOnly = true)
    Item detail(long id, boolean publicOnly, boolean safe) {
        return withRelations(List.of(find(id, publicOnly, safe, false))).getFirst();
    }

    @Transactional
    Item create(ReferenceManifest.Item item) {
        validate(item);
        var params = fields(item, false);
        try {
            db.update(INSERT, params);
        } catch (DuplicateKeyException error) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "该来源编号已存在，可使用批量导入更新");
        }
        long id = findId(params);
        replaceRelations(id, item);
        return withRelations(List.of(find(id, false, false, false))).getFirst();
    }

    @Transactional
    Item edit(long id, ReferenceManifest.Item item) {
        validate(item);
        var row = find(id, false, false, true);
        if (!identity(item).equals(new Identity(row.library(), row.sourceKey(), row.externalId()))) {
            throw invalid("已入库素材的图库、来源编码和原站编号固定");
        }
        db.update("""
                UPDATE reference_item SET title = :title, description = :description, prompt = :prompt,
                  source_name = :sourceName, source_url = :sourceUrl, author = :author, license = :license,
                  content_sensitive = :sensitive, popularity_rank = :rank WHERE id = :id
                """, fields(item, false).addValue("id", id));
        replaceRelations(id, item);
        return withRelations(List.of(find(id, false, false, false))).getFirst();
    }

    @Transactional
    ImportResult ingest(ReferenceManifest manifest) {
        var unique = new HashSet<Identity>();
        for (int i = 0; i < manifest.items().size(); i++) {
            var item = manifest.items().get(i);
            try {
                validate(item);
                if (!unique.add(identity(item))) throw invalid("同批文件内存在重复来源编号");
            } catch (ResponseStatusException error) {
                throw invalid("第 " + (i + 1) + " 条（" + item.externalId() + "）：" + error.getReason());
            }
        }
        var items = manifest.items().stream().sorted(Comparator.comparing(ReferenceManifest.Item::library)
                .thenComparing(item -> item.source().key()).thenComparing(item -> item.externalId().strip())).toList();
        boolean publish = Boolean.TRUE.equals(manifest.publish());
        var ids = new ArrayList<Long>(items.size());
        for (var item : items) {
            var params = fields(item, publish);
            db.update(UPSERT, params);
            ids.add(findId(params));
        }
        for (int i = 0; i < items.size(); i++) replaceRelations(ids.get(i), items.get(i));
        return new ImportResult(items.size(), publish ? items.size() : 0);
    }

    @Transactional
    void setPublished(long id, boolean published) {
        find(id, false, false, true);
        db.update("UPDATE reference_item SET published = :published WHERE id = :id", Map.of("id", id, "published", published));
    }

    @Transactional
    void delete(long id) {
        if (db.update("DELETE FROM reference_item WHERE id = :id", Map.of("id", id)) == 0) throw missing();
    }

    @Transactional
    int setPublicationForSelection(List<Long> ids, boolean published) {
        return db.update("UPDATE reference_item SET published = :published WHERE id IN (:ids) AND published <> :published",
                Map.of("ids", ids, "published", published));
    }

    @Transactional
    int deleteSelection(List<Long> ids) {
        return db.update("DELETE FROM reference_item WHERE id IN (:ids)", Map.of("ids", ids));
    }

    private Row find(long id, boolean publicOnly, boolean safe, boolean lock) {
        String sql = "SELECT r.* FROM reference_item r WHERE r.id = :id"
                + (publicOnly ? " AND r.published = TRUE" : "")
                + (safe ? " AND NOT r.content_sensitive" : "")
                + (lock ? " FOR UPDATE" : "");
        return db.query(sql, Map.of("id", id), ROW).stream().findFirst().orElseThrow(References::missing);
    }

    private long findId(MapSqlParameterSource params) {
        return Objects.requireNonNull(db.queryForObject("SELECT id FROM reference_item WHERE " + IDENTITY + " FOR UPDATE", params, Long.class));
    }

    private void replaceRelations(long id, ReferenceManifest.Item item) {
        var key = Map.of("id", id);
        db.update("DELETE FROM reference_image WHERE item_id = :id", key);
        db.update("DELETE FROM reference_item_facet WHERE item_id = :id", key);
        int position = 0;
        for (var image : item.images()) {
            db.update("""
                    INSERT INTO reference_image (item_id, position, url, thumbnail_url, variant, camera_view, alt, width, height)
                    VALUES (:id, :position, :url, :thumbnail, :variant, :camera, :alt, :width, :height)
                    """, new MapSqlParameterSource("id", id).addValue("position", ++position)
                    .addValue("url", image.url()).addValue("thumbnail", image.thumbnailUrl())
                    .addValue("variant", image.variant()).addValue("camera", image.view())
                    .addValue("alt", blankToNull(image.alt())).addValue("width", image.width()).addValue("height", image.height()));
        }
        for (var facet : facetsOf(item).stream().sorted(Comparator.comparing(Facet::group).thenComparing(Facet::key)).toList()) {
            var params = Map.of("id", id, "library", item.library(), "facetGroup", facet.group(), "facetKey", facet.key(),
                    "label", facet.label().strip());
            db.update("""
                    INSERT INTO reference_facet (library, group_key, value_key, label)
                    VALUES (:library, :facetGroup, :facetKey, :label)
                    ON DUPLICATE KEY UPDATE id = id
                    """, params);
            db.update("""
                    INSERT INTO reference_item_facet (item_id, facet_id)
                    SELECT :id, id FROM reference_facet WHERE library = :library AND group_key = :facetGroup AND value_key = :facetKey
                    """, params);
        }
        if (item.library().equals("pose")) {
            db.update("""
                    UPDATE reference_item r
                    SET r.content_sensitive = TRUE
                    WHERE r.id = :id AND NOT r.content_sensitive AND EXISTS (
                        SELECT 1 FROM reference_item_facet t
                        JOIN reference_facet f ON f.id = t.facet_id
                        WHERE t.item_id = r.id AND f.library = 'pose' AND f.content_sensitive
                    )
                    """, key);
        }
    }

    private List<Item> withRelations(List<Row> rows) {
        if (rows.isEmpty()) return List.of();
        var params = Map.of("ids", rows.stream().map(Row::id).toList());
        var images = new LinkedHashMap<Long, List<Image>>();
        db.query("""
                SELECT * FROM reference_image WHERE item_id IN (:ids) ORDER BY item_id, position
                """, params, rs -> {
            images.computeIfAbsent(rs.getLong("item_id"), ignored -> new ArrayList<>()).add(new Image(
                    rs.getString("url"), rs.getString("thumbnail_url"), rs.getString("variant"), rs.getString("camera_view"),
                    rs.getString("alt"), rs.getObject("width", Integer.class), rs.getObject("height", Integer.class)));
        });
        var facets = new LinkedHashMap<Long, List<Facet>>();
        db.query("""
                SELECT t.item_id, f.group_key, f.value_key, f.label FROM reference_item_facet t
                JOIN reference_facet f ON f.id = t.facet_id WHERE t.item_id IN (:ids) ORDER BY f.group_key, f.label
                """, params, rs -> {
            facets.computeIfAbsent(rs.getLong("item_id"), ignored -> new ArrayList<>()).add(
                    new Facet(rs.getString("group_key"), rs.getString("value_key"), rs.getString("label")));
        });
        return rows.stream().map(row -> new Item(row.id(), row.library(), row.externalId(), row.title(), row.description(), row.prompt(),
                new Source(row.sourceKey(), row.sourceName(), row.sourceUrl()), row.author(), row.license(), row.contentSensitive(),
                row.popularityRank(), facets.getOrDefault(row.id(), List.of()), images.getOrDefault(row.id(), List.of()), row.published())).toList();
    }

    private static Map<String, List<String>> selectedFacets(Browse filter) {
        var groups = new LinkedHashMap<String, List<String>>();
        if (filter.facets() == null) return groups;
        for (String facet : filter.facets()) {
            String[] parts = facet.split(":", -1);
            if (parts.length != 2 || !ReferenceManifest.GROUPS.getOrDefault(filter.library(), java.util.Set.of()).contains(parts[0])
                    || parts[1].length() > 80 || !parts[1].matches(ReferenceManifest.KEY)) throw invalid("筛选项格式有误");
            groups.computeIfAbsent(parts[0], key -> new ArrayList<>()).add(parts[1]);
        }
        return groups;
    }

    private static void validate(ReferenceManifest.Item item) {
        checkUrl(item.source().url(), "来源");
        var keys = new HashSet<List<String>>();
        for (var facet : facetsOf(item)) {
            if (!ReferenceManifest.GROUPS.get(item.library()).contains(facet.group())) throw invalid("当前图库没有该筛选组：" + facet.group());
            if (!keys.add(List.of(facet.group(), facet.key()))) throw invalid("筛选项重复：" + facet.key());
        }
        for (var image : item.images()) {
            checkUrl(image.url(), "图片");
            if (image.thumbnailUrl() != null) checkUrl(image.thumbnailUrl(), "缩略图");
            if ((image.width() == null) != (image.height() == null)) throw invalid("图片宽高须同时填写");
        }
    }

    private static void checkUrl(String value, String label) {
        try {
            var url = URI.create(value);
            if (url.getHost() != null && url.getUserInfo() == null
                    && ("http".equals(url.getScheme()) || "https".equals(url.getScheme()))) return;
        } catch (IllegalArgumentException ignored) {
            // Return the same validation message for malformed and unsupported addresses.
        }
        throw invalid(label + "地址必须为有效的 HTTP 或 HTTPS URL");
    }

    private static List<Facet> facetsOf(ReferenceManifest.Item item) {
        return item.facets() == null ? List.of() : item.facets();
    }

    private static Identity identity(ReferenceManifest.Item item) {
        return new Identity(item.library(), item.source().key(), item.externalId().strip());
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }

    private static MapSqlParameterSource fields(ReferenceManifest.Item item, boolean publish) {
        return new MapSqlParameterSource("library", item.library()).addValue("sourceKey", item.source().key())
                .addValue("externalId", item.externalId().strip()).addValue("title", item.title().strip())
                .addValue("description", blankToNull(item.description())).addValue("prompt", blankToNull(item.prompt()))
                .addValue("sourceName", item.source().name().strip()).addValue("sourceUrl", item.source().url())
                .addValue("author", blankToNull(item.author())).addValue("license", blankToNull(item.license()))
                .addValue("sensitive", Boolean.TRUE.equals(item.sensitive())).addValue("rank", item.popularityRank()).addValue("publish", publish);
    }

    static ResponseStatusException invalid(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }

    private static ResponseStatusException missing() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "参考素材不存在");
    }

    record Browse(String library, String q, String source, String variant, String view, boolean popular, boolean safe,
                  Boolean published, List<String> facets, boolean mixCostumes) {}
    record Identity(String library, String sourceKey, String externalId) {}
    record Row(long id, String library, String externalId, String title, String description, String prompt, String sourceKey,
               String sourceName, String sourceUrl, String author, String license, boolean contentSensitive, Integer popularityRank, boolean published) {}
    record Item(long id, String library, String externalId, String title, String description, String prompt, Source source,
                String author, String license, boolean sensitive, Integer popularityRank, List<Facet> facets, List<Image> images, boolean published) {
        ReferenceManifest.Item manifestItem() {
            return new ReferenceManifest.Item(library, externalId, title, description, prompt, source, author, license,
                    sensitive, popularityRank, facets, images);
        }
    }
    record FacetCount(String groupKey, String valueKey, String label, long itemCount, int sortOrder, boolean contentSensitive) {}
    record SourceCount(String sourceKey, String name, long itemCount) {}
    record LibraryCount(String library, long itemCount) {}
    record Facets(List<FacetCount> values, List<SourceCount> sources) {}
    record ImportResult(int processed, int published) {}
}
