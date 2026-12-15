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

/**
 * 素材批量导入与手动新增共用的 Manifest v1 数据交付结构及 Bean Validation 约束。
 */
record ImportManifest(
        @Min(1) @Max(1) int version,
        @Valid @NotNull Source source,
        @NotNull @Size(min = 1, max = 1000, message = "每批应包含 {min}–{max} 条案例")
        List<@Valid @NotNull Item> cases) {

    /** 字典编码统一正则：小写字母数字与短横线分隔（slug 规范） */
    static final String KEY = "[a-z0-9]+(?:-[a-z0-9]+)*";

    /** 批次来源声明 */
    record Source(@NotBlank @Size(max = 80) @Pattern(regexp = KEY) String key,
                  @NotBlank @Size(max = 180) String name) {
    }

    /** 通用编码/名称字典条目（用于模型或标签） */
    record Entry(@NotBlank @Size(max = 80) @Pattern(regexp = KEY) String key,
                 @NotBlank @Size(max = 100) String name) {
    }

    /** 授权许可与依据链接，二者同时非空才视为授权完备 */
    record Rights(@Size(max = 150) String license, @Size(max = 2048) String evidenceUrl) {
        Rights {
            if (license != null && license.isBlank()) license = null;
            if (evidenceUrl != null && evidenceUrl.isBlank()) evidenceUrl = null;
        }

        boolean complete() {
            return license != null && evidenceUrl != null;
        }
    }

    /** 提示词内容与语种，校验 UTF-8 字节数不超过 MariaDB TEXT 列 65,535 字节上限 */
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

    /** 清单中的图片引用及说明。 */
    record Image(@Pattern(regexp = "(?i)[a-z0-9][a-z0-9._-]{0,117}\\.(?:jpe?g|png)") String file,
                 @Size(max = 2048) String url,
                 @Min(1) @Max(8192) int width,
                 @Min(1) @Max(8192) int height,
                 @NotBlank @Size(max = 180) String alt,
                 @Valid Prompt prompt) {
    }

    /** 单条待导入的案例资料。 */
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
                @NotNull List<@Valid @NotNull Image> images,
                boolean promptOnly) {
        Item {
            if (categoryName != null) {
                categoryName = categoryName.strip();
                if (categoryName.isEmpty()) categoryName = null;
            }
        }
    }
}
