package com.mayday.frameset.catalog;

import java.time.Duration;
import java.util.List;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import com.mayday.frameset.media.MediaStorage;

import static com.mayday.frameset.catalog.CatalogModels.Card;
import static com.mayday.frameset.catalog.CatalogModels.Detail;
import static com.mayday.frameset.catalog.CatalogModels.Facet;
import static com.mayday.frameset.catalog.CatalogModels.Facets;
import static com.mayday.frameset.catalog.CatalogModels.Filter;
import static com.mayday.frameset.catalog.CatalogModels.GalleryPage;
import static com.mayday.frameset.catalog.CatalogModels.NumberedPromptPage;
import static com.mayday.frameset.catalog.CatalogModels.PromptDetail;
import static com.mayday.frameset.catalog.CatalogModels.PromptPage;
import static com.mayday.frameset.catalog.CatalogModels.TagFacet;

/**
 * 公开图库与纯提示词只读 REST 接口（无需登录，仅返回已发布内容）。
 */
@RestController
@RequestMapping("/api/v1")
class CatalogController {

    private static final CacheControl PUBLIC_FACETS_CACHE = CacheControl.maxAge(Duration.ofSeconds(30))
            .cachePublic().staleWhileRevalidate(Duration.ofSeconds(60));

    private final CatalogService catalog;
    private final MediaStorage storage;

    CatalogController(CatalogService catalog, MediaStorage storage) {
        this.catalog = catalog;
        this.storage = storage;
    }

    /**
     * 瀑布流游标分页浏览图文案例，支持关键词、分类、多模型、多标签及最新/热度排序。
     */
    @GetMapping("/cases")
    GalleryPage browse(
            @RequestParam(defaultValue = "") @Size(max = 120) String q,
            @RequestParam(defaultValue = "") @Size(max = 80) String category,
            @RequestParam(defaultValue = "") @Size(max = 20) List<@Size(max = 80) String> model,
            @RequestParam(defaultValue = "") @Size(max = 20) List<@Size(max = 80) String> tag,
            @RequestParam(defaultValue = "latest") @Pattern(regexp = "latest|popular") String sort,
            @RequestParam(defaultValue = "") @Size(max = 120) String cursor,
            @RequestParam(defaultValue = "12") @Min(1) @Max(50) int limit) {
        var filter = new Filter(optional(q), optional(category), facets(model), facets(tag),
                sort.equals("popular"));
        return catalog.browse(filter, optional(cursor), limit);
    }

    /**
     * 游标分页浏览纯提示词列表。
     */
    @GetMapping("/prompts")
    PromptPage prompts(@RequestParam(defaultValue = "") @Size(max = 120) String q,
                       @RequestParam(defaultValue = "") @Size(max = 120) String cursor,
                       @RequestParam(defaultValue = "12") @Min(1) @Max(50) int limit) {
        return catalog.browsePrompts(optional(q), optional(cursor), limit);
    }

    /**
     * 页码分页浏览纯提示词列表（当请求携带 {@code page} 参数时命中）。
     */
    @GetMapping(value = "/prompts", params = "page")
    NumberedPromptPage promptPage(@RequestParam(defaultValue = "") @Size(max = 120) String q,
                                  @RequestParam @Min(1) int page,
                                  @RequestParam(defaultValue = "20") @Min(1) @Max(50) int limit) {
        return catalog.pagePrompts(optional(q), page, limit);
    }

    /**
     * 获取单条纯提示词详情。
     */
    @GetMapping("/prompts/{slug:[a-z0-9-]+}")
    PromptDetail prompt(@PathVariable @Size(max = 120) String slug) {
        return catalog.prompt(slug);
    }

    /**
     * 获取单件图文案例详情（含组图及逐图提示词）。
     */
    @GetMapping("/cases/{slug:[a-z0-9-]+}")
    Detail detail(@PathVariable @Size(max = 120) String slug) {
        return catalog.detail(slug);
    }

    /**
     * 获取同分类下的相关推荐案例。
     */
    @GetMapping("/cases/{slug:[a-z0-9-]+}/related")
    List<Card> related(@PathVariable @Size(max = 120) String slug) {
        return catalog.related(slug);
    }

    /**
     * 按 slug 列表批量查询已收藏作品卡片（用于访客本地收藏或已登录收藏页回显）。
     */
    @GetMapping("/saved-cases")
    List<Card> saved(@RequestParam(defaultValue = "")
                     @Size(max = 24) List<@Pattern(regexp = "[a-z0-9-]{1,120}") String> slugs) {
        return catalog.saved(slugs);
    }

    /**
     * 默认保留全量契约。图库首屏只取热门标签和链接中选中的标签。
     */
    @GetMapping("/facets")
    ResponseEntity<Facets> facets(
            @RequestParam(defaultValue = "false") boolean compact,
            @RequestParam(defaultValue = "") @Size(max = 20) List<@Size(max = 80) String> tag) {
        return ResponseEntity.ok().cacheControl(PUBLIC_FACETS_CACHE).body(catalog.facets(compact, facets(tag)));
    }

    /**
     * 获取公开可用分类列表。
     */
    @GetMapping("/categories")
    ResponseEntity<List<Facet>> categories() {
        return ResponseEntity.ok().cacheControl(PUBLIC_FACETS_CACHE).body(catalog.categories());
    }

    /**
     * 获取公开可用模型列表。
     */
    @GetMapping("/models")
    ResponseEntity<List<Facet>> models() {
        return ResponseEntity.ok().cacheControl(PUBLIC_FACETS_CACHE).body(catalog.models());
    }

    /**
     * 获取公开可用标签列表及关联案例数。
     */
    @GetMapping("/tags")
    ResponseEntity<List<TagFacet>> tags(@RequestParam(defaultValue = "1") @Min(1) int minCases) {
        return ResponseEntity.ok().cacheControl(PUBLIC_FACETS_CACHE).body(catalog.tags(minCases));
    }

    /**
     * 按作品 slug 与图序（从 1 开始）读取公开案例图片（已发布本地不可变图片启用公共缓存与 ETag）。
     */
    @GetMapping("/media/{slug:[a-z0-9-]+}/{position}")
    ResponseEntity<Resource> image(@PathVariable @Size(max = 120) String slug,
                                   @PathVariable @Min(1) int position) {
        var image = catalog.media(slug, position);
        return storage.servePublic(image.remoteUrl(), image.storageKey(), image.mimeType(), image.demo());
    }

    private static String optional(String value) {
        var trimmed = value.strip();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static List<String> facets(List<String> values) {
        return values.stream().map(String::strip).filter(value -> !value.isEmpty()).distinct().toList();
    }
}
