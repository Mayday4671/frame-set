package com.mayday.frameset.admin;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * 后台词典管理接口，统一管理分类（categories）、来源（sources）、模型（models）和标签（tags）四类字典。
 */
@RestController
@RequestMapping("/api/admin/dictionaries")
class AdminDictionaryController {
    private final AdminDictionaries dictionaries;

    AdminDictionaryController(AdminDictionaries dictionaries) {
        this.dictionaries = dictionaries;
    }

    /**
     * 获取四类词典的全量列表及各自关联作品计数。
     */
    @GetMapping
    AdminDictionaries.Index list() {
        return dictionaries.list();
    }

    /**
     * 按分组分页查询词典项及当前页词条的引用计数。
     */
    @GetMapping("/{section}")
    AdminDictionaries.Page page(@PathVariable String section,
                                @RequestParam(defaultValue = "1") @Min(1) int page,
                                @RequestParam(defaultValue = "10") @Min(1) @Max(48) int pageSize) {
        return dictionaries.page(section, page, pageSize);
    }

    /**
     * 新增指定分组下的词典项。
     */
    @PostMapping("/{section}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void create(@PathVariable String section, @RequestBody @Valid AdminDictionaries.Create input) {
        dictionaries.create(section, input);
    }

    /**
     * 修改指定词典项的名称与排序权重。
     */
    @PutMapping("/{section}/{key}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void edit(@PathVariable String section, @PathVariable @Size(max = 80) String key,
              @RequestBody @Valid AdminDictionaries.Edit input) {
        dictionaries.edit(section, key, input);
    }

    /**
     * 启用或停用指定词典项（停用不影响历史已发布数据展示）。
     */
    @PutMapping("/{section}/{key}/status")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void setEnabled(@PathVariable String section, @PathVariable @Size(max = 80) String key,
                    @RequestBody @Valid AdminDictionaries.Status input) {
        dictionaries.setEnabled(section, key, input);
    }
}
