package com.mayday.frameset.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/**
 * 参考素材与筛选字典关联实体（联合主键 item_id + facet_id），对应 {@code reference_item_facet} 表。
 */
@Data
@TableName("reference_item_facet")
public class ReferenceItemFacetEntity {

    private Long itemId;
    private Long facetId;
}
