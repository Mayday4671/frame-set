package com.mayday.frameset.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/**
 * 创作模型字典实体，对应 {@code tbl_dict_model} 表。
 */
@Data
@TableName("tbl_dict_model")
public class ModelDictEntity {

    /** 模型主键 ID */
    @TableId(type = IdType.AUTO)
    private Long id;
    /** 模型唯一编码 */
    private String slug;
    /** 模型展示名称 */
    private String name;
    /** 排序权重（越小越靠前） */
    private Integer sortOrder;
    /** 是否启用 */
    private Boolean enabled;
}
