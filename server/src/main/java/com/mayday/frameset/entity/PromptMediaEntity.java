package com.mayday.frameset.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/**
 * 案例关联图片实体（联合主键 case_id + position），对应 {@code prompt_media} 表。
 */
@Data
@TableName("prompt_media")
public class PromptMediaEntity {

    private Long caseId;
    private Integer position;
    private String storageKey;
    private String mimeType;
    private String remoteUrl;
    private Integer width;
    private Integer height;
    private String altText;
    private String originalPrompt;
    private String originalLanguage;
    private String chinesePrompt;
}
