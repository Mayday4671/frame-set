package com.mayday.frameset.entity;

import java.time.LocalDateTime;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/**
 * 问题与版权反馈实体，对应 {@code feedback} 表。
 */
@Data
@TableName("feedback")
public class FeedbackEntity {

    @TableId(type = IdType.AUTO)
    private Long id;
    private Long caseId;
    private String kind;
    private String message;
    private String status;
    private LocalDateTime createdAt;
    private String resolvedBy;
    private LocalDateTime resolvedAt;
}
