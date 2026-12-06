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

record ReferenceManifest(
        @NotNull @Min(1) @Max(1) Integer version,
        Boolean publish,
        @NotNull @Size(min = 1, max = 200) List<@NotNull @Valid Item> items) {

    static final String LIBRARY = "pose|costume|portrait";
    static final String KEY = "[a-z0-9]+(?:-[a-z0-9]+)*";
    static final String VARIANT = "reference|mannequin|depth";
    static final String VIEW = "front|top|low|side|three-quarter|back";
    static final Map<String, Set<String>> GROUPS = Map.of(
            "pose", Set.of("body", "action"),
            "costume", Set.of("style", "category", "garment", "color"),
            "portrait", Set.of("type", "hair-length", "hairstyle"));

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

    record Source(@NotBlank @Size(max = 80) @Pattern(regexp = KEY) String key,
                  @NotBlank @Size(max = 180) String name, @NotBlank @Size(max = 2048) String url) {}

    record Facet(@NotBlank @Size(max = 32) String group,
                 @NotBlank @Size(max = 80) @Pattern(regexp = KEY) String key,
                 @NotBlank @Size(max = 100) String label) {}

    record Image(@NotBlank @Size(max = 2048) String url, @Size(max = 2048) String thumbnailUrl,
                 @NotNull @Pattern(regexp = VARIANT) String variant, @Pattern(regexp = VIEW) String view,
                 @Size(max = 180) String alt, @Min(1) @Max(20000) Integer width, @Min(1) @Max(20000) Integer height) {}
}
