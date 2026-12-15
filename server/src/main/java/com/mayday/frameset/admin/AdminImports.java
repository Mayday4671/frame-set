package com.mayday.frameset.admin;

import java.io.IOException;
import java.io.OutputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonUnwrapped;
import com.mayday.frameset.entity.ImportBatchEntity;
import com.mayday.frameset.entity.ModelDictEntity;
import com.mayday.frameset.entity.PromptCaseTagEntity;
import com.mayday.frameset.entity.PromptMediaEntity;
import com.mayday.frameset.media.MediaStorage;
import com.mayday.frameset.media.UploadedImage;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import static com.mayday.frameset.admin.ImportFiles.invalid;

/**
 * 后台素材导入服务，负责 Manifest 清单校验、幂等批次入库、媒体文件持久化及历史批次导出。
 */
@Service
class AdminImports {
    private final ImportBatchMapper importBatchMapper;
    private final PromptMediaMapper promptMediaMapper;
    private final PromptCaseTagMapper promptCaseTagMapper;
    private final ModelDictMapper modelDictMapper;
    private final AdminDictionaryMapper dictionaryMapper;
    private final AdminCaseMapper adminCaseMapper;
    private final MediaStorage media;
    private final AdminDictionaries dictionaries;

    AdminImports(ImportBatchMapper importBatchMapper,
                 PromptMediaMapper promptMediaMapper, PromptCaseTagMapper promptCaseTagMapper,
                 ModelDictMapper modelDictMapper, AdminDictionaryMapper dictionaryMapper,
                 AdminCaseMapper adminCaseMapper, MediaStorage media, AdminDictionaries dictionaries) {
        this.importBatchMapper = importBatchMapper;
        this.promptMediaMapper = promptMediaMapper;
        this.promptCaseTagMapper = promptCaseTagMapper;
        this.modelDictMapper = modelDictMapper;
        this.dictionaryMapper = dictionaryMapper;
        this.adminCaseMapper = adminCaseMapper;
        this.media = media;
        this.dictionaries = dictionaries;
    }

    /**
     * 预检上传清单与附件（不写库）：校验来源/分类启用状态，并通过单次批量查询标记库中已有来源编号。
     */
    Preview preview(ImportFiles.Batch input) {
        validate(input.manifest());
        var source = input.manifest().source();
        boolean batchComplete = importBatchMapper.exists(Wrappers.<ImportBatchEntity>lambdaQuery()
                .eq(ImportBatchEntity::getFingerprint, input.fingerprint())
                .eq(ImportBatchEntity::getComplete, true));
        String sourceName = dictionaries.previewSourceName(source, batchComplete);
        if (!batchComplete) categoryNames(input.manifest()).keySet().forEach(dictionaries::validateImportCategory);
        var externalIds = input.manifest().cases().stream().map(ImportManifest.Item::externalId).toList();
        var existing = new HashSet<>(adminCaseMapper.findExistingExternalIds(source.key(), externalIds));
        var entries = input.manifest().cases().stream().map(item -> new PreviewItem(
                item.externalId(), item.title(), item.sourceUrl(), item.rights().license(),
                item.rights().evidenceUrl(), item.prompt().original(), existing.contains(item.externalId())
        )).toList();
        return new Preview(sourceName, entries);
    }

    /**
     * 按清单指纹加排他锁。重复提交已完成的批次时，本次新增为零，保留原批次统计供超时重试时核对。
     */
    @Transactional
    ImportResult save(ImportFiles.Batch input, boolean publish, String username) {
        var manifest = input.manifest();
        validate(manifest);
        var source = manifest.source();
        importBatchMapper.insertIgnore(input.fingerprint(), source.key(), source.name(), manifest.cases().size(), username);
        var batch = importBatchMapper.lockByFingerprint(input.fingerprint());
        if (batch.complete()) {
            var replay = new Batch(batch.id(), batch.sourceName(), batch.totalCases(), 0, true,
                    batch.createdBy(), batch.createdAt());
            return new ImportResult(replay, batch.importedCases());
        }

        String sourceName = dictionaries.registerSource(source);
        var categoryIds = new HashMap<String, Long>();
        categoryNames(manifest).forEach((key, name) -> categoryIds.put(key, dictionaries.registerCategory(key, name)));
        // 按编码升序一次性预注册本批去重后的模型与标签字典，避免 1000 条大批量导入产生重复写库与加锁争用。
        var modelIds = new HashMap<String, Long>();
        distinctModels(manifest).forEach((key, entry) -> modelIds.put(key, modelId(entry)));
        distinctTags(manifest).forEach(dictionaryMapper::insertTagIgnore);

        var added = new ArrayList<Long>();
        for (var item : manifest.cases().stream().sorted(Comparator.comparing(ImportManifest.Item::externalId)).toList()) {
            Long modelId = item.model() == null ? null : modelIds.get(item.model().key());
            var id = saveCase(input, batch.id(), item, categoryIds.get(item.category()), modelId, sourceName);
            if (id != null) added.add(id);
        }

        // 清单已校验来源和图片。在同一事务内只上架实际新增项，避免预检后并发导入的重复项被改写。
        if (publish && !added.isEmpty()) {
            adminCaseMapper.updateReviewStatus(added, "PUBLISHED");
            adminCaseMapper.insertReviewRecords(added, "publish", null, username);
        }
        int imported = added.size();
        importBatchMapper.update(null, Wrappers.<ImportBatchEntity>lambdaUpdate()
                .set(ImportBatchEntity::getImportedCases, imported)
                .set(ImportBatchEntity::getComplete, true)
                .eq(ImportBatchEntity::getId, batch.id()));
        var completed = new Batch(batch.id(), sourceName, batch.totalCases(), imported, true, username, batch.createdAt());
        return new ImportResult(completed, null);
    }

