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

    private Long userId;
    private Long referenceItemId;
    private String imageUrl;
    private LocalDateTime savedAt;
}
