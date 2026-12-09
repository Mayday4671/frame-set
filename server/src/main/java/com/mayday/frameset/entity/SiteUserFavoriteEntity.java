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

    /** 用户 ID（关联 site_user.id） */
    private Long userId;
    /** 收藏的作品案例 ID（关联 prompt_case.id） */
    private Long caseId;
    /** 收藏时间 */
    private LocalDateTime savedAt;
}
