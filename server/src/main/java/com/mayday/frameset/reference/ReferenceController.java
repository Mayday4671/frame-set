package com.mayday.frameset.reference;

import com.mayday.frameset.admin.AdminPage;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Validated
@RestController
@RequestMapping("/api/v1/references")
class ReferenceController {
    private final References references;

    ReferenceController(References references) {
        this.references = references;
    }

    @GetMapping
    AdminPage<References.Item> page(
            @RequestParam @Pattern(regexp = ReferenceManifest.LIBRARY) String library,
            @RequestParam(defaultValue = "") @Size(max = 120) String q,
            @RequestParam(defaultValue = "") @Size(max = 80) String source,
            @RequestParam(defaultValue = "") @Pattern(regexp = "|" + ReferenceManifest.VARIANT) String variant,
            @RequestParam(defaultValue = "") @Pattern(regexp = "|" + ReferenceManifest.VIEW) String view,
            @RequestParam(defaultValue = "false") boolean popular,
            @RequestParam(defaultValue = "true") boolean safe,
            @RequestParam(name = "facet", required = false) @Size(max = 24) List<@Size(max = 113) String> facets,
            @RequestParam(defaultValue = "1") @Min(1) int page,
            @RequestParam(defaultValue = "24") @Min(1) @Max(48) int pageSize) {
        boolean mixCostumes = library.equals("costume") && q.isBlank() && source.isEmpty() && variant.isEmpty()
                && view.isEmpty() && !popular && (facets == null || facets.isEmpty());
        return references.browse(new References.Browse(library, q, source, variant, view, popular, safe, true, facets, mixCostumes), page, pageSize);
    }

    @GetMapping("/facets")
    References.Facets facets(@RequestParam @Pattern(regexp = ReferenceManifest.LIBRARY) String library,
                            @RequestParam(defaultValue = "true") boolean safe) {
        return references.facets(library, safe);
    }

    @GetMapping("/counts")
    List<References.LibraryCount> counts(@RequestParam(defaultValue = "true") boolean safe) {
        return references.counts(safe);
    }

    @GetMapping("/random")
    References.Item random(
            @RequestParam @Pattern(regexp = ReferenceManifest.LIBRARY) String library,
            @RequestParam(defaultValue = "true") boolean safe) {
        return references.random(library, safe);
    }

    @GetMapping("/{id}")
    References.Item detail(@PathVariable @Min(1) long id, @RequestParam(defaultValue = "true") boolean safe) {
        return references.detail(id, true, safe);
    }
}
