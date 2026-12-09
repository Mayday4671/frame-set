package com.mayday.frameset.entity;

import java.time.LocalDateTime;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/**
 * 案例审核日志实体，对应 {@code tbl_case_review} 表。
 */
@Data
@TableName("tbl_case_review")
public class ReviewRecordEntity {

    /** 日志主键 ID */
    @TableId(type = IdType.AUTO)
    private Long id;
    /** 关联案例 ID（关联 tbl_case_item.id） */
    private Long caseId;
    /** 执行的操作动作（publish/withdraw 等） */
    private String action;
    /** 操作备注说明 */
    private String note;
    /** 执行操作的管理员用户名 */
    private String reviewedBy;
    /** 操作发生时间 */
    private LocalDateTime createdAt;
}
