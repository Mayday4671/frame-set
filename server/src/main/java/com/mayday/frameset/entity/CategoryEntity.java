package com.mayday.frameset.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/**
 * 作品分类字典实体，对应 {@code tbl_dict_category} 表。
 */
@Data
@TableName("tbl_dict_category")
public class CategoryEntity {

    /** 分类主键 ID */
    @TableId(type = IdType.AUTO)
    private Long id;
    /** 分类唯一编码（URL/筛选标识） */
    private String slug;
    /** 分类中文展示名称 */
    private String name;
    /** 排序权重（越小越靠前） */
    private Integer sortOrder;
    /** 是否启用 */
    private Boolean enabled;
}
