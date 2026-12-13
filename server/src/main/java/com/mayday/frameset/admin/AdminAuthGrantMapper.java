package com.mayday.frameset.admin;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.mayday.frameset.entity.AdminAuthGrantEntity;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/**
 * 后台刷新令牌授权会话 Mapper。
 * 单表增删改复用 MyBatis-Plus {@link BaseMapper}，联表校验与行锁查询位于 AdminAuthGrantMapper.xml。
 */
@Mapper
interface AdminAuthGrantMapper extends BaseMapper<AdminAuthGrantEntity> {

    String findActiveUsername(@Param("id") String id, @Param("username") String username, @Param("nowMillis") long nowMillis);

    Grant lockGrant(@Param("id") String id);

    /** 刷新授权的当前代次、宽限期限及有效状态。 */
    record Grant(String username, long generation, long previousValidUntil, long expiresAt, boolean enabled) {
        boolean accepts(String tokenId, long tokenGeneration, long now) {
            return expiresAt > now && (tokenGeneration == generation
                    || tokenGeneration == generation - 1 && previousValidUntil > now);
        }
    }
}
