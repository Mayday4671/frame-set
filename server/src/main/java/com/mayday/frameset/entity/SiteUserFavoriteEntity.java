package com.mayday.frameset.entity;

import java.time.LocalDateTime;

import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/**
 * 用户收藏关联实体（联合主键 user_id + case_id），对应 {@code site_user_favorite} 表。
 */
@Data
@TableName("site_user_favorite")
public class SiteUserFavoriteEntity {

    private Long userId;
    private Long caseId;
    private LocalDateTime savedAt;
}
