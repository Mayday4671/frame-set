package com.mayday.frameset.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/**
 * 案例与标签关联实体（联合主键 case_id + tag_id），对应 {@code prompt_case_tag} 表。
 */
@Data
@TableName("prompt_case_tag")
public class PromptCaseTagEntity {

    private Long caseId;
    private Long tagId;
}
