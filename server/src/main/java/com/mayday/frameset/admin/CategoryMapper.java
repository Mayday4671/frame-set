package com.mayday.frameset.admin;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.mayday.frameset.entity.CategoryEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * 作品分类字典表基础 Mapper。
 */
@Mapper
interface CategoryMapper extends BaseMapper<CategoryEntity> {
}
