package com.mayday.frameset.admin;

import java.nio.charset.StandardCharsets;
import java.util.List;

import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

record ImportManifest(
        @Min(1) @Max(1) int version,
        @Valid @NotNull Source source,
        @NotNull @Size(min = 1, max = 200) List<@Valid @NotNull Item> cases) {

    static final String KEY = "[a-z0-9]+(?:-[a-z0-9]+)*";

    record Source(@NotBlank @Size(max = 80) @Pattern(regexp = KEY) String key,
                  @NotBlank @Size(max = 180) String name) {
    }

    record Entry(@NotBlank @Size(max = 80) @Pattern(regexp = KEY) String key,
                 @NotBlank @Size(max = 100) String name) {
    }

    record Rights(@Size(max = 150) String license, @Size(max = 2048) String evidenceUrl) {
        Rights {
            if (license != null && license.isBlank()) license = null;
            if (evidenceUrl != null && evidenceUrl.isBlank()) evidenceUrl = null;
        }

        boolean complete() {
            return license != null && evidenceUrl != null;
        }
    }

    record Prompt(String original,
                  @NotBlank @Size(max = 35) @Pattern(regexp = "[a-zA-Z]{2,8}(?:-[a-zA-Z0-9]{1,8})*") String language,
                  String chinese) {
        private static final int MAX_TEXT_BYTES = 65_535;

        Prompt {
            if (original == null) original = "";
        }

        @AssertTrue(message = "提示词原文或译文超过 65,535 个 UTF-8 字节")
        public boolean isWithinStorageLimit() {
            return fitsTextColumn(original) && fitsTextColumn(chinese);
        }

        private static boolean fitsTextColumn(String text) {
            return text == null || text.getBytes(StandardCharsets.UTF_8).length <= MAX_TEXT_BYTES;
        }
    }

    record Image(@Pattern(regexp = "(?i)[a-z0-9][a-z0-9._-]{0,117}\\.(?:jpe?g|png)") String file,
                 @Size(max = 2048) String url,
                 @Min(1) @Max(8192) int width,
                 @Min(1) @Max(8192) int height,
                 @NotBlank @Size(max = 180) String alt,
                 @Valid Prompt prompt) {
    }

    record Item(@NotBlank @Size(max = 150) String externalId,
                @NotBlank @Size(max = 180) String title,
                @NotBlank @Size(max = 2048) String sourceUrl,
                @Size(max = 180) String author,
                @NotNull @Valid Rights rights,
                @NotBlank @Size(max = 80) @Pattern(regexp = KEY) String category,
                @Size(max = 100) String categoryName,
                @Valid Entry model,
                @NotNull @Size(max = 16) List<@Valid @NotNull Entry> tags,
                @NotNull @Valid Prompt prompt,
                @NotNull @Size(max = 8) List<@Valid @NotNull Image> images,
                boolean promptOnly) {
        Item {
            if (categoryName != null) {
                categoryName = categoryName.strip();
                if (categoryName.isEmpty()) categoryName = null;
            }
        }
    }
}
