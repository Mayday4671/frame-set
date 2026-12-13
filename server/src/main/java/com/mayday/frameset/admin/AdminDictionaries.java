package com.mayday.frameset.admin;

import java.util.List;
import java.util.Optional;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.mayday.frameset.entity.CategoryEntity;
import com.mayday.frameset.entity.ModelDictEntity;
import com.mayday.frameset.entity.SourceDictEntity;
import com.mayday.frameset.entity.TagEntity;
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
 * 后台字典管理服务，覆盖分类、来源、模型与标签四类词典的增改启停与导入校验。
 */
@Service
class AdminDictionaries {
    private final CategoryMapper categoryMapper;
    private final SourceDictMapper sourceDictMapper;
    private final ModelDictMapper modelDictMapper;
    private final TagMapper tagMapper;
    private final AdminDictionaryMapper dictionaryMapper;

    AdminDictionaries(CategoryMapper categoryMapper, SourceDictMapper sourceDictMapper,
                      ModelDictMapper modelDictMapper, TagMapper tagMapper,
                      AdminDictionaryMapper dictionaryMapper) {
        this.categoryMapper = categoryMapper;
        this.sourceDictMapper = sourceDictMapper;
        this.modelDictMapper = modelDictMapper;
        this.tagMapper = tagMapper;
        this.dictionaryMapper = dictionaryMapper;
    }

    /**
     * 查询分类、来源、模型、标签四类全量词典及各自关联的案例数量。
     */
    @Transactional(readOnly = true)
    Index list() {
        return new Index(dictionaryMapper.options("categories", null, 0), dictionaryMapper.options("sources", null, 0),
                dictionaryMapper.options("models", null, 0), dictionaryMapper.options("tags", null, 0));
    }

    /** 分页读取指定字典的选项和使用统计。 */
    @Transactional(readOnly = true)
    Page page(String section, int requestedPage, int pageSize) {
        Dictionary.forSection(section);
        var summary = dictionaryMapper.summary(section);
        int page = AdminPage.clamp(requestedPage, pageSize, summary.total());
        List<Option> items = summary.total() == 0 ? List.of()
                : dictionaryMapper.options(section, pageSize, AdminPage.offset(page, pageSize));
        return new Page(section, items, page, pageSize, summary.total(), summary.maxSortOrder());
    }

