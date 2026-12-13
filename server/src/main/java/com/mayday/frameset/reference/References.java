package com.mayday.frameset.reference;

import java.io.IOException;
import java.io.OutputStream;
import java.net.URI;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.ObjectWriter;
import com.mayday.frameset.admin.AdminPage;
import com.mayday.frameset.entity.ReferenceImageEntity;
import com.mayday.frameset.entity.ReferenceItemEntity;
import com.mayday.frameset.entity.ReferenceItemFacetEntity;
import com.mayday.frameset.media.MediaStorage;
import com.mayday.frameset.media.UploadedImage;
import com.mayday.frameset.reference.ReferenceManifest.Facet;
import com.mayday.frameset.reference.ReferenceManifest.Image;
import com.mayday.frameset.reference.ReferenceManifest.Source;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

/**
 * 参考图库核心业务服务，覆盖三大参考库（动作/服装/人像）的浏览、随机抽取、批量导入导出与后台维护。
 */
@Service
class References {
    private final ReferenceItemMapper itemMapper;
    private final ReferenceImageMapper imageMapper;
    private final ReferenceItemFacetMapper itemFacetMapper;
    private final ReferenceMapper referenceMapper;
    private final ObjectWriter manifestWriter;
    private final MediaStorage media;

    References(ReferenceItemMapper itemMapper, ReferenceImageMapper imageMapper,
               ReferenceItemFacetMapper itemFacetMapper, ReferenceMapper referenceMapper,
               ObjectMapper json, MediaStorage media) {
        this.media = media;
        this.itemMapper = itemMapper;
        this.imageMapper = imageMapper;
        this.itemFacetMapper = itemFacetMapper;
        this.referenceMapper = referenceMapper;
        this.manifestWriter = json.copy().setDefaultPropertyInclusion(JsonInclude.Include.NON_NULL)
                .writerFor(ReferenceManifest.class);
    }

    /**
     * 按多维条件分页浏览参考素材，并批量拼装每条素材的关联图片与筛选标签（避免 N+1 查询）。
     */
    @Transactional(readOnly = true)
    AdminPage<Item> browse(Browse filter, int requestedPage, int pageSize) {
        var facetGroups = selectedFacets(filter);
        String term = filter.q().strip();
        long total = referenceMapper.countBrowse(filter, term, facetGroups);
        int page = AdminPage.clamp(requestedPage, pageSize, total);
        if (total == 0) return new AdminPage<>(List.of(), page, pageSize, 0);
        var rows = referenceMapper.pageBrowse(filter, term, facetGroups, pageSize, AdminPage.offset(page, pageSize));
        return new AdminPage<>(withRelations(rows), page, pageSize, total);
    }

    /**
     * 延迟获取导出输出流的回调接口，确保确认存在可导出记录后再写入响应头与响应流（便于空结果正常返回 404）。
     */
    @FunctionalInterface
    interface ExportStreamOpener {
        /** 为流式导出打开目标输出流。 */
        OutputStream open() throws IOException;
    }

    /**
     * 按主键游标每批 200 条流式导出参考素材，并按已发布/草稿拆分为多个 Manifest JSON 直接写入 ZIP 输出流（避免大批量导出占用堆内存）。
     */
    @Transactional(readOnly = true)
    void writeExport(Browse filter, List<Long> ids, ExportStreamOpener opener) throws IOException {
        var facetGroups = selectedFacets(filter);
        String term = filter.q().strip();
        long before = Long.MAX_VALUE;
        var firstRows = referenceMapper.exportChunk(filter, term, facetGroups, ids, before, 200);
        if (firstRows.isEmpty()) throw missing();
        try (var zip = new ZipOutputStream(opener.open())) {
            int batch = 0;
            var rows = firstRows;
            while (!rows.isEmpty()) {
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
                rows = referenceMapper.exportChunk(filter, term, facetGroups, ids, before, 200);
            }
            zip.finish();
        }
    }

    /**
     * 查询指定图库的筛选标签计数及来源分布（来源融合字典定义与线上实时数据）。
     */
    @Transactional(readOnly = true)
    Facets facets(String library, boolean safe) {
        return new Facets(referenceMapper.findFacetCounts(library, !safe, true),
                referenceMapper.findSourceCounts(library, !safe, true));
    }

    /** 后台需要按来源和标签管理未发布素材，前台即使关闭安全模式也仅统计已发布项。 */
    @Transactional(readOnly = true)
    Facets adminFacets(String library) {
        return new Facets(referenceMapper.findFacetCounts(library, true, false),
                referenceMapper.findSourceCounts(library, true, false));
    }

