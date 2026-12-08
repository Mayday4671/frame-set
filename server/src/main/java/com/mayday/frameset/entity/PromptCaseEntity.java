package com.mayday.frameset.entity;

import java.time.LocalDateTime;

import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/**
 * 图库案例与纯提示词主表实体，对应 {@code prompt_case} 表。
 * {@code sourceDictKey} 为数据库虚拟生成列，仅允许查询读取，禁止写入。
 */
@Data
@TableName("prompt_case")
public class PromptCaseEntity {

    @TableId(type = IdType.AUTO)
    private Long id;
    private String slug;
    private String title;
    private Long categoryId;
    private Long modelId;
    private String sourceName;
    private String sourceUrl;
    private String sourceKey;
    private String sourceOverrideKey;

    @TableField(insertStrategy = FieldStrategy.NEVER, updateStrategy = FieldStrategy.NEVER)
    private String sourceDictKey;

    private String externalId;
    private String authorName;
    private String originalPrompt;
    private String originalLanguage;
    private String chinesePrompt;
    private String status;
    private LocalDateTime publishedAt;
    private Integer popularity;
    private Boolean demo;
    private Boolean testOnly;
    private Boolean promptOnly;
    private String rightsLicense;
    private String rightsEvidenceUrl;
    private Long importBatchId;
}