    /**
     * 获取最近 100 条导入批次记录。
     */
    List<Batch> batches() {
        return importBatchMapper.listBatches(100, 0);
    }

    /**
     * 页码分页查询导入批次历史。
     */
    @Transactional(readOnly = true)
    AdminPage<Batch> page(int requestedPage, int pageSize) {
        long total = importBatchMapper.selectCount(null);
        int page = AdminPage.clamp(requestedPage, pageSize, total);
        if (total == 0) return new AdminPage<>(List.of(), page, pageSize, 0);
        var items = importBatchMapper.listBatches(pageSize, AdminPage.offset(page, pageSize));
        return new AdminPage<>(items, page, pageSize, total);
    }

    /**
     * 按主键游标每批 500 条流式导出全部导入批次历史为 CSV。
     */
    @Transactional(readOnly = true)
    void writeExport(OutputStream output) throws IOException {
        var csv = new AdminCsv(output);
        csv.row("批次编号", "来源", "总条数", "新增导入", "重复跳过", "操作人", "导入时间", "状态");
        long before = Long.MAX_VALUE;
        while (true) {
            var batches = importBatchMapper.listBatchesBefore(before, 500);
            for (var batch : batches) {
                csv.row(batch.id(), batch.sourceName(), batch.totalCases(), batch.importedCases(),
                        batch.complete() ? batch.totalCases() - batch.importedCases() : null,
                        batch.createdBy(), batch.createdAt(), batch.complete() ? "已完成" : "处理中");
            }
            if (batches.size() < 500) break;
            csv.flush();
            before = batches.getLast().id();
        }
        csv.flush();
    }

    /**
     * 保存单条导入案例：通过 {@code (source_key, external_id)} 唯一键防重，若为新入库则批量关联标签并写入图片。
     */
    private Long saveCase(ImportFiles.Batch input, long batch, ImportManifest.Item item, long categoryId,
                          Long modelId, String sourceName) {
        var source = input.manifest().source();
        var prefix = HexFormat.of().formatHex(UploadedImage.digest()
                .digest(item.externalId().getBytes(StandardCharsets.UTF_8))).substring(0, 24);
        adminCaseMapper.insertImportedCaseIgnore(source.key() + "-" + prefix, item.title(), categoryId, modelId,
                sourceName, item.sourceUrl(), source.key(), item.externalId(), item.author(),
                item.prompt().original(), item.prompt().language(), item.prompt().chinese(), "DRAFT",
                item.rights().license(), item.rights().evidenceUrl(), batch);
        var row = adminCaseMapper.lockImportedCase(source.key(), item.externalId());
        if (!Objects.equals(row.importBatchId(), batch)) return null;

        var tagSlugs = item.tags().stream().map(ImportManifest.Entry::key).distinct().sorted().toList();
        if (!tagSlugs.isEmpty()) adminCaseMapper.insertCaseTagsIgnore(row.id(), tagSlugs);
        saveImages(row.id(), input, item.images());
        return row.id();
    }

    /**
     * 落盘本地上传图片（如有）并按顺序写入 {@code tbl_case_media} 记录。
     * 若当前数据库事务回滚，自动清理本次新落盘的文件避免产生孤儿文件。
     */
    void saveImages(long caseId, ImportFiles.Batch input, List<ImportManifest.Image> images) {
        appendImages(caseId, input, images, 0);
    }

