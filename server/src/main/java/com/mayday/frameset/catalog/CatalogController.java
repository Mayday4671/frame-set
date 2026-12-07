package com.mayday.frameset.catalog;

import java.util.List;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.core.io.Resource;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import com.mayday.frameset.media.MediaStorage;

import static com.mayday.frameset.catalog.CatalogModels.*;

@RestController
@RequestMapping("/api/v1")
class CatalogController {

    private final CatalogService catalog;
    private final MediaStorage storage;

    CatalogController(CatalogService catalog, MediaStorage storage) {
        this.catalog = catalog;
        this.storage = storage;
    }

    @GetMapping("/cases")
    GalleryPage browse(
            @RequestParam(defaultValue = "") @Size(max = 120) String q,
            @RequestParam(defaultValue = "") @Size(max = 80) String category,
            @RequestParam(defaultValue = "") List<@Size(max = 80) String> model,
            @RequestParam(defaultValue = "") List<@Size(max = 80) String> tag,
            @RequestParam(defaultValue = "latest") @Pattern(regexp = "latest|popular") String sort,
            @RequestParam(defaultValue = "") @Size(max = 120) String cursor,
            @RequestParam(defaultValue = "12") @Min(1) @Max(50) int limit) {
        var filter = new Filter(optional(q), optional(category), facets(model), facets(tag),
                sort.equals("popular"));
        return catalog.browse(filter, optional(cursor), limit);
    }

    @GetMapping("/prompts")
    PromptPage prompts(@RequestParam(defaultValue = "") @Size(max = 120) String q,
                       @RequestParam(defaultValue = "") @Size(max = 120) String cursor,
                       @RequestParam(defaultValue = "12") @Min(1) @Max(50) int limit) {
        return catalog.browsePrompts(optional(q), optional(cursor), limit);
    }

    @GetMapping(value = "/prompts", params = "page")
    NumberedPromptPage promptPage(@RequestParam(defaultValue = "") @Size(max = 120) String q,
                                  @RequestParam @Min(1) int page,
                                  @RequestParam(defaultValue = "20") @Min(1) @Max(50) int limit) {
        return catalog.pagePrompts(optional(q), page, limit);
    }

    @GetMapping("/prompts/{slug:[a-z0-9-]+}")
    PromptDetail prompt(@PathVariable @Size(max = 120) String slug) {
        return catalog.prompt(slug);
    }

    @GetMapping("/cases/{slug:[a-z0-9-]+}")
    Detail detail(@PathVariable @Size(max = 120) String slug) {
        return catalog.detail(slug);
    }

    @GetMapping("/cases/{slug:[a-z0-9-]+}/related")
    List<Card> related(@PathVariable @Size(max = 120) String slug) {
        return catalog.related(slug);
    }

    @GetMapping("/saved-cases")
    List<Card> saved(@RequestParam(defaultValue = "")
                     @Size(max = 24) List<@Pattern(regexp = "[a-z0-9-]{1,120}") String> slugs) {
        return catalog.saved(slugs);
    }

    @GetMapping("/facets")
    Facets facets() {
        return catalog.facets();
    }

    @GetMapping("/categories")
    List<Facet> categories() {
        return catalog.facets().categories();
    }

    @GetMapping("/models")
    List<Facet> models() {
        return catalog.facets().models();
    }

    @GetMapping("/tags")
    List<TagFacet> tags() {
        return catalog.facets().tags();
    }

    @GetMapping("/media/{slug:[a-z0-9-]+}/{position}")
    ResponseEntity<Resource> image(@PathVariable @Size(max = 120) String slug,
                                   @PathVariable @Min(1) int position) {
        var image = catalog.media(slug, position);
        return storage.serve(image.remoteUrl(), image.storageKey(), image.mimeType(), image.demo());
    }

    private static String optional(String value) {
        var trimmed = value.strip();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static List<String> facets(List<String> values) {
        return values.stream().map(String::strip).filter(value -> !value.isEmpty()).distinct().toList();
    }
}
