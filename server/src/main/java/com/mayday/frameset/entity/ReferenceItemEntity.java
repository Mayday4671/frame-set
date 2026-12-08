package com.mayday.frameset.entity;

import java.time.LocalDateTime;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/**
 * 参考图库素材主表实体（动作/服装/人像），对应 {@code reference_item} 表。
 */
@Data
@TableName("reference_item")
public class ReferenceItemEntity {

    @TableId(type = IdType.AUTO)
    private Long id;
    private String library;
    private String sourceKey;
    private String externalId;
    private String title;
    private String description;
    private String prompt;
    private String sourceName;
    private String sourceUrl;
    private String author;
    private String license;
    private Boolean contentSensitive;
    private Integer popularityRank;
    private Boolean published;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
