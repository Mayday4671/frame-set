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
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import com.mayday.frameset.media.MediaStorage;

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

    @GetMapping(value = "/imports", params = "!page")
    List<AdminImports.Batch> listImports() {
        return imports.batches();
    }

    @GetMapping(value = "/imports", params = "page")
    AdminPage<AdminImports.Batch> pageImports(@RequestParam @Min(1) int page,
            @RequestParam(defaultValue = "10") @Min(1) @Max(50) int pageSize) {
        return imports.page(page, pageSize);
    }

    @GetMapping("/imports/export")
    void exportImports(HttpServletResponse response) throws java.io.IOException {
        imports.writeExport(AdminCsv.download(response, "frameset-import-history.csv"));
    }

    @PostMapping(value = "/imports/preview", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    AdminImports.Preview preview(@RequestPart("manifest") MultipartFile manifest,
                                 @RequestPart(value = "images", required = false) List<MultipartFile> images) {
        return imports.preview(files.read(manifest, images, false));
    }

    @PostMapping(value = "/imports", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    AdminImports.Batch importCases(@RequestPart("manifest") MultipartFile manifest,
                                 @RequestPart(value = "images", required = false) List<MultipartFile> images, Principal user) {
        return imports.save(files.read(manifest, images, false), user.getName());
    }

    @GetMapping(value = "/cases", params = "!page")
    AdminCases.Listing listCases(@RequestParam(defaultValue = "")
            @Pattern(regexp = CASE_STATUS) String status,
            @RequestParam(required = false) @Min(1) Long before,
            @RequestParam(required = false) Boolean promptOnly) {
        return cases.list(status, before, promptOnly);
    }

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

    @GetMapping("/cases/filters")
    AdminCases.Filters caseFilters(@RequestParam(required = false) Boolean promptOnly) {
        return cases.filters(promptOnly);
    }

    @GetMapping("/cases/x-post-preview")
    XPostPreview.Preview xPostPreview(@RequestParam @Size(max = 2048) String url) {
        return xPosts.read(url);
    }

    @GetMapping("/cases/{id}")
    AdminCases.Detail caseDetail(@PathVariable @Min(1) long id) {
        return cases.detail(id);
    }

    @PostMapping(value = "/cases", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    AdminCases.Created createCase(@RequestPart("manifest") MultipartFile manifest,
                                 @RequestPart(value = "images", required = false) List<MultipartFile> images) {
        return cases.create(files.read(manifest, images, true));
    }

    @DeleteMapping("/cases/{id}")
    AdminCases.Deletion deleteCase(@PathVariable @Min(1) long id) {
        return cases.delete(List.of(id));
    }

    @PostMapping("/cases/bulk-delete")
    AdminCases.Deletion deleteCases(@RequestBody @Valid AdminCases.DeleteSelection input) {
        return cases.delete(input.ids());
    }

    @PutMapping("/cases/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void edit(@PathVariable @Min(1) long id, @RequestBody @Valid AdminCases.Edit input) {
        cases.edit(id, input);
    }

    @PostMapping("/cases/{id}/review")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void review(@PathVariable @Min(1) long id, @RequestBody @Valid AdminCases.Decision input, Principal user) {
        cases.transition(List.of(id), input, user.getName());
    }

    @PostMapping("/cases/bulk-review")
    AdminCases.ReviewResult reviewCases(@RequestBody @Valid AdminCases.ReviewSelection input, Principal user) {
        return cases.transition(input.ids(), input.decision(), user.getName());
    }

    @GetMapping("/cases/{id}/media/{position}")
    ResponseEntity<Resource> caseImage(@PathVariable @Min(1) long id, @PathVariable @Min(1) int position) {
        var record = cases.image(id, position);
        return media.serve(record.remoteUrl(), record.storageKey(), record.mimeType(), record.demo());
    }

    @GetMapping("/categories")
    List<AdminCases.Dictionary> categories(@RequestParam(defaultValue = "") @Size(max = 80) String current) {
        return cases.categories(current);
    }

    @GetMapping("/case-sources")
    List<AdminCases.Dictionary> caseSources() {
        return dictionaries.caseSources();
    }

    @GetMapping("/case-models")
    List<AdminCases.Dictionary> caseModels(@RequestParam(defaultValue = "") @Size(max = 80) String current) {
        return dictionaries.caseModels(current);
    }

    @GetMapping("/case-tags")
    List<AdminCases.Dictionary> caseTags(@RequestParam(defaultValue = "") @Size(max = 100) String q) {
        return dictionaries.searchCaseTags(q);
    }
}
