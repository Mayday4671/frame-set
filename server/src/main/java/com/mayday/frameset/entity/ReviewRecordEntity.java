package com.mayday.frameset.entity;

import java.time.LocalDateTime;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/**
 * 案例审核日志实体，对应 {@code review_record} 表。
 */
@Data
@TableName("review_record")
public class ReviewRecordEntity {

    @TableId(type = IdType.AUTO)
    private Long id;
    private Long caseId;
    private String action;
    private String note;
    private String reviewedBy;
    private LocalDateTime createdAt;
}
