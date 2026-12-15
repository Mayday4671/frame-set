package com.mayday.frameset.admin;

import java.security.Principal;
import java.util.List;

import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import com.mayday.frameset.media.MediaStorage;

/**
 * 后台素材导入、案例/纯提示词 CRUD、审核流转、CSV 导出及编辑器字典选项接口。
 */
@RestController
@RequestMapping("/api/admin")
class AdminCatalogController {
    private static final String CASE_STATUS = "DRAFT|PENDING_REVIEW|PUBLISHED|REJECTED|UNPUBLISHED|";

    private final ImportFiles files;
    private final AdminImports imports;
    private final AdminCases cases;
    private final AdminDictionaries dictionaries;
    private final MediaStorage media;
    private final XPostPreview xPosts;

    AdminCatalogController(ImportFiles files, AdminImports imports, AdminCases cases,
                           AdminDictionaries dictionaries, MediaStorage media, XPostPreview xPosts) {
        this.files = files;
        this.imports = imports;
        this.cases = cases;
        this.dictionaries = dictionaries;
        this.media = media;
        this.xPosts = xPosts;
    }

    /**
     * 获取最近 100 条素材导入批次列表（非分页兼容接口）。
     */
    @GetMapping(value = "/imports", params = "!page")
    List<AdminImports.Batch> listImports() {
        return imports.batches();
    }

    /**
     * 分页查询素材导入历史批次。
     */
    @GetMapping(value = "/imports", params = "page")
    AdminPage<AdminImports.Batch> pageImports(@RequestParam @Min(1) int page,
            @RequestParam(defaultValue = "10") @Min(1) @Max(50) int pageSize) {
        return imports.page(page, pageSize);
    }

    /**
     * 流式导出全部导入批次历史为 UTF-8 CSV。
     */
    @GetMapping("/imports/export")
    void exportImports(HttpServletResponse response) throws java.io.IOException {
        imports.writeExport(AdminCsv.download(response, "frameset-import-history.csv"));
    }

