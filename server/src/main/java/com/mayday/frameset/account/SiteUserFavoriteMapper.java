package com.mayday.frameset.account;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.mayday.frameset.entity.SiteUserFavoriteEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * 用户收藏表基础 Mapper，提供基于 MyBatis-Plus 的单表操作。
 */
@Mapper
interface SiteUserFavoriteMapper extends BaseMapper<SiteUserFavoriteEntity> {
}
