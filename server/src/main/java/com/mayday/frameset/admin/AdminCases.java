package com.mayday.frameset.admin;

import java.io.IOException;
import java.io.OutputStream;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.mayday.frameset.entity.FeedbackEntity;
import com.mayday.frameset.entity.PromptCaseEntity;
import com.mayday.frameset.entity.PromptMediaEntity;
import com.mayday.frameset.studio.StudioDriveSync;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import static com.mayday.frameset.admin.ImportFiles.invalid;

/**
 * 后台案例与纯提示词管理服务，负责筛选分页、CSV 导出、手动录入、编辑重排与审核状态流转。
 */
@Service
class AdminCases {
    private static final String REVIEW_ACTION = "publish|withdraw|republish";

    private final PromptCaseMapper promptCaseMapper;
    private final PromptMediaMapper promptMediaMapper;
    private final AdminFeedbackMapper feedbackMapper;
    private final AdminCaseMapper adminCaseMapper;
    private final AdminImports imports;
    private final AdminDictionaries dictionaries;
    private final StudioDriveSync studioDrive;

    AdminCases(PromptCaseMapper promptCaseMapper, PromptMediaMapper promptMediaMapper,
               AdminFeedbackMapper feedbackMapper, AdminCaseMapper adminCaseMapper,
               AdminImports imports, AdminDictionaries dictionaries, StudioDriveSync studioDrive) {
        this.promptCaseMapper = promptCaseMapper;
        this.promptMediaMapper = promptMediaMapper;
        this.feedbackMapper = feedbackMapper;
        this.adminCaseMapper = adminCaseMapper;
        this.imports = imports;
        this.dictionaries = dictionaries;
        this.studioDrive = studioDrive;
    }

    /**
     * 按主键游标向前翻页查询案例摘要（固定每页 40 条，多查 1 条用于判断是否还有下一页）。
     */
    Listing list(String status, Long before, Boolean promptOnly) {
        long cursor = before == null ? Long.MAX_VALUE : before;
        var rows = adminCaseMapper.listSummaries(status, cursor, promptOnly, 41);
        var page = rows.subList(0, Math.min(40, rows.size()));
        return new Listing(page, rows.size() > 40 ? page.getLast().id() : null);
    }

    /**
     * 按状态、分类、来源、关键词与纯提示词维度分页查询案例列表。
     */
    @Transactional(readOnly = true)
    AdminPage<CaseRow> page(String status, String category, String source, String sourceKey,
                            String search, Boolean promptOnly, int requestedPage, int pageSize) {
        String term = search.strip();
        long total = adminCaseMapper.countCases(status, category, source, sourceKey, term, promptOnly);
        int page = AdminPage.clamp(requestedPage, pageSize, total);
        if (total == 0) return new AdminPage<>(List.of(), page, pageSize, 0);
        var items = adminCaseMapper.pageCases(status, category, source, sourceKey, term, promptOnly,
                pageSize, AdminPage.offset(page, pageSize));
        return new AdminPage<>(items, page, pageSize, total);
    }

    /**
     * 按主键游标每批 500 条流式导出符合筛选条件（或指定 ID 列表）的案例为 CSV。
     */
    @Transactional(readOnly = true)
    void writeExport(OutputStream output, String status, String category, String source, String sourceKey,
                     String search, Boolean promptOnly, List<Long> ids) throws IOException {
        String term = search.strip();
        long before = Long.MAX_VALUE;
        var csv = new AdminCsv(output);
        csv.row("编号", "标识", "标题", "分类", "模型", "来源", "来源链接", "作者", "状态", "原文语言", "提示词原文", "中文提示词", "收录时间");
        while (true) {
            var entries = adminCaseMapper.exportCasesChunk(status, category, source, sourceKey, term, promptOnly, ids, before, 500);
            for (var entry : entries) {
                csv.row(entry.id(), entry.slug(), entry.title(), entry.category(), entry.modelName(),
                        entry.sourceName(), entry.sourceUrl(), entry.authorName(), entry.status(),
                        entry.originalLanguage(), entry.originalPrompt(), entry.chinesePrompt(), entry.collectedAt());
            }
            if (entries.size() < 500) break;
            csv.flush();
            before = entries.getLast().id();
        }
        csv.flush();
    }