    /**
     * 校验上传的 Manifest 清单与图片附件并生成去重预览结果（不写入数据库）。
     */
    @PostMapping(value = "/imports/preview", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    AdminImports.Preview preview(@RequestPart("manifest") MultipartFile manifest,
                                 @RequestPart(value = "images", required = false) List<MultipartFile> images) {
        return imports.preview(files.read(manifest, images, false));
    }

    /**
     * 按清单指纹幂等入库，仅在管理员选择发布时上架本批新增案例。
     */
    @PostMapping(value = "/imports", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    AdminImports.ImportResult importCases(@RequestPart("manifest") MultipartFile manifest,
                                          @RequestPart(value = "images", required = false) List<MultipartFile> images,
                                          @RequestParam(defaultValue = "false") boolean publish, Principal user) {
        return imports.save(files.read(manifest, images, false), publish, user.getName());
    }

    /**
     * 按主键游标拉取案例摘要列表（非页码分页接口）。
     */
    @GetMapping(value = "/cases", params = "!page")
    AdminCases.Listing listCases(@RequestParam(defaultValue = "")
            @Pattern(regexp = CASE_STATUS) String status,
            @RequestParam(required = false) @Min(1) Long before,
            @RequestParam(required = false) Boolean promptOnly) {
        return cases.list(status, before, promptOnly);
    }

    /**
     * 多条件筛选并分页查询图文案例或纯提示词。
     */
    @GetMapping(value = "/cases", params = "page")
    AdminPage<AdminCases.CaseRow> pageCases(@RequestParam @Min(1) int page,
            @RequestParam(defaultValue = "10") @Min(1) @Max(50) int pageSize,
            @RequestParam(defaultValue = "") @Pattern(regexp = CASE_STATUS) String status,
            @RequestParam(defaultValue = "") @Size(max = 80) String category,
            @RequestParam(defaultValue = "") @Size(max = 180) String source,
            @RequestParam(defaultValue = "") @Size(max = 80) String sourceKey,
            @RequestParam(defaultValue = "") @Size(max = 240) String q,
            @RequestParam(required = false) Boolean promptOnly) {
        return cases.page(status, category, source, sourceKey, q, promptOnly, page, pageSize);
    }

    /**
     * 按当前筛选条件或指定 ID 集合流式导出案例/纯提示词为 CSV。
     */
    @GetMapping("/cases/export")
    void exportCases(HttpServletResponse response,
            @RequestParam(defaultValue = "") @Pattern(regexp = CASE_STATUS) String status,
            @RequestParam(defaultValue = "") @Size(max = 80) String category,
            @RequestParam(defaultValue = "") @Size(max = 180) String source,
            @RequestParam(defaultValue = "") @Size(max = 80) String sourceKey,
            @RequestParam(defaultValue = "") @Size(max = 240) String q,
            @RequestParam(required = false) Boolean promptOnly,
            @RequestParam(required = false) @Size(min = 1, max = 50) List<@Min(1) Long> ids) throws java.io.IOException {
        String filename = Boolean.TRUE.equals(promptOnly) ? "frameset-prompts.csv" : "frameset-cases.csv";
        cases.writeExport(AdminCsv.download(response, filename), status, category, source, sourceKey, q, promptOnly, ids);
    }

    /**
     * 获取案例管理页顶部筛选器的分类、各状态计数与来源计数。
     */
    @GetMapping("/cases/filters")
    AdminCases.Filters caseFilters(@RequestParam(required = false) Boolean promptOnly) {
        return cases.filters(promptOnly);
    }

    /**
     * 解析公开 X/Twitter 帖子链接，辅助后台快速填充标题、提示词与配图。
     */
    @GetMapping("/cases/x-post-preview")
    XPostPreview.Preview xPostPreview(@RequestParam @Size(max = 2048) String url) {
        return xPosts.read(url);
    }

    /** 保存并上架抓取自 X 的单件作品。 */
    @PostMapping(value = "/cases/x-post", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    AdminCases.Created publishXPost(@RequestPart("manifest") MultipartFile manifest, Principal user) {
        return cases.createAndPublishXPost(files.read(manifest, null, true), user.getName());
    }

    /**
     * 获取单件案例的完整后台编辑与审核详情。
     */
    @GetMapping("/cases/{id}")
    AdminCases.Detail caseDetail(@PathVariable @Min(1) long id) {
        return cases.detail(id);
    }

    /**
     * 手动录入单件图文案例或纯提示词（支持附带本地上传图片）。
     */
    @PostMapping(value = "/cases", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    AdminCases.Created createCase(@RequestPart("manifest") MultipartFile manifest,
                                 @RequestPart(value = "images", required = false) List<MultipartFile> images,
                                 @RequestParam(defaultValue = "false") boolean syncWallpaper,
                                 @RequestParam(defaultValue = "false") boolean publish, Principal user) {
        return cases.create(files.read(manifest, images, true), syncWallpaper, publish, user.getName());
    }

    /**
     * 删除单件案例及其关联反馈、图片、标签和审核记录。
     */
    @DeleteMapping("/cases/{id}")
    AdminCases.Deletion deleteCase(@PathVariable @Min(1) long id) {
        return cases.delete(List.of(id));
    }

    /**
     * 批量删除选中的案例（单次最多 50 件）。
     */
    @PostMapping("/cases/bulk-delete")
    AdminCases.Deletion deleteCases(@RequestBody @Valid AdminCases.DeleteSelection input) {
        return cases.delete(input.ids());
    }

    /**
     * 保存案例基础信息、来源覆盖、标签与图片顺序/逐图提示词修改。
     */
    @PutMapping("/cases/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void edit(@PathVariable @Min(1) long id, @RequestBody @Valid AdminCases.Edit input) {
        cases.edit(id, input);
    }

    /**
     * 对单件案例执行上下架状态流转（上架 publish / 下架 withdraw，兼容 republish）。
     */
    @PostMapping("/cases/{id}/review")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void review(@PathVariable @Min(1) long id, @RequestBody @Valid AdminCases.Decision input, Principal user) {
        cases.transition(List.of(id), input, user.getName());
    }

    /**
     * 批量执行审核状态流转（单次最多 50 件，全量校验通过后原子提交）。
     */
    @PostMapping("/cases/bulk-review")
    AdminCases.ReviewResult reviewCases(@RequestBody @Valid AdminCases.ReviewSelection input, Principal user) {
        return cases.transition(input.ids(), input.decision(), user.getName());
    }

    /**
     * 后台预览任意状态案例的指定位置图片（含未发布草稿）。
     */
    @GetMapping("/cases/{id}/media/{position}")
    ResponseEntity<Resource> caseImage(@PathVariable @Min(1) long id, @PathVariable @Min(1) int position) {
        var record = cases.image(id, position);
        return media.serve(record.remoteUrl(), record.storageKey(), record.mimeType(), record.demo());
    }

    /**
     * 获取编辑器可选分类列表（包含当前已选但可能已停用的旧值）。
     */
    @GetMapping("/categories")
    List<AdminCases.Dictionary> categories(@RequestParam(defaultValue = "") @Size(max = 80) String current) {
        return cases.categories(current);
    }

    /**
     * 获取编辑器可选的已启用来源列表（排除 legacy 历史来源）。
     */
    @GetMapping("/case-sources")
    List<AdminCases.Dictionary> caseSources() {
        return dictionaries.caseSources();
    }

    /**
     * 获取编辑器可选模型列表（包含当前已选旧值）。
     */
    @GetMapping("/case-models")
    List<AdminCases.Dictionary> caseModels(@RequestParam(defaultValue = "") @Size(max = 80) String current) {
        return dictionaries.caseModels(current);
    }

    /**
     * 按关键词模糊检索已启用标签（最多返回 24 条）。
     */
    @GetMapping("/case-tags")
    List<AdminCases.Dictionary> caseTags(@RequestParam(defaultValue = "") @Size(max = 100) String q) {
        return dictionaries.searchCaseTags(q);
    }
}
