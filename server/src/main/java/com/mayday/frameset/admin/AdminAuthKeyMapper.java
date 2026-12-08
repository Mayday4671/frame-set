package com.mayday.frameset.admin;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.mayday.frameset.entity.AdminAuthKeyEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * 后台令牌签名密钥表 Mapper。
 */
@Mapper
interface AdminAuthKeyMapper extends BaseMapper<AdminAuthKeyEntity> {
}
