package com.mayday.frameset.admin;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.mayday.frameset.entity.ReviewRecordEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * 案例审核记录表基础 Mapper。
 */
@Mapper
interface ReviewRecordMapper extends BaseMapper<ReviewRecordEntity> {
}
