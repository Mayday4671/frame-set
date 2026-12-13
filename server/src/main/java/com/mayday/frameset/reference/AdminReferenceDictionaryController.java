package com.mayday.frameset.reference;

import java.util.List;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.mayday.frameset.entity.ReferenceFacetEntity;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * 后台参考图库筛选字典管理接口，使用 MyBatis-Plus 维护各图库分组下的筛选项。
 */
@RestController
@RequestMapping("/api/admin/references/dictionary/{library}/{group}")
class AdminReferenceDictionaryController {
    private final ReferenceFacetMapper facetMapper;
    private final ReferenceMapper referenceMapper;

    AdminReferenceDictionaryController(ReferenceFacetMapper facetMapper, ReferenceMapper referenceMapper) {
        this.facetMapper = facetMapper;
        this.referenceMapper = referenceMapper;
    }

    /**
     * 查询指定图库与筛选组下的全部字典项及各自关联素材计数。
     */
    @GetMapping
    List<Option> list(@PathVariable @Pattern(regexp = ReferenceManifest.LIBRARY) String library, @PathVariable String group) {
        checkGroup(library, group);
        return referenceMapper.listDictionaryOptions(library, group);
    }

    /**
     * 新增参考字典项（同图库+分组下编码重复返回 409）。
     */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    void create(@PathVariable @Pattern(regexp = ReferenceManifest.LIBRARY) String library, @PathVariable String group,
                @RequestBody @Valid Create input) {
        checkGroup(library, group);
        var entity = new ReferenceFacetEntity();
        entity.setLibrary(library);
        entity.setGroupKey(group);
        entity.setValueKey(input.key());
        entity.setLabel(input.name().strip());
        entity.setSortOrder(input.sortOrder());
        entity.setContentSensitive(input.contentSensitive());
        try {
            facetMapper.insert(entity);
        } catch (DuplicateKeyException error) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "该编码已存在");
        }
    }

    /**
     * 更新参考字典项的展示名称、排序权重及敏感标记。
     */
    @PutMapping("/{key}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void edit(@PathVariable @Pattern(regexp = ReferenceManifest.LIBRARY) String library, @PathVariable String group,
              @PathVariable @Size(max = 80) @Pattern(regexp = ReferenceManifest.KEY) String key, @RequestBody @Valid Edit input) {
        checkGroup(library, group);
        int matched = facetMapper.update(null, Wrappers.<ReferenceFacetEntity>lambdaUpdate()
                .set(ReferenceFacetEntity::getLabel, input.name().strip())
                .set(ReferenceFacetEntity::getSortOrder, input.sortOrder())
                .set(ReferenceFacetEntity::getContentSensitive, input.contentSensitive())
                .eq(ReferenceFacetEntity::getLibrary, library)
                .eq(ReferenceFacetEntity::getGroupKey, group)
                .eq(ReferenceFacetEntity::getValueKey, key));
        ensureExists(matched, library, group, key);
    }

    /**
     * 切换参考字典项的启用/停用状态。
     */
    @PutMapping("/{key}/status")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void changeStatus(@PathVariable @Pattern(regexp = ReferenceManifest.LIBRARY) String library, @PathVariable String group,
                      @PathVariable @Size(max = 80) @Pattern(regexp = ReferenceManifest.KEY) String key, @RequestBody @Valid Status input) {
        checkGroup(library, group);
        int matched = facetMapper.update(null, Wrappers.<ReferenceFacetEntity>lambdaUpdate()
                .set(ReferenceFacetEntity::getEnabled, input.enabled())
                .eq(ReferenceFacetEntity::getLibrary, library)
                .eq(ReferenceFacetEntity::getGroupKey, group)
                .eq(ReferenceFacetEntity::getValueKey, key));
        ensureExists(matched, library, group, key);
    }

    private void ensureExists(int matched, String library, String group, String key) {
        if (matched > 0) return;
        boolean exists = facetMapper.exists(Wrappers.<ReferenceFacetEntity>lambdaQuery()
                .eq(ReferenceFacetEntity::getLibrary, library)
                .eq(ReferenceFacetEntity::getGroupKey, group)
                .eq(ReferenceFacetEntity::getValueKey, key));
        if (!exists) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "参考字典项不存在");
    }

    private static void checkGroup(String library, String group) {
        if (!ReferenceManifest.GROUPS.get(library).contains(group) && !(library.equals("costume") && group.equals("source"))) {
            throw References.invalid("该图库没有对应字典组");
        }
    }

    /** 参考图库筛选字典的选项信息。 */
    record Option(String key, String name, int sortOrder, long caseCount, boolean enabled, boolean contentSensitive) {}
    /** 新增筛选选项及其所属分组。 */
    record Create(@NotBlank @Size(max = 80) @Pattern(regexp = ReferenceManifest.KEY) String key,
                  @NotBlank @Size(max = 100) String name, @Min(0) @Max(9999) int sortOrder, boolean contentSensitive) {}
    /** 可修改的筛选项属性。 */
    record Edit(@NotBlank @Size(max = 100) String name, @Min(0) @Max(9999) int sortOrder, boolean contentSensitive) {}
    /** 筛选项的启用状态。 */
    record Status(@NotNull Boolean enabled) {}
}
