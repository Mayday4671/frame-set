package com.mayday.frameset.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/**
 * 案例关联图片实体（联合主键 case_id + position），对应 {@code tbl_case_media} 表。
 */
@Data
@TableName("tbl_case_media")
public class PromptMediaEntity {

    /** 所属案例 ID（关联 tbl_case_item.id） */
    private Long caseId;
    /** 图片在案例中的展示顺序（从 1 开始） */
    private Integer position;
    /** 本地磁盘存储键（与 remoteUrl 二选一） */
    private String storageKey;
    /** 本地图片 MIME 类型（如 image/jpeg、image/png） */
    private String mimeType;
    /** 远程 HTTPS 图片直链（与 storageKey 二选一） */
    private String remoteUrl;
    /** 图片像素宽度 */
    private Integer width;
    /** 图片像素高度 */
    private Integer height;
    /** 图片替代文本（无障碍描述） */
    private String altText;
    /** 单图专属提示词原文（为空时继承主表提示词） */
    private String originalPrompt;
    /** 单图提示词原文语言代码 */
    private String originalLanguage;
    /** 单图专属提示词中文译文 */
    private String chinesePrompt;
}
