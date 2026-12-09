package com.mayday.frameset.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/**
 * 参考素材与筛选字典关联实体（联合主键 item_id + facet_id），对应 {@code tbl_ref_item_facet} 表。
 */
@Data
@TableName("tbl_ref_item_facet")
public class ReferenceItemFacetEntity {

    /** 参考素材 ID（关联 tbl_ref_item.id） */
    private Long itemId;
    /** 筛选字典 ID（关联 tbl_ref_facet.id） */
    private Long facetId;
}
