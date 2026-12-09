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

    /** 参考素材主键 ID */
    @TableId(type = IdType.AUTO)
    private Long id;
    /** 所属参考图库类型（pose/costume/portrait） */
    private String library;
    /** 来源渠道编码 */
    private String sourceKey;
    /** 来源平台内的外部唯一编号 */
    private String externalId;
    /** 素材标题 */
    private String title;
    /** 素材补充说明 */
    private String description;
    /** 关联参考提示词文本 */
    private String prompt;
    /** 来源展示名称 */
    private String sourceName;
    /** 原始来源页面链接 */
    private String sourceUrl;
    /** 原作者名称 */
    private String author;
    /** 版权授权协议说明 */
    private String license;
    /** 是否为敏感素材（安全模式下自动隐藏） */
    private Boolean contentSensitive;
    /** 热门榜单名次（仅上榜项有值，1–10） */
    private Integer popularityRank;
    /** 是否已公开发布 */
    private Boolean published;
    /** 创建时间 */
    private LocalDateTime createdAt;
    /** 最近更新时间 */
    private LocalDateTime updatedAt;
}
