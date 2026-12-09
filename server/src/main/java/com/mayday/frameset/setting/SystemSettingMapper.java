package com.mayday.frameset.setting;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.mayday.frameset.entity.SystemSettingEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * 全局系统配置表 MyBatis-Plus Mapper。
 * 基础查询复用 {@link BaseMapper}，原子 Upsert 维护在 SystemSettingMapper.xml。
 */
@Mapper
interface SystemSettingMapper extends BaseMapper<SystemSettingEntity> {

    /** 原子写入或更新单条全局系统配置（并发首次写入不触发唯一键冲突） */
    int upsertSetting(SystemSettingEntity entity);
}