    /**
     * 汇总列表页顶部筛选器所需的分类字典、各状态计数与来源计数。
     */
    @Transactional(readOnly = true)
    Filters filters(Boolean promptOnly) {
        var statuses = adminCaseMapper.countStatuses(promptOnly);
        var sources = adminCaseMapper.countSources(promptOnly);
        return new Filters(categories(""), statuses, sources);
    }

    /** 读取供案例编辑选择的分类。 */
    List<Dictionary> categories(String current) {
        return dictionaries.caseCategories(current);
    }

    /**
     * 查询单件案例完整详情（基本信息、关联标签、图片与逐图提示词、最近 40 条审核记录）。
     */
    @Transactional(readOnly = true)
    Detail detail(long id) {
        var entry = adminCaseMapper.findDetailEntry(id);
        if (entry == null) throw missing();
        var tags = adminCaseMapper.findCaseTags(id);
        var history = adminCaseMapper.findReviewHistory(id);
        var pictures = storedImages(id).stream().map(image -> new Picture(image.position(), image.altText(),
                image.width(), image.height(), "/api/admin/cases/" + id + "/media/" + image.position(), image.remoteUrl(),
                image.originalPrompt(), image.originalLanguage(), image.chinesePrompt())).toList();
        return new Detail(entry, tags, pictures, history);
    }

    /** 按图片位置读取后台案例媒体，允许预览未上架内容。 */
    StoredImage image(long id, int position) {
        return storedImages(id).stream().filter(row -> row.position() == position)
                .findFirst().orElseThrow(AdminCases::missing);
    }

    /**
     * 手动录入单件图文案例或纯提示词。
     * <p>通过 {@code manual:<UUID>} 外部编号加排他锁保证重复提交幂等，仅首次创建时写入标签与媒体。</p>
     */
    @Transactional
    Created create(ImportFiles.Batch input, boolean syncWallpaper, boolean publish, String username) {
        var item = singleCase(input);
        if (!item.externalId().matches("[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}")) {
            throw invalid("新增案例编号格式有误");
        }
        var source = input.manifest().source();
        boolean studioImage = source.key().equals("ai-studio") && !item.promptOnly();
        if (publish && !studioImage) throw invalid("仅合成台生成的图文案例支持保存时发布");
        String sourceName = dictionaries.registerSource(source);
        var saved = saveNewCase(input, item, sourceName, "manual-" + item.externalId(), "manual:" + item.externalId(),
                publish ? username : null);
        String sync = syncWallpaper && studioImage ? studioDrive.enqueue(saved.id(), item.title()) : null;
        return new Created(saved.id(), saved.status(), sync);
    }

    /** 将已确认的 X 帖子作为案例入库并发布。 */
    @Transactional
    Created createAndPublishXPost(ImportFiles.Batch input, String username) {
        var item = singleCase(input);
        var source = input.manifest().source();
        if (!source.key().equals("x") && !source.key().equals("twitter")) throw invalid("请选择 X 来源");
        String postId = XPostPreview.postId(item.sourceUrl());
        // 先锁定同来源字典行以串行化并发写入，避免重复生成同帖子 slug。
        String sourceName = dictionaries.registerSource(source, true);
        var saved = saveNewCase(input, item, sourceName, "x-post-" + postId, "x-post:" + postId, null);
        if (!saved.status().equals("PUBLISHED")) {
            transition(List.of(saved.id()), new Decision("publish", null), username);
        }
        return new Created(saved.id(), "PUBLISHED", null);
    }

