package com.mayday.frameset.admin;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.mayday.frameset.entity.PromptCaseTagEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * 案例标签关联表基础 Mapper。
 */
@Mapper
interface PromptCaseTagMapper extends BaseMapper<PromptCaseTagEntity> {
}
