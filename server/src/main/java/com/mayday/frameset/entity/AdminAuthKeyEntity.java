package com.mayday.frameset.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/**
 * 后台令牌签名密钥实体（单例主键 id = 1），对应 {@code admin_auth_key} 表。
 */
@Data
@TableName("admin_auth_key")
public class AdminAuthKeyEntity {

    @TableId(type = IdType.INPUT)
    private Integer id;
    private byte[] signingKey;
    private byte[] refreshKey;
}