    /**
     * 新增指定词典分组的条目，编码重复时返回 409 冲突。
     */
    void create(String section, Create input) {
        var dictionary = Dictionary.forSection(section);
        String name = dictionary.checkedName(input.name());
        try {
            switch (dictionary) {
                case CATEGORY -> {
                    var entity = new CategoryEntity();
                    entity.setSlug(input.key());
                    entity.setName(name);
                    entity.setSortOrder(input.sortOrder());
                    categoryMapper.insert(entity);
                }
                case SOURCE -> {
                    var entity = new SourceDictEntity();
                    entity.setSlug(input.key());
                    entity.setName(name);
                    entity.setSortOrder(input.sortOrder());
                    sourceDictMapper.insert(entity);
                }
                case MODEL -> {
                    var entity = new ModelDictEntity();
                    entity.setSlug(input.key());
                    entity.setName(name);
                    entity.setSortOrder(input.sortOrder());
                    modelDictMapper.insert(entity);
                }
                case TAG -> {
                    var entity = new TagEntity();
                    entity.setSlug(input.key());
                    entity.setName(name);
                    entity.setSortOrder(input.sortOrder());
                    tagMapper.insert(entity);
                }
            }
        } catch (DuplicateKeyException error) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "该编码已存在");
        }
    }

    /**
     * 修改指定词典项的名称与排序权重，不存在时返回 404。
     */
    void edit(String section, String key, Edit input) {
        var dictionary = Dictionary.forSection(section);
        String name = dictionary.checkedName(input.name());
        int matched = switch (dictionary) {
            case CATEGORY -> categoryMapper.update(null, Wrappers.<CategoryEntity>lambdaUpdate()
                    .set(CategoryEntity::getName, name)
                    .set(CategoryEntity::getSortOrder, input.sortOrder())
                    .eq(CategoryEntity::getSlug, key));
            case SOURCE -> sourceDictMapper.update(null, Wrappers.<SourceDictEntity>lambdaUpdate()
                    .set(SourceDictEntity::getName, name)
                    .set(SourceDictEntity::getSortOrder, input.sortOrder())
                    .eq(SourceDictEntity::getSlug, key));
            case MODEL -> modelDictMapper.update(null, Wrappers.<ModelDictEntity>lambdaUpdate()
                    .set(ModelDictEntity::getName, name)
                    .set(ModelDictEntity::getSortOrder, input.sortOrder())
                    .eq(ModelDictEntity::getSlug, key));
            case TAG -> tagMapper.update(null, Wrappers.<TagEntity>lambdaUpdate()
                    .set(TagEntity::getName, name)
                    .set(TagEntity::getSortOrder, input.sortOrder())
                    .eq(TagEntity::getSlug, key));
        };
        checkUpdated(dictionary, key, matched);
    }

    /**
     * 切换指定词典项的启用/停用状态。
     */
    void setEnabled(String section, String key, Status input) {
        var dictionary = Dictionary.forSection(section);
        int matched = switch (dictionary) {
            case CATEGORY -> categoryMapper.update(null, Wrappers.<CategoryEntity>lambdaUpdate()
                    .set(CategoryEntity::getEnabled, input.enabled())
                    .eq(CategoryEntity::getSlug, key));
            case SOURCE -> sourceDictMapper.update(null, Wrappers.<SourceDictEntity>lambdaUpdate()
                    .set(SourceDictEntity::getEnabled, input.enabled())
                    .eq(SourceDictEntity::getSlug, key));
            case MODEL -> modelDictMapper.update(null, Wrappers.<ModelDictEntity>lambdaUpdate()
                    .set(ModelDictEntity::getEnabled, input.enabled())
                    .eq(ModelDictEntity::getSlug, key));
            case TAG -> tagMapper.update(null, Wrappers.<TagEntity>lambdaUpdate()
                    .set(TagEntity::getEnabled, input.enabled())
                    .eq(TagEntity::getSlug, key));
        };
        checkUpdated(dictionary, key, matched);
    }

    /**
     * 查询案例编辑器可选分类列表（包含已启用分类及当前案例正在使用的历史分类）。
     */
    List<AdminCases.Dictionary> caseCategories(String current) {
        return categoryMapper.selectList(Wrappers.<CategoryEntity>lambdaQuery()
                        .select(CategoryEntity::getSlug, CategoryEntity::getName)
                        .eq(CategoryEntity::getEnabled, true)
                        .or()
                        .eq(CategoryEntity::getSlug, current)
                        .orderByAsc(CategoryEntity::getSortOrder, CategoryEntity::getId))
                .stream()
                .map(row -> new AdminCases.Dictionary(row.getSlug(), row.getName()))
                .toList();
    }

    /**
     * 查询案例编辑器可选来源列表（仅已启用且排除 {@code legacy:} 历史占位来源）。
     */
    List<AdminCases.Dictionary> caseSources() {
        return sourceDictMapper.selectList(Wrappers.<SourceDictEntity>lambdaQuery()
                        .select(SourceDictEntity::getSlug, SourceDictEntity::getName)
                        .eq(SourceDictEntity::getEnabled, true)
                        .notLikeRight(SourceDictEntity::getSlug, "legacy:")
                        .orderByAsc(SourceDictEntity::getSortOrder, SourceDictEntity::getName, SourceDictEntity::getSlug))
                .stream()
                .map(row -> new AdminCases.Dictionary(row.getSlug(), row.getName()))
                .toList();
    }

    /**
     * 查询案例编辑器可选模型列表（包含已启用模型及当前案例正在使用的旧模型）。
     */
    List<AdminCases.Dictionary> caseModels(String current) {
        return modelDictMapper.selectList(Wrappers.<ModelDictEntity>lambdaQuery()
                        .select(ModelDictEntity::getSlug, ModelDictEntity::getName)
                        .eq(ModelDictEntity::getEnabled, true)
                        .or()
                        .eq(ModelDictEntity::getSlug, current)
                        .orderByAsc(ModelDictEntity::getSortOrder, ModelDictEntity::getName, ModelDictEntity::getId))
                .stream()
                .map(row -> new AdminCases.Dictionary(row.getSlug(), row.getName()))
                .toList();
    }

    /**
     * 按关键词检索已启用标签，前缀匹配优先，最多返回 24 条。
     */
    List<AdminCases.Dictionary> searchCaseTags(String search) {
        return dictionaryMapper.searchCaseTags(search.strip());
    }

    /**
     * 若 UPDATE 影响行数为 0（值未变或记录不存在），通过存在性查询区分“无变更”与“404 不存在”。
     */
    private void checkUpdated(Dictionary dictionary, String key, int matched) {
        if (matched > 0) return;
        boolean exists = switch (dictionary) {
            case CATEGORY -> categoryMapper.exists(Wrappers.<CategoryEntity>lambdaQuery().eq(CategoryEntity::getSlug, key));
            case SOURCE -> sourceDictMapper.exists(Wrappers.<SourceDictEntity>lambdaQuery().eq(SourceDictEntity::getSlug, key));
            case MODEL -> modelDictMapper.exists(Wrappers.<ModelDictEntity>lambdaQuery().eq(ModelDictEntity::getSlug, key));
            case TAG -> tagMapper.exists(Wrappers.<TagEntity>lambdaQuery().eq(TagEntity::getSlug, key));
        };
        if (!exists) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "字典项不存在");
    }

    /**
     * 导入预览时解析来源展示名；若非已完成的历史批次且来源已被停用则拒绝导入。
     */
    String previewSourceName(ImportManifest.Source source, boolean batchComplete) {
        var existing = source(source.key(), false).orElseGet(() -> new Source(source.name(), true));
        if (!batchComplete && !existing.enabled()) throw invalid("来源已停用：" + source.key());
        return existing.name();
    }

    /**
     * 导入或新增入库时自动注册缺失来源并加共享锁校验其处于启用状态。
     */
    String registerSource(ImportManifest.Source source) {
        return registerSource(source, false);
    }

    /** 登记导入素材所需的来源字典项。 */
    String registerSource(ImportManifest.Source source, boolean lockForUpdate) {
        if (lockForUpdate || source(source.key(), false).isEmpty()) {
            // 即使来源行已存在，upsert 也会对其加行级写锁以串行化并发操作。
            dictionaryMapper.insertSourceIgnore(source.key(), source.name());
        }
        var existing = source(source.key(), true).orElseThrow();
        if (!existing.enabled()) throw invalid("来源已停用：" + source.key());
        return existing.name();
    }

    /**
     * 预览阶段校验导入清单中的分类未被停用。
     */
    void validateImportCategory(String key) {
        category(key, false).ifPresent(category -> checkCategoryEnabled(key, category));
    }

    /**
     * 导入入库时自动注册缺失分类并加共享锁确认未停用，返回分类主键 ID。
     */
    long registerCategory(String key, String name) {
        if (category(key, false).isEmpty()) {
            dictionaryMapper.insertCategoryIgnore(key, name == null ? key : name);
        }
        var category = category(key, true).orElseThrow();
        checkCategoryEnabled(key, category);
        return category.id();
    }

    /**
     * 编辑/新增案例时校验目标分类存在；若切换了分类则要求新分类处于启用状态（保留原停用分类允许通过）。
     */
    long categoryForEdit(String key, long currentCategoryId) {
        var category = category(key, true).orElseThrow(() -> invalid("未知分类：" + key));
        if (category.id() != currentCategoryId) checkCategoryEnabled(key, category);
        return category.id();
    }

    /**
     * 编辑案例切换来源覆盖项时加共享锁校验新来源已启用且非 legacy 来源。
     */
    String sourceForEdit(String key) {
        String matched = dictionaryMapper.findEditableSourceForShare(key);
        if (matched == null) throw invalid("该来源不可选：" + key);
        return matched;
    }

    private Optional<Category> category(String key, boolean lock) {
        if (lock) {
            var locked = dictionaryMapper.findCategoryForShare(key);
            return locked == null ? Optional.empty() : Optional.of(new Category(locked.id(), locked.enabled()));
        }
        var entity = categoryMapper.selectOne(Wrappers.<CategoryEntity>lambdaQuery()
                .select(CategoryEntity::getId, CategoryEntity::getEnabled)
                .eq(CategoryEntity::getSlug, key));
        return entity == null ? Optional.empty()
                : Optional.of(new Category(entity.getId(), Boolean.TRUE.equals(entity.getEnabled())));
    }

    private Optional<Source> source(String key, boolean lock) {
        if (lock) {
            var locked = dictionaryMapper.findSourceForShare(key);
            return locked == null ? Optional.empty() : Optional.of(new Source(locked.name(), locked.enabled()));
        }
        var entity = sourceDictMapper.selectOne(Wrappers.<SourceDictEntity>lambdaQuery()
                .select(SourceDictEntity::getName, SourceDictEntity::getEnabled)
                .eq(SourceDictEntity::getSlug, key));
        return entity == null ? Optional.empty()
                : Optional.of(new Source(entity.getName(), Boolean.TRUE.equals(entity.getEnabled())));
    }

    private static void checkCategoryEnabled(String key, Category category) {
        if (!category.enabled()) throw invalid("分类已停用：" + key);
    }

    /** 按字典类型限定可操作的数据范围。 */
    private enum Dictionary {
        CATEGORY(100),
        SOURCE(180),
        MODEL(100),
        TAG(100);

        private final int maxNameLength;

        Dictionary(int maxNameLength) {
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

        /** 去除首尾空白后按字典类型校验名称长度。 */
        String checkedName(String value) {
            var name = value.strip();
            if (name.length() > maxNameLength) throw invalid("名称最多 " + maxNameLength + " 个字符");
            return name;
        }
    }

    /** 分类选项的查询结果。 */
    private record Category(long id, boolean enabled) {}
    /** 素材来源的查询结果。 */
    private record Source(String name, boolean enabled) {}
    /** 后台字典选项及关联案例数量。 */
    record Option(String key, String name, int sortOrder, long caseCount, boolean enabled) {}
    /** 单个字典分区的分页数据及排序上限。 */
    record Page(String section, List<Option> items, int page, int pageSize, long total, int maxSortOrder) {}
    /** 供编辑表单使用的分类、来源、模型和标签索引。 */
    record Index(List<Option> categories, List<Option> sources, List<Option> models, List<Option> tags) {}
    /** 新字典项的编码和展示属性。 */
    record Create(@NotBlank @Size(max = 80) @Pattern(regexp = ImportManifest.KEY) String key,
                  @NotBlank @Size(max = 180) String name, @Min(0) @Max(9999) int sortOrder) {}
    /** 允许修改的名称与排序值。 */
    record Edit(@NotBlank @Size(max = 180) String name, @Min(0) @Max(9999) int sortOrder) {}
    /** 字典项的启用状态。 */
    record Status(@NotNull Boolean enabled) {}
}