    private ImportManifest.Item singleCase(ImportFiles.Batch input) {
        var manifest = input.manifest();
        if (manifest.cases().size() != 1) throw invalid("手动新增一次只保存一件作品");
        return manifest.cases().getFirst();
    }

    private SavedCase saveNewCase(ImportFiles.Batch input, ImportManifest.Item item, String sourceName,
                                  String slug, String externalId, String publishNewBy) {
        if (item.prompt().original().isBlank()) throw invalid("请填写提示词原文");
        AdminImports.validatePublicUrl(item.sourceUrl());
        if (item.rights().evidenceUrl() != null) AdminImports.validatePublicUrl(item.rights().evidenceUrl());

        String sourceKey = input.manifest().source().key();
        long categoryId = dictionaries.categoryForEdit(item.category(), 0);
        Long modelId = item.model() == null ? null : imports.modelId(item.model());
        boolean inserted = true;
        try {
            adminCaseMapper.insertNewCase(slug, item.title(), categoryId, modelId, sourceName, item.sourceUrl(),
                    sourceKey, externalId, item.author(), item.prompt().original(), item.prompt().language(),
                    item.prompt().chinese(), item.rights().license(), item.rights().evidenceUrl(), item.promptOnly());
        } catch (DuplicateKeyException duplicate) {
            // MariaDB 对无实际变更的 upsert 也可能返回影响行数为 1，因此捕获主键冲突以准确区分非首次插入。
            inserted = false;
        }
        var created = adminCaseMapper.lockManualCase(slug, sourceKey, externalId, item.promptOnly());
        if (created == null) throw new ResponseStatusException(HttpStatus.CONFLICT, "案例编号已被使用");
        if (inserted) {
            imports.replaceTags(created.id(), item.tags());
            imports.saveImages(created.id(), input, item.images());
            // 仅发布首次保存的成图，重试不能覆盖管理员后来设置的下架或草稿状态。
            if (publishNewBy != null) {
                transition(List.of(created.id()), new Decision("publish", null), publishNewBy);
                return new SavedCase(created.id(), "PUBLISHED");
            }
        } else if (externalId.startsWith("x-post:") && !item.promptOnly()) {
            completePostImages(created.id(), input, item.images());
        }
        return created;
    }

    /** 持有案例行锁时为重导的 X 帖子补图，不覆盖原图、管理员排序或逐图提示词。 */
    private void completePostImages(long id, ImportFiles.Batch input, List<ImportManifest.Image> images) {
        var stored = storedImages(id);
        if (images.size() <= stored.size()) return;

        // 原图被手工替换过时无法可靠判断缺图，避免把旧版图片再追加回来。
        var missing = new LinkedHashMap<String, ImportManifest.Image>();
        for (var image : images) missing.put(image.url(), image);
        for (var image : stored) {
            if (image.remoteUrl() == null || missing.remove(image.remoteUrl()) == null) {
                throw invalid("已有图片与原帖不一致，请核对案例图片后再补图");
            }
        }
        int lastPosition = stored.isEmpty() ? 0 : stored.getLast().position();
        imports.appendImages(id, input, List.copyOf(missing.values()), lastPosition);
    }

    /**
     * 批量删除案例：先按升序 ID 加排他锁避免死锁，再显式清理无级联外键的反馈记录，最后删除主表记录。
     */
    @Transactional
    Deletion delete(List<Long> ids) {
        var uniqueIds = ids.stream().distinct().sorted().toList();
        var existing = adminCaseMapper.lockIdsForDelete(uniqueIds);
        if (existing.isEmpty()) return new Deletion(0);
        feedbackMapper.delete(Wrappers.<FeedbackEntity>lambdaQuery().in(FeedbackEntity::getCaseId, existing));
        return new Deletion(promptCaseMapper.deleteByIds(existing));
    }