    /**
     * 统计三大参考图库各自的已发布素材数量。
     */
    @Transactional(readOnly = true)
    List<LibraryCount> counts(boolean safe) {
        return referenceMapper.findLibraryCounts(!safe);
    }

    /**
     * 在当前可见集合内均匀随机抽取一条参考素材。
     */
    @Transactional(readOnly = true)
    Item random(String library, boolean safe) {
        long count = itemMapper.selectCount(Wrappers.<ReferenceItemEntity>lambdaQuery()
                .eq(ReferenceItemEntity::getLibrary, library)
                .eq(ReferenceItemEntity::getPublished, true)
                .eq(safe, ReferenceItemEntity::getContentSensitive, false));
        if (count == 0) throw missing();
        long offset = ThreadLocalRandom.current().nextLong(count);
        var row = referenceMapper.findRandomRow(library, !safe, offset);
        if (row == null) throw missing();
        return withRelations(List.of(row)).getFirst();
    }

    /**
     * 查询单条参考素材详情（前台调用开启 {@code publicOnly} 仅允许访问已发布素材）。
     */
    @Transactional(readOnly = true)
    Item detail(long id, boolean publicOnly, boolean safe) {
        return withRelations(List.of(find(id, publicOnly, safe, false))).getFirst();
    }

    /**
     * 批量查询已发布的参考素材详情（用于收藏列表与合成台组合回显），保持入参 ID 顺序并过滤下架或受限项。
     */
    @Transactional(readOnly = true)
    List<Item> savedByIds(List<Long> ids, boolean safe) {
        var unique = ids.stream().filter(Objects::nonNull).filter(id -> id > 0).distinct().limit(60).toList();
        if (unique.isEmpty()) return List.of();
        var byId = new LinkedHashMap<Long, Item>();
        for (var item : withRelations(referenceMapper.findPublishedByIds(unique, safe))) {
            byId.put(item.id(), item);
        }
        return unique.stream().map(byId::get).filter(Objects::nonNull).toList();
    }

