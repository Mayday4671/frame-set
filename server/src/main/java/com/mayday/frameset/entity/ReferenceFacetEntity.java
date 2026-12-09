package com.mayday.frameset.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/**
 * 参考图库筛选字典实体，对应 {@code reference_facet} 表。
 */
@Data
@TableName("reference_facet")
public class ReferenceFacetEntity {

    /** 字典主键 ID */
    @TableId(type = IdType.AUTO)
    private Long id;
    /** 所属参考图库（pose/costume/portrait） */
    private String library;
    /** 筛选维度分组编码（如 body、action、category、source） */
    private String groupKey;
    /** 筛选值编码 */
    private String valueKey;
    /** 筛选值中文展示文案 */
    private String label;
    /** 排序权重（越小越靠前） */
    private Integer sortOrder;
    /** 是否启用 */
    private Boolean enabled;
    /** 是否标记为敏感标签（动作库命中后联动隐藏） */
    private Boolean contentSensitive;
}
