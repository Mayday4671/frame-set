package com.mayday.frameset.entity;

import java.time.LocalDateTime;

import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/**
 * 用户收藏关联实体（联合主键 user_id + case_id），对应 {@code tbl_user_case_fav} 表。
 */
@Data
@TableName("tbl_user_case_fav")
public class SiteUserFavoriteEntity {

    /** 用户 ID（关联 tbl_user_account.id） */
    private Long userId;
    /** 收藏的作品案例 ID（关联 tbl_case_item.id） */
    private Long caseId;
    /** 收藏时间 */
    private LocalDateTime savedAt;
}