    /**
     * 新增单条参考素材（默认草稿状态），同步写入图片与标签关联。
     */
    @Transactional
    Item create(ReferenceManifest.Item item, List<MultipartFile> files) {
        validate(item, files.size());
        var entity = toEntity(item, false);
        try {
            itemMapper.insert(entity);
        } catch (DuplicateKeyException error) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "该来源编号已存在，可使用批量导入更新");
        }
        long id = Objects.requireNonNull(entity.getId());
        replaceRelations(id, item, files);
        return withRelations(List.of(find(id, false, false, false))).getFirst();
    }

    /**
     * 编辑单条参考素材：加排他锁校验自然主键（图库/来源编码/原站编号）未被篡改，随后更新主表与关联关系。
     */
    @Transactional
    Item edit(long id, ReferenceManifest.Item item, List<MultipartFile> files) {
        validate(item, files.size());
        var row = find(id, false, false, true);
        if (!identity(item).equals(new Identity(row.library(), row.sourceKey(), row.externalId()))) {
            throw invalid("已入库素材的图库、来源编码和原站编号固定");
        }
        // 使用 LambdaUpdateWrapper 显式写入，确保可空字段（简介、提示词、作者、授权、热度排名）可被清空。
        itemMapper.update(null, Wrappers.<ReferenceItemEntity>lambdaUpdate()
                .set(ReferenceItemEntity::getTitle, item.title().strip())
                .set(ReferenceItemEntity::getDescription, blankToNull(item.description()))
                .set(ReferenceItemEntity::getPrompt, blankToNull(item.prompt()))
                .set(ReferenceItemEntity::getSourceName, item.source().name().strip())
                .set(ReferenceItemEntity::getSourceUrl, item.source().url())
                .set(ReferenceItemEntity::getAuthor, blankToNull(item.author()))
                .set(ReferenceItemEntity::getLicense, blankToNull(item.license()))
                .set(ReferenceItemEntity::getContentSensitive, Boolean.TRUE.equals(item.sensitive()))
                .set(ReferenceItemEntity::getPopularityRank, item.popularityRank())
                .eq(ReferenceItemEntity::getId, id));
        replaceRelations(id, item, files);
        return withRelations(List.of(find(id, false, false, false))).getFirst();
    }

    /**
     * 批量导入参考素材清单：先全量校验并按自然主键排序防并发死锁，再逐条幂等 Upsert 并重建图片/标签关联。
     */
    @Transactional
    ImportResult ingest(ReferenceManifest manifest, boolean skipExisting) {
        var unique = new HashSet<Identity>();
        for (int i = 0; i < manifest.items().size(); i++) {
            var item = manifest.items().get(i);
            try {
                validate(item, 0);
                if (!unique.add(identity(item))) throw invalid("同批文件内存在重复来源编号");
            } catch (ResponseStatusException error) {
                throw invalid("第 " + (i + 1) + " 条（" + item.externalId() + "）：" + error.getReason());
            }
        }
        var items = manifest.items().stream().sorted(Comparator.comparing(ReferenceManifest.Item::library)
                .thenComparing(item -> item.source().key()).thenComparing(item -> item.externalId().strip())).toList();
        boolean publish = Boolean.TRUE.equals(manifest.publish());
        var pending = new LinkedHashMap<Long, ReferenceManifest.Item>();
        for (var item : items) {
            var entity = toEntity(item, publish);
            if (skipExisting) {
                // 从 X 重导只补新图，由唯一键处理并发重复，保留管理员维护的标签和发布状态。
                try {
                    itemMapper.insert(entity);
                } catch (DuplicateKeyException duplicate) {
                    continue;
                }
                pending.put(Objects.requireNonNull(entity.getId()), item);
            } else {
                referenceMapper.upsertItem(entity);
                var id = referenceMapper.lockItemId(entity.getLibrary(), entity.getSourceKey(), entity.getExternalId());
                pending.put(Objects.requireNonNull(id), item);
            }
        }
        pending.forEach((id, item) -> replaceRelations(id, item, List.of()));
        return new ImportResult(pending.size(), publish ? pending.size() : 0);
    }

    /** 更新单条参考素材的可见状态。 */
    @Transactional
    void setPublished(long id, boolean published) {
        find(id, false, false, true);
        itemMapper.update(null, Wrappers.<ReferenceItemEntity>lambdaUpdate()
                .set(ReferenceItemEntity::getPublished, published)
                .eq(ReferenceItemEntity::getId, id));
    }

    /** 删除指定参考素材及其关联数据。 */
    @Transactional
    void delete(long id) {
        if (itemMapper.deleteById(id) == 0) throw missing();
    }

    /** 批量变更所选素材的发布状态。 */
    @Transactional
    int setPublicationForSelection(List<Long> ids, boolean published) {
        return itemMapper.update(null, Wrappers.<ReferenceItemEntity>lambdaUpdate()
                .set(ReferenceItemEntity::getPublished, published)
                .in(ReferenceItemEntity::getId, ids)
                .ne(ReferenceItemEntity::getPublished, published));
    }

    /** 批量删除所选参考素材。 */
    @Transactional
    int deleteSelection(List<Long> ids) {
        return itemMapper.deleteByIds(ids);
    }

    private Row find(long id, boolean publicOnly, boolean safe, boolean lock) {
        var row = referenceMapper.findRow(id, publicOnly, safe, lock);
        if (row == null) throw missing();
        return row;
    }

    /**
     * 重建指定参考素材的图片列表与标签关联；若属于动作库且命中敏感标签，自动提升主记录为敏感内容。
     */
    private void replaceRelations(long id, ReferenceManifest.Item item, List<MultipartFile> files) {
        imageMapper.delete(Wrappers.<ReferenceImageEntity>lambdaQuery().eq(ReferenceImageEntity::getItemId, id));
        itemFacetMapper.delete(Wrappers.<ReferenceItemFacetEntity>lambdaQuery().eq(ReferenceItemFacetEntity::getItemId, id));
        int position = 0;
        // 清单在写入前已验证序号与附件总数，只有占位项消耗附件，外链不改变顺序。
        var uploads = files.iterator();
        for (var image : item.images()) {
            if (image.url().startsWith("upload:")) {
                var file = uploads.next();
                try {
                    var asset = UploadedImage.inspect(file, file.getOriginalFilename());
                    media.saveUpload("references", asset);
                    image = new Image(ReferenceMediaController.url(id, asset.filename()), null, image.variant(),
                            image.view(), image.alt(), asset.width(), asset.height());
                } catch (IOException ex) {
                    throw invalid("图片 " + (position + 1) + " 无法读取，请检查文件是否损坏");
                }
            } else if (image.url().matches(ReferenceMediaController.LOCAL_URL)) {
                String file = image.url().substring(image.url().lastIndexOf('/') + 1);
                media.localImage("references/" + file, ReferenceMediaController.mime(file));
                image = new Image(ReferenceMediaController.url(id, file), image.thumbnailUrl(), image.variant(),
                        image.view(), image.alt(), image.width(), image.height());
            }
            var entity = new ReferenceImageEntity();
            entity.setItemId(id);
            entity.setPosition(++position);
            entity.setUrl(image.url());
            entity.setThumbnailUrl(image.thumbnailUrl());
            entity.setVariant(image.variant());
            entity.setCameraView(image.view());
            entity.setAlt(blankToNull(image.alt()));
            entity.setWidth(image.width());
            entity.setHeight(image.height());
            imageMapper.insert(entity);
        }
        for (var facet : facetsOf(item).stream().sorted(Comparator.comparing(Facet::group).thenComparing(Facet::key)).toList()) {
            referenceMapper.insertFacetIgnore(item.library(), facet.group(), facet.key(), facet.label().strip());
            referenceMapper.insertItemFacet(id, item.library(), facet.group(), facet.key());
        }
        if (item.library().equals("pose")) {
            referenceMapper.markSensitivePoseIfNeeded(id);
        }
    }

    /**
     * 批量加载素材主记录对应的图片与标签，组装为完整的 {@link Item} 响应对象列表。
     */
    private List<Item> withRelations(List<Row> rows) {
        if (rows.isEmpty()) return List.of();
        var ids = rows.stream().map(Row::id).toList();
        var drafts = new HashSet<>(rows.stream().filter(row -> !row.published()).map(Row::id).toList());
        var images = new LinkedHashMap<Long, List<Image>>();
        for (var img : imageMapper.selectList(Wrappers.<ReferenceImageEntity>lambdaQuery()
                .in(ReferenceImageEntity::getItemId, ids)
                .orderByAsc(ReferenceImageEntity::getItemId, ReferenceImageEntity::getPosition))) {
            String url = img.getUrl();
            if (url.startsWith("/api/v1/references/") && drafts.contains(img.getItemId())) {
                url = url.replace("/api/v1/", "/api/admin/");
            }
            images.computeIfAbsent(img.getItemId(), ignored -> new ArrayList<>()).add(new Image(
                    url, img.getThumbnailUrl(), img.getVariant(), img.getCameraView(),
                    img.getAlt(), img.getWidth(), img.getHeight()));
        }
        var facets = new LinkedHashMap<Long, List<Facet>>();
        for (var facet : referenceMapper.findItemFacets(ids)) {
            facets.computeIfAbsent(facet.itemId(), ignored -> new ArrayList<>())
                    .add(new Facet(facet.groupKey(), facet.valueKey(), facet.label()));
        }
        return rows.stream().map(row -> new Item(row.id(), row.library(), row.externalId(), row.title(), row.description(), row.prompt(),
                new Source(row.sourceKey(), row.sourceName(), row.sourceUrl()), row.author(), row.license(), row.contentSensitive(),
                row.popularityRank(), facets.getOrDefault(row.id(), List.of()), images.getOrDefault(row.id(), List.of()), row.published())).toList();
    }

    private static List<ReferenceMapper.FacetGroup> selectedFacets(Browse filter) {
        var groups = new LinkedHashMap<String, List<String>>();
        if (filter.facets() == null) return List.of();
        for (String facet : filter.facets()) {
            String[] parts = facet.split(":", -1);
            if (parts.length != 2 || !ReferenceManifest.GROUPS.getOrDefault(filter.library(), Set.of()).contains(parts[0])
                    || parts[1].length() > 80 || !parts[1].matches(ReferenceManifest.KEY)) throw invalid("筛选项格式有误");
            groups.computeIfAbsent(parts[0], key -> new ArrayList<>()).add(parts[1]);
        }
        return groups.entrySet().stream()
                .map(entry -> new ReferenceMapper.FacetGroup(entry.getKey(), entry.getValue()))
                .toList();
    }

    private static void validate(ReferenceManifest.Item item, int fileCount) {
        checkUrl(item.source().url(), "来源");
        var keys = new HashSet<List<String>>();
        for (var facet : facetsOf(item)) {
            if (!ReferenceManifest.GROUPS.get(item.library()).contains(facet.group())) throw invalid("当前图库没有该筛选组：" + facet.group());
            if (!keys.add(List.of(facet.group(), facet.key()))) throw invalid("筛选项重复：" + facet.key());
        }
        int uploads = 0;
        for (var image : item.images()) {
            if (image.url().equals("upload:" + uploads)) uploads++;
            else if (!image.url().matches(ReferenceMediaController.LOCAL_URL)) checkUrl(image.url(), "图片");
            if (image.thumbnailUrl() != null) checkUrl(image.thumbnailUrl(), "缩略图");
            if ((image.width() == null) != (image.height() == null)) throw invalid("图片宽高须同时填写");
        }
        if (uploads != fileCount) throw invalid("参考图片与上传文件数量不一致");
    }

    private static void checkUrl(String value, String label) {
        try {
            var url = URI.create(value);
            if (url.getHost() != null && url.getUserInfo() == null
                    && ("http".equals(url.getScheme()) || "https".equals(url.getScheme()))) return;
        } catch (IllegalArgumentException ignored) {
            // 格式错误或非 HTTP/HTTPS 协议统一返回相同提示。
        }
        throw invalid(label + "地址必须为有效的 HTTP 或 HTTPS URL");
    }

    private static List<Facet> facetsOf(ReferenceManifest.Item item) {
        if (item.facets() == null) return List.of();
        if (!"portrait".equals(item.library())) return item.facets();
        // 部分人脸清单用图库名表示类型。校验和入库统一使用 type，让新编码自动建项、已有编码复用字典。
        return item.facets().stream()
                .map(facet -> "portrait".equals(facet.group()) ? new Facet("type", facet.key(), facet.label()) : facet)
                .toList();
    }

    private static Identity identity(ReferenceManifest.Item item) {
        return new Identity(item.library(), item.source().key(), item.externalId().strip());
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }

    private static ReferenceItemEntity toEntity(ReferenceManifest.Item item, boolean publish) {
        var entity = new ReferenceItemEntity();
        entity.setLibrary(item.library());
        entity.setSourceKey(item.source().key());
        entity.setExternalId(item.externalId().strip());
        entity.setTitle(item.title().strip());
        entity.setDescription(blankToNull(item.description()));
        entity.setPrompt(blankToNull(item.prompt()));
        entity.setSourceName(item.source().name().strip());
        entity.setSourceUrl(item.source().url());
        entity.setAuthor(blankToNull(item.author()));
        entity.setLicense(blankToNull(item.license()));
        entity.setContentSensitive(Boolean.TRUE.equals(item.sensitive()));
        entity.setPopularityRank(item.popularityRank());
        entity.setPublished(publish);
        return entity;
    }

    static ResponseStatusException invalid(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }

    private static ResponseStatusException missing() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "参考素材不存在");
    }

    /** 图库检索参数，包含来源、机位、筛选项和可见范围。 */
    record Browse(String library, String q, String source, String variant, String view, boolean popular, boolean safe,
                  Boolean published, List<String> facets, boolean mixCostumes) {}
    /** 用于识别重复导入的图库、来源及原站编号。 */
    record Identity(String library, String sourceKey, String externalId) {}
    /** 尚未装配图片与标签的素材查询行。 */
    record Row(long id, String library, String externalId, String title, String description, String prompt, String sourceKey,
               String sourceName, String sourceUrl, String author, String license, boolean contentSensitive, Integer popularityRank, boolean published) {}
    /** 供图库展示与导出的完整素材。 */
    record Item(long id, String library, String externalId, String title, String description, String prompt, Source source,
                String author, String license, boolean sensitive, Integer popularityRank, List<Facet> facets, List<Image> images, boolean published) {
        /** 将已装配的素材转换为可再次导入的清单条目。 */
        ReferenceManifest.Item manifestItem() {
            return new ReferenceManifest.Item(library, externalId, title, description, prompt, source, author, license,
                    sensitive, popularityRank, facets, images);
        }
    }
    /** 筛选项统计与敏感内容标记。 */
    record FacetCount(String groupKey, String valueKey, String label, long itemCount, int sortOrder, boolean contentSensitive) {}
    /** 每个来源下的可用素材数量。 */
    record SourceCount(String sourceKey, String name, long itemCount) {}
    /** 按图库统计的素材数量。 */
    record LibraryCount(String library, long itemCount) {}
    /** 筛选面板的选项与来源统计。 */
    record Facets(List<FacetCount> values, List<SourceCount> sources) {}
    /** 本次处理与发布的素材数量。 */
    record ImportResult(int processed, int published) {}
}
