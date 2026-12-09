package com.mayday.frameset.reference;

import com.mayday.frameset.admin.AdminPage;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Duration;
import java.util.List;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 前台三大参考图库（动作 {@code pose} / 服装 {@code costume} / 人像 {@code portrait}）公开查询接口。
 */
@Validated
@RestController
@RequestMapping("/api/v1/references")
class ReferenceController {
    private static final CacheControl PUBLIC_FACETS_CACHE = CacheControl.maxAge(Duration.ofSeconds(30))
            .cachePublic().staleWhileRevalidate(Duration.ofSeconds(60));

    private final References references;

    ReferenceController(References references) {
        this.references = references;
    }

    /**
     * 分页浏览已发布的参考素材；当服装库无任何筛选与排序条件时自动开启 {@code mixCostumes} 发现混排。
     */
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

    /**
     * 获取指定参考图库的可用筛选分组值及来源计数（随安全模式动态过滤敏感项，附加短时公共缓存头）。
     */
    @GetMapping("/facets")
    ResponseEntity<References.Facets> facets(@RequestParam @Pattern(regexp = ReferenceManifest.LIBRARY) String library,
                            @RequestParam(defaultValue = "true") boolean safe) {
        return ResponseEntity.ok().cacheControl(PUBLIC_FACETS_CACHE).body(references.facets(library, safe));
    }

    /**
     * 获取三大参考图库各自的公开素材总数（用于前台侧栏角标展示，附加短时公共缓存头）。
     */
    @GetMapping("/counts")
    ResponseEntity<List<References.LibraryCount>> counts(@RequestParam(defaultValue = "true") boolean safe) {
        return ResponseEntity.ok().cacheControl(PUBLIC_FACETS_CACHE).body(references.counts(safe));
    }

    /**
     * 从指定参考图库随机抽取一条公开素材（用于角色配方“随机搭配”功能）。
     */
    @GetMapping("/random")
    References.Item random(
            @RequestParam @Pattern(regexp = ReferenceManifest.LIBRARY) String library,
            @RequestParam(defaultValue = "true") boolean safe) {
        return references.random(library, safe);
    }

    /**
     * 批量查询收藏或组合中引用的已发布参考素材详情（单次最多 60 条）。
     */
    @GetMapping("/saved")
    List<References.Item> saved(
            @RequestParam @Size(min = 1, max = 60) List<@Min(1) Long> ids,
            @RequestParam(defaultValue = "true") boolean safe) {
        return references.savedByIds(ids, safe);
    }

    /**
     * 获取单条已发布参考素材详情（安全模式下自动拦截敏感素材）。
     */
    @GetMapping("/{id}")
    References.Item detail(@PathVariable @Min(1) long id, @RequestParam(defaultValue = "true") boolean safe) {
        return references.detail(id, true, safe);
    }
}
