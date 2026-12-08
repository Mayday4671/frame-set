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

    @TableId(type = IdType.AUTO)
    private Long id;
    private String library;
    private String groupKey;
    private String valueKey;
    private String label;
    private Integer sortOrder;
    private Boolean enabled;
    private Boolean contentSensitive;
}
