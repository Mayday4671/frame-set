package com.mayday.frameset.reference;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.mayday.frameset.admin.AdminPage;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.Validator;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.io.IOException;
import java.util.List;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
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

/**
 * 管理后台参考素材管理接口，支持分页检索、ZIP 清单导出、单条增改删、上下架切换与批量 JSON 导入。
 */
@RestController
@RequestMapping("/api/admin/references")
class AdminReferenceController {
    private final References references;
    private final ObjectMapper json;
    private final Validator validator;

    AdminReferenceController(References references, ObjectMapper json, Validator validator) {
        this.references = references;
        this.json = json;
        this.validator = validator;
    }

    /** 后台筛选选项包含仅在草稿中出现的素材来源。 */
    @GetMapping("/facets")
    References.Facets facets(@RequestParam @Pattern(regexp = ReferenceManifest.LIBRARY) String library) {
        return references.adminFacets(library);
    }

    /** 列表和导出共用来源、标签、图像类型和镜头视角等筛选条件。 */
    @GetMapping
    AdminPage<References.Item> page(
            @RequestParam(defaultValue = "") @Pattern(regexp = "|" + ReferenceManifest.LIBRARY) String library,
            @RequestParam(defaultValue = "") @Size(max = 120) String q,
            @RequestParam(defaultValue = "") @Size(max = 80) String source,
            @RequestParam(defaultValue = "") @Pattern(regexp = "|" + ReferenceManifest.VARIANT) String variant,
            @RequestParam(defaultValue = "") @Pattern(regexp = "|" + ReferenceManifest.VIEW) String view,
            @RequestParam(required = false) Boolean published,
            @RequestParam(name = "facet", required = false) @Size(max = 24) List<@Size(max = 113) String> facets,
            @RequestParam(defaultValue = "1") @Min(1) int page,
            @RequestParam(defaultValue = "15") @Min(1) @Max(48) int pageSize) {
        return references.browse(adminBrowse(library, q, source, variant, view, published, facets), page, pageSize);
    }

