package com.mayday.frameset.reference;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 参考图库数据交付与导入/导出共用的 Manifest v1 契约模型及合法值约定。
 */
record ReferenceManifest(
        @NotNull @Min(1) @Max(1) Integer version,
        Boolean publish,
        @NotNull @Size(min = 1, max = 1000) List<@NotNull @Valid Item> items) {

    /** 支持的三大参考图库标识 */
    static final String LIBRARY = "pose|costume|portrait";
    /** 来源与筛选值编码规范 */
    static final String KEY = "[a-z0-9]+(?:-[a-z0-9]+)*";
    /** 参考图变体类型（原参考图 / 人偶素体图 / 深度图） */
    static final String VARIANT = "reference|mannequin|depth";
    /** 机位视角枚举 */
    static final String VIEW = "front|top|low|side|three-quarter|back";
    /** 各参考图库允许使用的筛选维度分组白名单 */
    static final Map<String, Set<String>> GROUPS = Map.of(
            "pose", Set.of("body", "action"),
            "costume", Set.of("style", "category", "garment", "color"),
            "portrait", Set.of("type", "hair-length", "hairstyle"));

    /** 单条参考素材及其图片与筛选标签。 */
    record Item(
            @NotNull @Pattern(regexp = LIBRARY) String library,
            @NotBlank @Size(max = 180) String externalId,
            @NotBlank @Size(max = 180) String title,
            @Size(max = 1200) String description,
            @Size(max = 12000) String prompt,
            @NotNull @Valid Source source,
            @Size(max = 180) String author,
            @Size(max = 180) String license,
            Boolean sensitive,
            @Min(1) @Max(10) Integer popularityRank,
            @Size(max = 24) List<@NotNull @Valid Facet> facets,
            @NotNull @Size(min = 1, max = 20) List<@NotNull @Valid Image> images) {}

    /** 定位原站资源的来源信息。 */
    record Source(@NotBlank @Size(max = 80) @Pattern(regexp = KEY) String key,
                  @NotBlank @Size(max = 180) String name, @NotBlank @Size(max = 2048) String url) {}

    /** 筛选项所属分组及编码。 */
    record Facet(@NotBlank @Size(max = 32) String group,
                 @NotBlank @Size(max = 80) @Pattern(regexp = KEY) String key,
                 @NotBlank @Size(max = 100) String label) {}

    /** 按展示顺序提交的参考图与机位信息。 */
    record Image(@NotBlank @Size(max = 2048) String url, @Size(max = 2048) String thumbnailUrl,
                 @NotNull @Pattern(regexp = VARIANT) String variant, @Pattern(regexp = VIEW) String view,
                 @Size(max = 180) String alt, @Min(1) @Max(20000) Integer width, @Min(1) @Max(20000) Integer height) {}
}
