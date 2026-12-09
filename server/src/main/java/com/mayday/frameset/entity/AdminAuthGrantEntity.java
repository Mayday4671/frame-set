package com.mayday.frameset.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/**
 * 后台刷新令牌授权会话实体，对应 {@code tbl_sys_auth_grant} 表。
 */
@Data
@TableName("tbl_sys_auth_grant")
public class AdminAuthGrantEntity {

    /** 授权会话 UUID（对应 JWT sid） */
    @TableId(type = IdType.INPUT)
    private String id;
    /** 所属管理员用户名 */
    private String username;
    /** 当前刷新令牌轮换代次（每次续期递增） */
    private Long generation;
    /** 上一代令牌并发续期宽限截止时间戳（毫秒） */
    private Long previousValidUntil;
    /** 授权闲置过期时间戳（毫秒） */
    private Long expiresAt;
}
