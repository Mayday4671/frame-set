package com.mayday.frameset.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/**
 * 作品标签字典实体，对应 {@code tbl_dict_tag} 表。
 */
@Data
@TableName("tbl_dict_tag")
public class TagEntity {

    /** 标签主键 ID */
    @TableId(type = IdType.AUTO)
    private Long id;
    /** 标签唯一编码 */
    private String slug;
    /** 标签展示名称 */
    private String name;
    /** 排序权重（越小越靠前） */
    private Integer sortOrder;
    /** 是否启用 */
    private Boolean enabled;
}
