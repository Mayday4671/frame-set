package com.mayday.frameset.entity;

import java.time.LocalDateTime;

import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/**
 * 用户参考图库收藏关联实体（联合主键 user_id + reference_item_id），对应 {@code site_user_reference_favorite} 表。
 */
@Data
@TableName("site_user_reference_favorite")
public class SiteUserReferenceFavoriteEntity {

    /** 所属用户 ID */
    private Long userId;
    /** 收藏的参考素材 ID */
    private Long referenceItemId;
    /** 用户收藏时选中的具体视角图片 URL（可选） */
    private String imageUrl;
    /** 收藏时间 */
    private LocalDateTime savedAt;
}
