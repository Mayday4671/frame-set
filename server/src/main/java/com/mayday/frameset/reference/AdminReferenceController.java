package com.mayday.frameset.reference;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.mayday.frameset.admin.AdminPage;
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
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@Validated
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

    @GetMapping
    AdminPage<References.Item> page(
            @RequestParam(defaultValue = "") @Pattern(regexp = "|" + ReferenceManifest.LIBRARY) String library,
            @RequestParam(defaultValue = "") @Size(max = 120) String q,
            @RequestParam(required = false) Boolean published,
            @RequestParam(defaultValue = "1") @Min(1) int page,
            @RequestParam(defaultValue = "15") @Min(1) @Max(48) int pageSize) {
        return references.browse(adminBrowse(library, q, published), page, pageSize);
    }

    @GetMapping("/export")
    ResponseEntity<byte[]> export(
            @RequestParam(defaultValue = "") @Pattern(regexp = "|" + ReferenceManifest.LIBRARY) String library,
            @RequestParam(defaultValue = "") @Size(max = 120) String q,
            @RequestParam(required = false) Boolean published,
            @RequestParam(required = false) @Size(min = 1, max = 48) List<@NotNull @Min(1) Long> ids) throws IOException {
        return ResponseEntity.ok().contentType(MediaType.parseMediaType("application/zip"))
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=references.zip")
                .body(references.export(adminBrowse(library, q, published), ids));
    }

    private static References.Browse adminBrowse(String library, String q, Boolean published) {
        return new References.Browse(library, q, "", "", "", false, false, published, List.of(), false);
    }

    @GetMapping("/{id}")
    References.Item detail(@PathVariable @Min(1) long id) {
        return references.detail(id, false, false);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    References.Item create(@RequestBody JsonNode body) {
        return references.create(read(body, ReferenceManifest.Item.class));
    }

    @PutMapping("/{id}")
    References.Item edit(@PathVariable @Min(1) long id, @RequestBody JsonNode body) {
        return references.edit(id, read(body, ReferenceManifest.Item.class));
    }

    @PatchMapping("/{id}/publication")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void publication(@PathVariable @Min(1) long id, @RequestBody @Valid Publication state) {
        references.setPublished(id, state.published());
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@PathVariable @Min(1) long id) {
        references.delete(id);
    }

    @PatchMapping("/bulk-publication")
    PublicationResult bulkPublication(@RequestBody @Valid PublicationSelection selection) {
        return new PublicationResult(references.setPublicationForSelection(selection.ids(), selection.published()));
    }

    @PostMapping("/bulk-delete")
    DeletionResult bulkDelete(@RequestBody @Valid DeleteSelection selection) {
        return new DeletionResult(references.deleteSelection(selection.ids()));
    }

    @PostMapping("/import")
    References.ImportResult ingest(@RequestBody JsonNode body) {
        return references.ingest(read(body, ReferenceManifest.class));
    }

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

    record Publication(@NotNull Boolean published) {}
    record PublicationSelection(@NotNull @Size(min = 1, max = 48) List<@NotNull @Min(1) Long> ids, @NotNull Boolean published) {}
    record DeleteSelection(@NotNull @Size(min = 1, max = 48) List<@NotNull @Min(1) Long> ids) {}
    record PublicationResult(int updated) {}
    record DeletionResult(int deleted) {}
}