    /**
     * 按筛选条件或指定 ID 列表流式导出参考素材清单 ZIP 包（避免大批量导出占用堆内存）。
     */
    @GetMapping("/export")
    void export(HttpServletResponse response,
            @RequestParam(defaultValue = "") @Pattern(regexp = "|" + ReferenceManifest.LIBRARY) String library,
            @RequestParam(defaultValue = "") @Size(max = 120) String q,
            @RequestParam(defaultValue = "") @Size(max = 80) String source,
            @RequestParam(defaultValue = "") @Pattern(regexp = "|" + ReferenceManifest.VARIANT) String variant,
            @RequestParam(defaultValue = "") @Pattern(regexp = "|" + ReferenceManifest.VIEW) String view,
            @RequestParam(required = false) Boolean published,
            @RequestParam(name = "facet", required = false) @Size(max = 24) List<@Size(max = 113) String> facets,
            @RequestParam(required = false) @Size(min = 1, max = 48) List<@NotNull @Min(1) Long> ids) throws IOException {
        references.writeExport(adminBrowse(library, q, source, variant, view, published, facets), ids, () -> {
            response.setContentType("application/zip");
            response.setHeader(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=references.zip");
            return response.getOutputStream();
        });
    }

    private static References.Browse adminBrowse(String library, String q, String source, String variant, String view,
                                                Boolean published, List<String> facets) {
        return new References.Browse(library, q, source, variant, view, false, false, published, facets, false);
    }

    /**
     * 获取单条参考素材的后台完整详情。
     */
    @GetMapping("/{id}")
    References.Item detail(@PathVariable @Min(1) long id) {
        return references.detail(id, false, false);
    }

    /**
     * 手动新增单条参考素材（默认草稿状态）。
     */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    References.Item create(@RequestBody JsonNode body) {
        return references.create(read(body, ReferenceManifest.Item.class), List.of());
    }

    /** 创建含本地附件的参考素材，清单中的序号对应上传顺序。 */
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    References.Item createWithImages(@RequestPart("item") JsonNode body, @RequestPart("images") List<MultipartFile> images) {
        return references.create(read(body, ReferenceManifest.Item.class), images);
    }

    /**
     * 编辑单条参考素材的文本信息、关联图片与标签。
     */
    @PutMapping("/{id}")
    References.Item edit(@PathVariable @Min(1) long id, @RequestBody JsonNode body) {
        return references.edit(id, read(body, ReferenceManifest.Item.class), List.of());
    }

    /** 更新参考素材并按清单合并原图、外链与新上传的图片。 */
    @PutMapping(value = "/{id}", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    References.Item editWithImages(@PathVariable @Min(1) long id, @RequestPart("item") JsonNode body,
                                   @RequestPart("images") List<MultipartFile> images) {
        return references.edit(id, read(body, ReferenceManifest.Item.class), images);
    }

    /**
     * 切换单条参考素材的发布/下架状态。
     */
    @PatchMapping("/{id}/publication")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void publication(@PathVariable @Min(1) long id, @RequestBody @Valid Publication state) {
        references.setPublished(id, state.published());
    }

    /**
     * 删除单条参考素材。
     */
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@PathVariable @Min(1) long id) {
        references.delete(id);
    }

    /**
     * 批量发布或下架选中的参考素材（单次最多 48 条）。
     */
    @PatchMapping("/bulk-publication")
    PublicationResult bulkPublication(@RequestBody @Valid PublicationSelection selection) {
        return new PublicationResult(references.setPublicationForSelection(selection.ids(), selection.published()));
    }

    /**
     * 批量删除选中的参考素材（单次最多 48 条）。
     */
    @PostMapping("/bulk-delete")
    DeletionResult bulkDelete(@RequestBody @Valid DeleteSelection selection) {
        return new DeletionResult(references.deleteSelection(selection.ids()));
    }

    /**
     * 按 ReferenceManifest v1 格式批量导入或幂等更新参考素材。
     */
    @PostMapping("/import")
    References.ImportResult ingest(@RequestBody JsonNode body,
                                   @RequestParam(defaultValue = "false") boolean skipExisting) {
        return references.ingest(read(body, ReferenceManifest.class), skipExisting);
    }

    /**
     * 严格反序列化请求 JSON（拒绝未知字段与基本类型空值）并执行 Bean Validation，返回精确到字段路径的错误提示。
     */
    private <T> T read(JsonNode body, Class<T> type) {
        final T value;
        try {
            value = json.readerFor(type).with(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
                    .with(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES).readValue(body);
        } catch (IOException error) {
            String detail = error instanceof com.fasterxml.jackson.databind.JsonMappingException mapping
                    ? mapping.getPath().stream().map(part -> part.getFieldName() == null
                        ? "[" + part.getIndex() + "]" : part.getFieldName()).collect(java.util.stream.Collectors.joining("."))
                    : "";
            throw References.invalid(detail.isEmpty() ? "JSON 格式有误" : "JSON 字段有误：" + detail);
        }
        if (value == null) throw References.invalid("JSON 内容不能为空");
        validator.validate(value).stream()
                .sorted(java.util.Comparator.comparing(error -> error.getPropertyPath().toString()))
                .findFirst().ifPresent(error -> {
                    throw References.invalid(error.getPropertyPath() + " " + error.getMessage());
                });
        return value;
    }

    /** 单条参考素材的发布状态。 */
    record Publication(@NotNull Boolean published) {}
    /** 批量调整发布状态的目标集合。 */
    record PublicationSelection(@NotNull @Size(min = 1, max = 48) List<@NotNull @Min(1) Long> ids, @NotNull Boolean published) {}
    /** 批量删除的参考素材标识。 */
    record DeleteSelection(@NotNull @Size(min = 1, max = 48) List<@NotNull @Min(1) Long> ids) {}
    /** 本次发布状态变更的结果。 */
    record PublicationResult(int updated) {}
    /** 本次删除的参考素材数量。 */
    record DeletionResult(int deleted) {}
}
