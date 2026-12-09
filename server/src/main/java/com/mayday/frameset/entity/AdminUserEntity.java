package com.mayday.frameset.entity;

import java.time.LocalDateTime;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/**
 * 管理员账号实体，对应 {@code admin_user} 表。
 */
@Data
@TableName("admin_user")
public class AdminUserEntity {

    /** 管理员主键 ID */
    @TableId(type = IdType.AUTO)
    private Long id;
    /** 管理员登录用户名（区分大小写） */
    private String username;
    /** BCrypt 密码哈希 */
    private String passwordHash;
    /** 账号是否启用 */
    private Boolean enabled;
    /** 账号创建时间 */
    private LocalDateTime createdAt;
}