    /**
     * 编辑单件案例的基础字段、来源覆盖、标签与图片清单。
     * <p>对案例行加排他锁后校验：纯提示词不可带图、图文案例必须留图、来源链接及可选授权依据链接合法。</p>
     */
    @Transactional
    void edit(long id, Edit edit) {
        var current = adminCaseMapper.lockForEdit(id);
        if (current == null) throw missing();
        if (current.promptOnly() && !edit.images().isEmpty()) throw invalid("纯提示词不能包含图片");
        if (!current.promptOnly() && edit.images().isEmpty()) throw invalid("请保留案例图片");
        boolean requiresOriginal = current.promptOnly() || !current.originalPrompt().isBlank();
        if ((requiresOriginal && edit.prompt().original().isBlank()) || edit.images().stream()
                .anyMatch(image -> image.prompt() != null && image.prompt().original().isBlank())) {
            throw invalid("请填写提示词原文");
        }
        AdminImports.validatePublicUrl(edit.sourceUrl());
        if (edit.rights().evidenceUrl() != null) AdminImports.validatePublicUrl(edit.rights().evidenceUrl());
        long categoryId = dictionaries.categoryForEdit(edit.category(), current.categoryId());
        String sourceOverride = current.sourceOverrideKey();
        if (edit.sourceKey() != null && !edit.sourceKey().equals(current.sourceDictKey())) {
            sourceOverride = dictionaries.sourceForEdit(edit.sourceKey());
        }
        Long model = edit.model() == null ? null : imports.modelId(edit.model());
        // 使用 LambdaUpdateWrapper 显式置值，确保可空字段（如模型、作者、中文提示词、授权信息）能被清空为 NULL。
        promptCaseMapper.update(null, Wrappers.<PromptCaseEntity>lambdaUpdate()
                .set(PromptCaseEntity::getTitle, edit.title())
                .set(PromptCaseEntity::getCategoryId, categoryId)
                .set(PromptCaseEntity::getModelId, model)
                .set(PromptCaseEntity::getSourceOverrideKey, sourceOverride)
                .set(PromptCaseEntity::getSourceUrl, edit.sourceUrl())
                .set(PromptCaseEntity::getAuthorName, edit.author())
                .set(PromptCaseEntity::getOriginalPrompt, edit.prompt().original())
                .set(PromptCaseEntity::getOriginalLanguage, edit.prompt().language())
                .set(PromptCaseEntity::getChinesePrompt, edit.prompt().chinese())
                .set(PromptCaseEntity::getRightsLicense, edit.rights().license())
                .set(PromptCaseEntity::getRightsEvidenceUrl, edit.rights().evidenceUrl())
                .eq(PromptCaseEntity::getId, id));
        imports.replaceTags(id, edit.tags());
        if (!current.promptOnly()) reorderImages(id, edit.images());
    }

    /**
     * 执行单条或批量上下架状态流转，并批量追加操作日志。
     * <p>简化后的正式状态机规则（仅上架/下架，无送审环节）：
     * <ul>
     *   <li>{@code publish}（兼容 {@code republish}）：DRAFT / UNPUBLISHED / PENDING_REVIEW / REJECTED → PUBLISHED</li>
     *   <li>{@code withdraw}：PUBLISHED → UNPUBLISHED</li>
     * </ul></p>
     */
    @Transactional
    ReviewResult transition(List<Long> ids, Decision decision, String username) {
        var uniqueIds = ids.stream().distinct().sorted().toList();
        var rows = adminCaseMapper.lockForReview(uniqueIds);
        if (rows.size() != uniqueIds.size()) {
            if (uniqueIds.size() == 1) throw missing();
            throw new ResponseStatusException(HttpStatus.CONFLICT, "所选案例已变化，请刷新后再操作");
        }
        String action = decision.action().equals("republish") ? "publish" : decision.action();
        String status = switch (action) {
            case "publish" -> "PUBLISHED";
            case "withdraw" -> "UNPUBLISHED";
            default -> throw invalid("未知操作");
        };
        for (var row : rows) {
            require(switch (action) {
                case "publish" -> !row.status().equals("PUBLISHED");
                case "withdraw" -> row.status().equals("PUBLISHED");
                default -> false;
            });
            if (status.equals("PUBLISHED")) {
                requirePublicationData(row);
            }
        }
        String note = decision.note() == null ? null : decision.note().strip();
        int updated = adminCaseMapper.updateReviewStatus(uniqueIds, status);
        adminCaseMapper.insertReviewRecords(uniqueIds, action, note, username);
        return new ReviewResult(updated);
    }