    /** 从已有图片的末尾接续编号，保留原图片和独立提示词。 */
    void appendImages(long caseId, ImportFiles.Batch input, List<ImportManifest.Image> images, int position) {
        for (var image : images) {
            var asset = image.file() == null ? null : input.assets().get(image.file());
            var prompt = image.prompt();
            var entity = new PromptMediaEntity();
            entity.setCaseId(caseId);
            entity.setPosition(++position);
            entity.setStorageKey(asset == null ? null : media.saveUpload("imports", asset));
            entity.setMimeType(asset == null ? null : asset.type());
            entity.setRemoteUrl(image.url());
            entity.setWidth(image.width());
            entity.setHeight(image.height());
            entity.setAltText(image.alt());
            entity.setOriginalPrompt(prompt == null ? null : prompt.original());
            entity.setOriginalLanguage(prompt == null ? null : prompt.language());
            entity.setChinesePrompt(prompt == null ? null : prompt.chinese());
            promptMediaMapper.insert(entity);
        }
    }

    private static Map<String, String> categoryNames(ImportManifest manifest) {
        var names = new TreeMap<String, String>();
        for (var item : manifest.cases()) names.putIfAbsent(item.category(), item.categoryName());
        return names;
    }

    private static Map<String, ImportManifest.Entry> distinctModels(ImportManifest manifest) {
        var models = new TreeMap<String, ImportManifest.Entry>();
        for (var item : manifest.cases()) {
            if (item.model() != null) models.putIfAbsent(item.model().key(), item.model());
        }
        return models;
    }

    private static Map<String, String> distinctTags(ImportManifest manifest) {
        var tags = new TreeMap<String, String>();
        for (var item : manifest.cases()) {
            for (var tag : item.tags()) tags.putIfAbsent(tag.key(), tag.name());
        }
        return tags;
    }

    /**
     * 确保模型字典存在并返回主键 ID（不存在时自动补录）。
     */
    long modelId(ImportManifest.Entry model) {
        dictionaryMapper.insertModelIgnore(model.key(), model.name());
        return Objects.requireNonNull(modelDictMapper.selectOne(Wrappers.<ModelDictEntity>lambdaQuery()
                .select(ModelDictEntity::getId)
                .eq(ModelDictEntity::getSlug, model.key()))).getId();
    }

    /**
     * 全量替换指定案例的关联标签：先清空旧关联，再按编码升序补录缺失标签并批量重建关联（降低并发加锁顺序冲突）。
     */
    void replaceTags(long id, List<ImportManifest.Entry> tags) {
        promptCaseTagMapper.delete(Wrappers.<PromptCaseTagEntity>lambdaQuery()
                .eq(PromptCaseTagEntity::getCaseId, id));
        var sorted = new TreeMap<String, String>();
        for (var tag : tags) sorted.putIfAbsent(tag.key(), tag.name());
        if (sorted.isEmpty()) return;
        sorted.forEach(dictionaryMapper::insertTagIgnore);
        adminCaseMapper.insertCaseTagsIgnore(id, List.copyOf(sorted.keySet()));
    }

    private void validate(ImportManifest manifest) {
        var seen = new HashSet<String>();
        for (var item : manifest.cases()) {
            if (!seen.add(item.externalId())) throw invalid("清单中的来源编号重复：" + item.externalId());
            validatePublicUrl(item.sourceUrl());
            if (item.rights().evidenceUrl() != null) validatePublicUrl(item.rights().evidenceUrl());
            if (!item.rights().complete() && item.images().stream().anyMatch(image -> image.file() != null)) {
                throw invalid("有本地图片的案例须填写展示授权：" + item.title());
            }
        }
    }

    /**
     * 校验来源链接与授权依据链接为合法的公开 HTTP/HTTPS 地址（禁止包含 userinfo）。
     */
    static void validatePublicUrl(String value) {
        try {
            var url = URI.create(value);
            if (url.getHost() != null && url.getUserInfo() == null
                    && ("https".equalsIgnoreCase(url.getScheme()) || "http".equalsIgnoreCase(url.getScheme()))) return;
        } catch (IllegalArgumentException ignored) {
            // 非法地址与不支持的协议返回统一校验提示。
        }
        throw invalid("来源和授权依据必须是有效的 HTTP 或 HTTPS 地址");
    }

    /** 已入库的案例及其所属批次。 */
    record ImportedCase(long id, Long importBatchId) {}
    /** 导入批次进度及来源信息。 */
    record Batch(long id, String sourceName, int totalCases, int importedCases, boolean complete,
                 String createdBy, LocalDateTime createdAt) {}
    /** 入库结果和关联的批次信息。 */
    record ImportResult(@JsonUnwrapped Batch batch,
                        @JsonInclude(JsonInclude.Include.NON_NULL) Integer previousImportedCases) {}
    /** 正式入库前的清单预览。 */
    record Preview(String sourceName, List<PreviewItem> cases) {}
    /** 单条待导入案例的来源及授权摘要。 */
    record PreviewItem(String externalId, String title, String sourceUrl, String license, String evidenceUrl,
                       String prompt, boolean duplicate) {}
}
