package com.mayday.frameset.entity;

import java.time.LocalDateTime;

import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/**
 * 图库案例与纯提示词主表实体，对应 {@code tbl_case_item} 表。
 * {@code sourceDictKey} 为数据库虚拟生成列，仅允许查询读取，禁止写入。
 */
@Data
@TableName("tbl_case_item")
public class PromptCaseEntity {

    /** 案例主键 ID */
    @TableId(type = IdType.AUTO)
    private Long id;
    /** 案例唯一 URL 标识 */
    private String slug;
    /** 案例标题 */
    private String title;
    /** 所属分类 ID（关联 tbl_dict_category.id） */
    private Long categoryId;
    /** 所属模型 ID（关联 tbl_dict_model.id，可为空） */
    private Long modelId;
    /** 原始来源名称快照 */
    private String sourceName;
    /** 原始发布页面链接 */
    private String sourceUrl;
    /** 导入或录入时的来源字典编码 */
    private String sourceKey;
    /** 后台人工改派后的来源字典编码覆盖值 */
    private String sourceOverrideKey;

    /** 有效来源字典编码（数据库虚拟生成列，仅只读查询，禁止写入） */
    @TableField(insertStrategy = FieldStrategy.NEVER, updateStrategy = FieldStrategy.NEVER)
    private String sourceDictKey;

    /** 来源平台内的外部唯一编号（用于导入去重） */
    private String externalId;
    /** 原作者名称或账号句柄 */
    private String authorName;
    /** 提示词原文 */
    private String originalPrompt;
    /** 提示词原文语言代码（如 en、zh-CN） */
    private String originalLanguage;
    /** 提示词中文译文（可为空） */
    private String chinesePrompt;
    /** 发布状态（DRAFT/PUBLISHED/UNPUBLISHED，兼容历史状态） */
    private String status;
    /** 上架发布时间（已上架状态不可为空） */
    private LocalDateTime publishedAt;
    /** 热度排序权重值 */
    private Integer popularity;
    /** 是否为本地演示样例数据 */
    private Boolean demo;
    /** 历史本地测试隔离标记（保留兼容列） */
    private Boolean testOnly;
    /** 是否为纯提示词条目（true 表示无配图） */
    private Boolean promptOnly;
    /** 版权许可协议说明 */
    private String rightsLicense;
    /** 授权证明页面链接 */
    private String rightsEvidenceUrl;
    /** 所属导入批次 ID（手动录入为空） */
    private Long importBatchId;
}