    /**
     * 校验上架所需的前置内容（来源链接，以及纯提示词的原文或图文案例的图片），仅提示实际缺失项。
     */
    private void requirePublicationData(ReviewTarget row) {
        var missing = new java.util.ArrayList<String>(2);
        if (row.sourceUrl() == null || row.sourceUrl().isBlank()) missing.add("来源链接");
        if (row.promptOnly()) {
            if (row.originalPrompt() == null || row.originalPrompt().isBlank()) missing.add("提示词原文");
        } else if (!row.hasMedia()) {
            missing.add("图片");
        }
        if (!missing.isEmpty()) {
            throw invalid("上架前须补齐：" + String.join("、", missing));
        }
    }

    private List<StoredImage> storedImages(long id) {
        return adminCaseMapper.findStoredImages(id);
    }

    /**
     * 按前端提交的新顺序重建案例图片列表：校验位置集合与原图一一对应，若替换了远程链接则重新校验地址与像素上限。
     */
    private void reorderImages(long id, List<ImageEdit> edits) {
        var current = new HashMap<Integer, StoredImage>();
        for (var stored : storedImages(id)) current.put(stored.position(), stored);
        var positions = new HashSet<Integer>();
        for (var edit : edits) positions.add(edit.position());
        if (positions.size() != edits.size() || !positions.equals(current.keySet())) {
            throw invalid("图片清单须包含本案例的完整图片");
        }

        promptMediaMapper.delete(Wrappers.<PromptMediaEntity>lambdaQuery().eq(PromptMediaEntity::getCaseId, id));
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
            var entity = new PromptMediaEntity();
            entity.setCaseId(id);
            entity.setPosition(++position);
            entity.setStorageKey(replaced ? null : file.storageKey());
            entity.setMimeType(replaced ? null : file.mimeType());
            entity.setRemoteUrl(remoteUrl);
            entity.setWidth(width);
            entity.setHeight(height);
            entity.setAltText(edit.alt());
            entity.setOriginalPrompt(prompt == null ? null : prompt.original());
            entity.setOriginalLanguage(prompt == null ? null : prompt.language());
            entity.setChinesePrompt(prompt == null ? null : prompt.chinese());
            promptMediaMapper.insert(entity);
        }
    }

    private static void require(boolean allowed) {
        if (!allowed) throw new ResponseStatusException(HttpStatus.CONFLICT, "案例状态已变化，请刷新后再操作");
    }

    private static ResponseStatusException missing() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "案例或图片不存在");
    }

    /** 按游标返回的案例摘要列表。 */
    record Listing(List<Summary> items, Long nextBefore) {}
    /** 后台列表所需的案例与封面信息。 */
    record Summary(long id, String slug, String title, String sourceName, String status, boolean demo, String category,
                   boolean promptOnly) {}
    /** 组装案例摘要前的数据库投影。 */
    record CaseRow(long id, String slug, String title, String sourceName, String status, boolean demo, String category,
                   String modelName, String originalPrompt, LocalDateTime collectedAt, String sourceType, Integer mediaPosition,
                   boolean promptOnly) {}
    /** 按上下架状态统计的案例数。 */
    record StatusCount(String status, long count) {}
    /** 按来源统计的案例数。 */
    record SourceCount(String key, String name, long count) {}
    /** 案例列表的分类、状态及来源筛选项。 */
    record Filters(List<Dictionary> categories, List<StatusCount> statuses, List<SourceCount> sources) {}
    /** 案例详情的基础资料与授权信息。 */
    record Entry(long id, String slug, String title, String sourceName, String sourceDictKey, String sourceUrl, String authorName,
                 String originalPrompt, String originalLanguage, String chinesePrompt, String status, boolean demo,
                 String rightsLicense, String rightsEvidenceUrl, String category, String modelKey, String modelName,
                 boolean promptOnly) {}
    /** 分类、模型或标签的编码及显示名称。 */
    record Dictionary(String key, String name) {}
    /** 保存后用于判断是否需要发布的案例状态。 */
    record SavedCase(long id, String status) {}
    /** 向编辑器返回的案例标识、状态及云盘同步结果。 */
    record Created(long id, String status, @JsonInclude(JsonInclude.Include.NON_NULL) String driveSync) {}
    /** 实际删除的案例数量。 */
    record Deletion(int deleted) {}
    /** 限制单次批量删除的案例标识集合。 */
    record DeleteSelection(@NotNull @Size(min = 1, max = 50) List<@NotNull @Min(1) Long> ids) {}
    /** 案例图片及其独立的提示词资料。 */
    record Picture(int position, String alt, int width, int height, String url, String remoteUrl,
                   String originalPrompt, String originalLanguage, String chinesePrompt) {}
    /** 单次审核的动作、备注和操作人。 */
    record Review(String action, String note, String reviewedBy, LocalDateTime createdAt) {}
    /** 供详情弹窗展示的案例资料、图片及操作记录。 */
    record Detail(Entry entry, List<Dictionary> tags, List<Picture> images, List<Review> history) {}
    /** 读取媒体时使用的存储位置与图片元数据。 */
    record StoredImage(int position, String storageKey, String mimeType, String remoteUrl, int width, int height, String altText,
                       String originalPrompt, String originalLanguage, String chinesePrompt, boolean demo) {}
    /** 编辑前锁定的案例资料，用于核对变更。 */
    record EditTarget(long categoryId, String status, String rightsLicense, String rightsEvidenceUrl, String originalPrompt,
                      String sourceDictKey, String sourceOverrideKey, boolean promptOnly) {}
    /** 审核前锁定的状态和授权依据。 */
    record ReviewTarget(String status, String rightsLicense, String rightsEvidenceUrl, String sourceUrl, boolean hasMedia,
                        boolean promptOnly, String originalPrompt) {}
    /** 按位置修改的图片说明及提示词。 */
    record ImageEdit(@Min(1) int position, @NotBlank @Size(max = 180) String alt,
                     @Valid ImportManifest.Prompt prompt, @Size(max = 2048) String remoteUrl,
                     @Min(1) @Max(8192) Integer width, @Min(1) @Max(8192) Integer height) {}
    /** 管理员提交的案例资料及图片变更。 */
    record Edit(@NotBlank @Size(max = 180) String title,
                @Size(max = 80) String sourceKey,
                @NotBlank @Size(max = 2048) String sourceUrl,
                @Size(max = 180) String author,
                @NotBlank @Size(max = 80) String category,
                @Valid ImportManifest.Entry model,
                @Valid @NotNull ImportManifest.Rights rights,
                @Valid @NotNull ImportManifest.Prompt prompt,
                @NotNull @Size(max = 16) List<ImportManifest.@NotNull @Valid Entry> tags,
                @NotNull List<@NotNull @Valid ImageEdit> images) {}
    /** 单次审核的动作与备注。 */
    record Decision(@NotBlank @Pattern(regexp = REVIEW_ACTION) String action,
                    @Size(max = 1000) String note) {}
    /** 批量审核的目标案例和统一决策。 */
    record ReviewSelection(@NotNull @Size(min = 1, max = 50) List<@NotNull @Min(1) Long> ids,
                           @NotNull @Valid Decision decision) {}
    /** 本次审核实际更新的数量。 */
    record ReviewResult(int updated) {}
}
