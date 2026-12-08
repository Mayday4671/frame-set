package com.mayday.frameset.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/**
 * 后台刷新令牌授权会话实体，对应 {@code admin_auth_grant} 表。
 */
@Data
@TableName("admin_auth_grant")
public class AdminAuthGrantEntity {

    @TableId(type = IdType.INPUT)
    private String id;
    private String username;
    private Long generation;
    private Long previousValidUntil;
    private Long expiresAt;
}
