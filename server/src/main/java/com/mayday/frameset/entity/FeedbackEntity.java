package com.mayday.frameset.entity;

import java.time.LocalDateTime;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/**
 * 问题与版权反馈实体，对应 {@code tbl_case_feedback} 表。
 */
@Data
@TableName("tbl_case_feedback")
public class FeedbackEntity {

    /** 反馈主键 ID */
    @TableId(type = IdType.AUTO)
    private Long id;
    /** 关联案例 ID */
    private Long caseId;
    /** 反馈类型（INCORRECT/RIGHTS/OTHER） */
    private String kind;
    /** 用户填写的反馈详情 */
    private String message;
    /** 处理状态（OPEN 待处理 / RESOLVED 已解决） */
    private String status;
    /** 提交时间 */
    private LocalDateTime createdAt;
    /** 处理该反馈的管理员用户名 */
    private String resolvedBy;
    /** 标记为已解决的时间 */
    private LocalDateTime resolvedAt;
}
